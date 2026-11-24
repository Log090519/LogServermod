package kr.servermod.admin;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import io.netty.buffer.ByteBuf;
import kr.servermod.ServerMod;
import kr.servermod.coin.CoinManager;
import kr.servermod.database.Database;
import kr.servermod.tutorial.TutorialRun;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 사과 보상(11-20 사용자 "사과 보상을 개별 지급에서 명령어 전체 지급으로 변경, 창으로 1회성 띄우는 게 필요").
 * 그 전엔 운영자가 한 사람씩 {@code /coin add} 했다.
 *
 * <pre>
 * /사과보상 &lt;잎&gt; [내용]     대상 · 합계를 보여 주고(운영자가 게임 안이면 창 미리보기도) 1분 동안 기다린다
 * /사과보상 확인            그대로 준다
 * /사과보상 목록            최근 10개 — 받은 사람 / 대상
 * /사과보상 취소 &lt;번호&gt;     아직 안 받은 사람 몫을 지운다(이미 받은 잎은 그대로)
 * </pre>
 *
 * <p><b>대상</b> = 명령을 확인한 순간 DB {@code players} 에 있는 사람 전원(한 번이라도 들어온 사람). 그 뒤에 처음 온 사람은 없다.
 * 대상마다 {@code apology_due} 한 줄을 넣고, 접속 중이면 1초 안에 · 아니면 다음 접속 때 받는다. 받을 때 창이 한 번 뜬다({@link Notice}
 * → 클라이언트 {@code ApologyScreen}) — 채팅에도 한 줄 남긴다.
 *
 * <p><b>한 사람 한 번</b> — 받은 시각을 먼저 적고(조건부 UPDATE) 적어졌을 때만 잎을 준다. 잎을 못 주면 시각을 지워 다음에 다시.
 * 튜토리얼 무대에 맡긴 것이 있는 동안은 미룬다 — 끝날 때 잎을 맡긴 값으로 되돌려서 그동안 준 잎이 사라진다(시즌패스 구매 혜택과 같은 함정).
 */
public final class Apology {

    /** 확인을 기다리는 시간. */
    static final long DRAFT_MILLIS = 60_000L;
    /** 한 사람당 최대 — 0 을 하나 더 친 실수가 바로 경제를 망가뜨리지 않게. */
    public static final long MAX_COINS = 10_000_000L;
    public static final String DEFAULT_MESSAGE = "불편을 드려 죄송합니다.";
    /** 창에 들어가는 글 길이 — 신호 하나에 담을 수 있게. */
    public static final int MAX_MESSAGE = 200;
    /** 받을 것이 있는지 보는 간격(틱). */
    private static final int SWEEP_TICKS = 20;

    private static Apology instance;

    private final Database database;
    private final CoinManager coins;
    private MinecraftServer server;
    private int sinceSweep;

    /** 확인 기다리는 것 — 명령 친 사람 이름마다. */
    private final Map<String, Draft> drafts = new HashMap<>();
    /** 이번 접속에서 더 받을 것이 없다고 본 사람 — 새로 줄 때 · 나갈 때 비운다(매초 DB 를 읽지 않게). */
    private final Set<UUID> clear = new HashSet<>();

    record Draft(long coins, String message, long at) {
    }

    /** 대상 수 · 합계. */
    public record Issued(long id, int targets) {
    }

    public Apology(Database database, CoinManager coins) {
        this.database = database;
        this.coins = coins;
        instance = this;
    }

    public static Apology instance() {
        return instance;
    }

    public void onServerStarted(MinecraftServer server) {
        this.server = server;
        try (PreparedStatement first = database.getConnection().prepareStatement("""
                CREATE TABLE IF NOT EXISTS apology (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    coins INTEGER NOT NULL,
                    message TEXT NOT NULL,
                    created_at INTEGER NOT NULL,
                    issued_by TEXT
                )
                """);
             PreparedStatement second = database.getConnection().prepareStatement("""
                     CREATE TABLE IF NOT EXISTS apology_due (
                         uuid TEXT NOT NULL,
                         apology_id INTEGER NOT NULL,
                         given_at INTEGER,
                         PRIMARY KEY (uuid, apology_id)
                     )
                     """)) {
            first.executeUpdate();
            second.executeUpdate();
        } catch (SQLException e) {
            ServerMod.LOGGER.error("사과 보상 테이블을 만들지 못했습니다.", e);
        }
    }

