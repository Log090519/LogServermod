package kr.servermod.name;

import kr.servermod.gui.ChestGui;
import kr.servermod.gui.GuiItems;
import kr.servermod.gui.GuiPage;
import kr.servermod.gui.Sounds;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 이름 꾸미기 창. 상점 "구매 → 이름 꾸미기" 또는 {@code /칭호} 로 연다.
 *
 * <pre>
 *   이름 꾸미기 ─┬─ 이름 색 ──► 기본 + 14색 + 무지개 ──► (안 가진 색) 구매 확인
 *               └─ 칭호   ──► 없음 + 구매 칭호 / 업적 칭호 ──► (안 가진 칭호) 구매 확인
 * </pre>
 *
 * <p>사는 창과 바꿔 끼는 창이 같다. 가진 건 누르면 바로 바뀌고, 안 가진 건 누르면 구매
 * 확인으로 간다. 칸마다 "이렇게 보입니다" 미리보기가 붙는다 — 사기 전에 제 이름에
 * 입혀 보는 게 제일 중요하다.
 *
 * <p>상점의 다른 화면처럼 전부 세 줄이라 넘어갈 때 커서가 튀지 않는다.
 */
public final class NameStyleGui {

    private static final int SLOT_BACK = 22;

    private NameStyleGui() {
    }

    // =========================
    // 첫 화면
    // =========================

    public static final class Main implements GuiPage {

        private static final int SLOT_COLOR = 11;
        private static final int SLOT_PREVIEW = 13;
        private static final int SLOT_TITLE = 15;

        private final NameStyleManager styles;

        /** 상점에서 왔으면 상점 화면, 명령어로 열었으면 null(닫기 버튼). */
        private final GuiPage back;

        public Main(NameStyleManager styles, GuiPage back) {
            this.styles = styles;
            this.back = back;
        }

        @Override
        public Component title() {
            return Component.literal("이름 꾸미기");
        }

        @Override
        public void build(ServerPlayer player, ChestGui gui) {

            NameColor color = styles.color(player);
            Title title = styles.title(player);

            gui.set(SLOT_COLOR, GuiItems.of(color == null ? Items.DYE.pick(DyeColor.WHITE) : color.icon(),
                    GuiItems.text("이름 색", ChatFormatting.AQUA), List.of(
                            GuiItems.blank(),
                            GuiItems.gray("지금: ").copy().append(colorLabel(color)),
                            GuiItems.gray("모은 색: ").copy().append(Component.literal(
                                    styles.ownedColors(player) + " / " + NameColor.values().length)
                                    .withStyle(ChatFormatting.WHITE)))));

            gui.set(SLOT_PREVIEW, GuiItems.of(Items.NAME_TAG, styles.currentName(player), List.of(
                    GuiItems.gray("채팅 · 머리 위 · 탭 목록에 이렇게 보입니다"))));

            gui.set(SLOT_TITLE, GuiItems.of(title == null ? Items.PAPER : title.icon(),
                    GuiItems.text("칭호", ChatFormatting.GOLD), List.of(
                            GuiItems.blank(),
                            GuiItems.gray("지금: ").copy().append(title == null
                                    ? Component.literal("없음").withStyle(ChatFormatting.WHITE)
                                    : title.tag()),
                            GuiItems.gray("모은 칭호: ").copy().append(Component.literal(
                                    String.valueOf(styles.ownedTitles(player))).withStyle(ChatFormatting.WHITE)))));

            gui.set(SLOT_BACK, back == null
                    ? GuiItems.of(Items.BARRIER, GuiItems.text("닫기", ChatFormatting.RED))
                    : backButton());
        }

        @Override
        public void onClick(ServerPlayer player, ChestGui gui, int slot, boolean rightClick) {

            switch (slot) {
                case SLOT_COLOR -> gui.setPage(new Colors(styles, this));
                case SLOT_TITLE -> gui.setPage(new Titles(styles, this));
                case SLOT_BACK -> {
                    if (back == null) {
                        player.closeContainer();
                    } else {
                        gui.setPage(back);
                    }
                }
                default -> {
                }
            }
        }
    }

    // =========================
    // 이름 색
    // =========================

