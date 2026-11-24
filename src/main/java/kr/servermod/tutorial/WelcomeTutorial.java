package kr.servermod.tutorial;

import io.netty.buffer.ByteBuf;
import kr.servermod.ServerMod;
import kr.servermod.database.Database;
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
import net.minecraft.server.level.ServerPlayer;

import com.mojang.brigadier.CommandDispatcher;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.UUID;

/**
 * <b>11-04 부터 처음 들어오면 이 창 대신 "튜토리얼 시작 / 건너뛰기"를 묻는다</b>({@link Offer} → 클라이언트 {@code TutorialOfferScreen}
 * → {@link Choice}, DB {@code tutorial_offer} — 사용자 "모두에게 한 번씩"이라 예전에 이 창을 본 사람도 한 번 묻는다). 시작하면
 * {@link TutorialRun}. 아래 설명 창(7장)은 {@code /튜토리얼 설명} 다시 보기로만 남았다({@code /튜토리얼} 은 11-12 부터 무대를 연다).
 *
 * <p>(옛 설명) 서버에 처음 들어온 사람에게 튜토리얼 창을 한 번 띄운다(10-22 사용자 "멀티서버 처음 들어왔을 때 튜토리얼을 띄우게" — 초안).
 *
 * <p>글은 클라이언트 창({@code client/TutorialScreen})에 있고 서버는 "열어라"({@link Open})만 보낸다. 끝까지 보거나
 * 건너뛰면 클라이언트가 "봤음"({@link Done})을 보내고, 그때 DB {@code tutorial_seen} 에 적는다 — 보다가 끊기면 다음 접속
 * 때 다시 뜬다. 다시 보기는 {@code /튜토리얼 설명}. DB 에 적으니 11-01 오픈 초기화 때 모두 한 번 더 보게 된다.
 *
 * <p>우리 모드가 없는 클라이언트(가짜 플레이어 포함)는 받을 수 없으니 건너뛴다.
 */
public final class WelcomeTutorial {

    private final Database database;

    public WelcomeTutorial(Database database) {
        this.database = database;
    }

    public void onServerStarted() {

        String sql = """
                CREATE TABLE IF NOT EXISTS tutorial_seen (
                    uuid TEXT PRIMARY KEY,
                    seen_at INTEGER NOT NULL
                )
                """;

        try (PreparedStatement statement = database.getConnection().prepareStatement(sql)) {
            statement.executeUpdate();
        } catch (SQLException e) {
            ServerMod.LOGGER.error("tutorial_seen 테이블을 만들지 못했습니다.", e);
        }

        try (PreparedStatement statement = database.getConnection().prepareStatement("""
                CREATE TABLE IF NOT EXISTS tutorial_offer (
                    uuid TEXT PRIMARY KEY,
                    started INTEGER NOT NULL,
                    at INTEGER NOT NULL
                )
                """)) {
            statement.executeUpdate();
        } catch (SQLException e) {
            ServerMod.LOGGER.error("tutorial_offer 테이블을 만들지 못했습니다.", e);
        }
    }

