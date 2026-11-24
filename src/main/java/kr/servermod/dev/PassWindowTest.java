package kr.servermod.dev;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import kr.servermod.coin.CoinManager;
import kr.servermod.dev.SelfTest.Bot;
import kr.servermod.dev.SelfTest.Report;
import kr.servermod.enchant.ModItems;
import kr.servermod.pass.SeasonPassActionPayload;
import kr.servermod.pass.SeasonPassManager;
import kr.servermod.pass.SeasonPassWindow;
import kr.servermod.pass.SeasonPassWindowPayload;
import kr.servermod.pass.WinterAura;
import kr.servermod.pass.WinterCosmetics;
import kr.servermod.pass.WinterHeld;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

import java.util.UUID;

import static kr.servermod.dev.ShopTest.fresh;
import static kr.servermod.pass.SeasonPassActionPayload.CLAIM;
import static kr.servermod.pass.SeasonPassActionPayload.CLAIM_ALL;
import static kr.servermod.pass.SeasonPassActionPayload.OFF;
import static kr.servermod.pass.SeasonPassActionPayload.PRESS;

/**
 * /selftest passwindow — 시즌패스 창의 서버 쪽(10-11). 창 그리기는 클라이언트라 미리보기({@code client/DevPreview} pass)와
 * 진짜 접속 시험({@code passlive} + {@code /selftest passopen})으로 본다.
 *
 * <p>가짜 플레이어에겐 새 창을 안 여는지, 창 내용(점수·유료 줄·받은 칸·겨울 꾸미기)이 맞는지, 받기·모두 받기·켜기·끄기·
 * 꺼내기가 상자 창과 같은 결과인지, 그리고 받지 말아야 할 것 — 잠긴 유료 줄·안 닿은 단계·없는 단계·발도장 줄·안 가진
 * 꾸미기·지난 창·닫은 뒤 — 을 거절하는지, 신호를 쓰고 읽어도 같은지 본다. 매번 새 사람으로 한다(받은 기록이 DB 에 남는다).
 */
final class PassWindowTest {

    private PassWindowTest() {
    }

