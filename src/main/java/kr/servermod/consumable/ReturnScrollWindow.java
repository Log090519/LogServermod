package kr.servermod.consumable;

import io.netty.buffer.ByteBuf;
import kr.servermod.ServerMod;
import kr.servermod.gui.Sounds;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 귀환 주문서 창 — 서버 쪽. 상자 창({@link ReturnScrollGui}) 대신 직접 그린 창으로(10-12 사용자: 남은 상자 창 "싹다").
 * 모양은 클라이언트 {@code ReturnScrollScreen}. 침대를 저장해 둔 사람이 주문서를 우클릭하면 열린다(없으면 창 없이 바로 스폰).
 *
 * <p>다른 새 창과 같은 규칙: 열 때마다 창 번호를 새로 주고 지난 창의 누름은 버린다. 고르면 그 창은 끝이다(한 창에서 한
 * 번만). 귀환은 상자 창과 같은 함수({@link ReturnScrollManager#start})라 안내·소리가 같다. 주문서는 어디서나 쓰니
 * "연 자리 근처" 조건은 없다. 우리 모드가 없는 클라이언트(가짜 플레이어 포함)면 열지 않고 부르는 쪽이 상자 창을 연다.
 */
public final class ReturnScrollWindow {

    private static final Map<UUID, Integer> SESSIONS = new HashMap<>();
    private static int nextId = 1;

    private static ReturnScrollManager manager;

    private ReturnScrollWindow() {
    }

    public static void init(ReturnScrollManager scrolls) {
        manager = scrolls;
    }

    /** 주문서 우클릭(침대가 있을 때) — 새 창을 연다. 못 열면 false(부르는 쪽이 상자 창으로). */
    public static boolean open(ServerPlayer player) {

        if (manager == null || !ServerPlayNetworking.canSend(player, Payload.TYPE)) {
            return false;
        }

        // 진짜 상자 창이 열려 있을 때만 닫는다(닫기를 보내면 마우스가 가운데로 튄다, 0.7.9)
        if (player.containerMenu != player.inventoryMenu) {
            player.closeContainer();
        }
        int session = begin(player);
        Sounds.click(player);
        ServerPlayNetworking.send(player, new Payload(session, manager.hasBed(player)));

        return true;
    }

    /** 창을 연 것으로 적고 창 번호를 돌려준다. 시험은 신호 없이 여기부터 부른다. */
    public static int begin(ServerPlayer player) {
        int session = nextId++;
        SESSIONS.put(player.getUUID(), session);
        return session;
    }

    /** 나갈 때 — 남겨 두면 다시 들어와 옛 창 번호로 누를 수 있다. */
    public static void forget(ServerPlayer player) {
        SESSIONS.remove(player.getUUID());
    }

    /** 클라이언트가 고른 것. 서버 스레드에서 돈다. 고르거나 닫으면 그 창은 끝. */
    public static void handle(ServerPlayer player, Action action) {

        Integer session = SESSIONS.get(player.getUUID());

        // 닫힌 창이나 지난 창의 신호
        if (session == null || session != action.session() || manager == null) {
            return;
        }

        SESSIONS.remove(player.getUUID());

        switch (action.action()) {
            // 침대가 없거나 주문서가 없으면 start 가 상자 창과 같은 안내를 한다
            case Action.SPAWN -> manager.start(player, ReturnScrollManager.Destination.SPAWN);
            case Action.BED -> manager.start(player, ReturnScrollManager.Destination.BED);
            default -> {
            }
        }
    }

    /** 귀환하는 중인지 — 시험이 본다. */
    public static boolean casting(ServerPlayer player) {
        return manager != null && manager.casting(player);
    }

    /** 서버 → 클라이언트: 창을 연다. 고를 곳은 스폰 · 침대 둘이라 침대가 있는지만 담는다. */
    public record Payload(int session, boolean hasBed) implements CustomPacketPayload {

        public static final Type<Payload> TYPE =
                new Type<>(Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "return_scroll_window"));

        public static final StreamCodec<ByteBuf, Payload> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Payload::session,
                ByteBufCodecs.BOOL, Payload::hasBed,
                Payload::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** 클라이언트 → 서버: 고른 곳(스폰 · 침대) 또는 창 닫음. 침대가 있는지는 서버가 다시 본다. */
    public record Action(int session, int action) implements CustomPacketPayload {

        public static final int SPAWN = 0;
        public static final int BED = 1;
        public static final int CLOSE = 2;

        public static final Type<Action> TYPE =
                new Type<>(Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "return_scroll_action"));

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
