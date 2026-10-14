package kr.servermod.dev;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import kr.servermod.coin.CoinManager;
import kr.servermod.dev.SelfTest.Bot;
import kr.servermod.dev.SelfTest.Report;
import kr.servermod.plot.AuctionActionPayload;
import kr.servermod.plot.AuctionWindow;
import kr.servermod.plot.AuctionWindowPayload;
import kr.servermod.plot.Plot;
import kr.servermod.plot.PlotAuctionManager;
import kr.servermod.plot.PlotAuctionManager.AuctionState;
import kr.servermod.plot.PlotAuctionManager.PlotAuction;
import kr.servermod.plot.PlotManager;
import kr.servermod.plot.PlotWindow;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;
import java.util.UUID;

import static kr.servermod.dev.ShopTest.fresh;

/**
 * /selftest auctionwindow — 경매 창(경매장 · 경매 등록)의 서버 쪽(10-11). 창 그리기는 클라이언트라 미리보기
 * ({@code client/DevPreview} auction)와 진짜 접속 시험({@code auctionlive} + {@code /selftest auctionopen})으로 본다.
 *
 * <p>본 월드 부지 중 주인 없고 땅이 빈 칸 둘을 잠깐 쓴다(땅은 건드리지 않는다). 가짜 플레이어에겐 새 창을 안 여는지,
 * 경매 등록 창 내용과 신청(다른 칸은 거절), 경매장 창 내용(시작가·최소·크게 올리기·남은 시간)과 입찰, 그리고 받지 말아야 할 것 —
 * 창이 본 값이 이미 오름·판 사람·멀리서·지난 창·닫은 뒤 — 을 거절하는지, 신호를 쓰고 읽어도 같은지 본다. 끝나면 봇 것을 거둔다.
 */
final class AuctionWindowTest {

    private static final BlockPos SPOT = new BlockPos(-60, 70, 150);

    private AuctionWindowTest() {
    }

