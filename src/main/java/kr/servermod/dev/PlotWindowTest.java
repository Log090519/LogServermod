package kr.servermod.dev;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import kr.servermod.coin.CoinManager;
import kr.servermod.dev.SelfTest.Bot;
import kr.servermod.dev.SelfTest.Report;
import kr.servermod.plot.Plot;
import kr.servermod.plot.PlotActionPayload;
import kr.servermod.plot.PlotAuctionManager;
import kr.servermod.plot.PlotManager;
import kr.servermod.plot.PlotWindow;
import kr.servermod.plot.PlotWindowPayload;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.Comparator;
import java.util.UUID;

import static kr.servermod.dev.ShopTest.fresh;

/**
 * /selftest plotwindow — 부지 관리 창의 서버 쪽(10-10). 창 그리기는 클라이언트라 미리보기({@code client/DevPreview} plot)와
 * 진짜 접속 시험({@code plotlive} + {@code /selftest plotopen})으로 본다.
 *
 * <p>가짜 플레이어에겐 새 창을 안 여는지, 창 내용(32칸의 자리·주인·값·환급·가진 수)이 맞는지, 신호를 쓰고 읽어도 같은지,
 * 사기·반납이 되는지, 그리고 받지 말아야 할 것 — 이미 산 칸 또 사기·남의 칸 사기와 반납·멀리서·관리자 아닌 승인 관리·
 * 지난 창·닫은 뒤 — 을 거절하는지 본다. 칸은 주인 없고 땅이 빈 칸만 쓴다(반납하면 위를 다 지운다 — {@link MainPlotTest}).
 */
final class PlotWindowTest {

    private PlotWindowTest() {
    }

    static int run(CommandSourceStack source, PlotManager plots, PlotAuctionManager auctions, CoinManager coins) {

        Report report = new Report(source);
        ServerLevel level = source.getServer().overworld();
        BlockPos spot = new BlockPos(-60, 70, 150);

        Bot plain = fresh(level, coins, 0, spot);
        report.check("우리 모드 신호를 못 받는 플레이어에겐 새 창을 안 연다(부지 주민은 예전 상자 창으로)",
                !PlotWindow.open(plain));

        Plot target = barePlot(level, plots);
        if (target == null) {
            report.check("시험에 쓸 주인 없고 땅이 빈 칸이 있음", false);
            return report.finish("부지 관리 창");
        }
        int id = target.getId();

        // ---- 창 내용 ----
        Bot buyer = fresh(level, coins, 100_000, spot);
        UUID uuid = buyer.getUUID();
        int session = PlotWindow.begin(buyer);
        PlotWindowPayload payload = PlotWindow.payload(buyer, session, true);
        PlotWindowPayload.Entry entry = entry(payload, id);
        report.check("창 내용: 32칸 · " + id + "번 빈 땅(자리 그대로) · 잎 100,000 · 가진 0 / 4 · 값·환급 · 관리자 아님",
                payload.plots().size() == 32 && entry != null && entry.status() == PlotWindowPayload.FREE
                        && entry.minX() == target.getMinX() && entry.maxX() == target.getMaxX()
                        && entry.minZ() == target.getMinZ() && entry.maxZ() == target.getMaxZ() && !entry.auction()
                        && payload.coins() == 100_000 && payload.owned() == 0
                        && payload.maxPlots() == PlotManager.MAX_PLOTS_PER_PLAYER
                        && payload.price() == PlotManager.PLOT_PRICE && payload.refund() == PlotManager.SELL_REFUND
                        && !payload.admin());

        ByteBuf buf = Unpooled.buffer();
        PlotWindowPayload.CODEC.encode(buf, payload);
        report.check("신호를 쓰고 읽어도 같음", PlotWindowPayload.CODEC.decode(buf).equals(payload));

        // ---- 사기 ----
        PlotWindow.handle(buyer, PlotActionPayload.of(session, PlotActionPayload.BUY, id));
        PlotWindowPayload bought = PlotWindow.payload(buyer, session, false);
        report.check("사기 → " + id + "번이 내 부지 · 잎 -" + PlotManager.PLOT_PRICE + " · 창에도 내 부지 1칸",
                target.isOwner(uuid) && coins.getCoins(uuid) == 100_000 - PlotManager.PLOT_PRICE
                        && entry(bought, id).status() == PlotWindowPayload.MINE && bought.owned() == 1);

        // ---- 거절: 또 사기 · 남이 사기·반납 · 멀리서 반납 · 관리자 아닌 승인 관리 ----
        PlotWindow.handle(buyer, PlotActionPayload.of(session, PlotActionPayload.BUY, id));
        Bot other = fresh(level, coins, 100_000, spot);
        int otherSession = PlotWindow.begin(other);
        PlotWindow.handle(other, PlotActionPayload.of(otherSession, PlotActionPayload.BUY, id));
        PlotWindow.handle(other, PlotActionPayload.of(otherSession, PlotActionPayload.RELEASE, id));
        boolean seenAsOther = entry(PlotWindow.payload(other, otherSession, false), id).status() == PlotWindowPayload.OTHER;
        PlotWindow.handle(other, PlotActionPayload.of(otherSession, PlotActionPayload.ADMIN, 0));
        boolean noAdmin = other.containerMenu == other.inventoryMenu;
        buyer.setPos(spot.getX() + 12.5, spot.getY(), spot.getZ() + 0.5);
        PlotWindow.handle(buyer, PlotActionPayload.of(session, PlotActionPayload.RELEASE, id));
        boolean farKept = target.isOwner(uuid);
        buyer.setPos(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5);
        report.check("거절: 이미 산 칸 또 사기 · 남의 칸 사기와 반납(남에겐 '주인 있음'으로 보임) · 관리자 아닌 승인 관리 · "
                        + "12블록 밖에서 반납 — 잎·주인 그대로",
                target.isOwner(uuid) && coins.getCoins(uuid) == 100_000 - PlotManager.PLOT_PRICE
                        && coins.getCoins(other.getUUID()) == 100_000 && seenAsOther && noAdmin && farKept);

        // ---- 반납 ----
        PlotWindow.handle(buyer, PlotActionPayload.of(session, PlotActionPayload.RELEASE, id));
        report.check("반납 → 빈 땅 · 잎 +" + PlotManager.SELL_REFUND,
                !target.isOwned() && coins.getCoins(uuid) == 100_000 - PlotManager.PLOT_PRICE + PlotManager.SELL_REFUND
                        && entry(PlotWindow.payload(buyer, session, false), id).status() == PlotWindowPayload.FREE);

        // ---- 지난 창 · 닫은 뒤 ----
        int again = PlotWindow.begin(buyer);
        PlotWindow.handle(buyer, PlotActionPayload.of(session, PlotActionPayload.BUY, id));
        PlotWindow.handle(buyer, PlotActionPayload.close(again));
        PlotWindow.handle(buyer, PlotActionPayload.of(again, PlotActionPayload.BUY, id));
        report.check("지난 창 번호·닫은 뒤의 신호는 무시", !target.isOwned());

        return report.finish("부지 관리 창");
    }

