package kr.servermod.dev;

import kr.servermod.coin.CoinManager;
import kr.servermod.dev.SelfTest.Bot;
import kr.servermod.dev.SelfTest.Report;
import kr.servermod.name.NameStyleManager;
import kr.servermod.name.TitleCatalog;
import kr.servermod.plot.Plot;
import kr.servermod.plot.PlotAuctionManager;
import kr.servermod.plot.PlotAuctionManager.AuctionState;
import kr.servermod.plot.PlotAuctionManager.PlotAuction;
import kr.servermod.plot.PlotGui;
import kr.servermod.plot.PlotManager;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static kr.servermod.dev.SelfTest.click;
import static kr.servermod.dev.SelfTest.parses;
import static kr.servermod.dev.SelfTest.place;
import static kr.servermod.dev.SelfTest.shown;
import static kr.servermod.dev.SelfTest.slotNamed;
import static kr.servermod.dev.ShopTest.fresh;
import static kr.servermod.dev.ShopTest.rightClick;

/**
 * /selftest mainplot — 본 월드 1차 부지(32칸)와 경매를 창 클릭 그대로 밟는다(10-08 전체 기능 시험 때 붙임).
 *
 * <p>반납·초기화 판매는 그 칸의 y 69 위를 전부 지우므로, <b>주인 없고 땅이 비어 있는 칸만</b> 골라 쓴다 — 개발 월드라도
 * 지어 둔 것을 지우지 않게. 낙찰·유찰은 시간(5분·3시간)을 기다리지 않고 private {@code resolve}·{@code failNoBids} 를
 * 리플렉션으로 부른다. 지난 시험이 중간에 멈춰 남긴 칸(주인 이름이 SelfTestBot)은 처음에 거둔다.
 */
final class MainPlotTest {

    /** 부지 창 칸(PlotGui · PlotAuctionGui). */
    private static final int MAIN_LIST = 11;
    private static final int MAIN_MINE = 13;
    private static final int MAIN_AUCTION = 15;
    private static final int YES = 11;
    private static final int INFO = 13;
    private static final int KEEP = 11;
    private static final int RESET = 15;
    private static final int BID = 11;

    private static final int PLOT_Y = 69;
    private static final String BOT_NAME = "SelfTestBot";

    private MainPlotTest() {
    }

