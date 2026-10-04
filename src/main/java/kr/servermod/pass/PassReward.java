package kr.servermod.pass;

import kr.servermod.gui.GuiItems;
import kr.servermod.name.NameColor;
import kr.servermod.name.Title;
import kr.servermod.name.TitleCatalog;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * 시즌패스 한 칸의 보상. 주는 일은 {@link SeasonPassManager#give} 가 종류별로 한다.
 */
public sealed interface PassReward {

    /** 창에 보이는 이름. */
    Component label();

    Item icon();

    /** 아직 만들지 않은 보상이면 false — 받기가 잠긴다. 받은 기록이 없으니 만든 뒤에 받으면 된다. */
    default boolean ready() {
        return true;
    }

    record Coins(long amount) implements PassReward {

        @Override
        public Component label() {
            return GuiItems.text(String.format("%,d", amount) + " 코인", ChatFormatting.YELLOW);
        }

        @Override
        public Item icon() {
            return Items.GOLD_NUGGET;
        }
    }

    record Give(Item item, int count) implements PassReward {

        @Override
        public Component label() {
            return Component.empty().append(new ItemStack(item).getHoverName())
                    .append(Component.literal(" " + count + "개").withStyle(ChatFormatting.WHITE));
        }

        @Override
        public Item icon() {
            return item;
        }
    }

    record TitleReward(String titleId) implements PassReward {

        public Title title() {
            return TitleCatalog.byId(titleId);
        }

        @Override
        public Component label() {
            return Component.literal("칭호 ").withStyle(ChatFormatting.WHITE).append(title().tag());
        }

        @Override
        public Item icon() {
            return title().icon();
        }
    }

    record ColorReward(NameColor color) implements PassReward {

        @Override
        public Component label() {
            return Component.literal("이름 색 ").withStyle(ChatFormatting.WHITE).append(color.paint(color.displayName()));
        }

        @Override
        public Item icon() {
            return color.icon();
        }
    }

    /** 그림을 그려야 하는 한정 꾸미기(발자국·바람개비·모자·지팡이) — 다음 패치에서 채운다. */
    record Soon(String name, Item icon) implements PassReward {

        @Override
        public Component label() {
            return GuiItems.text(name, ChatFormatting.LIGHT_PURPLE);
        }

        @Override
        public boolean ready() {
            return false;
        }
    }
}
