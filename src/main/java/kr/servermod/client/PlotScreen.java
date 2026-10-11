package kr.servermod.client;

import kr.servermod.plot.PlotActionPayload;
import kr.servermod.plot.PlotWindowPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.List;

import static kr.servermod.client.LeafUi.*;

/**
 * 부지 관리 창 — 본 월드 부지 32칸을 실제 배치대로 그린 지도와, 고른 부지의 정보·단추(10-10 사용자: 상자 창 대신
 * "우리가 바꾼 듯이 직접 만들어서").
 *
 * <p>지도는 <b>동쪽이 위</b> — 마을에서 부지로 걸어가며 보는 모양 그대로 1~8번이 윗줄 왼쪽부터, 9번부터 둘째 줄이다
 * (10-11 사용자가 실제 부지에 번호를 적은 그림. 처음엔 북쪽이 위라 번호가 세로로 내려가 헷갈렸다). 그래서 북쪽은 왼쪽.
 *
 * <pre>
 *   [부지 관리  내 부지 2 / 4칸                      잎 123,456]
 *   [ ◀북  [ 1][ 2][ 3][ 4][ 5][ 6][ 7][ 8]                  ]   ← 지도(창 너비 전체)
 *   [      [ 9][10] …                                        ]
 *   [12번 부지 (딱지)                               (경매 등록)]   ← 고른 부지
 *   [주인 · 값 · 반납하면 · 경매 · 좌표    (구매하기)/(반납하기)]
 *   [■빈 땅 ■내 땅 ■남의 땅 ■경매 중               (경매장)(승인)]
 * </pre>
 *
 * <p>지도 칸을 누르면 고르기만 한다 — 사기·반납은 오른쪽 단추로(반납은 건물이 모두 없어지니 확인을 한 번 더). 경매(경매장 ·
 * 경매 등록 · 승인 관리)는 아직 상자 창이라 누르면 그 창이 열린다. 값은 전부 서버가 보낸다({@link PlotWindowPayload}).
 */
public final class PlotScreen extends Screen {

    // =========================
    // 크기 (GUI 픽셀)
    // =========================

    private static final int W = 300;
    private static final int H = 235;
    private static final int HEADER = 24;
    private static final int PAD = 7;
    /** 지도 칸(창 너비 전체)과 그 아래 고른 부지 칸의 높이. */
    private static final int MAP_H = 100;
    private static final int DETAIL_H = 74;
    private static final int BTN_W = 74;
    private static final int BTN_H = 16;
    private static final int POP_W = 164;
    private static final int POP_H = 76;

    /** 칸 색 — 빈 땅 · 내 땅 · 남의 땅 · 경매 중. */
    private static final int C_FREE = 0xFF8BC96A;
    private static final int C_MINE = 0xFF5B8FD9;
    private static final int C_OTHER = 0xFFD0675A;
    private static final int C_AUCTION = 0xFFE39B3A;
    private static final int C_SELECT = 0xFFFFF4B0;

    private int session;
    private long coins;
    private boolean admin;
    private int owned;
    private int maxPlots;
    private long price;
    private long refund;
    private List<PlotWindowPayload.Entry> plots = List.of();

    /** 고른 부지 번호. 없으면 0. */
    private int selected;
    /** 반납 확인 칸이 떠 있는지. */
    private boolean confirming;

    private long delta;
    private int deltaTicks;

    private int left;
    private int top;

    PlotScreen(PlotWindowPayload payload) {
        super(Component.literal("부지 관리"));
        apply(payload);
    }

    /** 서버가 보낸 창 내용을 받는다 — 새 창을 열거나, 열려 있는 창을 바꾼다. */
    static void register() {
        ClientPlayNetworking.registerGlobalReceiver(PlotWindowPayload.TYPE, (payload, context) -> {

            Minecraft minecraft = Minecraft.getInstance();

            if (minecraft.gui.screen() instanceof PlotScreen open
                    && (payload.open() || open.session == payload.session())) {
                open.update(payload);
            } else if (payload.open()) {
                minecraft.gui.setScreen(new PlotScreen(payload));
            }
        });
    }

