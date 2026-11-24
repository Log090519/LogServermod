package kr.servermod.shop;

import kr.servermod.cosmetic.FootstepManager;
import kr.servermod.enchant.ModItems;
import kr.servermod.gui.ChestGui;
import kr.servermod.gui.GuiItems;
import kr.servermod.gui.GuiPage;
import kr.servermod.gui.Sounds;
import kr.servermod.name.NameStyleGui;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.level.block.ColorCollection;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 구매 화면. 레거시 BuyGUI 의 "카테고리 → 품목 → 수량" 에서 시작했다.
 *
 * <pre>
 *   구매 ─┬─ 건축자재 ─┬─ 기본 자재 · 목재 · 구리 · 조명·장식 · 특수 블록 ──► 진열 ──► 수량
 *         │            └─ 색 블록 ──► 종류 다섯 ──► 색 구매 ◄──► 색 고르기
 *         ├─ 특수 아이템 ─┬─ 바람개비 ──► 여덟 색 ──► 구매 확인
 *         │               └─ 모자 · 부적 ──► 구매 확인
 *         ├─ 이름 꾸미기 ──► 이름 색 · 칭호 (NameStyleGui)
 *         └─ 기타 (씨앗) ──► 진열 ──► 수량
 * </pre>
 *
 * <p>모든 화면이 세 줄이다. 줄 수가 같아야 창을 새로 열지 않고 넘어가서 커서가 안 튄다.
 */
public final class BuyGui {

    private static final int SLOT_BACK = 22;

    /** 한 줄짜리 진열은 가운데 줄(1번 줄)에 깐다. 두 줄이면 0·1번 줄을 쓴다. */
    private static final int ITEM_ROW = 1;

    /**
     * 사람마다, 색 블록 종류마다 마지막으로 고른 색. 나갔다 들어와도 그 색으로 열린다.
     *
     * <p>서버가 꺼지면 날아가는데 상관없다 — 다시 고르면 되는 편의 기능이라 DB 에 둘
     * 이유가 없다.
     */
    private static final Map<UUID, Map<ColorCollection<Item>, DyeColor>> CHOSEN_COLORS = new HashMap<>();

    /**
     * 16색을 늘어놓는 순서. 바닐라 창작 인벤토리 순서라 무채색 → 갈색 → 무지개로 이어진다.
     * {@link DyeColor} 선언 순서(하양·주황·자홍…)는 색이 뒤죽박죽이다.
     */
    private static final List<DyeColor> COLOR_ORDER = ShopCatalog.COLOR_ORDER;

    /** 한 줄에 아홉 칸이라 아홉·일곱으로 나눈다. 일곱은 가운데 정렬이 딱 맞는다. */
    private static final List<List<DyeColor>> COLOR_ROWS = List.of(
            COLOR_ORDER.subList(0, 9),
            COLOR_ORDER.subList(9, COLOR_ORDER.size())
    );

    private BuyGui() {
    }

    // =========================
    // 1단계 — 카테고리
    // =========================

    static final class Categories implements GuiPage {

        private static final int SLOT_BUILDING = 10;
        private static final int SLOT_SPECIAL = 12;
        private static final int SLOT_NAME = 14;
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

            // 카테고리 칸에는 설명을 달지 않는다 — 이름과 아이콘이면 충분하다(사용자 판단).
            // 설명은 물건 칸에만: 아이템 자신의 설명과 가격.
            gui.set(SLOT_BUILDING, GuiItems.of(Items.BRICKS,
                    GuiItems.text("건축자재", ChatFormatting.GOLD)));

            gui.set(SLOT_SPECIAL, GuiItems.icon(ModItems.PINWHEEL_RAINBOW,
                    GuiItems.text("특수 아이템", ChatFormatting.LIGHT_PURPLE)));

            gui.set(SLOT_NAME, GuiItems.of(Items.NAME_TAG,
                    GuiItems.text("이름 꾸미기", ChatFormatting.AQUA)));

