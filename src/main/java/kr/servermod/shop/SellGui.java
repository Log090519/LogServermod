package kr.servermod.shop;

import kr.servermod.gui.ChestGui;
import kr.servermod.gui.GuiItems;
import kr.servermod.gui.GuiPage;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

import java.util.List;

/** 판매 화면 3단계: 카테고리 → 품목 → 수량. 레거시 SellGUI 배치를 그대로 옮겼다. */
public final class SellGui {

    private static final int SLOT_BACK = 22;

    /** 품목은 가운데 줄(1번 줄)에 가운데 정렬로 깐다. */
    private static final int ITEM_ROW = 1;

    private SellGui() {
    }

    /** 판매 카테고리. 품목 목록과 화면 제목을 함께 들고 다닌다. */
    private enum Category {
        ORES("판매 - 광물", ShopCatalog.ORES),
        CROPS("판매 - 농작물", ShopCatalog.CROPS),
        WILD("판매 - 야생 작물", ShopCatalog.WILD),
        FISH("판매 - 어류", ShopCatalog.FISH);

        private final String title;
        private final List<Item> items;

        Category(String title, List<Item> items) {
            this.title = title;
            this.items = items;
        }

        static Category of(Item item) {
            for (Category category : values()) {
                if (category.items.contains(item)) {
                    return category;
                }
            }
            return CROPS;
        }
    }

    // =========================
    // 1단계 — 카테고리
    // =========================

    static final class Categories implements GuiPage {

        private static final int SLOT_ORES = 10;
        private static final int SLOT_CROPS = 12;
        private static final int SLOT_WILD = 14;
        private static final int SLOT_FISH = 16;

        private final ShopManager shop;

        Categories(ShopManager shop) {
            this.shop = shop;
        }

        @Override
        public Component title() {
            return Component.literal("판매");
        }

        @Override
        public void build(ServerPlayer player, ChestGui gui) {

            gui.set(SLOT_ORES, GuiItems.of(Items.DIAMOND, GuiItems.text("광물", ChatFormatting.AQUA)));
            gui.set(SLOT_CROPS, GuiItems.of(Items.WHEAT, GuiItems.text("농작물", ChatFormatting.GREEN)));
            gui.set(SLOT_WILD, GuiItems.of(ShopCatalog.WILD_CABBAGES,
                    GuiItems.text("야생 작물", ChatFormatting.DARK_GREEN),
                    List.of(GuiItems.gray("돌아다니다 만나는 덤불"))));
            gui.set(SLOT_FISH, GuiItems.of(Items.COD, GuiItems.text("어류", ChatFormatting.BLUE)));

            gui.set(SLOT_BACK, GuiItems.of(Items.ARROW, GuiItems.gray("뒤로가기")));
        }

        @Override
        public void onClick(ServerPlayer player, ChestGui gui, int slot, boolean rightClick) {

            switch (slot) {
                case SLOT_ORES -> gui.setPage(new ItemList(shop, Category.ORES));
                case SLOT_CROPS -> gui.setPage(new ItemList(shop, Category.CROPS));
                case SLOT_WILD -> gui.setPage(new ItemList(shop, Category.WILD));
                case SLOT_FISH -> gui.setPage(new ItemList(shop, Category.FISH));
                case SLOT_BACK -> gui.setPage(new ShopGui(shop));
                default -> {
                }
            }
        }
    }

    // =========================
    // 2단계 — 품목 목록
    // =========================

    private static final class ItemList implements GuiPage {

        private final ShopManager shop;
        private final Category category;

        private ItemList(ShopManager shop, Category category) {
            this.shop = shop;
            this.category = category;
        }

        @Override
        public Component title() {
            return Component.literal(category.title);
        }

        @Override
        public void build(ServerPlayer player, ChestGui gui) {

            int[] slots = ChestGui.centeredSlots(category.items.size(), ITEM_ROW);

            for (int i = 0; i < slots.length; i++) {

                Item item = category.items.get(i);

                gui.set(slots[i], GuiItems.of(item,
                        Component.literal(ShopCatalog.name(item)).withStyle(ChatFormatting.WHITE),
                        List.of(
                                GuiItems.gray("보유량: ")
                                        .copy().append(Component.literal(String.valueOf(
                                                shop.countItems(player, item)))
                                                .withStyle(ChatFormatting.WHITE)),
                                GuiItems.blank(),
                                GuiItems.text("판매 가격: ", ChatFormatting.YELLOW)
                                        .copy().append(Component.literal(shop.sellPrice(item) + " 코인")
                                                .withStyle(ChatFormatting.WHITE)),
                                GuiItems.blank(),
                                GuiItems.text("좌클릭 ", ChatFormatting.GREEN)
                                        .copy().append(GuiItems.gray("- 1개 판매")),
                                GuiItems.text("우클릭 ", ChatFormatting.AQUA)
                                        .copy().append(GuiItems.gray("- 수량 선택"))
                        )));
            }

            gui.set(SLOT_BACK, GuiItems.of(Items.ARROW, GuiItems.gray("뒤로가기")));
        }