    static int run(CommandSourceStack source, SeasonPassManager pass, CoinManager coins) {

        Report report = new Report(source);
        ServerLevel level = source.getServer().overworld();
        BlockPos spot = new BlockPos(5000, 101, 5280);
        level.getChunk(spot);
        WinterCosmetics cosmetics = pass.cosmetics();
        WinterCosmetics.Kind aura = WinterCosmetics.Kind.AURA;
        WinterCosmetics.Kind held = WinterCosmetics.Kind.HELD;

        Bot plain = fresh(level, coins, 0, spot);
        report.check("우리 모드 신호를 못 받는 플레이어에겐 새 창을 안 연다(예전 상자 창으로)", !SeasonPassWindow.open(plain));

        Bot bot = fresh(level, coins, 0, spot);
        UUID id = bot.getUUID();
        int session = SeasonPassWindow.begin(bot);
        SeasonPassWindowPayload start = SeasonPassWindow.payload(bot, session, true);
        report.check("처음 창 내용: 0점 · 유료 줄 잠김 · 받은 칸 없음 · 꾸미기 없음 · 플레이 점수까지 " + start.playLeft() + "초",
                start.open() && start.points() == 0 && !start.premium() && start.claimedFree() == 0
                        && start.claimedPaid() == 0 && start.owned().size() == WinterCosmetics.Kind.values().length
                        && start.owned().stream().allMatch(bits -> bits == 0)
                        && start.chosen().stream().allMatch(index -> index == -1) && start.playLeft() > 0);

        // ---- 한 칸 받기 ----
        pass.adjustPoints(id, 250);
        long before = coins.getCoins(id);
        SeasonPassWindow.handle(bot, SeasonPassActionPayload.of(session, CLAIM, 2, 0));
        SeasonPassWindowPayload got = SeasonPassWindow.payload(bot, session, false);
        report.check("250점(2단계)에서 무료 2단계 칸 → 잎 5,000 · 받은 칸에 표시",
                coins.getCoins(id) == before + 5_000 && got.points() == 250 && got.claimed(2, false));

        SeasonPassWindow.handle(bot, SeasonPassActionPayload.of(session, CLAIM, 2, 0));
        report.check("두 번 눌러도 한 번만", coins.getCoins(id) == before + 5_000);

        SeasonPassWindow.handle(bot, SeasonPassActionPayload.of(session, CLAIM, 1, 1));
        SeasonPassWindow.handle(bot, SeasonPassActionPayload.of(session, CLAIM, 4, 0));
        report.check("유료 줄이 잠겨 있으면·안 닿은 4단계는 못 받음",
                !pass.claimed(bot, 1, SeasonPassManager.Track.PAID) && !pass.claimed(bot, 4, SeasonPassManager.Track.FREE));

        SeasonPassWindow.handle(bot, SeasonPassActionPayload.of(session, CLAIM, kr.servermod.pass.SeasonPass.TIERS + 1, 0));
        SeasonPassWindow.handle(bot, SeasonPassActionPayload.of(session, CLAIM, 0, 0));
        SeasonPassWindow.handle(bot, SeasonPassActionPayload.of(session, CLAIM, 2, 7));
        SeasonPassWindowPayload odd = SeasonPassWindow.payload(bot, session, false);
        report.check("없는 단계·줄은 무시", odd.claimedFree() == got.claimedFree() && odd.claimedPaid() == 0
                && coins.getCoins(id) == before + 5_000);

        // ---- 유료 줄을 열고 모두 받기 ----
        pass.setPremium(id, true);
        pass.adjustPoints(id, 200);
        SeasonPassWindow.handle(bot, SeasonPassActionPayload.of(session, CLAIM_ALL, 0, 0));
        SeasonPassWindowPayload all = SeasonPassWindow.payload(bot, session, false);
        report.check("유료 줄을 열고 450점(4단계)에서 모두 받기 → 무료 2·4, 유료 1~4 다 받음",
                all.premium() && all.claimed(2, false) && all.claimed(4, false) && all.claimed(1, true)
                        && all.claimed(2, true) && all.claimed(3, true) && all.claimed(4, true) && !all.claimed(5, true));
        report.check("받은 꾸미기가 창에 — 오라 눈구름(받자마자 켜짐) · 사탕 지팡이(가방에 있음)",
                all.owns(aura, 0) && all.chosen(aura) == 0 && all.owns(held, 0) && all.inBag(held, 0)
                        && !all.owns(aura, 1));

        // ---- 끄기 · 켜기 ----
        SeasonPassWindow.handle(bot, SeasonPassActionPayload.of(session, OFF, aura.ordinal(), 0));
        report.check("오라 끄기", cosmetics.chosen(bot, aura) == null
                && SeasonPassWindow.payload(bot, session, false).chosen(aura) == -1);

        SeasonPassWindow.handle(bot, SeasonPassActionPayload.of(session, PRESS, aura.ordinal(), 0));
        SeasonPassWindow.handle(bot, SeasonPassActionPayload.of(session, PRESS, aura.ordinal(), 1));
        report.check("오라 눈구름 다시 켜기 · 안 가진 별빛 고리는 못 켬", cosmetics.chosen(bot, aura) == WinterAura.SNOW_CLOUD);

        SeasonPassWindow.handle(bot, SeasonPassActionPayload.of(session, PRESS, WinterCosmetics.Kind.FOOTSTEP.ordinal(), 0));
        SeasonPassWindow.handle(bot, SeasonPassActionPayload.of(session, OFF, held.ordinal(), 0));
        SeasonPassWindow.handle(bot, SeasonPassActionPayload.of(session, PRESS, 99, 0));
        report.check("발도장 줄(발자국 창에서)·손에 드는 것 끄기·없는 종류는 무시",
                cosmetics.chosen(bot, WinterCosmetics.Kind.FOOTSTEP) == null
                        && cosmetics.chosen(bot, aura) == WinterAura.SNOW_CLOUD);

        // ---- 꺼내기 ----
        Inventory inventory = bot.getInventory();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            if (inventory.getItem(slot).is(ModItems.CANDY_CANE)) {
                inventory.setItem(slot, ItemStack.EMPTY);
            }
        }
        SeasonPassWindow.handle(bot, SeasonPassActionPayload.of(session, PRESS, held.ordinal(), 0));
        report.check("잃어버린 사탕 지팡이를 다시 꺼냄", WinterCosmetics.countItem(bot, WinterHeld.CANDY_CANE) == 1
                && SeasonPassWindow.payload(bot, session, false).inBag(held, 0));
        SeasonPassWindow.handle(bot, SeasonPassActionPayload.of(session, PRESS, held.ordinal(), 0));
        report.check("가방에 있으면 또 안 줌", WinterCosmetics.countItem(bot, WinterHeld.CANDY_CANE) == 1);

        // ---- 내 부지로(11-13) — 유료 줄 없으면 거절, 있으면 /부지 처럼 3초 기다리기 시작 · 창은 닫힘 ----
        kr.servermod.plot.PlotManager plots = kr.servermod.plot.PlotManager.instance();
        if (plots != null) {
            bot.setOnGround(true);
            plots.clearHurtForTest(id);
            pass.setPremium(id, false); // 위에서 유료 줄을 열어 두었다 — 먼저 닫힌 채로
            int plotSession = SeasonPassWindow.begin(bot);
            SeasonPassWindow.handle(bot, SeasonPassActionPayload.of(plotSession, SeasonPassActionPayload.PLOT, 0, 0));
            boolean refused = !plots.waitingForTest(id);
            pass.setPremium(id, true);
            plotSession = SeasonPassWindow.begin(bot);
            SeasonPassWindow.handle(bot, SeasonPassActionPayload.of(plotSession, SeasonPassActionPayload.PLOT, 0, 0));
            boolean waiting = plots.waitingForTest(id);
            SeasonPassWindow.handle(bot, SeasonPassActionPayload.of(plotSession, CLAIM, 1, 0));
            report.check("내 부지로: 유료 줄 없으면 거절 · 있으면 /부지 처럼 3초 기다리기 시작 · 누른 뒤 그 창 번호는 끝남",
                    refused && waiting && !pass.claimed(bot, 1, SeasonPassManager.Track.FREE));
            plots.deleteForTest(id);
            pass.setPremium(id, true); // 아래 시험은 유료 줄이 열린 채로 이어 간다
        }