    static int run(CommandSourceStack source, PlotManager plots, PlotAuctionManager auctions, CoinManager coins) {

        Report report = new Report(source);
        ServerLevel level = source.getServer().overworld();

        int leftovers = MainPlotTest.releaseLeftovers(plots, auctions, coins);
        if (leftovers > 0) {
            report.note("지난 시험이 남긴 칸·경매 " + leftovers + "개를 거뒀다");
        }

        List<Plot> bare = bare(level, plots);
        if (bare.size() < 2) {
            report.check("시험할 빈 칸이 모자람(2칸 필요)", false);
            return report.finish("경매 창");
        }
        Plot a = bare.get(0);
        Plot b = bare.get(1);

        Bot seller = fresh(level, coins, PlotManager.PLOT_PRICE + 50_000, SPOT);
        Bot buyer = fresh(level, coins, 200_000, SPOT);
        report.check("우리 모드 신호를 못 받는 플레이어에겐 새 창을 안 연다(예전 상자 창으로)",
                !AuctionWindow.openMarket(buyer) && !AuctionWindow.openListing(seller, a.getId()));

        // ---- 경매 등록 ----
        plots.buyPlot(seller.getUUID(), a.getId());
        int listing = AuctionWindow.begin(seller, AuctionWindowPayload.LISTING, a.getId());
        AuctionWindowPayload form = AuctionWindow.payload(seller, listing, true);
        long before = coins.getCoins(seller.getUUID());
        report.check("경매 등록 창 내용: " + a.getId() + "번 · 등록비 " + form.fee() + " · 내 잎 " + form.coins(),
                form.mode() == AuctionWindowPayload.LISTING && form.plotId() == a.getId()
                        && form.fee() == PlotAuctionManager.LISTING_FEE && form.coins() == before && form.entries().isEmpty());

        AuctionWindow.handle(seller, AuctionActionPayload.of(listing, AuctionActionPayload.LIST_KEEP, b.getId()));
        report.check("창이 연 칸이 아닌 부지로 신청하면 거절", auctions.getAuction(b.getId()) == null
                && auctions.getAuction(a.getId()) == null && coins.getCoins(seller.getUUID()) == before);

        AuctionWindow.handle(seller, AuctionActionPayload.of(listing, AuctionActionPayload.LIST_KEEP, a.getId()));
        PlotAuction listed = auctions.getAuction(a.getId());
        report.check("건물 유지로 신청 → 승인 대기 · 등록비 " + PlotAuctionManager.LISTING_FEE + " 잎", listed != null
                && listed.state == AuctionState.PENDING_APPROVAL && !listed.resetOnSale
                && coins.getCoins(seller.getUUID()) == before - PlotAuctionManager.LISTING_FEE);

        auctions.approveAuction(a.getId(), 120_000, null);

        // ---- 경매장 ----
        int market = AuctionWindow.begin(buyer, AuctionWindowPayload.MARKET, 0);
        AuctionWindowPayload.Entry entry = find(AuctionWindow.payload(buyer, market, true), a.getId());
        report.check("경매장 창 내용: " + a.getId() + "번 시작가 120,000 · 입찰 없음 · 최소 120,000 · 크게 125,000 · 남은 시간",
                entry != null && entry.startingPrice() == 120_000 && entry.currentBid() == 0 && entry.nextBid() == 120_000
                        && entry.jumpBid() == 125_000 && !entry.mine() && !entry.seller() && entry.secondsLeft() > 0);

        AuctionWindow.handle(buyer, AuctionActionPayload.bid(market, a.getId(), 120_000));
        entry = find(AuctionWindow.payload(buyer, market, false), a.getId());
        report.check("최소로 입찰 → 현재가 120,000 · 내가 최고 · 잎은 그대로(낙찰될 때 빠짐)", entry != null
                && entry.currentBid() == 120_000 && entry.mine() && coins.getCoins(buyer.getUUID()) == 200_000);

        AuctionWindow.handle(buyer, AuctionActionPayload.bid(market, a.getId(), 120_000));
        report.check("창이 본 값이 지금과 다르면(이미 오름) 넣지 않음", bid(auctions, a) == 120_000);

        AuctionWindow.handle(buyer, AuctionActionPayload.bid(market, a.getId(), 125_000));
        report.check("크게 올리기 → 125,000", bid(auctions, a) == 125_000);

        int sellerMarket = AuctionWindow.begin(seller, AuctionWindowPayload.MARKET, 0);
        AuctionWindowPayload.Entry own = find(AuctionWindow.payload(seller, sellerMarket, false), a.getId());
        AuctionWindow.handle(seller, AuctionActionPayload.bid(sellerMarket, a.getId(), 126_000));
        report.check("판 사람에겐 \"내가 건 부지\" · 입찰은 거절", own != null && own.seller() && bid(auctions, a) == 125_000);

        buyer.setPos(SPOT.getX() + 50.5, SPOT.getY(), SPOT.getZ() + 0.5);
        AuctionWindow.handle(buyer, AuctionActionPayload.bid(market, a.getId(), 126_000));
        report.check("연 자리에서 멀어지면 거절", bid(auctions, a) == 125_000);
        buyer.setPos(SPOT.getX() + 0.5, SPOT.getY(), SPOT.getZ() + 0.5);

        int fresh = AuctionWindow.begin(buyer, AuctionWindowPayload.MARKET, 0);
        AuctionWindow.handle(buyer, AuctionActionPayload.bid(market, a.getId(), 126_000));
        report.check("지난 창 번호로 누르면 무시", bid(auctions, a) == 125_000);
        AuctionWindow.handle(buyer, AuctionActionPayload.close(fresh));
        AuctionWindow.handle(buyer, AuctionActionPayload.bid(fresh, a.getId(), 126_000));
        report.check("닫은 뒤에 누르면 무시", bid(auctions, a) == 125_000);

        // ---- 신호를 쓰고 읽어도 같다 ----
        int again = AuctionWindow.begin(buyer, AuctionWindowPayload.MARKET, 0);
        AuctionWindowPayload sample = AuctionWindow.payload(buyer, again, true);
        ByteBuf buf = Unpooled.buffer();
        AuctionWindowPayload.CODEC.encode(buf, sample);
        AuctionWindowPayload back = AuctionWindowPayload.CODEC.decode(buf);
        AuctionActionPayload action = AuctionActionPayload.bid(again, a.getId(), 130_000);
        ByteBuf actionBuf = Unpooled.buffer();
        AuctionActionPayload.CODEC.encode(actionBuf, action);
        report.check("신호를 쓰고 읽어도 같다(창 내용 " + sample.entries().size() + "건 · 누름)", sample.equals(back)
                && action.equals(AuctionActionPayload.CODEC.decode(actionBuf)));

        AuctionWindow.forget(buyer);
        AuctionWindow.forget(seller);
        MainPlotTest.releaseLeftovers(plots, auctions, coins);
        return report.finish("경매 창");
    }

