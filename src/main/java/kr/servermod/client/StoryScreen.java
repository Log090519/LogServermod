package kr.servermod.client;

import kr.servermod.story.StoryWindow;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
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
 * 원정대장 창(10-29 사용자 — 그림 2차 {@code run/mockups/원정대장_창_2.html}). 창 하나에서 싱글/멀티 · 난이도 4단계를 고르고 「시작」 →
 * 같은 창이 "스토리 모드로 바뀝니다" 확인 장면으로 바뀌고 한 번 더 「시작」. 멀티면 아래에 방 목록 · 방 만들기 · 참가 · 나가기 · 방장 시작.
 * 방장이 시작하면 방 사람마다 확인 장면이 뜬다(CONFIRM). 설산 원정대장은 "본 월드로 돌아갈까요?"(EXIT).
 *
 * <pre>
 *   [원정대장                       1장 · 베이스캠프]
 *   [ 진행 방식                                     ]
 *   [ [  싱글플레이  ][  멀티플레이  ]               ]
 *   [ 난이도                                        ]
 *   [ [쉬움][보통][어려움][하드코어]                 ]
 *   [ 기본 세기예요                                  ]
 *   [ (멀티: 방 목록 네 줄)                          ]
 *   [ [            시작            ]                ]
 * </pre>
 */
public final class StoryScreen extends Screen {

    private static final int W = 248;
    private static final int H_GATE = 206;
    private static final int H_SINGLE = 160;
    private static final int H_SMALL = 132;
    private static final int HEADER = 24;
    private static final int PAD = 8;
    private static final int ROW = 15;
    private static final int ROWS = 4;
    private static final int BUTTON_H = 18;

    private static final String[] DIFFICULTY = {"쉬움", "보통", "어려움", "하드코어"};
    private static final String[] DESCRIPTION = {"몹이 약해요", "기본 세기예요", "몹이 세고 단단해요",
            "최대 인챈트로도 힘들어요 · 죽으면 그 장 처음부터"};

    private int session;
    private int mode;
    private String line;
    private boolean canGo;
    private List<StoryWindow.RoomEntry> rooms = new ArrayList<>();
    private int myRoom;
    private boolean owner;
    private long msLeft;
    private long receivedAt;
    private String note;
    private boolean good;

    private boolean multi;
    private int difficulty;
    /** 난이도 없는 장(프롤로그) — 난이도 칸 대신 한 줄, 보낼 땐 보통. */
    private boolean noDifficulty;
    /** 싱글 「시작」을 누른 뒤의 확인 장면. */
    private boolean confirming;
    private boolean sent;

    private int left;
    private int top;

    StoryScreen(StoryWindow.Payload payload) {
        super(Component.literal("원정대장"));
        update(payload);
        multi = myRoom >= 0;
    }

    static void register() {
        ClientPlayNetworking.registerGlobalReceiver(StoryWindow.Payload.TYPE, (payload, context) -> {
            Minecraft minecraft = Minecraft.getInstance();
            if (minecraft.gui.screen() instanceof StoryScreen open && (payload.open() || open.session == payload.session())) {
                open.update(payload);
            } else if (payload.open()) {
                minecraft.gui.setScreen(new StoryScreen(payload));
            }
        });
    }

    void update(StoryWindow.Payload payload) {
        if (payload.open() || payload.mode() != mode) {
            confirming = false;
            sent = false;
        }
        session = payload.session();
        mode = payload.mode();
        line = payload.line();
        canGo = payload.canGo();
        rooms = payload.rooms();
        myRoom = payload.myRoom();
        owner = payload.owner();
        msLeft = payload.msLeft();
        receivedAt = System.currentTimeMillis();
        note = payload.note();
        good = payload.good();
        noDifficulty = payload.difficulty() < 0;
        if (noDifficulty) {
            difficulty = 1;
        } else if (myRoom >= 0) {
            multi = true;
            difficulty = payload.difficulty();
        } else if (payload.open()) {
            difficulty = payload.difficulty();
        }
        if (minecraft != null) {
            init();
        }
    }

    private int height() {
        if (mode == StoryWindow.GATE && !confirming) {
            return multi ? H_GATE : H_SINGLE;
        }
        return H_SMALL;
    }

