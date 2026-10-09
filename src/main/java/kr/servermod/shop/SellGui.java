package kr.servermod.shop;

import kr.servermod.gui.ChestGui;
import kr.servermod.gui.GuiItems;
import kr.servermod.gui.GuiPage;
import kr.servermod.gui.Sounds;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 판매 화면 3단계: 카테고리 → 품목 → 수량. 레거시 SellGUI 배치를 그대로 옮겼다. */
public final class SellGui {

    private static final int SLOT_BACK = 22;

    /** 품목은 가운데 줄(1번 줄)에 가운데 정렬로 깐다. */
    private static final int ITEM_ROW = 1;

    private SellGui() {
    }

    /**
     * 판매 카테고리. 품목 목록과 화면 제목을 함께 들고 다닌다.
     *
     * <p>한 줄은 아홉 칸이라 요리(열여섯)만 두 줄로 나눠 깐다.
     */
    private enum Category {
        ORES("판매 - 광물", ShopCatalog.ORES),
        CROPS("판매 - 농작물", ShopCatalog.CROPS),
        WILD("판매 - 야생 작물", ShopCatalog.WILD),
        FISH("판매 - 어류", ShopCatalog.FISH),
        MEALS("판매 - 요리", ShopCatalog.MEALS),
        TREATS("판매 - 음료·간식", ShopCatalog.TREATS);

        private final String title;
        private final List<Item> items;
        private final List<List<Item>> rows;

