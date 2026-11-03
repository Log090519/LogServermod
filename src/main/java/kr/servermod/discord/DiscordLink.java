package kr.servermod.discord;

import com.mojang.brigadier.CommandDispatcher;
import kr.servermod.ServerMod;
import kr.servermod.StartupLog;
import kr.servermod.database.Database;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;

import java.io.IOException;
import java.security.SecureRandom;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 디스코드 닉네임 연동(11-04 사용자 "멀티플레이 내에서 닉네임으로 보이는 게 아니라 디스코드 연동을 시켜서 디스코드 닉네임으로").
 *
 * <p><b>연동</b> — 상점 창 이름 꾸미기의 디스코드 칸에서 [연동하기] → 6자리 숫자(10분)를 받는다 → 디스코드의 연동 채널에 그 숫자를
 * 보내면 봇이 읽어 그 디스코드 계정과 짝짓는다. 숫자를 거치니 남의 디스코드를 사칭할 수 없다. 디스코드 계정 하나에 마크 계정 하나.
 *
 * <p><b>보이는 이름</b> — 그 디스코드 서버의 별명, 없으면 디스코드 표시 이름. 이모지 · 마크 서식 기호(§) 같은 건 빼고 16자까지({@link #clean}).
 * 채팅 · 머리 위 · 탭 목록 · 입장 문구는 이름 꾸미기({@code name.NameStyleManager})가, 순위판은 {@code ranking.RankingBoard} 가 이걸 본다.
 * 명령어 대상 · 귓속말은 마크 닉 그대로({@code getName} 은 안 건드린다) — 채팅 이름에 마우스를 올리면 마크 닉이 보인다(바닐라).
 * 디스코드에서 별명을 바꾸면 접속할 때 · 10분마다 따라 바뀐다.
 *
 * <p>디스코드에 묻는 건 따로 된 스레드에서({@link #io}) — 서버를 막지 않게. 결과는 서버 스레드로 넘겨 적용한다({@link #main}).
 * 디스코드 연결 · 설정은 {@link DiscordBot}.
 */
public final class DiscordLink {

    /** 연동 숫자가 살아 있는 시간. */
    static final long CODE_MILLIS = 10 * 60 * 1000L;
    /** 연동 채널을 볼 간격(숫자를 받은 사람이 있을 때만) — 5초. */
    private static final int POLL_TICKS = 100;
    /** 별명을 다시 볼 간격 — 10분. */
    private static final int REFRESH_TICKS = 20 * 60 * 10;
    /** 보이는 이름 최대 글자 수. */
    public static final int MAX_NAME = 16;

    private static final Pattern CODE = Pattern.compile("(?<!\\d)(\\d{6})(?!\\d)");

    private static DiscordLink instance;

    record Link(String discordId, String name) {
    }

    record Pending(UUID uuid, long created, long expires) {
    }

    /** 디스코드 글 번호(snowflake)에 든 작성 시각(밀리초). */
    static long timeOf(String snowflake) {
        try {
            return (Long.parseLong(snowflake) >> 22) + 1_420_070_400_000L;
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private final Database database;
    private final SecureRandom random = new SecureRandom();

    /** 연동된 사람 전부(몇십 명이라 메모리에). */
    private final Map<UUID, Link> links = new HashMap<>();
    /** 연동 숫자 → 받은 사람. */
    private final Map<String, Pending> pending = new HashMap<>();

    private DiscordBot.Settings settings = new DiscordBot.Settings("", "", "", "#마크-연동");
    private DiscordBot.Api api;
    private Executor io = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "LogServer-Discord");
        thread.setDaemon(true);
        return thread;
    });
    private Executor main = Runnable::run;

    /** 연동 채널에서 마지막으로 본 글 번호. 비면 아직 안 봤다 — 그땐 최근 글들을 보되 숫자를 받은 뒤에 쓴 글만 센다({@link #handle}). */
    private String lastMessage = "";
    private boolean polling;

    private MinecraftServer server;
    /** 보이는 이름이 바뀌었을 때(이름 꾸미기가 탭 목록 · 이름표를 다시 보낸다). */
    private Consumer<UUID> onNameChanged = uuid -> {
    };
    /** 접속한 사람 찾기(시험은 가짜 플레이어도 찾게 바꿔 끼운다). */
    private java.util.function.Function<UUID, ServerPlayer> online =
            uuid -> server == null ? null : server.getPlayerList().getPlayer(uuid);
    /** 마크 닉(접속 안 한 사람 — 디스코드 답글에 씀). */
    private java.util.function.Function<UUID, String> mcNames = UUID::toString;

    public DiscordLink(Database database) {
        this.database = database;
        instance = this;
    }

    public static DiscordLink instance() {
        return instance;
    }

    /** 연동된 사람의 보이는 이름. 연동 안 했으면 null(마크 닉을 쓴다). */
    public static String displayName(UUID uuid) {
        DiscordLink link = instance;
        Link found = link == null ? null : link.links.get(uuid);
        return found == null ? null : found.name();
    }

    public void onNameChanged(Consumer<UUID> listener) {
        this.onNameChanged = listener;
    }

    public void mcNames(java.util.function.Function<UUID, String> lookup) {
        this.mcNames = lookup;
    }

    public boolean enabled() {
        return settings.enabled() && api != null;
    }

    public String channelName() {
        return settings.channelName();
    }

    // =========================
    // 켜기
    // =========================

    public void onServerStarted(MinecraftServer server) {

        this.server = server;
        this.main = server::execute;
        createTable();
        loadLinks();

        settings = DiscordBot.load();
        api = settings.enabled() ? new DiscordBot.Http(settings.token()) : null;
        StartupLog.add("디스코드 닉네임 연동", settings.enabled() ? "켜짐 · 연동 " + links.size() + "명 · " + settings.channelName()
                : "꺼짐(봇 설정 없음 — " + DiscordBot.FILE.getFileName() + ")");
    }

    public void register() {
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> refresh(handler.getPlayer().getUUID()));
    }

    public void tick(MinecraftServer server) {

        if (!enabled()) {
            return;
        }

        long now = System.currentTimeMillis();
        pending.values().removeIf(each -> each.expires() < now);

        if (!pending.isEmpty() && server.getTickCount() % POLL_TICKS == 0) {
            poll();
        }

        if (server.getTickCount() % REFRESH_TICKS == 0) {
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                if (links.containsKey(player.getUUID())) {
                    refresh(player.getUUID());
                }
            }
        }
    }

    // =========================
    // 연동
    // =========================

    /** 연동 숫자를 받는다(이미 받은 게 살아 있으면 그것). 연동이 꺼져 있거나 이미 연동했으면 null. */
    public String requestCode(ServerPlayer player) {

        if (!enabled() || links.containsKey(player.getUUID())) {
            return null;
        }

        long now = System.currentTimeMillis();
        for (Map.Entry<String, Pending> each : pending.entrySet()) {
            if (each.getValue().uuid().equals(player.getUUID()) && each.getValue().expires() > now) {
                return each.getKey();
            }
        }

        String code;
        do {
            code = String.format("%06d", random.nextInt(1_000_000));
        } while (pending.containsKey(code));

        pending.put(code, new Pending(player.getUUID(), now, now + CODE_MILLIS));
        player.sendSystemMessage(Component.literal("[디스코드] ").withStyle(ChatFormatting.BLUE)
                .append(Component.literal("디스코드 " + settings.channelName() + " 채널에 이 숫자를 보내 주세요: ").withStyle(ChatFormatting.WHITE))
                .append(Component.literal(code).withStyle(ChatFormatting.YELLOW, ChatFormatting.BOLD))
                .append(Component.literal(" (10분)").withStyle(ChatFormatting.GRAY)));
        return code;
    }

    /** 지금 살아 있는 연동 숫자(창에 보여 줌). 없으면 빈 글자. */
    public String codeOf(UUID uuid) {
        long now = System.currentTimeMillis();
        return pending.entrySet().stream()
                .filter(each -> each.getValue().uuid().equals(uuid) && each.getValue().expires() > now)
                .map(Map.Entry::getKey).findFirst().orElse("");
    }

    /** 연동을 푼다 — 다시 마크 닉으로. 풀었으면 true. */
    public boolean unlink(UUID uuid) {

        if (links.remove(uuid) == null) {
            return false;
        }

        try (PreparedStatement statement = database.getConnection().prepareStatement(
                "DELETE FROM discord_links WHERE uuid = ?")) {
            statement.setString(1, uuid.toString());
            statement.executeUpdate();
        } catch (SQLException e) {
            ServerMod.LOGGER.error("디스코드 연동을 지우지 못했습니다: {}", uuid, e);
        }

        onNameChanged.accept(uuid);
        return true;
    }

    /** 연동 채널의 새 글을 본다(디스코드 스레드에서) → 숫자가 맞는 글은 서버 스레드에서 짝짓는다. */
    private void poll() {

        if (polling) {
            return;
        }
        polling = true;
        DiscordBot.Api current = api;
        String channel = settings.channelId();
        String after = lastMessage;

        io.execute(() -> {
            try {
                List<DiscordBot.Message> messages = current.messagesAfter(channel, after);
                main.execute(() -> {
                    polling = false;
                    handle(messages);
                });
            } catch (IOException | RuntimeException e) {
                main.execute(() -> polling = false);
                ServerMod.LOGGER.warn("디스코드 연동 채널을 읽지 못했습니다: {}", e.toString());
            }
        });
    }

    /** 새 글들(오래된 것부터) — 숫자가 살아 있는 연동 숫자와 맞고, 그 숫자를 받은 뒤(1분 여유)에 쓴 글이면 짝짓는다. */
    void handle(List<DiscordBot.Message> messages) {

        for (DiscordBot.Message message : messages) {

            lastMessage = message.id();

            if (message.bot()) {
                continue;
            }

            Matcher matcher = CODE.matcher(message.content());
            while (matcher.find()) {
                Pending found = pending.get(matcher.group(1));
                if (found != null && found.expires() > System.currentTimeMillis()
                        && timeOf(message.id()) >= found.created() - 60_000L) {
                    pending.remove(matcher.group(1));
                    claim(found.uuid(), message);
                    break;
                }
            }
        }
    }

    /** 이 디스코드 글쓴이와 짝짓는다 — 별명을 물어 이름을 정한다. */
    private void claim(UUID uuid, DiscordBot.Message message) {

        UUID other = owner(message.authorId());
        if (other != null && !other.equals(uuid)) {
            replyLater(message, "이 디스코드 계정은 이미 다른 마크 계정과 연동돼 있어요. 관리자에게 말해 주세요.");
            tell(uuid, Component.literal("[디스코드] 그 디스코드 계정은 이미 다른 마크 계정과 연동돼 있어요.").withStyle(ChatFormatting.RED));
            return;
        }

        DiscordBot.Api current = api;
        String guild = settings.guildId();

        io.execute(() -> {
            DiscordBot.Member member = null;
            try {
                member = current.member(guild, message.authorId());
            } catch (IOException | RuntimeException e) {
                ServerMod.LOGGER.warn("디스코드 별명을 읽지 못했습니다(표시 이름으로): {}", e.toString());
            }
            DiscordBot.Member got = member;
            main.execute(() -> {
                String name = pick(got, message.authorName());
                save(uuid, message.authorId(), name);
                String mcName = nameOf(uuid);
                replyLater(message, "✅ 마크 계정 " + mcName + " 와(과) 연동됐어요. 게임에서 \"" + (name == null ? mcName : name) + "\"(으)로 보여요.");
                tell(uuid, Component.literal("[디스코드] ").withStyle(ChatFormatting.BLUE)
                        .append(Component.literal("연동됐어요! 이제 \"" + (name == null ? mcName : name) + "\"(으)로 보여요.")
                                .withStyle(ChatFormatting.GREEN)));
                ServerMod.LOGGER.info("디스코드 연동: {} ↔ {}", mcName, name);
            });
        });
    }

    /** 별명을 다시 묻는다(접속할 때 · 10분마다) — 바뀌었으면 이름을 다시 알린다. 디스코드 서버를 나갔으면 그대로 둔다. */
    public void refresh(UUID uuid) {

        Link link = links.get(uuid);
        if (!enabled() || link == null) {
            return;
        }

        DiscordBot.Api current = api;
        String guild = settings.guildId();

        io.execute(() -> {
            try {
                DiscordBot.Member member = current.member(guild, link.discordId());
                if (member == null) {
                    return;
                }
                main.execute(() -> {
                    String name = pick(member, null);
                    Link now = links.get(uuid);
                    if (now != null && name != null && !name.equals(now.name())) {
                        save(uuid, now.discordId(), name);
                    }
                });
            } catch (IOException | RuntimeException e) {
                ServerMod.LOGGER.warn("디스코드 별명을 다시 읽지 못했습니다: {}", e.toString());
            }
        });
    }

    /** 이 서버 별명 → 표시 이름 → fallback 순으로, 정리해서. 다 비면 null. */
    static String pick(DiscordBot.Member member, String fallback) {
        String name = member == null ? null : clean(member.nick());
        if (name == null && member != null) {
            name = clean(member.name());
        }
        return name != null ? name : clean(fallback);
    }

    /**
     * 게임에 쓸 수 있게 정리 — 이모지(유니코드 기본 판 밖) · 이모지 모양 선택자 · 보이지 않는 글자 · 줄바꿈 · 마크 서식 기호(§)를 빼고,
     * 띄어쓰기를 하나로, {@link #MAX_NAME} 자까지. ★ ♥ ☀ 같은 기본 판 기호는 마크 글꼴에 있어 남긴다. 남는 게 없으면 null.
     */
    public static String clean(String raw) {

        if (raw == null) {
            return null;
        }

        StringBuilder out = new StringBuilder();
        raw.codePoints().forEach(cp -> {
            boolean drop = cp > 0xFFFF || cp == '§' || Character.isISOControl(cp)
                    || Character.getType(cp) == Character.FORMAT || Character.getType(cp) == Character.SURROGATE
                    || Character.getType(cp) == Character.PRIVATE_USE || cp >= 0xFE00 && cp <= 0xFE0F;
            if (!drop) {
                out.appendCodePoint(Character.isWhitespace(cp) ? ' ' : cp);
            }
        });

        String text = out.toString().replaceAll(" {2,}", " ").trim();
        if (text.codePointCount(0, text.length()) > MAX_NAME) {
            text = text.substring(0, text.offsetByCodePoints(0, MAX_NAME)).trim();
        }
        return text.isEmpty() ? null : text;
    }

    private void replyLater(DiscordBot.Message message, String text) {
        DiscordBot.Api current = api;
        String channel = settings.channelId();
        io.execute(() -> {
            try {
                current.reply(channel, message.id(), text);
            } catch (IOException | RuntimeException e) {
                ServerMod.LOGGER.warn("디스코드에 답하지 못했습니다: {}", e.toString());
            }
        });
    }

    private void tell(UUID uuid, Component message) {
        ServerPlayer player = online.apply(uuid);
        if (player != null) {
            player.sendSystemMessage(message);
        }
    }

    private String nameOf(UUID uuid) {
        ServerPlayer player = online.apply(uuid);
        if (player != null) {
            return player.getName().getString();
        }
        String name = mcNames.apply(uuid);
        return name == null ? uuid.toString() : name;
    }

    private UUID owner(String discordId) {
        return links.entrySet().stream().filter(each -> each.getValue().discordId().equals(discordId))
                .map(Map.Entry::getKey).findFirst().orElse(null);
    }

    // =========================
    // DB
    // =========================

    private void save(UUID uuid, String discordId, String name) {

        links.put(uuid, new Link(discordId, name));

        try (PreparedStatement statement = database.getConnection().prepareStatement("""
                INSERT INTO discord_links (uuid, discord_id, name, linked_at) VALUES (?, ?, ?, ?)
                ON CONFLICT (uuid) DO UPDATE SET discord_id = excluded.discord_id, name = excluded.name
                """)) {
            statement.setString(1, uuid.toString());
            statement.setString(2, discordId);
            statement.setString(3, name);
            statement.setLong(4, System.currentTimeMillis());
            statement.executeUpdate();
        } catch (SQLException e) {
            ServerMod.LOGGER.error("디스코드 연동을 적지 못했습니다: {}", uuid, e);
        }

        onNameChanged.accept(uuid);
    }

    private void loadLinks() {

        links.clear();

        try (PreparedStatement statement = database.getConnection().prepareStatement(
                "SELECT uuid, discord_id, name FROM discord_links");
             ResultSet result = statement.executeQuery()) {
            while (result.next()) {
                links.put(UUID.fromString(result.getString("uuid")),
                        new Link(result.getString("discord_id"), result.getString("name")));
            }
        } catch (SQLException | IllegalArgumentException e) {
            ServerMod.LOGGER.error("디스코드 연동 기록을 읽지 못했습니다.", e);
        }
    }

    private void createTable() {
        try (PreparedStatement statement = database.getConnection().prepareStatement("""
                CREATE TABLE IF NOT EXISTS discord_links (
                    uuid TEXT PRIMARY KEY,
                    discord_id TEXT NOT NULL,
                    name TEXT,
                    linked_at INTEGER NOT NULL
                )
                """)) {
            statement.executeUpdate();
        } catch (SQLException e) {
            ServerMod.LOGGER.error("디스코드 연동 표를 만들지 못했습니다.", e);
        }
    }

    // =========================
    // 관리자 명령
    // =========================

    public void registerCommand(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("디스코드연동")
                .requires(source -> source.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER))
                .then(Commands.literal("정보").executes(ctx -> {
                    ctx.getSource().sendSuccess(() -> Component.literal("[디스코드 연동] " + (enabled() ? "켜짐" : "꺼짐(봇 설정 없음)")
                            + " · 연동 " + links.size() + "명 · 채널 " + settings.channelName() + " · 기다리는 숫자 " + pending.size() + "개")
                            .withStyle(ChatFormatting.GREEN), false);
                    return 1;
                }))
                .then(Commands.literal("해제").then(Commands.argument("플레이어", EntityArgument.player()).executes(ctx -> {
                    ServerPlayer target = EntityArgument.getPlayer(ctx, "플레이어");
                    boolean done = unlink(target.getUUID());
                    ctx.getSource().sendSuccess(() -> Component.literal("[디스코드 연동] " + target.getName().getString()
                            + (done ? " 님의 연동을 풀었습니다." : " 님은 연동돼 있지 않아요.")).withStyle(ChatFormatting.GREEN), true);
                    return done ? 1 : 0;
                })))
                .then(Commands.literal("새로고침").executes(ctx -> {
                    for (ServerPlayer player : ctx.getSource().getServer().getPlayerList().getPlayers()) {
                        refresh(player.getUUID());
                    }
                    ctx.getSource().sendSuccess(() -> Component.literal("[디스코드 연동] 접속한 사람들의 별명을 다시 묻습니다.")
                            .withStyle(ChatFormatting.GREEN), false);
                    return 1;
                })));
    }

    // =========================
    // 시험
    // =========================

    /** 시험 — 가짜 디스코드로 바꿔 끼우고 바로바로(같은 스레드) 돌린다. players = 가짜 플레이어들. 돌려받은 것으로 되돌린다. */
    public Runnable swapForTest(DiscordBot.Api fake, List<ServerPlayer> players) {
        java.util.function.Function<UUID, ServerPlayer> oldOnline = online;
        online = uuid -> players.stream().filter(each -> each.getUUID().equals(uuid)).findFirst()
                .orElseGet(() -> oldOnline.apply(uuid));
        DiscordBot.Settings oldSettings = settings;
        DiscordBot.Api oldApi = api;
        Executor oldIo = io;
        Executor oldMain = main;
        String oldLast = lastMessage;
        settings = new DiscordBot.Settings("test", "1", "2", "#시험-연동");
        api = fake;
        io = Runnable::run;
        main = Runnable::run;
        lastMessage = "";
        return () -> {
            settings = oldSettings;
            api = oldApi;
            io = oldIo;
            main = oldMain;
            lastMessage = oldLast;
            online = oldOnline;
            polling = false;
        };
    }

    /** 시험 — 연동 채널을 지금 한 번 본다. */
    public void pollNow() {
        poll();
    }
}
