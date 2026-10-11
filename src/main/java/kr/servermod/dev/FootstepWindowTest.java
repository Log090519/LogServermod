package kr.servermod.dev;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import kr.servermod.coin.CoinManager;
import kr.servermod.cosmetic.FootstepActionPayload;
import kr.servermod.cosmetic.FootstepEffect;
import kr.servermod.cosmetic.FootstepManager;
import kr.servermod.cosmetic.FootstepWindow;
import kr.servermod.cosmetic.FootstepWindowPayload;
import kr.servermod.dev.SelfTest.Bot;
import kr.servermod.dev.SelfTest.Report;
import kr.servermod.pass.WinterFootstep;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

import static kr.servermod.dev.ShopTest.fresh;

/**
 * /selftest footstepwindow — 발자국 창의 서버 쪽(10-11). 창 그리기는 클라이언트라 미리보기({@code client/DevPreview}
 * footstep)와 진짜 접속 시험({@code footsteplive} + {@code /selftest footstepopen})으로 본다.
 *
 * <p>가짜 플레이어에겐 새 창을 안 여는지, 창 내용(샀는지·켜짐·고른 것·받은 발도장·값)이 맞는지, 신호를 쓰고 읽어도
 * 같은지, 켜고 끄기·모양 고르기가 누를 때마다 바뀌는지, 그리고 받지 말아야 할 것 — 안 샀을 때·안 받은 발도장·없는 순서·
 * 지난 창·닫은 뒤 — 을 거절하는지 본다.
 */
final class FootstepWindowTest {

    private FootstepWindowTest() {
    }

    static int run(CommandSourceStack source, CoinManager coins) {

        Report report = new Report(source);
        ServerLevel level = source.getServer().overworld();
        BlockPos spot = new BlockPos(5000, 101, 5200);
        level.getChunk(spot);
        FootstepManager footsteps = FootstepManager.get();
        FootstepEffect[] effects = FootstepEffect.values();

        Bot walker = fresh(level, coins, 0, spot);
        report.check("우리 모드 신호를 못 받는 플레이어에겐 새 창을 안 연다(예전 상자 창으로)", !FootstepWindow.open(walker));

        // ---- 안 샀을 때 ----
        int session = FootstepWindow.begin(walker);
        FootstepWindowPayload locked = FootstepWindow.payload(walker, session, true);
        report.check("안 샀을 때 창 내용: 잠김 · 꺼짐 · 고른 것 없음 · 받은 발도장 없음 · 값 " + locked.price(),
                locked.open() && !locked.owned() && !locked.on() && locked.selected().isEmpty()
                        && locked.seasonOwned() == 0 && locked.price() > 0);
        FootstepWindow.handle(walker, FootstepActionPayload.of(session, FootstepActionPayload.EFFECT, 2));
        FootstepWindow.handle(walker, FootstepActionPayload.of(session, FootstepActionPayload.TOGGLE, 0));
        report.check("안 샀으면 눌러도 그대로", !FootstepManager.owns(walker) && !footsteps.enabled(walker));

        // ---- 산 뒤 ----
        FootstepManager.unlock(walker);
        FootstepWindowPayload bought = FootstepWindow.payload(walker, session, false);
        report.check("산 뒤 창 내용: 켜짐 · 하트", bought.owned() && bought.on()
                && bought.selected().equals(FootstepEffect.HEART.id()));

        FootstepWindow.handle(walker, FootstepActionPayload.of(session, FootstepActionPayload.TOGGLE, 0));
        report.check("켜짐을 누르면 꺼짐", !footsteps.enabled(walker) && !FootstepWindow.payload(walker, session, false).on());

        FootstepWindow.handle(walker, FootstepActionPayload.of(session, FootstepActionPayload.EFFECT, 2));
        report.check("모양(" + effects[2].displayName() + ")을 고르면 그걸로 바뀌고 다시 켜짐",
                footsteps.effect(walker) == effects[2] && footsteps.enabled(walker)
                        && FootstepWindow.payload(walker, session, false).selected().equals(effects[2].id()));

        FootstepWindow.handle(walker, FootstepActionPayload.of(session, FootstepActionPayload.SEASON, 0));
        FootstepWindow.handle(walker, FootstepActionPayload.of(session, FootstepActionPayload.EFFECT, 99));
        FootstepWindow.handle(walker, FootstepActionPayload.of(session, FootstepActionPayload.SEASON, -1));
        report.check("안 받은 발도장(" + WinterFootstep.values()[0].displayName() + ") · 없는 순서는 거절",
                footsteps.seasonFor(walker) == null && footsteps.effect(walker) == effects[2]);

        // ---- 지난 창 · 닫은 뒤 ----
        int fresh = FootstepWindow.begin(walker);
        FootstepWindow.handle(walker, FootstepActionPayload.of(session, FootstepActionPayload.EFFECT, 4));
        report.check("지난 창 번호로 누르면 무시", footsteps.effect(walker) == effects[2]);
        FootstepWindow.handle(walker, FootstepActionPayload.close(fresh));
        FootstepWindow.handle(walker, FootstepActionPayload.of(fresh, FootstepActionPayload.EFFECT, 4));
        report.check("닫은 뒤에 누르면 무시", footsteps.effect(walker) == effects[2]);

        // ---- 신호를 쓰고 읽어도 같다 ----
        ByteBuf buf = Unpooled.buffer();
        FootstepWindowPayload sample = FootstepWindow.payload(walker, fresh, true);
        FootstepWindowPayload.CODEC.encode(buf, sample);
        FootstepWindowPayload back = FootstepWindowPayload.CODEC.decode(buf);
        ByteBuf actionBuf = Unpooled.buffer();
        FootstepActionPayload action = FootstepActionPayload.of(fresh, FootstepActionPayload.SEASON, 3);
        FootstepActionPayload.CODEC.encode(actionBuf, action);
        report.check("신호를 쓰고 읽어도 같다(창 내용 · 누름)", sample.equals(back)
                && action.equals(FootstepActionPayload.CODEC.decode(actionBuf)));

        FootstepWindow.forget(walker);
        return report.finish("발자국 창");
    }
}
