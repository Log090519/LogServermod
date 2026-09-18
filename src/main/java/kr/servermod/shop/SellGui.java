package kr.servermod.shop;

import kr.servermod.gui.ChestGui;
import kr.servermod.gui.GuiItems;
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

    public static void openCategories(ServerPlayer player, ShopManager shop) {
        new Categories(shop).open(player);
    }

    /** 판매 카테고리. 품목 목록과 화면 제목을 함께 들고 다닌다. */
    private enum Category {
        ORES("판매 - 광물", ShopCatalog.ORES),
        CROPS("판매 - 농작물", ShopCatalog.CROPS),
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

    private static final class Categories extends ChestGui {

        private static final int SLOT_ORES = 10;
        private static final int SLOT_CROPS = 13;
        private static final int SLOT_FISH = 16;

        private final ShopManager shop;

        private Categories(ShopManager shop) {
            this.shop = shop;
        }

        @Override
        protected Component title() {
            return Component.literal("판매");
        }

        @Override
        protected void build(ServerPlayer player) {

            set(SLOT_ORES, GuiItems.of(Items.DIAMOND, GuiItems.text("광물", ChatFormatting.AQUA)));
            set(SLOT_CROPS, GuiItems.of(Items.WHEAT, GuiItems.text("농작물", ChatFormatting.GREEN)));
            set(SLOT_FISH, GuiItems.of(Items.COD, GuiItems.text("어류", ChatFormatting.BLUE)));

            set(SLOT_BACK, GuiItems.of(Items.ARROW, GuiItems.gray("뒤로가기")));
        }

        @Override
        protected void onClick(ServerPlayer player, int slot, boolean rightClick) {

            switch (slot) {
                case SLOT_ORES -> new ItemList(shop, Category.ORES).open(player);
                case SLOT_CROPS -> new ItemList(shop, Category.CROPS).open(player);
                case SLOT_FISH -> new ItemList(shop, Category.FISH).open(player);
                case SLOT_BACK -> ShopGui.open(player, shop);
                default -> {
                }
            }
        }
    }

    // =========================
    // 2단계 — 품목 목록
    // =========================

    private static final class ItemList extends ChestGui {

        private final ShopManager shop;
        private final Category category;

        private ItemList(ShopManager shop, Category category) {
            this.shop = shop;
            this.category = category;
        }

        @Override
        protected Component title() {
            return Component.literal(category.title);
        }

        @Override
        protected void build(ServerPlayer player) {

            int[] slots = ChestGui.centeredSlots(category.items.size(), ITEM_ROW);

            for (int i = 0; i < slots.length; i++) {

                Item item = category.items.get(i);

                set(slots[i], GuiItems.of(item,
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

            set(SLOT_BACK, GuiItems.of(Items.ARROW, GuiItems.gray("뒤로가기")));
        }

        @Override
        protected void onClick(ServerPlayer player, int slot, boolean rightClick) {

            if (slot == SLOT_BACK) {
                new Categories(shop).open(player);
                return;
            }

            Item item = itemAt(category.items, slot);

            if (item == null) {
                return;
            }

            if (rightClick) {
                new Quantity(shop, item).open(player);
                return;
            }

            // 화면을 다시 열면 마우스가 중앙으로 튀므로 내용만 갱신한다
            if (sell(player, shop, item, 1)) {
                refresh(player);
            }
        }
    }

    // =========================
    // 3단계 — 수량 선택
    // =========================

    private static final class Quantity extends ChestGui {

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
        protected Component title() {
            return Component.literal("판매 수량 - " + ShopCatalog.name(item));
        }

        @Override
        protected void build(ServerPlayer player) {

            set(SLOT_INFO, GuiItems.of(item,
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

            set(SLOT_16, GuiItems.of(Items.IRON_BLOCK,
                    GuiItems.text("16개 판매", ChatFormatting.YELLOW)));
            set(SLOT_32, GuiItems.of(Items.GOLD_BLOCK,
                    GuiItems.text("32개 판매", ChatFormatting.YELLOW)));
            set(SLOT_64, GuiItems.of(Items.DIAMOND_BLOCK,
                    GuiItems.text("64개 판매", ChatFormatting.YELLOW)));
            set(SLOT_ALL, GuiItems.of(Items.CHEST,
                    GuiItems.text("전부 판매", ChatFormatting.YELLOW)));

            set(SLOT_BACK, GuiItems.of(Items.ARROW, GuiItems.gray("뒤로가기")));
        }

        @Override
        protected void onClick(ServerPlayer player, int slot, boolean rightClick) {

            if (slot == SLOT_BACK) {
                new ItemList(shop, Category.of(item)).open(player);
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

            player.closeContainer();
            sell(player, shop, item, amount);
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