    void update(PlotWindowPayload payload) {

        long before = coins;

        apply(payload);

        if (coins != before) {
            delta = coins - before;
            deltaTicks = DELTA_TICKS;
        }

        // 반납이 끝났거나 경매가 걸렸으면 확인 칸을 닫는다
        PlotWindowPayload.Entry entry = entry(selected);
        if (entry == null || entry.status() != PlotWindowPayload.MINE || entry.auction()) {
            confirming = false;
        }
    }

    private void apply(PlotWindowPayload payload) {
        session = payload.session();
        coins = payload.coins();
        admin = payload.admin();
        owned = payload.owned();
        maxPlots = payload.maxPlots();
        price = payload.price();
        refund = payload.refund();
        plots = payload.plots();
    }

    @Override
    protected void init() {
        left = (width - W) / 2;
        top = (height - H) / 2;
    }

    // =========================
    // 자리
    // =========================

    private int bodyY() {
        return top + HEADER + 6;
    }

    private int bodyW() {
        return W - PAD * 2;
    }

    private int detailX() {
        return left + PAD;
    }

    private int detailY() {
        return bodyY() + MAP_H + 5;
    }

    private int detailW() {
        return bodyW();
    }

    private int bottomY() {
        return detailY() + DETAIL_H + 5;
    }

    /**
     * 지도 — 부지 전부를 감싸는 네모를 칸 안에 비율대로, 동쪽이 위. 화면 오른쪽 = 남(+z), 아래 = 서(-x).
     * {맨 북쪽 z, 맨 동쪽 x(끝 +1), 블록당 픽셀 ×1000, 왼쪽 위 x, 왼쪽 위 y}
     */
    private int[] mapFrame() {

        int minX = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE;
        int minZ = Integer.MAX_VALUE;
        int maxZ = Integer.MIN_VALUE;
        for (PlotWindowPayload.Entry each : plots) {
            minX = Math.min(minX, each.minX());
            maxX = Math.max(maxX, each.maxX() + 1);
            minZ = Math.min(minZ, each.minZ());
            maxZ = Math.max(maxZ, each.maxZ() + 1);
        }

        // 왼쪽에 "◀ 북" 자리를 남긴다
        int innerW = bodyW() - 40;
        int innerH = MAP_H - 12;
        double scale = Math.min(innerW / (double) Math.max(1, maxZ - minZ), innerH / (double) Math.max(1, maxX - minX));
        int w = (int) Math.round((maxZ - minZ) * scale);
        int h = (int) Math.round((maxX - minX) * scale);
        int x0 = left + PAD + (bodyW() - w) / 2;
        int y0 = bodyY() + 6 + (innerH - h) / 2;

        return new int[]{minZ, maxX, (int) Math.round(scale * 1000), x0, y0};
    }

    /** 부지 한 칸의 화면 네모 {x, y, w, h} — 이웃 칸과 1칸 띄운다. z 가 가로, 동쪽(x 큰 쪽)이 위. */
    private int[] cell(PlotWindowPayload.Entry entry, int[] frame) {
        double scale = frame[2] / 1000.0;
        int x = frame[3] + (int) Math.round((entry.minZ() - frame[0]) * scale);
        int y = frame[4] + (int) Math.round((frame[1] - (entry.maxX() + 1)) * scale);
        int x2 = frame[3] + (int) Math.round((entry.maxZ() + 1 - frame[0]) * scale);
        int y2 = frame[4] + (int) Math.round((frame[1] - entry.minX()) * scale);
        return new int[]{x, y, Math.max(2, x2 - x - 1), Math.max(2, y2 - y - 1)};
    }

    private PlotWindowPayload.Entry cellAt(double mx, double my) {
        if (plots.isEmpty()) {
            return null;
        }
        int[] frame = mapFrame();
        for (PlotWindowPayload.Entry each : plots) {
            int[] c = cell(each, frame);
            if (inside(mx, my, c[0], c[1], c[2], c[3])) {
                return each;
            }
        }
        return null;
    }

