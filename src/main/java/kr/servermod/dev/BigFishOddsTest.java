package kr.servermod.dev;

import kr.servermod.coin.CoinManager;
import kr.servermod.dev.SelfTest.Bot;
import kr.servermod.dev.SelfTest.Report;
import kr.servermod.enchant.EnchantManager;
import kr.servermod.enchant.SpecialEnchant;
import kr.servermod.event.VoyageEvent;
import kr.servermod.fishing.FishSpecies;
import kr.servermod.fishing.FishTable;
import kr.servermod.fishing.FishingGame;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.lang.reflect.Field;

import static kr.servermod.dev.ShopTest.fresh;

/**
 * /selftest bigodds — 대어 확률 실측(11-30 사용자 "대어 확률이 진짜로 3%인지 검증"). 정한 값({@link FishTable#bigChance})만 보지 않고
 * 실제 낚는 길({@code FishingGame.roll} — 바닐라 낚시 표 → 물고기 몫만 새 물고기로)을 수만 번 굴려 센다.
 *
 * <p>3%는 <b>물고기가 걸렸을 때</b>의 몫이다. 바닐라 낚시 표가 먼저 물고기 85 · 쓰레기 10 · 보물 5(보물은 트인 물에서만, 바다의 행운
 * 한 단계마다 물고기 -1 · 쓰레기 -2 · 보물 +2)를 뽑고, 물고기일 때만 대어를 굴린다. 그래서 <b>입질 한 번</b>으로 치면 트인 물 2.55%
 * (0.85 × 3%), 좁은 물 2.68%(85/95 × 3%)다. 허용 폭은 이항분포 표준편차의 4배({@code EnchantOddsTest} 와 같음).
 */
final class BigFishOddsTest {

    /** 물고기 몫만 굴릴 때 — 바닐라 표를 안 거쳐 빠르다. */
    private static final int FISH_N = 200_000;
    /** 입질 한 번(바닐라 표 포함)으로 굴릴 때. */
    private static final int BITE_N = 50_000;

    /** 바닐라 낚시 표(gameplay/fishing.json) 무게 · 바다의 행운 한 단계마다 바뀌는 몫. */
    private static final int FISH_W = 85, FISH_Q = -1, JUNK_W = 10, JUNK_Q = -2, TREASURE_W = 5, TREASURE_Q = 2;

    private BigFishOddsTest() {
    }

