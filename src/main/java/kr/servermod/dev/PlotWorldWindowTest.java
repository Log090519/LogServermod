package kr.servermod.dev;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import kr.servermod.coin.CoinManager;
import kr.servermod.dev.SelfTest.Bot;
import kr.servermod.dev.SelfTest.Report;
import kr.servermod.plotworld.PlotWorld;
import kr.servermod.plotworld.PlotWorldManager;
import kr.servermod.plotworld.PlotWorldWindow;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.UUID;

/**
 * /selftest plotworldwindow — 부지 관리인 창의 서버 쪽(10-12). 창 그리기는 클라이언트라 미리보기({@code client/DevPreview}
 * plotworld)와 진짜 접속 시험({@code plotworldlive} + {@code /selftest plotworldopen})으로 본다.
 *
 * <p>가짜 플레이어에겐 새 창을 안 여는지, 창 내용(잎 · 바둑판 주인), 사기 · 이어짐 · 이동 · 반납이 상자 창과 같은 함수로
 * 되는지, 그리고 받지 말아야 할 것 — 광장 · 바깥 · 멀리서 · 빈 칸으로 이동 · 남의 칸 반납 · 잎 부족 · 지난 창 · 닫은 뒤 — 을
 * 거절하는지, 신호를 쓰고 읽어도 같은지 본다. 바둑판 가장자리의 비어 있는 붙은 두 칸을 골라 쓰고 끝에 반납한다.
 */
final class PlotWorldWindowTest {

    private PlotWorldWindowTest() {
    }