    /** 기본 + 상점 15가지 + 시즌패스 2가지 = 18칸이라 아홉·아홉 두 줄. 색을 더 늘리면 줄이 넘친다. */
    private static final class Colors implements GuiPage {

        private final NameStyleManager styles;
        private final GuiPage back;

        private Colors(NameStyleManager styles, GuiPage back) {
            this.styles = styles;
            this.back = back;
        }

        @Override
        public Component title() {
            return Component.literal("이름 색");
        }

        /** null 은 "기본". */
        private static Map<Integer, NameColor> slots() {

            List<NameColor> all = new ArrayList<>();
            all.add(null);
            all.addAll(Arrays.asList(NameColor.values()));

            return layout(List.of(all.subList(0, 9), all.subList(9, all.size())));
        }

        @Override
        public void build(ServerPlayer player, ChestGui gui) {

            NameColor current = styles.color(player);
            Title title = styles.title(player);
            long coins = styles.coins(player);
            String name = player.getName().getString();

            slots().forEach((slot, color) -> {

                boolean selected = color == current;
                boolean owned = color == null || styles.owns(player, color);

                List<Component> lore = new ArrayList<>();
                lore.add(GuiItems.blank());
                lore.add(GuiItems.gray("미리보기: ").copy()
                        .append(white(NameStyleManager.compose(name, color, title))));
                lore.add(GuiItems.blank());

                if (selected) {
                    lore.add(GuiItems.text("사용 중", ChatFormatting.GREEN));
                } else if (owned) {
                    lore.add(GuiItems.text("클릭 ", ChatFormatting.GREEN)
                            .copy().append(GuiItems.gray("- 이 색으로")));
                } else if (color.passOnly()) {
                    lore.add(GuiItems.text("시즌패스 보상", ChatFormatting.GOLD));
                    lore.add(GuiItems.gray("시즌패스 유료 줄에서 받습니다"));
                } else {
                    lore.add(priceLine(NameStyleManager.price(color), coins));
                    lore.add(GuiItems.text("클릭 ", ChatFormatting.GREEN)
                            .copy().append(GuiItems.gray("- 구매")));
                }

                ItemStack icon = GuiItems.of(color == null ? Items.DYE.pick(DyeColor.WHITE) : color.icon(),
                        colorLabel(color), lore);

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

            Map<Integer, NameColor> slots = slots();

            if (!slots.containsKey(slot)) {
                return;
            }

            NameColor color = slots.get(slot);

            if (color == styles.color(player)) {
                return;
            }

            if (color != null && !styles.owns(player, color)) {
                if (!color.passOnly()) {
                    gui.setPage(new Confirm(styles, new ColorProduct(color), this));
                }
                return;
            }

            wear(player, styles, color);
            gui.refresh();
        }
    }

    // =========================
    // 칭호
    // =========================

    /**
     * 윗줄은 "없음" + 살 수 있는 칭호, 둘째 줄은 시즌 보상(시즌패스 · 트리 기부), 셋째 줄 왼쪽은 업적 칭호.
     * 운영자만 주는 칭호는 가진 사람에게만 셋째 줄 오른쪽 끝에 나온다 — 못 얻는 걸 늘어놓으면 목록만 길어진다.
     */
    private static final class Titles implements GuiPage {

        private final NameStyleManager styles;
        private final GuiPage back;

        private Titles(NameStyleManager styles, GuiPage back) {
            this.styles = styles;
            this.back = back;
        }

        @Override
        public Component title() {
            return Component.literal("칭호");
        }

        /** 넷째 줄은 대결장 칭호(10-14). */
        @Override
        public int rows() {
            return 4;
        }

        /** null 은 "칭호 없음". */
        private Map<Integer, Title> slots(ServerPlayer player) {

            List<Title> top = new ArrayList<>();
            top.add(null);
            top.addAll(TitleCatalog.SHOP);

            // 둘째 줄은 이번 시즌 보상 — 시즌패스 + 트리 기부
            List<Title> season = new ArrayList<>(TitleCatalog.PASS);
            season.addAll(TitleCatalog.EVENT);

            Map<Integer, Title> slots = layout(List.of(top, season));

            // 셋째 줄 왼쪽부터 업적 칭호(넷까지) — 가운데 22 는 뒤로 단추. 10-08 [삼시세퀘]로 넷이 되며 둘째 줄에서 옮겼다
            int left = 18;
            for (Title achievement : TitleCatalog.ACHIEVEMENTS) {
                slots.put(left++, achievement);
            }

            // 이벤트 1등 칭호([산타])는 뒤로 단추 바로 오른쪽부터
            int right = 23;
            for (Title top1 : TitleCatalog.EVENT_TOP) {
                slots.put(right++, top1);
            }

            // 대결장 칭호(10-14)는 넷째 줄 가운데 — PVP 코인으로 대결장 관리인 창에서 산다
            int pvpStart = 27 + (9 - TitleCatalog.PVP.size()) / 2;
            for (int i = 0; i < TitleCatalog.PVP.size(); i++) {
                slots.put(pvpStart + i, TitleCatalog.PVP.get(i));
            }

            // 특별 칭호는 셋째 줄 오른쪽 끝부터 — 뒤로 단추(22)와 안 겹친다
            int corner = 26;
            for (Title special : TitleCatalog.SPECIAL) {
                if (styles.owns(player, special)) {
                    slots.put(corner--, special);
                }
            }

            return slots;
        }

        @Override
        public void build(ServerPlayer player, ChestGui gui) {

            Title current = styles.title(player);
            NameColor color = styles.color(player);
            long coins = styles.coins(player);
            String name = player.getName().getString();

            slots(player).forEach((slot, title) -> {

                boolean selected = title == current;
                boolean owned = title == null || styles.owns(player, title);

                List<Component> lore = new ArrayList<>();
                lore.add(GuiItems.blank());
                lore.add(GuiItems.gray("미리보기: ").copy()
                        .append(white(NameStyleManager.compose(name, color, title))));
                lore.add(GuiItems.blank());

                if (selected) {
                    lore.add(GuiItems.text("사용 중", ChatFormatting.GREEN));
                } else if (owned) {
                    lore.add(GuiItems.text("클릭 ", ChatFormatting.GREEN)
                            .copy().append(GuiItems.gray(title == null ? "- 칭호 떼기" : "- 이 칭호 달기")));
                } else if (title.purchasable()) {
                    lore.add(priceLine(title.price(), coins));
                    lore.add(GuiItems.text("클릭 ", ChatFormatting.GREEN)
                            .copy().append(GuiItems.gray("- 구매")));
                } else {
                    // 업적 · 시즌패스 칭호 — 살 수 없고 얻는 법만 알려준다
                    lore.add(GuiItems.text(TitleCatalog.PASS.contains(title) ? "시즌패스 칭호"
                            : TitleCatalog.EVENT.contains(title) || TitleCatalog.EVENT_TOP.contains(title) ? "이벤트 칭호"
                            : TitleCatalog.PVP.contains(title) ? "대결장 칭호" : "업적 칭호", ChatFormatting.GOLD));
                    lore.add(GuiItems.gray("획득 방법: " + title.hint()));
                }

                ItemStack icon = title == null
                        ? GuiItems.of(Items.PAPER, GuiItems.text("칭호 없음", ChatFormatting.WHITE), lore)
                        : GuiItems.of(title.icon(), title.tag(), lore);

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

            Map<Integer, Title> slots = slots(player);

            if (!slots.containsKey(slot)) {
                return;
            }

            Title title = slots.get(slot);

            if (title == styles.title(player)) {
                return;
            }

            if (title != null && !styles.owns(player, title)) {
                if (title.purchasable()) {
                    gui.setPage(new Confirm(styles, new TitleProduct(title), this));
                }
                return;
            }

            wear(player, styles, title);
            gui.refresh();
        }
    }

    // =========================
    // 바꿔 끼기 · 사기 — 상자 창과 전용 상점 창(shop/ShopWindow)이 같이 쓴다
    // =========================

    /** 가진 색으로 바꾼다(null = 기본). */
    public static void wear(ServerPlayer player, NameStyleManager styles, NameColor color) {
        styles.setColor(player, color);
        Sounds.select(player);
        player.sendSystemMessage(GuiItems.text("이름 색을 바꿨습니다: ", ChatFormatting.GREEN)
                .copy().append(white(styles.currentName(player))));
    }

    /** 가진 칭호로 바꾼다(null = 떼기). */
    public static void wear(ServerPlayer player, NameStyleManager styles, Title title) {
        styles.setTitle(player, title);
        Sounds.select(player);
        player.sendSystemMessage(GuiItems.text(title == null ? "칭호를 뗐습니다: " : "칭호를 바꿨습니다: ",
                ChatFormatting.GREEN).copy().append(white(styles.currentName(player))));
    }

    /** 사고 바로 그 색으로(NameStyleManager.buy). 소리·안내는 구매 확인 화면과 같다. */
    public static void purchase(ServerPlayer player, NameStyleManager styles, NameColor color) {
        purchase(player, styles, new ColorProduct(color));
    }

    public static void purchase(ServerPlayer player, NameStyleManager styles, Title title) {
        purchase(player, styles, new TitleProduct(title));
    }

    // =========================
    // 구매 확인
    // =========================

    /** 색이든 칭호든 확인 화면은 같다. */
    private interface Product {

        Component name();

        Item icon();

        long price();

        /** 사고 나면 이름이 이렇게 된다. */
        Component preview(NameStyleManager styles, ServerPlayer player);

        NameStyleManager.Result buy(NameStyleManager styles, ServerPlayer player);
    }

    private record ColorProduct(NameColor color) implements Product {

        @Override
        public Component name() {
            return Component.literal("이름 색 ").withStyle(ChatFormatting.WHITE)
                    .append(colorLabel(color));
        }

        @Override
        public Item icon() {
            return color.icon();
        }

        @Override
        public long price() {
            return NameStyleManager.price(color);
        }

        @Override
        public Component preview(NameStyleManager styles, ServerPlayer player) {
            return NameStyleManager.compose(player.getName().getString(), color, styles.title(player));
        }

        @Override
        public NameStyleManager.Result buy(NameStyleManager styles, ServerPlayer player) {
            return styles.buy(player, color);
        }
    }

    private record TitleProduct(Title title) implements Product {

        @Override
        public Component name() {
            return Component.literal("칭호 ").withStyle(ChatFormatting.WHITE).append(title.tag());
        }

        @Override
        public Item icon() {
            return title.icon();
        }

        @Override
        public long price() {
            return title.price();
        }

        @Override
        public Component preview(NameStyleManager styles, ServerPlayer player) {
            return NameStyleManager.compose(player.getName().getString(), styles.color(player), title);
        }

        @Override
        public NameStyleManager.Result buy(NameStyleManager styles, ServerPlayer player) {
            return styles.buy(player, title);
        }
    }

    /** 상점 구매 확인과 같은 배치 — 확정 11 / 정보 13 / 취소 15. */
    private static final class Confirm implements GuiPage {

        private static final int SLOT_CONFIRM = 11;
        private static final int SLOT_INFO = 13;
        private static final int SLOT_CANCEL = 15;

        private final NameStyleManager styles;
        private final Product product;
        private final GuiPage back;

        private Confirm(NameStyleManager styles, Product product, GuiPage back) {
            this.styles = styles;
            this.product = product;
            this.back = back;
        }

        @Override
        public Component title() {
            return Component.literal("구매 확인");
        }

        @Override
        public void build(ServerPlayer player, ChestGui gui) {

            long price = product.price();
            long coins = styles.coins(player);
            boolean affordable = coins >= price;

            gui.set(SLOT_INFO, GuiItems.of(product.icon(), product.name(), List.of(
                    GuiItems.blank(),
                    GuiItems.gray("구매 후: ").copy().append(white(product.preview(styles, player))),
                    GuiItems.blank(),
                    priceLine(price, coins),
                    GuiItems.gray("보유 잎: ").copy().append(Component.literal(coins + " 잎")
                            .withStyle(affordable ? ChatFormatting.WHITE : ChatFormatting.RED)),
                    affordable
                            ? GuiItems.gray("구매 후 잎: ").copy().append(Component.literal(
                                    (coins - price) + " 잎").withStyle(ChatFormatting.WHITE))
                            : GuiItems.text((price - coins) + " 잎이 부족합니다", ChatFormatting.RED),
                    GuiItems.blank(),
                    GuiItems.gray("한 번 사면 계속 갖고, 언제든 바꿔 낄 수 있습니다"))));

            gui.set(SLOT_CONFIRM, GuiItems.of(Items.WOOL.pick(DyeColor.LIME),
                    GuiItems.text("구매", ChatFormatting.GREEN)));

            gui.set(SLOT_CANCEL, GuiItems.of(Items.WOOL.pick(DyeColor.RED),
                    GuiItems.text("취소", ChatFormatting.RED)));
        }

        @Override
        public void onClick(ServerPlayer player, ChestGui gui, int slot, boolean rightClick) {

            switch (slot) {
                case SLOT_CONFIRM -> {
                    purchase(player, styles, product);
                    gui.setPage(back);
                }
                case SLOT_CANCEL -> gui.setPage(back);
                default -> {
                }
            }
        }

    }

    private static void purchase(ServerPlayer player, NameStyleManager styles, Product product) {

            NameStyleManager.Result result = product.buy(styles, player);

            if (result == NameStyleManager.Result.SUCCESS) {
                Sounds.bigBuy(player);
            } else {
                Sounds.deny(player);
            }

            switch (result) {

                case SUCCESS -> player.sendSystemMessage(Component.empty().withStyle(ChatFormatting.GREEN)
                        .append(product.name())
                        .append(Component.literal(kr.servermod.Josa.eulReul(product.name().getString()) + " 샀습니다. "))
                        .append(Component.literal("-" + product.price() + " 잎")
                                .withStyle(ChatFormatting.YELLOW))
                        .append(Component.literal("\n지금 이름: ").withStyle(ChatFormatting.GRAY))
                        .append(white(styles.currentName(player))));

                case NOT_ENOUGH_COINS -> player.sendSystemMessage(
                        GuiItems.text("잎이 부족합니다.", ChatFormatting.RED));

                case ALREADY_OWNED -> player.sendSystemMessage(
                        GuiItems.text("이미 가지고 있습니다.", ChatFormatting.YELLOW));

                case FAILED -> player.sendSystemMessage(
                        GuiItems.text("구매하지 못했습니다. 잎은 빠지지 않았습니다.", ChatFormatting.RED));
            }
    }

    // =========================
    // 공통
    // =========================

    /** 색 이름을 그 색으로. 무지개는 글자마다, 기본은 하양. */
    private static Component colorLabel(NameColor color) {
        return color == null
                ? Component.literal("기본").withStyle(ChatFormatting.WHITE)
                : color.paint(color.displayName());
    }

    /**
     * 색을 안 칠한 닉네임이 앞 글자 색(회색 "미리보기:", 초록 안내문)을 물려받지 않게 하양으로 감싼다.
     * 실제 이름에 하양을 박지 않는 이유: 그러면 관전자 회색 같은 바닐라 표시를 덮어쓴다.
     */
    private static Component white(Component name) {
        return Component.empty().withStyle(ChatFormatting.WHITE).append(name);
    }

    /** 줄마다 가운데 정렬. 두 줄이면 0·1번 줄 — 마지막 줄에는 뒤로가기가 있다. */
    private static <T> Map<Integer, T> layout(List<? extends List<? extends T>> rows) {

        Map<Integer, T> slots = new LinkedHashMap<>();
        int firstRow = rows.size() == 1 ? 1 : 0;

        for (int row = 0; row < rows.size(); row++) {

            List<? extends T> items = rows.get(row);
            int[] positions = ChestGui.centeredSlots(items.size(), firstRow + row);

            for (int i = 0; i < positions.length; i++) {
                slots.put(positions[i], items.get(i));
            }
        }

        return slots;
    }

    /** 살 수 있으면 초록, 모자라면 빨강 — 상점과 같은 표시. */
    private static Component priceLine(long price, long coins) {
        return GuiItems.text("구매 가격: ", ChatFormatting.YELLOW).copy()
                .append(Component.literal(price + " 잎")
                        .withStyle(coins >= price ? ChatFormatting.GREEN : ChatFormatting.RED));
    }

    private static ItemStack backButton() {
        return GuiItems.of(Items.ARROW, GuiItems.gray("뒤로가기"));
    }
}
