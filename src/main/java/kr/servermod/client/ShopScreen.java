package kr.servermod.client;

import kr.servermod.ServerMod;
import kr.servermod.enchant.ModItems;
import kr.servermod.name.NameColor;
import kr.servermod.name.NameStyleManager;
import kr.servermod.name.Title;
import kr.servermod.name.TitleCatalog;
import kr.servermod.quest.QuestManager;
import kr.servermod.shop.SellLedger;
import kr.servermod.shop.ShopActionPayload;
import kr.servermod.shop.ShopCatalog;
import kr.servermod.shop.ShopManager;
import kr.servermod.shop.ShopWindowPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.level.block.ColorCollection;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.IntConsumer;

/**
 * 전용 상점 창 — 판매·구매·가공·이름 꾸미기를 한 창에서(10-09 사용자: "새 창 하나로 합치기", "이름 꾸미기도 새 모양으로").
 *
 * <p>사용자가 보여 준 다른 서버 상점(크림색 판·위쪽 동그란 탭·빨간 판매 단추)을 그대로 베끼지 말라고 해서
 * ("약간 바꿔야 함") 우리 것으로 바꿨다: 잎 색 판, 위에 판매·구매·가공·이름 꾸미기 고르는 알약 단추, 왼쪽 책갈피 탭,
 * 머리 오른쪽에 내 잎(+들어오고 나간 잎), 큰 아이콘 위 가진 수, 판매 값 옆 시세 다섯 칸.
 * 줄을 누르면 작은 칸이 뜬다 — 판매·구매는 수량 고르기, 꾸미기·이름 꾸미기는 구매 확인, 색 블록은 16색 고르기.
 *
 * <p>값은 전부 서버가 보낸다({@link ShopWindowPayload}) — 누를 때마다 서버가 새 값을 보내면 그 자리에서 바꿔 그린다.
 * 품목 이름·설명, 이름 색·칭호 모양은 공용 코드에서 클라이언트 언어로 찾는다. 크기·색은 이 파일 맨 위 값만 바꾸면 된다.
 * 모양 확인은 {@link DevPreview} 의 {@code shop}, 진짜 접속은 {@code shoplive}.
 */
public final class ShopScreen extends Screen {

    // =========================
    // 크기 (GUI 픽셀)
    // =========================

    private static final int W = 252;
    private static final int H = 200;
    private static final int HEADER = 24;
    private static final int PAD = 7;
    private static final int ROW_H = 36;
    private static final int ROW_GAP = 3;
    /** 책갈피가 판 밖으로 나온 길이·높이·간격. 구매 책갈피 여덟 개가 판 높이에 들어가게. */
    private static final int TAB_OUT = 26;
    private static final int TAB_H = 21;
    private static final int TAB_GAP = 2;
    private static final int BAR_W = 5;
    private static final int BTN_W = 38;
    private static final int BTN_H = 16;
    private static final int EXTRA_W = 18;
    private static final int POP_W = 124;
    private static final int OPT_H = 16;
    private static final int CELL = 20;
    private static final int PILL_H = 14;
    private static final int DELTA_TICKS = 30;

    // =========================
    // 색 — 잎(초록) 계열
    // =========================

    private static final int C_OUTLINE = 0xFF3B5A2B;
    private static final int C_PANEL = 0xFFE7EFD9;
    private static final int C_PANEL_LIGHT = 0xFFF4F8EC;
    private static final int C_PANEL_SHADE = 0xFFCCDAB6;
    private static final int C_TAB = 0xFFC3D5AA;
    private static final int C_TAB_HOVER = 0xFFD2E1BC;
    private static final int C_CARD = 0xFFF8FBF1;
    private static final int C_CARD_HOVER = 0xFFFFFFFF;
    private static final int C_CARD_EDGE = 0xFFBCCFA2;
    private static final int C_TEXT = 0xFF2E3A25;
    private static final int C_SUB = 0xFF6E7E60;
    private static final int C_BUTTON = 0xFF4E9A37;
    private static final int C_BUTTON_HOVER = 0xFF6CC04F;
    private static final int C_BUTTON_EDGE = 0xFF2D6620;
    private static final int C_BUTTON_SHADE = 0xFF3F822B;
    private static final int C_BUTTON_OFF = 0xFFB7C1AA;
    private static final int C_BUTTON_OFF_EDGE = 0xFF97A28A;
    private static final int C_OFF_TEXT = 0xFFEEF1E8;
    private static final int C_WHITE = 0xFFFFFFFF;
    private static final int C_TRACK = 0xFFD3E0C0;
    private static final int C_THUMB = 0xFF7DA35C;
    private static final int C_THUMB_HOVER = 0xFF6A9049;
    private static final int C_FADE = 0xA0E7EFD9;
    private static final int C_BADGE = 0xE6FFFFFF;
    private static final int C_SHADOW = 0x50000000;
    private static final int C_PLATE = 0xB0000000;

    private static final int C_GOOD = 0xFF3F8F2C;
    private static final int C_OK = 0xFFB8901A;
    private static final int C_LOW = 0xFFD07A22;
    private static final int C_BAD = 0xFFC2443A;