    private PlotWindowPayload.Entry entry(int id) {
        return plots.stream().filter(each -> each.id() == id).findFirst().orElse(null);
    }

    /** 고른 부지 칸 오른쪽 아래 단추 — 구매하기 / 반납하기. {x, y, w, h} */
    private int[] mainButton() {
        return new int[]{detailX() + detailW() - BTN_W - 6, detailY() + DETAIL_H - BTN_H - 6, BTN_W, BTN_H};
    }

    /** 그 위 — 경매 등록. */
    private int[] listButton() {
        int[] main = mainButton();
        return new int[]{main[0], main[1] - BTN_H - 4, BTN_W, BTN_H};
    }

    private int[] marketButton() {
        int w = 50;
        int x = left + W - PAD - w - (admin ? 56 + 4 : 0);
        return new int[]{x, bottomY(), w, 14};
    }

    private int[] adminButton() {
        return new int[]{left + W - PAD - 56, bottomY(), 56, 14};
    }

    private int popX() {
        return left + (W - POP_W) / 2;
    }

    private int popY() {
        return bodyY() + (MAP_H + 5 + DETAIL_H - POP_H) / 2;
    }

    private int[] popYes() {
        return new int[]{popX() + 6, popY() + POP_H - BTN_H - 6, 74, BTN_H};
    }

    private int[] popNo() {
        return new int[]{popX() + POP_W - 74 - 6, popY() + POP_H - BTN_H - 6, 74, BTN_H};
    }

    /** 고른 빈 땅을 지금 살 수 있는지 — 안 되면 이유, 되면 null. */
    private String buyBlocker() {
        if (owned >= maxPlots) {
            return "개인 소유 상한 도달";
        }
        if (coins < price) {
            return String.format("잎이 %,d 모자라요", price - coins);
        }
        return null;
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

        boolean live = !confirming;

        panel(g, left, top, W, H, HEADER, PAD);
        g.text(font, "부지 관리", left + PAD + 2, top + 8, C_TEXT, false);
        g.text(font, "내 부지 " + owned + " / " + maxPlots + "칸", left + PAD + 2 + font.width("부지 관리") + 8, top + 8,
                C_SUB, false);
        drawLeaves(g, font, left + W - PAD, top, coins);

        drawMap(g, live ? mouseX : -1, live ? mouseY : -1);
        drawDetail(g, live ? mouseX : -1, live ? mouseY : -1);
        drawBottom(g, live ? mouseX : -1, live ? mouseY : -1);

        LeafUi.drawDelta(g, font, left + W - PAD, top + HEADER - 1, delta, deltaTicks);

        if (confirming) {
            g.nextStratum();
            drawConfirm(g, mouseX, mouseY);
            return;
        }

        tooltips(g, mouseX, mouseY);
    }

    private void drawMap(GuiGraphicsExtractor g, int mouseX, int mouseY) {

        int x = left + PAD;
        int y = bodyY();
        box(g, x, y, bodyW(), MAP_H, 3, C_CARD, C_CARD_EDGE);

        if (plots.isEmpty()) {
            return;
        }

        int[] frame = mapFrame();
        // 동쪽이 위라 북쪽은 왼쪽
        String north = "◀ 북";
        g.text(font, north, frame[3] - 8 - font.width(north), y + MAP_H / 2 - 4, C_SUB, false);
        PlotWindowPayload.Entry hovered = cellAt(mouseX, mouseY);

        for (PlotWindowPayload.Entry each : plots) {

            int[] c = cell(each, frame);
            int color = each.auction() ? C_AUCTION : each.status() == PlotWindowPayload.MINE ? C_MINE
                    : each.status() == PlotWindowPayload.OTHER ? C_OTHER : C_FREE;

            if (each.id() == selected) {
                g.fill(c[0] - 1, c[1] - 1, c[0] + c[2] + 1, c[1] + c[3] + 1, C_OUTLINE);
                g.fill(c[0], c[1], c[0] + c[2], c[1] + c[3], C_SELECT);
                g.fill(c[0] + 1, c[1] + 1, c[0] + c[2] - 1, c[1] + c[3] - 1, color);
            } else {
                g.fill(c[0], c[1], c[0] + c[2], c[1] + c[3], color);
                if (each == hovered) {
                    g.fill(c[0], c[1], c[0] + c[2], c[1] + c[3], 0x40FFFFFF);
                }
            }

            String number = String.valueOf(each.id());
            if (font.width(number) <= c[2]) {
                g.text(font, number, c[0] + (c[2] - font.width(number) + 1) / 2, c[1] + (c[3] - 7) / 2, C_WHITE, true);
            }
        }
    }

