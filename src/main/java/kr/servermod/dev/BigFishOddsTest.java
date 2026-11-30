package kr.servermod.dev;

import kr.servermod.coin.CoinManager;
import kr.servermod.dev.SelfTest.Bot;
import kr.servermod.dev.SelfTest.Report;
import kr.servermod.enchant.EnchantManager;
import kr.servermod.enchant.SpecialEnchant;
import kr.servermod.event.VoyageEvent;
import kr.servermod.fishing.FishSpecies;
import kr.servermod.fishing.FishingDuel;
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
 *
 * <p>진짜 낚싯대로 던지고 당기는 길(바닐라 {@code FishingRodItem.use} → 찌의 행운 → {@code FishingGameMixin} → 판)도 2만 번씩 센다.
 * 걸린 뒤 판정 창에서 낚는 비율은 사람 손에 달려 있어 모형으로 참고값만 적는다.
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

        // 7. 진짜 낚싯대로 — 던지기(FishingRodItem.use 가 바다의 행운을 찌에 싣는다) → 입질 → 당기기(retrieve → 믹스인 → 판)
        realCasts(report, level, bot, enchanting);

        // 8. 걸린 뒤 — 판정 창에서 낚는 비율(사람 손 모형, 참고값)
        duelModel(report);

        report.note("걸린 시간 " + (System.currentTimeMillis() - started) + "ms");
        return report.finish("대어 확률");
    }

    /** 진짜 던지기 · 당기기 한 번마다 판을 열어 걸린 물고기를 센다. 판은 줄을 걷어 바로 끝낸다(도망). */
    private static final int CAST_N = 20_000;

    private static void realCasts(Report report, ServerLevel level, Bot bot, EnchantManager enchanting) {

        long[] now = {1_000_000L};
        // 시계를 정해 두면 창이 없는 가짜 플레이어도 판을 연다(FishingTest 와 같음)
        FishingGame.clockForTest(() -> now[0]);
        try {
            net.minecraft.core.Holder<net.minecraft.world.item.enchantment.Enchantment> luckOfTheSea = level.registryAccess()
                    .lookupOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT)
                    .getOrThrow(net.minecraft.world.item.enchantment.Enchantments.LUCK_OF_THE_SEA);

            ItemStack plain = new ItemStack(Items.FISHING_ROD);
            ItemStack luck3 = new ItemStack(Items.FISHING_ROD);
            luck3.enchant(luckOfTheSea, 3);
            ItemStack hunter3 = EnchantTest.tool(Items.FISHING_ROD, enchanting.enchants(), SpecialEnchant.BIG_GAME, 3);
            ItemStack both = EnchantTest.tool(Items.FISHING_ROD, enchanting.enchants(), SpecialEnchant.BIG_GAME, 3);
            both.enchant(luckOfTheSea, 3);

            Tally p = casts(level, bot, plain, now);
            if (p == null) {
                report.check("진짜 낚싯대로 던지고 당기면 판이 열림", false);
                return;
            }
            within(report, "진짜 던지기 · 당기기(일반 낚싯대, " + count(CAST_N) + "번): 입질 한 번에 대어", p.big, CAST_N,
                    fishShare(0, true) * 0.03);
            within(report, "  └ 물고기 중 대어", p.big, p.fish, 0.03);
            Tally l = casts(level, bot, luck3, now);
            within(report, "진짜 낚싯대 · 바다의 행운 III(찌에 실린 행운으로): 물고기 중 대어", l.big, l.fish, 0.06);
            within(report, "  └ 물고기 몫(행운이 바닐라 표에도 들어감)", l.fish, CAST_N, fishShare(3, true));
            Tally h = casts(level, bot, hunter3, now);
            within(report, "진짜 낚싯대 · 대어 사냥꾼 III: 물고기 중 대어", h.big, h.fish, 0.045);
            Tally b = casts(level, bot, both, now);
            within(report, "진짜 낚싯대 · 행운 III + 대어 사냥꾼 III: 물고기 중 대어", b.big, b.fish, 0.06 * 1.5);
        } finally {
            FishingGame.clockForTest(null);
            bot.fishing = null;
        }
    }

    /** 이 낚싯대로 {@link #CAST_N}번 던지고 당긴다. 판이 한 번이라도 안 열리면 null. */
    private static Tally casts(ServerLevel level, Bot bot, ItemStack rod, long[] now) {
        bot.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, rod.copy());
        int fish = 0;
        int big = 0;
        for (int i = 0; i < CAST_N; i++) {
            bot.fishing = null;
            bot.getMainHandItem().setDamageValue(0);
            bot.getMainHandItem().use(level, bot, net.minecraft.world.InteractionHand.MAIN_HAND);
            FishingHook hook = bot.fishing;
            if (hook == null) {
                return null;
            }
            ((kr.servermod.mixin.FishingHookAccessor) hook).servermod$setNibble(30);
            bot.getMainHandItem().use(level, bot, net.minecraft.world.InteractionHand.MAIN_HAND);
            if (!FishingGame.fighting(bot)) {
                hook.discard();
                return null;
            }
            FishSpecies species = FishingGame.speciesForTest(bot);
            fish += species != null ? 1 : 0;
            big += species != null && species.tier.big() ? 1 : 0;
            hook.discard();
            FishingGame.tick();
            now[0] += 1_000;
        }
        return new Tally(fish, big);
    }

    /**
     * 판정 창 모형 — 사람이 판정선과 물고기가 겹치는 한가운데를 노려 누르고, 누른 시각이 정규분포(표준편차 σ)로 흔들린다고 친다.
     * 누른 뒤 0.3초는 새 판정선 자리를 보느라 못 누른다. 실제 판 규칙({@link FishingDuel.Progress})으로 낚음 · 도망을 센다.
     * 사람 손은 모형이라 통과 · 실패 없이 참고값만 적는다.
     */
    private static void duelModel(Report report) {
        java.util.Random rnd = new java.util.Random();
        int duels = 3_000;
        double[] sigmas = {20, 35, 50, 70};
        String[] names = {"아주 능숙", "능숙", "보통", "서툼"};
        FishSpecies.Tier[] tiers = {FishSpecies.Tier.COMMON, FishSpecies.Tier.RARE, FishSpecies.Tier.BIG, FishSpecies.Tier.LEGEND};
        String[] tierNames = {"흔함", "귀함", "대어", "황금 잉어"};
        for (int s = 0; s < sigmas.length; s++) {
            StringBuilder line = new StringBuilder(String.format("판 모형 · %s(±%.0fms):", names[s], sigmas[s]));
            for (int t = 0; t < tiers.length; t++) {
                line.append(String.format(" %s %.0f%%", tierNames[t], 100.0 * land(tiers[t], 1.0f, sigmas[s], duels, rnd)));
            }
            line.append(String.format(" · 손맛 III 대어 %.0f%%", 100.0 * land(FishSpecies.Tier.BIG, 1.45f, sigmas[s], duels, rnd)));
            report.note(line.toString());
        }
    }

    /** 모형으로 판 {@code duels}개를 해 보고 낚은 비율. */
    static double land(FishSpecies.Tier tier, float widen, double sigma, int duels, java.util.Random rnd) {
        int caught = 0;
        for (int d = 0; d < duels; d++) {
            FishingDuel duel = FishingDuel.forTier(tier, rnd.nextLong()).widened(widen);
            FishingDuel.Progress progress = new FishingDuel.Progress(duel);
            long from = 600;
            while (progress.state() == FishingDuel.Progress.State.PLAYING) {
                int round = progress.round();
                long open = duel.nextPerfect(round, from);
                if (open < 0 || open >= duel.timeoutMs()) {
                    progress.timeout(duel.timeoutMs());
                    break;
                }
                long close = open;
                while (close - open < 2_000 && duel.judge(round, close + 2) == FishingDuel.Judgment.PERFECT) {
                    close += 2;
                }
                long ms = Math.round((open + close) / 2.0 + rnd.nextGaussian() * sigma);
                ms = Math.max(ms, progress.lastMs() + FishingDuel.MIN_GAP_MS);
                if (progress.press(ms) == null && progress.state() == FishingDuel.Progress.State.PLAYING) {
                    progress.timeout(duel.timeoutMs());
                }
                from = ms + 300;
            }
            caught += progress.state() == FishingDuel.Progress.State.CAUGHT ? 1 : 0;
        }
        return (double) caught / duels;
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