    private static final Identifier LEAF = Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "coins/leaf");

    /** 모서리 깎기 — 반지름마다 줄별로 안으로 들이는 칸 수. */
    private static final int[][] INSETS = {{}, {1}, {2, 1}, {3, 1, 1}};

    /** 시세 막대 다섯 칸 — 시세가 이 값 이상이면 그 칸까지 켠다. */
    private static final int[] BAR_STEPS = {5, 20, 40, 70, 100};

    // =========================
    // 고르는 칸
    // =========================

    private enum Mode {
        SELL("판매"), BUY("구매"), PROCESS("가공"), NAMES("이름 꾸미기");

        final String label;

        Mode(String label) {
            this.label = label;
        }
    }

    private static final List<String> NAME_TABS = List.of("이름 색", "칭호");

    /** 구매 "색 블록" 책갈피 번호. */
    private static final int COLOR_TAB = 2;

    /** 마지막으로 본 칸·책갈피 — 이번 게임 동안 기억한다(판매는 농작물부터). */
    private static Mode lastMode = Mode.SELL;
    private static final int[] LAST_TAB = {1, 0, 0, 0};

    /** 색 블록 종류마다 고른 색 — 같은 색을 여러 번 사는 게 보통이라(예전 상자 창도 기억했다). */
    private static final Map<ColorCollection<Item>, DyeColor> CHOSEN = new HashMap<>();

    // =========================
    // 줄 · 작은 칸
    // =========================

    private static final int BUTTON_ON = 0;
    private static final int BUTTON_OFF = 1;
    /** "사용 중" — 테두리만. */
    private static final int BUTTON_USED = 2;

    /** 목록 한 줄. 판매·구매·이름 꾸미기가 같은 틀에 값만 다르게 채운다. */
    private static final class Row {

        final ItemStack icon;
        final String name;
        /** 이름 옆 작은 회색 글씨(칭호 종류 등). */
        String tag;
        int count;
        boolean faded;
        /** 둘째 줄 — 그냥 글씨. */
        Component second;
        int secondColor = C_TEXT;
        /** 둘째 줄을 이름표(검은 띠)에 — 이름 색·칭호 미리보기. */
        Component plate;
        /** 시세 막대(판매만, -1 이면 없음)와 그 옆 글씨. */
        int barPercent = -1;
        String barLabel;
        String button;
        int buttonStyle = BUTTON_ON;
        /** 단추 왼쪽 작은 단추(색 블록의 "색"). */
        String extra;
        Runnable onExtra;
        List<Component> tooltip = List.of();
        Runnable onClick;

        Row(ItemStack icon, String name) {
            this.icon = icon;
            this.name = name;
        }
    }

    private record Option(String label, String right, boolean enabled, Runnable action, List<Component> tooltip) {
    }

    /** 줄에 붙어 뜨는 작은 칸 — 수량 고르기·구매 확인(글자 단추 목록) 또는 색 고르기(4×4). */
    private static final class Popup {

        final Row row;
        final String head;
        final List<Component> info = new ArrayList<>();
        final List<Option> options = new ArrayList<>();
        List<ItemStack> grid;
        IntConsumer onPick;
        int width = POP_W;

        Popup(Row row, String head) {
            this.row = row;
            this.head = head;
        }
    }

    // =========================
    // 상태
    // =========================

    private int session;
    private boolean atShop;
    private long coins;
    private List<ShopWindowPayload.SellEntry> sell = List.of();
    private List<ShopWindowPayload.BuyEntry> buy = List.of();
    private int stones;
    private NameColor color;
    private Title title;
    private Set<String> ownedColors = Set.of();
    private Set<String> ownedTitles = Set.of();
    /** [삼시세퀘]까지 쌓인 날 — 칭호 줄에 n / 30일(10-10 사용자, 퀘스트 창에서 옮겨 왔다). */
    private int questDays;

    /**
     * 책갈피 아이콘 — 창을 열 때 만든다. 클래스가 처음 읽힐 때(게임이 켜지며 {@link #register}) 만들면 아이템 값이 아직 안
     * 묶여서 게임이 켜지다 터지고, 그때 {@link ShopCatalog} 를 건드리면 농부의 기쁨 아이템을 못 찾은 채로 굳는다.
     */
    private final List<ItemStack> sellTabs = List.of(
            new ItemStack(Items.DIAMOND), new ItemStack(Items.WHEAT), new ItemStack(ShopCatalog.WILD_CABBAGES),
            new ItemStack(Items.COD), new ItemStack(ShopCatalog.MEALS_ICON), new ItemStack(ShopCatalog.TREATS_ICON));

    private final List<ItemStack> buyTabs = List.of(
            new ItemStack(Items.BRICKS), new ItemStack(Items.OAK_LOG), new ItemStack(Items.WOOL.pick(DyeColor.ORANGE)),
            new ItemStack(ShopCatalog.COPPER.getFirst()), new ItemStack(Items.LANTERN),
            new ItemStack(Items.AMETHYST_BLOCK), new ItemStack(Items.WHEAT_SEEDS),
            new ItemStack(ModItems.PINWHEEL_RAINBOW));

    private Mode mode;
    private final int[] tabs = LAST_TAB.clone();
    private final Map<Integer, Double> scrolls = new HashMap<>();
    private List<Row> rows = List.of();
    private Popup popup;

    private boolean dragging;
    private double dragGrab;

    /** 방금 들어오거나 나간 잎 — 머리의 잎 옆에 잠깐 떠오른다. */
    private long delta;
    private int deltaTicks;

    private int left;
    private int top;

    /** 미리보기({@link DevPreview})가 마우스 자리를 대신 정할 때. 평소엔 -1. */
    static int previewMouseX = -1;
    static int previewMouseY = -1;

    ShopScreen(ShopWindowPayload payload) {
        super(Component.literal("상점"));
        mode = payload.shop() ? lastMode : Mode.NAMES;
        apply(payload);
    }

    /** 서버가 보낸 창 내용을 받는다 — 새 창을 열거나, 열려 있는 창을 바꾼다. */
    static void register() {
        ClientPlayNetworking.registerGlobalReceiver(ShopWindowPayload.TYPE, (payload, context) -> {

            Minecraft minecraft = Minecraft.getInstance();

            if (minecraft.gui.screen() instanceof ShopScreen open
                    && (payload.open() || open.session == payload.session())) {
                if (payload.open()) {
                    open.mode = payload.shop() ? lastMode : Mode.NAMES;
                }
                open.update(payload);
            } else if (payload.open()) {
                minecraft.gui.setScreen(new ShopScreen(payload));
            }
        });
    }

    void update(ShopWindowPayload payload) {

        long before = coins;

        apply(payload);

        if (coins != before) {
            delta = coins - before;
            deltaTicks = DELTA_TICKS;
        }
    }

    private void apply(ShopWindowPayload payload) {

        session = payload.session();
        atShop = payload.shop();
        coins = payload.coins();
        sell = payload.sell();
        buy = payload.buy();
        stones = payload.stones();
        color = colorById(payload.color());
        title = payload.title().isEmpty() ? null : TitleCatalog.byId(payload.title());
        ownedColors = new HashSet<>(payload.colors());
        ownedTitles = new HashSet<>(payload.titles());
        questDays = payload.questDays();

        if (!atShop) {
            mode = Mode.NAMES;
        }

        // 누른 뒤엔 작은 칸을 닫는다 — 값이 바뀌었으니 다시 열어 새 값을 보게
        popup = null;
        rebuild();
    }

    private static NameColor colorById(String id) {
        for (NameColor each : NameColor.values()) {
            if (each.id().equals(id)) {
                return each;
            }
        }
        return null;
    }

    // =========================
    // 줄 만들기
    // =========================

    private void rebuild() {

        rows = switch (mode) {
            case SELL -> sellRows();
            case BUY -> buyRows();
            case PROCESS -> List.of();
            case NAMES -> tab() == 0 ? colorRows() : titleRows();
        };

        setScroll(scroll());
    }

    private List<Row> sellRows() {

        List<Row> list = new ArrayList<>();

        for (ShopWindowPayload.SellEntry entry : sell) {

            if (entry.category() != tab()) {
                continue;
            }

            Item item = BuiltInRegistries.ITEM.getValue(entry.item());

            if (item == Items.AIR) {
                continue;
            }

            ItemStack stack = new ItemStack(item);
            Row row = new Row(stack, stack.getItemName().getString());
            int percent = entry.percent();

            row.count = entry.held();
            row.faded = entry.held() <= 0;
            row.second = Component.literal(entry.unit() > 0 ? String.format("%,d 잎", entry.unit()) : "1 잎 미만");
            row.secondColor = percent >= 100 ? C_TEXT : tierColor(percent);
            if (entry.quota() > 0) {
                row.barPercent = percent;
                row.barLabel = untilDrop(entry);
            }
            row.button = "판매";
            row.buttonStyle = entry.held() > 0 ? BUTTON_ON : BUTTON_OFF;
            row.tooltip = sellDetails(stack, entry);
            row.onClick = entry.held() > 0 ? () -> popup = sellPopup(row, entry) : null;

            list.add(row);
        }

        return list;
    }

    private Popup sellPopup(Row row, ShopWindowPayload.SellEntry entry) {

        Popup pop = new Popup(row, "몇 개 팔까요?");

        for (int i = 0; i < ShopWindowPayload.SELL_AMOUNTS.length; i++) {

            int amount = ShopWindowPayload.SELL_AMOUNTS[i];
            int real = amount == ShopActionPayload.ALL ? entry.held() : amount;
            boolean ok = real > 0 && entry.held() >= real;
            int after = entry.percentsAfter()[i];

            // 팔고 나면 시세가 내려가는 단추에만 알린다 — 안 내려가면 말할 게 없다
            List<Component> tip = ok && after < entry.percent()
                    ? List.of(gray("판 뒤 시세: ").append(Component.literal(after + "%").withStyle(tierFormat(after))),
                    gray("시세는 자정에 제값으로 돌아와요"))
                    : List.of();

            pop.options.add(new Option(
                    amount == ShopActionPayload.ALL ? String.format("전부 %,d개", entry.held()) : amount + "개",
                    ok ? String.format("+%,d 잎", entry.quotes()[i]) : "부족", ok,
                    () -> send(ShopActionPayload.sell(session, entry.item(), amount)), tip));
        }

        return pop;
    }

    private List<Row> buyRows() {

        Map<Identifier, ShopWindowPayload.BuyEntry> byId = new HashMap<>();
        for (ShopWindowPayload.BuyEntry entry : buy) {
            byId.put(entry.item(), entry);
        }

        List<Row> list = new ArrayList<>();

        // 색 블록은 종류마다 한 줄 — 지금 고른 색으로 보여 주고 "색" 단추로 바꾼다
        if (tab() == COLOR_TAB) {

            for (ColorCollection<Item> kind : ShopCatalog.COLOR_BLOCKS) {

                Item item = kind.pick(chosen(kind));
                ShopWindowPayload.BuyEntry entry = byId.get(BuiltInRegistries.ITEM.getKey(item));

                if (entry != null) {
                    Row row = buyRow(item, entry);
                    row.extra = "색";
                    row.onExtra = () -> popup = colorPopup(row, kind);
                    list.add(row);
                }
            }

            return list;
        }

        for (ShopWindowPayload.BuyEntry entry : buy) {

            if (entry.category() != tab()) {
                continue;
            }

            Item item = BuiltInRegistries.ITEM.getValue(entry.item());

            if (item != Items.AIR) {
                list.add(buyRow(item, entry));
            }
        }

        return list;
    }

    private Row buyRow(Item item, ShopWindowPayload.BuyEntry entry) {

        ItemStack stack = new ItemStack(item);
        Row row = new Row(stack, ShopCatalog.buyName(item).getString());
        boolean single = item.getDefaultMaxStackSize() <= 1;
        boolean affordable = coins >= entry.price();

        row.count = entry.held();
        row.second = Component.literal(String.format("%,d 잎", entry.price()));
        row.secondColor = affordable ? C_GOOD : C_BAD;
        if (single && entry.held() > 0) {
            row.barLabel = "보유 중";
        }
        row.button = "구매";
        row.tooltip = buyDetails(stack, entry);
        row.onClick = () -> popup = single ? confirmPopup(row, entry) : buyPopup(row, entry);

        return row;
    }

    private Popup buyPopup(Row row, ShopWindowPayload.BuyEntry entry) {

        Popup pop = new Popup(row, "몇 개 살까요?");

        for (int amount : ShopWindowPayload.BUY_AMOUNTS) {
            long total = entry.price() * amount;
            pop.options.add(new Option(amount + "개", String.format("-%,d 잎", total), coins >= total,
                    () -> send(ShopActionPayload.buy(session, entry.item(), amount)), List.of()));
        }

        return pop;
    }

    /** 겹쳐지지 않는 꾸미기 — 비싸고 되돌릴 수 없어서 한 번 더 묻는다(예전 상자 창의 구매 확인). */
    private Popup confirmPopup(Row row, ShopWindowPayload.BuyEntry entry) {

        Popup pop = new Popup(row, row.name);
        pop.width = 150;
        priceInfo(pop, entry.price());
        pop.options.add(new Option("구매", String.format("-%,d 잎", entry.price()), coins >= entry.price(),
                () -> send(ShopActionPayload.buy(session, entry.item(), 1)), List.of()));
        pop.options.add(new Option("취소", "", true, () -> {
        }, List.of()));

        return pop;
    }

    private Popup colorPopup(Row row, ColorCollection<Item> kind) {

        Popup pop = new Popup(row, "색 고르기");
        pop.grid = ShopCatalog.COLOR_ORDER.stream().map(dye -> new ItemStack(kind.pick(dye))).toList();
        pop.width = 4 * CELL + 8;
        pop.onPick = index -> {
            CHOSEN.put(kind, ShopCatalog.COLOR_ORDER.get(index));
            rebuild();
        };

        return pop;
    }

    private static DyeColor chosen(ColorCollection<Item> kind) {
        return CHOSEN.getOrDefault(kind, DyeColor.WHITE);
    }

    private List<Row> colorRows() {

        List<NameColor> all = new ArrayList<>();
        all.add(null);
        all.addAll(List.of(NameColor.values()));

        List<Row> list = new ArrayList<>();

        for (NameColor each : all) {

            boolean owned = each == null || ownedColors.contains(each.id());
            boolean used = each == color;
            long price = each == null ? 0 : NameStyleManager.price(each);

            Row row = new Row(new ItemStack(each == null ? Items.DYE.pick(DyeColor.WHITE) : each.icon()),
                    each == null ? "기본" : each.displayName());
            row.plate = NameStyleManager.compose(myName(), each, title);

            if (used) {
                row.button = "사용 중";
                row.buttonStyle = BUTTON_USED;
            } else if (owned) {
                row.button = "바꾸기";
                row.onClick = () -> send(ShopActionPayload.name(session, ShopActionPayload.SET_COLOR,
                        each == null ? "" : each.id()));
            } else if (price <= 0) {
                row.button = "패스";
                row.buttonStyle = BUTTON_OFF;
            } else {
                row.button = "구매";
                row.onClick = () -> popup = nameBuyPopup(row, "이름 색 " + each.displayName(), price,
                        ShopActionPayload.BUY_COLOR, each.id(), "사면 바로 이 색으로 바뀌어요");
            }

            List<Component> tip = new ArrayList<>();
            tip.add(each == null ? Component.literal("기본") : each.paint(each.displayName()));
            tip.add(gray("미리보기: ").append(row.plate));
            if (!owned) {
                tip.add(price > 0 ? priceLine(price) : Component.literal("시즌패스 보상 — /시즌패스 유료 줄에서 받아요")
                        .withStyle(ChatFormatting.GOLD));
            }
            row.tooltip = tip;

            list.add(row);
        }

        return list;
    }

    private List<Row> titleRows() {

        List<Title> all = new ArrayList<>();
        all.add(null);
        all.addAll(TitleCatalog.SHOP);
        all.addAll(TitleCatalog.PASS);
        all.addAll(TitleCatalog.EVENT);
        all.addAll(TitleCatalog.ACHIEVEMENTS);
        // 운영자만 주는 칭호는 가진 사람에게만 — 못 얻는 걸 늘어놓으면 목록만 길어진다
        for (Title special : TitleCatalog.SPECIAL) {
            if (ownedTitles.contains(special.id())) {
                all.add(special);
            }
        }

        List<Row> list = new ArrayList<>();

        for (Title each : all) {

            boolean owned = each == null || ownedTitles.contains(each.id());
            boolean used = each == null ? title == null : title != null && title.id().equals(each.id());

            Row row = new Row(new ItemStack(each == null ? Items.PAPER : each.icon()),
                    each == null ? "칭호 없음" : each.text());
            row.tag = kindOf(each);

            if (owned || each.purchasable()) {
                row.plate = NameStyleManager.compose(myName(), color, each);
            } else if (isThreeQuests(each)) {
                // 쌓인 날을 앞에 — 줄이 좁아 뒤의 획득 방법이 잘려도 진행은 보인다(전부는 말풍선에)
                row.second = Component.literal("진행 " + questDaysText() + " · 획득 방법: " + each.hint());
                row.secondColor = C_TEXT;
            } else {
                row.second = Component.literal("획득 방법: " + each.hint());
                row.secondColor = C_SUB;
            }

            if (used) {
                row.button = "사용 중";
                row.buttonStyle = BUTTON_USED;
            } else if (owned) {
                row.button = each == null ? "떼기" : "달기";
                row.onClick = () -> send(ShopActionPayload.name(session, ShopActionPayload.SET_TITLE,
                        each == null ? "" : each.id()));
            } else if (each.purchasable()) {
                row.button = "구매";
                row.onClick = () -> popup = nameBuyPopup(row, "칭호 [" + each.text() + "]", each.price(),
                        ShopActionPayload.BUY_TITLE, each.id(), "사면 바로 이 칭호를 달아요");
            } else {
                row.button = "잠김";
                row.buttonStyle = BUTTON_OFF;
            }

            List<Component> tip = new ArrayList<>();
            tip.add(each == null ? Component.literal("칭호 없음") : each.tag());
            tip.add(gray("미리보기: ").append(NameStyleManager.compose(myName(), color, each)));
            if (each != null && !owned) {
                tip.add(each.purchasable() ? priceLine(each.price())
                        : Component.literal(row.tag + " 칭호 — 획득 방법: " + each.hint()).withStyle(ChatFormatting.GOLD));
                if (isThreeQuests(each)) {
                    tip.add(gray("세 개를 다 깬 날: ").append(Component.literal(questDaysText()).withStyle(ChatFormatting.WHITE)));
                }
            }
            row.tooltip = tip;

            list.add(row);
        }

        return list;
    }

    private static boolean isThreeQuests(Title title) {
        return title != null && title.id().equals(TitleCatalog.THREE_QUESTS);
    }

    private String questDaysText() {
        return Math.min(questDays, QuestManager.TITLE_DAYS) + " / " + QuestManager.TITLE_DAYS + "일";
    }

    private static String kindOf(Title title) {
        if (title == null) {
            return "";
        }
        return TitleCatalog.SHOP.contains(title) ? "상점" : TitleCatalog.PASS.contains(title) ? "시즌패스"
                : TitleCatalog.EVENT.contains(title) ? "이벤트" : TitleCatalog.ACHIEVEMENTS.contains(title) ? "업적" : "특별";
    }

    private Popup nameBuyPopup(Row row, String head, long price, int action, String id, String note) {

        Popup pop = new Popup(row, head);
        pop.width = 160;
        priceInfo(pop, price);
        pop.info.add(Component.literal(note).withColor(C_SUB));
        pop.options.add(new Option("구매", String.format("-%,d 잎", price), coins >= price,
                () -> send(ShopActionPayload.name(session, action, id)), List.of()));
        pop.options.add(new Option("취소", "", true, () -> {
        }, List.of()));

        return pop;
    }

    /** 구매 확인 칸의 안내 — 가격, 사고 남는 잎(모자라면 얼마나). */
    private void priceInfo(Popup pop, long price) {
        pop.info.add(Component.literal(String.format("가격 %,d 잎", price)).withColor(C_TEXT));
        pop.info.add(coins >= price
                ? Component.literal(String.format("사고 나면 %,d 잎", coins - price)).withColor(C_SUB)
                : Component.literal(String.format("%,d 잎이 부족해요", price - coins)).withColor(C_BAD));
    }

    private String myName() {
        return minecraft != null && minecraft.player != null ? minecraft.player.getName().getString() : "나";
    }

    // =========================
    // 자리
    // =========================

    @Override
    protected void init() {
        left = (width - W + TAB_OUT) / 2;
        top = (height - H) / 2;
    }

    private int tab() {
        return tabs[mode.ordinal()];
    }

    private List<ItemStack> tabIcons() {
        return switch (mode) {
            case SELL -> sellTabs;
            case BUY -> buyTabs;
            case PROCESS -> List.of();
            case NAMES -> List.of(new ItemStack(color == null ? Items.DYE.pick(DyeColor.WHITE) : color.icon()),
                    new ItemStack(Items.NAME_TAG));
        };
    }

    private String tabName(int index) {
        return switch (mode) {
            case SELL -> ShopWindowPayload.SELL_CATEGORIES.get(index);
            case BUY -> ShopWindowPayload.BUY_CATEGORIES.get(index);
            case PROCESS -> "";
            case NAMES -> NAME_TABS.get(index);
        };
    }

    private List<Mode> modes() {
        return atShop ? List.of(Mode.values()) : List.of(Mode.NAMES);
    }

    private int pillX(int index) {
        int x = left + PAD;
        for (int i = 0; i < index; i++) {
            x += pillW(modes().get(i)) + 3;
        }
        return x;
    }

    private int pillW(Mode each) {
        return font.width(each.label) + 12;
    }

    private int listX() {
        return left + PAD;
    }

    private int listY() {
        return top + HEADER + 3;
    }

    private int listW() {
        return W - PAD * 2 - BAR_W - 3;
    }

    private int listH() {
        return H - HEADER - 3 - PAD;
    }

    private double scroll() {
        return scrolls.getOrDefault(mode.ordinal() * 16 + tab(), 0.0);
    }

    private void setScroll(double value) {
        scrolls.put(mode.ordinal() * 16 + tab(), Math.max(0, Math.min(maxScroll(), value)));
    }

    private int rowY(int index) {
        return listY() + index * (ROW_H + ROW_GAP) - (int) scroll();
    }

    private int contentH() {
        return rows.isEmpty() ? 0 : rows.size() * ROW_H + (rows.size() - 1) * ROW_GAP;
    }

    private double maxScroll() {
        return Math.max(0, contentH() - listH());
    }

    private int tabY(int index) {
        return top + 8 + index * (TAB_H + TAB_GAP);
    }

    private int trackX() {
        return left + W - PAD - BAR_W;
    }

    private int thumbH() {
        return contentH() <= listH() ? listH() : Math.max(18, listH() * listH() / contentH());
    }

    private int thumbY() {
        double max = maxScroll();
        return listY() + (max <= 0 ? 0 : (int) ((listH() - thumbH()) * scroll() / max));
    }

    private int buttonX() {
        return listX() + listW() - BTN_W - 6;
    }

    private int extraX() {
        return buttonX() - EXTRA_W - 3;
    }

    private int buttonY(int rowY) {
        return rowY + (ROW_H - BTN_H) / 2;
    }

    private int popupH(Popup pop) {
        if (pop.grid != null) {
            return 16 + 4 * CELL + 4;
        }
        int info = pop.info.isEmpty() ? 0 : pop.info.size() * 10 + 3;
        return 16 + info + pop.options.size() * (OPT_H + 2) + 2;
    }

    /** 작은 칸 자리 — 줄 단추 바로 아래, 판 밖으로 나가면 위로. */
    private int[] popupAt(Popup pop) {

        int by = buttonY(rowY(rows.indexOf(pop.row)));
        int anchor = pop.grid != null ? extraX() + EXTRA_W : buttonX() + BTN_W;
        int x = anchor - pop.width;
        int y = by + BTN_H + 2;

        if (y + popupH(pop) > top + H - 2) {
            y = by - 2 - popupH(pop);
        }

        return new int[]{x, Math.max(2, y)};
    }

    private int optionY(int popupY, Popup pop, int index) {
        int info = pop.info.isEmpty() ? 0 : pop.info.size() * 10 + 3;
        return popupY + 15 + info + index * (OPT_H + 2);
    }

    private static boolean inside(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    private boolean inList(double mx, double my) {
        return inside(mx, my, listX(), listY(), listW(), listH());
    }

    private int rowIndexAt(double mx, double my) {

        if (!inList(mx, my)) {
            return -1;
        }

        for (int i = 0; i < rows.size(); i++) {
            if (inside(mx, my, listX(), rowY(i), listW(), ROW_H)) {
                return i;
            }
        }

        return -1;
    }

    private int optionAt(double mx, double my) {

        if (popup == null || popup.grid != null) {
            return -1;
        }

        int[] at = popupAt(popup);

        for (int i = 0; i < popup.options.size(); i++) {
            if (inside(mx, my, at[0] + 3, optionY(at[1], popup, i), popup.width - 6, OPT_H)) {
                return i;
            }
        }

        return -1;
    }

    private int cellAt(double mx, double my) {

        if (popup == null || popup.grid == null) {
            return -1;
        }

        int[] at = popupAt(popup);

        for (int i = 0; i < popup.grid.size(); i++) {
            if (inside(mx, my, at[0] + 4 + (i % 4) * CELL, at[1] + 15 + (i / 4) * CELL, CELL, CELL)) {
                return i;
            }
        }

        return -1;
    }

    // 가공 칸
    private int processX() {
        return listX() + (listW() - 150) / 2;
    }

    private int processY() {
        return listY() + 8;
    }

    private int[] processButton() {
        return new int[]{processX() + 35, processY() + 114, 80, 18};
    }

    // =========================
    // 그리기
    // =========================

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {

        super.extractRenderState(g, mouseX, mouseY, partialTick);

        if (previewMouseX >= 0) {
            mouseX = previewMouseX;
            mouseY = previewMouseY;
        }

        drawTabs(g, mouseX, mouseY, false);
        drawPanel(g);
        drawTabs(g, mouseX, mouseY, true);
        drawHeader(g, mouseX, mouseY);

        if (mode == Mode.PROCESS) {
            drawProcess(g, mouseX, mouseY);
        } else {
            drawRows(g, mouseX, mouseY);
            drawScrollbar(g, mouseX, mouseY);
        }

        drawDelta(g);

        if (popup != null) {
            // 줄의 글자·아이콘보다 위에 오게 층을 하나 올린다
            g.nextStratum();
            drawPopup(g, mouseX, mouseY);
            return;
        }

        tooltips(g, mouseX, mouseY);
    }

    private void drawPanel(GuiGraphicsExtractor g) {

        round(g, left + 2, top + 3, W, H, 3, C_SHADOW);
        box(g, left, top, W, H, 3, C_PANEL, C_OUTLINE);
        g.fill(left + 3, top + 1, left + W - 3, top + 2, C_PANEL_LIGHT);
        g.fill(left + 3, top + H - 2, left + W - 3, top + H - 1, C_PANEL_SHADE);
        g.fill(left + PAD, top + HEADER, left + W - PAD, top + HEADER + 1, C_PANEL_SHADE);
    }

    /** 왼쪽 책갈피. 고른 것은 판 위에 그려 판과 이어 붙이고, 나머지는 판 뒤에 그려 끝이 판에 묻히게. */
    private void drawTabs(GuiGraphicsExtractor g, int mouseX, int mouseY, boolean selected) {

        List<ItemStack> icons = tabIcons();

        for (int i = 0; i < icons.size(); i++) {

            if ((i == tab()) != selected) {
                continue;
            }

            int y = tabY(i);

            if (selected) {
                int x = left - TAB_OUT;
                box(g, x, y, TAB_OUT + 4, TAB_H, 2, C_PANEL, C_OUTLINE);
                g.fill(left - 1, y + 1, left + 3, y + TAB_H - 1, C_PANEL);
                g.fill(x + 3, y + 1, left, y + 2, C_PANEL_LIGHT);
                g.item(icons.get(i), x + (TAB_OUT - 16) / 2 + 1, y + (TAB_H - 16) / 2);
            } else {
                int x = left - TAB_OUT + 3;
                boolean hover = popup == null && inside(mouseX, mouseY, x, y, TAB_OUT - 3, TAB_H);
                box(g, x, y + 1, TAB_OUT + 2, TAB_H - 2, 2, hover ? C_TAB_HOVER : C_TAB, C_OUTLINE);
                g.item(icons.get(i), x + (TAB_OUT - 3 - 16) / 2, y + (TAB_H - 16) / 2);
                if (!hover) {
                    g.fill(x + 1, y + 2, x + TAB_OUT - 3, y + TAB_H - 2, 0x55C3D5AA);
                }
            }
        }
    }

    private void drawHeader(GuiGraphicsExtractor g, int mouseX, int mouseY) {

        // 판매 · 구매 · 가공 · 이름 꾸미기
        List<Mode> modes = modes();

        for (int i = 0; i < modes.size(); i++) {

            Mode each = modes.get(i);
            int x = pillX(i);
            int y = top + 5;
            int w = pillW(each);
            boolean selected = each == mode;
            boolean hover = !selected && popup == null && inside(mouseX, mouseY, x, y, w, PILL_H);

            if (selected) {
                box(g, x, y, w, PILL_H, 2, C_BUTTON, C_BUTTON_EDGE);
            } else {
                box(g, x, y, w, PILL_H, 2, hover ? C_CARD_HOVER : C_CARD, C_CARD_EDGE);
            }

            g.text(font, each.label, x + 6, y + 3, selected ? C_WHITE : C_TEXT, false);
        }

        // 내 잎 — 오른쪽 끝에 잎 그림과 숫자
        String text = String.format("%,d", coins);
        int tx = left + W - PAD - font.width(text);
        g.text(font, text, tx, top + 8, C_TEXT, false);
        g.blitSprite(RenderPipelines.GUI_TEXTURED, LEAF, tx - 17, top + 4, 14, 15);

    }

    /**
     * 방금 들어오거나 나간 잎 — 내 잎 바로 아래 작은 칸에 떴다가 살짝 오르며 사라진다. 머리엔 고르는 단추가 차 있어서
     * 잎 왼쪽에 두면 "이름 꾸미기"와 겹친다. 줄보다 위에 오게 줄을 그린 뒤에 그린다.
     */
    private void drawDelta(GuiGraphicsExtractor g) {

        if (deltaTicks <= 0) {
            return;
        }

        String sign = (delta > 0 ? "+" : "-") + String.format("%,d 잎", Math.abs(delta));
        int alpha = Math.max(8, 255 * deltaTicks / DELTA_TICKS);
        int rise = (DELTA_TICKS - deltaTicks) / 8;
        int w = font.width(sign) + 6;
        int x = left + W - PAD - w;
        int y = top + HEADER - 1 - rise;
        int rgb = (delta > 0 ? C_GOOD : C_BAD) & 0xFFFFFF;

        round(g, x, y, w, 11, 1, (Math.min(alpha, 0xE6) << 24) | (C_CARD_HOVER & 0xFFFFFF));
        g.text(font, sign, x + 3, y + 2, (alpha << 24) | rgb, false);
    }

    private void drawRows(GuiGraphicsExtractor g, int mouseX, int mouseY) {

        int x = listX();
        int w = listW();
        int hovered = popup == null ? rowIndexAt(mouseX, mouseY) : rows.indexOf(popup.row);

        g.enableScissor(x, listY(), x + w, listY() + listH());

        for (int i = 0; i < rows.size(); i++) {

            int y = rowY(i);

            if (y + ROW_H < listY() || y > listY() + listH()) {
                continue;
            }

            Row row = rows.get(i);
            boolean hover = i == hovered && (row.onClick != null || row.onExtra != null);

            box(g, x, y, w, ROW_H, 2, hover ? C_CARD_HOVER : C_CARD, C_CARD_EDGE);

            // 큰 아이콘 + 가진 개수(인벤토리처럼 오른쪽 아래)
            g.pose().pushMatrix();
            g.pose().translate(x + 3, y + 2);
            g.pose().scale(2f, 2f);
            g.item(row.icon, 0, 0);
            g.pose().popMatrix();

            if (row.count > 0) {
                // 밝은 칸 위라 인벤토리처럼 흰 글씨면 안 읽힌다 — 작은 바탕에 진한 글씨
                String count = String.format("%,d", row.count);
                int cx = x + 36 - font.width(count);
                round(g, cx - 2, y + 24, font.width(count) + 3, 11, 1, C_BADGE);
                g.text(font, count, cx, y + 26, C_TEXT, false);
            } else if (row.faded) {
                g.fill(x + 3, y + 2, x + 35, y + 34, C_FADE);
            }

            int textX = x + 41;
            int right = (row.extra != null ? extraX() : buttonX()) - 6;

            // 이름 · 옆에 작은 회색 글씨
            String name = fit(row.name, right - textX);
            g.text(font, name, textX, y + 7, C_TEXT, false);
            // 칭호 종류는 작은 딱지로 — 그냥 글씨면 "농부 상점"처럼 이름의 일부로 읽힌다
            if (row.tag != null && !row.tag.isEmpty()) {
                int tagX = textX + font.width(name) + 5;
                int tagW = font.width(row.tag) + 6;
                if (tagX + tagW <= right) {
                    round(g, tagX, y + 5, tagW, 11, 1, C_TRACK);
                    g.text(font, row.tag, tagX + 3, y + 7, C_SUB, false);
                }
            }

            // 둘째 줄 — 이름표 미리보기 · 값과 시세 막대 · 그냥 글씨
            if (row.plate != null) {
                int pw = Math.min(font.width(row.plate) + 6, right - textX);
                round(g, textX - 1, y + 19, pw, 11, 1, C_PLATE);
                g.text(font, row.plate, textX + 2, y + 21, C_WHITE, true);
            } else if (row.second != null) {
                String second = fit(row.second.getString(), right - textX);
                g.text(font, second, textX, y + 21, row.secondColor, false);

                int after = textX + font.width(second) + 6;
                if (row.barPercent >= 0) {
                    drawBar(g, after, y + 22, row.barPercent);
                    after += 35;
                }
                if (row.barLabel != null) {
                    int labelColor = row.barPercent >= 0 ? C_SUB : C_GOOD;
                    g.text(font, row.barLabel, after, y + 21, labelColor, false);
                }
            }

            if (row.extra != null) {
                boolean extraHover = popup == null && inside(mouseX, mouseY, extraX(), buttonY(y), EXTRA_W, BTN_H);
                drawButton(g, extraX(), buttonY(y), EXTRA_W, BTN_H, row.extra, BUTTON_ON, extraHover);
            }

            if (row.button != null) {
                boolean buttonHover = popup == null && row.buttonStyle == BUTTON_ON
                        && inside(mouseX, mouseY, buttonX(), buttonY(y), BTN_W, BTN_H);
                drawButton(g, buttonX(), buttonY(y), BTN_W, BTN_H, row.button, row.buttonStyle, buttonHover);
            }
        }

        g.disableScissor();

        if (rows.isEmpty()) {
            String empty = mode == Mode.SELL ? "팔 수 있는 것이 없어요" : "살 수 있는 것이 없어요";
            g.text(font, empty, x + (w - font.width(empty)) / 2, listY() + 30, C_SUB, false);
        }
    }

    /** 시세 다섯 칸 — 높을수록 많이·초록, 낮을수록 적게·빨강. */
    private static void drawBar(GuiGraphicsExtractor g, int x, int y, int percent) {

        int color = tierColor(percent);

        for (int i = 0; i < BAR_STEPS.length; i++) {
            boolean lit = percent >= BAR_STEPS[i];
            g.fill(x + i * 6, y, x + i * 6 + 5, y + 6, lit ? color : C_TRACK);
        }
    }

    private static String untilDrop(ShopWindowPayload.SellEntry entry) {
        int next = SellLedger.nextBoundary(entry.quota(), entry.sold());
        return next == Integer.MAX_VALUE ? "최저" : String.format("%,d개 남음", next - entry.sold());
    }

    private void drawScrollbar(GuiGraphicsExtractor g, int mouseX, int mouseY) {

        int x = trackX();
        round(g, x, listY(), BAR_W, listH(), 2, C_TRACK);

        if (maxScroll() <= 0) {
            return;
        }

        boolean hover = dragging || inside(mouseX, mouseY, x, thumbY(), BAR_W, thumbH());
        round(g, x, thumbY(), BAR_W, thumbH(), 2, hover ? C_THUMB_HOVER : C_THUMB);
    }

    /** 가공 — 강화석 한 개 + 잎 → 가공된 강화석. 줄 대신 가운데 카드 하나. */
    private void drawProcess(GuiGraphicsExtractor g, int mouseX, int mouseY) {

        int x = processX();
        int y = processY();
        long cost = ShopManager.PROCESS_COST;

        box(g, x, y, 150, 138, 3, C_CARD, C_CARD_EDGE);

        // 강화석 · 모루 · 가공된 강화석, 위로 강화석에서 가공된 강화석으로 넘어가는 둥근 화살표
        // (10-10 사용자 그림: 화살표는 위로 올리고 화살표 자리에 모루)
        drawBig(g, new ItemStack(ModItems.ENCHANT_STONE), x + 15, y + 20);
        drawBig(g, new ItemStack(Items.ANVIL), x + 59, y + 20);
        drawBig(g, new ItemStack(ModItems.PROCESSED_ENCHANT_STONE), x + 103, y + 20);
        drawArcArrow(g, x + 75, y + 15, 44, 9);

        if (stones > 0) {
            String count = String.format("%,d", stones);
            int cx = x + 47 - font.width(count);
            round(g, cx - 2, y + 42, font.width(count) + 3, 11, 1, C_BADGE);
            g.text(font, count, cx, y + 44, C_TEXT, false);
        }

        centered(g, String.format("강화석 1개 + %,d 잎", cost), x + 75, y + 60, C_TEXT);
        centered(g, "→ 가공된 강화석 1개", x + 75, y + 71, C_TEXT);
        centered(g, String.format("가진 강화석 %,d개", stones), x + 75, y + 86, stones > 0 ? C_GOOD : C_BAD);
        centered(g, "더 좋은 결과가 잘 나와요", x + 75, y + 97, C_SUB);

        int[] b = processButton();
        boolean ok = stones > 0 && coins >= cost;
        boolean hover = ok && popup == null && inside(mouseX, mouseY, b[0], b[1], b[2], b[3]);
        drawButton(g, b[0], b[1], b[2], b[3], "가공하기", ok ? BUTTON_ON : BUTTON_OFF, hover);

        if (!ok && inside(mouseX, mouseY, b[0], b[1], b[2], b[3])) {
            g.setTooltipForNextFrame(font, Component.literal(stones <= 0 ? "강화석이 없어요"
                    : String.format("잎이 %,d 부족해요", cost - coins)), mouseX, mouseY);
        }
    }

    /**
     * 위로 볼록한 반원 화살표 — 왼쪽 끝(가운데 - a)에서 올라가 오른쪽 끝(가운데 + a)으로 내려와 아래를 가리킨다.
     * 굵기 2칸, 끝의 화살촉은 예전 → 화살표와 같은 꼴을 아래로 돌린 것.
     *
     * @param cx 가운데 x
     * @param base 양 끝 높이(y)
     * @param a 가로 반지름
     * @param b 세로 반지름(꼭대기 = base - b)
     */
    private void drawArcArrow(GuiGraphicsExtractor g, int cx, int base, int a, int b) {
        int steps = a * 4;
        for (int i = 0; i <= steps; i++) {
            double angle = Math.PI * i / steps;
            int px = (int) Math.round(cx - a * Math.cos(angle)) - 1;
            int py = (int) Math.round(base - b * Math.sin(angle));
            g.fill(px, py, px + 2, py + 2, C_SUB);
        }
        // 왼쪽 끝은 강화석 바로 위까지 내려 거기서 떠나는 것처럼
        g.fill(cx - a - 1, base, cx - a + 1, base + 4, C_SUB);
        int ex = cx + a - 1;
        for (int i = 0; i < 4; i++) {
            g.fill(ex - 3 + i, base + 2 + i, ex + 5 - i, base + 3 + i, C_SUB);
        }
    }

    private void drawBig(GuiGraphicsExtractor g, ItemStack stack, int x, int y) {
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(2f, 2f);
        g.item(stack, 0, 0);
        g.pose().popMatrix();
    }

    private void centered(GuiGraphicsExtractor g, String text, int cx, int y, int color) {
        g.text(font, text, cx - font.width(text) / 2, y, color, false);
    }

    private void drawPopup(GuiGraphicsExtractor g, int mouseX, int mouseY) {

        Popup pop = popup;
        int[] at = popupAt(pop);
        int x = at[0];
        int y = at[1];
        int h = popupH(pop);

        round(g, x + 2, y + 3, pop.width, h, 3, C_SHADOW);
        box(g, x, y, pop.width, h, 3, C_PANEL, C_OUTLINE);
        g.text(font, fit(pop.head, pop.width - 12), x + 6, y + 4, C_TEXT, false);

        if (pop.grid != null) {
            int hoverCell = cellAt(mouseX, mouseY);
            for (int i = 0; i < pop.grid.size(); i++) {
                int cx = x + 4 + (i % 4) * CELL;
                int cy = y + 15 + (i / 4) * CELL;
                box(g, cx, cy, CELL - 1, CELL - 1, 1, i == hoverCell ? C_CARD_HOVER : C_CARD,
                        i == hoverCell ? C_BUTTON : C_CARD_EDGE);
                g.item(pop.grid.get(i), cx + 1, cy + 1);
            }
            if (hoverCell >= 0) {
                g.setTooltipForNextFrame(font, ShopCatalog.buyName(pop.grid.get(hoverCell).getItem()), mouseX, mouseY);
            }
            return;
        }

        for (int i = 0; i < pop.info.size(); i++) {
            g.text(font, pop.info.get(i), x + 6, y + 15 + i * 10, C_TEXT, false);
        }

        int hovered = optionAt(mouseX, mouseY);

        for (int i = 0; i < pop.options.size(); i++) {

            Option option = pop.options.get(i);
            int oy = optionY(y, pop, i);
            boolean cancel = option.right().isEmpty();
            boolean hover = option.enabled() && i == hovered;

            if (cancel) {
                box(g, x + 3, oy, pop.width - 6, OPT_H, 2, hover ? C_CARD_HOVER : C_CARD, C_CARD_EDGE);
                centered(g, option.label(), x + pop.width / 2, oy + 4, C_TEXT);
                continue;
            }

            drawButton(g, x + 3, oy, pop.width - 6, OPT_H, null, option.enabled() ? BUTTON_ON : BUTTON_OFF, hover);
            int color = option.enabled() ? C_WHITE : C_OFF_TEXT;
            g.text(font, option.label(), x + 8, oy + 4, color, false);
            g.text(font, option.right(), x + pop.width - 8 - font.width(option.right()), oy + 4, color, false);
        }

        if (hovered >= 0 && !pop.options.get(hovered).tooltip().isEmpty()) {
            g.setComponentTooltipForNextFrame(font, pop.options.get(hovered).tooltip(), mouseX, mouseY);
        }
    }

    /** 초록 단추 · 꺼진 단추 · "사용 중"(테두리만). 글자가 null 이면 바탕만. */
    private void drawButton(GuiGraphicsExtractor g, int x, int y, int w, int h, String label, int style,
                            boolean hover) {

        if (style == BUTTON_USED) {
            box(g, x, y, w, h, 2, C_CARD, C_BUTTON);
            if (label != null) {
                g.text(font, label, x + (w - font.width(label)) / 2, y + (h - 8) / 2, C_GOOD, false);
            }
            return;
        }

        boolean on = style == BUTTON_ON;
        int fill = !on ? C_BUTTON_OFF : hover ? C_BUTTON_HOVER : C_BUTTON;
        box(g, x, y, w, h, 2, fill, on ? C_BUTTON_EDGE : C_BUTTON_OFF_EDGE);

        if (on) {
            // 아래쪽 한 줄 어둡게 — 눌리는 단추처럼
            g.fill(x + 2, y + h - 2, x + w - 2, y + h - 1, hover ? C_BUTTON : C_BUTTON_SHADE);
        }

        if (label != null) {
            g.text(font, label, x + (w - font.width(label)) / 2, y + (h - 8) / 2, on ? C_WHITE : C_OFF_TEXT, false);
        }
    }

    private void tooltips(GuiGraphicsExtractor g, int mouseX, int mouseY) {

        List<ItemStack> icons = tabIcons();

        for (int i = 0; i < icons.size(); i++) {
            int x = i == tab() ? left - TAB_OUT : left - TAB_OUT + 3;
            if (inside(mouseX, mouseY, x, tabY(i), left - x, TAB_H)) {
                g.setTooltipForNextFrame(font, Component.literal(tabName(i)), mouseX, mouseY);
                return;
            }
        }

        if (mode == Mode.PROCESS) {
            return;
        }

        int index = rowIndexAt(mouseX, mouseY);

        if (index < 0) {
            return;
        }

        Row row = rows.get(index);

        if (row.extra != null && inside(mouseX, mouseY, extraX(), buttonY(rowY(index)), EXTRA_W, BTN_H)) {
            g.setTooltipForNextFrame(font, Component.literal("16색 중에서 고르기"), mouseX, mouseY);
            return;
        }

        if (!row.tooltip.isEmpty()) {
            g.setComponentTooltipForNextFrame(font, row.tooltip, mouseX, mouseY);
        }
    }

    /** 판매 줄 설명 — 예전 상자 창 판매의 설명 줄에 "몇 개 더 팔면 내려가는지"를 더했다. */
    private static List<Component> sellDetails(ItemStack stack, ShopWindowPayload.SellEntry entry) {

        int percent = entry.percent();
        List<Component> lines = new ArrayList<>();

        lines.add(stack.getItemName().copy().withStyle(ChatFormatting.WHITE));

        if (!entry.ingredients().isEmpty()) {
            lines.add(gray("재료: " + entry.ingredients()));
        }

        lines.add(gray("보유량: ").append(Component.literal(String.format("%,d", entry.held()))
                .withStyle(ChatFormatting.WHITE)));

        MutableComponent price = Component.literal("판매 가격: ").withStyle(ChatFormatting.YELLOW)
                .append(Component.literal(entry.unit() > 0 ? String.format("%,d 잎", entry.unit()) : "1 잎 미만")
                        .withStyle(ChatFormatting.WHITE));
        if (percent < 100) {
            price.append(gray(" (제값 " + String.format("%,d", entry.base()) + ")"));
        }
        lines.add(price);

        if (entry.quota() <= 0) {
            return lines;
        }

        MutableComponent today = gray("오늘 판매: ").append(Component.literal(
                String.format("%,d / 제값 %,d개", entry.sold(), entry.quota())).withStyle(tierFormat(percent)));
        if (!entry.group().isEmpty()) {
            today.append(gray(" (" + entry.group() + " 합산)"));
        }
        lines.add(today);

        lines.add(gray("시세: ").append(Component.literal(percent + "%").withStyle(tierFormat(percent)))
                .append(gray(percent >= 100 ? "" : " · 자정에 회복")));

        int next = SellLedger.nextBoundary(entry.quota(), entry.sold());
        if (next != Integer.MAX_VALUE) {
            lines.add(gray(String.format("%,d개 더 팔면 시세 %d%%", next - entry.sold(),
                    SellLedger.percentAt(entry.quota(), next))));
        }

        return lines;
    }

    /** 구매 줄 설명 — 아이템 자신의 설명(모드 아이템) + 가격 + 가진 수. */
    private List<Component> buyDetails(ItemStack stack, ShopWindowPayload.BuyEntry entry) {

        List<Component> lines = new ArrayList<>();
        lines.add(ShopCatalog.buyName(stack.getItem()));

        ItemLore lore = stack.getItem().components().get(DataComponents.LORE);
        if (lore != null) {
            lines.addAll(lore.lines());
        }

        lines.add(priceLine(entry.price()));
        lines.add(gray("보유: ").append(Component.literal(String.format("%,d개", entry.held()))
                .withStyle(ChatFormatting.WHITE)));

        return lines;
    }

    /** "구매 가격: N 잎" — 지금 잎으로 살 수 있으면 초록, 모자라면 빨강(예전 상자 창과 같다). */
    private Component priceLine(long price) {
        return Component.literal("구매 가격: ").withStyle(ChatFormatting.YELLOW)
                .append(Component.literal(String.format("%,d 잎", price))
                        .withStyle(coins >= price ? ChatFormatting.GREEN : ChatFormatting.RED));
    }

    // =========================
    // 누르기
    // =========================

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {

        if (event.button() != 0) {
            return super.mouseClicked(event, doubleClick);
        }

        double mx = event.x();
        double my = event.y();

        // 작은 칸이 열려 있으면 그것부터 — 바깥을 누르면 닫기만 한다
        if (popup != null) {

            Popup pop = popup;
            int option = optionAt(mx, my);
            int cell = cellAt(mx, my);

            if (option >= 0) {
                if (pop.options.get(option).enabled()) {
                    popup = null;
                    pop.options.get(option).action().run();
                }
            } else if (cell >= 0) {
                popup = null;
                pop.onPick.accept(cell);
                click();
            } else {
                int[] at = popupAt(pop);
                if (!inside(mx, my, at[0], at[1], pop.width, popupH(pop))) {
                    popup = null;
                }
            }
            return true;
        }

        List<Mode> modes = modes();
        for (int i = 0; i < modes.size(); i++) {
            Mode each = modes.get(i);
            if (each != mode && inside(mx, my, pillX(i), top + 5, pillW(each), PILL_H)) {
                mode = each;
                lastMode = each;
                rebuild();
                click();
                return true;
            }
        }

        List<ItemStack> icons = tabIcons();
        for (int i = 0; i < icons.size(); i++) {
            if (i != tab() && inside(mx, my, left - TAB_OUT + 3, tabY(i), TAB_OUT - 3, TAB_H)) {
                tabs[mode.ordinal()] = i;
                LAST_TAB[mode.ordinal()] = i;
                rebuild();
                click();
                return true;
            }
        }

        if (mode == Mode.PROCESS) {
            int[] b = processButton();
            if (inside(mx, my, b[0], b[1], b[2], b[3]) && stones > 0 && coins >= ShopManager.PROCESS_COST) {
                send(ShopActionPayload.process(session));
                return true;
            }
            return super.mouseClicked(event, doubleClick);
        }

        if (maxScroll() > 0 && inside(mx, my, trackX() - 1, listY(), BAR_W + 2, listH())) {
            // 막대를 잡으면 끌고, 빈 곳을 누르면 그 자리로 옮긴 뒤 끈다
            if (!inside(mx, my, trackX() - 1, thumbY(), BAR_W + 2, thumbH())) {
                scrollToThumb(my - thumbH() / 2.0);
            }
            dragging = true;
            dragGrab = my - thumbY();
            return true;
        }

        int index = rowIndexAt(mx, my);

        if (index >= 0) {

            Row row = rows.get(index);

            if (row.onExtra != null && inside(mx, my, extraX(), buttonY(rowY(index)), EXTRA_W, BTN_H)) {
                row.onExtra.run();
                click();
                return true;
            }

            if (row.onClick != null) {
                row.onClick.run();
                click();
                return true;
            }
        }

        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        dragging = false;
        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {

        if (dragging) {
            scrollToThumb(event.y() - dragGrab);
            return true;
        }

        return super.mouseDragged(event, dx, dy);
    }

    private void scrollToThumb(double thumbTop) {
        double room = listH() - thumbH();
        double t = room <= 0 ? 0 : (thumbTop - listY()) / room;
        setScroll(t * maxScroll());
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        // 작은 칸은 줄에 붙어 있어서 목록이 움직이면 닫는다
        popup = null;
        setScroll(scroll() - scrollY * (ROW_H + ROW_GAP) / 2.0);
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {

        if (event.isEscape() && popup != null) {
            popup = null;
            return true;
        }

        // 상자 창처럼 인벤토리 키(E)로도 닫힌다
        if (minecraft.options.keyInventory.matches(event)) {
            onClose();
            return true;
        }

        return super.keyPressed(event);
    }

    @Override
    public void tick() {
        if (deltaTicks > 0) {
            deltaTicks--;
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    /** 닫히거나 다른 창으로 바뀌면 서버에 알린다 — 서버는 그 뒤로 이 창의 누름을 안 받는다. */
    @Override
    public void removed() {
        send(ShopActionPayload.close(session));
        super.removed();
    }

    // =========================
    // 미리보기({@link DevPreview})
    // =========================

    /** 위 칸 단추(판매 0 · 구매 1 · 가공 2 · 이름 꾸미기 3) 가운데 — 진짜 누르기({@link #mouseClicked})로 시험한다. */
    int[] previewPill(int index) {
        int at = modes().indexOf(Mode.values()[index]);
        return new int[]{pillX(at) + pillW(Mode.values()[index]) / 2, top + 5 + PILL_H / 2};
    }

    int[] previewTab(int index) {
        return new int[]{left - TAB_OUT / 2, tabY(index) + TAB_H / 2};
    }

    int[] previewRow(int index) {
        return new int[]{listX() + 70, rowY(index) + ROW_H / 2};
    }

    int[] previewExtra(int index) {
        return new int[]{extraX() + EXTRA_W / 2, buttonY(rowY(index)) + BTN_H / 2};
    }

    int[] previewOption(int index) {
        int[] at = popupAt(popup);
        return new int[]{at[0] + popup.width / 2, optionY(at[1], popup, index) + OPT_H / 2};
    }

    int[] previewCell(int index) {
        int[] at = popupAt(popup);
        return new int[]{at[0] + 4 + (index % 4) * CELL + CELL / 2, at[1] + 15 + (index / 4) * CELL + CELL / 2};
    }

    int[] previewProcess() {
        int[] b = processButton();
        return new int[]{b[0] + b[2] / 2, b[1] + b[3] / 2};
    }

    void previewScroll(double value) {
        setScroll(value);
    }

    void previewGain(long amount) {
        delta = amount;
        deltaTicks = DELTA_TICKS * 2 / 3;
    }

    long previewCoins() {
        return coins;
    }

    int previewStones() {
        return stones;
    }

    String previewTitle() {
        return title == null ? "" : title.id();
    }

    boolean previewOwns(String titleId) {
        return ownedTitles.contains(titleId);
    }

    ShopWindowPayload.SellEntry previewSell(Item item) {
        Identifier id = BuiltInRegistries.ITEM.getKey(item);
        return sell.stream().filter(entry -> entry.item().equals(id)).findFirst().orElse(null);
    }

    ShopWindowPayload.BuyEntry previewBuy(Item item) {
        Identifier id = BuiltInRegistries.ITEM.getKey(item);
        return buy.stream().filter(entry -> entry.item().equals(id)).findFirst().orElse(null);
    }

    // =========================
    // 도우미
    // =========================

    private static void send(CustomPacketPayload payload) {
        if (ClientPlayNetworking.canSend(payload.type())) {
            ClientPlayNetworking.send(payload);
        }
    }

    private static void click() {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0f));
    }

    /** 칸에 안 들어가면 뒤를 자르고 "…". */
    private String fit(String text, int width) {

        if (font.width(text) <= width) {
            return text;
        }

        return font.plainSubstrByWidth(text, Math.max(0, width - font.width("…"))) + "…";
    }

    private static MutableComponent gray(String text) {
        return Component.literal(text).withStyle(ChatFormatting.GRAY);
    }

    private static int tierColor(int percent) {
        return percent >= 100 ? C_GOOD : percent >= 70 ? C_OK : percent >= 40 ? C_LOW : C_BAD;
    }

    private static ChatFormatting tierFormat(int percent) {
        return percent >= 100 ? ChatFormatting.GREEN : percent >= 70 ? ChatFormatting.YELLOW
                : percent >= 40 ? ChatFormatting.GOLD : ChatFormatting.RED;
    }

    /** 모서리를 깎은 사각형 하나. */
    private static void round(GuiGraphicsExtractor g, int x, int y, int w, int h, int r, int color) {

        int[] inset = INSETS[Math.min(r, INSETS.length - 1)];

        for (int i = 0; i < inset.length; i++) {
            g.fill(x + inset[i], y + i, x + w - inset[i], y + i + 1, color);
            g.fill(x + inset[i], y + h - 1 - i, x + w - inset[i], y + h - i, color);
        }

        g.fill(x, y + inset.length, x + w, y + h - inset.length, color);
    }

    /** 테두리 한 칸이 있는 둥근 상자. */
    private static void box(GuiGraphicsExtractor g, int x, int y, int w, int h, int r, int fill, int edge) {
        round(g, x, y, w, h, r, edge);
        round(g, x + 1, y + 1, w - 2, h - 2, Math.max(r - 1, 0), fill);
    }
}
