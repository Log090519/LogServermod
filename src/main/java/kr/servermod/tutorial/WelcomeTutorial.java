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
 * 서버에 처음 들어온 사람에게 튜토리얼 창을 한 번 띄운다(10-22 사용자 "멀티서버 처음 들어왔을 때 튜토리얼을 띄우게" — 초안).
 *
 * <p>글은 클라이언트 창({@code client/TutorialScreen})에 있고 서버는 "열어라"({@link Open})만 보낸다. 끝까지 보거나
 * 건너뛰면 클라이언트가 "봤음"({@link Done})을 보내고, 그때 DB {@code tutorial_seen} 에 적는다 — 보다가 끊기면 다음 접속
 * 때 다시 뜬다. 다시 보기는 {@code /튜토리얼}. DB 에 적으니 11-01 오픈 초기화 때 모두 한 번 더 보게 된다.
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
    }

    public void register() {

        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            ServerPlayer player = handler.getPlayer();
            if (!hasSeen(player.getUUID())) {
                open(player, true);
            }
        });

        ServerPlayNetworking.registerGlobalReceiver(Done.TYPE, (payload, context) -> {
            markSeen(context.player().getUUID());
            ServerMod.LOGGER.info("{} 님이 튜토리얼을 봤습니다.", context.player().getName().getString());
        });
    }

    public void registerCommand(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("튜토리얼").executes(ctx -> {
            ServerPlayer player = ctx.getSource().getPlayerOrException();
            if (!open(player, false)) {
                ctx.getSource().sendFailure(Component.literal("서버 모드팩으로 들어와야 볼 수 있어요.").withStyle(ChatFormatting.RED));
                return 0;
            }
            return 1;
        }));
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
