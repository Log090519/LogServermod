package kr.servermod.enchant;

import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * 특별 인챈트가 붙을 수 있는 도구 종류.
 *
 * 레거시는 아이템 이름이 {@code _SWORD} 로 끝나는지 보고 갈랐는데, 바닐라 태그로 바꿨다.
 * 모드가 추가한 도구(Farmer's Delight 의 나이프 등)도 태그만 달려 있으면 그대로 잡힌다.
 *
 * <p>낚싯대 · 방어구 넷은 1.7.0(11-25 사용자 "특별 인챈트: 낚1 낚2 낚3 머2 몸1 다1 발2"). 창이 순서 번호로 주고받으므로
 * 새 종류는 끝에만 붙인다. 방어구는 바닐라 마법부여 태그(가죽 ~ 네더라이트 · 거북 등딱지) — 겉날개 · 장식품 옷은 안 들어간다.
 */
public enum ToolCategory {

    SWORD(ItemTags.SWORDS, "검"),
    PICKAXE(ItemTags.PICKAXES, "곡괭이"),
    AXE(ItemTags.AXES, "도끼"),
    HOE(ItemTags.HOES, "괭이"),
    FISHING_ROD(ItemTags.FISHING_ENCHANTABLE, "낚싯대"),
    HELMET(ItemTags.HEAD_ARMOR_ENCHANTABLE, "투구"),
    CHESTPLATE(ItemTags.CHEST_ARMOR_ENCHANTABLE, "갑옷"),
    LEGGINGS(ItemTags.LEG_ARMOR_ENCHANTABLE, "바지"),
    BOOTS(ItemTags.FOOT_ARMOR_ENCHANTABLE, "신발");

    private final TagKey<Item> tag;
    private final String displayName;

    ToolCategory(TagKey<Item> tag, String displayName) {
        this.tag = tag;
        this.displayName = displayName;
    }

    public TagKey<Item> tag() {
        return tag;
    }

    public String displayName() {
        return displayName;
    }

    /** 방어구 넷인지 — 창이 "도구" 대신 "방어구"라고 부를 때. */
    public boolean armor() {
        return this == HELMET || this == CHESTPLATE || this == LEGGINGS || this == BOOTS;
    }

    /** 해당하는 종류가 없으면 null. */
    public static ToolCategory of(ItemStack stack) {

        if (stack == null || stack.isEmpty()) {
            return null;
        }

        for (ToolCategory category : values()) {
            if (stack.is(category.tag)) {
                return category;
            }
        }

        return null;
    }
}