        // ---- 지난 창 · 닫은 뒤 ----
        pass.adjustPoints(id, 200);
        int fresh = SeasonPassWindow.begin(bot);
        SeasonPassWindow.handle(bot, SeasonPassActionPayload.of(session, CLAIM, 6, 0));
        report.check("지난 창 번호로 누르면 무시", !pass.claimed(bot, 6, SeasonPassManager.Track.FREE));
        SeasonPassWindow.handle(bot, SeasonPassActionPayload.close(fresh));
        SeasonPassWindow.handle(bot, SeasonPassActionPayload.of(fresh, CLAIM, 6, 0));
        report.check("닫은 뒤에 누르면 무시", !pass.claimed(bot, 6, SeasonPassManager.Track.FREE));

        // ---- 신호를 쓰고 읽어도 같다 ----
        SeasonPassWindowPayload sample = SeasonPassWindow.payload(bot, fresh, true);
        ByteBuf buf = Unpooled.buffer();
        SeasonPassWindowPayload.CODEC.encode(buf, sample);
        SeasonPassActionPayload action = SeasonPassActionPayload.of(fresh, PRESS, held.ordinal(), 2);
        ByteBuf actionBuf = Unpooled.buffer();
        SeasonPassActionPayload.CODEC.encode(actionBuf, action);
        report.check("신호를 쓰고 읽어도 같다(창 내용 · 누름)", sample.equals(SeasonPassWindowPayload.CODEC.decode(buf))
                && action.equals(SeasonPassActionPayload.CODEC.decode(actionBuf)));

        // ---- 1.7.0 40단계 — 33단계 위도 받은 칸에 표시(예전 int 비트는 32칸까지라 넘쳤다) ----
        pass.adjustPoints(id, kr.servermod.pass.SeasonPass.MAX_POINTS);
        int last = SeasonPassWindow.begin(bot);
        SeasonPassWindow.handle(bot, SeasonPassActionPayload.of(last, CLAIM_ALL, 0, 0));
        SeasonPassWindowPayload full = SeasonPassWindow.payload(bot, last, false);
        ByteBuf fullBuf = Unpooled.buffer();
        SeasonPassWindowPayload.CODEC.encode(fullBuf, full);
        SeasonPassWindowPayload fullBack = SeasonPassWindowPayload.CODEC.decode(fullBuf);
        report.check("40단계까지 모두 받기 → 33 · 40단계 무료 · 유료 칸도 받은 표시, 신호로 보내도 같음(점수 " + full.points()
                        + " · 유료 " + full.premium() + " · 무료 " + Long.toBinaryString(full.claimedFree()) + " · 유료 칸 "
                        + Long.toBinaryString(full.claimedPaid()) + ")",
                fullBack.claimed(33, true) && fullBack.claimed(40, true) && fullBack.claimed(40, false)
                        && fullBack.claimed(32, false) && fullBack.equals(full));

        SeasonPassWindow.forget(bot);
        return report.finish("시즌패스 창");
    }

    /**
     * 진짜 접속 시험 {@code passlive} 용 — 접속한 사람에게 1,240점(12단계)과 유료 줄을 준다. 창은 클라이언트가 인벤토리의
     * 시즌패스 단추로 연다. 정품 인증 서버(진짜 서버)에서는 하지 않는다 — 진짜 사람의 시즌패스를 바꾸게 된다.
     */
    static int openForPlayers(CommandSourceStack source, SeasonPassManager pass) {

        Report report = new Report(source);
        MinecraftServer server = source.getServer();

        if (server.usesAuthentication()) {
            report.check("정품 인증 서버에서는 하지 않는다(진짜 사람의 시즌패스를 바꾸므로)", false);
            return report.finish("시즌패스 점수 주기");
        }

        for (ServerPlayer player : server.getPlayerList().getPlayers()) {

            if (player instanceof FakePlayer) {
                continue;
            }

            pass.setPremium(player.getUUID(), true);
            pass.adjustPoints(player.getUUID(), 1_240 - pass.points(player));
            report.check(player.getName().getString() + " 에게 1,240점 · 유료 줄", pass.points(player) == 1_240
                    && pass.premium(player));
        }

        return report.finish("시즌패스 점수 주기");
    }
}
