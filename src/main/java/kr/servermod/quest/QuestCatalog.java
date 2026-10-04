package kr.servermod.quest;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;

/**
 * 기본 퀘스트 목록. 설정 파일이 없을 때 이걸로 새로 쓴다. 파일이 생긴 뒤에는 파일이 우선이므로,
 * 여기 값을 고쳐도 기존 서버에는 반영되지 않는다(설정 파일을 지워야 다시 생성됨).
 *
 * <p>0.24.0 에서 9개 → 50개로 바꿨다(사용자가 받아 온 60개 초안에서 10개 빼고 2개 고침, 10-04).
 * 뺀 것과 이유 —
 * <ul>
 *   <li>양털 16·64, 구리 주괴 64·256: 상점에서 사서 내면 보상보다 싸다(양털 15원, 산화 구리 블록
 *       30원을 도끼로 긁으면 주괴 9개). {@code QuestManager} 가 이런 퀘스트를 읽을 때 건너뛴다</li>
 *   <li>석탄 광석 20 채굴, 광물 128, 광석 256: 퀘스트 하나는 정해진 아이템만 센다.
 *       "광석 아무거나"는 셀 수 없다(석탄 광석·심층암 석탄 광석도 따로다)</li>
 *   <li>조약돌 128 채굴: 돌을 캐면 "돌"로 센다. 조약돌 블록은 직접 놓아야만 생긴다</li>
 *   <li>다이아 16(7,200): 다이아 8 과 같은 일인데 보상이 다른 어려움의 두 배</li>
 *   <li>네더랙 512: 효율 곡괭이면 몇 분이라 어려움에 안 맞는다</li>
 * </ul>
 * 고친 것: 고대 잔해 2개 5,400 → 4,320, 어려움 스켈레톤 30 → 50(보통이 20).
 *
 * <p>보상 범위는 그대로 — 쉬움 540~720, 보통 1,440~2,160, 어려움 3,600~4,320.
 * 하루 세 개를 다 하면 약 5,600~7,200.
 */
public final class QuestCatalog {

    private static final List<Item> LOGS = List.of(
            Items.OAK_LOG, Items.SPRUCE_LOG, Items.BIRCH_LOG, Items.JUNGLE_LOG, Items.ACACIA_LOG,
            Items.DARK_OAK_LOG, Items.MANGROVE_LOG, Items.CHERRY_LOG, Items.PALE_OAK_LOG);

    private QuestCatalog() {
    }

