package kr.servermod.quest;

import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;

/**
 * 기본 퀘스트 목록. 레거시 config.yml 의 {@code quests} 섹션을 그대로 옮겼다.
 *
 * 설정 파일이 없을 때 이걸로 새로 쓴다. 파일이 생긴 뒤에는 파일이 우선이므로,
 * 여기 값을 고쳐도 기존 서버에는 반영되지 않는다(설정 파일을 지워야 다시 생성됨).
 *
 * <p>보상은 0.18.1 에서 세 배로 올렸다(사용자: 코스메틱·소모처 가격에 비해 수입이 모자람).
 * 하루 세 개를 다 하면 약 2천 → 6천. 퀘스트는 사용자가 새로 짤 예정이라 그때 다시 정한다.
 */
public final class QuestCatalog {

    private QuestCatalog() {
    }

    public static List<Quest> defaults() {

        List<Quest> quests = new ArrayList<>();

        // ---- 쉬움 ----
        quests.add(new Quest("wheat", Difficulty.EASY,
                "밀 수확", "밀 32개를 수확하세요.",
                Quest.Type.COLLECT, Items.WHEAT, null, 32, 540));

        quests.add(new Quest("carrot", Difficulty.EASY,
                "당근 수집", "당근 32개를 수집하세요.",
                Quest.Type.COLLECT, Items.CARROT, null, 32, 540));

        quests.add(new Quest("zombie", Difficulty.EASY,
                "좀비 처치", "좀비 10마리를 처치하세요.",
                Quest.Type.KILL, null, EntityTypes.ZOMBIE, 10, 648));

        // ---- 보통 ----
        quests.add(new Quest("iron", Difficulty.NORMAL,
                "철 수집", "철 주괴 16개를 수집하세요.",
                Quest.Type.COLLECT, Items.IRON_INGOT, null, 16, 1440));

        quests.add(new Quest("gold", Difficulty.NORMAL,
                "금 수집", "금 주괴 16개를 수집하세요.",
                Quest.Type.COLLECT, Items.GOLD_INGOT, null, 16, 1800));

        quests.add(new Quest("cobble", Difficulty.NORMAL,
                "돌 채굴", "돌 128개를 채굴하세요.",
                Quest.Type.BREAK, Items.STONE, null, 128, 1620));

        // ---- 어려움 ----
        quests.add(new Quest("diamond", Difficulty.HARD,
                "다이아몬드 수집", "다이아몬드 8개를 수집하세요.",
                Quest.Type.COLLECT, Items.DIAMOND, null, 8, 3600));

        quests.add(new Quest("skeleton", Difficulty.HARD,
                "스켈레톤 처치", "스켈레톤 30마리를 처치하세요.",
                Quest.Type.KILL, null, EntityTypes.SKELETON, 30, 4320));

        quests.add(new Quest("obsidian", Difficulty.HARD,
                "흑요석 채굴", "흑요석 32개를 채굴하세요.",
                Quest.Type.BREAK, Items.OBSIDIAN, null, 32, 3960));

        return quests;
    }
}