    static int run(CommandSourceStack source, PlotManager plots, PlotAuctionManager auctions, CoinManager coins,
                   NameStyleManager styles) {

        Report report = new Report(source);
        ServerLevel level = source.getServer().overworld();
        BlockPos spot = new BlockPos(-60, 70, 150);

        int leftovers = releaseLeftovers(plots, auctions, coins);
        if (leftovers > 0) {
            report.note("지난 시험이 남긴 칸·경매 " + leftovers + "개를 거뒀다");
        }

        // 주인 없고 땅이 비어 있는 칸만 — 반납하면 y 69 위를 다 지운다
        List<Plot> bare = new ArrayList<>();
        for (Plot plot : plots.getPlots().values()) {
            if (!plot.isOwned() && isBare(level, plot)) {
                bare.add(plot);
            }
        }
        report.note("주인 없고 땅이 빈 칸 " + bare.size() + "개: " + bare.stream().map(Plot::getId).toList());

        Plot[] square = square(plots, bare);
        List<Plot> others = new ArrayList<>(bare);
        if (square != null) {
            others.removeAll(List.of(square));
        }

        if (square == null || others.size() < 4) {
            report.check("시험할 빈 칸이 모자람(2×2 한 묶음 + 4칸 필요)", false);
            return report.finish("본 월드 부지");
        }

        Plot a = square[0];
        Plot b = square[1];
        Plot c = square[2];
        Plot d = square[3];
        Plot q = others.get(0);
        Plot r = others.get(1);
        Plot s = others.get(2);
        Plot t = others.get(3);

        // ---- 사기: 창에서 2×2 네 칸 ----
        Bot landlord = fresh(level, coins, 4 * PlotManager.PLOT_PRICE + 20_000, spot);
        UUID owner = landlord.getUUID();
        PlotGui.open(landlord, plots, auctions);
        click(landlord, MAIN_LIST);
        report.check("부지 목록 — 빈 칸은 \"구매 가능\"", shown(landlord, a.getId() - 1).contains("구매 가능"));
        for (Plot plot : square) {
            click(landlord, plot.getId() - 1);
        }
        report.check("창에서 네 칸 사기(" + a.getId() + "·" + b.getId() + "·" + c.getId() + "·" + d.getId()
                        + ") — 한 칸 10만 잎", plots.ownedCount(owner) == 4 && coins.getCoins(owner) == 20_000
                        && shown(landlord, a.getId() - 1).contains("내 부지"));
        report.check("네 칸을 가지면 [지주]", styles.owners(TitleCatalog.LANDLORD).contains(owner));

        click(landlord, q.getId() - 1);
        report.check("다섯째 칸은 못 삼(한 사람 4칸, 잎 그대로)", !q.isOwner(owner) && coins.getCoins(owner) == 20_000);
        landlord.closeContainer();

        Bot stranger = fresh(level, coins, 10_000, spot);
        PlotGui.open(stranger, plots, auctions);
        click(stranger, MAIN_LIST);
        boolean marked = shown(stranger, a.getId() - 1).contains("다른 플레이어 소유");
        click(stranger, a.getId() - 1);
        click(stranger, q.getId() - 1);
        report.check("남의 칸은 \"다른 플레이어 소유\"·못 삼, 잎이 10만 안 되면 빈 칸도 못 삼", marked
                && a.isOwner(owner) && !q.isOwned() && coins.getCoins(stranger.getUUID()) == 10_000);
        stranger.closeContainer();

        // ---- 보호 ----
        int ax = (a.getMinX() + a.getMaxX()) / 2;
        int az = (a.getMinZ() + a.getMaxZ()) / 2;
        BlockPos inside = new BlockPos(ax, PLOT_Y, az);
        place(landlord, level, inside);
        boolean built = level.getBlockState(inside.above()).is(Blocks.STONE);
        landlord.gameMode.destroyBlock(inside.above());
        report.check("내 칸에 놓기·부수기", built && level.getBlockState(inside.above()).isAir());

        place(stranger, level, inside);
        stranger.gameMode.destroyBlock(inside);
        report.check("남의 칸엔 못 놓고 바닥도 못 부숨", level.getBlockState(inside.above()).isAir()
                && !level.getBlockState(inside).isAir());

        int qx = (q.getMinX() + q.getMaxX()) / 2;
        int qz = (q.getMinZ() + q.getMaxZ()) / 2;
        place(stranger, level, new BlockPos(qx, PLOT_Y, qz));
        report.check("주인 없는 칸에도 못 놓음", level.getBlockState(new BlockPos(qx, PLOT_Y + 1, qz)).isAir());

        // a·b 사이(z 경계)·a·c 사이(x 경계)·네 칸이 만나는 모서리 — 넷 다 내 것이면 잔디로 터지고 지을 수 있다
        int boundaryZ = a.getMaxZ() + 1;
        int boundaryX = a.getMinX() - 1;
        BlockPos seam = new BlockPos(ax, PLOT_Y, boundaryZ);
        BlockPos corner = new BlockPos(boundaryX, PLOT_Y, boundaryZ);
        report.check("내 칸끼리 경계·모서리는 잔디로 터짐", level.getBlockState(seam).is(Blocks.GRASS_BLOCK)
                && level.getBlockState(new BlockPos(boundaryX, PLOT_Y, az)).is(Blocks.GRASS_BLOCK)
                && level.getBlockState(corner).is(Blocks.GRASS_BLOCK));
        place(landlord, level, seam);
        boolean seamBuilt = level.getBlockState(seam.above()).is(Blocks.STONE);
        level.setBlockAndUpdate(seam.above(), Blocks.AIR.defaultBlockState());
        BlockPos outer = new BlockPos(ax, PLOT_Y, a.getMinZ() - 1);
        BlockState outerBefore = level.getBlockState(outer);
        place(landlord, level, outer);
        report.check("내 칸끼리 경계엔 지을 수 있고, 남·빈 칸과의 경계엔 못 지음", seamBuilt
                && level.getBlockState(outer.above()).isAir() && level.getBlockState(outer) == outerBefore);

        // ---- 반납: 창에서 한 칸, 나머지는 바로 ----
        int bx = (b.getMinX() + b.getMaxX()) / 2;
        int bz = (b.getMinZ() + b.getMaxZ()) / 2;
        BlockPos built2 = new BlockPos(bx, PLOT_Y + 1, bz);
        place(landlord, level, built2.below());

        PlotGui.open(landlord, plots, auctions);
        click(landlord, MAIN_MINE);
        click(landlord, slotNamed(landlord, a.getId() + "번 부지"));
        boolean refundShown = shown(landlord, INFO).contains("환급: " + PlotManager.SELL_REFUND + " 잎");
        click(landlord, YES);
        report.check("창에서 반납 — 확인 창에 환급 5000 잎, 잎이 들어오고 칸이 비워짐", refundShown
                && !a.isOwned() && coins.getCoins(owner) == 20_000 + PlotManager.SELL_REFUND);
        report.check("한 칸을 반납하면 그 칸과 맞닿은 내 칸들과의 경계가 다시 매끄러운 돌(양옆·앞뒤 모두)",
                level.getBlockState(seam).is(Blocks.SMOOTH_STONE)
                        && level.getBlockState(new BlockPos(boundaryX, PLOT_Y, az)).is(Blocks.SMOOTH_STONE));
        landlord.closeContainer();

        for (Plot plot : List.of(b, c, d)) {
            plots.sellPlot(owner, plot.getId());
            auctions.onPlotReleased(plot.getId());
        }
        styles.revoke(owner, TitleCatalog.LANDLORD);

        // 경매는 다음 틱에 — 관리자 명령을 진짜로 돌려 보려고(명령 안에서 부른 명령은 바깥 명령이 끝난 뒤에야 돈다)
        List<UUID> bots = new ArrayList<>(List.of(owner, stranger.getUUID()));
        SelfTest.later(1, () -> auction(source, level, plots, auctions, coins, new Plot[]{q, r, s, t}, spot, built2, bots));

        return report.finish("본 월드 부지");
    }

