package kr.servermod.client;

import kr.servermod.name.Title;
import kr.servermod.name.TitleCatalog;
import kr.servermod.pvp.PvpManager;
import kr.servermod.pvp.PvpWindow;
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

import java.util.List;

import static kr.servermod.client.LeafUi.*;

/**
 * 대결장 창 — 스폰의 대결장 관리인을 누르면 서버가 연다(10-14 사용자 "PVP장 만들기 · PVP 전용 코인").
 *
 * <pre>
 *   [대결장                                          ⚔ 12 PVP 코인]
 *   [(난투장) (1대1 결투) (상점)                                   ]
 *   [ 난투장 — 들어가기 / 결투 — 방식 고르기 · 접속한 사람에게 신청 · 받은 신청 수락 / 상점 — 칭호 ]
 *   [ 방금 누른 결과 한 줄                                          ]
 * </pre>
 *
 * <p>규칙은 서버가 정한다({@link PvpManager}) — 창은 보여 주고 누른 것만 보낸다. 들어가기 · 수락으로 대결장에 가면 서버가
 * 데려가고 창은 닫힌다. 모양 확인은 {@link DevPreview} 의 {@code pvp}, 진짜 접속은 {@code pvplive}.
 */
public final class PvpScreen extends Screen {

    private static final int W = 320;
    private static final int H = 214;
    private static final int HEADER = 24;
    private static final int PAD = 7;
    private static final int ROW_H = 20;

    private static final int TAB_FFA = 0;
    private static final int TAB_DUEL = 1;
    private static final int TAB_SHOP = 2;

    private static final int C_PVP = 0xFFB3362E;

    /** 고른 결투 방식 — 창을 다시 열어도 남는다. */
    private static int mode = PvpManager.MODE_OWN;

    private PvpWindow.Payload state;
    private int session;
    private int tab = TAB_FFA;
    private int scroll;

    private int left;
    private int top;

    PvpScreen(PvpWindow.Payload payload) {
        super(Component.literal("대결장"));
        apply(payload);
    }

    static void register() {
        ClientPlayNetworking.registerGlobalReceiver(PvpWindow.Payload.TYPE, (payload, context) -> {

            Minecraft minecraft = Minecraft.getInstance();

            if (minecraft.gui.screen() instanceof PvpScreen open
                    && (payload.open() || open.session == payload.session())) {
                open.update(payload);
            } else if (payload.open()) {
                minecraft.gui.setScreen(new PvpScreen(payload));
            }
        });
    }

    void update(PvpWindow.Payload payload) {
        apply(payload);
        scroll = Math.min(scroll, maxScroll());
    }

    private void apply(PvpWindow.Payload payload) {
        state = payload;
        session = payload.session();
    }

    @Override
    protected void init() {
        left = (width - W) / 2;
        top = (height - H) / 2;
    }

    // =========================
    // 자리
    // =========================

    private int[] tab(int index) {
        return new int[]{left + PAD + index * 76, top + HEADER + 5, 72, 13};
    }

    private int bodyY() {
        return top + HEADER + 24;
    }

    private int[] enterButton() {
        return new int[]{left + PAD + 108, bodyY() + 96, 110, 16};
    }

    private int[] modeButton(int index) {
        return new int[]{left + PAD + 30 + index * 62, bodyY(), 58, 13};
    }

    private int listY() {
        return bodyY() + 30;
    }

    private int listRows() {
        return 5;
    }

    private int maxScroll() {
        return Math.max(0, state.players().size() - listRows());
    }

    /** 결투 목록 줄의 단추 — 0 오른쪽(신청 · 거두기 · 거절), 1 그 왼쪽(수락). 안 보이는 줄이면 null. */
    private int[] rowButton(int row, int index) {
        int shown = row - scroll;
        if (shown < 0 || shown >= listRows()) {
            return null;
        }
        int y = listY() + shown * ROW_H + 3;
        return new int[]{left + W - PAD - 4 - (index + 1) * 52, y, 48, 13};
    }

