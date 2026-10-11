package kr.servermod.client;

import kr.servermod.plotworld.PlotWorld;
import kr.servermod.plotworld.PlotWorldManager;
import kr.servermod.plotworld.PlotWorldWindow;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

import static kr.servermod.client.LeafUi.*;

/**
 * 부지 관리인 창 — 부지 월드 바둑판을 지도로 보고 빈 칸을 사거나, 내 칸 · 남의 칸으로 가거나, 내 칸을 반납한다(10-12 사용자:
 * 남은 상자 창 "싹다"). 부지 월드 광장의 부지 관리인을 누르면 서버가 연다.
 *
 * <pre>
 *   [부지 관리인  내 부지 3칸                                   🍃 내 잎]
 *   [(지도) (내 부지 3)                                                 ]
 *   [ ▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒   │ (3, -5) 빈 부지                          ]
 *   [ ▒▒▒ 17 × 11 칸 ▒▒▒   │ 값 15,000 잎 · 크기 16 × 16              ]
 *   [ ▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒▒   │ (구매하기)                               ]
 *   [ 위가 북쪽            │ (◀)(▲)(▼)(▶) (광장으로)                  ]
 *   [                                                   (돌아가기)    ]
 * </pre>
 *
 * <p>연두 = 빈 칸, 파랑 = 내 칸, 빨강 = 남의 칸, 회색 = 광장, 어두운 칸 = 바둑판 바깥(상자 창과 같은 색). 칸을 누르면 고르고,
 * 오른쪽에서 사기 · 이동 · 구경 가기. 사기 · 반납은 창 안에서 한 번 더 묻는다. 잎이 모자라면 사기 단추가 꺼지고 말풍선으로
 * 알린다(서버도 다시 본다). 사거나 이동하면 서버가 창을 닫고 데려다준다. 바퀴로 지도를 남북(옆 바퀴는 동서)으로 옮긴다.
 * 모양 확인은 {@link DevPreview} 의 {@code plotworld}, 진짜 접속은 {@code plotworldlive}.
 */
public final class PlotWorldScreen extends Screen {

    private static final int W = 340;
    private static final int H = 222;
    private static final int HEADER = 24;
    private static final int PAD = 7;

    /** 지도 — 한 화면에 17 × 11 칸, 칸 하나 12픽셀. */
    private static final int COLS = 17;
    private static final int ROWS = 11;
    private static final int CELL = 12;
    /** 화살표 한 번에 옮기는 칸 수 — 방금 보던 곳이 조금 남게. */
    private static final int STEP = 4;

    private static final int ROW_H = 20;

    private static final int C_FREE = 0xFF8BC85A;
    private static final int C_MINE = 0xFF4A8FD8;
    private static final int C_OTHER = 0xFFD8605A;
    private static final int C_PLAZA = 0xFFD6D9CF;
    private static final int C_OUTSIDE = 0xFF4A4F44;
    private static final int C_SELECT = 0xFFFFE15A;
    private static final int C_DIM = 0x80000000;

    private static final int VIEW_MAP = 0;
    private static final int VIEW_MINE = 1;

    private static final int CONFIRM_NONE = 0;
    private static final int CONFIRM_BUY = 1;
    private static final int CONFIRM_SELL = 2;

    private PlotWorldWindow.Payload state;
    private int session;

    private int view = VIEW_MAP;
    private int centerX;
    private int centerZ;
    /** 고른 칸. 없으면 null. */
    private PlotWorld.Cell selected;
    private int confirm = CONFIRM_NONE;
    private PlotWorld.Cell confirmCell;
    private int scroll;

    private int left;
    private int top;

    PlotWorldScreen(PlotWorldWindow.Payload payload) {
        super(Component.literal("부지 관리인"));
        apply(payload);
    }

    /** 서버가 보낸 창 내용을 받는다 — 새 창을 열거나, 열려 있는 창을 바꾼다. */
    static void register() {
        ClientPlayNetworking.registerGlobalReceiver(PlotWorldWindow.Payload.TYPE, (payload, context) -> {

            Minecraft minecraft = Minecraft.getInstance();

            if (minecraft.gui.screen() instanceof PlotWorldScreen open
                    && (payload.open() || open.session == payload.session())) {
                open.update(payload);
            } else if (payload.open()) {
                minecraft.gui.setScreen(new PlotWorldScreen(payload));
            }
        });
    }