    /** 신청 → 승인 → 입찰 → 낙찰(차순위) · 유찰 · 거절 · 초기화 판매. 끝나면 5초 뒤 땅이 비워졌는지 본다. */
    private static void auction(CommandSourceStack source, ServerLevel level, PlotManager plots,
                                PlotAuctionManager auctions, CoinManager coins, Plot[] four, BlockPos spot,
                                BlockPos built, List<UUID> bots) {

        Report report = new Report(source);
        Plot q = four[0];
        Plot r = four[1];
        Plot s = four[2];
        Plot t = four[3];

        // ---- 경매 1: 신청 → 승인 → 입찰 → 낙찰(차순위) ----
        Bot seller = fresh(level, coins, PlotManager.PLOT_PRICE + 5_000, spot);
        UUID sellerId = seller.getUUID();
        bots.add(sellerId);
        PlotGui.open(seller, plots, auctions);
        click(seller, MAIN_LIST);
        click(seller, q.getId() - 1);
        click(seller, 35);
        click(seller, MAIN_MINE);
        rightClick(seller, slotNamed(seller, q.getId() + "번 부지"));
        click(seller, KEEP);
        boolean feeShown = shown(seller, INFO).contains("등록비: " + PlotAuctionManager.LISTING_FEE + " 잎");
        click(seller, YES);
        PlotAuction listed = auctions.getAuction(q.getId());
        report.check("내 부지 우클릭 → 유지한 채 판매 → 등록 — 등록비 2000 잎, 승인 대기", feeShown && listed != null
                && listed.state == AuctionState.PENDING_APPROVAL && !listed.resetOnSale && coins.getCoins(sellerId) == 3_000);

        int qSlot = slotNamed(seller, q.getId() + "번 부지");
        boolean lockedShown = shown(seller, qSlot).contains("반납할 수 없습니다");
        click(seller, qSlot);
        report.check("경매에 건 칸은 반납 못 함(확인 창이 안 뜸)", lockedShown && !shown(seller, YES).startsWith("반납 확정")
                && q.isOwner(sellerId));
        seller.closeContainer();

        report.check("같은 칸을 또 걸면 \"이미 진행 중\"(잎 그대로)",
                auctions.requestAuction(seller, q.getId(), false) == PlotAuctionManager.ListingResult.ALREADY_LISTED
                        && coins.getCoins(sellerId) == 3_000);
        report.check("시작가 2만은 승인 안 됨(최소 10만) — 명령은 숫자부터 막힘",
                auctions.approveAuction(q.getId(), 20_000, null) == PlotAuctionManager.ApprovalResult.PRICE_TOO_LOW
                        && !parses(source, "plot auction accept " + q.getId() + " 20000"));
        command(source, "plot auction accept " + q.getId() + " 120000");
        listed = auctions.getAuction(q.getId());
        report.check("명령으로 12만에 승인 → 바로 시작", listed != null && listed.state == AuctionState.ACTIVE
                && Long.valueOf(120_000).equals(listed.startingPrice));

        Bot first = fresh(level, coins, 200_000, spot);
        Bot second = fresh(level, coins, 200_000, spot);
        Bot poor = fresh(level, coins, 10_000, spot);
        bots.addAll(List.of(first.getUUID(), second.getUUID(), poor.getUUID()));

        openDetail(first, plots, auctions, q);
        boolean firstLine = shown(first, BID).contains("좌클릭: 120000 잎 (시작가로 첫 입찰)");
        click(first, BID);
        report.check("경매장 → 상세 → 첫 입찰은 시작가 그대로(120000)", firstLine && bid(auctions, q) == 120_000
                && first.getUUID().equals(bidder(auctions, q)));
        first.closeContainer();

        report.check("판매자는 입찰 못 함",
                auctions.placeBid(seller, q.getId(), 125_000) == PlotAuctionManager.BidResult.IS_SELLER);

        openDetail(second, plots, auctions, q);
        click(second, BID);
        boolean plusOne = bid(auctions, q) == 125_000;
        rightClick(second, BID);
        report.check("좌클릭은 +5000(125000), 우클릭은 현재가 +10000(135000)", plusOne && bid(auctions, q) == 135_000
                && second.getUUID().equals(bidder(auctions, q)));
        second.closeContainer();

        report.check("가진 잎보다 많이는 입찰 못 함",
                auctions.placeBid(poor, q.getId(), 140_000) == PlotAuctionManager.BidResult.NOT_ENOUGH_COINS);
        report.check("다음 최소가(140000)보다 낮으면 입찰 못 함",
                auctions.placeBid(first, q.getId(), 137_500) == PlotAuctionManager.BidResult.TOO_LOW);
        report.check("입찰할 때는 잎이 안 빠짐", coins.getCoins(first.getUUID()) == 200_000
                && coins.getCoins(second.getUUID()) == 200_000);

        // 1등(135000)이 잎을 다 써 버리면 2등이 자기 최고가(120000)로 낙찰
        coins.setCoins(second.getUUID(), 0);
        call(auctions, "resolve", auctions.getAuction(q.getId()));
        long payout = 120_000 - Math.round(120_000 * PlotAuctionManager.SALE_FEE_RATE);
        report.check("1등이 잎이 없으면 2등이 120000에 낙찰 — 판매자는 수수료 3% 뺀 " + payout,
                q.isOwner(first.getUUID()) && coins.getCoins(first.getUUID()) == 80_000
                        && coins.getCoins(sellerId) == 3_000 + payout && auctions.getAuction(q.getId()) == null);
        plots.sellPlot(first.getUUID(), q.getId());
        auctions.onPlotReleased(q.getId());

        // ---- 경매 2: 아무도 안 사면 유찰 — 등록비 95% 환불, 4시간 재등록 대기, 반납은 됨 ----
        coins.setCoins(sellerId, PlotManager.PLOT_PRICE + 2_000);
        plots.buyPlot(sellerId, r.getId());
        auctions.requestAuction(seller, r.getId(), false);
        auctions.approveAuction(r.getId(), PlotAuctionManager.MIN_STARTING_PRICE, null);
        call(auctions, "failNoBids", auctions.getAuction(r.getId()));
        PlotAuction failed = auctions.getAuction(r.getId());
        long refund = Math.round(PlotAuctionManager.LISTING_FEE * PlotAuctionManager.FAILED_LISTING_REFUND_RATE);
        report.check("유찰 — 등록비 95%(" + refund + ") 환불, 재등록 대기", failed != null
                && failed.state == AuctionState.COOLDOWN && failed.cooldownUntil != null
                && failed.cooldownUntil > System.currentTimeMillis() && coins.getCoins(sellerId) == refund);
        report.check("재등록 대기 중엔 다시 못 검",
                auctions.requestAuction(seller, r.getId(), false) == PlotAuctionManager.ListingResult.ON_COOLDOWN
                        && !auctions.isInProgress(r.getId()));
        PlotGui.open(seller, plots, auctions);
        click(seller, MAIN_MINE);
        click(seller, slotNamed(seller, r.getId() + "번 부지"));
        click(seller, YES);
        report.check("유찰된 칸은 반납 가능 — 다음 주인이 대기에 안 걸리게 기록도 지움", !r.isOwned()
                && auctions.getAuction(r.getId()) == null && coins.getCoins(sellerId) == refund + PlotManager.SELL_REFUND);
        seller.closeContainer();

        // ---- 경매 3: 관리자가 거절하면 등록비 전액 환불 ----
        coins.setCoins(sellerId, PlotManager.PLOT_PRICE + 2_000);
        plots.buyPlot(sellerId, s.getId());
        auctions.requestAuction(seller, s.getId(), false);
        command(source, "plot auction deny " + s.getId());
        report.check("명령으로 거절 — 등록비 2000 전액 환불, 칸은 그대로 판매자 것",
                auctions.getAuction(s.getId()) == null && s.isOwner(sellerId) && coins.getCoins(sellerId) == 2_000);
        plots.sellPlot(sellerId, s.getId());
        auctions.onPlotReleased(s.getId());

        // ---- 경매 4: 초기화하고 판매 — 낙찰되면 땅을 비우고 넘긴다 ----
        coins.setCoins(sellerId, PlotManager.PLOT_PRICE + 2_000);
        plots.buyPlot(sellerId, t.getId());
        BlockPos house = new BlockPos((t.getMinX() + t.getMaxX()) / 2, PLOT_Y + 1, (t.getMinZ() + t.getMaxZ()) / 2);
        place(seller, level, house.below());
        PlotGui.open(seller, plots, auctions);
        click(seller, MAIN_MINE);
        rightClick(seller, slotNamed(seller, t.getId() + "번 부지"));
        click(seller, RESET);
        boolean resetShown = shown(seller, INFO).contains("초기화 후 판매");
        click(seller, YES);
        seller.closeContainer();
        auctions.approveAuction(t.getId(), PlotAuctionManager.MIN_STARTING_PRICE, null);
        auctions.placeBid(first, t.getId(), PlotAuctionManager.MIN_STARTING_PRICE);
        call(auctions, "resolve", auctions.getAuction(t.getId()));
        boolean houseBefore = level.getBlockState(house).is(Blocks.STONE);
        report.check("초기화 판매로 걸고 낙찰 — 낙찰자 것이 됨(땅은 몇 틱에 걸쳐 비워짐)", resetShown && houseBefore
                && t.isOwner(first.getUUID()));

        report.check("명령: /plot status · /plot auction viewpending·accept·deny", parses(source, "plot status")
                && parses(source, "plot auction viewpending") && parses(source, "plot auction accept 1 100000 at 20")
                && parses(source, "plot auction deny 1"));
        report.finish("본 월드 부지 경매");

        // 반납·초기화 판매는 틱마다 8줄씩 비운다 — 5초 뒤에 땅을 본다
        UUID buyer = first.getUUID();
        SelfTest.later(100, () -> {
            Report later = new Report(source);
            later.check("반납한 칸에 지어 둔 돌이 지워지고 잔디만 남음", level.getBlockState(built).isAir()
                    && level.getBlockState(built.below()).is(Blocks.GRASS_BLOCK));
            later.check("초기화 판매 칸도 비워져서 넘어감", level.getBlockState(house).isAir()
                    && level.getBlockState(house.below()).is(Blocks.GRASS_BLOCK) && t.isOwner(buyer));
            plots.sellPlot(buyer, t.getId());
            auctions.onPlotReleased(t.getId());
            bots.forEach(each -> coins.setCoins(each, 0));
            later.finish("본 월드 부지(5초 뒤 확인)");
        });
    }