    @Override
    protected void init() {
        left = (width - W) / 2;
        top = (height - height()) / 2;
    }

    // =========================
    // 자리
    // =========================

    private int[] modeCell(int i) {
        int w = (W - PAD * 2 - 4) / 2;
        return new int[]{left + PAD + i * (w + 4), top + HEADER + 16, w, 16};
    }

    private int[] difficultyCell(int i) {
        int w = (W - PAD * 2 - 9) / 4;
        return new int[]{left + PAD + i * (w + 3), top + HEADER + 50, w, 16};
    }

    private int[] roomRow(int i) {
        return new int[]{left + PAD, top + HEADER + 92 + i * ROW, W - PAD * 2, ROW - 2};
    }

    private int[] roomButton(int i) {
        int[] r = roomRow(i);
        return new int[]{r[0] + r[2] - 38, r[1] + 1, 36, r[3] - 2};
    }

    /** 아래 단추들 — 한 개면 꽉 차게, 두 개면 반씩. */
    private int[] bottom(int i, int count) {
        int y = top + height() - PAD - BUTTON_H;
        int w = (W - PAD * 2 - (count - 1) * 6) / count;
        return new int[]{left + PAD + i * (w + 6), y, w, BUTTON_H};
    }

    /** 지금 보이는 아래 단추 글자들. */
    private String[] buttons() {
        if (mode == StoryWindow.EXIT) {
            return new String[]{"취소", "돌아가기"};
        }
        if (mode == StoryWindow.CONFIRM) {
            return new String[]{"빠지기", "시작"};
        }
        if (confirming) {
            return new String[]{"취소", "시작"};
        }
        if (!multi) {
            return new String[]{"시작"};
        }
        if (myRoom < 0) {
            return new String[]{noDifficulty ? "방 만들기" : "방 만들기 (" + DIFFICULTY[difficulty] + ")"};
        }
        return owner ? new String[]{"나가기", "시작"} : new String[]{"나가기"};
    }

    private boolean buttonOn(int i) {
        if (sent) {
            return false;
        }
        if (mode != StoryWindow.GATE || confirming) {
            return true;
        }
        if (!multi || myRoom < 0) {
            return canGo;
        }
        if (owner && i == 1) {
            StoryWindow.RoomEntry mine = mine();
            return mine != null && mine.size() >= 2 && !mine.starting();
        }
        return true;
    }