    public void register() {

        // 처음(이 표에 없으면) — 시작 / 건너뛰기를 묻는다. 고르기 전에 끊기면 다음 접속 때 다시
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            ServerPlayer player = handler.getPlayer();
            if (!offered(player.getUUID()) && ServerPlayNetworking.canSend(player, Offer.TYPE)) {
                ServerPlayNetworking.send(player, Offer.INSTANCE);
            }
        });

        ServerPlayNetworking.registerGlobalReceiver(Choice.TYPE, (payload, context) -> {
            ServerPlayer player = context.player();
            if (offered(player.getUUID())) {
                return;
            }
            markOffered(player.getUUID(), payload.start());
            ServerMod.LOGGER.info("{} 님이 {}.", player.getName().getString(), payload.start() ? "튜토리얼 시작을 골랐습니다" : "튜토리얼을 건너뛰었습니다");
            // /튜토리얼 과 같은 길로(11-16) — 고르기를 미뤄 두었다가 위험할 때(불 · 낙하) 보내면 비상 탈출이 됐다
            if (payload.start()) {
                stage(player);
            }
        });

        ServerPlayNetworking.registerGlobalReceiver(Done.TYPE, (payload, context) -> {
            markSeen(context.player().getUUID());
            ServerMod.LOGGER.info("{} 님이 튜토리얼을 봤습니다.", context.player().getName().getString());
        });
    }

    /** 시작 / 건너뛰기를 이미 골랐는지. 못 읽으면 고른 것으로(DB 가 고장 났다고 들어올 때마다 묻지 않게). */
    public boolean offered(UUID uuid) {

        try (PreparedStatement statement = database.getConnection()
                .prepareStatement("SELECT 1 FROM tutorial_offer WHERE uuid = ?")) {
            statement.setString(1, uuid.toString());
            try (ResultSet rows = statement.executeQuery()) {
                return rows.next();
            }
        } catch (SQLException e) {
            ServerMod.LOGGER.error("튜토리얼 고른 기록을 읽지 못했습니다: {}", uuid, e);
            return true;
        }
    }

    public void markOffered(UUID uuid, boolean started) {

        try (PreparedStatement statement = database.getConnection().prepareStatement(
                "INSERT OR IGNORE INTO tutorial_offer (uuid, started, at) VALUES (?, ?, ?)")) {
            statement.setString(1, uuid.toString());
            statement.setInt(2, started ? 1 : 0);
            statement.setLong(3, System.currentTimeMillis());
            statement.executeUpdate();
        } catch (SQLException e) {
            ServerMod.LOGGER.error("튜토리얼 고른 기록을 쓰지 못했습니다: {}", uuid, e);
        }
    }

    /** 다음 접속 때 다시 묻게(관리자 {@code /튜토리얼무대 다시묻기}). */
    public void forgetOffer(UUID uuid) {

        try (PreparedStatement statement = database.getConnection()
                .prepareStatement("DELETE FROM tutorial_offer WHERE uuid = ?")) {
            statement.setString(1, uuid.toString());
            statement.executeUpdate();
        } catch (SQLException e) {
            ServerMod.LOGGER.error("튜토리얼 고른 기록을 지우지 못했습니다: {}", uuid, e);
        }
    }

    public void registerCommand(CommandDispatcher<CommandSourceStack> dispatcher) {

        // 관리자 — 튜토리얼 무대(11-04)
        dispatcher.register(Commands.literal("튜토리얼무대")
                .requires(source -> source.permissions().hasPermission(
                        net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER))
                .then(Commands.literal("시작").executes(ctx -> {
                    ServerPlayer player = ctx.getSource().getPlayerOrException();
                    return TutorialRun.instance() != null && TutorialRun.instance().start(player) ? 1 : 0;
                }))
                .then(Commands.literal("끝").executes(ctx -> {
                    ServerPlayer player = ctx.getSource().getPlayerOrException();
                    if (TutorialRun.instance() != null) {
                        TutorialRun.instance().finish(player, false);
                    }
                    return 1;
                }))
                .then(Commands.literal("다시짓기").executes(ctx -> {
                    var stage = ctx.getSource().getServer().getLevel(TutorialStage.KEY);
                    if (stage == null) {
                        ctx.getSource().sendFailure(Component.literal("튜토리얼 무대 월드가 없습니다."));
                        return 0;
                    }
                    TutorialStage.build(stage);
                    ctx.getSource().sendSuccess(() -> Component.literal("[튜토리얼무대] 다시 지었습니다.")
                            .withStyle(ChatFormatting.GREEN), true);
                    return 1;
                }))
                .then(Commands.literal("다시묻기")
                        .then(Commands.argument("플레이어", net.minecraft.commands.arguments.EntityArgument.player())
                                .executes(ctx -> {
                                    ServerPlayer target = net.minecraft.commands.arguments.EntityArgument.getPlayer(ctx, "플레이어");
                                    forgetOffer(target.getUUID());
                                    ctx.getSource().sendSuccess(() -> Component.literal("[튜토리얼무대] " + target.getName().getString()
                                            + " 님에게 다음 접속 때 다시 묻습니다.").withStyle(ChatFormatting.GREEN), true);
                                    return 1;
                                }))));
        // /튜토리얼 — 튜토리얼 무대를 다시 연다(11-12 사용자 "/튜토리얼 하면 무대까지 다시 여는 거로"). 예전 설명 창은 /튜토리얼 설명
        dispatcher.register(Commands.literal("튜토리얼")
                .executes(ctx -> stage(ctx.getSource().getPlayerOrException()) ? 1 : 0)
                .then(Commands.literal("설명").executes(ctx -> {
                    ServerPlayer player = ctx.getSource().getPlayerOrException();
                    if (!open(player, false)) {
                        ctx.getSource().sendFailure(Component.literal("서버 모드팩으로 들어와야 볼 수 있습니다.").withStyle(ChatFormatting.RED));
                        return 0;
                    }
                    return 1;
                })));
    }

    /**
     * {@code /튜토리얼} — 무대로. 위험한 순간(피해 직후 · 불 · 공중 · 몬스터 곁)엔 안 연다 — 아무 때나 열리면 비상 탈출이 된다
     * ({@link kr.servermod.plot.PlotManager#dangerOf}, 부지 들어가기와 같은 조건). 나머지 막는 조건(원정 · 대결장 · 부지 · 이미 무대)은
     * {@link TutorialRun#start} 가 본다. 시험이 바로 부른다.
     */
    public static boolean stage(ServerPlayer player) {
        TutorialRun run = TutorialRun.instance();
        if (run == null) {
            player.sendSystemMessage(Component.literal("튜토리얼 무대를 찾지 못했습니다.").withStyle(ChatFormatting.RED));
            return false;
        }
        String danger = kr.servermod.plot.PlotManager.dangerOf(player);
        if (danger != null) {
            player.sendSystemMessage(Component.literal(danger.replace("갈 수", "튜토리얼을 열 수"))
                    .withStyle(ChatFormatting.RED));
            kr.servermod.gui.Sounds.deny(player);
            return false;
        }
        return run.start(player);
    }

    /** 창을 열라고 보낸다. 받을 수 없는 클라이언트면 false. */
    public boolean open(ServerPlayer player, boolean first) {
        if (!ServerPlayNetworking.canSend(player, Open.TYPE)) {
            return false;
        }
        ServerPlayNetworking.send(player, new Open(first));
        return true;
    }

    public boolean hasSeen(UUID uuid) {

        try (PreparedStatement statement = database.getConnection()
                .prepareStatement("SELECT 1 FROM tutorial_seen WHERE uuid = ?")) {
            statement.setString(1, uuid.toString());
            try (ResultSet rows = statement.executeQuery()) {
                return rows.next();
            }
        } catch (SQLException e) {
            // 못 읽으면 본 것으로 — DB 가 고장 났다고 들어올 때마다 창이 뜨는 것보다 낫다
            ServerMod.LOGGER.error("튜토리얼 기록을 읽지 못했습니다: {}", uuid, e);
            return true;
        }
    }

    public void markSeen(UUID uuid) {

        try (PreparedStatement statement = database.getConnection()
                .prepareStatement("INSERT OR IGNORE INTO tutorial_seen (uuid, seen_at) VALUES (?, ?)")) {
            statement.setString(1, uuid.toString());
            statement.setLong(2, System.currentTimeMillis());
            statement.executeUpdate();
        } catch (SQLException e) {
            ServerMod.LOGGER.error("튜토리얼 기록을 쓰지 못했습니다: {}", uuid, e);
        }
    }

    /** 시험용 — 본 기록을 지워 다음 접속 때 다시 뜨게. */
    public void forget(UUID uuid) {

        try (PreparedStatement statement = database.getConnection()
                .prepareStatement("DELETE FROM tutorial_seen WHERE uuid = ?")) {
            statement.setString(1, uuid.toString());
            statement.executeUpdate();
        } catch (SQLException e) {
            ServerMod.LOGGER.error("튜토리얼 기록을 지우지 못했습니다: {}", uuid, e);
        }
    }

    /** 서버 → 클라이언트: 튜토리얼 창을 열어라. {@code first} 는 처음 들어와서 저절로 뜬 것(창이 "봤음"을 돌려보낸다). */
    public record Open(boolean first) implements CustomPacketPayload {

        public static final Type<Open> TYPE = new Type<>(Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "tutorial_open"));

        public static final StreamCodec<ByteBuf, Open> CODEC = ByteBufCodecs.BOOL.map(Open::new, Open::first);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** 서버 → 클라이언트: "튜토리얼을 시작할지 물어라"(처음 들어왔을 때 한 번). 빈 신호. */
    public record Offer() implements CustomPacketPayload {

        public static final Offer INSTANCE = new Offer();

        public static final Type<Offer> TYPE = new Type<>(Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "tutorial_offer"));

        public static final StreamCodec<ByteBuf, Offer> CODEC = StreamCodec.unit(INSTANCE);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** 클라이언트 → 서버: 시작(true) / 건너뛰기(false). */
    public record Choice(boolean start) implements CustomPacketPayload {

        public static final Type<Choice> TYPE = new Type<>(Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "tutorial_choice"));

        public static final StreamCodec<ByteBuf, Choice> CODEC = ByteBufCodecs.BOOL.map(Choice::new, Choice::start);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** 클라이언트 → 서버: 끝까지 봤거나 건너뛰었다. 담을 것이 없어 빈 신호다. */
    public record Done() implements CustomPacketPayload {

        public static final Done INSTANCE = new Done();

        public static final Type<Done> TYPE = new Type<>(Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "tutorial_done"));

        public static final StreamCodec<ByteBuf, Done> CODEC = StreamCodec.unit(INSTANCE);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }
}
