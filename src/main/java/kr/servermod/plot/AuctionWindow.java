package kr.servermod.plot;

import kr.servermod.coin.CoinManager;
import kr.servermod.gui.Sounds;
import kr.servermod.plot.PlotAuctionManager.AuctionState;
import kr.servermod.plot.PlotAuctionManager.PlotAuction;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 경매 창 — 서버 쪽. 경매장·경매 등록 상자 창({@link PlotAuctionGui})을 직접 그린 창으로(10-11 사용자: "경매 등록, 경매장이
 * 아직 GUI 업데이트를 받지 않았다" — 승인 관리는 상자 창 그대로). 모양은 클라이언트 {@code AuctionScreen}, 오가는 신호는
 * {@link AuctionWindowPayload}·{@link AuctionActionPayload}. 부지 관리 창({@link PlotWindow})의 "경매장"·"경매 등록"이 연다.
 *
 * <p>다른 새 창과 같은 규칙: 열 때마다 창 번호를 새로 주고 지난 창의 누름은 버린다. 누름은 연 자리(부지 주민 앞)에서
 * {@link #REACH} 안에서만. 입찰·등록 신청은 상자 창과 같은 함수({@link PlotAuctionGui#bid}·{@link PlotAuctionGui#list})라
 * 안내·소리가 같다. 입찰은 창이 본 값 그대로만 — 그사이 누가 올렸으면 넣지 않고 새 값을 보낸다(모르는 값으로 입찰되지 않게).
 * 우리 모드가 없는 클라이언트(가짜 플레이어 포함)면 열지 않고 부르는 쪽이 상자 창을 연다.
 */
public final class AuctionWindow {

    /** 연 자리에서 이만큼(블록) 안에서만 누름을 받는다 — 다른 창과 같다. */
    static final double REACH = 8.0;

    private record Session(int id, int mode, int plotId, ResourceKey<Level> level, Vec3 origin) {
    }

    private static final Map<UUID, Session> SESSIONS = new HashMap<>();
    private static int nextId = 1;

    private static PlotManager plots;
    private static PlotAuctionManager auctions;
    private static CoinManager coins;

    private AuctionWindow() {
    }

    public static void init(PlotManager plotManager, PlotAuctionManager auctionManager, CoinManager coinManager) {
        plots = plotManager;
        auctions = auctionManager;
        coins = coinManager;
    }

    /** 부지 관리 창의 "경매장". 못 열면 false(부르는 쪽이 상자 창으로). */
    public static boolean openMarket(ServerPlayer player) {
        return open(player, AuctionWindowPayload.MARKET, 0);
    }

    /** 부지 관리 창의 "경매 등록" — 내 부지 하나. 못 열면 false. */
    public static boolean openListing(ServerPlayer player, int plotId) {
        return open(player, AuctionWindowPayload.LISTING, plotId);
    }

    private static boolean open(ServerPlayer player, int mode, int plotId) {

        if (auctions == null || !ServerPlayNetworking.canSend(player, AuctionWindowPayload.TYPE)) {
            return false;
        }

        // 진짜 상자 창이 열려 있을 때만 닫는다(닫기를 보내면 마우스가 가운데로 튄다). 소리는 단추를 누른 클라이언트가 낸다
        if (player.containerMenu != player.inventoryMenu) {
            player.closeContainer();
        }
        int session = begin(player, mode, plotId);
        ServerPlayNetworking.send(player, payload(player, session, true));

        return true;
    }

    /** 창을 연 것으로 적고 창 번호를 돌려준다. 시험({@code dev/AuctionWindowTest})은 신호 없이 여기부터 부른다. */
    public static int begin(ServerPlayer player, int mode, int plotId) {

        Session session = new Session(nextId++, mode, plotId, player.level().dimension(), player.position());
        SESSIONS.put(player.getUUID(), session);

        return session.id();
    }

    /** 나갈 때 — 남겨 두면 다시 들어와 옛 창 번호로 누를 수 있다. */
    public static void forget(ServerPlayer player) {
        SESSIONS.remove(player.getUUID());
    }

    /** 클라이언트가 누른 것. 서버 스레드에서 돈다. */
    public static void handle(ServerPlayer player, AuctionActionPayload action) {

        UUID uuid = player.getUUID();
        Session session = SESSIONS.get(uuid);

        // 닫힌 창이나 지난 창의 신호
        if (session == null || session.id() != action.session() || auctions == null) {
            return;
        }

        if (action.action() == AuctionActionPayload.CLOSE) {
            SESSIONS.remove(uuid);
            return;
        }

        if (!near(player, session)) {
            Sounds.deny(player);
            ServerPlayNetworking.send(player, payload(player, session.id(), false));
            return;
        }

        switch (action.action()) {

            case AuctionActionPayload.BACK -> back(player);

            case AuctionActionPayload.BID -> {
                if (session.mode() == AuctionWindowPayload.MARKET) {
                    bid(player, action.plotId(), action.amount());
                } else {
                    Sounds.deny(player);
                }
                ServerPlayNetworking.send(player, payload(player, session.id(), false));
            }

            case AuctionActionPayload.LIST_KEEP, AuctionActionPayload.LIST_RESET -> {
                if (session.mode() != AuctionWindowPayload.LISTING || session.plotId() != action.plotId()) {
                    Sounds.deny(player);
                    ServerPlayNetworking.send(player, payload(player, session.id(), false));
                    return;
                }
                // 됐든 안 됐든 안내가 나가고, 상자 창처럼 부지 관리로 돌아간다
                PlotAuctionGui.list(player, auctions, action.plotId(), action.action() == AuctionActionPayload.LIST_RESET);
                back(player);
            }

            default -> {
                Sounds.deny(player);
                ServerPlayNetworking.send(player, payload(player, session.id(), false));
            }
        }
    }

    /** 창이 본 값(최소 / 크게 올리기) 그대로일 때만 넣는다. */
    private static void bid(ServerPlayer player, int plotId, long amount) {

        PlotAuction auction = auctions.getAuction(plotId);

        if (auction == null || auction.state != AuctionState.ACTIVE) {
            player.sendSystemMessage(Component.literal("이미 종료된 경매입니다.").withStyle(ChatFormatting.RED));
            Sounds.deny(player);
            return;
        }

        if (amount != auctions.getMinimumNextBid(auction) && amount != auctions.getJumpBid(auction)) {
            player.sendSystemMessage(Component.literal("그사이 값이 바뀌었습니다. 새 값을 보고 다시 눌러 주세요.")
                    .withStyle(ChatFormatting.YELLOW));
            Sounds.deny(player);
            return;
        }

        PlotAuctionGui.bid(player, auctions, plotId, amount);
    }

    /** 부지 관리 창으로(소리 없이 — 단추를 누른 클라이언트가 이미 딸깍). 못 열면(그럴 일은 없다) 그냥 닫는다. */
    private static void back(ServerPlayer player) {
        if (!PlotWindow.open(player, false)) {
            player.closeContainer();
        }
    }

    private static boolean near(ServerPlayer player, Session session) {
        return player.level().dimension() == session.level()
                && player.position().distanceToSqr(session.origin()) <= REACH * REACH;
    }

    /** 창에 그릴 것 전부. 시험도 이걸 직접 본다. */
    public static AuctionWindowPayload payload(ServerPlayer player, int sessionId, boolean open) {

        Session session = SESSIONS.get(player.getUUID());
        int mode = session == null ? AuctionWindowPayload.MARKET : session.mode();
        int plotId = session == null ? 0 : session.plotId();
        UUID uuid = player.getUUID();

        List<AuctionWindowPayload.Entry> entries = new ArrayList<>();

        if (mode == AuctionWindowPayload.MARKET) {
            List<PlotAuction> active = new ArrayList<>(auctions.getAuctionsByState(AuctionState.ACTIVE));
            active.sort(Comparator.comparingInt(each -> each.plotId));
            for (PlotAuction auction : active) {
                boolean hasBid = auction.currentBid != null;
                entries.add(new AuctionWindowPayload.Entry(auction.plotId,
                        auction.startingPrice == null ? PlotAuctionManager.MIN_STARTING_PRICE : auction.startingPrice,
                        hasBid ? auction.currentBid : 0,
                        hasBid && auction.currentBidderUuid != null ? auctions.nameOf(auction.currentBidderUuid) : "",
                        auctions.getMinimumNextBid(auction), auctions.getJumpBid(auction),
                        uuid.equals(auction.currentBidderUuid), uuid.equals(auction.sellerUuid), auction.resetOnSale,
                        auctions.secondsLeft(auction)));
            }
        }

        return new AuctionWindowPayload(sessionId, open, mode, coins.getCoins(uuid), plotId,
                PlotAuctionManager.LISTING_FEE, PlotAuctionManager.SETTLE_MINUTES, entries);
    }
}