    void update(PlotWorldWindow.Payload payload) {
        apply(payload);
        confirm = CONFIRM_NONE;
        scroll = Math.min(scroll, maxScroll());
    }

    private void apply(PlotWorldWindow.Payload payload) {
        state = payload;
        session = payload.session();
    }

    @Override
    protected void init() {
        left = (width - W) / 2;
        top = (height - H) / 2;
    }

    // =========================
    // 상태
    // =========================

    private static final int KIND_FREE = 0;
    private static final int KIND_MINE = 1;
    private static final int KIND_OTHER = 2;
    private static final int KIND_PLAZA = 3;
    private static final int KIND_OUTSIDE = 4;

    private int kind(PlotWorld.Cell cell) {
        if (!cell.inGrid()) {
            return KIND_OUTSIDE;
        }
        if (cell.isPlaza()) {
            return KIND_PLAZA;
        }
        int value = state.at(cell.x(), cell.z());
        return value == PlotWorldWindow.Payload.FREE ? KIND_FREE
                : value < PlotWorldWindow.Payload.OTHER ? KIND_MINE : KIND_OTHER;
    }

    private String ownerName(PlotWorld.Cell cell) {
        int index = state.at(cell.x(), cell.z()) - PlotWorldWindow.Payload.OTHER;
        return index >= 0 && index < state.owners().size() ? state.owners().get(index) : "알 수 없음";
    }

    private boolean joined(PlotWorld.Cell cell) {
        return state.at(cell.x(), cell.z()) == PlotWorldWindow.Payload.MINE_JOINED;
    }

    /** 내 칸들 — 광장에서 가까운 순(서버 목록과 같은 차례). */
    private List<PlotWorld.Cell> mine() {
        List<PlotWorld.Cell> cells = new ArrayList<>();
        for (int z = -PlotWorld.RADIUS; z <= PlotWorld.RADIUS; z++) {
            for (int x = -PlotWorld.RADIUS; x <= PlotWorld.RADIUS; x++) {
                PlotWorld.Cell cell = new PlotWorld.Cell(x, z);
                if (cell.isPlot() && kind(cell) == KIND_MINE) {
                    cells.add(cell);
                }
            }
        }
        cells.sort((a, b) -> {
            int da = Math.abs(a.x()) + Math.abs(a.z());
            int db = Math.abs(b.x()) + Math.abs(b.z());
            return da != db ? Integer.compare(da, db) : a.z() != b.z() ? Integer.compare(a.z(), b.z())
                    : Integer.compare(a.x(), b.x());
        });
        return cells;
    }

    private boolean affordable() {
        return state.coins() >= PlotWorldManager.PRICE;
    }

    private static int clamp(int value) {
        return Math.max(-PlotWorld.RADIUS, Math.min(PlotWorld.RADIUS, value));
    }

    // =========================
    // 자리
    // =========================

    private int[] tab(int index) {
        return new int[]{left + PAD + index * 74, top + HEADER + 5, 70, 13};
    }

    private int mapX() {
        return left + PAD;
    }

    private int mapY() {
        return top + HEADER + 24;
    }

    /** 지도 위 칸 (화면 열 col, 줄 row) 의 바둑판 칸 — 위가 북쪽(z 가 작은 쪽). */
    private PlotWorld.Cell cellAt(int col, int row) {
        return new PlotWorld.Cell(centerX - COLS / 2 + col, centerZ - ROWS / 2 + row);
    }

    private int panelX() {
        return mapX() + COLS * CELL + 8;
    }

    private int panelW() {
        return left + W - PAD - panelX();
    }

    /** 고른 칸의 단추 — 0 첫째(구매하기 · 이동하기 · 구경 가기), 1 둘째(반납하기). */
    private int[] panelButton(int index) {
        return new int[]{panelX(), mapY() + 56 + index * 18, panelW(), 14};
    }

    /** 지도 옮기기 — 0 서 · 1 북 · 2 남 · 3 동 · 4 광장으로. */
    private int[] navButton(int index) {
        int y = mapY() + ROWS * CELL - 14;
        if (index == 4) {
            return new int[]{panelX(), y - 18, panelW(), 14};
        }
        int w = (panelW() - 6) / 4;
        return new int[]{panelX() + index * (w + 2), y, w, 14};
    }

    private int[] leaveButton() {
        return new int[]{left + W - PAD - 70, top + H - PAD - 14, 70, 14};
    }