    private void drawDetail(GuiGraphicsExtractor g, int mouseX, int mouseY) {

        int x = detailX();
        int y = detailY();
        int w = detailW();
        // 글은 왼쪽, 단추는 오른쪽 세로로
        int textW = w - 16 - BTN_W - 6;
        box(g, x, y, w, DETAIL_H, 3, C_CARD, C_CARD_EDGE);

        PlotWindowPayload.Entry entry = entry(selected);

        if (entry == null) {
            g.text(font, "지도에서 부지를 눌러 보세요", x + 8, y + 7, C_TEXT, false);
            g.text(font, String.format("빈 땅은 %,d 잎에 살 수 있어요", price), x + 8, y + 22, C_SUB, false);
            g.text(font, "한 사람 최대 " + maxPlots + "칸", x + 8, y + 33, C_SUB, false);
            g.text(font, String.format("반납하면 %,d 잎을 돌려받아요", refund), x + 8, y + 44, C_SUB, false);
            g.text(font, "(건물은 모두 초기화)", x + 8, y + 55, C_SUB, false);
            return;
        }

        // 이름 · 상태 딱지
        String title = entry.id() + "번 부지";
        g.text(font, title, x + 8, y + 7, C_TEXT, false);
        String tag = entry.auction() ? "경매 중" : entry.status() == PlotWindowPayload.MINE ? "내 부지"
                : entry.status() == PlotWindowPayload.OTHER ? "주인 있음" : "빈 땅";
        int tagColor = entry.auction() ? C_AUCTION : entry.status() == PlotWindowPayload.MINE ? C_MINE
                : entry.status() == PlotWindowPayload.OTHER ? C_OTHER : C_FREE;
        int tagX = x + 8 + font.width(title) + 6;
        round(g, tagX, y + 5, font.width(tag) + 6, 11, 1, tagColor);
        g.text(font, tag, tagX + 3, y + 7, C_WHITE, false);

        int line = y + 21;

        if (entry.status() == PlotWindowPayload.FREE) {
            g.text(font, "비어 있어요 — 살 수 있어요", x + 8, line, C_GOOD, false);
            g.text(font, String.format("값 %,d 잎", price), x + 8, line + 11, C_TEXT, false);
            g.text(font, "지금 " + owned + "칸 · 한 사람 최대 " + maxPlots + "칸", x + 8, line + 22, C_SUB, false);
        } else if (entry.status() == PlotWindowPayload.MINE) {
            g.text(font, "내 땅이에요", x + 8, line, C_MINE, false);
            if (entry.auction()) {
                g.text(font, fit(font, "경매: " + entry.state(), textW), x + 8, line + 11, C_AUCTION, false);
                g.text(font, "경매가 끝날 때까지 반납할 수 없어요", x + 8, line + 22, C_SUB, false);
            } else {
                g.text(font, String.format("반납하면 +%,d 잎", refund), x + 8, line + 11, C_TEXT, false);
                g.text(font, "(건물은 모두 초기화돼요)", x + 8, line + 22, C_SUB, false);
            }
        } else {
            g.text(font, fit(font, "주인: " + entry.owner(), textW), x + 8, line, C_TEXT, false);
            if (entry.auction()) {
                g.text(font, fit(font, "경매: " + entry.state(), textW), x + 8, line + 11, C_AUCTION, false);
                g.text(font, "경매장에서 입찰할 수 있어요", x + 8, line + 22, C_SUB, false);
            }
        }

        g.text(font, "X " + entry.minX() + " ~ " + entry.maxX() + " · Z " + entry.minZ() + " ~ " + entry.maxZ(),
                x + 8, line + 36, C_SUB, false);

        // 단추
        int[] main = mainButton();
        if (entry.status() == PlotWindowPayload.FREE) {
            boolean ok = buyBlocker() == null;
            drawButton(g, font, main[0], main[1], main[2], main[3], "구매하기", ok ? BUTTON_ON : BUTTON_OFF,
                    ok && inside(mouseX, mouseY, main[0], main[1], main[2], main[3]));
        } else if (entry.status() == PlotWindowPayload.MINE && !entry.auction()) {
            drawButton(g, font, main[0], main[1], main[2], main[3], "반납하기", BUTTON_ON,
                    inside(mouseX, mouseY, main[0], main[1], main[2], main[3]));
            int[] list = listButton();
            drawButton(g, font, list[0], list[1], list[2], list[3], "경매 등록", BUTTON_ON,
                    inside(mouseX, mouseY, list[0], list[1], list[2], list[3]));
        }
    }

