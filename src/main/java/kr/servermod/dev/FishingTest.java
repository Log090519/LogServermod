package kr.servermod.dev;

import kr.servermod.coin.CoinManager;
import kr.servermod.dev.SelfTest.Bot;
import kr.servermod.dev.SelfTest.Report;
import kr.servermod.enchant.SpecialEnchant;
import kr.servermod.event.VoyageEvent;
import kr.servermod.fishing.FishItems;
import kr.servermod.fishing.FishSpecies;
import kr.servermod.fishing.FishTable;
import kr.servermod.fishing.FishingDuel;
import kr.servermod.fishing.FishingGame;
import kr.servermod.fishing.FishingSpots;
import kr.servermod.mixin.FishingHookAccessor;
import kr.servermod.npc.NpcPosition;
import kr.servermod.shop.ShopCatalog;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static kr.servermod.dev.ShopTest.fresh;

/**
 * /selftest fishing — 낚시 개편(1.7.0, 11-22 사용자):
 * <ol>
 *   <li>새 물고기 14종(일반 9 · 대어 5) · 판매가(흔함 700 ~ 대어 50,000) · 낚시꾼 판매 목록</li>
 *   <li>낚시 표에서 바닐라 물고기가 안 나옴 · 물(바다/민물/추운 곳)마다 나오는 물고기 · 대어 3~7%</li>
 *   <li>판정: 정확 연속이면 낚음 · 좋음은 연속을 끊음 · 놓침은 줄을 잃음 · 시간 초과 · 조작한 시각은 버림</li>
 *   <li>입질에 당기면 판이 열리고 찌가 멈춤(믹스인) · 낚으면 물고기가 날아옴 · 도망가면 아무것도 없음</li>
 *   <li>바다 낚시 스팟: 부표 · 글자가 서고, 찌가 그 안일 때만 스팟 · 다 낚으면 옮겨 감 · 자리는 트인 물</li>
 * </ol>
 * 시간은 기다리지 않고 판의 시계를 정해 둔다({@link FishingGame#clockForTest}).
 */
final class FishingTest {

    private FishingTest() {
    }

    static int run(CommandSourceStack source, CoinManager coins) {

        Report report = new Report(source);
        ServerLevel level = source.getServer().overworld();
        ServerLevel sea = source.getServer().getLevel(VoyageEvent.SEA);

        items(report);
        table(report, level, sea, coins);
        duel(report);
        hands(report, level, coins);

        // 찌 · 부표 같은 엔티티는 청크가 "보이는" 상태여야 찾을 수 있다 — 청크를 붙잡고 2초 뒤에 본다
        BlockPos at = level.getRespawnData().pos().above(40);
        hold(level, at, true);
        if (sea != null) {
            hold(sea, SPOT_AT, true);
        }
        SelfTest.later(40, () -> {
            long[] now = {1_000_000L};
            FishingGame.clockForTest(() -> now[0]);
            try {
                game(report, level, coins, now, at);
                fishLog(report, level, coins, now, at);
                if (sea != null) {
                    spots(report, sea, coins);
                } else {
                    report.check("바다 월드가 있음", false);
                }
            } finally {
                FishingGame.clockForTest(null);
                hold(level, at, false);
                if (sea != null) {
                    hold(sea, SPOT_AT, false);
                }
            }
            report.finish("낚시");
        });
        return 1;
    }