    private int listY() {
        return mapY();
    }

    private int listRows() {
        return (ROWS * CELL) / ROW_H;
    }

    private int maxScroll() {
        return Math.max(0, mine().size() - listRows());
    }

    /** 내 부지 목록 줄의 단추 — 0 이동 · 1 반납. 그 줄이 안 보이면 null. */
    private int[] rowButton(int row, int index) {
        int shown = row - scroll;
        if (shown < 0 || shown >= listRows()) {
            return null;
        }
        int y = listY() + shown * ROW_H + 3;
        return new int[]{left + W - PAD - 4 - (2 - index) * 58, y, 54, 14};
    }

    private int[] confirmBox() {
        return new int[]{left + (W - 220) / 2, top + (H - 104) / 2, 220, 104};
    }

    /** 확인 창 단추 — 0 확정 · 1 취소. */
    private int[] confirmButton(int index) {
        int[] box = confirmBox();
        return new int[]{box[0] + 14 + index * 100, box[1] + box[3] - 22, 92, 14};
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

        int hoverX = confirm == CONFIRM_NONE ? mouseX : -1;
        int hoverY = confirm == CONFIRM_NONE ? mouseY : -1;

        panel(g, left, top, W, H, HEADER, PAD);
        int owned = mine().size();
        g.text(font, "부지 관리인", left + PAD + 2, top + 8, C_TEXT, false);
        g.text(font, "내 부지 " + owned + "칸", left + PAD + 10 + font.width("부지 관리인"), top + 8, C_SUB, false);
        drawLeaves(g, font, left + W - PAD - 2, top, state.coins());

        String[] tabs = {"지도", "내 부지 " + owned};
        for (int i = 0; i < tabs.length; i++) {
            int[] t = tab(i);
            boolean current = view == i;
            box(g, t[0], t[1], t[2], t[3], 2, current ? C_BUTTON : inside(hoverX, hoverY, t[0], t[1], t[2], t[3])
                    ? C_TAB_HOVER : C_TAB, current ? C_BUTTON_EDGE : C_CARD_EDGE);
            centered(g, font, tabs[i], t[0] + t[2] / 2, t[1] + 3, current ? C_WHITE : C_TEXT);
        }

        if (view == VIEW_MAP) {
            drawMap(g, hoverX, hoverY);
            drawPanel(g, hoverX, hoverY);
        } else {
            drawMine(g, hoverX, hoverY);
        }

        int[] l = leaveButton();
        drawButton(g, font, l[0], l[1], l[2], l[3], "돌아가기", BUTTON_ON, inside(hoverX, hoverY, l[0], l[1], l[2], l[3]));

        if (confirm != CONFIRM_NONE) {
            drawConfirm(g, mouseX, mouseY);
        } else {
            tooltips(g, mouseX, mouseY);
        }
    }

    private void drawMap(GuiGraphicsExtractor g, int mouseX, int mouseY) {

        int x0 = mapX();
        int y0 = mapY();
        g.fill(x0 - 1, y0 - 1, x0 + COLS * CELL, y0 + ROWS * CELL, C_CARD_EDGE);

        for (int row = 0; row < ROWS; row++) {
            for (int col = 0; col < COLS; col++) {
                PlotWorld.Cell cell = cellAt(col, row);
                int x = x0 + col * CELL;
                int y = y0 + row * CELL;
                int color = switch (kind(cell)) {
                    case KIND_FREE -> C_FREE;
                    case KIND_MINE -> C_MINE;
                    case KIND_OTHER -> C_OTHER;
                    case KIND_PLAZA -> C_PLAZA;
                    default -> C_OUTSIDE;
                };
                g.fill(x, y, x + CELL - 1, y + CELL - 1, color);
                if (kind(cell) == KIND_PLAZA) {
                    g.fill(x + 4, y + 4, x + 7, y + 7, C_SUB);
                }
                if (cell.equals(selected)) {
                    outline(g, x - 1, y - 1, CELL + 1, CELL + 1, C_SELECT);
                    outline(g, x, y, CELL - 1, CELL - 1, C_SELECT);
                } else if (inside(mouseX, mouseY, x, y, CELL - 1, CELL - 1) && cell.inGrid()) {
                    outline(g, x, y, CELL - 1, CELL - 1, C_WHITE);
                }
            }
        }

        g.text(font, "위가 북쪽 · 가운데 (" + centerX + ", " + centerZ + ")", x0, y0 + ROWS * CELL + 4, C_SUB, false);
    }

