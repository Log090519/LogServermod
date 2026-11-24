package kr.servermod.pass;

import kr.servermod.enchant.ModItems;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;

import java.util.Arrays;

/**
 * 시즌패스(겨울) 옷 — 윗옷 · 바지 · 신발(1.7.0, 11-24 사용자 "이번에 추가할거 10개만" — 31~40단계).
 *
 * <p>머리 장식처럼 진짜 아이템이라 받은 사람에게 귀속되고 창에서 다시 꺼낸다({@link WinterItem}). 장식품 칸 몸통 · 다리 · 발에
 * 넣으면 그 부위 갑옷 대신 보인다({@code cosmetic/CosmeticSlots}). 모양은 {@code tools/wintercloth}.
 *
 * <p>세트로 맞춰 입게 골랐다 — 산타(코트 · 바지 · 부츠, 산타 모자와), 니트(방울 털모자와), 서리 조끼 · 스케이트(눈꽃 왕관 · 얼음 날개와),
 * 사탕 레깅스(사탕 지팡이와), 순록 부츠(루돌프 머리띠 · 순록 발굽 발도장과), 방울 털부츠(눈 장화 발도장과).
 *
 * <p>{@link #id} 는 DB 에 저장된다. 배포한 뒤로는 바꾸지 말 것. 부위({@link #slot})로 꾸미기 종류를 고른다 — 종류 쪽 enum 이 이 enum 을
 * 읽으며 만들어지므로 여기서 종류를 필드로 들고 있으면 초기화 순서가 꼬인다.
 */
public enum WinterCloth implements WinterItem {

    SANTA_COAT("santa_coat", "산타 코트", ModItems.SANTA_COAT, EquipmentSlot.CHEST),
    CHRISTMAS_SWEATER("christmas_sweater", "크리스마스 니트", ModItems.CHRISTMAS_SWEATER, EquipmentSlot.CHEST),
    FROST_VEST("frost_vest", "서리 조끼", ModItems.FROST_VEST, EquipmentSlot.CHEST),
    SANTA_PANTS("santa_pants", "산타 바지", ModItems.SANTA_PANTS, EquipmentSlot.LEGS),
    CANDY_LEGGINGS("candy_leggings", "사탕 줄무늬 레깅스", ModItems.CANDY_LEGGINGS, EquipmentSlot.LEGS),
    SKI_PANTS("ski_pants", "스키 바지", ModItems.SKI_PANTS, EquipmentSlot.LEGS),
    SANTA_BOOTS("santa_boots", "산타 부츠", ModItems.SANTA_BOOTS, EquipmentSlot.FEET),
    POMPOM_BOOTS("pompom_boots", "방울 털부츠", ModItems.POMPOM_BOOTS, EquipmentSlot.FEET),
    REINDEER_BOOTS("reindeer_boots", "순록 부츠", ModItems.REINDEER_BOOTS, EquipmentSlot.FEET),
    ICE_SKATES("ice_skates", "스케이트", ModItems.ICE_SKATES, EquipmentSlot.FEET);

    private final String id;
    private final String displayName;
    private final Item item;
    private final EquipmentSlot slot;

    WinterCloth(String id, String displayName, Item item, EquipmentSlot slot) {
        this.id = id;
        this.displayName = displayName;
        this.item = item;
        this.slot = slot;
    }

    /** 이 부위의 옷 — 목록 순서대로. */
    static WinterCloth[] of(EquipmentSlot slot) {
        return Arrays.stream(values()).filter(cloth -> cloth.slot == slot).toArray(WinterCloth[]::new);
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

    public EquipmentSlot slot() {
        return slot;
    }

    @Override
    public WinterCosmetics.Kind kind() {
        return switch (slot) {
            case CHEST -> WinterCosmetics.Kind.TOP;
            case LEGS -> WinterCosmetics.Kind.BOTTOM;
            default -> WinterCosmetics.Kind.SHOES;
        };
    }
}
