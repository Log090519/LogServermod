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
 * 크리스마스 트리 창 — 서버 쪽. 상자 창({@link ChristmasTreeGui}) 대신 직접 그린 창으로(10-12 사용자: 남은 상자 창 "싹다").
 * 모양은 클라이언트 {@code TreeScreen}. 트리를 누르거나 {@code /트리}.
 *
 * <p>다른 새 창과 같은 규칙: 열 때마다 창 번호를 새로 주고 지난 창의 누름은 버린다. 기부는 연 자리에서 {@link #REACH}
 * 안에서만. 기부는 상자 창과 같은 함수({@link ChristmasTree#donate} · {@link ChristmasTreeGui#report})라 안내·소리가 같다.
 * 단계 표 · 기부 단추 금액 · 칭호 기준은 공용 코드라 클라이언트가 {@link ChristmasTree} 에서 직접 읽는다. 우리 모드가 없는
 * 클라이언트(가짜 플레이어 포함)면 열지 않고 부르는 쪽이 상자 창을 연다.
 */
public final class TreeWindow {

    /** 연 자리에서 이만큼(블록) 안에서만 누름을 받는다 — 다른 창과 같다. */
    static final double REACH = 8.0;

    private record Session(int id, ResourceKey<Level> level, Vec3 origin) {
    }

    private static final Map<UUID, Session> SESSIONS = new HashMap<>();
    private static int nextId = 1;

    private static ChristmasTree tree;

    private TreeWindow() {
    }

    public static void init(ChristmasTree christmasTree) {
        tree = christmasTree;
    }

    /** 트리 클릭 · {@code /트리} — 새 창을 연다. 못 열면 false(부르는 쪽이 상자 창으로). 방울 소리는 부르는 쪽이 낸다. */
    public static boolean open(ServerPlayer player) {

        if (tree == null || !ServerPlayNetworking.canSend(player, Payload.TYPE)) {
            return false;
        }

        if (player.containerMenu != player.inventoryMenu) {
            player.closeContainer();
        }
        int session = begin(player);
        ServerPlayNetworking.send(player, payload(player, session, true));

        return true;
    }

    /** 창을 연 것으로 적고 창 번호를 돌려준다. 시험은 신호 없이 여기부터 부른다. */
    public static int begin(ServerPlayer player) {
        Session session = new Session(nextId++, player.level().dimension(), player.position());
        SESSIONS.put(player.getUUID(), session);
        return session.id();
    }

    /** 나갈 때 — 남겨 두면 다시 들어와 옛 창 번호로 누를 수 있다. */
    public static void forget(ServerPlayer player) {
        SESSIONS.remove(player.getUUID());
    }

    /** 클라이언트가 누른 것. 서버 스레드에서 돈다. 기부를 누르면 새 값을 보낸다. */
    public static void handle(ServerPlayer player, Action action) {

        UUID uuid = player.getUUID();
        Session session = SESSIONS.get(uuid);

        // 닫힌 창이나 지난 창의 신호
        if (session == null || session.id() != action.session() || tree == null) {
            return;
        }

        if (action.action() == Action.CLOSE) {
            SESSIONS.remove(uuid);
            return;
        }

        int index = action.index();
        if (action.action() == Action.DONATE && index >= 0 && index < ChristmasTree.DONATE_STEPS.length
                && near(player, session)) {
            // 된 것은 트리가 알리고, 안 된 것만 상자 창과 같은 안내
            ChristmasTreeGui.report(player, tree.donate(player, ChristmasTree.DONATE_STEPS[index]));
        } else {
            Sounds.deny(player);
        }

        ServerPlayNetworking.send(player, payload(player, session.id(), false));
    }

    private static boolean near(ServerPlayer player, Session session) {
        return player.level().dimension() == session.level()
                && player.position().distanceToSqr(session.origin()) <= REACH * REACH;
    }

    /** 창에 그릴 것 전부. 시험도 이걸 직접 본다. */
    public static Payload payload(ServerPlayer player, int session, boolean open) {
        ChristmasTree.Donor first = tree.santa();
        return new Payload(session, open, tree.total(), tree.open(), tree.coins(player), tree.donated(player.getUUID()),
                first == null ? "" : first.name(), first == null ? 0 : first.amount());
    }

    /**
     * 서버 → 클라이언트: 트리 창. {@code open} 이면 새로 열고, 아니면 열려 있는 창의 값만 바꾼다(기부한 뒤마다).
     *
     * @param total    모두의 기부 · {@code donating} 아직 기부를 받는지(12월 25일까지)
     * @param coins    내 잎 · {@code mine} 내가 지금까지 낸 것
     * @param topName  기부 1등 이름(없으면 빈 글) · {@code topAmount} 그 사람이 낸 것 — [산타] 칭호(10-14)
     */
    public record Payload(int session, boolean open, long total, boolean donating, long coins, long mine,
                          String topName, long topAmount) implements CustomPacketPayload {

        public static final Type<Payload> TYPE =
                new Type<>(Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "tree_window"));

        public static final StreamCodec<ByteBuf, Payload> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Payload::session,
                ByteBufCodecs.BOOL, Payload::open,
                ByteBufCodecs.VAR_LONG, Payload::total,
                ByteBufCodecs.BOOL, Payload::donating,
                ByteBufCodecs.VAR_LONG, Payload::coins,
                ByteBufCodecs.VAR_LONG, Payload::mine,
                ByteBufCodecs.STRING_UTF8, Payload::topName,
                ByteBufCodecs.VAR_LONG, Payload::topAmount,
                Payload::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** 클라이언트 → 서버: 기부 단추(순서 0~2 = {@link ChristmasTree#DONATE_STEPS}) 또는 창 닫음. 잎은 서버가 다시 본다. */
    public record Action(int session, int action, int index) implements CustomPacketPayload {

        public static final int DONATE = 0;
        public static final int CLOSE = 1;

        public static final Type<Action> TYPE =
                new Type<>(Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "tree_action"));

        public static final StreamCodec<ByteBuf, Action> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Action::session,
                ByteBufCodecs.VAR_INT, Action::action,
                ByteBufCodecs.VAR_INT, Action::index,
                Action::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }
}