    /** 대어는 두 손으로(11-23) — 왼손에 못 들고, 오른손 대어와 왼손 물건은 같이 못 든다. */
    private static void hands(Report report, ServerLevel level, CoinManager coins) {

        Bot bot = fresh(level, coins, 0, level.getRespawnData().pos());
        ItemStack fish = new ItemStack(FishSpecies.MARLIN.item());

        // 왼손에 대어 · 오른손 빈손 → 오른손으로
        bot.getInventory().clearContent();
        bot.getInventory().setSelectedSlot(0);
        bot.setItemInHand(InteractionHand.OFF_HAND, fish.copy());
        kr.servermod.fishing.BigFishHands.check(bot);
        boolean toMain = bot.getOffhandItem().isEmpty() && kr.servermod.fishing.BigFishHands.isBig(bot.getMainHandItem());

        // 왼손에 대어 · 오른손에 검 → 가방으로
        bot.getInventory().clearContent();
        bot.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
        bot.setItemInHand(InteractionHand.OFF_HAND, fish.copy());
        kr.servermod.fishing.BigFishHands.check(bot);
        boolean toBag = bot.getOffhandItem().isEmpty() && bot.getMainHandItem().is(Items.IRON_SWORD)
                && count(bot, FishSpecies.MARLIN.item()) == 1;

        // 오른손 대어 · 왼손 횃불 — 0.5초 전엔 그대로(단축칸을 넘기다 지나칠 때), 지나면 횃불을 가방으로
        bot.getInventory().clearContent();
        kr.servermod.fishing.BigFishHands.resetForTest(bot);
        bot.setItemInHand(InteractionHand.MAIN_HAND, fish.copy());
        bot.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.TORCH, 5));
        for (int i = 0; i < kr.servermod.fishing.BigFishHands.GRACE_TICKS - 1; i++) {
            kr.servermod.fishing.BigFishHands.check(bot);
        }
        boolean grace = bot.getOffhandItem().is(Items.TORCH);
        kr.servermod.fishing.BigFishHands.check(bot);
        boolean stowed = bot.getOffhandItem().isEmpty() && count(bot, Items.TORCH) == 5
                && kr.servermod.fishing.BigFishHands.isBig(bot.getMainHandItem());

        // 보통 물고기는 왼손에 들어도 됨
        bot.getInventory().clearContent();
        bot.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(FishSpecies.CRUCIAN_CARP.item()));
        kr.servermod.fishing.BigFishHands.check(bot);
        boolean small = bot.getOffhandItem().is(FishSpecies.CRUCIAN_CARP.item());
        bot.getInventory().clearContent();

        report.check("대어는 두 손: 왼손 대어는 빈 오른손으로 " + toMain + " · 오른손이 차면 가방으로 " + toBag
                + " · 오른손 대어 + 왼손 물건은 0.5초 뒤 왼손을 가방에 " + grace + "/" + stowed + " · 보통 물고기는 왼손 됨 " + small,
                toMain && toBag && grace && stowed && small);
    }

    /** 가방 전체(손 포함)에서 그 아이템 수. */
    private static int count(Bot bot, Item item) {
        int total = 0;
        for (int i = 0; i < bot.getInventory().getContainerSize(); i++) {
            ItemStack stack = bot.getInventory().getItem(i);
            if (stack.is(item)) {
                total += stack.getCount();
            }
        }
        return total;
    }

    /** 스팟 시험 자리(바다 월드 — 요트에서 떨어진 트인 물). */
    private static final BlockPos SPOT_AT = new BlockPos(40, 62, 40);

    // =========================
    // 1. 물고기 · 값
    // =========================

    private static void items(Report report) {

        long registered = FishSpecies.values().length;
        boolean names = true;
        for (FishSpecies species : FishSpecies.values()) {
            Item item = species.item();
            names &= item != null && BuiltInRegistries.ITEM.getKey(item).getNamespace().equals("log_servermod")
                    && BuiltInRegistries.ITEM.getKey(item).getPath().equals(species.id)
                    && new ItemStack(item).getHoverName().getString().equals(species.koreanName);
        }
        report.check("새 물고기 " + registered + "종 등록 · 이름(붕어 · 고등어 … 황금 잉어)", registered == 14 && names
                && FishItems.regular().size() == 9 && FishItems.big().size() == 5);

        boolean glint = FishItems.big().stream().allMatch(item -> Boolean.TRUE.equals(new ItemStack(item).get(DataComponents.ENCHANTMENT_GLINT_OVERRIDE)))
                && FishItems.regular().stream().noneMatch(item -> new ItemStack(item).has(DataComponents.ENCHANTMENT_GLINT_OVERRIDE));
        report.check("대어만 반짝임 · 못 먹음(파는 물건)", glint
                && FishItems.regular().stream().noneMatch(item -> new ItemStack(item).has(DataComponents.FOOD)));

        Map<Item, Long> sell = ShopCatalog.defaultSellPrices();
        boolean prices = true;
        for (FishSpecies species : FishSpecies.values()) {
            prices &= sell.get(species.item()) != null && sell.get(species.item()) == species.price;
        }
        report.check("판매가: 붕어 · 고등어 700 · 빙어 800 · 무지개송어 1,200 · 참돔 1,300 · 쏘가리 · 갈치 2,200 · 뱀장어 · 아귀 2,400",
                prices && sell.get(FishSpecies.CRUCIAN_CARP.item()) == 700 && sell.get(FishSpecies.SMELT.item()) == 800
                        && sell.get(FishSpecies.RED_SEA_BREAM.item()) == 1_300 && sell.get(FishSpecies.EEL.item()) == 2_400);
        report.check("대어: 왕메기 15,000 · 철갑상어 · 참다랑어 20,000 · 청새치 25,000 · 황금 잉어 50,000",
                sell.get(FishSpecies.GIANT_CATFISH.item()) == 15_000 && sell.get(FishSpecies.STURGEON.item()) == 20_000
                        && sell.get(FishSpecies.BLUEFIN_TUNA.item()) == 20_000 && sell.get(FishSpecies.MARLIN.item()) == 25_000
                        && sell.get(FishSpecies.GOLDEN_CARP.item()) == 50_000);
        report.check("바닐라 물고기는 예전 값 그대로 팖(대구 · 연어 · 열대어 336 · 복어 672)",
                sell.get(Items.COD) == 336 && sell.get(Items.PUFFERFISH) == 672);
        report.check("낚시꾼 판매 목록 18칸: 새 물고기 9 → 대어 5 → 바닐라 4 · 모두 팔 수 있는 품목",
                ShopCatalog.FISH.size() == 18 && ShopCatalog.FISH.subList(0, 9).equals(FishItems.regular())
                        && ShopCatalog.FISH.subList(9, 14).equals(FishItems.big())
                        && ShopCatalog.FISH.subList(14, 18).equals(ShopCatalog.VANILLA_FISH)
                        && ShopCatalog.SELLABLE.containsAll(ShopCatalog.FISH)
                        && ShopCatalog.FISH.stream().map(ShopCatalog::quotaKey).distinct().count() == 18);
    }

    // =========================
    // 2. 낚시 표 · 물 · 대어 확률
    // =========================

    private static void table(Report report, ServerLevel level, ServerLevel sea, CoinManager coins) {

        Bot bot = fresh(level, coins, 0, level.getRespawnData().pos());
        FishingHook hook = new FishingHook(bot, level, 0, 0);
        bot.fishing = null;

        // 바닐라 표를 그대로 3,000번 — 물고기 몫(fish.json)을 바꿔 둬서 대구 · 연어 · 열대어 · 복어가 안 나온다
        LootTable vanilla = level.getServer().reloadableRegistries().getLootTable(BuiltInLootTables.FISHING);
        LootParams params = new LootParams.Builder(level)
                .withParameter(LootContextParams.ORIGIN, hook.position())
                .withParameter(LootContextParams.TOOL, new ItemStack(Items.FISHING_ROD))
                .withParameter(LootContextParams.THIS_ENTITY, hook)
                .create(LootContextParamSets.FISHING);
        int vanillaFish = 0;
        int ourFish = 0;
        for (int i = 0; i < 3_000; i++) {
            for (ItemStack stack : vanilla.getRandomItems(params)) {
                if (stack.is(Items.COD) || stack.is(Items.SALMON) || stack.is(Items.TROPICAL_FISH) || stack.is(Items.PUFFERFISH)) {
                    vanillaFish++;
                }
                if (FishSpecies.of(stack.getItem()) != null) {
                    ourFish++;
                }
            }
        }
        report.check("바닐라 낚시 표 3,000번: 바닐라 물고기 " + vanillaFish + " · 새 물고기 " + ourFish + "(물고기 몫 약 85%)",
                vanillaFish == 0 && ourFish > 2_300 && ourFish < 2_800);

        // 물마다 — 바다 · 민물 · 추운 곳
        RandomSource random = RandomSource.create(7);
        FishTable.Water fresh = new FishTable.Water(false, false);
        FishTable.Water salt = new FishTable.Water(true, false);
        FishTable.Water cold = new FishTable.Water(false, true);
        Map<FishSpecies, Integer> freshCount = count(fresh, 0, false, random, 4_000);
        Map<FishSpecies, Integer> saltCount = count(salt, 0, false, random, 4_000);
        Map<FishSpecies, Integer> coldCount = count(cold, 0, false, random, 4_000);
        boolean freshOnly = freshCount.keySet().stream().allMatch(s -> s.tier.big() || s.habitat == FishSpecies.Habitat.FRESH);
        boolean saltOnly = saltCount.keySet().stream().allMatch(s -> s.tier.big() || s.habitat == FishSpecies.Habitat.SEA);
        report.check("민물엔 민물 물고기만(붕어 " + freshCount.getOrDefault(FishSpecies.CRUCIAN_CARP, 0) + ") · 바다엔 바다 물고기만(고등어 "
                        + saltCount.getOrDefault(FishSpecies.MACKEREL, 0) + ") · 빙어는 눈 오는 곳만(" + coldCount.getOrDefault(FishSpecies.SMELT, 0) + ")",
                freshOnly && saltOnly && !freshCount.containsKey(FishSpecies.SMELT) && coldCount.getOrDefault(FishSpecies.SMELT, 0) > 600
                        && !saltCount.containsKey(FishSpecies.GIANT_CATFISH) && !freshCount.containsKey(FishSpecies.MARLIN));
        report.check("흔함 > 보통 > 귀함(민물: 붕어 " + freshCount.get(FishSpecies.CRUCIAN_CARP) + " · 무지개송어 "
                        + freshCount.get(FishSpecies.RAINBOW_TROUT) + " · 쏘가리 " + freshCount.get(FishSpecies.MANDARIN_FISH) + ")",
                freshCount.get(FishSpecies.CRUCIAN_CARP) > freshCount.get(FishSpecies.RAINBOW_TROUT)
                        && freshCount.get(FishSpecies.RAINBOW_TROUT) > freshCount.get(FishSpecies.MANDARIN_FISH));

        report.check("대어 확률(11-27 기본 3%): 기본 3% · 스팟 4% · 바다의 행운 III 6% · III + 스팟 7% · 더 올려도 7%",
                Math.abs(FishTable.bigChance(0, false) - 0.03) < 1e-9 && Math.abs(FishTable.bigChance(3, false) - 0.06) < 1e-9
                        && Math.abs(FishTable.bigChance(3, true) - 0.07) < 1e-9 && Math.abs(FishTable.bigChance(9, true) - 0.07) < 1e-9
                        && Math.abs(FishTable.bigChance(0, true) - 0.04) < 1e-9);
        double base = bigShare(count(salt, 0, false, random, 40_000));
        double best = bigShare(count(salt, 3, true, random, 40_000));
        report.check(String.format("대어가 실제로 나오는 몫(4만 번): 기본 %.2f%% · 행운 III + 스팟 %.2f%%", base * 100, best * 100),
                base > 0.026 && base < 0.034 && best > 0.065 && best < 0.075);

        // 찌로 굴리기 — 물고기 몫이 새 물고기로, 바다 월드면 바다 물고기
        if (sea != null) {
            FishingHook seaHook = new FishingHook(bot, sea, 0, 0);
            seaHook.setPos(20.5, 62.5, 20.5);
            bot.fishing = null;
            boolean seaOk = true;
            for (int i = 0; i < 400; i++) {
                for (ItemStack stack : FishingGame.rollForTest(sea, seaHook, 0, false)) {
                    FishSpecies species = FishSpecies.of(stack.getItem());
                    seaOk &= !(stack.is(Items.COD) || stack.is(Items.SALMON));
                    seaOk &= species == null || species.tier.big() || species.habitat == FishSpecies.Habitat.SEA;
                }
            }
            report.check("바다 월드에서 굴리면 바다 물고기만(400번)", seaOk);
        }
    }

    private static Map<FishSpecies, Integer> count(FishTable.Water water, int luck, boolean spot, RandomSource random, int times) {
        Map<FishSpecies, Integer> counts = new EnumMap<>(FishSpecies.class);
        for (int i = 0; i < times; i++) {
            counts.merge(FishTable.roll(water, luck, spot, random), 1, Integer::sum);
        }
        return counts;
    }

    private static double bigShare(Map<FishSpecies, Integer> counts) {
        int all = counts.values().stream().mapToInt(Integer::intValue).sum();
        int big = counts.entrySet().stream().filter(e -> e.getKey().tier.big()).mapToInt(Map.Entry::getValue).sum();
        return big / (double) all;
    }

    // =========================
    // 3. 판정 계산
    // =========================

    private static void duel(Report report) {

        boolean inRange = true;
        boolean found = true;
        StringBuilder windows = new StringBuilder();
        for (FishSpecies.Tier tier : FishSpecies.Tier.values()) {
            FishingDuel duel = FishingDuel.forTier(tier, 12345L + tier.ordinal());
            for (long ms = 0; ms < duel.timeoutMs(); ms += 37) {
                double fish = duel.fish(ms);
                double line = duel.line((int) (ms / 1000), ms);
                inRange &= fish >= 0 && fish <= 1 && line >= 0.08 && line <= 0.92;
            }
            for (int round = 0; round < 6; round++) {
                found &= duel.nextPerfect(round, round * 900L) >= 0;
            }
            windows.append(tier.label).append(' ').append(Math.round(2 * duel.perfect() / duel.speed() * 1000)).append("ms ");
        }
        report.check("판정: 물고기 · 판정선은 막대 안 · 판마다 정확 자리가 있음 · 정확 창 " + windows.toString().trim(), inRange && found);
        long commonMs = Math.round(FishingDuel.forTier(FishSpecies.Tier.COMMON, 1L).perfectWindowMs());
        long legendMs = Math.round(FishingDuel.forTier(FishSpecies.Tier.LEGEND, 1L).perfectWindowMs());
        report.check("기본 판정 구역은 처음 값(11-28 1.1배 되돌림): 흔함 정확 창 " + commonMs + "ms · 전설 " + legendMs + "ms",
                Math.abs(commonMs - 130) <= 1 && Math.abs(legendMs - 48) <= 1);

        FishingDuel common = FishingDuel.forTier(FishSpecies.Tier.COMMON, 99L);
        FishingDuel same = FishingDuel.forTier(FishSpecies.Tier.COMMON, 99L);
        boolean deterministic = true;
        for (long ms = 0; ms < 5_000; ms += 13) {
            deterministic &= common.fish(ms) == same.fish(ms) && common.judge(ms % 4 == 0 ? 0 : 1, ms) == same.judge(ms % 4 == 0 ? 0 : 1, ms);
        }
        report.check("판정은 시각만으로 정해짐(같은 씨앗이면 같은 값 — 서버 · 클라이언트 같은 판정)", deterministic);

        report.check("등급마다 어려워짐: 연속 정확 흔함 2 · 귀함 3 · 대어 3(줄 2) · 전설 4, 대어는 판정선이 움직임",
                FishingDuel.forTier(FishSpecies.Tier.COMMON, 1).required() == 2
                        && FishingDuel.forTier(FishSpecies.Tier.RARE, 1).required() == 3
                        && FishingDuel.forTier(FishSpecies.Tier.BIG, 1).required() == 3 && FishingDuel.forTier(FishSpecies.Tier.BIG, 1).lines() == 2
                        && FishingDuel.forTier(FishSpecies.Tier.LEGEND, 1).required() == 4
                        && FishingDuel.forTier(FishSpecies.Tier.BIG, 1).drift() > 0
                        && FishingDuel.forTier(FishSpecies.Tier.BIG, 1).perfect() < FishingDuel.forTier(FishSpecies.Tier.COMMON, 1).perfect());

        // 진행 — 정확 · 좋음 · 놓침
        FishingDuel.Progress caught = new FishingDuel.Progress(common);
        long t1 = common.nextPerfect(0, 500);
        long t2 = common.nextPerfect(1, t1 + 200);
        caught.press(t1);
        caught.press(t2);
        report.check("정확 두 번 연속 → 낚음", caught.state() == FishingDuel.Progress.State.CAUGHT && caught.streak() == 2);

        FishingDuel.Progress broken = new FishingDuel.Progress(common);
        broken.press(common.nextPerfect(0, 500));
        long good = find(common, 1, broken.lastMs() + 200, FishingDuel.Judgment.GOOD);
        broken.press(good);
        report.check("정확 다음 좋음 → 연속이 처음부터(줄은 그대로)", broken.streak() == 0 && broken.lines() == common.lines()
                && broken.state() == FishingDuel.Progress.State.PLAYING);

        FishingDuel.Progress lost = new FishingDuel.Progress(common);
        long at = 300;
        for (int i = 0; i < common.lines(); i++) {
            at = find(common, lost.round(), at + 200, FishingDuel.Judgment.MISS);
            lost.press(at);
        }
        report.check("놓침 " + common.lines() + "번 → 줄이 다 끊겨 도망", lost.state() == FishingDuel.Progress.State.ESCAPED && lost.lines() == 0);

        FishingDuel.Progress spam = new FishingDuel.Progress(common);
        spam.press(1_000);
        report.check("너무 빨리 다시 누름(" + FishingDuel.MIN_GAP_MS + "ms 안)은 버림", spam.press(1_050) == null && spam.round() == 1);

        FishingDuel.Progress slow = new FishingDuel.Progress(common);
        report.check("시간이 다 되면 도망", slow.timeout(common.timeoutMs() + 1) && slow.state() == FishingDuel.Progress.State.ESCAPED);
    }

    /** from 이후 처음으로 그 판정이 나는 시각. */
    private static long find(FishingDuel duel, int round, long from, FishingDuel.Judgment want) {
        for (long ms = from; ms < from + 10_000; ms += 3) {
            if (duel.judge(round, ms) == want) {
                return ms;
            }
        }
        return -1;
    }

    // =========================
    // 4. 서버의 판 — 입질에 당기기 · 낚기 · 도망 · 조작
    // =========================

    private static void game(Report report, ServerLevel level, CoinManager coins, long[] now, BlockPos at) {

        Bot bot = fresh(level, coins, 0, at);
        bot.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.FISHING_ROD));

        // 믹스인 — 입질(nibble) 중에 당기면 판이 열리고, 판 중엔 줄이 안 걷히고 입질이 멈춘다
        FishingHook hook = new FishingHook(bot, level, 0, 0);
        level.addFreshEntity(hook);
        FishingHookAccessor access = (FishingHookAccessor) hook;
        access.servermod$setNibble(30);
        int returned = hook.retrieve(bot.getMainHandItem());
        boolean opened = FishingGame.fighting(hook) && FishingGame.fighting(bot) && !hook.isRemoved() && returned == 0;
        access.servermod$catchingFish(hook.blockPosition());
        access.servermod$catchingFish(hook.blockPosition());
        boolean frozen = access.servermod$nibble() == 30;
        boolean held = hook.retrieve(bot.getMainHandItem()) == 0 && !hook.isRemoved() && FishingGame.fighting(hook);
        report.check("입질에 당기면 판이 열림 · 찌는 그대로 · 판 중엔 입질이 멈추고 다시 당겨도 줄이 안 걷힘", opened && frozen && held);
        FishingGame.Press giveUp = new FishingGame.Press(-1, 0, true);
        FishingGame.handle(bot, giveUp);
        report.check("다른 판 번호의 신호는 무시", FishingGame.fighting(bot));
        hook.discard();
        FishingGame.tick();
        report.check("줄이 걷히면(낚싯대를 놓음 · 멀어짐) 판이 끝남 · 도망", !FishingGame.fighting(bot) && !FishingGame.fighting(hook));

        // 낚기 — 정해 둔 붕어, 정확 두 번(지난 시험이 남긴 붕어는 먼저 치운다)
        level.getEntitiesOfClass(ItemEntity.class, new AABB(at).inflate(6), item -> FishSpecies.of(item.getItem().getItem()) != null)
                .forEach(ItemEntity::discard);
        FishingHook catchHook = hook(level, bot);
        FishingDuel duel = FishingDuel.forTier(FishSpecies.Tier.COMMON, 4242L);
        FishingGame.startForTest(bot, catchHook, List.of(new ItemStack(FishSpecies.CRUCIAN_CARP.item())), FishSpecies.CRUCIAN_CARP, duel, false);
        long start = now[0];
        long p1 = duel.nextPerfect(0, 400);
        now[0] = start + p1 + 80;
        FishingDuel.Judgment first = FishingGame.pressForTest(bot, p1);
        long forged = p1 + 5_000;
        FishingDuel.Judgment future = FishingGame.pressForTest(bot, forged);
        long p2 = duel.nextPerfect(1, p1 + 200);
        now[0] = start + p2 + 120;
        int damage = bot.getMainHandItem().getDamageValue();
        FishingDuel.Judgment second = FishingGame.pressForTest(bot, p2);
        List<ItemEntity> flying = level.getEntitiesOfClass(ItemEntity.class, new AABB(catchHook.blockPosition()).inflate(3),
                item -> item.getItem().is(FishSpecies.CRUCIAN_CARP.item()));
        report.check("서버 시계보다 5초 앞선 누름은 버림(조작)", future == null);
        report.check("정확 두 번(" + first + " · " + second + ") → 붕어가 찌에서 날아옴(" + flying.size() + ") · 찌는 걷힘("
                        + catchHook.isRemoved() + ") · 낚싯대 내구도 " + damage + " → " + bot.getMainHandItem().getDamageValue(),
                first == FishingDuel.Judgment.PERFECT && second == FishingDuel.Judgment.PERFECT && !FishingGame.fighting(bot)
                        && flying.size() == 1 && catchHook.isRemoved() && bot.getMainHandItem().getDamageValue() == damage + 1);
        flying.forEach(ItemEntity::discard);

        // 도망 — 놓침으로 줄이 다 끊김
        FishingHook escapeHook = hook(level, bot);
        FishingDuel big = FishingDuel.forTier(FishSpecies.Tier.BIG, 777L);
        FishingGame.startForTest(bot, escapeHook, List.of(new ItemStack(FishSpecies.MARLIN.item())), FishSpecies.MARLIN, big, false);
        start = now[0];
        long t = 300;
        for (int i = 0; i < big.lines(); i++) {
            t = find(big, FishingGame.progressForTest(bot).round(), t + 200, FishingDuel.Judgment.MISS);
            now[0] = start + t + 50;
            FishingGame.pressForTest(bot, t);
        }
        List<ItemEntity> none = level.getEntitiesOfClass(ItemEntity.class, new AABB(escapeHook.blockPosition()).inflate(3),
                item -> item.getItem().is(FishSpecies.MARLIN.item()));
        report.check("대어(청새치)에서 놓침 " + big.lines() + "번 → 도망 · 아무것도 안 나옴 · 찌는 걷힘",
                !FishingGame.fighting(bot) && none.isEmpty() && escapeHook.isRemoved());

        // 시간 초과 — 서버가 끝냄
        FishingHook lateHook = hook(level, bot);
        FishingGame.startForTest(bot, lateHook, List.of(new ItemStack(FishSpecies.SMELT.item())), FishSpecies.SMELT, duel, false);
        now[0] += duel.timeoutMs() + 2_000;
        FishingGame.tick();
        report.check("아무것도 안 누르고 시간이 다 되면 서버가 끝냄(도망)", !FishingGame.fighting(bot) && lateHook.isRemoved());

        enchanted(report, level, bot, now, at);
        bot.fishing = null;
    }

    // =========================
    // 5. 낚싯대 특별 인챈트(1.7.0) — 손맛 · 만선이 진짜 판에서
    // =========================

    private static void enchanted(Report report, ServerLevel level, Bot bot, long[] now, BlockPos at) {

        // 손맛 III — 입질에 당겨 열린 판의 정확 · 좋음 구역이 1.45배(걸린 것의 기본 판보다)
        bot.setItemInHand(InteractionHand.MAIN_HAND, rod(level, SpecialEnchant.FINE_TOUCH, 3));
        FishingHook hook = hook(level, bot);
        ((FishingHookAccessor) hook).servermod$setNibble(30);
        hook.retrieve(bot.getMainHandItem());
        FishingDuel opened = FishingGame.duelForTest(bot);
        FishSpecies species = FishingGame.speciesForTest(bot);
        // 쓰레기 · 보물이 걸렸으면 흔함 · 보통 판 — 어느 쪽이든 1.45배인지 본다
        FishingDuel base = species != null ? FishingDuel.forTier(species.tier, 1L) : FishingDuel.forTier(null, 1L);
        FishingDuel treasure = FishingDuel.treasure(1L);
        boolean widened = opened != null
                && (same(opened.perfect(), base.perfect() * 1.45f) && same(opened.good(), base.good() * 1.45f)
                || species == null && same(opened.perfect(), treasure.perfect() * 1.45f));
        report.check("손맛 III 낚싯대로 당기면 판의 정확 구역이 1.45배("
                        + (species == null ? "쓰레기 · 보물" : species.koreanName) + ", 정확 창 "
                        + (opened == null ? "-" : Math.round(opened.perfectWindowMs()) + "ms") + ")", widened);
        hook.discard();
        FishingGame.tick();

        // 만선 III — 주사위 0.05(< 10%)면 붕어가 두 마리, 인챈트 없는 낚싯대는 주사위 0 이어도 한 마리
        FishingGame.haulRollForTest(() -> 0.05);
        bot.setItemInHand(InteractionHand.MAIN_HAND, rod(level, SpecialEnchant.FULL_HAUL, 3));
        int two = landed(level, bot, now, FishSpecies.CRUCIAN_CARP);
        FishingGame.haulRollForTest(() -> 0.5);
        int missed = landed(level, bot, now, FishSpecies.CRUCIAN_CARP);
        FishingGame.haulRollForTest(() -> 0.0);
        bot.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.FISHING_ROD));
        int plain = landed(level, bot, now, FishSpecies.CRUCIAN_CARP);
        bot.setItemInHand(InteractionHand.MAIN_HAND, rod(level, SpecialEnchant.FULL_HAUL, 3));
        int big = landed(level, bot, now, FishSpecies.MARLIN);
        FishingGame.haulRollForTest(null);
        report.check("만선 III — 주사위가 10% 안이면 붕어 " + two + "마리 · 밖이면 " + missed + "마리 · 인챈트 없으면 " + plain
                + "마리 · 대어(청새치)는 " + big + "마리", two == 2 && missed == 1 && plain == 1 && big == 1);
    }

    // =========================
    // 낚시 기록(11-30) — logs/fishing/fishing-날짜.csv
    // =========================

    private static void fishLog(Report report, ServerLevel level, CoinManager coins, long[] now, BlockPos at) {

        java.nio.file.Path dir = net.fabricmc.loader.api.FabricLoader.getInstance().getGameDir().resolve("logs").resolve("fishing-selftest");
        try (java.util.stream.Stream<java.nio.file.Path> old = java.nio.file.Files.exists(dir) ? java.nio.file.Files.list(dir) : java.util.stream.Stream.empty()) {
            for (java.nio.file.Path file : old.toList()) {
                java.nio.file.Files.deleteIfExists(file);
            }
        } catch (java.io.IOException e) {
            report.check("시험 기록 폴더 비우기 — " + e, false);
        }

        Bot bot = fresh(level, coins, 0, at);
        ItemStack rod = new ItemStack(Items.FISHING_ROD);
        rod.enchant(level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT)
                .getOrThrow(net.minecraft.world.item.enchantment.Enchantments.LUCK_OF_THE_SEA), 1);
        rod.enchant(level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(SpecialEnchant.BIG_GAME.key()), 2);
        bot.setItemInHand(InteractionHand.MAIN_HAND, rod);

        // 가짜 플레이어(자체 시험)는 운영 기록에 안 적힌다
        java.nio.file.Path real = kr.servermod.fishing.FishingLog.todayFileForTest();
        long realBefore = lineCount(real);
        castAndReel(level, bot);
        if (bot.fishing != null) {
            bot.fishing.discard();
        }
        FishingGame.tick();
        report.check("가짜 플레이어 낚시는 운영 기록(logs/fishing)에 안 적힘", lineCount(real) == realBefore);

        kr.servermod.fishing.FishingLog.redirectForTest(dir);
        String[][] rows;
        kr.servermod.fishing.FishingLog.Summary summary;
        try {
            // 1. 진짜 낚싯대(바다의 행운 I · 대어 사냥꾼 II)로 던지고 입질에 당김 → 줄을 걷음
            boolean opened = castAndReel(level, bot);
            if (bot.fishing != null) {
                bot.fishing.discard();
            }
            FishingGame.tick();
            // 2. 붕어 — 정확 두 번에 낚음
            landed(level, bot, now, FishSpecies.CRUCIAN_CARP);
            // 3. 청새치 — 놓침으로 줄이 다 끊김
            FishingHook bigHook = hook(level, bot);
            FishingDuel big = FishingDuel.forTier(FishSpecies.Tier.BIG, 777L);
            FishingGame.startForTest(bot, bigHook, List.of(new ItemStack(FishSpecies.MARLIN.item())), FishSpecies.MARLIN, big, false);
            long start = now[0];
            long t = 300;
            for (int i = 0; i < big.lines(); i++) {
                t = find(big, FishingGame.progressForTest(bot).round(), t + 200, FishingDuel.Judgment.MISS);
                now[0] = start + t + 50;
                FishingGame.pressForTest(bot, t);
            }
            // 4. 빙어 — 아무것도 안 누르고 시간 초과
            FishingDuel common = FishingDuel.forTier(FishSpecies.Tier.COMMON, 5L);
            FishingGame.startForTest(bot, hook(level, bot), List.of(new ItemStack(FishSpecies.SMELT.item())), FishSpecies.SMELT, common, false);
            now[0] += common.timeoutMs() + 2_000;
            FishingGame.tick();
            // 5. 쏘가리 — 창을 닫아 그만둠
            FishingGame.startForTest(bot, hook(level, bot), List.of(new ItemStack(FishSpecies.MANDARIN_FISH.item())), FishSpecies.MANDARIN_FISH,
                    FishingDuel.forTier(FishSpecies.Tier.RARE, 6L), true);
            FishingGame.handle(bot, new FishingGame.Press(FishingGame.sessionIdForTest(bot), 0, true));
            // 6. 판정 창이 없는 클라이언트(시계를 안 정하면 가짜 플레이어는 창이 없다) — 바로 끝
            FishingGame.clockForTest(null);
            castAndReel(level, bot);
            FishingGame.clockForTest(() -> now[0]);
            bot.fishing = null;

            report.check("입질에 당기면 판이 열림(기록 시험)", opened);
            summary = kr.servermod.fishing.FishingLog.summarize(1);
            java.nio.file.Path file = kr.servermod.fishing.FishingLog.todayFileForTest();
            List<String> lines = java.nio.file.Files.exists(file)
                    ? java.nio.file.Files.readAllLines(file, java.nio.charset.StandardCharsets.UTF_8) : List.of();
            report.check("기록 파일 첫 줄: 엑셀용 BOM + 머리줄(" + (lines.isEmpty() ? "-" : lines.getFirst().substring(1, 18)) + "…)",
                    !lines.isEmpty() && lines.getFirst().startsWith("﻿시각,이름,UUID,월드"));
            rows = lines.stream().skip(1).map(kr.servermod.fishing.FishingLog::splitForTest).toArray(String[][]::new);
        } catch (java.io.IOException e) {
            report.check("기록 파일 읽기 — " + e, false);
            return;
        } finally {
            kr.servermod.fishing.FishingLog.redirectForTest(null);
        }

        report.check("판 6개 → 6줄 · 칸 20개씩", rows.length == 6 && java.util.Arrays.stream(rows).allMatch(r -> r.length == 20));
        if (rows.length != 6) {
            return;
        }
        report.check("1 진짜 낚싯대: 줄 걷힘 · 바다의 행운 1 · 대어 사냥꾼 2 · 걸린 것 " + rows[0][7] + "(" + rows[0][9] + ")",
                "줄 걷힘".equals(rows[0][10]) && "1".equals(rows[0][13]) && "2".equals(rows[0][14]) && rows[0][1].equals(bot.getName().getString()));
        report.check("2 붕어: 흔함 · 낚음 · 누름 2", "붕어".equals(rows[1][7]) && "흔함".equals(rows[1][9]) && "낚음".equals(rows[1][10])
                && "2".equals(rows[1][11]) && "log_servermod:crucian_carp".equals(rows[1][8]));
        report.check("3 청새치: 대어 · 줄 끊김 · 누름 " + rows[2][11], "청새치".equals(rows[2][7]) && "대어".equals(rows[2][9])
                && "줄 끊김".equals(rows[2][10]) && String.valueOf(marlinLines()).equals(rows[2][11]));
        report.check("4 빙어: 시간 초과", "빙어".equals(rows[3][7]) && "시간 초과".equals(rows[3][10]) && "0".equals(rows[3][11]));
        report.check("5 쏘가리: 그만둠 · 낚시 스팟 Y", "쏘가리".equals(rows[4][7]) && "그만둠".equals(rows[4][10]) && "Y".equals(rows[4][17]));
        report.check("6 창 없는 클라이언트: 창 없음", "창 없음".equals(rows[5][10]));

        int bigRows = (int) java.util.Arrays.stream(rows).filter(r -> "대어".equals(r[9]) || "전설의 대어".equals(r[9])).count();
        int fishCaught = (int) java.util.Arrays.stream(rows)
                .filter(r -> "낚음".equals(r[10]) && !"쓰레기".equals(r[9]) && !"보물".equals(r[9])).count();
        report.check("모아 보기(/낚시기록): 입질 " + summary.bites() + " · 대어 걸림 " + summary.bigHooked() + " · 대어 낚음 "
                        + summary.bigCaught() + " · 물고기 낚음 " + summary.fishCaught(),
                summary.bites() == 6 && summary.bigHooked() == bigRows && summary.bigCaught() == 0 && summary.fishCaught() == fishCaught);
    }

    /** 청새치 판에서 누른 수 — 줄 수만큼 놓침. */
    private static int marlinLines() {
        return FishingDuel.forTier(FishSpecies.Tier.BIG, 777L).lines();
    }

    /** 진짜 낚싯대로 던지고(바닐라가 찌에 행운을 싣는다) 입질에 당긴다. 판이 열렸으면 true. */
    private static boolean castAndReel(ServerLevel level, Bot bot) {
        bot.fishing = null;
        bot.getMainHandItem().use(level, bot, InteractionHand.MAIN_HAND);
        FishingHook hook = bot.fishing;
        if (hook == null) {
            return false;
        }
        ((FishingHookAccessor) hook).servermod$setNibble(30);
        bot.getMainHandItem().use(level, bot, InteractionHand.MAIN_HAND);
        return FishingGame.fighting(bot);
    }

    private static long lineCount(java.nio.file.Path file) {
        try {
            return java.nio.file.Files.exists(file) ? java.nio.file.Files.readAllLines(file).size() : 0;
        } catch (java.io.IOException e) {
            return -1;
        }
    }

    /** 이 물고기가 걸린 판을 정확만 눌러 낚고, 찌에서 날아온 그 물고기 수를 센다. */
    private static int landed(ServerLevel level, Bot bot, long[] now, FishSpecies species) {
        level.getEntitiesOfClass(ItemEntity.class, new AABB(bot.blockPosition()).inflate(8), item -> FishSpecies.of(item.getItem().getItem()) != null)
                .forEach(ItemEntity::discard);
        FishingHook hook = hook(level, bot);
        FishingDuel duel = FishingDuel.forTier(species.tier, 99L);
        FishingGame.startForTest(bot, hook, List.of(new ItemStack(species.item())), species, duel, false);
        long start = now[0];
        long t = 300;
        for (int guard = 0; guard < 8 && FishingGame.fighting(bot); guard++) {
            long p = duel.nextPerfect(FishingGame.progressForTest(bot).round(), t + 200);
            now[0] = start + p + 80;
            FishingGame.pressForTest(bot, p);
            t = p;
        }
        List<ItemEntity> flying = level.getEntitiesOfClass(ItemEntity.class, new AABB(hook.blockPosition()).inflate(4),
                item -> item.getItem().is(species.item()));
        int count = flying.stream().mapToInt(item -> item.getItem().getCount()).sum();
        flying.forEach(ItemEntity::discard);
        return count;
    }

    private static ItemStack rod(ServerLevel level, SpecialEnchant enchant, int enchantLevel) {
        ItemStack rod = new ItemStack(Items.FISHING_ROD);
        rod.enchant(level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(enchant.key()), enchantLevel);
        return rod;
    }

    private static boolean same(float a, float b) {
        return Math.abs(a - b) < 1e-5f;
    }

    /** 청크를 붙잡고 표 갱신을 바로 돌린다 — 같은 틱 안에서 엔티티가 "보이는" 상태가 되게. */
    private static net.minecraft.world.level.ChunkPos hold(ServerLevel level, BlockPos pos, boolean on) {
        net.minecraft.world.level.ChunkPos chunk = net.minecraft.world.level.ChunkPos.containing(pos);
        level.setChunkForced(chunk.x(), chunk.z(), on);
        for (int i = 0; i < 50 && level.getChunkSource().pollTask(); i++) {
            // 표 갱신 · 청크 올리기가 끝날 때까지
        }
        return chunk;
    }

    private static FishingHook hook(ServerLevel level, Bot bot) {
        FishingHook hook = new FishingHook(bot, level, 0, 0);
        level.addFreshEntity(hook);
        return hook;
    }

    // =========================
    // 5. 바다 낚시 스팟
    // =========================

    private static void spots(Report report, ServerLevel sea, CoinManager coins) {

        FishingSpots.resetForTest(sea);
        // 지난 시험이 남긴 표시(청크가 열리며 "옛 표시"로 줄 선 것)를 먼저 치운다
        FishingSpots.tick(sea, false, null);

        Vec3 center = new Vec3(40.5, 63, 40.5);
        FishingSpots.addForTest(sea, center);
        Set<UUID> ids = FishingSpots.entityIdsForTest();
        boolean shown = ids.size() == 3 && ids.stream().allMatch(id -> sea.getEntity(id) != null)
                && ids.stream().map(sea::getEntity).filter(e -> e instanceof Display.ItemDisplay).count() == 2
                && ids.stream().map(sea::getEntity).anyMatch(e -> e instanceof Display.TextDisplay);
        report.check("스팟을 세우면 부표 · 둘레 원(아이템 표시 둘) · \"낚시 스팟\" 글자가 섬("
                + ids.stream().filter(id -> id != null && sea.getEntity(id) != null).count() + "/3)", shown);

        Bot bot = fresh(sea, coins, 0, new BlockPos(40, 63, 40));
        FishingHook inside = new FishingHook(bot, sea, 0, 0);
        inside.setPos(41.5, 62.6, 40.0);
        FishingHook outside = new FishingHook(bot, sea, 0, 0);
        outside.setPos(46.5, 62.6, 40.5);
        bot.fishing = null;
        report.check("찌가 스팟 안(가운데 " + FishingSpots.RADIUS + "칸)일 때만 스팟 · 밖은 보통 바다",
                FishingSpots.inSpot(inside) && !FishingSpots.inSpot(outside));

        // 입질 2배는 스팟 안에서만 — 기다림을 200번 뽑아 본다
        int[] in = lureWaits(inside);
        int[] out = lureWaits(outside);
        report.check("입질 기다림 200번: 스팟 " + in[0] + "~" + in[1] + "틱(평균 " + in[2] + ") · 스팟 밖 " + out[0] + "~" + out[1]
                        + "틱(평균 " + out[2] + ")",
                in[1] <= 300 && out[1] > 300 && Math.abs(in[2] * 2 - out[2]) < 60);

        for (int i = 0; i < FishingSpots.CATCHES - 1; i++) {
            FishingSpots.catchForTest(inside);
        }
        boolean counting = FishingSpots.stateForTest().size() == 1 && FishingSpots.stateForTest().getFirst()[0] == 1;
        FishingSpots.catchForTest(inside);
        boolean moved = FishingSpots.centers().stream().noneMatch(c -> c.distanceTo(center) < 0.01)
                && ids.stream().allMatch(id -> sea.getEntity(id) == null);
        report.check("스팟에서 " + FishingSpots.CATCHES + "마리 낚으면 다른 자리로 옮겨 감 · 옛 부표 · 글자는 지워짐", counting && moved);

        FishingSpots.resetForTest(sea);
        NpcPosition anchor = new NpcPosition(40.5, 63, 40.5, 0);
        boolean placed = FishingSpots.placeForTest(sea, anchor) && FishingSpots.placeForTest(sea, anchor)
                && FishingSpots.placeForTest(sea, anchor);
        List<Vec3> centers = FishingSpots.centers();
        boolean apart = true;
        boolean ring = true;
        for (int i = 0; i < centers.size(); i++) {
            double r = Math.hypot(centers.get(i).x - anchor.x(), centers.get(i).z - anchor.z());
            ring &= r >= 4 && r <= 17;
            for (int j = i + 1; j < centers.size(); j++) {
                apart &= centers.get(i).distanceTo(centers.get(j)) >= 7;
            }
        }
        report.check("자리 찾기: 셋 다 트인 물 · 도착 자리에서 5~16칸 · 서로 7칸 넘게", placed && centers.size() == 3 && apart && ring
                && centers.stream().allMatch(c -> c.y == 63));

        // 시험용 대어 스팟 — 대어만 · 스팟 셋과 따로 · 낚아도 안 옮겨 감
        Vec3 bigAt = FishingSpots.addBigOnlyForTest(sea, anchor);
        boolean bigOk = bigAt != null;
        if (bigAt != null) {
            FishingHook bigHook = new FishingHook(bot, sea, 0, 0);
            bigHook.setPos(bigAt.x, bigAt.y - 0.4, bigAt.z);
            bot.fishing = null;
            for (int i = 0; i < 40; i++) {
                List<ItemStack> loot = FishingGame.rollForTest(sea, bigHook, 0, true);
                FishSpecies species = loot.size() == 1 ? FishSpecies.of(loot.getFirst().getItem()) : null;
                bigOk &= species != null && species.tier.big();
            }
            for (int i = 0; i < FishingSpots.CATCHES + 2; i++) {
                FishingSpots.catchForTest(bigHook);
            }
            bigOk &= FishingSpots.bigOnly(bigHook) && FishingSpots.centers().size() == 4
                    && FishingSpots.centers().stream().anyMatch(c -> c.distanceTo(bigAt) < 0.01);
        }
        report.check("시험용 대어 스팟: 40번 다 대어 · 스팟 셋과 따로 · 많이 낚아도 그 자리", bigOk);

        FishingSpots.clear(sea);
        report.check("여행이 끝나면 스팟 · 표시가 모두 사라짐", FishingSpots.centers().isEmpty()
                && sea.getEntities(net.minecraft.world.level.entity.EntityTypeTest.forClass(Display.class),
                each -> each.entityTags().contains(FishingSpots.TAG)).isEmpty());
    }

    /**
     * /selftest fishstage — 사람이 직접 낚아 보는 준비(play.sh 의 SETUP). 접속한 사람마다: 선장 여행을 열고 요트에 태운다
     * (개발 월드엔 요트가 없어 도착 자리에 가문비 발판 7x7), 낚싯대 · 바다의 행운 III 낚싯대를 주고 낮으로. 스팟 셋은 바다에 사람이
     * 있으면 1초 안에 저절로 선다.
     */
    static int stage(CommandSourceStack source) {

        Report report = new Report(source);
        VoyageEvent voyage = kr.servermod.event.VoyageWindow.event();
        ServerLevel sea = source.getServer().getLevel(VoyageEvent.SEA);
        if (voyage == null || sea == null) {
            report.check("선장 여행 · 바다 월드가 있음", false);
            return report.finish("낚시 준비");
        }

        NpcPosition at = voyage.arrival.place();
        BlockPos base = BlockPos.containing(at.x(), at.y() - 1, at.z());
        if (sea.getBlockState(base).isAir() || !sea.getFluidState(base).isEmpty()) {
            for (int dx = -3; dx <= 3; dx++) {
                for (int dz = -3; dz <= 3; dz++) {
                    sea.setBlockAndUpdate(base.offset(dx, 0, dz), net.minecraft.world.level.block.Blocks.SPRUCE_PLANKS.defaultBlockState());
                }
            }
        }
        source.getServer().getCommands().performPrefixedCommand(source.getServer().createCommandSourceStack().withSuppressedOutput(),
                "time set noon");
        if (!voyage.active()) {
            voyage.start();
        }
        // 대어가 어떻게 보이는지 볼 수 있게 — 대어만 나오는 금빛 글자 스팟 하나(11-23 사용자)
        Vec3 bigSpot = FishingSpots.addBigOnlyForTest(sea, at);
        report.check("시험용 대어 스팟을 세움" + (bigSpot == null ? "" : " (" + (int) Math.floor(bigSpot.x) + ", "
                + (int) Math.floor(bigSpot.z) + ")"), bigSpot != null);

        for (net.minecraft.server.level.ServerPlayer player : source.getServer().getPlayerList().getPlayers()) {
            if (player instanceof net.fabricmc.fabric.api.entity.FakePlayer) {
                continue;
            }
            ItemStack luck = new ItemStack(Items.FISHING_ROD);
            sea.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT)
                    .get(net.minecraft.world.item.enchantment.Enchantments.LUCK_OF_THE_SEA).ifPresent(holder -> luck.enchant(holder, 3));
            player.getInventory().add(new ItemStack(Items.FISHING_ROD));
            player.getInventory().add(luck);
            boolean boarded = voyage.isBoarded(player) || voyage.board(player) == kr.servermod.event.VoyageEvent.Result.OK;
            report.check(player.getName().getString() + " 요트에 태움 · 낚싯대 둘(하나는 바다의 행운 III — 대어 6%, 스팟 안이면 7%)", boarded);
        }
        return report.finish("낚시 준비");
    }

    /** 찌 자리에서 입질 기다림을 200번 뽑는다 — {최소, 최대, 평균} 틱. */
    static int[] lureWaits(FishingHook hook) {
        FishingHookAccessor access = (FishingHookAccessor) hook;
        int min = Integer.MAX_VALUE;
        int max = 0;
        long sum = 0;
        for (int i = 0; i < 200; i++) {
            access.servermod$setTimeUntilLured(0);
            access.servermod$catchingFish(hook.blockPosition());
            int wait = access.servermod$timeUntilLured();
            min = Math.min(min, wait);
            max = Math.max(max, wait);
            sum += wait;
        }
        return new int[]{min, max, (int) (sum / 200)};
    }
}
