package kr.servermod.dev;

import kr.servermod.dev.SelfTest.Report;
import kr.servermod.enchant.EnchantManager;
import kr.servermod.enchant.ModItems;
import kr.servermod.event.ChristmasTree;
import kr.servermod.event.TraderEvent;
import kr.servermod.name.NameStyleManager;
import kr.servermod.name.Title;
import kr.servermod.name.TitleCatalog;
import kr.servermod.pass.SeasonPass;
import kr.servermod.pvp.FfaRooms;
import kr.servermod.pvp.PvpManager;
import kr.servermod.quest.Difficulty;
import kr.servermod.quest.Quest;
import kr.servermod.quest.QuestCatalog;
import kr.servermod.quest.QuestManager;
import kr.servermod.reinforce.ReinforceConfig;
import kr.servermod.reinforce.ReinforceManager;
import kr.servermod.shop.ShopCatalog;
import kr.servermod.shop.ShopManager;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.function.ToLongFunction;

/**
 * /selftest tutorial — 플레이어에게 내건 숫자(튜토리얼 HTML · 디스코드 글 · 슬라이드 · "바닐라와 다른 점")가 <b>지금 코드 값과 같은지</b>
 * (10-22 "테스트를 최대한 엄격하게"). 값을 바꾸면 여기가 실패한다 — 그때 튜토리얼(modpack/tutorial/)도 같이 고치고 여기 기대값을 바꿀 것.
 *
 * <p>코드 기본값을 본다(설정 json 이 아니라). 값 표 기본값을 바꾸면 DEFAULTS_VERSION 으로 진짜 서버 설정도 따라오므로 같다.
 */
final class TutorialFactsTest {

    private TutorialFactsTest() {
    }