    private void drawBottom(GuiGraphicsExtractor g, int mouseX, int mouseY) {

        // 색 안내
        int x = left + PAD + 2;
        int y = bottomY() + 3;
        String[] labels = {"빈 땅", "내 땅", "남의 땅", "경매 중"};
        int[] colors = {C_FREE, C_MINE, C_OTHER, C_AUCTION};
        for (int i = 0; i < labels.length; i++) {
            g.fill(x, y, x + 8, y + 8, colors[i]);
            g.text(font, labels[i], x + 11, y, C_SUB, false);
            x += 11 + font.width(labels[i]) + 8;
        }

        int[] market = marketButton();
        drawButton(g, font, market[0], market[1], market[2], market[3], "경매장", BUTTON_ON,
                inside(mouseX, mouseY, market[0], market[1], market[2], market[3]));
        if (admin) {
            int[] approve = adminButton();
            drawButton(g, font, approve[0], approve[1], approve[2], approve[3], "승인 관리", BUTTON_ON,
                    inside(mouseX, mouseY, approve[0], approve[1], approve[2], approve[3]));
        }
    }

    private void drawConfirm(GuiGraphicsExtractor g, int mouseX, int mouseY) {

        int x = popX();
        int y = popY();
        round(g, x + 2, y + 3, POP_W, POP_H, 3, C_SHADOW);
        box(g, x, y, POP_W, POP_H, 3, C_PANEL_LIGHT, C_OUTLINE);
        centered(g, font, selected + "번 부지를 반납할까요?", x + POP_W / 2, y + 7, C_TEXT);
        centered(g, font, String.format("+%,d 잎을 돌려받아요", refund), x + POP_W / 2, y + 21, C_GOOD);
        centered(g, font, "건물은 모두 초기화돼요", x + POP_W / 2, y + 32, C_BAD);

        int[] yes = popYes();
        drawButton(g, font, yes[0], yes[1], yes[2], yes[3], "반납하기", BUTTON_ON,
                inside(mouseX, mouseY, yes[0], yes[1], yes[2], yes[3]));
        int[] no = popNo();
        boolean overNo = inside(mouseX, mouseY, no[0], no[1], no[2], no[3]);
        box(g, no[0], no[1], no[2], no[3], 2, overNo ? C_CARD_HOVER : C_CARD, C_CARD_EDGE);
        centered(g, font, "취소", no[0] + no[2] / 2, no[1] + 4, C_TEXT);
    }

