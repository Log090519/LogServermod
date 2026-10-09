package kr.servermod.client;

import kr.servermod.ServerMod;
import kr.servermod.shop.SellActionPayload;
import kr.servermod.shop.SellLedger;
import kr.servermod.shop.SellScreenPayload;
import kr.servermod.shop.ShopCatalog;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;

/**
 * 전용 판매 창(10-09 사용자: "전용 GUI — 판매 창부터, 판매 단추는 수량 고르기").
 *
 * <p>사용자가 보여 준 다른 서버 상점(크림색 판·위쪽 동그란 탭·빨간 판매 단추)을 그대로 베끼지 말라고 해서
 * ("약간 바꿔야 함") 우리 것으로 바꿨다: 잎 색 판, 왼쪽 책갈피 탭, 머리에 내 잎, 아이콘 위 가진 개수, 가격 옆 시세 막대,
 * 초록 판매 단추. 줄을 누르면 수량 고르기(1·16·64·전부 + 받을 잎)가 뜬다.
 *
 * <p>값은 전부 서버가 보낸다({@link SellScreenPayload}) — 판 뒤에도 서버가 새 값을 보내면 그 자리에서 바꿔 그린다.
 * 그림 크기·색은 이 파일 맨 위 값만 바꾸면 된다. 모양 확인은 {@link DevPreview} 의 {@code shop} 장면.
 */
public final class SellShopScreen extends Screen {

    // =========================
    // 크기 (GUI 픽셀)
    // =========================

    private static final int W = 252;
    private static final int H = 200;
    private static final int HEADER = 24;
    private static final int PAD = 7;
    private static final int ROW_H = 36;
    private static final int ROW_GAP = 3;
    /** 책갈피가 판 밖으로 나온 길이·높이·간격. */
    private static final int TAB_OUT = 26;
    private static final int TAB_H = 24;
    private static final int TAB_GAP = 3;
    private static final int BAR_W = 5;
    private static final int BTN_W = 38;
    private static final int BTN_H = 16;
    private static final int POP_W = 124;
    private static final int OPT_H = 16;
    private static final int GAIN_TICKS = 30;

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
    private static final int C_WHITE = 0xFFFFFFFF;
    private static final int C_TRACK = 0xFFD3E0C0;
    private static final int C_THUMB = 0xFF7DA35C;
    private static final int C_THUMB_HOVER = 0xFF6A9049;
    private static final int C_FADE = 0xA0E7EFD9;
    private static final int C_BADGE = 0xE6FFFFFF;
    private static final int C_SHADOW = 0x50000000;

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
    // 상태
    // =========================

    private record Row(SellScreenPayload.Entry entry, ItemStack stack, Component name) {
    }

    /** 책갈피 아이콘 — 상자 창 판매 카테고리와 같은 것. */
    private final List<ItemStack> tabIcons = List.of(
            new ItemStack(Items.DIAMOND), new ItemStack(Items.WHEAT), new ItemStack(ShopCatalog.WILD_CABBAGES),
            new ItemStack(Items.COD), new ItemStack(ShopCatalog.MEALS_ICON), new ItemStack(ShopCatalog.TREATS_ICON));

    private int session;
    private long coins;
    private List<Row> rows = List.of();
    private List<Row> shown = List.of();

    /** 처음엔 농작물 — 가장 자주 파는 것. 카테고리마다 스크롤 자리를 기억한다. */
    private int category = 1;
    private final double[] scrolls = new double[SellScreenPayload.CATEGORIES.size()];

    /** 수량 고르기가 열린 줄. 없으면 null. */
    private Row popup;

    private boolean dragging;
    private double dragGrab;

    /** 방금 들어온 잎 — 머리의 잎 옆에 잠깐 떠오른다. */
    private long gain;
    private int gainTicks;

    private int left;
    private int top;

    /** 미리보기({@link DevPreview})가 마우스 자리를 대신 정할 때. 평소엔 -1. */
    static int previewMouseX = -1;
    static int previewMouseY = -1;