    private int[] buyButton(int index) {
        return new int[]{left + W - PAD - 64, bodyY() + 22 + index * 30 + 7, 58, 14};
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
        g.text(font, "대결장", left + PAD + 2, top + 8, C_PVP, false);
        g.text(font, "관리인", left + PAD + 6 + font.width("대결장"), top + 8, C_SUB, false);

        // PVP 코인 — 잎과 따로
        String coins = String.format("%,d", state.coins());
        int cx = left + W - PAD - 2 - font.width(coins);
        g.text(font, coins, cx, top + 8, C_TEXT, false);
        g.item(new ItemStack(Items.IRON_SWORD), cx - 18, top + 4);
        g.text(font, "PVP 코인", cx - 20 - font.width("PVP 코인"), top + 8, C_SUB, false);

        String[] tabs = {"난투장", "1대1 결투", "상점"};
        for (int i = 0; i < tabs.length; i++) {
            int[] t = tab(i);
            boolean current = tab == i;
            box(g, t[0], t[1], t[2], t[3], 2, current ? C_BUTTON : inside(mouseX, mouseY, t[0], t[1], t[2], t[3])
                    ? C_TAB_HOVER : C_TAB, current ? C_BUTTON_EDGE : C_CARD_EDGE);
            String label = tabs[i];
            if (i == TAB_DUEL && incomingCount() > 0) {
                label += " (" + incomingCount() + ")";
            }
            centered(g, font, label, t[0] + t[2] / 2, t[1] + 3, current ? C_WHITE : C_TEXT);
        }

        switch (tab) {
            case TAB_FFA -> drawFfa(g, mouseX, mouseY);
            case TAB_DUEL -> drawDuel(g, mouseX, mouseY);
            default -> drawShop(g, mouseX, mouseY);
        }

        if (!state.note().isEmpty()) {
            g.text(font, fit(font, state.note(), W - PAD * 2 - 4), left + PAD + 2, top + H - PAD - 10,
                    state.good() ? C_GOOD : C_BAD, false);
        }

        tooltips(g, mouseX, mouseY);
    }

    private int incomingCount() {
        int count = 0;
        for (PvpWindow.Entry entry : state.players()) {
            if (entry.status() == PvpWindow.Entry.INCOMING) {
                count++;
            }
        }
        return count;
    }

    private void drawFfa(GuiGraphicsExtractor g, int mouseX, int mouseY) {

        int y = bodyY();
        box(g, left + PAD, y, 100, 118, 3, C_CARD, C_CARD_EDGE);
        drawBig(g, new ItemStack(Items.IRON_SWORD), left + PAD + 34, y + 14);
        centered(g, font, "난투장", left + PAD + 50, y + 56, C_TEXT);
        centered(g, font, "지금 " + state.ffaCount() + "명", left + PAD + 50, y + 70,
                state.ffaCount() > 0 ? C_GOOD : C_SUB);
        centered(g, font, "쓰러뜨림 " + state.kills(), left + PAD + 50, y + 90, C_SUB);
        centered(g, font, "쓰러짐 " + state.deaths(), left + PAD + 50, y + 102, C_SUB);

        int x = left + PAD + 108;
        g.text(font, "자유 난투 — 안에 들어온 사람끼리 아무나", x, y + 4, C_TEXT, false);
        g.text(font, "내 장비 그대로 들어가요", x, y + 18, C_SUB, false);
        g.text(font, "쓰러져도 아이템 · 경험치를 안 잃어요", x, y + 30, C_GOOD, false);
        g.text(font, "쓰러뜨리면 PVP 코인 +" + PvpManager.FFA_KILL, x, y + 46, C_OK, false);
        g.text(font, "같은 사람은 10분에 한 번만 코인이에요", x, y + 58, C_SUB, false);
        g.text(font, "나갈 땐 북쪽 벽 금 블록 위에 3초", x, y + 74, C_SUB, false);

        int[] b = enterButton();
        drawButton(g, font, b[0], b[1], b[2], b[3], state.inDuel() ? "결투 중" : "들어가기",
                state.inDuel() ? BUTTON_OFF : BUTTON_ON, inside(mouseX, mouseY, b[0], b[1], b[2], b[3]));
    }