            gui.set(SLOT_MISC, GuiItems.of(Items.WHEAT_SEEDS,
                    GuiItems.text("기타 (씨앗 · 오늘의 음식)", ChatFormatting.GREEN)));

            gui.set(SLOT_BACK, backButton());
        }

        @Override
        public void onClick(ServerPlayer player, ChestGui gui, int slot, boolean rightClick) {

            switch (slot) {
                case SLOT_BUILDING -> gui.setPage(new Building(shop));
                case SLOT_SPECIAL -> gui.setPage(new Special(shop));
                case SLOT_NAME -> gui.setPage(new NameStyleGui.Main(shop.nameStyles(), this));
                case SLOT_MISC -> gui.setPage(new Shelf(shop, "기타", List.of(ShopCatalog.SEEDS, List.of(DailyFood.today())), this));
                case SLOT_BACK -> gui.setPage(new ShopGui(shop));
                default -> {
                }
            }
        }
    }

    // =========================
    // 2단계 — 건축자재 카테고리
    // =========================

    /** 여섯 칸을 세 개씩 두 줄로. 여섯은 한 줄에 놓으면 가운데가 반 칸 어긋난다. */
    private static final class Building implements GuiPage {

        private static final int SLOT_BASIC = 2;
        private static final int SLOT_WOOD = 4;
        private static final int SLOT_COLOR = 6;
        private static final int SLOT_COPPER = 11;
        private static final int SLOT_LIGHTING = 13;
        private static final int SLOT_SPECIAL = 15;

        private final ShopManager shop;

        private Building(ShopManager shop) {
            this.shop = shop;
        }

        @Override
        public Component title() {
            return Component.literal("건축자재 구매");
        }

        @Override
        public void build(ServerPlayer player, ChestGui gui) {

            gui.set(SLOT_BASIC, category(Items.BRICKS, "기본 자재"));
            gui.set(SLOT_WOOD, category(Items.OAK_LOG, "목재"));
            gui.set(SLOT_COLOR, category(Items.WOOL.pick(DyeColor.ORANGE), "색 블록"));
            gui.set(SLOT_COPPER, category(ShopCatalog.COPPER.getFirst(), "구리"));
            gui.set(SLOT_LIGHTING, category(Items.LANTERN, "조명·장식"));
            gui.set(SLOT_SPECIAL, category(Items.AMETHYST_BLOCK, "특수 블록"));

            gui.set(SLOT_BACK, backButton());
        }

        private static ItemStack category(Item icon, String name) {
            return GuiItems.of(icon, GuiItems.text(name, ChatFormatting.GOLD));
        }

        @Override
        public void onClick(ServerPlayer player, ChestGui gui, int slot, boolean rightClick) {

            switch (slot) {
                case SLOT_BASIC -> gui.setPage(new Shelf(shop, "기본 자재",
                        List.of(ShopCatalog.BASIC_MATERIALS), this));
                case SLOT_WOOD -> gui.setPage(new Shelf(shop, "목재", ShopCatalog.WOOD_ROWS, this));
                case SLOT_COLOR -> gui.setPage(new ColorKinds(shop, this));
                case SLOT_COPPER -> gui.setPage(new Shelf(shop, "구리",
                        List.of(ShopCatalog.COPPER), this));
                case SLOT_LIGHTING -> gui.setPage(new Shelf(shop, "조명·장식",
                        List.of(ShopCatalog.LIGHTING), this));
                case SLOT_SPECIAL -> gui.setPage(new Shelf(shop, "특수 블록",
                        List.of(ShopCatalog.SPECIAL_BLOCKS), this));
                case SLOT_BACK -> gui.setPage(new Categories(shop));
                default -> {
                }
            }
        }
    }

    // =========================
    // 3단계 — 진열 (씨앗·건축자재 공용)
    // =========================

    /** 좌클릭 1개, 우클릭 수량 선택. 한 줄이면 가운데 줄, 두 줄이면 위 두 줄에 깐다. */
    private static final class Shelf implements GuiPage {

        private final ShopManager shop;
        private final String name;
        private final List<List<Item>> rows;
        private final GuiPage back;

        private Shelf(ShopManager shop, String name, List<List<Item>> rows, GuiPage back) {
            this.shop = shop;
            this.name = name;
            this.rows = rows;
            this.back = back;
        }

        @Override
        public Component title() {
            return Component.literal(name + " 구매");
        }

        @Override
        public void build(ServerPlayer player, ChestGui gui) {

            long coins = shop.coins(player);

            shelf(rows).forEach((slot, item) -> gui.set(slot, card(shop, item, coins)));

            gui.set(SLOT_BACK, backButton());
        }

        @Override
        public void onClick(ServerPlayer player, ChestGui gui, int slot, boolean rightClick) {

            if (slot == SLOT_BACK) {
                gui.setPage(back);
                return;
            }

            Item item = shelf(rows).get(slot);

            if (item != null) {
                buyOrAsk(player, gui, shop, item, rightClick, this);
            }
        }
    }

    // =========================
    // 3단계 — 색 블록
    //
    // 다섯 종류 × 16색 = 80칸이라 한 화면에 못 깐다. 종류를 고르면 "지금 색" 하나만
    // 보여주는 구매 화면이 뜨고, 색은 옆 버튼으로 바꾼다. 같은 색을 여러 번 사는 게
    // 보통이라, 매번 16색 중에서 찾게 하지 않으려고 이렇게 나눴다(사용자 지정 구조).
    // =========================

    /** 종류 다섯. 아이콘은 그 종류에서 마지막으로 고른 색이다. */
    private static final class ColorKinds implements GuiPage {

        private final ShopManager shop;
        private final GuiPage back;

        private ColorKinds(ShopManager shop, GuiPage back) {
            this.shop = shop;
            this.back = back;
        }

        @Override
        public Component title() {
            return Component.literal("색 블록 구매");
        }

        @Override
        public void build(ServerPlayer player, ChestGui gui) {

            long coins = shop.coins(player);

            shelf(List.of(ShopCatalog.COLOR_BLOCKS)).forEach((slot, kind) -> {

                Item item = kind.pick(chosenColor(player, kind));

                gui.set(slot, GuiItems.of(item,
                        ShopCatalog.buyName(item).copy().withStyle(ChatFormatting.WHITE),
                        List.of(
                                GuiItems.blank(),
                                priceLine("구매 가격: ", shop.buyPrice(item), coins),
                                GuiItems.blank(),
                                GuiItems.text("클릭 ", ChatFormatting.GREEN)
                                        .copy().append(GuiItems.gray("- 16색 중에서 사기"))
                        )));
            });

            gui.set(SLOT_BACK, backButton());
        }

        @Override
        public void onClick(ServerPlayer player, ChestGui gui, int slot, boolean rightClick) {

            if (slot == SLOT_BACK) {
                gui.setPage(back);
                return;
            }

            ColorCollection<Item> kind = shelf(List.of(ShopCatalog.COLOR_BLOCKS)).get(slot);

            if (kind != null) {
                gui.setPage(new ColorShelf(shop, kind, this));
            }
        }
    }

    /** 한 종류의 구매 화면 — 지금 고른 색 하나 + 색 고르기 버튼. */
    private static final class ColorShelf implements GuiPage {

        private static final int SLOT_ITEM = 11;
        private static final int SLOT_PICK = 15;

        private final ShopManager shop;
        private final ColorCollection<Item> kind;
        private final GuiPage back;

        private ColorShelf(ShopManager shop, ColorCollection<Item> kind, GuiPage back) {
            this.shop = shop;
            this.kind = kind;
            this.back = back;
        }

        @Override
        public Component title() {
            return Component.literal("색 블록 구매");
        }

        @Override
        public void build(ServerPlayer player, ChestGui gui) {

            DyeColor color = chosenColor(player, kind);

            gui.set(SLOT_ITEM, card(shop, kind.pick(color), shop.coins(player)));

            // 염료 아이콘이 지금 색을 보여준다 — 이름을 안 읽어도 무슨 색인지 보이게
            gui.set(SLOT_PICK, GuiItems.of(Items.DYE.pick(color),
                    GuiItems.text("색 고르기", ChatFormatting.AQUA),
                    List.of(
                            GuiItems.blank(),
                            GuiItems.gray("지금: ").copy()
                                    .append(colorName(color).copy().withStyle(ChatFormatting.WHITE)),
                            GuiItems.blank(),
                            GuiItems.text("클릭 ", ChatFormatting.GREEN)
                                    .copy().append(GuiItems.gray("- 16색 중에서 고르기"))
                    )));

            gui.set(SLOT_BACK, backButton());
        }

        @Override
        public void onClick(ServerPlayer player, ChestGui gui, int slot, boolean rightClick) {

            switch (slot) {
                case SLOT_ITEM -> buyOrAsk(player, gui, shop,
                        kind.pick(chosenColor(player, kind)), rightClick, this);
                case SLOT_PICK -> gui.setPage(new ColorPicker(shop, kind, this));
                case SLOT_BACK -> gui.setPage(back);
                default -> {
                }
            }
        }
    }

    /** 16색. 고르면 기억해두고 구매 화면으로 돌아간다. */
    private static final class ColorPicker implements GuiPage {

        private final ShopManager shop;
        private final ColorCollection<Item> kind;
        private final GuiPage back;

        private ColorPicker(ShopManager shop, ColorCollection<Item> kind, GuiPage back) {
            this.shop = shop;
            this.kind = kind;
            this.back = back;
        }

        @Override
        public Component title() {
            return Component.literal("색 고르기");
        }

        @Override
        public void build(ServerPlayer player, ChestGui gui) {

            DyeColor current = chosenColor(player, kind);
            long coins = shop.coins(player);

            shelf(COLOR_ROWS).forEach((slot, color) -> {

                Item item = kind.pick(color);
                boolean selected = color == current;

                ItemStack icon = GuiItems.of(item,
                        ShopCatalog.buyName(item).copy()
                                .withStyle(selected ? ChatFormatting.GOLD : ChatFormatting.WHITE),
                        List.of(
                                GuiItems.blank(),
                                priceLine("구매 가격: ", shop.buyPrice(item), coins),
                                GuiItems.blank(),
                                selected
                                        ? GuiItems.text("선택됨", ChatFormatting.GREEN)
                                        : GuiItems.gray("누르면 이 색으로 바꿉니다")
                        ));

                // 지금 색만 반짝이게 — 발자국 부적 설정 창과 같은 표시
                if (selected) {
                    icon.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
                }

                gui.set(slot, icon);
            });

            gui.set(SLOT_BACK, backButton());
        }

        @Override
        public void onClick(ServerPlayer player, ChestGui gui, int slot, boolean rightClick) {

            if (slot == SLOT_BACK) {
                gui.setPage(back);
                return;
            }

            DyeColor color = shelf(COLOR_ROWS).get(slot);

            if (color == null) {
                return;
            }

            CHOSEN_COLORS.computeIfAbsent(player.getUUID(), uuid -> new HashMap<>()).put(kind, color);
            gui.setPage(back);
        }
    }

    // =========================
    // 2단계 — 특수 아이템
    // =========================

    /**
     * 코인으로만 살 수 있는 모드 전용 물건 — 바람개비, 프로펠러 모자, 발자국 부적.
     *
     * <p>가운데 줄에 묶음(바람개비)이 먼저, 낱개가 뒤에 놓인다. 묶음은 누르면 펼쳐진다 —
     * 색만 다른 여덟 개가 한 화면을 차지하면 다른 물건이 묻혔다.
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
            return Component.literal("특수 아이템 구매");
        }

        @Override
        public void build(ServerPlayer player, ChestGui gui) {

            long coins = shop.coins(player);

            entries().forEach((slot, entry) -> gui.set(slot, switch (entry) {
                case ShopCatalog.SpecialGroup group -> groupCard(player, group);
                case Item item when stackable(item) -> card(shop, item, coins);
                case Item item -> specialCard(shop, player, item, coins);
                default -> ItemStack.EMPTY;
            }));

            gui.set(SLOT_BACK, backButton());
        }

        /** 윗줄: 묶음 → 낱개 코스메틱. 아랫줄: 쓰면 없어지는 것(망치·지팡이). */
        private static Map<Integer, Object> entries() {

            List<Object> cosmetics = new ArrayList<>(ShopCatalog.SPECIAL_GROUPS);
            cosmetics.addAll(ShopCatalog.SPECIAL_SINGLES);

            return shelf(List.of(cosmetics, new ArrayList<Object>(ShopCatalog.SPECIAL_CONSUMABLES)));
        }

        /**
         * 묶음 한 칸 — 얼마인지, 몇 개 모았는지만. 카테고리 칸이라 설명은 안 단다
         * (물건 설명은 펼친 화면의 각 칸에 있다).
         */
        private ItemStack groupCard(ServerPlayer player, ShopCatalog.SpecialGroup group) {

            List<Item> items = group.items();

            long cheapest = items.stream().mapToLong(shop::buyPrice).min().orElse(0);
            long dearest = items.stream().mapToLong(shop::buyPrice).max().orElse(0);
            long owned = items.stream().filter(item -> shop.held(player, item) > 0).count();

            return GuiItems.of(group.icon(), GuiItems.text(group.name(), ChatFormatting.GOLD), List.of(
                    GuiItems.blank(),
                    GuiItems.text("가격: ", ChatFormatting.YELLOW).copy()
                            .append(Component.literal((cheapest == dearest ? cheapest + "" : cheapest + " ~ " + dearest)
                                    + " 잎").withStyle(ChatFormatting.WHITE)),
                    GuiItems.gray("모은 것: ").copy()
                            .append(Component.literal(owned + " / " + items.size())
                                    .withStyle(owned == items.size() ? ChatFormatting.GREEN : ChatFormatting.WHITE))));
        }

        @Override
        public void onClick(ServerPlayer player, ChestGui gui, int slot, boolean rightClick) {

            if (slot == SLOT_BACK) {
                gui.setPage(new Categories(shop));
                return;
            }

            switch (entries().get(slot)) {
                case ShopCatalog.SpecialGroup group -> gui.setPage(new SpecialGroupPage(shop, group, this));
                case Item item when stackable(item) -> buyOrAsk(player, gui, shop, item, rightClick, this);
                case Item item -> gui.setPage(new Confirm(shop, item, this));
                case null, default -> {
                }
            }
        }

        /**
         * 겹쳐지는 소모품(강화 망치)은 여러 개씩 사므로 수량 선택을 쓴다. 한 개씩만 갖는
         * 코스메틱은 비싸고 되돌릴 수 없어서 구매 확인을 거친다.
         */
        private static boolean stackable(Item item) {
            return item.getDefaultMaxStackSize() > 1;
        }
    }

    /** 묶음을 펼친 화면 — 바람개비 여덟 색. */
    private static final class SpecialGroupPage implements GuiPage {

        private final ShopManager shop;
        private final ShopCatalog.SpecialGroup group;
        private final GuiPage back;

        private SpecialGroupPage(ShopManager shop, ShopCatalog.SpecialGroup group, GuiPage back) {
            this.shop = shop;
            this.group = group;
            this.back = back;
        }

        @Override
        public Component title() {
            return Component.literal(group.name() + " 구매");
        }

        @Override
        public void build(ServerPlayer player, ChestGui gui) {

            long coins = shop.coins(player);

            shelf(List.of(group.items()))
                    .forEach((slot, item) -> gui.set(slot, specialCard(shop, player, item, coins)));

            gui.set(SLOT_BACK, backButton());
        }

        @Override
        public void onClick(ServerPlayer player, ChestGui gui, int slot, boolean rightClick) {

            if (slot == SLOT_BACK) {
                gui.setPage(back);
                return;
            }

            Item item = shelf(List.of(group.items())).get(slot);

            if (item != null) {
                gui.setPage(new Confirm(shop, item, this));
            }
        }
    }

    /** 특수 아이템 한 칸 — 아이템 자신의 설명 + 가격 + 보유 여부. */
    private static ItemStack specialCard(ShopManager shop, ServerPlayer player, Item item, long coins) {

        // 설명은 아이템 자신의 것을 쓴다 — 바람개비·모자·부적이 다 다르다
        List<Component> lore = new ArrayList<>(description(item));

        lore.add(GuiItems.blank());
        lore.add(priceLine("구매 가격: ", shop.buyPrice(item), coins));

        // 모으는 물건이라 뭘 이미 가졌는지 보여준다
        if (shop.held(player, item) > 0) {
            lore.add(GuiItems.text("보유 중", ChatFormatting.GREEN));
        }

        lore.add(GuiItems.blank());
        lore.add(GuiItems.text("클릭 ", ChatFormatting.GREEN)
                .copy().append(GuiItems.gray("- 구매")));

        // 이름 색을 덮어쓰지 않는다 — 바람개비·모자는 이름 자체가 제 색이다
        return GuiItems.of(item, ShopCatalog.buyName(item), lore);
    }

    /** 비싼 물건 구매 확인. 강화석 가공 확인과 같은 배치 — 확정 11 / 정보 13 / 취소 15. */
    private static final class Confirm implements GuiPage {

        private static final int SLOT_CONFIRM = 11;
        private static final int SLOT_INFO = 13;
        private static final int SLOT_CANCEL = 15;

        private final ShopManager shop;
        private final Item item;
        private final GuiPage back;

        private Confirm(ShopManager shop, Item item, GuiPage back) {
            this.shop = shop;
            this.item = item;
            this.back = back;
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
            info.add(priceLine("가격: ", price, coins));
            info.add(GuiItems.gray("보유 잎: ")
                    .copy().append(Component.literal(coins + " 잎")
                            .withStyle(affordable ? ChatFormatting.WHITE : ChatFormatting.RED)));

            // 사기 전에 결과를 보여준다. 모자라면 얼마나 모자란지까지.
            info.add(affordable
                    ? GuiItems.gray("구매 후: ").copy()
                            .append(Component.literal((coins - price) + " 잎").withStyle(ChatFormatting.WHITE))
                    : GuiItems.text((price - coins) + " 잎이 부족합니다", ChatFormatting.RED));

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
                    gui.setPage(back);
                }
                case SLOT_CANCEL -> gui.setPage(back);
                default -> {
                }
            }
        }
    }

    // =========================
    // 4단계 — 수량 선택
    // =========================

    /**
     * 사고 나서도 이 화면에 머문다. 건축자재는 수십 묶음씩 사는데, 살 때마다 진열로
     * 돌아가면 "우클릭 → 64개"를 매번 다시 해야 한다. 보유 코인을 같이 보여줘서
     * 누를 때마다 줄어드는 게 보인다.
     */
    private static final class Quantity implements GuiPage {

        private static final int SLOT_INFO = 4;

        private record Option(int slot, int amount, Item icon) {
        }

        /** 256 은 64 네 묶음 — 큰 건축용이다. */
        private static final List<Option> OPTIONS = List.of(
                new Option(10, 16, Items.IRON_BLOCK),
                new Option(12, 32, Items.GOLD_BLOCK),
                new Option(14, 64, Items.DIAMOND_BLOCK),
                new Option(16, 256, Items.NETHERITE_BLOCK)
        );

        private final ShopManager shop;
        private final Item item;
        private final GuiPage back;

        private Quantity(ShopManager shop, Item item, GuiPage back) {
            this.shop = shop;
            this.item = item;
            this.back = back;
        }

        @Override
        public Component title() {
            return Component.empty().append(ShopCatalog.buyName(item)).append(" 몇 개 사시겠습니까?");
        }

        @Override
        public void build(ServerPlayer player, ChestGui gui) {

            long price = shop.buyPrice(item);
            long coins = shop.coins(player);

            gui.set(SLOT_INFO, GuiItems.of(item,
                    ShopCatalog.buyName(item).copy().withStyle(ChatFormatting.WHITE),
                    List.of(
                            priceLine("개당 가격: ", price, coins),
                            GuiItems.gray("보유 잎: ").copy()
                                    .append(Component.literal(coins + " 잎")
                                            .withStyle(ChatFormatting.WHITE))
                    )));

            // 합계마다 살 수 있는지 색이 갈린다 — 16개는 초록인데 256개는 빨강일 수 있다
            for (Option option : OPTIONS) {
                gui.set(option.slot(), GuiItems.of(option.icon(),
                        GuiItems.text(option.amount() + "개 구매", ChatFormatting.YELLOW),
                        List.of(priceLine("합계: ", price * option.amount(), coins))));
            }

            gui.set(SLOT_BACK, backButton());
        }

        @Override
        public void onClick(ServerPlayer player, ChestGui gui, int slot, boolean rightClick) {

            if (slot == SLOT_BACK) {
                gui.setPage(back);
                return;
            }

            for (Option option : OPTIONS) {
                if (option.slot() == slot) {
                    buy(player, shop, item, option.amount());
                    gui.refresh();
                    return;
                }
            }
        }
    }

    // =========================
    // 공통
    // =========================

    /**
     * 줄 목록을 칸 번호에 맞춰 깐다. 줄마다 가운데 정렬.
     *
     * <p>한 줄이면 가운데 줄에, 두 줄이면 위 두 줄에 놓는다 — 마지막 줄에는 뒤로가기가 있다.
     */
    private static <T> Map<Integer, T> shelf(List<? extends List<? extends T>> rows) {

        Map<Integer, T> slots = new LinkedHashMap<>();
        int firstRow = rows.size() == 1 ? ITEM_ROW : 0;

        for (int row = 0; row < rows.size(); row++) {

            List<? extends T> items = rows.get(row);
            int[] positions = ChestGui.centeredSlots(items.size(), firstRow + row);

            for (int i = 0; i < positions.length; i++) {
                slots.put(positions[i], items.get(i));
            }
        }

        return slots;
    }

    /**
     * 진열 한 칸 — 이름, 가격, 좌클릭 1개 / 우클릭 수량.
     *
     * <p>아이템에 자기 설명이 있으면(강화 망치 등 모드 아이템) 맨 위에 붙인다. 바닐라 블록은
     * 설명이 없어서 그대로다. 이름 색도 모드 아이템은 제 색을 쓴다.
     */
    private static ItemStack card(ShopManager shop, Item item, long coins) {

        List<Component> lore = new ArrayList<>(description(item));
        boolean described = !lore.isEmpty();

        lore.add(GuiItems.blank());
        lore.add(priceLine("구매 가격: ", shop.buyPrice(item), coins));
        lore.add(GuiItems.blank());
        lore.add(GuiItems.text("좌클릭 ", ChatFormatting.GREEN)
                .copy().append(GuiItems.gray("- 1개 구매")));
        lore.add(GuiItems.text("우클릭 ", ChatFormatting.AQUA)
                .copy().append(GuiItems.gray("- 수량 선택")));

        Component name = described
                ? ShopCatalog.buyName(item)
                : ShopCatalog.buyName(item).copy().withStyle(ChatFormatting.WHITE);

        return GuiItems.of(item, name, lore);
    }

    /** 좌클릭이면 하나 사고 그 자리에서 갱신, 우클릭이면 수량 화면으로. */
    private static void buyOrAsk(ServerPlayer player, ChestGui gui, ShopManager shop,
                                 Item item, boolean rightClick, GuiPage current) {

        if (rightClick) {
            gui.setPage(new Quantity(shop, item, current));
            return;
        }

        // 화면을 다시 열지 않고 내용만 갱신한다
        buy(player, shop, item, 1);
        gui.refresh();
    }

    /**
     * "구매 가격: N 코인". 값은 지금 코인으로 살 수 있으면 초록, 모자라면 빨강 —
     * 설명을 끝까지 안 읽어도 살 수 있는 것만 눈에 들어오게(2026-09-24 사용자 요청).
     */
    private static Component priceLine(String label, long price, long coins) {
        return GuiItems.text(label, ChatFormatting.YELLOW).copy()
                .append(Component.literal(price + " 잎")
                        .withStyle(coins >= price ? ChatFormatting.GREEN : ChatFormatting.RED));
    }

    private static ItemStack backButton() {
        return GuiItems.of(Items.ARROW, GuiItems.gray("뒤로가기"));
    }

    private static DyeColor chosenColor(ServerPlayer player, ColorCollection<Item> kind) {

        Map<ColorCollection<Item>, DyeColor> chosen = CHOSEN_COLORS.get(player.getUUID());

        return chosen == null ? DyeColor.WHITE : chosen.getOrDefault(kind, DyeColor.WHITE);
    }

    /** 색 이름. 바닐라 번역 키라 클라이언트 언어로 보인다("빨간색", "Red"). */
    private static Component colorName(DyeColor color) {
        return Component.translatable("color.minecraft." + color.getName());
    }

    /** 아이템에 붙어 있는 설명(lore). 모드 아이템은 등록할 때 설명을 달아뒀다. */
    private static List<Component> description(Item item) {

        ItemLore lore = item.components().get(DataComponents.LORE);

        return lore == null ? List.of() : lore.lines();
    }

    /** 사고 안내한다. 전용 상점 창({@link ShopWindow})도 같은 것을 쓴다. */
    static void buy(ServerPlayer player, ShopManager shop, Item item, int amount) {

        // 튜토리얼 무대에선 잎을 되돌려서 해금(배낭 · 발자국)은 못 산다
        if (ShopManager.unlockItem(item) && kr.servermod.tutorial.TutorialRun.inStage(player)) {
            player.sendSystemMessage(GuiItems.text("튜토리얼에서는 살 수 없습니다.", ChatFormatting.RED));
            Sounds.deny(player);
            return;
        }

        // 발자국 · 배낭은 사람에게 하나 — 잎이 모자란 것과 구별해 알려 준다
        if (ShopManager.unlockItem(item) && ShopManager.owns(player, item)) {
            player.sendSystemMessage(GuiItems.text(item == ModItems.BACKPACK ? "이미 배낭이 있습니다." : "이미 발자국이 있습니다.",
                    ChatFormatting.RED));
            Sounds.deny(player);
            return;
        }

        // 오늘의 음식 — 오늘 것만, 한 사람 하루 32개(11-03)
        int left = shop.dailyLeft(player, item);
        if (left >= 0 && amount > left) {
            player.sendSystemMessage(GuiItems.text(item != DailyFood.today() ? "오늘은 팔지 않는 음식입니다."
                    : "오늘의 음식은 하루 " + ShopCatalog.DAILY_FOOD_LIMIT + "개까지입니다. (오늘 " + left + "개 남음)",
                    ChatFormatting.RED));
            Sounds.deny(player);
            return;
        }

        long cost = shop.buy(player, item, amount);

        if (cost < 0) {
            player.sendSystemMessage(GuiItems.text("잎이 부족합니다.", ChatFormatting.RED));
            Sounds.deny(player);
            return;
        }

        // 한 개에 1만이 넘는 것(코스메틱·망치)은 큰 구매라 소리도 크게
        if (cost / amount >= 10_000) {
            Sounds.bigBuy(player);
        } else {
            Sounds.buy(player);
        }

        // 초록은 바탕에만 깐다. 이름에 제 색이 있으면(바람개비) 그 색이 이긴다.
        player.sendSystemMessage(Component.empty().withStyle(ChatFormatting.GREEN)
                .append(ShopCatalog.buyName(item))
                .append(Component.literal(" " + amount + "개를 구매했습니다. "))
                .append(Component.literal("-" + cost + " 잎")
                        .withStyle(ChatFormatting.YELLOW)));
    }
}