    private static void outline(GuiGraphicsExtractor g, int x, int y, int w, int h, int color) {
        g.fill(x, y, x + w, y + 1, color);
        g.fill(x, y + h - 1, x + w, y + h, color);
        g.fill(x, y, x + 1, y + h, color);
        g.fill(x + w - 1, y, x + w, y + h, color);
    }

    /** 오른쪽 — 고른 칸의 정보와 단추, 아래는 지도 옮기기. */
    private void drawPanel(GuiGraphicsExtractor g, int mouseX, int mouseY) {

        int x = panelX();
        int y = mapY();

        if (selected == null) {
            g.text(font, "지도에서 칸을 눌러 골라요", x, y + 2, C_SUB, false);
            legend(g, x, y + 18, C_FREE, "빈 부지");
            legend(g, x, y + 30, C_MINE, "내 부지");
            legend(g, x, y + 42, C_OTHER, "남의 부지");
            legend(g, x, y + 54, C_PLAZA, "광장");
        } else {
            g.text(font, selected.label(), x, y + 2, C_TEXT, false);
            switch (kind(selected)) {
                case KIND_FREE -> {
                    g.text(font, "빈 부지", x, y + 14, C_GOOD, false);
                    g.text(font, String.format("값 %,d 잎", PlotWorldManager.PRICE), x, y + 26,
                            affordable() ? C_TEXT : C_BAD, false);
                    g.text(font, "크기 16 × 16", x, y + 38, C_SUB, false);
                    drawPanelButton(g, 0, "구매하기", affordable(), mouseX, mouseY);
                }
                case KIND_MINE -> {
                    g.text(font, "내 부지", x, y + 14, C_MINE, false);
                    if (joined(selected)) {
                        g.text(font, "붙은 내 부지와 도로로 이어짐", x, y + 26, C_SUB, false);
                    }
                    drawPanelButton(g, 0, "이동하기", true, mouseX, mouseY);
                    drawPanelButton(g, 1, "반납하기", true, mouseX, mouseY);
                }
                case KIND_OTHER -> {
                    g.text(font, fit(font, ownerName(selected) + "님의 부지", panelW()), x, y + 14, C_OTHER, false);
                    drawPanelButton(g, 0, "구경 가기", true, mouseX, mouseY);
                }
                case KIND_PLAZA -> g.text(font, "가운데 광장 — 부지가 아니에요", x, y + 14, C_SUB, false);
                default -> g.text(font, "바둑판 바깥", x, y + 14, C_SUB, false);
            }
        }

        String[] arrows = {"서", "북", "남", "동"};
        for (int i = 0; i < 4; i++) {
            int[] b = navButton(i);
            box(g, b[0], b[1], b[2], b[3], 2, inside(mouseX, mouseY, b[0], b[1], b[2], b[3]) ? C_TAB_HOVER : C_TAB,
                    C_CARD_EDGE);
            centered(g, font, arrows[i], b[0] + b[2] / 2, b[1] + 3, C_TEXT);
        }
        int[] home = navButton(4);
        box(g, home[0], home[1], home[2], home[3], 2,
                inside(mouseX, mouseY, home[0], home[1], home[2], home[3]) ? C_TAB_HOVER : C_TAB, C_CARD_EDGE);
        centered(g, font, "광장으로", home[0] + home[2] / 2, home[1] + 3, C_TEXT);
    }

    private void legend(GuiGraphicsExtractor g, int x, int y, int color, String label) {
        g.fill(x, y, x + 8, y + 8, color);
        g.text(font, label, x + 12, y, C_SUB, false);
    }

    private void drawPanelButton(GuiGraphicsExtractor g, int index, String label, boolean on, int mouseX, int mouseY) {
        int[] b = panelButton(index);
        drawButton(g, font, b[0], b[1], b[2], b[3], label, on ? BUTTON_ON : BUTTON_OFF,
                inside(mouseX, mouseY, b[0], b[1], b[2], b[3]));
    }

