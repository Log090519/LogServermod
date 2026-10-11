package kr.servermod.plot;

import kr.servermod.coin.CoinManager;
import kr.servermod.gui.ChestGui;
import kr.servermod.gui.Sounds;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 부지 관리 창 — 서버 쪽. 상자 창({@link PlotGui}) 대신 직접 그린 창으로(10-10 사용자: "우리가 바꾼 듯이 직접 만들어서").
 * 모양은 클라이언트 {@code PlotScreen}(본 월드 부지 32칸을 실제 배치대로 그린 지도), 오가는 신호는
 * {@link PlotWindowPayload}·{@link PlotActionPayload}.
 *
 * <p>상점·퀘스트 창과 같은 규칙: 열 때마다 창 번호를 새로 주고 지난 창의 누름은 버린다. 누름은 부지 주민 근처
 * ({@link #REACH})에서만. 사기·반납은 상자 창과 같은 함수({@link PlotGui#buy}·{@link PlotGui#release})라 안내·소리가 같다.
 * 경매(경매장 · 경매 등록 · 승인 관리)는 아직 상자 창 — 누르면 그 상자 창을 열고, 거기서 "뒤로가기"를 누르면 이 창으로 온다.
 * 우리 모드가 없는 클라이언트(가짜 플레이어 포함)면 열지 않고 부르는 쪽이 상자 창을 연다.
 */
public final class PlotWindow {

    /** 연 자리에서 이만큼(블록) 안에서만 누름을 받는다 — 상점·퀘스트 창과 같다. */
    static final double REACH = 8.0;

    private record Session(int id, ResourceKey<Level> level, Vec3 origin) {
    }

    private static final Map<UUID, Session> SESSIONS = new HashMap<>();
    private static int nextId = 1;

    private static PlotManager plots;
    private static PlotAuctionManager auctions;
    private static CoinManager coins;

    private PlotWindow() {
    }

    public static void init(PlotManager plotManager, PlotAuctionManager auctionManager, CoinManager coinManager) {
        plots = plotManager;
        auctions = auctionManager;
        coins = coinManager;
    }

    /** 부지 주민 — 새 창을 연다. 못 열면 false(부르는 쪽이 상자 창으로). */
    public static boolean open(ServerPlayer player) {
        return open(player, true);
    }

    /**
     * @param sound 열 때 딸깍 소리 — 주민을 눌러 열 땐 낸다. 다른 창의 단추로 넘어올 땐 클라이언트가 이미 딸깍해서 안 낸다
     *              (10-11 사용자: 클릭 소리가 두 번 들린다)
     */
    public static boolean open(ServerPlayer player, boolean sound) {

        if (plots == null || !ServerPlayNetworking.canSend(player, PlotWindowPayload.TYPE)) {
            return false;
        }

        // 진짜 상자 창이 열려 있을 때만 닫는다 — 우리 창(직접 그린 창)이나 인벤토리에서 넘어올 때 닫기를 보내면 클라이언트가
        // 지금 창을 한 번 닫으며 마우스를 잡았다 놓아 가운데로 튄다(10-11 사용자: "마우스가 가운데로 온다")
        if (player.containerMenu != player.inventoryMenu) {
            player.closeContainer();
        }
        int session = begin(player);
        if (sound) {
            Sounds.click(player);
        }
        ServerPlayNetworking.send(player, payload(player, session, true));

        return true;
    }

    /** 창을 연 것으로 적고 창 번호를 돌려준다. 시험({@code dev/PlotWindowTest})은 신호 없이 여기부터 부른다. */
    public static int begin(ServerPlayer player) {

        Session session = new Session(nextId++, player.level().dimension(), player.position());
        SESSIONS.put(player.getUUID(), session);

        return session.id();
    }

    /** 나갈 때 — 남겨 두면 다시 들어와 옛 창 번호로 누를 수 있다. */
    public static void forget(ServerPlayer player) {
        SESSIONS.remove(player.getUUID());
    }

    /** 클라이언트가 누른 것. 서버 스레드에서 돈다. 경매 쪽은 상자 창을 열고, 나머지는 끝나면 새 값을 보낸다. */
    public static void handle(ServerPlayer player, PlotActionPayload action) {

        UUID uuid = player.getUUID();
        Session session = SESSIONS.get(uuid);

        // 닫힌 창이나 지난 창의 신호
        if (session == null || session.id() != action.session() || plots == null) {
            return;
        }

        if (action.action() == PlotActionPayload.CLOSE) {
            SESSIONS.remove(uuid);
            return;
        }

        Plot plot = plots.getPlot(action.plot());
        boolean near = near(player, session);

        switch (action.action()) {

            // 경매장 · 경매 등록은 새 경매 창(10-11), 승인 관리는 상자 창 — 열리면 클라이언트가 이 창을 닫고 알려 온다
            case PlotActionPayload.MARKET -> {
                if (near) {
                    if (!AuctionWindow.openMarket(player)) {
                        ChestGui.open(player, new PlotAuctionGui.Market(plots, auctions));
                    }
                    return;
                }
            }
            case PlotActionPayload.ADMIN -> {
                if (near && isAdmin(player)) {
                    ChestGui.open(player, new PlotAuctionGui.AdminPending(plots, auctions));
                    return;
                }
            }
            case PlotActionPayload.LIST -> {
                if (near && plot != null && plot.isOwner(uuid) && !auctions.isInProgress(plot.getId())) {
                    if (!AuctionWindow.openListing(player, plot.getId())) {
                        ChestGui.open(player, new PlotAuctionGui.ListingChoice(plots, auctions, plot.getId()));
                    }
                    return;
                }
            }

            // 맞는 요청은 상자 창과 같은 함수가 소리·안내를 낸다
            case PlotActionPayload.BUY -> {
                if (near && plot != null && !plot.isOwned()) {
                    PlotGui.buy(player, plots, plot.getId());
                    ServerPlayNetworking.send(player, payload(player, session.id(), false));
                    return;
                }
            }
            case PlotActionPayload.RELEASE -> {
                if (near && plot != null && plot.isOwner(uuid)) {
                    PlotGui.release(player, plots, auctions, plot.getId());
                    ServerPlayNetworking.send(player, payload(player, session.id(), false));
                    return;
                }
            }
            default -> {
            }
        }

        // 틀린 요청(옛 창이 본 값, 멀리서, 남의 부지, 관리자 아님, 조작) — 막힌 소리만
        Sounds.deny(player);
        ServerPlayNetworking.send(player, payload(player, session.id(), false));
    }

    private static boolean near(ServerPlayer player, Session session) {
        return player.level().dimension() == session.level()
                && player.position().distanceToSqr(session.origin()) <= REACH * REACH;
    }

    private static boolean isAdmin(ServerPlayer player) {
        return player.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER);
    }

    /** 창에 그릴 것 전부. 시험도 이걸 직접 본다. */
    public static PlotWindowPayload payload(ServerPlayer player, int session, boolean open) {

        UUID uuid = player.getUUID();
        List<PlotWindowPayload.Entry> entries = new ArrayList<>();
        List<Plot> sorted = new ArrayList<>(plots.getPlots().values());
        sorted.sort(Comparator.comparingInt(Plot::getId));

        for (Plot plot : sorted) {

            int status = !plot.isOwned() ? PlotWindowPayload.FREE
                    : plot.isOwner(uuid) ? PlotWindowPayload.MINE : PlotWindowPayload.OTHER;
            PlotAuctionManager.PlotAuction auction = auctions.getAuction(plot.getId());
            boolean locked = auctions.isInProgress(plot.getId());

            entries.add(new PlotWindowPayload.Entry(plot.getId(), plot.getMinX(), plot.getMaxX(), plot.getMinZ(),
                    plot.getMaxZ(), status, plot.isOwned() ? auctions.nameOf(plot.getOwner()) : "", locked,
                    locked && auction != null ? PlotAuctionManager.describeState(auction.state) : ""));
        }

        return new PlotWindowPayload(session, open, coins.getCoins(uuid), isAdmin(player), plots.ownedCount(uuid),
                PlotManager.MAX_PLOTS_PER_PLAYER, PlotManager.PLOT_PRICE, PlotManager.SELL_REFUND, entries);
    }
}
