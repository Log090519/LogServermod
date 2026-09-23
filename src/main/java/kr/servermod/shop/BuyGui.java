package kr.servermod.shop;

import kr.servermod.enchant.ModItems;
import kr.servermod.gui.ChestGui;
import kr.servermod.gui.GuiItems;
import kr.servermod.gui.GuiPage;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;

import java.util.ArrayList;
import java.util.List;

/** 구매 화면 3단계: 카테고리 → 품목 → 수량. 레거시 BuyGUI 배치를 그대로 옮겼다. */
public final class BuyGui {

    private static final int SLOT_BACK = 22;

    /** 품목은 가운데 줄(1번 줄)에 가운데 정렬로 깐다. */
    private static final int ITEM_ROW = 1;

    private BuyGui() {
    }

    // =========================
    // 1단계 — 카테고리
    // =========================

    static final class Categories implements GuiPage {

        private static final int SLOT_BUILDING = 10;
        private static final int SLOT_SPECIAL = 13;
        private static final int SLOT_MISC = 16;

        private final ShopManager shop;

        Categories(ShopManager shop) {
            this.shop = shop;
        }

        @Override
        public Component title() {
            return Component.literal("구매");
        }

        @Override
        public void build(ServerPlayer player, ChestGui gui) {

            List<Component> soon = List.of(GuiItems.blank(), GuiItems.gray("준비 중"));

            gui.set(SLOT_BUILDING, GuiItems.of(Items.BRICKS,
                    GuiItems.text("건축자재", ChatFormatting.GOLD), soon));

            gui.set(SLOT_SPECIAL, GuiItems.of(ModItems.PINWHEEL_RAINBOW,
                    GuiItems.text("특수 아이템", ChatFormatting.LIGHT_PURPLE),
                    List.of(GuiItems.blank(), GuiItems.gray("코인으로만 살 수 있는 물건"))));

            gui.set(SLOT_MISC, GuiItems.of(Items.WHEAT_SEEDS,
                    GuiItems.text("기타 (씨앗 등)", ChatFormatting.GREEN)));

            gui.set(SLOT_BACK, GuiItems.of(Items.ARROW, GuiItems.gray("뒤로가기")));
        }

        @Override
        public void onClick(ServerPlayer player, ChestGui gui, int slot, boolean rightClick) {

            switch (slot) {
                case SLOT_BUILDING -> player.sendSystemMessage(
                        GuiItems.text("해당 카테고리는 아직 준비 중입니다.", ChatFormatting.RED));
                case SLOT_SPECIAL -> gui.setPage(new Special(shop));
                case SLOT_MISC -> gui.setPage(new Seeds(shop));
                case SLOT_BACK -> gui.setPage(new ShopGui(shop));
                default -> {
                }
            }
        }
    }

    // =========================
    // 2단계 — 씨앗 목록
    // =========================

    private static final class Seeds implements GuiPage {

        private final ShopManager shop;

        private Seeds(ShopManager shop) {
            this.shop = shop;
        }

        @Override
        public Component title() {
            return Component.literal("구매 - 기타");
        }