    public static List<Quest> defaults() {

        List<Quest> quests = new ArrayList<>();

        // ---- 쉬움 (17) ----
        quests.add(deliver(Difficulty.EASY, "wheat", "밀 수확", "밀", Items.WHEAT, 32, 540));
        quests.add(deliver(Difficulty.EASY, "carrot", "당근 수집", "당근", Items.CARROT, 32, 540));
        quests.add(deliver(Difficulty.EASY, "potato", "감자 수집", "감자", Items.POTATO, 32, 540));
        quests.add(deliver(Difficulty.EASY, "sugar_cane", "사탕수수 수집", "사탕수수", Items.SUGAR_CANE, 32, 540));
        quests.add(deliver(Difficulty.EASY, "wood", "나무 수집", "원목(종류 무관)", LOGS, 32, 540));
        quests.add(deliver(Difficulty.EASY, "coal", "석탄 수집", "석탄", Items.COAL, 32, 600));
        quests.add(deliver(Difficulty.EASY, "sand", "모래 수집", "모래", Items.SAND, 64, 540));
        quests.add(deliver(Difficulty.EASY, "gravel", "자갈 수집", "자갈", Items.GRAVEL, 64, 540));
        quests.add(deliver(Difficulty.EASY, "leather", "가죽 수집", "가죽", Items.LEATHER, 16, 648));
        quests.add(kill(Difficulty.EASY, "chicken", "닭 사냥", "닭", EntityTypes.CHICKEN, 10, 540));
        quests.add(kill(Difficulty.EASY, "pig", "돼지 사냥", "돼지", EntityTypes.PIG, 10, 540));
        quests.add(kill(Difficulty.EASY, "cow", "소 사냥", "소", EntityTypes.COW, 10, 648));
        quests.add(kill(Difficulty.EASY, "sheep", "양 사냥", "양", EntityTypes.SHEEP, 10, 540));
        quests.add(kill(Difficulty.EASY, "zombie", "좀비 처치", "좀비", EntityTypes.ZOMBIE, 10, 648));
        quests.add(kill(Difficulty.EASY, "spider", "거미 처치", "거미", EntityTypes.SPIDER, 10, 648));
        quests.add(kill(Difficulty.EASY, "skeleton", "스켈레톤 사냥", "스켈레톤", EntityTypes.SKELETON, 10, 648));
        quests.add(kill(Difficulty.EASY, "creeper", "크리퍼 처치", "크리퍼", EntityTypes.CREEPER, 5, 720));

        // ---- 보통 (17) ----
        quests.add(deliver(Difficulty.NORMAL, "iron", "철 수집", "철 주괴", Items.IRON_INGOT, 16, 1440));
        quests.add(deliver(Difficulty.NORMAL, "gold", "금 수집", "금 주괴", Items.GOLD_INGOT, 16, 1800));
        quests.add(mine(Difficulty.NORMAL, "stone", "돌 채굴", "돌", Items.STONE, 128, 1620));
        quests.add(deliver(Difficulty.NORMAL, "coal", "석탄 수집", "석탄", Items.COAL, 128, 1440));
        quests.add(deliver(Difficulty.NORMAL, "redstone", "레드스톤 수집", "레드스톤 가루", Items.REDSTONE, 128, 1620));
        quests.add(deliver(Difficulty.NORMAL, "lapis", "청금석 수집", "청금석", Items.LAPIS_LAZULI, 64, 1800));
        quests.add(deliver(Difficulty.NORMAL, "sugar_cane", "사탕수수 수확", "사탕수수", Items.SUGAR_CANE, 128, 1440));
        quests.add(deliver(Difficulty.NORMAL, "wheat", "밀 대량 수확", "밀", Items.WHEAT, 128, 1440));
        quests.add(deliver(Difficulty.NORMAL, "carrot", "당근 대량 수확", "당근", Items.CARROT, 128, 1440));
        quests.add(deliver(Difficulty.NORMAL, "potato", "감자 대량 수확", "감자", Items.POTATO, 128, 1440));
        quests.add(deliver(Difficulty.NORMAL, "wood", "나무꾼", "원목(종류 무관)", LOGS, 128, 1440));
        quests.add(kill(Difficulty.NORMAL, "spider", "거미 처치", "거미", EntityTypes.SPIDER, 30, 1620));
        quests.add(kill(Difficulty.NORMAL, "zombie", "좀비 처치", "좀비", EntityTypes.ZOMBIE, 30, 1620));
        quests.add(kill(Difficulty.NORMAL, "creeper", "크리퍼 처치", "크리퍼", EntityTypes.CREEPER, 20, 1800));
        quests.add(kill(Difficulty.NORMAL, "skeleton", "스켈레톤 처치", "스켈레톤", EntityTypes.SKELETON, 20, 1800));
        quests.add(kill(Difficulty.NORMAL, "enderman", "엔더맨 처치", "엔더맨", EntityTypes.ENDERMAN, 5, 2160));
        quests.add(deliver(Difficulty.NORMAL, "quartz", "네더 입문", "네더 석영", Items.QUARTZ, 32, 2160));

        // ---- 어려움 (16) ----
        quests.add(deliver(Difficulty.HARD, "diamond", "다이아몬드 수집", "다이아몬드", Items.DIAMOND, 8, 3600));
        quests.add(kill(Difficulty.HARD, "skeleton", "스켈레톤 처치", "스켈레톤", EntityTypes.SKELETON, 50, 4320));
        quests.add(mine(Difficulty.HARD, "obsidian", "흑요석 채굴", "흑요석", Items.OBSIDIAN, 32, 3960));
        quests.add(deliver(Difficulty.HARD, "iron", "철 대량 수집", "철 주괴", Items.IRON_INGOT, 64, 3600));
        quests.add(deliver(Difficulty.HARD, "gold", "금 대량 수집", "금 주괴", Items.GOLD_INGOT, 64, 4320));
        quests.add(deliver(Difficulty.HARD, "redstone", "레드스톤 대량 수집", "레드스톤 가루", Items.REDSTONE, 256, 3960));
        quests.add(deliver(Difficulty.HARD, "lapis", "청금석 대량 수집", "청금석", Items.LAPIS_LAZULI, 128, 3960));
        quests.add(deliver(Difficulty.HARD, "coal", "석탄 대량 수집", "석탄", Items.COAL, 256, 3600));
        quests.add(deliver(Difficulty.HARD, "ancient_debris", "고대 잔해 탐색", "고대 잔해", Items.ANCIENT_DEBRIS, 2, 4320));
        quests.add(deliver(Difficulty.HARD, "quartz", "네더 탐험", "네더 석영", Items.QUARTZ, 128, 3600));
        quests.add(kill(Difficulty.HARD, "blaze", "블레이즈 처치", "블레이즈", EntityTypes.BLAZE, 15, 4320));
        quests.add(kill(Difficulty.HARD, "enderman", "엔더맨 사냥", "엔더맨", EntityTypes.ENDERMAN, 15, 4320));
        quests.add(kill(Difficulty.HARD, "creeper", "크리퍼 사냥꾼", "크리퍼", EntityTypes.CREEPER, 50, 4320));
        quests.add(kill(Difficulty.HARD, "zombie", "좀비 대학살", "좀비", EntityTypes.ZOMBIE, 100, 3960));
        quests.add(kill(Difficulty.HARD, "spider", "거미 대량 처치", "거미", EntityTypes.SPIDER, 60, 3600));
        quests.add(mine(Difficulty.HARD, "stone", "지하 개척자", "돌", Items.STONE, 512, 3600));

        return quests;
    }

    private static Quest deliver(Difficulty difficulty, String key, String title, String what,
                                 Item item, int amount, long reward) {
        return deliver(difficulty, key, title, what, List.of(item), amount, reward);
    }

    private static Quest deliver(Difficulty difficulty, String key, String title, String what,
                                 List<Item> items, int amount, long reward) {
        return new Quest(key, difficulty, title, what + " " + amount + "개를 모아 납품하세요.",
                Quest.Type.DELIVER, items, null, amount, reward);
    }

    private static Quest mine(Difficulty difficulty, String key, String title, String what,
                              Item block, int amount, long reward) {
        return new Quest(key, difficulty, title, what + " " + amount + "개를 직접 캐세요.",
                Quest.Type.BREAK, List.of(block), null, amount, reward);
    }

    private static Quest kill(Difficulty difficulty, String key, String title, String what,
                              EntityType<?> entity, int amount, long reward) {
        return new Quest(key, difficulty, title, what + " " + amount + "마리를 처치하세요.",
                Quest.Type.KILL, List.of(), entity, amount, reward);
    }
}