    private StoryWindow.RoomEntry mine() {
        for (StoryWindow.RoomEntry room : rooms) {
            if (room.mine()) {
                return room;
            }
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

        int h = height();
        panel(g, left, top, W, h, HEADER, PAD);
        g.text(font, "원정대장", left + PAD + 2, top + 8, C_TEXT, false);
        String right = fit(font, line, W - PAD * 2 - 60);
        g.text(font, right, left + W - PAD - 2 - font.width(right), top + 8, C_SUB, false);

        if (mode == StoryWindow.GATE && !confirming) {
            drawGate(g, mouseX, mouseY);
        } else {
            drawSmall(g);
        }

        String[] labels = buttons();
        for (int i = 0; i < labels.length; i++) {
            int[] b = bottom(i, labels.length);
            boolean on = buttonOn(i);
            drawButton(g, font, b[0], b[1], b[2], b[3], labels[i], on ? BUTTON_ON : BUTTON_OFF,
                    on && inside(mouseX, mouseY, b[0], b[1], b[2], b[3]));
        }

        if (note != null && !note.isEmpty()) {
            int[] b = bottom(0, 1);
            centered(g, font, fit(font, note, W - PAD * 2), left + W / 2, b[1] - 11, good ? C_GOOD : C_BAD);
        }
    }

    private void drawGate(GuiGraphicsExtractor g, int mouseX, int mouseY) {

        g.text(font, "진행 방식", left + PAD + 1, top + HEADER + 5, C_SUB, false);
        String[] modes = {"싱글플레이", "멀티플레이"};
        for (int i = 0; i < 2; i++) {
            int[] c = modeCell(i);
            boolean picked = multi == (i == 1);
            boolean locked = myRoom >= 0;
            cell(g, c, modes[i], picked, !locked && inside(mouseX, mouseY, c[0], c[1], c[2], c[3]), false);
        }

        g.text(font, "난이도" + (myRoom >= 0 && !noDifficulty ? " — 방의 난이도" : ""), left + PAD + 1, top + HEADER + 39, C_SUB, false);
        if (noDifficulty) {
            int[] c = difficultyCell(0);
            box(g, c[0], c[1], W - PAD * 2, c[3], 2, C_CARD, C_CARD_EDGE);
            centered(g, font, "프롤로그는 난이도가 없어요", left + W / 2, c[1] + 4, C_SUB);
        } else {
            for (int i = 0; i < 4; i++) {
                int[] c = difficultyCell(i);
                cell(g, c, DIFFICULTY[i], difficulty == i, myRoom < 0 && inside(mouseX, mouseY, c[0], c[1], c[2], c[3]), i == 3);
            }
            g.text(font, fit(font, DESCRIPTION[difficulty], W - PAD * 2), left + PAD + 1, top + HEADER + 71,
                    difficulty == 3 ? C_BAD : C_SUB, false);
        }

        if (!multi) {
            g.text(font, "혼자 자기만의 설산으로 가요", left + PAD + 1, top + HEADER + 84, C_SUB, false);
            return;
        }

        g.text(font, "열린 방 (2~4명)", left + PAD + 1, top + HEADER + 82, C_SUB, false);
        if (rooms.isEmpty()) {
            g.text(font, "아직 방이 없어요", left + PAD + 4, top + HEADER + 96, C_SUB, false);
        }
        for (int i = 0; i < Math.min(ROWS, rooms.size()); i++) {
            StoryWindow.RoomEntry room = rooms.get(i);
            int[] r = roomRow(i);
            box(g, r[0], r[1], r[2], r[3], 2, room.mine() ? C_CARD_HOVER : C_CARD, room.mine() ? C_BUTTON : C_CARD_EDGE);
            g.text(font, fit(font, room.name(), r[2] - 74), r[0] + 4, r[1] + 3, C_TEXT, false);
            String count = room.size() + "/" + room.capacity();
            g.text(font, count, r[0] + r[2] - 42 - font.width(count), r[1] + 3, C_SUB, false);
            int[] b = roomButton(i);
            String label = room.mine() ? (room.starting() ? "출발 중" : "내 방") : room.starting() ? "출발 중" : "참가";
            boolean on = !room.mine() && room.joinable();
            if (room.mine()) {
                drawButton(g, font, b[0], b[1], b[2], b[3], label, BUTTON_USED, false);
            } else {
                drawButton(g, font, b[0], b[1], b[2], b[3], label, on ? BUTTON_ON : BUTTON_OFF,
                        on && inside(mouseX, mouseY, b[0], b[1], b[2], b[3]));
            }
        }
    }

    private void cell(GuiGraphicsExtractor g, int[] c, String label, boolean picked, boolean hover, boolean danger) {
        int fill = picked ? (danger ? C_BAD : C_BUTTON) : hover ? C_CARD_HOVER : C_CARD;
        int edge = picked ? (danger ? 0xFF7A1E1A : C_BUTTON_EDGE) : C_CARD_EDGE;
        box(g, c[0], c[1], c[2], c[3], 2, fill, edge);
        centered(g, font, label, c[0] + c[2] / 2, c[1] + 4, picked ? C_WHITE : danger ? C_BAD : C_TEXT);
    }

    /** 확인 장면 · 돌아가기 · 방 출발 확인. */
    private void drawSmall(GuiGraphicsExtractor g) {

        int x = left + PAD + 2;
        int y = top + HEADER + 7;
        List<String> lines = new ArrayList<>();
        int titleColor = C_TEXT;
        String title;

        if (mode == StoryWindow.EXIT) {
            title = "본 월드로 돌아갈까요?";
            lines.add("진행은 그대로 남아 있어요.");
            lines.add("다음에 마을 원정대장에게 가면 이어서 해요.");
        } else {
            title = mode == StoryWindow.CONFIRM ? "방장이 원정을 시작했어요" : "스토리 모드로 바뀝니다";
            lines.add("시작하면 모험 모드로 바뀌어요.");
            lines.add("블록을 부수거나 놓을 수 없고,");
            lines.add("퀘스트 · 상점 · 결투장 · 귀환 주문서도 막혀요.");
            lines.add("끝나면 지금 이 자리로 돌아와요.");
            if (difficulty == 3) {
                lines.add("하드코어 — 쓰러지면 이 장을 처음부터 해요.");
            }
            if (mode == StoryWindow.CONFIRM) {
                long seconds = Math.max(0, msLeft - (System.currentTimeMillis() - receivedAt)) / 1000;
                lines.add(seconds + "초 안에 정해 주세요");
            }
        }

        g.text(font, title, x, y, titleColor, false);
        for (int i = 0; i < lines.size(); i++) {
            String text = lines.get(i);
            int color = text.startsWith("하드코어") ? C_BAD : C_SUB;
            g.text(font, fit(font, text, W - PAD * 2 - 4), x, y + 15 + i * 11, color, false);
        }
    }

    // =========================
    // 누르기
    // =========================

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {

        if (event.button() != 0 || sent) {
            return super.mouseClicked(event, doubleClick);
        }
        double mx = event.x();
        double my = event.y();

        String[] labels = buttons();
        for (int i = 0; i < labels.length; i++) {
            int[] b = bottom(i, labels.length);
            if (inside(mx, my, b[0], b[1], b[2], b[3]) && buttonOn(i)) {
                click();
                press(labels.length, i);
                return true;
            }
        }

        if (mode == StoryWindow.GATE && !confirming) {
            for (int i = 0; i < 2; i++) {
                int[] c = modeCell(i);
                if (myRoom < 0 && inside(mx, my, c[0], c[1], c[2], c[3])) {
                    click();
                    multi = i == 1;
                    note = "";
                    init();
                    return true;
                }
            }
            for (int i = 0; i < 4; i++) {
                int[] c = difficultyCell(i);
                if (myRoom < 0 && !noDifficulty && inside(mx, my, c[0], c[1], c[2], c[3])) {
                    click();
                    difficulty = i;
                    return true;
                }
            }
            if (multi) {
                for (int i = 0; i < Math.min(ROWS, rooms.size()); i++) {
                    int[] b = roomButton(i);
                    StoryWindow.RoomEntry room = rooms.get(i);
                    if (!room.mine() && room.joinable() && inside(mx, my, b[0], b[1], b[2], b[3])) {
                        click();
                        send(new StoryWindow.Action(session, StoryWindow.Action.JOIN, room.id()));
                        return true;
                    }
                }
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    private void press(int count, int i) {

        if (mode == StoryWindow.EXIT) {
            if (i == 1) {
                send(new StoryWindow.Action(session, StoryWindow.Action.EXIT, 0));
                sent = true;
            }
            onClose();
            return;
        }
        if (mode == StoryWindow.CONFIRM) {
            send(new StoryWindow.Action(session, StoryWindow.Action.CONFIRM, i == 1 ? 1 : 0));
            sent = true;
            onClose();
            return;
        }
        if (confirming) {
            if (i == 0) {
                confirming = false;
                init();
                return;
            }
            send(new StoryWindow.Action(session, StoryWindow.Action.START, difficulty));
            sent = true;
            onClose();
            return;
        }
        if (!multi) {
            confirming = true;
            init();
            return;
        }
        if (myRoom < 0) {
            send(new StoryWindow.Action(session, StoryWindow.Action.CREATE, difficulty));
        } else if (count == 2 && i == 1) {
            send(new StoryWindow.Action(session, StoryWindow.Action.ROOM_START, 0));
        } else {
            send(new StoryWindow.Action(session, StoryWindow.Action.LEAVE, 0));
        }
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

    /** 닫히면 서버에 알린다(보낸 뒤면 서버는 이미 그 창을 끝냈다). */
    @Override
    public void removed() {
        if (!sent) {
            send(new StoryWindow.Action(session, StoryWindow.Action.CLOSE, 0));
        }
        super.removed();
    }

    // =========================
    // 미리보기({@link DevPreview})
    // =========================

    /** 싱글 「시작」을 누른 것처럼 확인 장면으로. */
    void previewConfirm(int level) {
        multi = false;
        difficulty = level;
        confirming = true;
        init();
    }

    void previewMulti() {
        multi = true;
        init();
    }
}
