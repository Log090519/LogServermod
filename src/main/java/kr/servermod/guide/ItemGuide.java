package kr.servermod.guide;

import kr.servermod.enchant.ModItems;
import net.minecraft.world.item.Item;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 모드 전용 아이템을 처음 얻었을 때 한 번 뜨는 안내(10-20 사용자 "강화 망치 같은 모드 전용 아이템을 얻으면 튜토리얼을,
 * GUI 도 우리 것으로" · "처음 얻을 때만 표시하고 그 뒤로는 표시 안 하게"). 서버({@link ItemGuides})는 어느 안내인지
 * id 만 보내고, 글은 여기 — 클라이언트 창({@code ItemGuideScreen})이 이 표를 읽는다.
 *
 * <p>쓰는 법이 있는 아이템만 — <b>꾸미기(바람개비 · 머리 장식 · 지팡이 · 겨울 꾸미기)는 안내하지 않는다</b>(10-20 사용자
 * "장식품은 설명 안 해도 돼"). 한 안내가 여러 아이템을 덮는다(강화석 파편 · 강화석 · 가공된 강화석은 안내 하나).
 *
 * <p>값(가격 · 성공률 같은 숫자)은 되도록 안 적는다 — 창마다 그때 값을 보여 주니 여기 숫자가 옛것으로 남지 않게.
 * {@link #id} 는 DB({@code item_guides_seen})에 적히므로 배포한 뒤로는 바꾸지 말 것.
 */
public enum ItemGuide {

    ENCHANT_STONE("enchant_stone", "특별 마법 부여", List.of(
            "강화석 파편 가운데, 위 · 아래 · 왼쪽 · 오른쪽에 자수정 군집 4개를 놓고 제작대에서 합치면 강화석이 돼요.",
            "도구(검 · 곡괭이 · 도끼 · 괭이)를 주 손에, 강화석을 보조 손(F키)에 들고 마법부여대를 우클릭하세요.",
            "경험치 10레벨과 강화석 하나로, 그 도구만의 특별한 힘이 무작위로 하나 붙어요.",
            "상점 가공에서 만드는 가공된 강화석은 높은 레벨이 나올 확률이 더 높아요.",
            "특별한 힘은 도구 하나에 하나만 붙어요. 다시 하면 새 힘으로 바뀌어요.")),

    HAMMER("hammer", "추가 강화", List.of(
            "도구를 주 손에, 강화 망치를 보조 손(F키)에 들고 모루를 우클릭하세요.",
            "효율 · 날카로움 같은 인챈트를 원래 최대 레벨보다 높게 올릴 수 있어요.",
            "단계가 오를수록 망치와 경험치가 더 들고 성공률은 낮아져요. 강화 창에서 확인할 수 있어요.",
            "실패해도 인챈트 레벨은 그대로예요. 망치와 경험치만 사라져요.",
            "인챈트 하나를 끝까지 올리면 [대장장이] 칭호를 받아요.")),

    RETURN_SCROLL("return_scroll", "귀환 주문서", List.of(
            "우클릭하면 스폰과 내 침대 중 갈 곳을 고를 수 있어요.",
            "고른 뒤 3초 동안 가만히 있으면 이동해요.",
            "3초 안에 움직이거나 맞으면 취소돼요. 그때는 주문서가 없어지지 않아요.",
            "주문서는 도착할 때 한 장 쓰여요.")),

    EXP_BOTTLE("exp_bottle", "경험치 병", List.of(
            "우클릭으로 마시면 바로 경험치 " + ModItems.EXP_BOTTLE_LEVELS + "레벨이 올라요.",
            "바닐라 경험치 병처럼 던지는 것이 아니에요.",
            "특별 마법 부여 · 추가 강화에 드는 레벨을 채울 때 좋아요."));

    private final String id;
    private final String title;
    private final List<String> lines;

    ItemGuide(String id, String title, List<String> lines) {
        this.id = id;
        this.title = title;
        this.lines = lines;
    }

    public String id() {
        return id;
    }

    /** 창 머리에 아이템 이름 아래 작게 — 무엇에 쓰는지. */
    public String title() {
        return title;
    }

    public List<String> lines() {
        return lines;
    }

    public static ItemGuide byId(String id) {
        for (ItemGuide guide : values()) {
            if (guide.id.equals(id)) {
                return guide;
            }
        }
        return null;
    }

    /** 아이템 → 안내. 처음 물을 때 만든다(모드 아이템이 등록된 뒤라야 해서 정적 초기화로 두지 않는다). */
    private static Map<Item, List<ItemGuide>> byItem;

    /** 이 아이템을 처음 얻었을 때 띄울 안내. 안내할 아이템이 아니면 빈 목록. */
    public static List<ItemGuide> of(Item item) {

        if (byItem == null) {
            Map<Item, List<ItemGuide>> map = new HashMap<>();

            put(map, ENCHANT_STONE, ModItems.ENCHANT_STONE_FRAGMENT, ModItems.ENCHANT_STONE, ModItems.PROCESSED_ENCHANT_STONE);
            put(map, HAMMER, ModItems.REINFORCE_HAMMER);
            put(map, RETURN_SCROLL, ModItems.RETURN_SCROLL);
            put(map, EXP_BOTTLE, ModItems.EXP_BOTTLE);

            byItem = map;
        }

        return byItem.getOrDefault(item, List.of());
    }

    private static void put(Map<Item, List<ItemGuide>> map, ItemGuide guide, Item... items) {
        for (Item item : items) {
            map.computeIfAbsent(item, key -> new ArrayList<>()).add(guide);
        }
    }
}