    static int run(CommandSourceStack source, ReinforceManager reinforce) {

        Report report = new Report(source);

        // ---- 4. 상점 ----
        Map<Item, Long> sell = ShopCatalog.defaultSellPrices();
        report.check("판매가: 밀 · 당근 · 감자 63 · 양배추 141 · 토마토 117 · 벼 117 · 양파 94(1.7.0 10% 인하)",
                sell.get(Items.WHEAT) == 63 && sell.get(Items.CARROT) == 63 && sell.get(Items.POTATO) == 63
                        && sell.get(ShopCatalog.CABBAGE) == 141 && sell.get(ShopCatalog.TOMATO) == 117
                        && sell.get(ShopCatalog.RICE_PANICLE) == 117 && sell.get(ShopCatalog.ONION) == 94);
        report.check("야생 작물 7종은 안 팖(1.6.0) · 판매 목록에도 없음", ShopCatalog.WILD.size() == 7
                && ShopCatalog.WILD.stream().noneMatch(sell::containsKey)
                && ShopCatalog.WILD.stream().noneMatch(ShopCatalog.SELLABLE::contains));
        report.check("판매가: 대구 · 연어 · 열대어 336 · 복어 672 · 철 242 · 금 336 · 에메랄드 470 · 다이아 806(1.7.0 광물 20% 인상)",
                sell.get(Items.COD) == 336 && sell.get(Items.SALMON) == 336 && sell.get(Items.TROPICAL_FISH) == 336
                        && sell.get(Items.PUFFERFISH) == 672 && sell.get(Items.IRON_INGOT) == 242
                        && sell.get(Items.GOLD_INGOT) == 336 && sell.get(Items.EMERALD) == 470 && sell.get(Items.DIAMOND) == 806);
        // 튜토리얼 물고기 줄(1.7.0): "새 물고기 700~2,400 · 대어 15,000~50,000"
        java.util.function.ToLongFunction<kr.servermod.fishing.FishSpecies> price = f -> sell.get(f.item());
        long[] regular = java.util.Arrays.stream(kr.servermod.fishing.FishSpecies.values()).filter(f -> !f.tier.big())
                .mapToLong(price).sorted().toArray();
        long[] big = java.util.Arrays.stream(kr.servermod.fishing.FishSpecies.values()).filter(f -> f.tier.big())
                .mapToLong(price).sorted().toArray();
        report.check("물고기 값(튜토리얼): 새 물고기 " + regular[0] + "~" + regular[regular.length - 1]
                        + " · 대어 " + big[0] + "~" + big[big.length - 1] + " (튜토리얼: 700~2,400 · 15,000~50,000)",
                regular[0] == 700 && regular[regular.length - 1] == 2400 && big[0] == 15000 && big[big.length - 1] == 50000);
        List<Item> dishes = ShopCatalog.MEALS.size() + ShopCatalog.TREATS.size() > 0
                ? java.util.stream.Stream.concat(ShopCatalog.MEALS.stream(), ShopCatalog.TREATS.stream()).toList() : List.of();
        long dishMin = dishes.stream().mapToLong(sell::get).min().orElse(-1);
        long dishMax = dishes.stream().mapToLong(sell::get).max().orElse(-1);
        report.check("요리 " + dishes.size() + "종 · " + dishMin + "~" + dishMax + " (튜토리얼: 22종 · 168~1,680)",
                dishes.size() == 22 && dishMin == 168 && dishMax == 1680);

        // 11-11 부터 많이 팔아도 값이 안 내려간다(튜토리얼에서도 그 표를 뺐다) — 기본 구간 표가 비어 있다
        report.check("많이 팔아도 값 그대로(11-11): 기본 구간 표가 비어 있음 · 물고기는 여전히 종류마다 따로 셈",
                ShopCatalog.defaultQuotas().isEmpty() && ShopCatalog.FISH.size() == 18
                        && ShopCatalog.FISH.stream().map(ShopCatalog::quotaKey).distinct().count() == 18
                        && ShopCatalog.groupName(Items.COD) == null);

        Map<Item, Long> buy = ShopCatalog.defaultBuyPrices();
        report.check("가공 20,000 잎 · 강화 망치 10,000 · 귀환 주문서 2,500 · 경험치 구슬 3,000 · 폭죽 지팡이 20,000 · 비눗방울 막대 10,000",
                ShopManager.PROCESS_COST == 20_000 && buy.get(ModItems.REINFORCE_HAMMER) == 10_000
                        && buy.get(ModItems.RETURN_SCROLL) == 2_500 && buy.get(ModItems.EXP_BOTTLE) == 3_000
                        && buy.get(ModItems.FIREWORK_WAND) == 20_000 && buy.get(ModItems.BUBBLE_WAND) == 10_000);
        report.check("꾸미기: 바람개비 7색 각 5만 · 무지개 15만 · 동물 귀 3종 각 5만 · 프로펠러 모자 · 천사 고리 10만 · 왕관 50만 · 발자국 5만",
                ModItems.PINWHEELS.size() == 8
                        && ModItems.PINWHEELS.stream().filter(p -> p != ModItems.PINWHEEL_RAINBOW).allMatch(p -> buy.get(p) == 50_000)
                        && buy.get(ModItems.PINWHEEL_RAINBOW) == 150_000 && ModItems.ANIMAL_EARS.size() == 3
                        && ModItems.ANIMAL_EARS.stream().allMatch(e -> buy.get(e) == 50_000)
                        && buy.get(ModItems.PROPELLER_HAT) == 100_000 && buy.get(ModItems.HALO) == 100_000
                        && buy.get(ModItems.CROWN) == 500_000 && buy.get(ModItems.FOOTSTEP_CHARM) == 50_000);
        report.check("지팡이 100번 · 경험치 구슬 5레벨",
                new ItemStack(ModItems.FIREWORK_WAND).getMaxDamage() == 100 && new ItemStack(ModItems.BUBBLE_WAND).getMaxDamage() == 100
                        && ModItems.EXP_BOTTLE_LEVELS == 5);

        // ---- 5. 퀘스트 ----
        List<Quest> quests = QuestCatalog.defaults();
        String ranges = range(quests, Difficulty.EASY) + " / " + range(quests, Difficulty.NORMAL) + " / " + range(quests, Difficulty.HARD);
        report.check("퀘스트 보상 쉬움 1,620~2,160 · 보통 4,320~6,480 · 어려움 10,800~12,960 (" + ranges + ")",
                ranges.equals("1620~2160 / 4320~6480 / 10800~12960"));
        report.check("퀘스트 시즌패스 점수 10 · 20 · 30 · [삼시세퀘] 30일 · 새벽 1시까지",
                SeasonPass.questPoints(Difficulty.EASY) == 10 && SeasonPass.questPoints(Difficulty.NORMAL) == 20
                        && SeasonPass.questPoints(Difficulty.HARD) == 30 && QuestManager.TITLE_DAYS == 30
                        && (int) field("kr.servermod.quest.QuestManager", "GRACE_END_HOUR") == 1);

        // ---- 8 · 9. 마법 ----
        report.check("특별 마법 부여: 경험치 10레벨 · 수선 4% / 10%",
                EnchantManager.LEVEL_COST == 10
                        && (int) field("kr.servermod.enchant.EnchantManager", "MENDING_CHANCE_RAW") == 4
                        && (int) field("kr.servermod.enchant.EnchantManager", "MENDING_CHANCE_PROCESSED") == 10);
        ReinforceConfig config = reinforce.config();
        report.check("추가 강화 단계: 망치 1 · 3 · 8 · 레벨 30 · 35 · 40 · 성공률 60 · 35 · 15%",
                config.step(0).equals(new ReinforceConfig.Step(1, 30, 60)) && config.step(1).equals(new ReinforceConfig.Step(3, 35, 35))
                        && config.step(2).equals(new ReinforceConfig.Step(8, 40, 15)));
        report.check("추가 강화 최대: 효율 · 날카로움 · 강타 · 살충 VII · 힘 VIII · 내구성 VI · 보호 · 호흡 V · 약탈 · 발화 IV (그 밖 없음) "
                        + config.maxLevels(),
                config.maxLevels().equals(Map.of("minecraft:efficiency", 7, "minecraft:sharpness", 7, "minecraft:smite", 7,
                        "minecraft:bane_of_arthropods", 7, "minecraft:power", 8, "minecraft:unbreaking", 6,
                        "minecraft:protection", 5, "minecraft:respiration", 5, "minecraft:looting", 4, "minecraft:fire_aspect", 4)));

        // ---- 10. 시즌패스 ----
        report.check("시즌패스 40단계 × 100점 · 출석 10 · 1시간 10 · 상인 30 · 3분 가만히면 멈춤 · 퀘스트 셋 다 20 · 배 20 · 원정 한 장 100"
                        + " · 결투 승리 10 · 발전 과제 5/10/20",
                SeasonPass.TIERS == 40 && SeasonPass.POINTS_PER_TIER == 100 && SeasonPass.ATTENDANCE_POINTS == 10
                        && SeasonPass.PLAY_POINTS == 10 && SeasonPass.PLAY_SECONDS == 3600 && SeasonPass.EVENT_POINTS == 70
                        && SeasonPass.FULL_DAY_POINTS == 20 && SeasonPass.VOYAGE_POINTS == 20 && SeasonPass.CHAPTER_POINTS == 100
                        && SeasonPass.DUEL_POINTS == 10
                        && SeasonPass.advancementPoints(net.minecraft.advancements.AdvancementType.TASK) == 5
                        && SeasonPass.advancementPoints(net.minecraft.advancements.AdvancementType.GOAL) == 10
                        && SeasonPass.advancementPoints(net.minecraft.advancements.AdvancementType.CHALLENGE) == 20
                        && SeasonPass.IDLE_SECONDS == 180);

        // ---- 11. 이름 꾸미기 · 칭호 ----
        long titlePrice = TitleCatalog.SHOP.stream().filter(t -> !t.id().equals("rich")).mapToLong(Title::price).distinct()
                .reduce(-1, (a, b) -> a == -1 ? b : (a == b ? a : -2));
        report.check("이름 색 10만 · 무지개 50만 · 칭호 7종 각 10만 · [부자] 100만",
                NameStyleManager.COLOR_PRICE == 100_000 && NameStyleManager.RAINBOW_PRICE == 500_000
                        && TitleCatalog.SHOP.size() == 8 && titlePrice == 100_000
                        && TitleCatalog.SHOP.stream().anyMatch(t -> t.id().equals("rich") && t.price() == 1_000_000));

        // ---- 12. 대결장 ----
        report.check("대결장: 방 2 · 4명 · 10초 뒤 · 5분 · 생존 +5 · 쓰러뜨림 +2(10분에 한 번) · 결투 3초 · 3분 · 이김 +10 · 짐 +2(하루 3번) · 칭호 30 · 80 · 200",
                Arrays.equals(FfaRooms.SIZES, new int[]{2, 4}) && FfaRooms.WAIT_MS == 10_000 && FfaRooms.MATCH_MS == 300_000
                        && FfaRooms.LAST_BONUS == 5 && PvpManager.FFA_KILL == 2 && PvpManager.KILL_COOLDOWN_MS == 600_000
                        && PvpManager.COUNTDOWN_MS == 3_000 && PvpManager.DUEL_LIMIT_MS == 180_000 && PvpManager.DUEL_WIN == 10
                        && PvpManager.DUEL_LOSE == 2 && PvpManager.PAIR_DAILY == 3
                        && PvpManager.SHOP.stream().mapToInt(PvpManager.Offer::price).boxed().toList().equals(List.of(30, 80, 200)));
        report.check("대결장 상점: 무기 겉모습 넷(서리 · 벚꽃 · 용암 · 해골) × 검 · 활 각 120 · 트로피 동 100 · 은 200 · 금 400",
                kr.servermod.pvp.PvpSkins.PRICE == 120 && kr.servermod.pvp.PvpSkins.COUNT == 8
                        && Arrays.stream(kr.servermod.pvp.TrophyBlock.Tier.values()).mapToInt(kr.servermod.pvp.TrophyBlock.Tier::price)
                        .boxed().toList().equals(List.of(100, 200, 400)));

        // ---- 13. 이벤트 ----
        report.check("떠돌이 상인 5% · 50만 잎 / 트리 15만 · 45만 · 90만 · 150만 · 300만 · 내 기부 2만 · 10만 · 40만",
                TraderEvent.CHANCE == 0.05 && TraderEvent.REWARD == 500_000
                        && Arrays.equals(ChristmasTree.STAGES, new long[]{0, 150_000, 450_000, 900_000, 1_500_000, 3_000_000})
                        && Arrays.equals(ChristmasTree.TITLE_STEPS, new long[]{20_000, 100_000, 400_000}));

        // ---- 14. 귀환 주문서 ----
        report.check("귀환 주문서 3초",
                (int) field("kr.servermod.consumable.ReturnScrollManager", "CAST_TICKS") == 60);

        return report.finish("튜토리얼 숫자");
    }

    private static String range(List<Quest> quests, Difficulty difficulty) {
        ToLongFunction<Quest> reward = Quest::reward;
        long min = quests.stream().filter(q -> q.difficulty() == difficulty).mapToLong(reward).min().orElse(-1);
        long max = quests.stream().filter(q -> q.difficulty() == difficulty).mapToLong(reward).max().orElse(-1);
        return min + "~" + max;
    }

    /** private 상수 — 튜토리얼에 쓴 값이라 봐야 한다. */
    private static Object field(String owner, String name) {
        try {
            Field field = Class.forName(owner).getDeclaredField(name);
            field.setAccessible(true);
            return field.get(null);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(owner + "." + name + " 을 못 읽음", e);
        }
    }
}