    public void register() {
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> clear.remove(handler.getPlayer().getUUID()));
    }

    public void tick() {
        if (server == null || ++sinceSweep < SWEEP_TICKS) {
            return;
        }
        sinceSweep = 0;
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            deliver(player);
        }
    }

    // =========================
    // 주기 · 받기
    // =========================

    /**
     * 지금 {@code players} 에 있는 사람 전원에게 준다. 접속 중인 사람은 바로 받는다. 못 넣었으면 null.
     */
    public Issued issue(long amount, String message, String by) {
        return insert(amount, message, by, null);
    }

    /** 정한 사람에게만(시험 — 개발 DB 의 시험 봇 수천 명에게 주지 않게). */
    public Issued issueTo(long amount, String message, String by, java.util.Collection<UUID> targets) {
        return insert(amount, message, by, targets);
    }

    private Issued insert(long amount, String message, String by, java.util.Collection<UUID> only) {
        if (amount <= 0) {
            return null;
        }

        long id;
        try (PreparedStatement statement = database.getConnection().prepareStatement(
                "INSERT INTO apology (coins, message, created_at, issued_by) VALUES (?, ?, ?, ?)");
             java.sql.Statement lastId = database.getConnection().createStatement()) {
            statement.setLong(1, amount);
            statement.setString(2, message);
            statement.setLong(3, System.currentTimeMillis());
            statement.setString(4, by);
            statement.executeUpdate();
            // 떠돌이 상인과 같은 방법 — 같은 연결에서 방금 넣은 줄 번호
            try (ResultSet keys = lastId.executeQuery("SELECT last_insert_rowid()")) {
                if (!keys.next()) {
                    return null;
                }
                id = keys.getLong(1);
            }
        } catch (SQLException e) {
            ServerMod.LOGGER.error("사과 보상을 적지 못했습니다.", e);
            return null;
        }

        int targets = 0;
        // 전원은 한 문장이라 중간에 끊기지 않는다 — 다 들어가거나 아무도 안 들어간다
        try (PreparedStatement statement = database.getConnection().prepareStatement(only == null
                ? "INSERT OR IGNORE INTO apology_due (uuid, apology_id) SELECT uuid, ? FROM players"
                : "INSERT OR IGNORE INTO apology_due (apology_id, uuid) VALUES (?, ?)")) {
            statement.setLong(1, id);
            if (only == null) {
                targets = statement.executeUpdate();
            } else {
                for (UUID uuid : only) {
                    statement.setString(2, uuid.toString());
                    targets += statement.executeUpdate();
                }
            }
        } catch (SQLException e) {
            ServerMod.LOGGER.error("사과 보상 대상을 적지 못했습니다: #{}", id, e);
            return null;
        }

        ServerMod.LOGGER.info("사과 보상 #{}: {} 잎 · {}명 · {} — {}", id, amount, targets, by, message);
        clear.clear();
        if (server != null) {
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                deliver(player);
            }
        }
        return new Issued(id, targets);
    }

    /** 이 사람이 아직 안 받은 것을 준다. 받은 개수. 시험도 부른다. */
    public int deliver(ServerPlayer player) {

        UUID uuid = player.getUUID();
        if (clear.contains(uuid)) {
            return 0;
        }
        TutorialRun tutorial = TutorialRun.instance();
        if (tutorial != null && tutorial.hasStash(uuid)) {
            return 0;
        }

        List<Notice> due = new ArrayList<>();
        try (PreparedStatement statement = database.getConnection().prepareStatement("""
                SELECT a.id, a.coins, a.message FROM apology_due d JOIN apology a ON a.id = d.apology_id
                WHERE d.uuid = ? AND d.given_at IS NULL ORDER BY a.id
                """)) {
            statement.setString(1, uuid.toString());
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) {
                    due.add(new Notice(rows.getLong(1), rows.getLong(2), rows.getString(3), false));
                }
            }
        } catch (SQLException e) {
            ServerMod.LOGGER.error("사과 보상을 읽지 못했습니다: {}", uuid, e);
            return 0;
        }

        int given = 0;
        boolean failed = false;
        for (Notice notice : due) {
            if (!mark(uuid, notice.id(), System.currentTimeMillis())) {
                continue;
            }
            if (!coins.addCoins(uuid, notice.coins())) {
                mark(uuid, notice.id(), null);
                failed = true;
                continue;
            }
            given++;
            ServerMod.LOGGER.info("사과 보상 #{} 받음: {} — {} 잎", notice.id(), player.getName().getString(), notice.coins());
            show(player, notice);
        }
        if (!failed) {
            clear.add(uuid);
        }
        return given;
    }

    /** 받은 시각을 적거나(at) 지운다(null). 적을 땐 아직 안 받았을 때만 — 적어졌으면 true. */
    private boolean mark(UUID uuid, long id, Long at) {
        String sql = at != null
                ? "UPDATE apology_due SET given_at = ? WHERE uuid = ? AND apology_id = ? AND given_at IS NULL"
                : "UPDATE apology_due SET given_at = NULL WHERE uuid = ? AND apology_id = ?";
        try (PreparedStatement statement = database.getConnection().prepareStatement(sql)) {
            int i = 1;
            if (at != null) {
                statement.setLong(i++, at);
            }
            statement.setString(i++, uuid.toString());
            statement.setLong(i, id);
            return statement.executeUpdate() > 0;
        } catch (SQLException e) {
            ServerMod.LOGGER.error("사과 보상 받은 기록을 쓰지 못했습니다: {} #{}", uuid, id, e);
            return false;
        }
    }

    /** 창(모드가 있으면) + 채팅 한 줄. */
    private static void show(ServerPlayer player, Notice notice) {
        player.sendSystemMessage(Component.literal("[사과 보상] ").withStyle(ChatFormatting.GOLD)
                .append(Component.literal(notice.message() + " ").withStyle(ChatFormatting.YELLOW))
                .append(Component.literal("+" + String.format("%,d", notice.coins()) + " 잎").withStyle(ChatFormatting.GREEN)));
        if (ServerPlayNetworking.canSend(player, Notice.TYPE)) {
            ServerPlayNetworking.send(player, notice);
        }
    }

    /** 이번 접속에서 다 받았다고 본 것을 잊는다 — 나갔다 들어온 셈(시험). */
    public void forget(UUID uuid) {
        clear.remove(uuid);
    }

    /** 이 사람이 이 보상을 받았는지(시험). */
    public boolean given(UUID uuid, long id) {
        try (PreparedStatement statement = database.getConnection().prepareStatement(
                "SELECT 1 FROM apology_due WHERE uuid = ? AND apology_id = ? AND given_at IS NOT NULL")) {
            statement.setString(1, uuid.toString());
            statement.setLong(2, id);
            try (ResultSet rows = statement.executeQuery()) {
                return rows.next();
            }
        } catch (SQLException e) {
            return false;
        }
    }

    /** 아직 안 받은 사람 몫을 지운다. 지운 수, 못 지웠으면 -1. */
    public int cancel(long id) {
        try (PreparedStatement statement = database.getConnection().prepareStatement(
                "DELETE FROM apology_due WHERE apology_id = ? AND given_at IS NULL")) {
            statement.setLong(1, id);
            int removed = statement.executeUpdate();
            ServerMod.LOGGER.info("사과 보상 #{} 취소: 안 받은 {}명 몫을 지움", id, removed);
            return removed;
        } catch (SQLException e) {
            ServerMod.LOGGER.error("사과 보상을 취소하지 못했습니다: #{}", id, e);
            return -1;
        }
    }

    // =========================
    // 명령
    // =========================

    public void registerCommand(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("사과보상")
                .requires(source -> source.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER))
                .then(Commands.literal("확인").executes(this::confirm))
                .then(Commands.literal("목록").executes(this::list))
                .then(Commands.literal("취소")
                        .then(Commands.argument("번호", IntegerArgumentType.integer(1))
                                .executes(ctx -> {
                                    int id = IntegerArgumentType.getInteger(ctx, "번호");
                                    int removed = cancel(id);
                                    if (removed < 0) {
                                        ctx.getSource().sendFailure(Component.literal("취소하지 못했습니다. 서버 기록을 봐 주세요."));
                                        return 0;
                                    }
                                    ctx.getSource().sendSuccess(() -> Component.literal("[사과보상] #" + id + " — 아직 안 받은 "
                                            + removed + "명 몫을 지웠습니다. 이미 받은 잎은 그대로입니다.").withStyle(ChatFormatting.YELLOW), true);
                                    return removed;
                                })))
                .then(Commands.argument("잎", LongArgumentType.longArg(1, MAX_COINS))
                        .executes(ctx -> draft(ctx, DEFAULT_MESSAGE))
                        .then(Commands.argument("내용", StringArgumentType.greedyString())
                                .executes(ctx -> draft(ctx, StringArgumentType.getString(ctx, "내용"))))));
    }

    private int draft(CommandContext<CommandSourceStack> ctx, String message) {
        CommandSourceStack source = ctx.getSource();
        long amount = LongArgumentType.getLong(ctx, "잎");
        String text = message.strip().isEmpty() ? DEFAULT_MESSAGE : message.strip();
        if (text.length() > MAX_MESSAGE) {
            source.sendFailure(Component.literal("내용은 " + MAX_MESSAGE + "자까지입니다(지금 " + text.length() + "자)."));
            return 0;
        }
        drafts.put(source.getTextName(), new Draft(amount, text, System.currentTimeMillis()));

        int targets = countPlayers();
        int online = source.getServer().getPlayerList().getPlayerCount();
        source.sendSuccess(() -> Component.literal("[사과보상] 아직 안 줬습니다 — 확인해 주세요").withStyle(ChatFormatting.GOLD), false);
        source.sendSuccess(() -> Component.literal("  한 사람당 " + String.format("%,d", amount) + " 잎 · 대상 " + targets
                + "명(지금 접속 " + online + "명) · 합계 " + String.format("%,d", amount * Math.max(0, targets)) + " 잎")
                .withStyle(ChatFormatting.YELLOW), false);
        source.sendSuccess(() -> Component.literal("  창에 보일 글: " + text).withStyle(ChatFormatting.GRAY), false);
        source.sendSuccess(() -> Component.literal("  맞으면 1분 안에 /사과보상 확인").withStyle(ChatFormatting.GREEN), false);

        // 게임 안에서 쳤으면 보일 창을 미리(잎은 안 줌)
        if (source.getPlayer() != null && ServerPlayNetworking.canSend(source.getPlayer(), Notice.TYPE)) {
            ServerPlayNetworking.send(source.getPlayer(), new Notice(0, amount, text, true));
        }
        return 1;
    }

    private int confirm(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack source = ctx.getSource();
        Draft draft = drafts.remove(source.getTextName());
        if (draft == null || System.currentTimeMillis() - draft.at() > DRAFT_MILLIS) {
            source.sendFailure(Component.literal("확인할 사과 보상이 없습니다. /사과보상 <잎> [내용] 부터 쳐 주세요."));
            return 0;
        }
        Issued issued = issue(draft.coins(), draft.message(), source.getTextName());
        if (issued == null) {
            source.sendFailure(Component.literal("사과 보상을 넣지 못했습니다. 서버 기록을 봐 주세요."));
            return 0;
        }
        source.sendSuccess(() -> Component.literal("[사과보상] #" + issued.id() + " — " + issued.targets() + "명에게 "
                + String.format("%,d", draft.coins()) + " 잎. 접속 중인 사람은 바로, 나머지는 다음 접속 때 받습니다.")
                .withStyle(ChatFormatting.GREEN), true);
        return issued.targets();
    }

    private int list(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack source = ctx.getSource();
        List<Component> lines = new ArrayList<>();
        SimpleDateFormat when = new SimpleDateFormat("MM-dd HH:mm");
        try (PreparedStatement statement = database.getConnection().prepareStatement("""
                SELECT a.id, a.coins, a.message, a.created_at,
                       (SELECT COUNT(*) FROM apology_due d WHERE d.apology_id = a.id AND d.given_at IS NOT NULL),
                       (SELECT COUNT(*) FROM apology_due d WHERE d.apology_id = a.id)
                FROM apology a ORDER BY a.id DESC LIMIT 10
                """);
             ResultSet rows = statement.executeQuery()) {
            while (rows.next()) {
                lines.add(Component.literal("#" + rows.getLong(1) + " " + when.format(new Date(rows.getLong(4)))
                                + " · " + String.format("%,d", rows.getLong(2)) + " 잎 · 받음 " + rows.getInt(5) + "/" + rows.getInt(6) + " · ")
                        .withStyle(ChatFormatting.YELLOW)
                        .append(Component.literal(rows.getString(3)).withStyle(ChatFormatting.GRAY)));
            }
        } catch (SQLException e) {
            ServerMod.LOGGER.error("사과 보상 목록을 읽지 못했습니다.", e);
            source.sendFailure(Component.literal("목록을 읽지 못했습니다."));
            return 0;
        }
        if (lines.isEmpty()) {
            source.sendSuccess(() -> Component.literal("[사과보상] 아직 준 적이 없습니다.").withStyle(ChatFormatting.GRAY), false);
            return 0;
        }
        source.sendSuccess(() -> Component.literal("[사과보상] 최근 " + lines.size() + "개 (받음 / 대상)").withStyle(ChatFormatting.GOLD), false);
        lines.forEach(line -> source.sendSuccess(() -> line, false));
        return lines.size();
    }

    /** 장부(players)에 있는 사람 수 — 전원 줄 때의 대상. 못 읽으면 -1. */
    public int countPlayers() {
        try (PreparedStatement statement = database.getConnection().prepareStatement("SELECT COUNT(*) FROM players");
             ResultSet rows = statement.executeQuery()) {
            return rows.next() ? rows.getInt(1) : 0;
        } catch (SQLException e) {
            return -1;
        }
    }

    /**
     * 서버 → 클라이언트: 사과 보상 창을 띄워라. {@code preview} 면 운영자 미리보기(잎은 안 줌).
     */
    public record Notice(long id, long coins, String message, boolean preview) implements CustomPacketPayload {

        public static final Type<Notice> TYPE = new Type<>(Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "apology_notice"));

        public static final StreamCodec<ByteBuf, Notice> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_LONG, Notice::id,
                ByteBufCodecs.VAR_LONG, Notice::coins,
                ByteBufCodecs.stringUtf8(MAX_MESSAGE * 4), Notice::message,
                ByteBufCodecs.BOOL, Notice::preview,
                Notice::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }
}
