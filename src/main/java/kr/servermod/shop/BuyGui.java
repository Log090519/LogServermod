package kr.servermod.shop;

import kr.servermod.gui.ChestGui;
import kr.servermod.gui.GuiItems;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

import java.util.List;

/** 구매 화면 3단계: 카테고리 → 품목 → 수량. 레거시 BuyGUI 배치를 그대로 옮겼다. */
public final class BuyGui {

    private static final int SLOT_BACK = 22;

    /** 품목은 가운데 줄(1번 줄)에 가운데 정렬로 깐다. */
    private static final int ITEM_ROW = 1;

    private BuyGui() {
    }

    public static void openCategories(ServerPlayer player, ShopManager shop) {
        new Categories(shop).open(player);
    }

    // =========================
    // 1단계 — 카테고리
    // =========================

    private static final class Categories extends ChestGui {

        private static final int SLOT_BUILDING = 10;
        private static final int SLOT_UNDECIDED = 13;
        private static final int SLOT_MISC = 16;

        private final ShopManager shop;

        private Categories(ShopManager shop) {
            this.shop = shop;
        }

        @Override
        protected Component title() {
            return Component.literal("구매");
        }

        @Override
        protected void build(ServerPlayer player) {

            List<Component> soon = List.of(GuiItems.blank(), GuiItems.gray("준비 중"));

            set(SLOT_BUILDING, GuiItems.of(Items.BRICKS,
                    GuiItems.text("건축자재", ChatFormatting.GOLD), soon));

            set(SLOT_UNDECIDED, GuiItems.of(Items.CHEST,
                    GuiItems.text("미확정", ChatFormatting.YELLOW), soon));

            set(SLOT_MISC, GuiItems.of(Items.WHEAT_SEEDS,
                    GuiItems.text("기타 (씨앗 등)", ChatFormatting.GREEN)));

            set(SLOT_BACK, GuiItems.of(Items.ARROW, GuiItems.gray("뒤로가기")));
        }

        @Override
        protected void onClick(ServerPlayer player, int slot, boolean rightClick) {

            switch (slot) {
                case SLOT_BUILDING, SLOT_UNDECIDED -> player.sendSystemMessage(
                        GuiItems.text("해당 카테고리는 아직 준비 중입니다.", ChatFormatting.RED));
                case SLOT_MISC -> new Seeds(shop).open(player);
                case SLOT_BACK -> ShopGui.open(player, shop);
                default -> {
                }
            }
        }
    }

    // =========================
    // 2단계 — 씨앗 목록
    // =========================

    private static final class Seeds extends ChestGui {

        private final ShopManager shop;

        private Seeds(ShopManager shop) {
            this.shop = shop;
        }

        @Override
        protected Component title() {
            return Component.literal("구매 - 기타");
        }

        @Override
        protected void build(ServerPlayer player) {

            List<Item> items = ShopCatalog.SEEDS;

            int[] slots = ChestGui.centeredSlots(items.size(), ITEM_ROW);

            for (int i = 0; i < slots.length; i++) {

                Item item = items.get(i);

                set(slots[i], GuiItems.of(item,
                        Component.literal(ShopCatalog.buyName(item)).withStyle(ChatFormatting.WHITE),
                        List.of(
                                GuiItems.blank(),
                                GuiItems.text("구매 가격: ", ChatFormatting.YELLOW)
                                        .copy().append(Component.literal(shop.buyPrice(item) + " 코인")
                                                .withStyle(ChatFormatting.WHITE)),
                                GuiItems.blank(),
                                GuiItems.text("좌클릭 ", ChatFormatting.GREEN)
                                        .copy().append(GuiItems.gray("- 1개 구매")),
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

            Item item = itemAt(ShopCatalog.SEEDS, slot);

            if (item == null) {
                return;
            }

            if (rightClick) {
                new Quantity(shop, item).open(player);
                return;
            }

            // 화면을 다시 열면 마우스가 중앙으로 튀므로 내용만 갱신한다
            buy(player, shop, item, 1);
            refresh(player);
        }
    }

    // =========================
    // 3단계 — 수량 선택
    // =========================

    private static final class Quantity extends ChestGui {

        private static final int SLOT_INFO = 4;
        private static final int SLOT_16 = 11;
        private static final int SLOT_32 = 13;
        private static final int SLOT_64 = 15;

        private final ShopManager shop;
        private final Item item;

        private Quantity(ShopManager shop, Item item) {
            this.shop = shop;
            this.item = item;
        }

        @Override
        protected Component title() {
            return Component.literal("구매 수량 - " + ShopCatalog.buyName(item));
        }

        @Override
        protected void build(ServerPlayer player) {

            set(SLOT_INFO, GuiItems.of(item,
                    Component.literal(ShopCatalog.buyName(item)).withStyle(ChatFormatting.WHITE),
                    List.of(GuiItems.gray("개당 가격: ")
                            .copy().append(Component.literal(shop.buyPrice(item) + " 코인")
                                    .withStyle(ChatFormatting.YELLOW)))));

            set(SLOT_16, GuiItems.of(Items.IRON_BLOCK, GuiItems.text("16개 구매", ChatFormatting.YELLOW)));
            set(SLOT_32, GuiItems.of(Items.GOLD_BLOCK, GuiItems.text("32개 구매", ChatFormatting.YELLOW)));
            set(SLOT_64, GuiItems.of(Items.DIAMOND_BLOCK, GuiItems.text("64개 구매", ChatFormatting.YELLOW)));

            set(SLOT_BACK, GuiItems.of(Items.ARROW, GuiItems.gray("뒤로가기")));
        }

        @Override
        protected void onClick(ServerPlayer player, int slot, boolean rightClick) {

            if (slot == SLOT_BACK) {
                new Seeds(shop).open(player);
                return;
            }

            int amount = switch (slot) {
                case SLOT_16 -> 16;
                case SLOT_32 -> 32;
                case SLOT_64 -> 64;
                default -> 0;
            };

            if (amount <= 0) {
                return;
            }

            player.closeContainer();
            buy(player, shop, item, amount);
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

    private static void buy(ServerPlayer player, ShopManager shop, Item item, int amount) {

        long cost = shop.buy(player, item, amount);

        if (cost < 0) {
            player.sendSystemMessage(GuiItems.text("코인이 부족합니다.", ChatFormatting.RED));
            return;
        }

        player.sendSystemMessage(
                Component.literal(ShopCatalog.buyName(item) + " " + amount + "개를 구매했습니다. ")
                        .withStyle(ChatFormatting.GREEN)
                        .append(Component.literal("-" + cost + " 코인")
                                .withStyle(ChatFormatting.YELLOW)));
    }
}