    /** 관리자 명령을 콘솔로 돌린다(틱 사이에 부르면 바로 끝까지 돈다). */
    private static void command(CommandSourceStack source, String line) {
        source.getServer().getCommands().performPrefixedCommand(source, line);
    }

    private static long bid(PlotAuctionManager auctions, Plot plot) {
        PlotAuction auction = auctions.getAuction(plot.getId());
        return auction == null || auction.currentBid == null ? 0 : auction.currentBid;
    }

    private static UUID bidder(PlotAuctionManager auctions, Plot plot) {
        PlotAuction auction = auctions.getAuction(plot.getId());
        return auction == null ? null : auction.currentBidderUuid;
    }

    /** 부지 창 → 경매장 → 그 칸 경매 상세. */
    private static void openDetail(Bot bot, PlotManager plots, PlotAuctionManager auctions, Plot plot) {
        PlotGui.open(bot, plots, auctions);
        click(bot, MAIN_AUCTION);
        click(bot, slotNamed(bot, plot.getId() + "번 부지 경매"));
    }

    /** 주인이 없고, 바닥(y 69)이 단단하고 그 위 세 칸이 비어 있는지. */
    /** 땅(y 69)이 다 깔렸고 위 세 칸이 비었는지 — 반납하면 위를 다 지우니 시험은 이런 칸만 쓴다. 부지 창 시험도 쓴다. */
    static boolean isBare(ServerLevel level, Plot plot) {
        for (int x = plot.getMinX(); x <= plot.getMaxX(); x++) {
            for (int z = plot.getMinZ(); z <= plot.getMaxZ(); z++) {
                BlockState ground = level.getBlockState(new BlockPos(x, PLOT_Y, z));
                if (ground.isAir() || ground.canBeReplaced()) {
                    return false;
                }
                for (int y = PLOT_Y + 1; y <= PLOT_Y + 3; y++) {
                    if (!level.getBlockState(new BlockPos(x, y, z)).isAir()) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    /**
     * 2×2 로 붙은 네 칸(a, a 옆 열 b, a 옆 줄 c, 대각 d). 없으면 null. 번호 = 줄 × 8 + 열 + 1.
     * a 의 반대쪽(번호가 작은 쪽)에도 이웃 칸이 있는 묶음을 먼저 고른다 — 경계를 한쪽 이웃만 보고 고치면 드러나게.
     */
    private static Plot[] square(PlotManager plots, List<Plot> bare) {
        for (int first = 1; first >= 0; first--) {
            for (int row = first; row < 3; row++) {
                for (int column = first; column < 7; column++) {
                    int id = row * 8 + column + 1;
                    Plot[] four = {plots.getPlot(id), plots.getPlot(id + 1), plots.getPlot(id + 8), plots.getPlot(id + 9)};
                    if (bare.containsAll(List.of(four))) {
                        return four;
                    }
                }
            }
        }
        return null;
    }

    /** 지난 시험이 중간에 멈춰 남긴 것 — 주인이나 판매자 이름이 SelfTestBot 인 칸·경매를 거둔다. 땅은 건드리지 않는다. */
    static int releaseLeftovers(PlotManager plots, PlotAuctionManager auctions, CoinManager coins) {
        int released = 0;
        for (Plot plot : plots.getPlots().values()) {
            PlotAuction auction = auctions.getAuction(plot.getId());
            if (auction != null && BOT_NAME.equals(coins.getName(auction.sellerUuid))) {
                call(auctions, "deleteAuction", plot.getId());
                released++;
            }
            if (plot.isOwned() && BOT_NAME.equals(coins.getName(plot.getOwner()))) {
                plots.removeOwner(plot.getId());
                released++;
            }
        }
        return released;
    }

    /** private 메서드를 부른다 — 낙찰(5분)·유찰(3시간)을 기다리지 않으려고. */
    static void call(PlotAuctionManager auctions, String name, Object argument) {
        try {
            Class<?> type = argument instanceof Integer ? int.class : argument.getClass();
            Method method = PlotAuctionManager.class.getDeclaredMethod(name, type);
            method.setAccessible(true);
            method.invoke(auctions, argument);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }
}