    /** 내 부지 목록 — 칸 · 광장에서 몇 칸 · 이어짐, 줄마다 이동 · 반납. */
    private void drawMine(GuiGraphicsExtractor g, int mouseX, int mouseY) {

        List<PlotWorld.Cell> cells = mine();

        if (cells.isEmpty()) {
            centered(g, font, "아직 부지가 없어요", left + W / 2, listY() + 40, C_SUB);
            centered(g, font, "지도에서 빈 칸(연두)을 눌러 살 수 있어요", left + W / 2, listY() + 54, C_SUB);
            return;
        }

        for (int row = scroll; row < Math.min(cells.size(), scroll + listRows()); row++) {

            PlotWorld.Cell cell = cells.get(row);
            int y = listY() + (row - scroll) * ROW_H;
            box(g, left + PAD, y, W - PAD * 2, ROW_H - 2, 2, C_CARD, C_CARD_EDGE);
            g.fill(left + PAD + 5, y + 5, left + PAD + 13, y + 13, C_MINE);
            g.text(font, cell.label(), left + PAD + 18, y + 5, C_TEXT, false);
            int[] go = rowButton(row, 0);
            int[] sell = rowButton(row, 1);
            String note = "광장에서 " + (Math.abs(cell.x()) + Math.abs(cell.z())) + "칸"
                    + (joined(cell) ? " · 옆 내 부지와 이어짐" : "");
            g.text(font, fit(font, note, go[0] - 6 - (left + PAD + 76)), left + PAD + 76, y + 5, C_SUB, false);
            drawButton(g, font, go[0], go[1], go[2], go[3], "이동", BUTTON_ON, inside(mouseX, mouseY, go[0], go[1], go[2], go[3]));
            box(g, sell[0], sell[1], sell[2], sell[3], 2, inside(mouseX, mouseY, sell[0], sell[1], sell[2], sell[3])
                    ? C_TAB_HOVER : C_TAB, C_CARD_EDGE);
            centered(g, font, "반납", sell[0] + sell[2] / 2, sell[1] + 3, C_BAD);
        }

        if (maxScroll() > 0) {
            String more = (scroll + 1) + "~" + Math.min(cells.size(), scroll + listRows()) + " / " + cells.size()
                    + "칸 · 바퀴로 넘겨요";
            g.text(font, more, left + PAD + 2, top + H - PAD - 11, C_SUB, false);
        }
    }

    /** 사기 · 반납을 한 번 더 묻는 작은 창. */
    private void drawConfirm(GuiGraphicsExtractor g, int mouseX, int mouseY) {

        g.fill(left + 1, top + 1, left + W - 1, top + H - 1, C_DIM);
        int[] box = confirmBox();
        box(g, box[0], box[1], box[2], box[3], 3, C_PANEL, C_OUTLINE);
        int x = box[0] + 10;
        int y = box[1] + 9;
        boolean buy = confirm == CONFIRM_BUY;

        g.text(font, confirmCell.label() + (buy ? " 부지를 살까요?" : " 부지를 반납할까요?"), x, y, C_TEXT, false);
        if (buy) {
            g.text(font, String.format("값 %,d 잎 · 사고 나면 %,d 잎", PlotWorldManager.PRICE,
                    state.coins() - PlotWorldManager.PRICE), x, y + 14, C_TEXT, false);
            g.text(font, "붙은 내 부지와는 사이 도로도 내 땅이 돼요", x, y + 26, C_SUB, false);
            g.text(font, "사면 그 부지 앞으로 데려다줘요", x, y + 38, C_SUB, false);
        } else {
            g.text(font, String.format("%,d 잎을 돌려받아요", PlotWorldManager.REFUND), x, y + 14, C_TEXT, false);
            g.text(font, "지은 것은 전부 사라지고 처음 풀밭이 돼요", x, y + 26, C_BAD, false);
            g.text(font, joined(confirmCell) ? "붙은 내 부지 사이 도로에 지은 것도 사라져요" : "되돌릴 수 없어요",
                    x, y + 38, C_BAD, false);
        }

        int[] ok = confirmButton(0);
        int[] no = confirmButton(1);
        drawButton(g, font, ok[0], ok[1], ok[2], ok[3], buy ? "사기" : "반납하기", BUTTON_ON,
                inside(mouseX, mouseY, ok[0], ok[1], ok[2], ok[3]));
        box(g, no[0], no[1], no[2], no[3], 2, inside(mouseX, mouseY, no[0], no[1], no[2], no[3]) ? C_TAB_HOVER : C_TAB,
                C_CARD_EDGE);
        centered(g, font, "취소", no[0] + no[2] / 2, no[1] + 3, C_TEXT);
    }