    private void drawDuel(GuiGraphicsExtractor g, int mouseX, int mouseY) {

        int y = bodyY();
        g.text(font, "방식", left + PAD + 2, y + 3, C_SUB, false);
        String[] modes = {"내 장비", "같은 장비"};
        for (int i = 0; i < 2; i++) {
            int[] m = modeButton(i);
            boolean on = mode == i;
            box(g, m[0], m[1], m[2], m[3], 2, on ? C_BUTTON : inside(mouseX, mouseY, m[0], m[1], m[2], m[3])
                    ? C_TAB_HOVER : C_TAB, on ? C_BUTTON_EDGE : C_CARD_EDGE);
            centered(g, font, modes[i], m[0] + m[2] / 2, m[1] + 3, on ? C_WHITE : C_TEXT);
        }
        String rooms = "결투장 " + state.freeRooms() + "곳 비어 있음";
        g.text(font, rooms, left + W - PAD - 2 - font.width(rooms), y + 3, state.freeRooms() > 0 ? C_GOOD : C_BAD, false);
        g.text(font, "이기면 +" + PvpManager.DUEL_WIN + " · 쓰러져 지면 +" + PvpManager.DUEL_LOSE + " · 3분이 지나면 무승부",
                left + PAD + 2, y + 17, C_SUB, false);

        List<PvpWindow.Entry> players = state.players();

        if (players.isEmpty()) {
            centered(g, font, "지금 접속한 다른 사람이 없어요", left + W / 2, listY() + 36, C_SUB);
        }

        for (int row = scroll; row < Math.min(players.size(), scroll + listRows()); row++) {

            PvpWindow.Entry entry = players.get(row);
            int ry = listY() + (row - scroll) * ROW_H;
            boolean incoming = entry.status() == PvpWindow.Entry.INCOMING;
            box(g, left + PAD, ry, W - PAD * 2, ROW_H - 2, 2, incoming ? 0xFFFFF4D6 : C_CARD,
                    incoming ? 0xFFE0B860 : C_CARD_EDGE);
            g.text(font, fit(font, entry.name(), 96), left + PAD + 6, ry + 5, C_TEXT, false);

            String status = switch (entry.status()) {
                case PvpWindow.Entry.INCOMING -> "신청 받음 · " + PvpManager.modeName(entry.mode());
                case PvpWindow.Entry.SENT -> "신청함 · " + PvpManager.modeName(entry.mode());
                case PvpWindow.Entry.BUSY -> "결투 중";
                default -> "";
            };
            int[] first = rowButton(row, 0);
            int statusEnd = (incoming ? rowButton(row, 1)[0] : first[0]) - 6;
            g.text(font, fit(font, status, statusEnd - (left + PAD + 106)), left + PAD + 106, ry + 5,
                    incoming ? C_OK : C_SUB, false);

            switch (entry.status()) {
                case PvpWindow.Entry.FREE -> drawButton(g, font, first[0], first[1], first[2], first[3], "신청",
                        state.inDuel() ? BUTTON_OFF : BUTTON_ON, inside(mouseX, mouseY, first[0], first[1], first[2], first[3]));
                case PvpWindow.Entry.SENT -> drawPlain(g, first, "거두기", C_TEXT, mouseX, mouseY);
                case PvpWindow.Entry.INCOMING -> {
                    drawPlain(g, first, "거절", C_BAD, mouseX, mouseY);
                    int[] second = rowButton(row, 1);
                    drawButton(g, font, second[0], second[1], second[2], second[3], "수락", BUTTON_ON,
                            inside(mouseX, mouseY, second[0], second[1], second[2], second[3]));
                }
                default -> {
                }
            }
        }

        if (maxScroll() > 0) {
            g.text(font, (scroll + 1) + "~" + Math.min(players.size(), scroll + listRows()) + " / " + players.size()
                    + "명 · 바퀴로 넘겨요", left + PAD + 2, listY() + listRows() * ROW_H + 1, C_SUB, false);
        }

        String record = "내 기록 " + state.wins() + "승 " + state.losses() + "패";
        g.text(font, record, left + W - PAD - 2 - font.width(record), top + H - PAD - 10 - (state.note().isEmpty() ? 0 : 12),
                C_SUB, false);
    }

    private void drawPlain(GuiGraphicsExtractor g, int[] b, String label, int color, int mouseX, int mouseY) {
        box(g, b[0], b[1], b[2], b[3], 2, inside(mouseX, mouseY, b[0], b[1], b[2], b[3]) ? C_TAB_HOVER : C_TAB, C_CARD_EDGE);
        centered(g, font, label, b[0] + b[2] / 2, b[1] + 3, color);
    }

