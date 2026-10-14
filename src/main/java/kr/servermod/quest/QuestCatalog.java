package kr.servermod.quest;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;

/**
 * 기본 퀘스트 목록. 설정 파일이 없을 때 이걸로 새로 쓴다. 여기 값을 고치면 {@link QuestConfig#DEFAULTS_VERSION} 을
 * 올릴 것 — 서버가 켜질 때 옛 파일을 남기고 새 값으로 다시 쓴다(안 올리면 이미 파일이 있는 서버엔 반영되지 않는다).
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
 * <p>보상 — 쉬움 1,620~2,160, 보통 4,320~6,480, 어려움 10,800~12,960. 하루 세 개를 다 하면 약 1.7만~2.1만.
 * 10-08 에 상점 판매가와 같이 전부 두 배로 올렸다(사용자: 수입이 모자람). 원목은 상점에서 한 개 20 잎이라
 * 보상만 올리면 사서 내는 게 이득이 돼(32개 640 < 1,080) {@code QuestManager} 가 퀘스트를 빼 버린다 — 개수를 두 배로(64·256).
 * 10-15 에 보상을 다시 1.5배(사용자: 경매도 굴릴 테니 조금 더 풀자) — 쉬움 원목은 64개(1,280) 가 보상(1,620)보다 싸져서 128개로.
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
        quests.add(deliver(Difficulty.EASY, "wheat", "밀 수확", "밀", Items.WHEAT, 32, 1620));
        quests.add(deliver(Difficulty.EASY, "carrot", "당근 수집", "당근", Items.CARROT, 32, 1620));
        quests.add(deliver(Difficulty.EASY, "potato", "감자 수집", "감자", Items.POTATO, 32, 1620));
        quests.add(deliver(Difficulty.EASY, "sugar_cane", "사탕수수 수집", "사탕수수", Items.SUGAR_CANE, 32, 1620));
        quests.add(deliver(Difficulty.EASY, "wood", "나무 수집", "원목(종류 무관)", LOGS, 128, 1620));
        quests.add(deliver(Difficulty.EASY, "coal", "석탄 수집", "석탄", Items.COAL, 32, 1800));
        quests.add(deliver(Difficulty.EASY, "sand", "모래 수집", "모래", Items.SAND, 64, 1620));
        quests.add(deliver(Difficulty.EASY, "gravel", "자갈 수집", "자갈", Items.GRAVEL, 64, 1620));
        quests.add(deliver(Difficulty.EASY, "leather", "가죽 수집", "가죽", Items.LEATHER, 16, 1944));
        quests.add(kill(Difficulty.EASY, "chicken", "닭 사냥", "닭", EntityTypes.CHICKEN, 10, 1620));
        quests.add(kill(Difficulty.EASY, "pig", "돼지 사냥", "돼지", EntityTypes.PIG, 10, 1620));
        quests.add(kill(Difficulty.EASY, "cow", "소 사냥", "소", EntityTypes.COW, 10, 1944));
        quests.add(kill(Difficulty.EASY, "sheep", "양 사냥", "양", EntityTypes.SHEEP, 10, 1620));
        quests.add(kill(Difficulty.EASY, "zombie", "좀비 처치", "좀비", EntityTypes.ZOMBIE, 10, 1944));
        quests.add(kill(Difficulty.EASY, "spider", "거미 처치", "거미", EntityTypes.SPIDER, 10, 1944));
        quests.add(kill(Difficulty.EASY, "skeleton", "스켈레톤 사냥", "스켈레톤", EntityTypes.SKELETON, 10, 1944));
        quests.add(kill(Difficulty.EASY, "creeper", "크리퍼 처치", "크리퍼", EntityTypes.CREEPER, 5, 2160));

        // ---- 보통 (17) ----
        quests.add(deliver(Difficulty.NORMAL, "iron", "철 수집", "철 주괴", Items.IRON_INGOT, 16, 4320));
        quests.add(deliver(Difficulty.NORMAL, "gold", "금 수집", "금 주괴", Items.GOLD_INGOT, 16, 5400));
        quests.add(mine(Difficulty.NORMAL, "stone", "돌 채굴", "돌", Items.STONE, 128, 4860));
        quests.add(deliver(Difficulty.NORMAL, "coal", "석탄 수집", "석탄", Items.COAL, 128, 4320));
        quests.add(deliver(Difficulty.NORMAL, "redstone", "레드스톤 수집", "레드스톤 가루", Items.REDSTONE, 128, 4860));
        quests.add(deliver(Difficulty.NORMAL, "lapis", "청금석 수집", "청금석", Items.LAPIS_LAZULI, 64, 5400));
        quests.add(deliver(Difficulty.NORMAL, "sugar_cane", "사탕수수 수확", "사탕수수", Items.SUGAR_CANE, 128, 4320));
        quests.add(deliver(Difficulty.NORMAL, "wheat", "밀 대량 수확", "밀", Items.WHEAT, 128, 4320));
        quests.add(deliver(Difficulty.NORMAL, "carrot", "당근 대량 수확", "당근", Items.CARROT, 128, 4320));
        quests.add(deliver(Difficulty.NORMAL, "potato", "감자 대량 수확", "감자", Items.POTATO, 128, 4320));
        quests.add(deliver(Difficulty.NORMAL, "wood", "나무꾼", "원목(종류 무관)", LOGS, 256, 4320));
        quests.add(kill(Difficulty.NORMAL, "spider", "거미 처치", "거미", EntityTypes.SPIDER, 30, 4860));
        quests.add(kill(Difficulty.NORMAL, "zombie", "좀비 처치", "좀비", EntityTypes.ZOMBIE, 30, 4860));
        quests.add(kill(Difficulty.NORMAL, "creeper", "크리퍼 처치", "크리퍼", EntityTypes.CREEPER, 20, 5400));
        quests.add(kill(Difficulty.NORMAL, "skeleton", "스켈레톤 처치", "스켈레톤", EntityTypes.SKELETON, 20, 5400));
        quests.add(kill(Difficulty.NORMAL, "enderman", "엔더맨 처치", "엔더맨", EntityTypes.ENDERMAN, 5, 6480));
        quests.add(deliver(Difficulty.NORMAL, "quartz", "네더 입문", "네더 석영", Items.QUARTZ, 32, 6480));

        // ---- 어려움 (16) ----
        quests.add(deliver(Difficulty.HARD, "diamond", "다이아몬드 수집", "다이아몬드", Items.DIAMOND, 8, 10800));
        quests.add(kill(Difficulty.HARD, "skeleton", "스켈레톤 처치", "스켈레톤", EntityTypes.SKELETON, 50, 12960));
        quests.add(mine(Difficulty.HARD, "obsidian", "흑요석 채굴", "흑요석", Items.OBSIDIAN, 32, 11880));
        quests.add(deliver(Difficulty.HARD, "iron", "철 대량 수집", "철 주괴", Items.IRON_INGOT, 64, 10800));
        quests.add(deliver(Difficulty.HARD, "gold", "금 대량 수집", "금 주괴", Items.GOLD_INGOT, 64, 12960));
        quests.add(deliver(Difficulty.HARD, "redstone", "레드스톤 대량 수집", "레드스톤 가루", Items.REDSTONE, 256, 11880));
        quests.add(deliver(Difficulty.HARD, "lapis", "청금석 대량 수집", "청금석", Items.LAPIS_LAZULI, 128, 11880));
        quests.add(deliver(Difficulty.HARD, "coal", "석탄 대량 수집", "석탄", Items.COAL, 256, 10800));
        quests.add(deliver(Difficulty.HARD, "ancient_debris", "고대 잔해 탐색", "고대 잔해", Items.ANCIENT_DEBRIS, 2, 12960));
        quests.add(deliver(Difficulty.HARD, "quartz", "네더 탐험", "네더 석영", Items.QUARTZ, 128, 10800));
        quests.add(kill(Difficulty.HARD, "blaze", "블레이즈 처치", "블레이즈", EntityTypes.BLAZE, 15, 12960));
        quests.add(kill(Difficulty.HARD, "enderman", "엔더맨 사냥", "엔더맨", EntityTypes.ENDERMAN, 15, 12960));
        quests.add(kill(Difficulty.HARD, "creeper", "크리퍼 사냥꾼", "크리퍼", EntityTypes.CREEPER, 50, 12960));
        quests.add(kill(Difficulty.HARD, "zombie", "좀비 대학살", "좀비", EntityTypes.ZOMBIE, 100, 11880));
        quests.add(kill(Difficulty.HARD, "spider", "거미 대량 처치", "거미", EntityTypes.SPIDER, 60, 10800));
        quests.add(mine(Difficulty.HARD, "stone", "지하 개척자", "돌", Items.STONE, 512, 10800));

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
