package kr.servermod.gui;

import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;

import java.util.List;

/** GUI 진열용 아이템을 만드는 유틸. 레거시의 createItem(Material, name, lore) 대응. */
public final class GuiItems {

    private GuiItems() {
    }

    public static ItemStack of(Item item, Component name) {
        return of(item, name, List.of());
    }

    public static ItemStack of(Item item, Component name, List<Component> lore) {

        ItemStack stack = new ItemStack(item);

        // 기본 기울임꼴을 끄지 않으면 이름이 이탤릭으로 나온다 (바닐라 동작)
        stack.set(DataComponents.CUSTOM_NAME, name.copy().withStyle(style -> style.withItalic(false)));

        // 넘겨받은 줄이 없어도 설명을 비운다. 모드 아이템(바람개비 등)은 자기 설명을 달고 나와서,
        // 그대로 두면 카테고리 칸에 "들고 있으면 돌아갑니다" 같은 줄이 따라붙었다(10-04 사용자 지적).
        stack.set(DataComponents.LORE, lore.isEmpty() ? ItemLore.EMPTY : new ItemLore(
                lore.stream()
                        .map(line -> (Component) line.copy().withStyle(style -> style.withItalic(false)))
                        .toList()
        ));

        return stack;
    }

    /**
     * 생김새만 빌린 칸 — 카테고리 버튼처럼 이름만 보여야 할 때 쓴다.
     *
     * <p>FD 음식은 아이템 자신이 "배부름 (03:00)", "해로운 효과를 1개 제거합니다" 같은 줄을 툴팁에
     * 덧붙여서 설명을 비워도 남는다. 그래서 아무 줄도 안 붙는 종이에 그 아이템의 모델만 입힌다.
     */
    public static ItemStack icon(Item look, Component name) {
        return icon(look, name, List.of());
    }

    public static ItemStack icon(Item look, Component name, List<Component> lore) {

        ItemStack stack = of(Items.PAPER, name, lore);
        Identifier model = look.components().get(DataComponents.ITEM_MODEL);

        if (model != null) {
            stack.set(DataComponents.ITEM_MODEL, model);
        }

        return stack;
    }

    public static Component text(String text, ChatFormatting color) {
        return Component.literal(text).withStyle(color);
    }

    public static Component gray(String text) {
        return text(text, ChatFormatting.GRAY);
    }

    /** 빈 줄 (레거시 lore 의 "" 대응) */
    public static Component blank() {
        return Component.empty();
    }
}
