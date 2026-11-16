package kr.servermod.event;

import io.netty.buffer.ByteBuf;
import kr.servermod.ServerMod;
import kr.servermod.gui.Sounds;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 선장 창 — 서버 쪽({@link VoyageEvent}). 마을 선장이면 "승선", 요트 선장이면 "하선" 단추 하나. 모양은 클라이언트
 * {@code VoyageScreen}. 다른 새 창과 같은 규칙: 열 때마다 창 번호를 새로 주고 지난 창의 누름은 버리며, 한 창에서 한 번만 고른다.
 * 되는지는 누를 때 서버가 다시 본다(창에 보인 남은 시간은 안내일 뿐).
 */
public final class VoyageWindow {

    /** 연 자리에서 이만큼(블록) 안에서만 누름을 받는다 — 다른 창과 같다. */
    static final double REACH = 8.0;

    /**
     * 연 창 — 번호 · 요트 선장인지 · 연 월드와 자리. 11-16 전엔 자리를 안 적어서, 창을 열어 둔 채(고친 클라이언트) 어디서든
     * "승선 · 하선"을 보내면 바다 · 마을로 순간이동됐다(위험할 때 탈출, 무대 · 부지 · 원정 · 대결장 빠져나가기).
     */
    private record Session(int id, boolean yacht, ResourceKey<Level> level, Vec3 origin) {
    }

    private static final Map<UUID, Session> SESSIONS = new HashMap<>();
    private static int nextId = 1;

    private static VoyageEvent event;

    private VoyageWindow() {
    }

    public static void init(VoyageEvent voyage) {
        event = voyage;
    }

    /** 시험이 쓴다. */
    public static VoyageEvent event() {
        return event;
    }

    /** 선장 우클릭 — 새 창을 연다. 못 열면 false(부르는 쪽이 바로 처리한다). */
    public static boolean open(ServerPlayer player, VoyageEvent voyage, boolean yacht) {

        if (!ServerPlayNetworking.canSend(player, Payload.TYPE)) {
            return false;
        }

        event = voyage;
        if (player.containerMenu != player.inventoryMenu) {
            player.closeContainer();
        }
        int session = begin(player, yacht);
        Sounds.click(player);
        ServerPlayNetworking.send(player, payload(player, session, yacht));
        return true;
    }

    /** 창에 보일 것 — 단추를 누를 수 있는지와 남은 초. */
    public static Payload payload(ServerPlayer player, int session, boolean yacht) {
        if (yacht) {
            int left = event.leaveSecondsLeft(player);
            return new Payload(session, true, left == 0, left);
        }
        boolean open = event.boardingOpen() && !event.isBoarded(player);
        return new Payload(session, false, open, event.boardingSecondsLeft());
    }

    /** 창을 연 것으로 적고 창 번호를 돌려준다. 시험은 신호 없이 여기부터 부른다. */
    public static int begin(ServerPlayer player, boolean yacht) {
        int session = nextId++;
        SESSIONS.put(player.getUUID(), new Session(session, yacht, player.level().dimension(), player.position()));
        return session;
    }

    /** 나갈 때 — 남겨 두면 다시 들어와 옛 창 번호로 누를 수 있다. */
    public static void forget(ServerPlayer player) {
        SESSIONS.remove(player.getUUID());
    }

    /** 클라이언트가 누른 것. 서버 스레드에서 돈다. 누르거나 닫으면 그 창은 끝. */
    public static void handle(ServerPlayer player, Action action) {

        Session session = SESSIONS.get(player.getUUID());

        if (session == null || session.id() != action.session() || event == null) {
            return;
        }

        SESSIONS.remove(player.getUUID());

        if (action.action() == Action.GO) {
            if (!near(player, session)) {
                Sounds.deny(player);
                return;
            }
            VoyageEvent.Result result = session.yacht() ? event.leave(player) : event.board(player);
            event.tell(player, result, session.yacht());
        }
    }

    private static boolean near(ServerPlayer player, Session session) {
        return player.level().dimension() == session.level()
                && player.position().distanceToSqr(session.origin()) <= REACH * REACH;
    }

    /**
     * 서버 → 클라이언트: 창을 연다.
     *
     * @param yacht   요트 선장(하선)인지, 마을 선장(승선)인지
     * @param canGo   지금 단추를 누를 수 있는지
     * @param seconds 승선이면 닫히기까지, 하선이면 할 수 있기까지 남은 초
     */
    public record Payload(int session, boolean yacht, boolean canGo, int seconds) implements CustomPacketPayload {

        public static final Type<Payload> TYPE =
                new Type<>(Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "voyage_window"));

        public static final StreamCodec<ByteBuf, Payload> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Payload::session,
                ByteBufCodecs.BOOL, Payload::yacht,
                ByteBufCodecs.BOOL, Payload::canGo,
                ByteBufCodecs.VAR_INT, Payload::seconds,
                Payload::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** 클라이언트 → 서버: 승선 · 하선을 눌렀거나 창을 닫았다. */
    public record Action(int session, int action) implements CustomPacketPayload {

        public static final int GO = 0;
        public static final int CLOSE = 1;

        public static final Type<Action> TYPE =
                new Type<>(Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "voyage_action"));

        public static final StreamCodec<ByteBuf, Action> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Action::session,
                ByteBufCodecs.VAR_INT, Action::action,
                Action::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }
}
