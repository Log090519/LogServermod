package kr.servermod.client;

import kr.servermod.plot.AuctionActionPayload;
import kr.servermod.plot.AuctionWindowPayload;
import kr.servermod.plot.PlotAuctionManager;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;

import static kr.servermod.client.LeafUi.*;

/**
 * 경매 창 — 부지 관리 창의 "경매장"·"경매 등록"이 연다(10-11 사용자: 상자 창 대신 직접 그린 창, 승인 관리는 상자 창 그대로).
 *
 * <pre>
 *   경매장                                              경매 등록
 *   [부지 경매장                       잎 123,456]      [12번 부지 경매 등록              잎 123,456]
 *   [ 7번   32,000 ][ 7번 부지 (건물 유지)       ]      [ (건물 유지하고 판매) ][ (초기화하고 판매) ]
 *   [12번  100,000 ][ 시작가 · 현재가 · 최고 입찰자 ]      [ 등록비 · 승인하면 열려요 · 되돌릴 수 없어요 ]
 *   [  …           ][ 낙찰까지 4:12               ]      [(취소)                     (등록 신청)]
 *   [              ][ (입찰 33,000)(크게 37,000)   ]
 *   [(부지 관리로)                                ]
 * </pre>
 *
 * <p>값은 서버가 보낸다({@link AuctionWindowPayload}) — 누를 때마다 새 값이 오면 그 자리에서 바꿔 그린다. 입찰은 창에 보이는
 * 값 그대로 보내고, 그사이 값이 바뀌었으면 서버가 넣지 않고 새 값을 보낸다. 남은 시간은 받은 뒤로 창이 스스로 줄인다.
 * 모양 확인은 {@link DevPreview} 의 {@code auction}, 진짜 접속은 {@code auctionlive}.
 */
public final class AuctionScreen extends Screen {

    // =========================
    // 크기 (GUI 픽셀)
    // =========================

    private static final int W = 300;
    private static final int H = 206;
    private static final int HEADER = 24;
    private static final int PAD = 7;
    private static final int BODY_H = 150;
    private static final int LIST_W = 112;
    private static final int ROW_H = 16;
    private static final int BTN_H = 16;
    private static final int CHOICE_H = 92;

    private static final int C_SELECT = 0xFFFFF4B0;
    private static final int C_MINE = 0xFF5B8FD9;

    /** 경매 등록에서 고른 방식. */
    private static final int NONE = 0;
    private static final int KEEP = 1;
    private static final int RESET = 2;

    private int session;
    private int mode;
    private long coins;
    private int plotId;
    private long fee;
    private int settleMinutes;
    private List<AuctionWindowPayload.Entry> entries = List.of();

    /** 경매장에서 고른 부지. 없으면 0. */
    private int selected;
    /** 목록을 몇 줄 내렸는지. */
    private int scroll;
    /** 경매 등록에서 고른 방식. */
    private int choice = NONE;
    /** 마지막 값을 받은 뒤 지난 틱 — 남은 시간을 스스로 줄인다. */
    private int ticksSince;

    private long delta;
    private int deltaTicks;

    private int left;
    private int top;

    AuctionScreen(AuctionWindowPayload payload) {
        super(Component.literal(payload.mode() == AuctionWindowPayload.LISTING ? "경매 등록" : "부지 경매장"));
        apply(payload);
    }

    /** 서버가 보낸 창 내용을 받는다 — 새 창을 열거나, 열려 있는 창을 바꾼다. */
    static void register() {
        ClientPlayNetworking.registerGlobalReceiver(AuctionWindowPayload.TYPE, (payload, context) -> {

            Minecraft minecraft = Minecraft.getInstance();

            if (minecraft.gui.screen() instanceof AuctionScreen open && !payload.open() && open.session == payload.session()) {
                open.update(payload);
            } else if (payload.open()) {
                minecraft.gui.setScreen(new AuctionScreen(payload));
            }
        });
    }

    void update(AuctionWindowPayload payload) {

        long before = coins;

        apply(payload);

        if (coins != before) {
            delta = coins - before;
            deltaTicks = DELTA_TICKS;
        }

        // 고른 경매가 끝났으면 고르기를 푼다
        if (entry(selected) == null) {
            selected = 0;
        }
        scroll = Math.min(scroll, maxScroll());
    }

