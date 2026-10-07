package kr.servermod.pass;

import kr.servermod.enchant.ModItems;
import net.minecraft.world.item.Item;

/**
 * 시즌패스(겨울) 머리 장식 — 머리 칸에 쓰는 진짜 아이템이라 손에 드는 것처럼 받은 사람에게 귀속되고 창에서 다시
 * 꺼낸다({@link WinterItem}). 모양은 {@code tools/winterhead}.
 *
 * <p>상점에 왕관·귀 머리띠가 있어 모양부터 다르게 했다(사용자 취향) — 눈꽃 왕관은 네모난 금관이 아니라 둥근 얼음
 * 고리에 고드름·눈꽃(스스로 빛남), 루돌프 머리띠는 귀가 아니라 갈래진 뿔과 빨갛게 빛나는 코.
 * 처음 기획의 여섯(귀마개·눈사람 모자 포함)에서 날개 자리를 내주고 넷이 남았다(10-05 사용자 선택).
 *
 * <p>{@link #id} 는 DB 에 저장된다. 배포한 뒤로는 바꾸지 말 것.
 */
public enum WinterHead implements WinterItem {

    SANTA_HAT("santa_hat", "산타 모자", ModItems.SANTA_HAT),
    POMPOM_BEANIE("pompom_beanie", "방울 털모자", ModItems.POMPOM_BEANIE),
    REINDEER_HEADBAND("reindeer_headband", "루돌프 머리띠", ModItems.REINDEER_HEADBAND),
    SNOWFLAKE_CROWN("snowflake_crown", "눈꽃 왕관", ModItems.SNOWFLAKE_CROWN);

    private final String id;
    private final String displayName;
    private final Item item;

    WinterHead(String id, String displayName, Item item) {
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
        return WinterCosmetics.Kind.HEAD;
    }
}