        @Override
        public void onClick(ServerPlayer player, ChestGui gui, int slot, boolean rightClick) {

            if (slot == SLOT_BACK) {
                gui.setPage(new Categories(shop));
                return;
            }

            Item item = itemAt(category.items, slot);

            if (item == null) {
                return;
            }

            if (rightClick) {
                gui.setPage(new Quantity(shop, item));
                return;
            }

            // 화면을 다시 열지 않고 내용만 갱신한다
            sell(player, shop, item, 1);
            gui.refresh();
        }
    }

    // =========================
    // 3단계 — 수량 선택
    // =========================

    private static final class Quantity implements GuiPage {

        private static final int SLOT_INFO = 4;
        private static final int SLOT_16 = 10;
        private static final int SLOT_32 = 12;
        private static final int SLOT_64 = 14;
        private static final int SLOT_ALL = 16;

        private final ShopManager shop;
        private final Item item;

        private Quantity(ShopManager shop, Item item) {
            this.shop = shop;
            this.item = item;
        }

        @Override
        public Component title() {
            return Component.literal("판매 수량 - " + ShopCatalog.name(item));
        }

        @Override
        public void build(ServerPlayer player, ChestGui gui) {

            gui.set(SLOT_INFO, GuiItems.of(item,
                    Component.literal(ShopCatalog.name(item)).withStyle(ChatFormatting.WHITE),
                    List.of(
                            GuiItems.gray("보유량: ")
                                    .copy().append(Component.literal(String.valueOf(
                                            shop.countItems(player, item)))
                                            .withStyle(ChatFormatting.WHITE)),
                            GuiItems.blank(),
                            GuiItems.gray("개당 가격: ")
                                    .copy().append(Component.literal(shop.sellPrice(item) + " 코인")
                                            .withStyle(ChatFormatting.YELLOW))
                    )));

            gui.set(SLOT_16, GuiItems.of(Items.IRON_BLOCK, GuiItems.text("16개 판매", ChatFormatting.YELLOW)));
            gui.set(SLOT_32, GuiItems.of(Items.GOLD_BLOCK, GuiItems.text("32개 판매", ChatFormatting.YELLOW)));
            gui.set(SLOT_64, GuiItems.of(Items.DIAMOND_BLOCK, GuiItems.text("64개 판매", ChatFormatting.YELLOW)));
            gui.set(SLOT_ALL, GuiItems.of(Items.CHEST, GuiItems.text("전부 판매", ChatFormatting.YELLOW)));

            gui.set(SLOT_BACK, GuiItems.of(Items.ARROW, GuiItems.gray("뒤로가기")));
        }

        @Override
        public void onClick(ServerPlayer player, ChestGui gui, int slot, boolean rightClick) {

            if (slot == SLOT_BACK) {
                gui.setPage(new ItemList(shop, Category.of(item)));
                return;
            }

            int amount = switch (slot) {
                case SLOT_16 -> 16;
                case SLOT_32 -> 32;
                case SLOT_64 -> 64;
                case SLOT_ALL -> shop.countItems(player, item);
                default -> 0;
            };

            if (amount <= 0) {
                return;
            }

            if (!shop.canSell(player, item, amount)) {
                player.sendSystemMessage(
                        GuiItems.text("해당 수량의 아이템이 부족합니다.", ChatFormatting.RED));
                return;
            }

            sell(player, shop, item, amount);
            gui.setPage(new ItemList(shop, Category.of(item)));
        }
    }

    // =========================
    // 공통
    // =========================

    private static Item itemAt(List<Item> items, int slot) {

        int[] slots = ChestGui.centeredSlots(items.size(), ITEM_ROW);

        for (int i = 0; i < slots.length; i++) {
            if (slots[i] == slot) {
                return items.get(i);
            }
        }

        return null;
    }

    private static boolean sell(ServerPlayer player, ShopManager shop, Item item, int amount) {

        long reward = shop.sell(player, item, amount);

        if (reward < 0) {
            player.sendSystemMessage(
                    GuiItems.text("해당 아이템이 부족합니다.", ChatFormatting.RED));
            return false;
        }

        player.sendSystemMessage(
                Component.literal(ShopCatalog.name(item) + " " + amount + "개를 판매했습니다. ")
                        .withStyle(ChatFormatting.GREEN)
                        .append(Component.literal("+" + reward + " 코인")
                                .withStyle(ChatFormatting.YELLOW)));

        return true;
    }
}