    private void tooltips(GuiGraphicsExtractor g, int mouseX, int mouseY) {

        if (view == VIEW_MAP) {
            for (int row = 0; row < ROWS; row++) {
                for (int col = 0; col < COLS; col++) {
                    int x = mapX() + col * CELL;
                    int y = mapY() + row * CELL;
                    if (!inside(mouseX, mouseY, x, y, CELL - 1, CELL - 1)) {
                        continue;
                    }
                    PlotWorld.Cell cell = cellAt(col, row);
                    Component line = switch (kind(cell)) {
                        case KIND_FREE -> Component.literal("빈 부지 · " + String.format("%,d 잎", PlotWorldManager.PRICE))
                                .withStyle(ChatFormatting.GREEN);
                        case KIND_MINE -> Component.literal("내 부지").withStyle(ChatFormatting.AQUA);
                        case KIND_OTHER -> Component.literal(ownerName(cell) + "님의 부지");
                        case KIND_PLAZA -> gray("광장");
                        default -> gray("바둑판 바깥");
                    };
                    g.setComponentTooltipForNextFrame(font, List.of(Component.literal(cell.label()), line), mouseX, mouseY);
                    return;
                }
            }

            int[] b = panelButton(0);
            if (selected != null && kind(selected) == KIND_FREE && !affordable()
                    && inside(mouseX, mouseY, b[0], b[1], b[2], b[3])) {
                g.setTooltipForNextFrame(font, Component.literal(String.format("잎이 %,d 모자라요",
                        PlotWorldManager.PRICE - state.coins())).withStyle(ChatFormatting.RED), mouseX, mouseY);
            }
        }

        int[] l = leaveButton();
        if (inside(mouseX, mouseY, l[0], l[1], l[2], l[3])) {
            g.setTooltipForNextFrame(font, gray("본 월드의 부지 이동 주민 앞으로 돌아가요"), mouseX, mouseY);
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

        if (confirm != CONFIRM_NONE) {
            int[] ok = confirmButton(0);
            int[] no = confirmButton(1);
            if (inside(mx, my, ok[0], ok[1], ok[2], ok[3])) {
                send(new PlotWorldWindow.Action(session, confirm == CONFIRM_BUY ? PlotWorldWindow.Action.BUY
                        : PlotWorldWindow.Action.SELL, confirmCell.x(), confirmCell.z()));
                click();
                confirm = CONFIRM_NONE;
            } else if (inside(mx, my, no[0], no[1], no[2], no[3])) {
                click();
                confirm = CONFIRM_NONE;
            }
            return true;
        }

        for (int i = 0; i < 2; i++) {
            int[] t = tab(i);
            if (inside(mx, my, t[0], t[1], t[2], t[3])) {
                if (view != i) {
                    view = i;
                    click();
                }
                return true;
            }
        }

        int[] l = leaveButton();
        if (inside(mx, my, l[0], l[1], l[2], l[3])) {
            send(new PlotWorldWindow.Action(session, PlotWorldWindow.Action.LEAVE, 0, 0));
            click();
            return true;
        }

        if (view == VIEW_MAP ? clickMap(mx, my) : clickMine(mx, my)) {
            return true;
        }

        return super.mouseClicked(event, doubleClick);
    }

    private boolean clickMap(double mx, double my) {

        for (int row = 0; row < ROWS; row++) {
            for (int col = 0; col < COLS; col++) {
                int x = mapX() + col * CELL;
                int y = mapY() + row * CELL;
                if (inside(mx, my, x, y, CELL - 1, CELL - 1)) {
                    PlotWorld.Cell cell = cellAt(col, row);
                    if (cell.inGrid()) {
                        selected = cell;
                        click();
                    }
                    return true;
                }
            }
        }

        if (selected != null) {
            int[] first = panelButton(0);
            int[] second = panelButton(1);
            int kind = kind(selected);
            if (inside(mx, my, first[0], first[1], first[2], first[3])) {
                if (kind == KIND_FREE && affordable()) {
                    confirm = CONFIRM_BUY;
                    confirmCell = selected;
                    click();
                } else if (kind == KIND_MINE || kind == KIND_OTHER) {
                    send(new PlotWorldWindow.Action(session, PlotWorldWindow.Action.GOTO, selected.x(), selected.z()));
                    click();
                }
                return true;
            }
            if (kind == KIND_MINE && inside(mx, my, second[0], second[1], second[2], second[3])) {
                confirm = CONFIRM_SELL;
                confirmCell = selected;
                click();
                return true;
            }
        }

        int[][] moves = {{-STEP, 0}, {0, -STEP}, {0, STEP}, {STEP, 0}};
        for (int i = 0; i < 5; i++) {
            int[] b = navButton(i);
            if (inside(mx, my, b[0], b[1], b[2], b[3])) {
                if (i == 4) {
                    centerX = 0;
                    centerZ = 0;
                } else {
                    centerX = clamp(centerX + moves[i][0]);
                    centerZ = clamp(centerZ + moves[i][1]);
                }
                click();
                return true;
            }
        }

        return false;
    }

    private boolean clickMine(double mx, double my) {

        List<PlotWorld.Cell> cells = mine();

        for (int row = scroll; row < Math.min(cells.size(), scroll + listRows()); row++) {
            int[] go = rowButton(row, 0);
            int[] sell = rowButton(row, 1);
            PlotWorld.Cell cell = cells.get(row);
            if (inside(mx, my, go[0], go[1], go[2], go[3])) {
                send(new PlotWorldWindow.Action(session, PlotWorldWindow.Action.GOTO, cell.x(), cell.z()));
                click();
                return true;
            }
            if (inside(mx, my, sell[0], sell[1], sell[2], sell[3])) {
                confirm = CONFIRM_SELL;
                confirmCell = cell;
                click();
                return true;
            }
        }

        return false;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {

        if (confirm != CONFIRM_NONE) {
            return true;
        }

        if (view == VIEW_MINE) {
            scroll = Math.max(0, Math.min(maxScroll(), scroll - (int) Math.signum(scrollY)));
        } else {
            // 위아래 바퀴는 남북, 옆 바퀴(터치패드)는 동서
            centerZ = clamp(centerZ - (int) Math.signum(scrollY) * 2);
            centerX = clamp(centerX + (int) Math.signum(scrollX) * 2);
        }
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {

        // 묻는 중이면 Esc 는 그 물음만 닫는다
        if (confirm != CONFIRM_NONE && event.key() == 256) {
            confirm = CONFIRM_NONE;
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
    public boolean isPauseScreen() {
        return false;
    }

    /** 닫히거나 다른 창으로 바뀌면 서버에 알린다 — 서버는 그 뒤로 이 창의 누름을 안 받는다. */
    @Override
    public void removed() {
        send(new PlotWorldWindow.Action(session, PlotWorldWindow.Action.CLOSE, 0, 0));
        super.removed();
    }

    // =========================
    // 미리보기({@link DevPreview})
    // =========================

    private static int[] middle(int[] r) {
        return new int[]{r[0] + r[2] / 2, r[1] + r[3] / 2};
    }

    /** 그 칸이 보이게 지도를 옮긴 뒤 칸 가운데. */
    int[] previewCell(int x, int z) {
        if (Math.abs(x - centerX) > COLS / 2 || Math.abs(z - centerZ) > ROWS / 2) {
            centerX = clamp(x);
            centerZ = clamp(z);
        }
        int col = x - (centerX - COLS / 2);
        int row = z - (centerZ - ROWS / 2);
        return new int[]{mapX() + col * CELL + CELL / 2, mapY() + row * CELL + CELL / 2};
    }

    int[] previewPanelButton(int index) {
        return middle(panelButton(index));
    }

    int[] previewTab(int index) {
        return middle(tab(index));
    }

    int[] previewConfirm(int index) {
        return middle(confirmButton(index));
    }

    int[] previewRowButton(int row, int index) {
        return middle(rowButton(row, index));
    }

    /** 지금 보이는 지도에서 가장 가운데에 가까운 빈 칸. 없으면 null. */
    PlotWorld.Cell previewFreeCell() {
        PlotWorld.Cell best = null;
        for (int row = 0; row < ROWS; row++) {
            for (int col = 0; col < COLS; col++) {
                PlotWorld.Cell cell = cellAt(col, row);
                if (kind(cell) == KIND_FREE && cell.isPlot() && (best == null
                        || Math.abs(cell.x()) + Math.abs(cell.z()) < Math.abs(best.x()) + Math.abs(best.z()))) {
                    best = cell;
                }
            }
        }
        return best;
    }

    int previewMineCount() {
        return mine().size();
    }

    long previewCoins() {
        return state.coins();
    }

    boolean previewConfirming() {
        return confirm != CONFIRM_NONE;
    }
}