    static int run(CommandSourceStack source, EnchantManager enchanting, CoinManager coins) {

        Report report = new Report(source);
        ServerLevel level = source.getServer().overworld();
        ServerLevel sea = source.getServer().getLevel(VoyageEvent.SEA);
        Bot bot = fresh(level, coins, 0, level.getRespawnData().pos());
        long started = System.currentTimeMillis();

        // 1. 물고기가 걸렸을 때 — 이게 "대어 3%"
        RandomSource random = RandomSource.create();
        FishTable.Water fresh = new FishTable.Water(false, false);
        int big = 0;
        for (int i = 0; i < FISH_N; i++) {
            big += FishTable.roll(fresh, 0, false, random).tier.big() ? 1 : 0;
        }
        within(report, "물고기가 걸렸을 때 대어(일반 낚싯대 · 민물 · " + count(FISH_N) + "번)", big, FISH_N, 0.03);

        FishingHook hook = new FishingHook(bot, level, 0, 0);
        bot.fishing = null;
        ItemStack plain = new ItemStack(Items.FISHING_ROD);

        // 2. 입질 한 번 — 트인 물(보물 칸이 열림)
        Tally open = tally(level, hook, plain, 0, false);
        within(report, "입질 한 번 · 트인 물: 물고기 몫", open.fish, BITE_N, fishShare(0, true));
        within(report, "입질 한 번 · 트인 물: 대어(" + count(BITE_N) + "번)", open.big, BITE_N, fishShare(0, true) * 0.03);
        within(report, "  └ 물고기 중 대어", open.big, open.fish, 0.03);

        // 3. 입질 한 번 — 좁은 물(보물 없음)
        if (setOpenWater(hook, false)) {
            Tally narrow = tally(level, hook, plain, 0, false);
            within(report, "입질 한 번 · 좁은 물: 물고기 몫", narrow.fish, BITE_N, fishShare(0, false));
            within(report, "입질 한 번 · 좁은 물: 대어", narrow.big, BITE_N, fishShare(0, false) * 0.03);
            setOpenWater(hook, true);
        } else {
            report.check("좁은 물 만들기(찌의 openWater 를 못 바꿈)", false);
        }

        // 4. 바다의 행운 III — 대어 6%, 물고기 몫은 82/97
        Tally luck = tally(level, hook, plain, 3, false);
        within(report, "바다의 행운 III · 트인 물: 물고기 중 대어", luck.big, luck.fish, 0.06);
        within(report, "바다의 행운 III · 트인 물: 입질 한 번에 대어", luck.big, BITE_N, fishShare(3, true) * 0.06);

        // 5. 대어 사냥꾼 III — 3% × 1.5
        ItemStack hunter = EnchantTest.tool(Items.FISHING_ROD, enchanting.enchants(), SpecialEnchant.BIG_GAME, 3);
        Tally hunted = tally(level, hook, hunter, 0, false);
        within(report, "대어 사냥꾼 III: 물고기 중 대어", hunted.big, hunted.fish, 0.045);

        // 6. 선장 여행 낚시 스팟 — 4%, 행운 III + 스팟 + 사냥꾼 III 은 7% × 1.5
        if (sea != null) {
            FishingHook seaHook = new FishingHook(bot, sea, 0, 0);
            seaHook.setPos(20.5, 62.5, 20.5);
            bot.fishing = null;
            Tally spot = tally(sea, seaHook, plain, 0, true);
            within(report, "바다 낚시 스팟: 물고기 중 대어", spot.big, spot.fish, 0.04);
            Tally best = tally(sea, seaHook, hunter, 3, true);
            within(report, "최대(행운 III + 스팟 + 사냥꾼 III): 물고기 중 대어", best.big, best.fish, 0.07 * 1.5);
        } else {
            report.check("바다 월드가 있음", false);
        }

        report.note("걸린 시간 " + (System.currentTimeMillis() - started) + "ms");
        return report.finish("대어 확률");
    }

    private record Tally(int fish, int big) {
    }

    /** 입질 {@link #BITE_N}번 — 새 물고기가 나온 입질 · 그중 대어. */
    private static Tally tally(ServerLevel level, FishingHook hook, ItemStack rod, int luck, boolean spot) {
        int fish = 0;
        int big = 0;
        for (int i = 0; i < BITE_N; i++) {
            boolean anyFish = false;
            boolean anyBig = false;
            for (ItemStack stack : FishingGame.rollForTest(level, hook, rod, luck, spot)) {
                FishSpecies species = FishSpecies.of(stack.getItem());
                if (species != null) {
                    anyFish = true;
                    anyBig |= species.tier.big();
                }
            }
            fish += anyFish ? 1 : 0;
            big += anyBig ? 1 : 0;
        }
        return new Tally(fish, big);
    }

    /** 바닐라 표에서 물고기 칸이 뽑힐 몫(무게 = 기본 + 품질 × 행운, 0 아래는 0). */
    static double fishShare(int luck, boolean openWater) {
        double fish = Math.max(0, FISH_W + FISH_Q * luck);
        double junk = Math.max(0, JUNK_W + JUNK_Q * luck);
        double treasure = openWater ? Math.max(0, TREASURE_W + TREASURE_Q * luck) : 0;
        return fish / (fish + junk + treasure);
    }

    /** 잰 값이 기대값 ± 표준편차 4배 안인지. */
    private static void within(Report report, String what, int hits, int trials, double expected) {
        double measured = (double) hits / trials;
        double sigma = Math.sqrt(expected * (1 - expected) / trials);
        report.check(String.format("%s: %.2f%% (기대 %.2f%% ± %.2f%%p)", what, measured * 100, expected * 100, 4 * sigma * 100),
                Math.abs(measured - expected) <= 4 * sigma);
    }

    private static String count(int n) {
        return String.format("%,d", n);
    }

    private static boolean setOpenWater(FishingHook hook, boolean open) {
        try {
            Field field = FishingHook.class.getDeclaredField("openWater");
            field.setAccessible(true);
            field.setBoolean(hook, open);
            return hook.isOpenWaterFishing() == open;
        } catch (ReflectiveOperationException e) {
            return false;
        }
    }
}
