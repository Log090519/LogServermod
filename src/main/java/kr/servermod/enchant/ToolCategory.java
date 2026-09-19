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
 */
public enum ToolCategory {

    SWORD(ItemTags.SWORDS, "검"),
    PICKAXE(ItemTags.PICKAXES, "곡괭이"),
    AXE(ItemTags.AXES, "도끼"),
    HOE(ItemTags.HOES, "괭이");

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
