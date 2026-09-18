package kr.servermod.gui;

import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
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

        if (!lore.isEmpty()) {
            stack.set(DataComponents.LORE, new ItemLore(
                    lore.stream()
                            .map(line -> (Component) line.copy().withStyle(style -> style.withItalic(false)))
                            .toList()
            ));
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
