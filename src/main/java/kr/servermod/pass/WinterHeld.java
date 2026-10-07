package kr.servermod.pass;

import kr.servermod.enchant.ModItems;
import net.minecraft.world.item.Item;

/**
 * 시즌패스(겨울) 손에 드는 것. 다른 겨울 꾸미기와 달리 진짜 아이템이다 — 손에 들어야 하니까.
 * 받은 사람에게 귀속되고 창에서 다시 꺼낸다({@link WinterItem}).
 *
 * <p>상점에도 바람개비·지팡이가 있어서 모양부터 다르게 했다(사용자 취향) — 눈꽃 바람개비는 날개 넷이 아니라
 * 가지 여섯 눈꽃, 눈사람 지팡이는 상점 지팡이(100번 쓰면 끝)와 달리 무한이고 하는 일도 다르다.
 * 원래 셋째는 "눈보라 지팡이"였는데 입장 연출 [눈보라]와 이름·효과가 겹쳐(재탕) 눈사람으로 바꿨다(10-05).
 *
 * <p>{@link #id} 는 DB 에 저장된다. 배포한 뒤로는 바꾸지 말 것.
 */
public enum WinterHeld implements WinterItem {

    CANDY_CANE("candy_cane", "사탕 지팡이", ModItems.CANDY_CANE),
    SNOWFLAKE_PINWHEEL("snowflake_pinwheel", "눈꽃 바람개비", ModItems.SNOWFLAKE_PINWHEEL),
    SNOWMAN_WAND("snowman_wand", "눈사람 지팡이", ModItems.SNOWMAN_WAND);

    private final String id;
    private final String displayName;
    private final Item item;

    WinterHeld(String id, String displayName, Item item) {
        this.id = id;
        this.displayName = displayName;
        this.item = item;
    }

    @Override
    public String id() {
        return id;
    }

    @Override
    public String displayName() {
        return displayName;
    }

    @Override
    public Item item() {
        return item;
    }

    @Override
    public WinterCosmetics.Kind kind() {
        return WinterCosmetics.Kind.HELD;
    }
}