        Category(String title, List<Item> items) {
            this.title = title;
            this.items = items;
            this.rows = items.size() <= 9
                    ? List.of(items)
                    : List.of(items.subList(0, 9), items.subList(9, items.size()));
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

    /** 윗줄은 캐고 기른 것 넷, 가운데 줄은 요리한 것 둘. */
    static final class Categories implements GuiPage {

        private static final int SLOT_ORES = 1;
        private static final int SLOT_CROPS = 3;
        private static final int SLOT_WILD = 5;
        private static final int SLOT_FISH = 7;
        private static final int SLOT_MEALS = 12;
        private static final int SLOT_TREATS = 14;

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
            gui.set(SLOT_WILD, GuiItems.icon(ShopCatalog.WILD_CABBAGES,
                    GuiItems.text("야생 작물", ChatFormatting.DARK_GREEN)));
            gui.set(SLOT_FISH, GuiItems.icon(Items.COD, GuiItems.text("어류", ChatFormatting.BLUE)));
            gui.set(SLOT_MEALS, GuiItems.icon(ShopCatalog.MEALS_ICON, GuiItems.text("요리", ChatFormatting.GOLD)));
            gui.set(SLOT_TREATS, GuiItems.icon(ShopCatalog.TREATS_ICON,
                    GuiItems.text("음료·간식", ChatFormatting.LIGHT_PURPLE)));

            gui.set(SLOT_BACK, GuiItems.of(Items.ARROW, GuiItems.gray("뒤로가기")));
        }

        @Override
        public void onClick(ServerPlayer player, ChestGui gui, int slot, boolean rightClick) {

            switch (slot) {
                case SLOT_ORES -> gui.setPage(new ItemList(shop, Category.ORES));
                case SLOT_CROPS -> gui.setPage(new ItemList(shop, Category.CROPS));
                case SLOT_WILD -> gui.setPage(new ItemList(shop, Category.WILD));
                case SLOT_FISH -> gui.setPage(new ItemList(shop, Category.FISH));
                case SLOT_MEALS -> gui.setPage(new ItemList(shop, Category.MEALS));
                case SLOT_TREATS -> gui.setPage(new ItemList(shop, Category.TREATS));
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

            layout(category).forEach((slot, item) -> {

                List<Component> lore = new ArrayList<>();

                // 요리는 뭘로 만드는지부터 — 레시피북을 열어보지 않아도 되게
                String ingredients = ShopCatalog.ingredients(item);

                if (ingredients != null) {
                    lore.add(GuiItems.gray("재료: " + ingredients));
                }

                lore.add(GuiItems.gray("보유량: ")
                        .copy().append(Component.literal(
                                        String.valueOf(shop.countItems(player, item)))
                                .withStyle(ChatFormatting.WHITE)));
                lore.add(GuiItems.blank());
                lore.addAll(priceLore(player, shop, item));
                lore.add(GuiItems.blank());
                lore.add(GuiItems.text("좌클릭 ", ChatFormatting.GREEN)
                        .copy().append(GuiItems.gray("- 1개 판매")));
                lore.add(GuiItems.text("우클릭 ", ChatFormatting.AQUA)
                        .copy().append(GuiItems.gray("- 수량 선택")));

                gui.set(slot, GuiItems.of(item,
                        ShopCatalog.name(item).copy().withStyle(ChatFormatting.WHITE),
                        lore));
            });

            gui.set(SLOT_BACK, GuiItems.of(Items.ARROW, GuiItems.gray("뒤로가기")));
        }

        @Override
        public void onClick(ServerPlayer player, ChestGui gui, int slot, boolean rightClick) {

            if (slot == SLOT_BACK) {
                gui.setPage(new Categories(shop));
                return;
            }

            Item item = layout(category).get(slot);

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
            return Component.literal("판매 수량 - ").append(ShopCatalog.name(item));
        }

        @Override
        public void build(ServerPlayer player, ChestGui gui) {

            int held = shop.countItems(player, item);

            List<Component> info = new ArrayList<>();

            info.add(GuiItems.gray("보유량: ")
                    .copy().append(Component.literal(String.valueOf(held))
                            .withStyle(ChatFormatting.WHITE)));
            info.add(GuiItems.blank());
            info.addAll(priceLore(player, shop, item));

            gui.set(SLOT_INFO, GuiItems.of(item,
                    ShopCatalog.name(item).copy().withStyle(ChatFormatting.WHITE),
                    info));

            gui.set(SLOT_16, option(player, Items.IRON_BLOCK, "16개 판매", 16));
            gui.set(SLOT_32, option(player, Items.GOLD_BLOCK, "32개 판매", 32));
            gui.set(SLOT_64, option(player, Items.DIAMOND_BLOCK, "64개 판매", 64));
            gui.set(SLOT_ALL, option(player, Items.CHEST, "전부 판매 (" + held + "개)", held));

            gui.set(SLOT_BACK, GuiItems.of(Items.ARROW, GuiItems.gray("뒤로가기")));
        }

        /**
         * 수량 버튼 하나. 받을 총액을 미리 보여준다.
         *
         * <p>누진이 걸린 뒤로는 개당 가격 × 개수로 계산이 맞지 않는다. 안 보여주면
         * 팔고 나서야 얼마 받는지 알게 되는데, 그건 속은 기분이 든다.
         */
        private ItemStack option(ServerPlayer player, Item icon, String label, int amount) {

            List<Component> lore = new ArrayList<>();

            if (amount > 0) {
                lore.add(GuiItems.gray("받을 잎: ")
                        .copy().append(Component.literal(
                                        shop.quote(player, item, amount) + " 잎")
                                .withStyle(ChatFormatting.YELLOW)));
            }

            return GuiItems.of(icon, GuiItems.text(label, ChatFormatting.YELLOW), lore);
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

    /**
     * 칸 번호 → 품목. 한 줄이면 가운데 줄에, 두 줄이면 위 두 줄에 줄마다 가운데 정렬로 깐다
     * (마지막 줄엔 뒤로가기가 있다). 그리기와 클릭이 같은 배치를 쓴다.
     */
    private static Map<Integer, Item> layout(Category category) {

        Map<Integer, Item> slots = new LinkedHashMap<>();
        int firstRow = category.rows.size() == 1 ? ITEM_ROW : 0;

        for (int row = 0; row < category.rows.size(); row++) {

            List<Item> items = category.rows.get(row);
            int[] positions = ChestGui.centeredSlots(items.size(), firstRow + row);

            for (int i = 0; i < positions.length; i++) {
                slots.put(positions[i], items.get(i));
            }
        }

        return slots;
    }

    /**
     * 값이 얼마고 왜 그런지. 품목 목록과 수량 선택 두 곳에서 같은 내용을 보여준다.
     *
     * <p>누진 하락({@link SellLedger})은 설명 없이 겪으면 "왜 돈이 덜 들어오지?"가 된다.
     * 오늘 얼마나 팔았는지와 지금 시세를 같이 보여줘야 규칙으로 읽히고, 자정에 돌아온다는
     * 말이 있어야 손해 본 기분이 안 든다.
     */
    private static List<Component> priceLore(ServerPlayer player, ShopManager shop, Item item) {

        int quota = shop.quota(item);
        int sold = shop.soldToday(player, item);
        int percent = shop.pricePercent(player, item);

        List<Component> lines = new ArrayList<>();

        // 깊은 구간이면 한 개에 1코인이 안 된다(밀 5% = 0.3). 소수는 보여주지 않는다 —
        // 실제로는 잔돈이 쌓였다가 몇 개마다 1코인씩 나온다.
        long unit = shop.unitPrice(player, item);

        Component price = GuiItems.text("판매 가격: ", ChatFormatting.YELLOW)
                .copy().append(Component.literal(unit > 0 ? unit + " 잎" : "1 잎 미만")
                        .withStyle(ChatFormatting.WHITE));

        if (percent < 100) {
            price = price.copy().append(GuiItems.gray(" (제값 " + shop.basePrice(item) + ")"));
        }

        lines.add(price);

        // 누진이 안 걸린 품목이면 아래 두 줄은 거짓말이 된다
        if (quota <= 0) {
            return lines;
        }

        // 어류·야생 작물은 종류를 합쳐서 센다. 안 적어두면 대구를 안 팔았는데
        // 숫자가 올라가 있는 것으로 보인다.
        String group = ShopCatalog.groupName(item);

        Component today = GuiItems.gray("오늘 판매: ")
                .copy().append(Component.literal(sold + " / 제값 " + quota + "개")
                        .withStyle(color(percent)));

        if (group != null) {
            today = today.copy().append(GuiItems.gray(" (" + group + " 합산)"));
        }

        lines.add(today);

        lines.add(GuiItems.gray("시세: ")
                .copy().append(Component.literal(percent + "%").withStyle(color(percent)))
                .append(GuiItems.gray(percent == 100 ? "" : " · 자정에 회복")));

        return lines;
    }

    /** 시세를 색으로도 알려준다 — 숫자만으로는 좋은 건지 나쁜 건지 안 와닿는다. */
    private static ChatFormatting color(int percent) {

        if (percent >= 100) {
            return ChatFormatting.GREEN;
        }
        if (percent >= 70) {
            return ChatFormatting.YELLOW;
        }
        if (percent >= 40) {
            return ChatFormatting.GOLD;
        }

        return ChatFormatting.RED;
    }

    /** 팔고 안내한다. 전용 판매 창({@link SellScreen})도 같은 것을 쓴다. */
    static boolean sell(ServerPlayer player, ShopManager shop, Item item, int amount) {

        int before = shop.pricePercent(player, item);

        ShopManager.SellResult result = shop.sell(player, item, amount);

        if (result == null) {
            player.sendSystemMessage(
                    GuiItems.text("해당 아이템이 부족합니다.", ChatFormatting.RED));
            Sounds.deny(player);
            return false;
        }

        Component message = ShopCatalog.name(item).copy()
                .append(Component.literal(" " + result.amount() + "개를 판매했습니다. "))
                .withStyle(ChatFormatting.GREEN)
                .append(Component.literal("+" + result.reward() + " 잎")
                        .withStyle(ChatFormatting.YELLOW));

        if (result.discounted()) {
            message = message.copy()
                    .append(GuiItems.gray(" (제값 " + result.fullReward() + ")"));
        }

        player.sendSystemMessage(message);
        Sounds.sell(player);

        // 구간을 넘긴 순간에만 알린다. 매번 띄우면 한 개씩 파는 사람이 도배를 당한다.
        if (result.percent() != before) {
            player.sendSystemMessage(GuiItems.gray("시세가 ").copy()
                    .append(Component.literal(result.percent() + "%")
                            .withStyle(color(result.percent())))
                    .append(GuiItems.gray("로 내렸습니다. 자정에 제값으로 돌아옵니다.")));
        }

        return true;
    }
}