    private void drawShop(GuiGraphicsExtractor g, int mouseX, int mouseY) {

        int y = bodyY();
        g.text(font, "PVP 코인으로 대결장 칭호를 사요 — 상점 이름 꾸미기에서 바꿔 달아요", left + PAD + 2, y + 3, C_SUB, false);
        String name = minecraft.player == null ? "나" : minecraft.player.getName().getString();

        for (int i = 0; i < state.shop().size(); i++) {

            PvpWindow.Offer offer = state.shop().get(i);
            Title title = TitleCatalog.byId(offer.titleId());
            int ry = y + 22 + i * 30;
            box(g, left + PAD, ry, W - PAD * 2, 26, 3, C_CARD, C_CARD_EDGE);

            if (title != null) {
                // 이름표 미리보기 — 상점 이름 꾸미기 탭처럼 어두운 판 위에
                g.item(new ItemStack(title.icon()), left + PAD + 5, ry + 5);
                Component plate = Component.empty().append(title.tag())
                        .append(Component.literal(name).withStyle(ChatFormatting.WHITE));
                round(g, left + PAD + 25, ry + 2, font.width(plate) + 6, 11, 1, C_PLATE);
                g.text(font, plate, left + PAD + 28, ry + 4, C_WHITE, true);
            }
            boolean enough = state.coins() >= offer.price();
            g.text(font, offer.price() + " PVP 코인", left + PAD + 26, ry + 15, offer.owned() ? C_SUB : enough ? C_OK : C_BAD,
                    false);

            int[] b = buyButton(i);
            if (offer.owned()) {
                centered(g, font, "가진 칭호", b[0] + b[2] / 2, b[1] + 3, C_GOOD);
            } else {
                drawButton(g, font, b[0], b[1], b[2], b[3], "구매", enough ? BUTTON_ON : BUTTON_OFF,
                        inside(mouseX, mouseY, b[0], b[1], b[2], b[3]));
            }
        }
    }

