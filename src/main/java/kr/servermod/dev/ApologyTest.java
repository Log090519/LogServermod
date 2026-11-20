package kr.servermod.dev;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import kr.servermod.admin.Apology;
import kr.servermod.coin.CoinManager;
import kr.servermod.dev.SelfTest.Bot;
import kr.servermod.dev.SelfTest.Report;
import kr.servermod.enchant.ModItems;
import kr.servermod.tutorial.TutorialRun;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;

import java.util.List;
import java.util.UUID;

import static kr.servermod.dev.ShopTest.fresh;

/**
 * 1.6.0 에 11-20 더한 둘.
 * <ul>
 *   <li>/selftest apology — 사과 보상: 명령 한 번에 전원(오프라인은 다음 접속) · 한 사람 한 번 · 여럿이면 한꺼번에 · 튜토리얼 중 미룸 ·
 *   잎을 못 주면 다음에 다시 · 취소 · 창 신호 오고 감 · 채팅 한 줄.</li>
 *   <li>/selftest exporb — 경험치 구슬: 우클릭 한 번에 5레벨 · 하나 줄어듦 · 쉬는 동안 안 됨 · 창작 모드는 안 줄어듦 · 마시는 동작 없음.</li>
 * </ul>
 */
final class ApologyTest {

    private ApologyTest() {
    }

    static int run(CommandSourceStack source, CoinManager coins) {

        Report report = new Report(source);
        ServerLevel level = source.getServer().overworld();
        BlockPos spot = new BlockPos(5000, 101, 5600);
        level.getChunk(spot);
        Apology apology = Apology.instance();
        if (apology == null) {
            report.check("사과 보상이 켜져 있음", false);
            return report.finish("사과 보상");
        }

        // ---- 둘에게: 접속한 사람은 바로, 아닌 사람은 다음 접속 때
        Bot here = fresh(level, coins, 100, spot);
        Bot away = fresh(level, coins, 100, spot);
        Apology.Issued first = apology.issueTo(5_000, "시험 사과", "selftest", List.of(here.getUUID(), away.getUUID()));
        report.check("대상 둘에게 넣음", first != null && first.targets() == 2);
        if (first == null) {
            return report.finish("사과 보상");
        }
        int got = apology.deliver(here);
        report.check("받으면 잎 +5,000 · 받은 기록 · 채팅 한 줄",
                got == 1 && coins.getCoins(here.getUUID()) == 5_100 && apology.given(here.getUUID(), first.id())
                        && here.chat.stream().anyMatch(line -> line.contains("[사과 보상]") && line.contains("+5,000 잎")));
        report.check("안 들어온 사람은 아직 안 받음", !apology.given(away.getUUID(), first.id())
                && coins.getCoins(away.getUUID()) == 100);
        apology.deliver(here);
        apology.forget(here.getUUID());
        apology.deliver(here);
        report.check("두 번 불러도 · 나갔다 들어와도 한 번", coins.getCoins(here.getUUID()) == 5_100);
        report.check("다음 접속 때 받음", apology.deliver(away) == 1 && coins.getCoins(away.getUUID()) == 5_100);

        // ---- 여럿이 쌓였으면 한꺼번에(창은 차례로)
        Bot many = fresh(level, coins, 0, spot);
        Apology.Issued a = apology.issueTo(1_000, "첫째", "selftest", List.of(many.getUUID()));
        Apology.Issued b = apology.issueTo(2_000, "둘째", "selftest", List.of(many.getUUID()));
        report.check("쌓인 둘을 한꺼번에", a != null && b != null && apology.deliver(many) == 2
                && coins.getCoins(many.getUUID()) == 3_000);

        // ---- 잎을 못 주면(장부에 없는 사람) 기록을 지워 다음에 다시
        Bot ghost = new Bot(level, UUID.randomUUID());
        ghost.setPos(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5);
        Apology.Issued lost = apology.issueTo(700, "장부 없음", "selftest", List.of(ghost.getUUID()));
        boolean failedOnce = apology.deliver(ghost) == 0 && lost != null && !apology.given(ghost.getUUID(), lost.id());
        coins.createPlayer(ghost.getUUID(), "SelfTestBot");
        report.check("잎을 못 주면 받은 기록을 지우고 다음에 다시", failedOnce
                && apology.deliver(ghost) == 1 && coins.getCoins(ghost.getUUID()) == 700);

        // ---- 취소: 아직 안 받은 사람 몫만
        Bot late = fresh(level, coins, 0, spot);
        Apology.Issued wrong = apology.issueTo(9_999, "잘못 친 것", "selftest", List.of(late.getUUID(), here.getUUID()));
        apology.forget(here.getUUID());
        apology.deliver(here);
        int removed = wrong == null ? -1 : apology.cancel(wrong.id());
        apology.forget(late.getUUID());
        report.check("취소하면 안 받은 사람 몫만 지움 · 받은 사람 잎은 그대로", removed == 1 && apology.deliver(late) == 0
                && coins.getCoins(late.getUUID()) == 0 && coins.getCoins(here.getUUID()) == 5_100 + 9_999);

        // ---- 튜토리얼 무대에 맡긴 동안은 미룸(끝나면 잎을 맡긴 값으로 되돌려서 그동안 준 잎이 사라진다)
        TutorialRun run = TutorialRun.instance();
        Bot trainee = fresh(level, coins, 300, spot);
        boolean started = run != null && run.start(trainee);
        Apology.Issued later = apology.issueTo(4_000, "무대 중", "selftest", List.of(trainee.getUUID()));
        boolean held = apology.deliver(trainee) == 0 && later != null && !apology.given(trainee.getUUID(), later.id());
        if (started) {
            run.finish(trainee, false);
        }
        report.check("튜토리얼 중엔 미루고 끝난 뒤 받음 · 받은 잎이 사라지지 않음", started && held
                && apology.deliver(trainee) == 1 && coins.getCoins(trainee.getUUID()) == 4_300);

        // ---- 전원: DB 의 모든 사람이 대상(시험 봇이 많으니 바로 취소)
        int everyone = apology.countPlayers();
        Apology.Issued all = apology.issue(1, "전원 시험", "selftest");
        int cancelled = all == null ? -1 : apology.cancel(all.id());
        report.check("전원 = 장부의 모든 사람(" + everyone + "명) · 바로 취소", all != null && all.targets() == everyone
                && cancelled == everyone);

        // ---- 창 신호
        Apology.Notice notice = new Apology.Notice(12, 100_000, "서버 점검이 길어져 죄송합니다. 한 줄 더 길게 써 봅니다.", false);
        ByteBuf buf = Unpooled.buffer();
        Apology.Notice.CODEC.encode(buf, notice);
        report.check("창 신호가 그대로 오고 감", Apology.Notice.CODEC.decode(buf).equals(notice));

        return report.finish("사과 보상");
    }