    /**
     * 진짜 접속 시험 {@code auctionlive} 용 — 빈 칸 하나는 봇이 경매에 걸어 바로 시작(시작가 100,000), 하나는 접속한 사람 것으로 주고
     * 잎 10만을 준 뒤 부지 관리 창을 연다. 클라이언트가 경매장에서 입찰하고, 내 부지를 경매 등록해 본다. 지난 시험이 남긴 것
     * (봇 것 · 지난 진짜 접속 시험의 개발용 이름 PlayerNNN 것)은 먼저 거둔다.
     */
    static int openForPlayers(CommandSourceStack source, PlotManager plots, PlotAuctionManager auctions, CoinManager coins) {

        Report report = new Report(source);
        ServerLevel level = source.getServer().overworld();

        MainPlotTest.releaseLeftovers(plots, auctions, coins);
        // 개발용 오프라인 접속 시험일 때만 — 정품 서버엔 진짜 "PlayerNNN" 이 있을 수 있다
        if (!source.getServer().usesAuthentication()) {
            releaseLivePlayers(plots, auctions, coins);
        }

        List<Plot> bare = bare(level, plots);
        if (bare.size() < 2) {
            report.check("시험할 빈 칸이 모자람(2칸 필요)", false);
            return report.finish("경매 창 열기");
        }
        Plot a = bare.get(0);
        Plot b = bare.get(1);

        Bot seller = fresh(level, coins, PlotManager.PLOT_PRICE + 50_000, SPOT);
        plots.buyPlot(seller.getUUID(), a.getId());
        auctions.requestAuction(seller, a.getId(), false);
        auctions.approveAuction(a.getId(), PlotAuctionManager.MIN_STARTING_PRICE, null);

        for (ServerPlayer player : source.getServer().getPlayerList().getPlayers()) {

            if (player instanceof FakePlayer) {
                continue;
            }

            coins.setCoins(player.getUUID(), 300_000);
            plots.buyPlot(player.getUUID(), b.getId());
            report.check(player.getName().getString() + " 에게 부지 관리 창 열기(경매 " + a.getId() + "번 · 내 부지 "
                    + b.getId() + "번)", PlotWindow.open(player));
        }

        return report.finish("경매 창 열기");
    }

    /** 지난 진짜 접속 시험의 개발용 이름(PlayerNNN — 오프라인 접속이라 매번 바뀐다)이 가진 칸·건 경매. */
    private static void releaseLivePlayers(PlotManager plots, PlotAuctionManager auctions, CoinManager coins) {
        for (Plot plot : plots.getPlots().values()) {
            PlotAuction auction = auctions.getAuction(plot.getId());
            if (auction != null && livePlayer(coins, auction.sellerUuid)) {
                MainPlotTest.call(auctions, "deleteAuction", plot.getId());
            }
            if (plot.isOwned() && livePlayer(coins, plot.getOwner())) {
                plots.removeOwner(plot.getId());
            }
        }
    }

    private static boolean livePlayer(CoinManager coins, UUID uuid) {
        String name = uuid == null ? null : coins.getName(uuid);
        return name != null && name.matches("Player\\d+");
    }

    /** 주인 없고 땅이 빈 칸 — 본 월드 부지 시험과 같은 기준. */
    private static List<Plot> bare(ServerLevel level, PlotManager plots) {
        return plots.getPlots().values().stream()
                .filter(plot -> !plot.isOwned() && MainPlotTest.isBare(level, plot)).toList();
    }

    private static AuctionWindowPayload.Entry find(AuctionWindowPayload payload, int plotId) {
        return payload.entries().stream().filter(each -> each.plotId() == plotId).findFirst().orElse(null);
    }

    private static long bid(PlotAuctionManager auctions, Plot plot) {
        PlotAuction auction = auctions.getAuction(plot.getId());
        return auction == null || auction.currentBid == null ? 0 : auction.currentBid;
    }
}