    static int run(CommandSourceStack source, PlotWorldManager plotWorld, CoinManager coins) {

        Report report = new Report(source);
        ServerLevel level = plotWorld.level();

        if (level == null) {
            report.check("부지 월드 있음", false);
            return report.finish("부지 관리인 창");
        }

        // 남쪽 가장자리 줄에서 비어 있는 붙은 두 칸
        PlotWorld.Cell a = null;
        PlotWorld.Cell b = null;
        int row = PlotWorld.RADIUS - 2;
        for (int x = -PlotWorld.RADIUS; x < PlotWorld.RADIUS; x++) {
            PlotWorld.Cell first = new PlotWorld.Cell(x, row);
            PlotWorld.Cell second = new PlotWorld.Cell(x + 1, row);
            if (plotWorld.owner(first) == null && plotWorld.owner(second) == null) {
                a = first;
                b = second;
                break;
            }
        }
        if (a == null) {
            report.check("비어 있는 붙은 두 칸 찾기", false);
            return report.finish("부지 관리인 창");
        }
        for (int x = a.minX() - 8; x <= b.maxX() + 8; x += 16) {
            level.getChunk(new BlockPos(x, PlotWorld.SURFACE_Y, a.minZ()));
            level.getChunk(new BlockPos(x, PlotWorld.SURFACE_Y, a.maxZ()));
        }

        Bot plain = new Bot(level, UUID.randomUUID());
        report.check("우리 모드 신호를 못 받는 플레이어에겐 새 창을 안 연다(예전 상자 창으로)", !PlotWorldWindow.open(plain));

        UUID id = UUID.randomUUID();
        Bot buyer = new Bot(level, id);
        coins.createPlayer(id, "SelfTestBot");
        coins.setCoins(id, 3 * PlotWorldManager.PRICE);
        BlockPos stand = a.entrance();
        buyer.setPos(stand.getX() + 0.5, stand.getY(), stand.getZ() + 0.5);

        int session = PlotWorldWindow.begin(buyer);
        PlotWorldWindow.Payload first = PlotWorldWindow.payload(buyer, session, true);
        report.check("창 내용: 바둑판 " + first.grid().size() + "칸 · 잎 " + first.coins() + " · " + a.label() + " 빈 칸",
                first.open() && first.grid().size() == PlotWorldWindow.SIDE * PlotWorldWindow.SIDE
                        && first.coins() == 3 * PlotWorldManager.PRICE && first.at(a.x(), a.z()) == PlotWorldWindow.Payload.FREE);

        // ---- 거절 ----
        PlotWorldWindow.handle(buyer, new PlotWorldWindow.Action(session, PlotWorldWindow.Action.BUY, 0, 0));
        PlotWorldWindow.handle(buyer, new PlotWorldWindow.Action(session, PlotWorldWindow.Action.BUY, 99, 0));
        PlotWorldWindow.handle(buyer, new PlotWorldWindow.Action(session, PlotWorldWindow.Action.GOTO, a.x(), a.z()));
        report.check("광장 · 바깥은 못 사고, 빈 칸으로는 이동 안 함", coins.getCoins(id) == 3 * PlotWorldManager.PRICE
                && buyer.teleports.isEmpty());

        buyer.setPos(stand.getX() + 50.5, stand.getY(), stand.getZ() + 0.5);
        PlotWorldWindow.handle(buyer, new PlotWorldWindow.Action(session, PlotWorldWindow.Action.BUY, a.x(), a.z()));
        report.check("연 자리에서 멀어지면 거절", plotWorld.owner(a) == null);
        buyer.setPos(stand.getX() + 0.5, stand.getY(), stand.getZ() + 0.5);

        // ---- 사기 ----
        PlotWorldWindow.handle(buyer, new PlotWorldWindow.Action(session, PlotWorldWindow.Action.BUY, a.x(), a.z()));
        report.check(a.label() + " 사기 → 내 칸 · 잎 -" + PlotWorldManager.PRICE + " · 그 부지 앞으로(상자 창과 같은 함수)",
                id.equals(plotWorld.owner(a)) && coins.getCoins(id) == 2 * PlotWorldManager.PRICE
                        && !buyer.teleports.isEmpty());

        PlotWorldWindow.handle(buyer, new PlotWorldWindow.Action(session, PlotWorldWindow.Action.BUY, b.x(), b.z()));
        report.check("산 뒤엔 그 창이 끝 — 같은 창 번호로는 무시", plotWorld.owner(b) == null);

        buyer.setPos(stand.getX() + 0.5, stand.getY(), stand.getZ() + 0.5);
        session = PlotWorldWindow.begin(buyer);
        PlotWorldWindow.handle(buyer, new PlotWorldWindow.Action(session, PlotWorldWindow.Action.BUY, b.x(), b.z()));
        PlotWorldWindow.Payload joined = PlotWorldWindow.payload(buyer, PlotWorldWindow.begin(buyer), false);
        report.check("붙은 " + b.label() + " 도 사면 두 칸이 도로로 이어진 내 칸",
                joined.at(a.x(), a.z()) == PlotWorldWindow.Payload.MINE_JOINED
                        && joined.at(b.x(), b.z()) == PlotWorldWindow.Payload.MINE_JOINED);

        // ---- 이동 · 반납 ----
        buyer.setPos(stand.getX() + 0.5, stand.getY(), stand.getZ() + 0.5);
        session = PlotWorldWindow.begin(buyer);
        int moves = buyer.teleports.size();
        PlotWorldWindow.handle(buyer, new PlotWorldWindow.Action(session, PlotWorldWindow.Action.GOTO, b.x(), b.z()));
        report.check("내 칸으로 이동", buyer.teleports.size() == moves + 1);

        buyer.setPos(stand.getX() + 0.5, stand.getY(), stand.getZ() + 0.5);
        session = PlotWorldWindow.begin(buyer);
        long before = coins.getCoins(id);
        PlotWorldWindow.handle(buyer, new PlotWorldWindow.Action(session, PlotWorldWindow.Action.SELL, a.x(), a.z()));
        report.check(a.label() + " 반납 → 빈 칸 · 잎 +" + PlotWorldManager.REFUND, plotWorld.owner(a) == null
                && coins.getCoins(id) == before + PlotWorldManager.REFUND);

        PlotWorldWindow.handle(buyer, new PlotWorldWindow.Action(session, PlotWorldWindow.Action.SELL, a.x(), a.z()));
        report.check("내 것이 아닌 칸 반납은 거절", coins.getCoins(id) == before + PlotWorldManager.REFUND);

        coins.setCoins(id, 0);
        PlotWorldWindow.handle(buyer, new PlotWorldWindow.Action(session, PlotWorldWindow.Action.BUY, a.x(), a.z()));
        report.check("잎이 모자라면 못 삼", plotWorld.owner(a) == null);

        PlotWorldWindow.handle(buyer, new PlotWorldWindow.Action(session, PlotWorldWindow.Action.CLOSE, 0, 0));
        coins.setCoins(id, PlotWorldManager.PRICE);
        PlotWorldWindow.handle(buyer, new PlotWorldWindow.Action(session, PlotWorldWindow.Action.BUY, a.x(), a.z()));
        report.check("닫은 뒤에 누르면 무시", plotWorld.owner(a) == null);

        // ---- 신호 ----
        PlotWorldWindow.Payload sample = PlotWorldWindow.payload(buyer, 9, true);
        ByteBuf buf = Unpooled.buffer();
        PlotWorldWindow.Payload.CODEC.encode(buf, sample);
        PlotWorldWindow.Action action = new PlotWorldWindow.Action(9, PlotWorldWindow.Action.SELL, -3, 4);
        ByteBuf actionBuf = Unpooled.buffer();
        PlotWorldWindow.Action.CODEC.encode(actionBuf, action);
        report.check("신호를 쓰고 읽어도 같다(창 내용 · 누름)", sample.equals(PlotWorldWindow.Payload.CODEC.decode(buf))
                && action.equals(PlotWorldWindow.Action.CODEC.decode(actionBuf)));

        // 뒷정리 — 남은 내 칸 반납
        if (id.equals(plotWorld.owner(b))) {
            plotWorld.sell(buyer, b);
        }
        report.check("뒷정리 — 시험 칸 둘 다 빈 칸", plotWorld.owner(a) == null && plotWorld.owner(b) == null);
        PlotWorldWindow.forget(buyer);

        return report.finish("부지 관리인 창");
    }

    /**
     * 진짜 접속 시험 {@code plotworldlive} 용 — 접속한 사람에게 잎 10만을 주고 부지 관리인 창을 연다. 클라이언트가 빈 칸을 사면
     * 서버가 부지로 데려가고, 14초 뒤 창을 다시 열어 그 칸을 반납해 본다. 정품 인증 서버(진짜 서버)에서는 하지 않는다.
     */
    static int openForPlayers(CommandSourceStack source, CoinManager coins) {

        Report report = new Report(source);
        MinecraftServer server = source.getServer();

        if (server.usesAuthentication()) {
            report.check("정품 인증 서버에서는 하지 않는다(진짜 사람에게 잎을 주므로)", false);
            return report.finish("부지 관리인 창 열기");
        }

        for (ServerPlayer player : server.getPlayerList().getPlayers()) {

            if (player instanceof FakePlayer) {
                continue;
            }

            coins.addCoins(player.getUUID(), 100_000);
            report.check(player.getName().getString() + " 에게 부지 관리인 창 열기(잎 10만)", PlotWorldWindow.open(player));
            SelfTest.later(20 * 14, () -> PlotWorldWindow.open(player));
        }

        return report.finish("부지 관리인 창 열기");
    }
}