    static int expOrb(CommandSourceStack source) {

        Report report = new Report(source);
        ServerLevel level = source.getServer().overworld();
        BlockPos spot = new BlockPos(5000, 101, 5650);
        level.getChunk(spot);

        Bot bot = new Bot(level, UUID.randomUUID());
        bot.setPos(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5);
        bot.setExperienceLevels(0);
        ItemStack stack = new ItemStack(ModItems.EXP_BOTTLE, 3);
        bot.setItemInHand(InteractionHand.MAIN_HAND, stack);

        report.check("이름 「경험치 구슬」 · 마시는 동작 없음(바로 쓰는 아이템)",
                stack.getHoverName().getString().equals("경험치 구슬") && !stack.has(DataComponents.CONSUMABLE)
                        && stack.getUseDuration(bot) == 0);

        InteractionResult first = ModItems.EXP_BOTTLE.use(level, bot, InteractionHand.MAIN_HAND);
        report.check("우클릭 한 번에 5레벨 · 하나 줄어듦", first instanceof InteractionResult.Success
                && bot.experienceLevel == ModItems.EXP_BOTTLE_LEVELS && stack.getCount() == 2);

        ModItems.EXP_BOTTLE.use(level, bot, InteractionHand.MAIN_HAND);
        report.check("쉬는 동안(" + ModItems.EXP_ORB_COOLDOWN_TICKS + "틱)엔 안 됨", bot.experienceLevel == 5 && stack.getCount() == 2
                && bot.getCooldowns().isOnCooldown(stack));

        for (int i = 0; i < ModItems.EXP_ORB_COOLDOWN_TICKS; i++) {
            bot.getCooldowns().tick();
        }
        ModItems.EXP_BOTTLE.use(level, bot, InteractionHand.MAIN_HAND);
        report.check("쉰 뒤 다시 — 10레벨 · 하나 남음", bot.experienceLevel == 10 && stack.getCount() == 1);

        bot.setGameMode(GameType.CREATIVE);
        for (int i = 0; i < ModItems.EXP_ORB_COOLDOWN_TICKS; i++) {
            bot.getCooldowns().tick();
        }
        ModItems.EXP_BOTTLE.use(level, bot, InteractionHand.MAIN_HAND);
        report.check("창작 모드는 레벨만 오르고 안 줄어듦", bot.experienceLevel == 15 && stack.getCount() == 1);

        return report.finish("경험치 구슬");
    }
}