    private void tooltips(GuiGraphicsExtractor g, int mouseX, int mouseY) {

        PlotWindowPayload.Entry entry = entry(selected);
        int[] main = mainButton();

        if (entry != null && entry.status() == PlotWindowPayload.FREE && buyBlocker() != null
                && inside(mouseX, mouseY, main[0], main[1], main[2], main[3])) {
            g.setTooltipForNextFrame(font, Component.literal(buyBlocker()), mouseX, mouseY);
            return;
        }

        PlotWindowPayload.Entry hovered = cellAt(mouseX, mouseY);
        if (hovered != null) {
            String status = hovered.auction() ? "경매 중" : hovered.status() == PlotWindowPayload.MINE ? "내 부지"
                    : hovered.status() == PlotWindowPayload.OTHER ? "주인 " + hovered.owner() : "빈 땅";
            g.setTooltipForNextFrame(font, Component.literal(hovered.id() + "번 부지 · " + status), mouseX, mouseY);
        }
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

        // 반납 확인 칸이 열려 있으면 그것부터 — 바깥을 누르면 닫기만 한다
        if (confirming) {
            int[] yes = popYes();
            if (inside(mx, my, yes[0], yes[1], yes[2], yes[3])) {
                send(PlotActionPayload.of(session, PlotActionPayload.RELEASE, selected));
                click();
            } else {
                click();
            }
            confirming = false;
            return true;
        }

        PlotWindowPayload.Entry cell = cellAt(mx, my);
        if (cell != null) {
            selected = cell.id();
            click();
            return true;
        }

        PlotWindowPayload.Entry entry = entry(selected);
        int[] main = mainButton();
        int[] list = listButton();

        if (entry != null && inside(mx, my, main[0], main[1], main[2], main[3])) {
            if (entry.status() == PlotWindowPayload.FREE && buyBlocker() == null) {
                send(PlotActionPayload.of(session, PlotActionPayload.BUY, entry.id()));
                click();
                return true;
            }
            if (entry.status() == PlotWindowPayload.MINE && !entry.auction()) {
                confirming = true;
                click();
                return true;
            }
        }

        if (entry != null && entry.status() == PlotWindowPayload.MINE && !entry.auction()
                && inside(mx, my, list[0], list[1], list[2], list[3])) {
            send(PlotActionPayload.of(session, PlotActionPayload.LIST, entry.id()));
            click();
            return true;
        }

        int[] market = marketButton();
        if (inside(mx, my, market[0], market[1], market[2], market[3])) {
            send(PlotActionPayload.of(session, PlotActionPayload.MARKET, 0));
            click();
            return true;
        }

        int[] approve = adminButton();
        if (admin && inside(mx, my, approve[0], approve[1], approve[2], approve[3])) {
            send(PlotActionPayload.of(session, PlotActionPayload.ADMIN, 0));
            click();
            return true;
        }

        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {

        if (event.isEscape() && confirming) {
            confirming = false;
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
        send(PlotActionPayload.close(session));
        super.removed();
    }

    // =========================
    // 미리보기({@link DevPreview})
    // =========================

    int[] previewCell(int id) {
        PlotWindowPayload.Entry entry = entry(id);
        int[] c = cell(entry, mapFrame());
        return new int[]{c[0] + c[2] / 2, c[1] + c[3] / 2};
    }

    int[] previewMain() {
        int[] b = mainButton();
        return new int[]{b[0] + b[2] / 2, b[1] + b[3] / 2};
    }

    int[] previewYes() {
        int[] b = popYes();
        return new int[]{b[0] + b[2] / 2, b[1] + b[3] / 2};
    }

    int[] previewList() {
        int[] b = listButton();
        return new int[]{b[0] + b[2] / 2, b[1] + b[3] / 2};
    }

    List<PlotWindowPayload.Entry> previewPlots() {
        return plots;
    }

    int[] previewMarket() {
        int[] b = marketButton();
        return new int[]{b[0] + b[2] / 2, b[1] + b[3] / 2};
    }

    PlotWindowPayload.Entry previewEntry(int id) {
        return entry(id);
    }

    int previewSelected() {
        return selected;
    }

    boolean previewConfirming() {
        return confirming;
    }

    long previewCoins() {
        return coins;
    }

    int previewOwned() {
        return owned;
    }
}