        @Override
        public void build(ServerPlayer player, ChestGui gui) {

            List<Item> items = ShopCatalog.SEEDS;
            int[] slots = ChestGui.centeredSlots(items.size(), ITEM_ROW);

            for (int i = 0; i < slots.length; i++) {

                Item item = items.get(i);

                gui.set(slots[i], GuiItems.of(item,
                        ShopCatalog.buyName(item).copy().withStyle(ChatFormatting.WHITE),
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

            gui.set(SLOT_BACK, GuiItems.of(Items.ARROW, GuiItems.gray("뒤로가기")));
        }

        @Override
        public void onClick(ServerPlayer player, ChestGui gui, int slot, boolean rightClick) {

            if (slot == SLOT_BACK) {
                gui.setPage(new Categories(shop));
                return;
            }

            Item item = itemAt(ShopCatalog.SEEDS, slot);

            if (item == null) {
                return;
            }

            if (rightClick) {
                gui.setPage(new Quantity(shop, item));
                return;
            }

            // 화면을 다시 열지 않고 내용만 갱신한다
            buy(player, shop, item, 1);
            gui.refresh();
        }
    }

    // =========================
    // 2단계 — 특수 아이템
    // =========================

    /**
     * 코인으로만 살 수 있는 모드 전용 물건. 지금은 바람개비 여덟 종.
     *
     * <p>한 개에 수만 코인이라 씨앗처럼 좌클릭 한 번에 사지게 두지 않는다. 누르면 확인
     * 화면으로 넘어간다 — 15만짜리를 잘못 눌러 날리면 되돌릴 방법이 없다. 수량 선택도
     * 없다. 하나씩 사는 물건이다.
     */
    private static final class Special implements GuiPage {

        private final ShopManager shop;

        private Special(ShopManager shop) {
            this.shop = shop;
        }

        @Override
        public Component title() {
            return Component.literal("구매 - 특수 아이템");
        }

        @Override
        public void build(ServerPlayer player, ChestGui gui) {

            // 줄마다 가운데 정렬로 깐다 — 윗줄 바람개비 여덟, 아랫줄 모자·부적
            List<List<Item>> rows = ShopCatalog.SPECIAL_ROWS;

            for (int row = 0; row < rows.size(); row++) {

                List<Item> items = rows.get(row);
                int[] slots = ChestGui.centeredSlots(items.size(), row);

                for (int i = 0; i < slots.length; i++) {
                    gui.set(slots[i], card(player, items.get(i)));
                }
            }

            gui.set(SLOT_BACK, GuiItems.of(Items.ARROW, GuiItems.gray("뒤로가기")));
        }

        /** 진열 한 칸 — 아이템 자신의 설명 + 가격 + 보유 여부. */
        private ItemStack card(ServerPlayer player, Item item) {

            // 설명은 아이템 자신의 것을 쓴다 — 바람개비·모자·부적이 다 다르다
            List<Component> lore = new ArrayList<>(description(item));

            lore.add(GuiItems.blank());
            lore.add(GuiItems.text("구매 가격: ", ChatFormatting.YELLOW)
                    .copy().append(Component.literal(shop.buyPrice(item) + " 코인")
                            .withStyle(ChatFormatting.WHITE)));

            // 모으는 물건이라 뭘 이미 가졌는지 보여준다
            if (shop.countItems(player, item) > 0) {
                lore.add(GuiItems.text("보유 중", ChatFormatting.GREEN));
            }

            lore.add(GuiItems.blank());
            lore.add(GuiItems.text("클릭 ", ChatFormatting.GREEN)
                    .copy().append(GuiItems.gray("- 구매")));

            // 이름 색을 덮어쓰지 않는다 — 바람개비·모자는 이름 자체가 제 색이다
            return GuiItems.of(item, ShopCatalog.buyName(item), lore);
        }

        @Override
        public void onClick(ServerPlayer player, ChestGui gui, int slot, boolean rightClick) {

            if (slot == SLOT_BACK) {
                gui.setPage(new Categories(shop));
                return;
            }

            Item item = specialAt(slot);

            if (item != null) {
                gui.setPage(new Confirm(shop, item));
            }
        }

        private static Item specialAt(int slot) {

            List<List<Item>> rows = ShopCatalog.SPECIAL_ROWS;

            for (int row = 0; row < rows.size(); row++) {

                int[] slots = ChestGui.centeredSlots(rows.get(row).size(), row);

                for (int i = 0; i < slots.length; i++) {
                    if (slots[i] == slot) {
                        return rows.get(row).get(i);
                    }
                }
            }

            return null;
        }
    }

    /** 비싼 물건 구매 확인. 강화석 가공 확인과 같은 배치 — 확정 11 / 정보 13 / 취소 15. */
    private static final class Confirm implements GuiPage {

        private static final int SLOT_CONFIRM = 11;
        private static final int SLOT_INFO = 13;
        private static final int SLOT_CANCEL = 15;

        private final ShopManager shop;
        private final Item item;

        private Confirm(ShopManager shop, Item item) {
            this.shop = shop;
            this.item = item;
        }

        @Override
        public Component title() {
            return Component.literal("구매 확인");
        }

        @Override
        public void build(ServerPlayer player, ChestGui gui) {

            long price = shop.buyPrice(item);
            long coins = shop.coins(player);
            boolean affordable = coins >= price;

            List<Component> info = new ArrayList<>();

            info.add(GuiItems.blank());
            info.add(GuiItems.text("가격: ", ChatFormatting.YELLOW)
                    .copy().append(Component.literal(price + " 코인").withStyle(ChatFormatting.WHITE)));
            info.add(GuiItems.gray("보유 코인: ")
                    .copy().append(Component.literal(coins + " 코인")
                            .withStyle(affordable ? ChatFormatting.WHITE : ChatFormatting.RED)));

            // 사기 전에 결과를 보여준다. 모자라면 얼마나 모자란지까지.
            info.add(affordable
                    ? GuiItems.gray("구매 후: ").copy()
                            .append(Component.literal((coins - price) + " 코인").withStyle(ChatFormatting.WHITE))
                    : GuiItems.text((price - coins) + " 코인이 부족합니다", ChatFormatting.RED));

            gui.set(SLOT_INFO, GuiItems.of(item, ShopCatalog.buyName(item), info));

            gui.set(SLOT_CONFIRM, GuiItems.of(Items.WOOL.pick(DyeColor.LIME),
                    GuiItems.text("구매", ChatFormatting.GREEN)));

            gui.set(SLOT_CANCEL, GuiItems.of(Items.WOOL.pick(DyeColor.RED),
                    GuiItems.text("취소", ChatFormatting.RED)));
        }

        @Override
        public void onClick(ServerPlayer player, ChestGui gui, int slot, boolean rightClick) {

            switch (slot) {
                case SLOT_CONFIRM -> {
                    buy(player, shop, item, 1);
                    gui.setPage(new Special(shop));
                }
                case SLOT_CANCEL -> gui.setPage(new Special(shop));
                default -> {
                }
            }
        }
    }

    // =========================
    // 3단계 — 수량 선택
    // =========================

    private static final class Quantity implements GuiPage {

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
        public Component title() {
            return Component.literal("구매 수량 - ").append(ShopCatalog.buyName(item));
        }

        @Override
        public void build(ServerPlayer player, ChestGui gui) {

            gui.set(SLOT_INFO, GuiItems.of(item,
                    ShopCatalog.buyName(item).copy().withStyle(ChatFormatting.WHITE),
                    List.of(GuiItems.gray("개당 가격: ")
                            .copy().append(Component.literal(shop.buyPrice(item) + " 코인")
                                    .withStyle(ChatFormatting.YELLOW)))));

            gui.set(SLOT_16, GuiItems.of(Items.IRON_BLOCK, GuiItems.text("16개 구매", ChatFormatting.YELLOW)));
            gui.set(SLOT_32, GuiItems.of(Items.GOLD_BLOCK, GuiItems.text("32개 구매", ChatFormatting.YELLOW)));
            gui.set(SLOT_64, GuiItems.of(Items.DIAMOND_BLOCK, GuiItems.text("64개 구매", ChatFormatting.YELLOW)));

            gui.set(SLOT_BACK, GuiItems.of(Items.ARROW, GuiItems.gray("뒤로가기")));
        }

        @Override
        public void onClick(ServerPlayer player, ChestGui gui, int slot, boolean rightClick) {

            if (slot == SLOT_BACK) {
                gui.setPage(new Seeds(shop));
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

            buy(player, shop, item, amount);
            gui.setPage(new Seeds(shop));
        }
    }

    // =========================
    // 공통
    // =========================

    /** 아이템에 붙어 있는 설명(lore). 모드 아이템은 등록할 때 설명을 달아뒀다. */
    private static List<Component> description(Item item) {

        ItemLore lore = item.components().get(DataComponents.LORE);

        return lore == null ? List.of() : lore.lines();
    }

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

        // 초록은 바탕에만 깐다. 이름에 제 색이 있으면(바람개비) 그 색이 이긴다.
        player.sendSystemMessage(Component.empty().withStyle(ChatFormatting.GREEN)
                .append(ShopCatalog.buyName(item))
                .append(Component.literal(" " + amount + "개를 구매했습니다. "))
                .append(Component.literal("-" + cost + " 코인")
                        .withStyle(ChatFormatting.YELLOW)));
    }
}