    private void tooltips(GuiGraphicsExtractor g, int mouseX, int mouseY) {

        String coins = String.format("%,d", state.coins());
        int cx = left + W - PAD - 2 - font.width(coins);
        if (inside(mouseX, mouseY, cx - 20 - font.width("PVP 코인"), top + 4, font.width(coins) + 20 + font.width("PVP 코인"), 16)) {
            g.setComponentTooltipForNextFrame(font, List.of(Component.literal(String.format("PVP 코인 %,d", state.coins()))
                            .withStyle(ChatFormatting.RED), gray("대결장에서만 벌고 대결장 상점에서만 써요"),
                    gray("잎과는 따로예요")), mouseX, mouseY);
            return;
        }

        if (tab == TAB_DUEL) {
            for (int i = 0; i < 2; i++) {
                int[] m = modeButton(i);
                if (inside(mouseX, mouseY, m[0], m[1], m[2], m[3])) {
                    g.setComponentTooltipForNextFrame(font, i == PvpManager.MODE_OWN
                            ? List.of(Component.literal("내 장비").withStyle(ChatFormatting.YELLOW),
                                    gray("가진 장비 그대로 싸워요"), gray("쓴 화살 · 먹은 것은 진짜로 줄어요"),
                                    gray("쓰러져도 아이템은 안 잃어요"))
                            : List.of(Component.literal("같은 장비").withStyle(ChatFormatting.YELLOW),
                                    gray("내 인벤토리는 잠시 맡기고"), gray("둘 다 똑같은 장비로 싸워요"),
                                    gray("다이아 검 · 사슬 갑옷 · 활 · 방패"), gray("끝나면 그대로 돌려받아요")), mouseX, mouseY);
                    return;
                }
            }
        }

        if (tab == TAB_FFA && state.inDuel()) {
            int[] b = enterButton();
            if (inside(mouseX, mouseY, b[0], b[1], b[2], b[3])) {
                g.setTooltipForNextFrame(font, Component.literal("결투가 끝나면 들어갈 수 있어요").withStyle(ChatFormatting.RED),
                        mouseX, mouseY);
            }
        }

        if (tab == TAB_SHOP) {
            for (int i = 0; i < state.shop().size(); i++) {
                PvpWindow.Offer offer = state.shop().get(i);
                int[] b = buyButton(i);
                if (!offer.owned() && state.coins() < offer.price() && inside(mouseX, mouseY, b[0], b[1], b[2], b[3])) {
                    g.setTooltipForNextFrame(font, Component.literal("PVP 코인이 " + (offer.price() - state.coins())
                            + " 모자라요").withStyle(ChatFormatting.RED), mouseX, mouseY);
                }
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

        for (int i = 0; i < 3; i++) {
            int[] t = tab(i);
            if (inside(mx, my, t[0], t[1], t[2], t[3])) {
                if (tab != i) {
                    tab = i;
                    click();
                }
                return true;
            }
        }

        switch (tab) {
            case TAB_FFA -> {
                int[] b = enterButton();
                if (inside(mx, my, b[0], b[1], b[2], b[3]) && !state.inDuel()) {
                    send(new PvpWindow.Action(session, PvpWindow.Action.ENTER, "", 0));
                    click();
                    return true;
                }
            }
            case TAB_DUEL -> {
                for (int i = 0; i < 2; i++) {
                    int[] m = modeButton(i);
                    if (inside(mx, my, m[0], m[1], m[2], m[3])) {
                        if (mode != i) {
                            mode = i;
                            click();
                        }
                        return true;
                    }
                }
                List<PvpWindow.Entry> players = state.players();
                for (int row = scroll; row < Math.min(players.size(), scroll + listRows()); row++) {
                    PvpWindow.Entry entry = players.get(row);
                    int[] first = rowButton(row, 0);
                    int[] second = rowButton(row, 1);
                    if (inside(mx, my, first[0], first[1], first[2], first[3])) {
                        int action = switch (entry.status()) {
                            case PvpWindow.Entry.FREE -> state.inDuel() ? -1 : PvpWindow.Action.CHALLENGE;
                            case PvpWindow.Entry.SENT -> PvpWindow.Action.CANCEL;
                            case PvpWindow.Entry.INCOMING -> PvpWindow.Action.DECLINE;
                            default -> -1;
                        };
                        if (action >= 0) {
                            send(new PvpWindow.Action(session, action, entry.name(), mode));
                            click();
                        }
                        return true;
                    }
                    if (entry.status() == PvpWindow.Entry.INCOMING && inside(mx, my, second[0], second[1], second[2], second[3])) {
                        send(new PvpWindow.Action(session, PvpWindow.Action.ACCEPT, entry.name(), 0));
                        click();
                        return true;
                    }
                }
            }
            default -> {
                for (int i = 0; i < state.shop().size(); i++) {
                    PvpWindow.Offer offer = state.shop().get(i);
                    int[] b = buyButton(i);
                    if (inside(mx, my, b[0], b[1], b[2], b[3]) && !offer.owned() && state.coins() >= offer.price()) {
                        send(new PvpWindow.Action(session, PvpWindow.Action.BUY, "", i));
                        click();
                        return true;
                    }
                }
            }
        }

        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (tab == TAB_DUEL) {
            scroll = Math.max(0, Math.min(maxScroll(), scroll - (int) Math.signum(scrollY)));
        }
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (minecraft.options.keyInventory.matches(event)) {
            onClose();
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void removed() {
        send(new PvpWindow.Action(session, PvpWindow.Action.CLOSE, "", 0));
        super.removed();
    }

    // =========================
    // 미리보기({@link DevPreview})
    // =========================

    private static int[] middle(int[] r) {
        return new int[]{r[0] + r[2] / 2, r[1] + r[3] / 2};
    }

    int[] previewTab(int index) {
        return middle(tab(index));
    }

    int[] previewEnter() {
        return middle(enterButton());
    }

    int[] previewMode(int index) {
        return middle(modeButton(index));
    }

    /** 이름이 {@code name} 인 줄의 단추(0 오른쪽 · 1 수락). 없으면 창 밖. */
    int[] previewRow(String name, int index) {
        List<PvpWindow.Entry> players = state.players();
        for (int row = 0; row < players.size(); row++) {
            if (players.get(row).name().equals(name)) {
                scroll = Math.max(0, Math.min(maxScroll(), row));
                int[] b = rowButton(row, index);
                return b == null ? new int[]{0, 0} : middle(b);
            }
        }
        return new int[]{0, 0};
    }

    int[] previewBuy(int index) {
        return middle(buyButton(index));
    }

    PvpWindow.Payload previewState() {
        return state;
    }
}
