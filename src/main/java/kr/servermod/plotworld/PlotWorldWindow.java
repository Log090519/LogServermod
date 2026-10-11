package kr.servermod.plotworld;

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

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 부지 관리인 창 — 서버 쪽. 상자 창({@link PlotWorldGui}) 대신 직접 그린 창으로(10-12 사용자: 남은 상자 창 "싹다").
 * 모양은 클라이언트 {@code PlotWorldScreen}. 부지 월드 광장의 부지 관리인을 누르면 연다.
 *
 * <p>다른 새 창과 같은 규칙: 열 때마다 창 번호를 새로 주고 지난 창의 누름은 버린다. 누름은 연 자리(부지 관리인 앞)에서
 * {@link #REACH} 안에서만. 사기 · 반납 · 이동 · 돌아가기는 상자 창과 같은 함수({@link PlotWorldGui#buy} ·
 * {@link PlotWorldGui#sell} · {@link PlotWorldGui#visit} · {@link PlotWorldGui#leave})라 안내 · 소리 · 규칙이 같다 —
 * 사거나 이동하면 그 함수가 창을 닫고 데려다주니 그 창은 끝이다. 바둑판(51×51) 전체의 주인을 한 번에 보낸다.
 * 우리 모드가 없는 클라이언트(가짜 플레이어 포함)면 열지 않고 부르는 쪽이 상자 창을 연다.
 */
public final class PlotWorldWindow {

    /** 연 자리에서 이만큼(블록) 안에서만 누름을 받는다 — 다른 창과 같다. */
    static final double REACH = 8.0;

    /** 바둑판 한 변 칸 수(-RADIUS ~ RADIUS). */
    public static final int SIDE = PlotWorld.RADIUS * 2 + 1;

    private record Session(int id, ResourceKey<Level> level, Vec3 origin) {
    }

    private static final Map<UUID, Session> SESSIONS = new HashMap<>();
    private static int nextId = 1;

    private static PlotWorldManager manager;

    private PlotWorldWindow() {
    }

    public static void init(PlotWorldManager plotWorld) {
        manager = plotWorld;
    }

    /** 부지 관리인을 눌렀을 때 — 새 창을 연다. 못 열면 false(부르는 쪽이 상자 창으로). 인사 소리는 부르는 쪽이 낸다. */
    public static boolean open(ServerPlayer player) {

        if (manager == null || !ServerPlayNetworking.canSend(player, Payload.TYPE)) {
            return false;
        }

        // 진짜 상자 창이 열려 있을 때만 닫는다(닫기를 보내면 마우스가 가운데로 튄다, 0.7.9)
        if (player.containerMenu != player.inventoryMenu) {
            player.closeContainer();
        }
        int session = begin(player);
        ServerPlayNetworking.send(player, payload(player, session, true));

        return true;
    }

    /** 창을 연 것으로 적고 창 번호를 돌려준다. 시험({@code dev/PlotWorldWindowTest})은 신호 없이 여기부터 부른다. */
    public static int begin(ServerPlayer player) {
        Session session = new Session(nextId++, player.level().dimension(), player.position());
        SESSIONS.put(player.getUUID(), session);
        return session.id();
    }

    /** 나갈 때 — 남겨 두면 다시 들어와 옛 창 번호로 누를 수 있다. */
    public static void forget(ServerPlayer player) {
        SESSIONS.remove(player.getUUID());
    }

    /** 클라이언트가 누른 것. 서버 스레드에서 돈다. 창이 남아 있으면 새 값을 보낸다. */
    public static void handle(ServerPlayer player, Action action) {

        UUID uuid = player.getUUID();
        Session session = SESSIONS.get(uuid);

        // 닫힌 창이나 지난 창의 신호
        if (session == null || session.id() != action.session() || manager == null) {
            return;
        }

        if (action.action() == Action.CLOSE) {
            SESSIONS.remove(uuid);
            return;
        }

        PlotWorld.Cell cell = new PlotWorld.Cell(action.x(), action.z());
        boolean near = near(player, session);

        switch (action.action()) {
            case Action.BUY -> {
                if (near && cell.isPlot()) {
                    if (PlotWorldGui.buy(player, manager, cell) == PlotWorldManager.BuyResult.SUCCESS) {
                        // 샀으면 buy 가 창을 닫고 그 부지 앞으로 데려갔다
                        SESSIONS.remove(uuid);
                        return;
                    }
                } else {
                    Sounds.deny(player);
                }
            }
            case Action.GOTO -> {
                if (near && cell.isPlot() && manager.owner(cell) != null) {
                    PlotWorldGui.visit(player, manager, cell);
                    SESSIONS.remove(uuid);
                    return;
                }
                Sounds.deny(player);
            }
            case Action.SELL -> {
                if (near && cell.isPlot() && manager.isOwner(uuid, cell)) {
                    PlotWorldGui.sell(player, manager, cell);
                } else {
                    Sounds.deny(player);
                }
            }
            case Action.LEAVE -> {
                if (near) {
                    PlotWorldGui.leave(player, manager);
                    SESSIONS.remove(uuid);
                    return;
                }
                Sounds.deny(player);
            }
            default -> Sounds.deny(player);
        }

        ServerPlayNetworking.send(player, payload(player, session.id(), false));
    }

    private static boolean near(ServerPlayer player, Session session) {
        return player.level().dimension() == session.level()
                && player.position().distanceToSqr(session.origin()) <= REACH * REACH;
    }

    /** 창에 그릴 것 전부 — 바둑판 칸마다 주인. 시험도 이걸 직접 본다. */
    public static Payload payload(ServerPlayer player, int session, boolean open) {

        UUID me = player.getUUID();
        List<Integer> grid = new ArrayList<>(SIDE * SIDE);
        List<String> owners = new ArrayList<>();
        Map<UUID, Integer> ownerIndex = new HashMap<>();

        for (int z = -PlotWorld.RADIUS; z <= PlotWorld.RADIUS; z++) {
            for (int x = -PlotWorld.RADIUS; x <= PlotWorld.RADIUS; x++) {
                PlotWorld.Cell cell = new PlotWorld.Cell(x, z);
                UUID owner = cell.isPlot() ? manager.owner(cell) : null;
                if (owner == null) {
                    grid.add(Payload.FREE);
                } else if (owner.equals(me)) {
                    grid.add(manager.hasMergedRoads(cell, me) ? Payload.MINE_JOINED : Payload.MINE);
                } else {
                    int index = ownerIndex.computeIfAbsent(owner, id -> {
                        owners.add(manager.ownerName(id));
                        return owners.size() - 1;
                    });
                    grid.add(Payload.OTHER + index);
                }
            }
        }

        return new Payload(session, open, manager.coins(player), grid, owners);
    }

    /**
     * 서버 → 클라이언트: 부지 관리인 창. {@code open} 이면 새로 열고, 아니면 열려 있는 창의 값만 바꾼다(반납한 뒤 등).
     *
     * @param grid   바둑판 칸마다(북쪽 줄부터, 줄 안은 서쪽부터 — {@link #index}) {@link #FREE} 빈 칸 · {@link #MINE} 내 칸 ·
     *               {@link #MINE_JOINED} 붙은 내 칸과 도로로 이어진 내 칸 · {@link #OTHER}+n 남의 칸(주인은 {@code owners} 의 n번째).
     *               광장 · 바깥은 칸 번호로 안다
     */
    public record Payload(int session, boolean open, long coins, List<Integer> grid, List<String> owners)
            implements CustomPacketPayload {

        public static final int FREE = 0;
        public static final int MINE = 1;
        public static final int MINE_JOINED = 2;
        public static final int OTHER = 3;

        public static final Type<Payload> TYPE =
                new Type<>(Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "plot_world_window"));

        public static final StreamCodec<ByteBuf, Payload> CODEC = StreamCodec.of(
                (buf, payload) -> payload.write(buf), Payload::read);

        private void write(ByteBuf buf) {
            ByteBufCodecs.VAR_INT.encode(buf, session);
            ByteBufCodecs.BOOL.encode(buf, open);
            ByteBufCodecs.VAR_LONG.encode(buf, coins);
            ByteBufCodecs.VAR_INT.encode(buf, grid.size());
            for (int value : grid) {
                ByteBufCodecs.VAR_INT.encode(buf, value);
            }
            ByteBufCodecs.VAR_INT.encode(buf, owners.size());
            for (String name : owners) {
                ByteBufCodecs.STRING_UTF8.encode(buf, name);
            }
        }

        private static Payload read(ByteBuf buf) {
            int session = ByteBufCodecs.VAR_INT.decode(buf);
            boolean open = ByteBufCodecs.BOOL.decode(buf);
            long coins = ByteBufCodecs.VAR_LONG.decode(buf);
            int size = ByteBufCodecs.VAR_INT.decode(buf);
            List<Integer> grid = new ArrayList<>(Math.min(size, SIDE * SIDE));
            for (int i = 0; i < size; i++) {
                grid.add(ByteBufCodecs.VAR_INT.decode(buf));
            }
            int count = ByteBufCodecs.VAR_INT.decode(buf);
            List<String> owners = new ArrayList<>(Math.min(count, 256));
            for (int i = 0; i < count; i++) {
                owners.add(ByteBufCodecs.STRING_UTF8.decode(buf));
            }
            return new Payload(session, open, coins, grid, owners);
        }

        /** 바둑판 칸 (x, z) 의 자리. 바깥이면 -1. */
        public static int index(int x, int z) {
            if (Math.abs(x) > PlotWorld.RADIUS || Math.abs(z) > PlotWorld.RADIUS) {
                return -1;
            }
            return (z + PlotWorld.RADIUS) * SIDE + (x + PlotWorld.RADIUS);
        }

        /** 칸 (x, z) 의 값. 바깥이면 {@link #FREE}(쓰지 않는다). */
        public int at(int x, int z) {
            int index = index(x, z);
            return index < 0 || index >= grid.size() ? FREE : grid.get(index);
        }

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** 클라이언트 → 서버: 그 칸 사기 · 그 칸으로 가기 · 반납 · 돌아가기 · 창 닫음. 서버가 칸 · 주인 · 잎을 다시 본다. */
    public record Action(int session, int action, int x, int z) implements CustomPacketPayload {

        public static final int BUY = 0;
        public static final int GOTO = 1;
        public static final int SELL = 2;
        public static final int LEAVE = 3;
        public static final int CLOSE = 4;

        public static final Type<Action> TYPE =
                new Type<>(Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "plot_world_action"));

        public static final StreamCodec<ByteBuf, Action> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Action::session,
                ByteBufCodecs.VAR_INT, Action::action,
                ByteBufCodecs.VAR_INT, Action::x,
                ByteBufCodecs.VAR_INT, Action::z,
                Action::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }
}