    /**
     * /selftest plotopen — 접속한 진짜 플레이어(개발 클라이언트)에게 잎 10만을 주고 부지 관리 창을 연다. 시험에 쓸 칸(주인 없고
     * 땅이 빈 칸)은 클라이언트 미리보기 {@code plotlive} 가 알 수 있게 경험치 레벨로 알려 준다(개발 시험 전용 꼼수 — 칸 번호 = 레벨).
     */
    static int openForPlayers(CommandSourceStack source, PlotManager plots, CoinManager coins) {

        Report report = new Report(source);
        ServerLevel level = source.getServer().overworld();
        Plot target = barePlot(level, plots);

        for (ServerPlayer player : source.getServer().getPlayerList().getPlayers()) {

            if (player instanceof FakePlayer) {
                continue;
            }

            if (target == null) {
                report.check("시험에 쓸 주인 없고 땅이 빈 칸이 있음", false);
                continue;
            }

            coins.setCoins(player.getUUID(), 100_000);
            player.giveExperienceLevels(target.getId() - player.experienceLevel);
            report.check(player.getName().getString() + " 에게 부지 관리 창 열기(시험 칸 " + target.getId() + "번)",
                    PlotWindow.open(player));
        }

        return report.finish("부지 관리 창 열기");
    }

    private static Plot barePlot(ServerLevel level, PlotManager plots) {
        return plots.getPlots().values().stream()
                .filter(plot -> !plot.isOwned() && MainPlotTest.isBare(level, plot))
                .min(Comparator.comparingInt(Plot::getId)).orElse(null);
    }

    private static PlotWindowPayload.Entry entry(PlotWindowPayload payload, int id) {
        return payload.plots().stream().filter(each -> each.id() == id).findFirst().orElse(null);
    }
}