    private void apply(AuctionWindowPayload payload) {
        session = payload.session();
        mode = payload.mode();
        coins = payload.coins();
        plotId = payload.plotId();
        fee = payload.fee();
        settleMinutes = payload.settleMinutes();
        entries = payload.entries();
        ticksSince = 0;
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

    private int bottomY() {
        return bodyY() + BODY_H + 5;
    }

    private int detailX() {
        return left + PAD + LIST_W + 6;
    }

    private int detailW() {
        return W - PAD * 2 - LIST_W - 6;
    }

    private int visibleRows() {
        return (BODY_H - 8) / ROW_H;
    }

    private int maxScroll() {
        return Math.max(0, entries.size() - visibleRows());
    }

    /** 목록 i 번째 줄(보이는 것만) {x, y, w, h}. 안 보이면 null. */
    private int[] row(int index) {
        int shown = index - scroll;
        if (shown < 0 || shown >= visibleRows()) {
            return null;
        }
        return new int[]{left + PAD + 4, bodyY() + 4 + shown * ROW_H, LIST_W - 8, ROW_H - 1};
    }

    private int[] bidButton() {
        int w = (detailW() - 18) / 2;
        return new int[]{detailX() + 6, bodyY() + BODY_H - BTN_H - 6, w, BTN_H};
    }

    private int[] jumpButton() {
        int[] bid = bidButton();
        return new int[]{bid[0] + bid[2] + 6, bid[1], bid[2], BTN_H};
    }

    private int[] backButton() {
        return new int[]{left + PAD, bottomY(), 64, 14};
    }

    private int[] choiceCard(int which) {
        int w = (W - PAD * 2 - 6) / 2;
        return new int[]{left + PAD + (which == KEEP ? 0 : w + 6), bodyY(), w, CHOICE_H};
    }

    private int[] registerButton() {
        return new int[]{left + W - PAD - 92, bottomY(), 92, 14};
    }

    private AuctionWindowPayload.Entry entry(int id) {
        return entries.stream().filter(each -> each.plotId() == id).findFirst().orElse(null);
    }

    private int secondsLeft(AuctionWindowPayload.Entry entry) {
        return Math.max(0, entry.secondsLeft() - ticksSince / 20);
    }

    private static String clock(int seconds) {
        if (seconds >= 3600) {
            return String.format("%d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60);
        }
        return String.format("%d:%02d", seconds / 60, seconds % 60);
    }

    /** 이 입찰을 지금 누를 수 있는지 — 안 되면 이유, 되면 null. */
    private String bidBlocker(AuctionWindowPayload.Entry entry, long amount) {
        if (entry.seller()) {
            return "내가 건 부지예요";
        }
        if (coins < amount) {
            return String.format("잎이 %,d 모자라요", amount - coins);
        }
        return null;
    }

    /** 경매 등록을 지금 누를 수 있는지 — 안 되면 이유, 되면 null. */
    private String registerBlocker() {
        if (choice == NONE) {
            return "판매 방식을 먼저 골라 주세요";
        }
        if (coins < fee) {
            return String.format("잎이 %,d 모자라요", fee - coins);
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

        panel(g, left, top, W, H, HEADER, PAD);
        g.text(font, mode == AuctionWindowPayload.LISTING ? plotId + "번 부지 경매 등록" : "부지 경매장",
                left + PAD + 2, top + 8, C_TEXT, false);
        drawLeaves(g, font, left + W - PAD, top, coins);

        if (mode == AuctionWindowPayload.LISTING) {
            drawListing(g, mouseX, mouseY);
        } else {
            drawList(g, mouseX, mouseY);
            drawDetail(g, mouseX, mouseY);
        }

        int[] back = backButton();
        drawButton(g, font, back[0], back[1], back[2], back[3], mode == AuctionWindowPayload.LISTING ? "취소" : "부지 관리로",
                BUTTON_ON, inside(mouseX, mouseY, back[0], back[1], back[2], back[3]));

        LeafUi.drawDelta(g, font, left + W - PAD, top + HEADER - 1, delta, deltaTicks);

        tooltips(g, mouseX, mouseY);
    }

    private void drawList(GuiGraphicsExtractor g, int mouseX, int mouseY) {

        int x = left + PAD;
        int y = bodyY();
        box(g, x, y, LIST_W, BODY_H, 3, C_CARD, C_CARD_EDGE);

        if (entries.isEmpty()) {
            centered(g, font, "진행 중인 경매가", x + LIST_W / 2, y + BODY_H / 2 - 9, C_SUB);
            centered(g, font, "없어요", x + LIST_W / 2, y + BODY_H / 2 + 2, C_SUB);
            return;
        }

        for (int i = 0; i < entries.size(); i++) {

            int[] r = row(i);
            if (r == null) {
                continue;
            }

            AuctionWindowPayload.Entry entry = entries.get(i);
            boolean chosen = entry.plotId() == selected;

            if (chosen) {
                box(g, r[0], r[1], r[2], r[3], 2, C_SELECT, C_OUTLINE);
            } else if (inside(mouseX, mouseY, r[0], r[1], r[2], r[3])) {
                round(g, r[0], r[1], r[2], r[3], 2, C_CARD_HOVER);
            }

            g.text(font, entry.plotId() + "번 부지", r[0] + 4, r[1] + 4, C_TEXT, false);
            long price = entry.currentBid() > 0 ? entry.currentBid() : entry.startingPrice();
            String text = String.format("%,d", price);
            int color = entry.mine() ? C_MINE : entry.seller() ? C_SUB : entry.currentBid() > 0 ? C_TEXT : C_SUB;
            g.text(font, text, r[0] + r[2] - 4 - font.width(text), r[1] + 4, color, false);
        }

        // 넘칠 때만 오른쪽에 막대
        if (maxScroll() > 0) {
            int trackH = BODY_H - 8;
            int thumbH = Math.max(12, trackH * visibleRows() / entries.size());
            int thumbY = y + 4 + (trackH - thumbH) * scroll / maxScroll();
            g.fill(x + LIST_W - 4, y + 4, x + LIST_W - 2, y + 4 + trackH, C_TRACK);
            g.fill(x + LIST_W - 4, thumbY, x + LIST_W - 2, thumbY + thumbH, C_THUMB);
        }
    }

    private void drawDetail(GuiGraphicsExtractor g, int mouseX, int mouseY) {

        int x = detailX();
        int y = bodyY();
        int w = detailW();
        box(g, x, y, w, BODY_H, 3, C_CARD, C_CARD_EDGE);

        AuctionWindowPayload.Entry entry = entry(selected);

        if (entry == null) {
            g.text(font, "왼쪽에서 경매를 골라 보세요", x + 8, y + 8, C_TEXT, false);
            g.text(font, "마지막 입찰 후 " + settleMinutes + "분 동안", x + 8, y + 24, C_SUB, false);
            g.text(font, "더 없으면 낙찰돼요", x + 8, y + 35, C_SUB, false);
            g.text(font, "입찰할 땐 잎이 그대로고", x + 8, y + 50, C_SUB, false);
            g.text(font, "낙찰될 때 빠져요", x + 8, y + 61, C_SUB, false);
            return;
        }

        // 이름 · 판매 방식 딱지
        String title = entry.plotId() + "번 부지";
        g.text(font, title, x + 8, y + 8, C_TEXT, false);
        String tag = entry.resetOnSale() ? "초기화 판매" : "건물 유지";
        int tagX = x + 8 + font.width(title) + 6;
        round(g, tagX, y + 6, font.width(tag) + 6, 11, 1, entry.resetOnSale() ? C_BAD : C_GOOD);
        g.text(font, tag, tagX + 3, y + 8, C_WHITE, false);

        g.text(font, String.format("시작가 %,d 잎", entry.startingPrice()), x + 8, y + 24, C_SUB, false);

        if (entry.currentBid() > 0) {
            g.text(font, String.format("현재가 %,d 잎", entry.currentBid()), x + 8, y + 36, C_TEXT, false);
            if (entry.mine()) {
                g.text(font, "내가 최고 입찰자예요", x + 8, y + 48, C_MINE, false);
            } else {
                g.text(font, fit(font, "최고 입찰자 " + entry.bidder(), w - 16), x + 8, y + 48, C_SUB, false);
            }
            g.text(font, "낙찰까지 " + clock(secondsLeft(entry)), x + 8, y + 63, C_LOW, false);
            g.text(font, settleMinutes + "분 동안 더 없으면 낙찰", x + 8, y + 74, C_SUB, false);
        } else {
            g.text(font, "아직 입찰이 없어요", x + 8, y + 36, C_SUB, false);
            g.text(font, "첫 입찰은 시작가 그대로예요", x + 8, y + 48, C_SUB, false);
            g.text(font, "유찰까지 " + clock(secondsLeft(entry)), x + 8, y + 63, C_SUB, false);
        }

        if (entry.seller()) {
            g.text(font, "내가 건 부지예요", x + 8, y + 88, C_SUB, false);
        }

        int[] bid = bidButton();
        boolean bidOk = bidBlocker(entry, entry.nextBid()) == null;
        drawButton(g, font, bid[0], bid[1], bid[2], bid[3], String.format("입찰 %,d", entry.nextBid()),
                bidOk ? BUTTON_ON : BUTTON_OFF, bidOk && inside(mouseX, mouseY, bid[0], bid[1], bid[2], bid[3]));

        int[] jump = jumpButton();
        boolean jumpOk = bidBlocker(entry, entry.jumpBid()) == null;
        drawButton(g, font, jump[0], jump[1], jump[2], jump[3], String.format("크게 %,d", entry.jumpBid()),
                jumpOk ? BUTTON_ON : BUTTON_OFF, jumpOk && inside(mouseX, mouseY, jump[0], jump[1], jump[2], jump[3]));
    }

    private void drawListing(GuiGraphicsExtractor g, int mouseX, int mouseY) {

        drawChoice(g, choiceCard(KEEP), KEEP, new ItemStack(Items.GRASS_BLOCK), "건물 유지하고 판매", C_TEXT,
                "지어 둔 것이 그대로", "낙찰자에게 넘어가요", mouseX, mouseY);
        drawChoice(g, choiceCard(RESET), RESET, new ItemStack(Items.BARRIER), "초기화하고 판매", C_BAD,
                "낙찰되면 빈 땅으로", "초기화해서 넘겨요", mouseX, mouseY);

        int y = bodyY() + CHOICE_H + 9;
        centered(g, font, String.format("등록비 %,d 잎 · 관리자가 거절하면 돌려받아요", fee), left + W / 2, y, C_SUB);
        centered(g, font, "관리자가 시작가를 정해 승인하면 경매가 열려요", left + W / 2, y + 12, C_SUB);
        centered(g, font, "한 번 등록하면 되돌릴 수 없어요", left + W / 2, y + 27, C_BAD);

        int[] b = registerButton();
        boolean ok = registerBlocker() == null;
        drawButton(g, font, b[0], b[1], b[2], b[3], "등록 신청", ok ? BUTTON_ON : BUTTON_OFF,
                ok && inside(mouseX, mouseY, b[0], b[1], b[2], b[3]));
    }

    private void drawChoice(GuiGraphicsExtractor g, int[] c, int which, ItemStack icon, String title, int titleColor,
                            String line1, String line2, int mouseX, int mouseY) {

        boolean chosen = choice == which;
        boolean hover = inside(mouseX, mouseY, c[0], c[1], c[2], c[3]);
        box(g, c[0], c[1], c[2], c[3], 3, chosen ? C_SELECT : hover ? C_CARD_HOVER : C_CARD,
                chosen ? C_OUTLINE : C_CARD_EDGE);
        drawBig(g, icon, c[0] + (c[2] - 32) / 2, c[1] + 8);
        centered(g, font, title, c[0] + c[2] / 2, c[1] + 46, titleColor);
        centered(g, font, line1, c[0] + c[2] / 2, c[1] + 61, C_SUB);
        centered(g, font, line2, c[0] + c[2] / 2, c[1] + 72, C_SUB);
    }

    private void tooltips(GuiGraphicsExtractor g, int mouseX, int mouseY) {

        if (mode == AuctionWindowPayload.LISTING) {
            int[] b = registerButton();
            if (registerBlocker() != null && inside(mouseX, mouseY, b[0], b[1], b[2], b[3])) {
                g.setTooltipForNextFrame(font, Component.literal(registerBlocker()), mouseX, mouseY);
            }
            return;
        }

        AuctionWindowPayload.Entry entry = entry(selected);

        if (entry != null) {
            int[] bid = bidButton();
            int[] jump = jumpButton();
            boolean onBid = inside(mouseX, mouseY, bid[0], bid[1], bid[2], bid[3]);
            boolean onJump = inside(mouseX, mouseY, jump[0], jump[1], jump[2], jump[3]);
            if (onBid || onJump) {
                long amount = onBid ? entry.nextBid() : entry.jumpBid();
                String blocker = bidBlocker(entry, amount);
                List<Component> lines = new ArrayList<>();
                lines.add(Component.literal(String.format("%,d 잎으로 입찰", amount)).withStyle(ChatFormatting.YELLOW));
                lines.add(gray(onJump ? String.format("현재가 +%,d", PlotAuctionManager.JUMP_BID_INCREMENT)
                        : entry.currentBid() > 0 ? String.format("현재가 +%,d", PlotAuctionManager.MIN_BID_INCREMENT) : "시작가로 첫 입찰"));
                lines.add(gray("잎은 낙찰될 때 빠져요"));
                if (blocker != null) {
                    lines.add(Component.literal(blocker).withStyle(ChatFormatting.RED));
                }
                g.setComponentTooltipForNextFrame(font, lines, mouseX, mouseY);
            }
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

        int[] back = backButton();
        if (inside(mx, my, back[0], back[1], back[2], back[3])) {
            send(AuctionActionPayload.of(session, AuctionActionPayload.BACK, 0));
            click();
            return true;
        }

        if (mode == AuctionWindowPayload.LISTING) {

            for (int which : new int[]{KEEP, RESET}) {
                int[] c = choiceCard(which);
                if (inside(mx, my, c[0], c[1], c[2], c[3])) {
                    choice = which;
                    click();
                    return true;
                }
            }

            int[] b = registerButton();
            if (inside(mx, my, b[0], b[1], b[2], b[3]) && registerBlocker() == null) {
                send(AuctionActionPayload.of(session,
                        choice == RESET ? AuctionActionPayload.LIST_RESET : AuctionActionPayload.LIST_KEEP, plotId));
                click();
                return true;
            }

            return super.mouseClicked(event, doubleClick);
        }

        for (int i = 0; i < entries.size(); i++) {
            int[] r = row(i);
            if (r != null && inside(mx, my, r[0], r[1], r[2], r[3])) {
                selected = entries.get(i).plotId();
                click();
                return true;
            }
        }

        AuctionWindowPayload.Entry entry = entry(selected);

        if (entry != null) {
            int[] bid = bidButton();
            if (inside(mx, my, bid[0], bid[1], bid[2], bid[3]) && bidBlocker(entry, entry.nextBid()) == null) {
                send(AuctionActionPayload.bid(session, entry.plotId(), entry.nextBid()));
                click();
                return true;
            }
            int[] jump = jumpButton();
            if (inside(mx, my, jump[0], jump[1], jump[2], jump[3]) && bidBlocker(entry, entry.jumpBid()) == null) {
                send(AuctionActionPayload.bid(session, entry.plotId(), entry.jumpBid()));
                click();
                return true;
            }
        }

        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (mode == AuctionWindowPayload.MARKET) {
            scroll = Math.max(0, Math.min(maxScroll(), scroll - (int) Math.signum(scrollY)));
        }
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {

        // 상자 창처럼 인벤토리 키(E)로도 닫힌다
        if (minecraft.options.keyInventory.matches(event)) {
            onClose();
            return true;
        }

        return super.keyPressed(event);
    }

    @Override
    public void tick() {
        ticksSince++;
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
        send(AuctionActionPayload.close(session));
        super.removed();
    }

    // =========================
    // 미리보기({@link DevPreview})
    // =========================

    int[] previewRow(int plot) {
        for (int i = 0; i < entries.size(); i++) {
            if (entries.get(i).plotId() == plot) {
                int[] r = row(i);
                return r == null ? new int[]{0, 0} : new int[]{r[0] + r[2] / 2, r[1] + r[3] / 2};
            }
        }
        return new int[]{0, 0};
    }

    int[] previewBid() {
        int[] b = bidButton();
        return new int[]{b[0] + b[2] / 2, b[1] + b[3] / 2};
    }

    int[] previewJump() {
        int[] b = jumpButton();
        return new int[]{b[0] + b[2] / 2, b[1] + b[3] / 2};
    }

    int[] previewBack() {
        int[] b = backButton();
        return new int[]{b[0] + b[2] / 2, b[1] + b[3] / 2};
    }

    int[] previewChoice(boolean reset) {
        int[] c = choiceCard(reset ? RESET : KEEP);
        return new int[]{c[0] + c[2] / 2, c[1] + c[3] / 2};
    }

    int[] previewRegister() {
        int[] b = registerButton();
        return new int[]{b[0] + b[2] / 2, b[1] + b[3] / 2};
    }

    int previewMode() {
        return mode;
    }

    int previewPlot() {
        return plotId;
    }

    List<AuctionWindowPayload.Entry> previewEntries() {
        return entries;
    }

    AuctionWindowPayload.Entry previewEntry(int plot) {
        return entry(plot);
    }

    long previewCoins() {
        return coins;
    }
}