    SellShopScreen(SellScreenPayload payload) {
        super(Component.literal("판매"));
        apply(payload);
    }

    /** 서버가 보낸 창 내용을 받는다 — 새 창을 열거나, 열려 있는 창을 바꾼다. */
    static void register() {
        ClientPlayNetworking.registerGlobalReceiver(SellScreenPayload.TYPE, (payload, context) -> {

            Minecraft minecraft = Minecraft.getInstance();

            if (minecraft.gui.screen() instanceof SellShopScreen open
                    && (payload.open() || open.session == payload.session())) {
                open.update(payload);
            } else if (payload.open()) {
                minecraft.gui.setScreen(new SellShopScreen(payload));
            }
        });
    }

    void update(SellScreenPayload payload) {

        long before = coins;

        apply(payload);

        if (coins > before) {
            gain = coins - before;
            gainTicks = GAIN_TICKS;
        }
    }

    private void apply(SellScreenPayload payload) {

        session = payload.session();
        coins = payload.coins();

        List<Row> list = new ArrayList<>();

        for (SellScreenPayload.Entry entry : payload.entries()) {

            Item item = BuiltInRegistries.ITEM.getValue(entry.item());

            if (item == Items.AIR) {
                continue;
            }

            ItemStack stack = new ItemStack(item);
            list.add(new Row(entry, stack, stack.getItemName()));
        }

        rows = list;
        reshow();

        // 판 뒤엔 수량 고르기를 닫는다 — 값이 바뀌었으니 다시 열어 새 값을 보게
        popup = null;
    }

    private void reshow() {
        shown = rows.stream().filter(row -> row.entry().category() == category).toList();
        scrolls[category] = clamp(scrolls[category]);
    }

    // =========================
    // 자리
    // =========================

    @Override
    protected void init() {
        left = (width - W + TAB_OUT) / 2;
        top = (height - H) / 2;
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

    private int rowY(int index) {
        return listY() + index * (ROW_H + ROW_GAP) - (int) scrolls[category];
    }

    private int contentH() {
        return shown.isEmpty() ? 0 : shown.size() * ROW_H + (shown.size() - 1) * ROW_GAP;
    }

    private double maxScroll() {
        return Math.max(0, contentH() - listH());
    }

    private double clamp(double scroll) {
        return Math.max(0, Math.min(maxScroll(), scroll));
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
        return listY() + (max <= 0 ? 0 : (int) ((listH() - thumbH()) * scrolls[category] / max));
    }

    private int buttonX() {
        return listX() + listW() - BTN_W - 6;
    }

    private int buttonY(int rowY) {
        return rowY + (ROW_H - BTN_H) / 2;
    }

    private int popupH() {
        return 16 + SellScreenPayload.AMOUNTS.length * (OPT_H + 2) + 2;
    }

    /** 수량 고르기 자리 — 판매 단추 바로 아래, 판 밖으로 나가면 위로. */
    private int[] popupAt() {

        int index = shown.indexOf(popup);
        int by = buttonY(rowY(index));
        int x = buttonX() + BTN_W - POP_W;
        int y = by + BTN_H + 2;

        if (y + popupH() > top + H - 2) {
            y = by - 2 - popupH();
        }

        return new int[]{x, y};
    }

    private static boolean inside(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    private boolean inList(double mx, double my) {
        return inside(mx, my, listX(), listY(), listW(), listH());
    }

    /** 마우스가 가리키는 줄 — 목록 칸 밖이면 null. */
    private Row rowAt(double mx, double my) {

        if (!inList(mx, my)) {
            return null;
        }

        for (int i = 0; i < shown.size(); i++) {
            if (inside(mx, my, listX(), rowY(i), listW(), ROW_H)) {
                return shown.get(i);
            }
        }

        return null;
    }

    private int optionAt(double mx, double my) {

        if (popup == null) {
            return -1;
        }

        int[] at = popupAt();

        for (int i = 0; i < SellScreenPayload.AMOUNTS.length; i++) {
            if (inside(mx, my, at[0] + 3, optionY(at[1], i), POP_W - 6, OPT_H)) {
                return i;
            }
        }

        return -1;
    }

    private static int optionY(int popupY, int index) {
        return popupY + 15 + index * (OPT_H + 2);
    }

    private static int amountOf(SellScreenPayload.Entry entry, int option) {
        int amount = SellScreenPayload.AMOUNTS[option];
        return amount == SellActionPayload.ALL ? entry.held() : amount;
    }

    private static boolean canSell(SellScreenPayload.Entry entry, int option) {
        int amount = amountOf(entry, option);
        return amount > 0 && entry.held() >= amount;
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
        drawRows(g, mouseX, mouseY);
        drawScrollbar(g, mouseX, mouseY);

        if (popup != null) {
            // 줄의 글자·아이콘보다 위에 오게 층을 하나 올린다
            g.nextStratum();
            drawPopup(g, mouseX, mouseY);
            return;
        }

        tooltips(g, mouseX, mouseY);
    }

    private void drawPanel(GuiGraphicsExtractor g) {

        // 아래 그림자 → 테두리 → 판 → 위 밝은 줄·아래 어두운 줄
        round(g, left + 2, top + 3, W, H, 3, C_SHADOW);
        box(g, left, top, W, H, 3, C_PANEL, C_OUTLINE);
        g.fill(left + 3, top + 1, left + W - 3, top + 2, C_PANEL_LIGHT);
        g.fill(left + 3, top + H - 2, left + W - 3, top + H - 1, C_PANEL_SHADE);

        // 머리와 목록 사이 줄
        g.fill(left + PAD, top + HEADER, left + W - PAD, top + HEADER + 1, C_PANEL_SHADE);
    }

    /** 왼쪽 책갈피. 고른 것은 판 위에 그려 판과 이어 붙이고, 나머지는 판 뒤에 그려 끝이 판에 묻히게. */
    private void drawTabs(GuiGraphicsExtractor g, int mouseX, int mouseY, boolean selected) {

        for (int i = 0; i < tabIcons.size(); i++) {

            if ((i == category) != selected) {
                continue;
            }

            int y = tabY(i);

            if (selected) {
                int x = left - TAB_OUT;
                box(g, x, y, TAB_OUT + 4, TAB_H, 2, C_PANEL, C_OUTLINE);
                // 판과 맞닿는 쪽 테두리를 지워 이어 붙인다
                g.fill(left - 1, y + 1, left + 3, y + TAB_H - 1, C_PANEL);
                g.fill(x + 3, y + 1, left, y + 2, C_PANEL_LIGHT);
                g.item(tabIcons.get(i), x + (TAB_OUT - 16) / 2 + 1, y + (TAB_H - 16) / 2);
            } else {
                int x = left - TAB_OUT + 3;
                boolean hover = inside(mouseX, mouseY, x, y, TAB_OUT - 3, TAB_H);
                box(g, x, y + 1, TAB_OUT + 2, TAB_H - 2, 2, hover ? C_TAB_HOVER : C_TAB, C_OUTLINE);
                g.item(tabIcons.get(i), x + (TAB_OUT - 3 - 16) / 2, y + (TAB_H - 16) / 2);
                if (!hover) {
                    // 고르지 않은 책갈피는 아이콘을 흐리게
                    g.fill(x + 1, y + 2, x + TAB_OUT - 3, y + TAB_H - 2, 0x55C3D5AA);
                }
            }
        }
    }

    private void drawHeader(GuiGraphicsExtractor g, int mouseX, int mouseY) {

        // 상점 첫 화면으로 — 왼쪽 화살표
        int bx = left + PAD;
        int by = top + 6;
        boolean hover = inside(mouseX, mouseY, bx, by, 14, 12);
        box(g, bx, by, 14, 12, 2, hover ? C_CARD_HOVER : C_CARD, C_CARD_EDGE);
        int ax = bx + 4;
        int ay = by + 6;
        for (int i = 0; i < 4; i++) {
            g.fill(ax + i, ay - i, ax + i + 1, ay + i + 1, C_TEXT);
        }
        g.fill(ax + 1, ay, ax + 7, ay + 1, C_TEXT);

        String title = "판매 · " + SellScreenPayload.CATEGORIES.get(category);
        g.text(font, title, bx + 19, top + 8, C_TEXT, false);

        // 내 잎 — 오른쪽 끝에 잎 그림과 숫자
        String text = String.format("%,d", coins);
        int tx = left + W - PAD - font.width(text);
        g.text(font, text, tx, top + 8, C_TEXT, false);
        g.blitSprite(RenderPipelines.GUI_TEXTURED, LEAF, tx - 17, top + 4, 14, 15);

        // 방금 들어온 잎 — 잎 그림 왼쪽에 떴다가 살짝 오르며 사라진다
        if (gainTicks > 0) {
            String plus = "+" + String.format("%,d", gain);
            int alpha = Math.max(8, 255 * gainTicks / GAIN_TICKS);
            int rise = (GAIN_TICKS - gainTicks) / 8;
            g.text(font, plus, tx - 21 - font.width(plus), top + 8 - rise, (alpha << 24) | (C_GOOD & 0xFFFFFF), false);
        }
    }

    private void drawRows(GuiGraphicsExtractor g, int mouseX, int mouseY) {

        int x = listX();
        int w = listW();
        Row hovered = popup == null ? rowAt(mouseX, mouseY) : popup;

        g.enableScissor(x, listY(), x + w, listY() + listH());

        for (int i = 0; i < shown.size(); i++) {

            int y = rowY(i);

            if (y + ROW_H < listY() || y > listY() + listH()) {
                continue;
            }

            Row row = shown.get(i);
            SellScreenPayload.Entry entry = row.entry();
            boolean hover = row == hovered;
            boolean has = entry.held() > 0;

            box(g, x, y, w, ROW_H, 2, hover && has ? C_CARD_HOVER : C_CARD, C_CARD_EDGE);

            // 큰 아이콘 + 가진 개수(인벤토리처럼 오른쪽 아래). 없는 것은 흐리게
            g.pose().pushMatrix();
            g.pose().translate(x + 3, y + 2);
            g.pose().scale(2f, 2f);
            g.item(row.stack(), 0, 0);
            g.pose().popMatrix();

            if (has) {
                // 밝은 칸 위라 인벤토리처럼 흰 글씨면 안 읽힌다 — 작은 바탕에 진한 글씨
                String count = String.format("%,d", entry.held());
                int cx = x + 36 - font.width(count);
                round(g, cx - 2, y + 24, font.width(count) + 3, 11, 1, C_BADGE);
                g.text(font, count, cx, y + 26, C_TEXT, false);
            } else {
                g.fill(x + 3, y + 2, x + 35, y + 34, C_FADE);
            }

            // 이름
            int textX = x + 41;
            int nameW = buttonX() - 6 - textX;
            g.text(font, fit(row.name().getString(), nameW), textX, y + 7, C_TEXT, false);

            // 값 · 시세 막대 · 다음 하락까지
            int percent = entry.percent();
            String price = entry.unit() > 0 ? String.format("%,d 잎", entry.unit()) : "1 잎 미만";
            g.text(font, price, textX, y + 21, percent >= 100 ? C_TEXT : tierColor(percent), false);

            if (entry.quota() > 0) {
                int barX = textX + font.width(price) + 6;
                drawBar(g, barX, y + 22, percent);
                g.text(font, untilDrop(entry), barX + 35, y + 21, C_SUB, false);
            }

            drawButton(g, buttonX(), buttonY(y), BTN_W, BTN_H, "판매", has,
                    has && inside(mouseX, mouseY, buttonX(), buttonY(y), BTN_W, BTN_H));
        }

        g.disableScissor();

        if (shown.isEmpty()) {
            g.text(font, "팔 수 있는 것이 없어요", x + (w - font.width("팔 수 있는 것이 없어요")) / 2,
                    listY() + 30, C_SUB, false);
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

    private static String untilDrop(SellScreenPayload.Entry entry) {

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

    private void drawPopup(GuiGraphicsExtractor g, int mouseX, int mouseY) {

        int[] at = popupAt();
        int x = at[0];
        int y = at[1];
        SellScreenPayload.Entry entry = popup.entry();

        round(g, x + 2, y + 3, POP_W, popupH(), 3, C_SHADOW);
        box(g, x, y, POP_W, popupH(), 3, C_PANEL, C_OUTLINE);

        String head = "몇 개 팔까요?";
        g.text(font, head, x + 6, y + 4, C_TEXT, false);

        for (int i = 0; i < SellScreenPayload.AMOUNTS.length; i++) {

            int oy = optionY(y, i);
            boolean ok = canSell(entry, i);
            boolean hover = ok && inside(mouseX, mouseY, x + 3, oy, POP_W - 6, OPT_H);

            int amount = SellScreenPayload.AMOUNTS[i];
            String label = amount == SellActionPayload.ALL
                    ? String.format("전부 %,d개", entry.held()) : amount + "개";
            String reward = ok ? String.format("+%,d 잎", entry.quotes()[i]) : "부족";

            drawButton(g, x + 3, oy, POP_W - 6, OPT_H, null, ok, hover);
            int color = ok ? C_WHITE : 0xFFEEF1E8;
            g.text(font, label, x + 8, oy + 4, color, false);
            g.text(font, reward, x + POP_W - 8 - font.width(reward), oy + 4, color, false);
        }

        int option = optionAt(mouseX, mouseY);

        // 팔고 나면 시세가 내려가는 단추에만 — 안 내려가면 말할 게 없다
        if (option >= 0 && canSell(entry, option) && entry.percentsAfter()[option] < entry.percent()) {

            int after = entry.percentsAfter()[option];
            List<Component> lines = new ArrayList<>();

            lines.add(gray("판 뒤 시세: ").append(Component.literal(after + "%").withStyle(tierFormat(after))));
            if (after < 100) {
                lines.add(gray("시세는 자정에 제값으로 돌아와요"));
            }

            g.setComponentTooltipForNextFrame(font, lines, mouseX, mouseY);
        }
    }

    /** 초록 단추. 글자가 null 이면 바탕만. */
    private void drawButton(GuiGraphicsExtractor g, int x, int y, int w, int h, String label, boolean enabled,
                            boolean hover) {

        int fill = !enabled ? C_BUTTON_OFF : hover ? C_BUTTON_HOVER : C_BUTTON;
        box(g, x, y, w, h, 2, fill, enabled ? C_BUTTON_EDGE : C_BUTTON_OFF_EDGE);

        if (enabled) {
            // 아래쪽 한 줄 어둡게 — 눌리는 단추처럼
            g.fill(x + 2, y + h - 2, x + w - 2, y + h - 1, hover ? C_BUTTON : C_BUTTON_SHADE);
        }

        if (label != null) {
            g.text(font, label, x + (w - font.width(label)) / 2, y + (h - 8) / 2, enabled ? C_WHITE : 0xFFEEF1E8,
                    false);
        }
    }

    private void tooltips(GuiGraphicsExtractor g, int mouseX, int mouseY) {

        for (int i = 0; i < tabIcons.size(); i++) {
            int x = i == category ? left - TAB_OUT : left - TAB_OUT + 3;
            if (inside(mouseX, mouseY, x, tabY(i), left - x, TAB_H)) {
                g.setTooltipForNextFrame(font, Component.literal(SellScreenPayload.CATEGORIES.get(i)), mouseX, mouseY);
                return;
            }
        }

        if (inside(mouseX, mouseY, left + PAD, top + 6, 14, 12)) {
            g.setTooltipForNextFrame(font, Component.literal("상점 처음으로"), mouseX, mouseY);
            return;
        }

        Row row = rowAt(mouseX, mouseY);

        if (row != null) {
            g.setComponentTooltipForNextFrame(font, details(row), mouseX, mouseY);
        }
    }

    /** 줄에 마우스를 올리면 — 상자 창 판매의 설명 줄과 같은 내용에 "몇 개 더 팔면 내려가는지"를 더했다. */
    private static List<Component> details(Row row) {

        SellScreenPayload.Entry entry = row.entry();
        int percent = entry.percent();
        List<Component> lines = new ArrayList<>();

        lines.add(row.name().copy().withStyle(ChatFormatting.WHITE));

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

        // 수량 고르기가 열려 있으면 그것부터 — 바깥을 누르면 닫기만 한다
        if (popup != null) {

            int option = optionAt(mx, my);

            if (option >= 0) {
                if (canSell(popup.entry(), option)) {
                    send(SellActionPayload.sell(session, popup.entry().item(), SellScreenPayload.AMOUNTS[option]));
                    popup = null;
                }
            } else {
                int[] at = popupAt();
                if (!inside(mx, my, at[0], at[1], POP_W, popupH())) {
                    popup = null;
                }
            }
            return true;
        }

        for (int i = 0; i < tabIcons.size(); i++) {
            if (i != category && inside(mx, my, left - TAB_OUT + 3, tabY(i), TAB_OUT - 3, TAB_H)) {
                category = i;
                reshow();
                click();
                return true;
            }
        }

        if (inside(mx, my, left + PAD, top + 6, 14, 12)) {
            click();
            send(SellActionPayload.back(session));
            return true;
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

        Row row = rowAt(mx, my);

        if (row != null && row.entry().held() > 0) {
            popup = row;
            click();
            return true;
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
        scrolls[category] = clamp(t * maxScroll());
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        // 수량 고르기는 줄에 붙어 있어서 목록이 움직이면 닫는다
        popup = null;
        scrolls[category] = clamp(scrolls[category] - scrollY * (ROW_H + ROW_GAP) / 2.0);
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
        if (gainTicks > 0) {
            gainTicks--;
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    /** 닫히거나 다른 창으로 바뀌면 서버에 알린다 — 서버는 그 뒤로 이 창의 판매를 안 받는다. */
    @Override
    public void removed() {
        send(SellActionPayload.close(session));
        super.removed();
    }

    // =========================
    // 미리보기({@link DevPreview})
    // =========================

    /** 책갈피 가운데 — 미리보기가 진짜 누르기({@link #mouseClicked})로 시험한다. */
    int[] previewTab(int index) {
        return new int[]{left - TAB_OUT / 2, tabY(index) + TAB_H / 2};
    }

    /** 줄의 이름 쪽 가운데. */
    int[] previewRow(int index) {
        return new int[]{listX() + 70, rowY(index) + ROW_H / 2};
    }

    /** 수량 고르기의 단추 가운데. */
    int[] previewOption(int index) {
        int[] at = popupAt();
        return new int[]{at[0] + POP_W / 2, optionY(at[1], index) + OPT_H / 2};
    }

    /** "상점 처음으로" 단추 가운데. */
    int[] previewBack() {
        return new int[]{left + PAD + 7, top + 12};
    }

    long previewCoins() {
        return coins;
    }

    /** 이 품목 줄의 값 — 가진 수, 수량 단추별 받을 잎. 없으면 null. */
    SellScreenPayload.Entry previewEntry(Item item) {
        Identifier id = BuiltInRegistries.ITEM.getKey(item);
        return rows.stream().map(Row::entry).filter(entry -> entry.item().equals(id)).findFirst().orElse(null);
    }

    void previewScroll(double scroll) {
        scrolls[category] = clamp(scroll);
    }

    void previewGain(long amount) {
        gain = amount;
        gainTicks = GAIN_TICKS * 2 / 3;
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

        return font.plainSubstrByWidth(text, width - font.width("…")) + "…";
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
