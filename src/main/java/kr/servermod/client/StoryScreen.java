package kr.servermod.client;

import kr.servermod.ServerMod;
import kr.servermod.story.StoryWindow;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static kr.servermod.client.LeafUi.*;

/**
 * 원정 창(10-31 사용자 그림 — 예전 원정대장 창의 1.5배). 마을 원정대장 · 소문 많은 어부(gate)를 누르면 연다.
 *
 * <pre>
 *   [설산 원정                          프롤로그 · 미상의 지도…]
 *   [ [싱글][멀티]   [ 쉬움 | 보통 | 어려움 | 하드코어 ]        ]
 *   [ ┌장 선택──┐   ┌──────────────────────────┐           ]
 *   [ │프롤로그 ✓│   │      장 미리보기(사진)      │           ]
 *   [ │1장   ▶  │   └──────────────────────────┘           ]
 *   [ │2장 11/15│   프롤로그 · 미상의 지도, 새로운 모험         ]
 *   [ │         │   몹이 약해요 (멀티 · 방 안: 내 방 한 줄)      ]
 *   [ └─────────┘   [ 시작 ] / 멀티 [ 방 생성 ][ 방 참여 ]       ]
 * </pre>
 * 멀티(10-31 사용자 "멀티 누르면 방 생성 / 방 참여로 나뉘어서"): 「방 생성」= 고른 난이도로 바로 방, 「방 참여」= 오른쪽 칸이 열린 방
 * 목록으로 바뀌고 줄마다 「참가」 · 아래 「뒤로」. 방에 들어가면 미리보기 아래에 내 방 한 줄 + 「나가기」(방장은 「시작」도).
 * 장은 골라서 미리보기만 볼 수 있고, 시작 · 방 만들기는 지금 할 장(서버가 NOW 로 보낸 것)을 골랐을 때만 — 시작하는 장은 서버가 정한다.
 * 싱글 「시작」을 누르면 같은 큰 창이 "스토리 모드로 바뀝니다" 확인 장면으로 바뀐다. 방장 출발 확인(CONFIRM) · 설산 원정대장
 * "본 월드로 돌아갈까요?"(EXIT)는 예전 작은 창 그대로.
 * 크기는 화면에 맞춰 줄어든다(GUI 배율 4 의 1080p = 480×270 에서도 들어가게) — 모든 칸은 {@link #init()} 의 크기에서 나온다.
 */
public final class StoryScreen extends Screen {

    private static final int W_GATE = 372;
    private static final int H_GATE = 306;
    private static final int W_SMALL = 248;
    private static final int H_SMALL = 132;
    private static final int HEADER = 24;
    private static final int PAD = 8;
    private static final int GAP = 8;
    private static final int TOP_ROW = 20;
    private static final int CHAPTER_ROW = 18;
    private static final int ROOM_ROW = 15;
    private static final int BUTTON_H = 18;
    private static final int LINE = 12;

    private static final String[] DIFFICULTY = {"쉬움", "보통", "어려움", "하드코어"};
    private static final String[] DESCRIPTION = {"몹이 약해요", "기본 세기예요", "몹이 세고 단단해요",
            "최대 인챈트로도 힘들어요 · 죽으면 그 장 처음부터"};

    private int session;
    private int mode;
    private String line;
    private boolean canGo;
    private List<StoryWindow.RoomEntry> rooms = new ArrayList<>();
    private List<StoryWindow.ChapterEntry> chapters = new ArrayList<>();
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
    /** 멀티 「방 참여」를 눌러 열린 방 목록을 보는 중. */
    private boolean joining;
    private boolean sent;
    /** 장 선택 목록에서 고른 줄(chapters 의 순번, 없으면 -1). */
    private int selected = -1;
    /** 장마다 미리보기 그림이 있는지(textures/gui/story/chapter_NN.png). */
    private final Map<Integer, Boolean> hasPicture = new HashMap<>();

    private int left;
    private int top;
    private int w;
    private int h;

    StoryScreen(StoryWindow.Payload payload) {
        super(Component.literal("설산 원정"));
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
        chapters = payload.chapters();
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
        if (myRoom >= 0) {
            joining = false;
        }
        if (payload.open() || selected < 0 || selected >= chapters.size()) {
            selected = firstPick();
        }
        if (minecraft != null) {
            init();
        }
    }

    /** 처음 고를 줄 — 지금 할 장, 없으면 다음에 열릴 장, 그것도 없으면 마지막 장. */
    private int firstPick() {
        for (int want : new int[]{StoryWindow.ChapterEntry.NOW, StoryWindow.ChapterEntry.LOCKED}) {
            for (int i = 0; i < chapters.size(); i++) {
                if (chapters.get(i).state() == want) {
                    return i;
                }
            }
        }
        return chapters.size() - 1;
    }

    private boolean big() {
        return mode == StoryWindow.GATE;
    }

    @Override
    protected void init() {
        w = big() ? Math.min(W_GATE, width - 16) : W_SMALL;
        h = big() ? Math.min(H_GATE, height - 16) : H_SMALL;
        left = (width - w) / 2;
        top = (height - h) / 2;
    }

    // =========================
    // 자리 — 그리기와 누르기가 같은 것을 쓴다
    // =========================

    private int listW() {
        return Math.round((w - PAD * 2 - GAP) * 0.34F);
    }

    private int rightX() {
        return left + PAD + listW() + GAP;
    }

    private int rightW() {
        return w - PAD * 2 - listW() - GAP;
    }

    private int rowY() {
        return top + HEADER + 6;
    }

    private int bodyY() {
        return rowY() + TOP_ROW + 6;
    }

    private int bodyBottom() {
        return top + h - PAD;
    }

    private int[] modeCell(int i) {
        int cw = (listW() - 4) / 2;
        return new int[]{left + PAD + i * (cw + 4), rowY(), cw, TOP_ROW};
    }

    private int[] difficultyCell(int i) {
        int cw = (rightW() - 9) / 4;
        return new int[]{rightX() + i * (cw + 3), rowY(), cw, TOP_ROW};
    }

    private int[] chapterRow(int i) {
        return new int[]{left + PAD + 3, bodyY() + 16 + i * CHAPTER_ROW, listW() - 6, CHAPTER_ROW - 2};
    }

    private int chapterRows() {
        return Math.max(0, (bodyBottom() - bodyY() - 19) / CHAPTER_ROW);
    }

    /** 오른쪽 칸 아래에서부터: 단추 · 알림 줄 · (멀티) 방 세 줄 · 그 위가 그림과 글 두 줄. */
    private int buttonsY() {
        return bodyBottom() - BUTTON_H;
    }

    private int noteY() {
        return buttonsY() - LINE;
    }

    private boolean inRoom() {
        return multi && myRoom >= 0;
    }

    /** 미리보기 그림 — 16:9, 오른쪽 칸 폭에 맞추되 아래 글 두 줄(방 안이면 내 방 한 줄까지)이 들어갈 만큼만. */
    private int[] picture() {
        int below = LINE * 2 + 6 + (inRoom() ? ROOM_ROW + 2 : 0);
        int bottomLimit = noteY() - 4;
        int ph = Math.min(Math.round(rightW() * 9F / 16F), bottomLimit - below - bodyY());
        ph = Math.max(ph, 20);
        int pw = Math.round(ph * 16F / 9F);
        return new int[]{rightX() + (rightW() - pw) / 2, bodyY(), pw, ph};
    }

    /** 「방 참여」 목록의 줄 — 오른쪽 칸 맨 위 제목 한 줄 아래부터 알림 줄 위까지. */
    private int[] roomRow(int i) {
        return new int[]{rightX(), bodyY() + 14 + i * ROOM_ROW, rightW(), ROOM_ROW - 2};
    }

    private int roomRows() {
        return Math.max(0, (noteY() - 4 - bodyY() - 14) / ROOM_ROW);
    }

    /** 방 안 — 미리보기 아래 글 두 줄 밑의 내 방 한 줄. */
    private int[] myRoomRow() {
        int[] p = picture();
        return new int[]{rightX(), p[1] + p[3] + 5 + LINE * 2 + 2, rightW(), ROOM_ROW - 2};
    }

    private int[] roomButton(int i) {
        int[] r = roomRow(i);
        return new int[]{r[0] + r[2] - 38, r[1] + 1, 36, r[3] - 2};
    }

    /** 아래 단추들 — 원정 창은 오른쪽 칸 안, 확인 · 작은 창은 꽉 차게. 한 개면 꽉, 두 개면 반씩. */
    private int[] bottom(int i, int count) {
        boolean right = big() && !confirming;
        int x0 = right ? rightX() : left + PAD;
        int span = right ? rightW() : w - PAD * 2;
        int bw = (span - (count - 1) * 6) / count;
        return new int[]{x0 + i * (bw + 6), top + h - PAD - BUTTON_H, bw, BUTTON_H};
    }

    // =========================
    // 고른 장
    // =========================

    private StoryWindow.ChapterEntry picked() {
        return selected >= 0 && selected < chapters.size() ? chapters.get(selected) : null;
    }

    /** 고른 장이 지금 할 장인가(목록이 없으면 — 옛 서버 — 그냥 된다). */
    private boolean pickedNow() {
        StoryWindow.ChapterEntry entry = picked();
        return entry == null || entry.state() == StoryWindow.ChapterEntry.NOW;
    }

    private static String status(StoryWindow.ChapterEntry entry) {
        return switch (entry.state()) {
            case StoryWindow.ChapterEntry.DONE -> "이미 끝낸 장이에요";
            case StoryWindow.ChapterEntry.LATER -> "앞 장을 먼저 끝내야 해요";
            case StoryWindow.ChapterEntry.LOCKED -> entry.month() + "월 " + entry.day() + "일에 열려요";
            default -> "";
        };
    }

    private Identifier pictureOf(StoryWindow.ChapterEntry entry) {
        return Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, String.format("textures/gui/story/chapter_%02d.png", entry.number()));
    }

    private boolean hasPicture(StoryWindow.ChapterEntry entry) {
        return hasPicture.computeIfAbsent(entry.number(),
                n -> minecraft.getResourceManager().getResource(pictureOf(entry)).isPresent());
    }

    // =========================
    // 단추
    // =========================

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
            if (joining) {
                return new String[]{"뒤로"};
            }
            return new String[]{noDifficulty ? "방 생성" : "방 생성 (" + DIFFICULTY[difficulty] + ")", "방 참여"};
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
        if (!multi) {
            return canGo && pickedNow();
        }
        if (myRoom < 0) {
            return joining || i == 1 || canGo && pickedNow(); // 뒤로 · 방 참여는 늘, 방 생성은 지금 할 장일 때
        }
        if (owner && i == 1) {
            StoryWindow.RoomEntry mine = mine();
            return mine != null && mine.size() >= 2 && !mine.starting();
        }
        return true; // 나가기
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

        panel(g, left, top, w, h, HEADER, PAD);
        String title = mode == StoryWindow.EXIT ? "원정대장" : "설산 원정";
        g.text(font, title, left + PAD + 2, top + 8, C_TEXT, false);
        String right = fit(font, line, w - PAD * 2 - font.width(title) - 16);
        g.text(font, right, left + w - PAD - 2 - font.width(right), top + 8, C_SUB, false);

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
            centered(g, font, fit(font, note, b[2]), b[0] + b[2] / 2, b[1] - 11, good ? C_GOOD : C_BAD);
        }
    }

    private void drawGate(GuiGraphicsExtractor g, int mouseX, int mouseY) {

        // ---- 싱글 · 멀티
        String[] modes = {"싱글", "멀티"};
        for (int i = 0; i < 2; i++) {
            int[] c = modeCell(i);
            boolean picked = multi == (i == 1);
            boolean locked = myRoom >= 0;
            cell(g, c, modes[i], picked, !locked && inside(mouseX, mouseY, c[0], c[1], c[2], c[3]), false);
        }

        // ---- 난이도
        if (noDifficulty) {
            int[] c = difficultyCell(0);
            box(g, c[0], c[1], rightW(), c[3], 2, C_CARD, C_CARD_EDGE);
            centered(g, font, "난이도 없음 — 이야기만 즐겨요", rightX() + rightW() / 2, c[1] + 6, C_SUB);
        } else {
            for (int i = 0; i < 4; i++) {
                int[] c = difficultyCell(i);
                cell(g, c, DIFFICULTY[i], difficulty == i, myRoom < 0 && inside(mouseX, mouseY, c[0], c[1], c[2], c[3]), i == 3);
            }
        }

        // ---- 장 선택
        int listX = left + PAD;
        box(g, listX, bodyY(), listW(), bodyBottom() - bodyY(), 2, C_PANEL_LIGHT, C_CARD_EDGE);
        g.text(font, "장 선택", listX + 5, bodyY() + 5, C_SUB, false);
        for (int i = 0; i < Math.min(chapterRows(), chapters.size()); i++) {
            StoryWindow.ChapterEntry entry = chapters.get(i);
            int[] r = chapterRow(i);
            boolean isPicked = i == selected;
            boolean hover = inside(mouseX, mouseY, r[0], r[1], r[2], r[3]);
            box(g, r[0], r[1], r[2], r[3], 2, isPicked ? C_BUTTON : hover ? C_CARD_HOVER : C_CARD, isPicked ? C_BUTTON_EDGE : C_CARD_EDGE);
            boolean dim = entry.state() == StoryWindow.ChapterEntry.LOCKED || entry.state() == StoryWindow.ChapterEntry.LATER;
            g.text(font, entry.label(), r[0] + 5, r[1] + 4, isPicked ? C_WHITE : dim ? C_SUB : C_TEXT, false);
            String mark = switch (entry.state()) {
                case StoryWindow.ChapterEntry.DONE -> "✔";
                case StoryWindow.ChapterEntry.NOW -> "▶";
                case StoryWindow.ChapterEntry.LOCKED -> entry.month() + "/" + entry.day();
                default -> "·";
            };
            int markColor = isPicked ? C_WHITE : entry.state() == StoryWindow.ChapterEntry.DONE ? C_GOOD
                    : entry.state() == StoryWindow.ChapterEntry.NOW ? C_BUTTON : C_SUB;
            g.text(font, mark, r[0] + r[2] - 5 - font.width(mark), r[1] + 4, markColor, false);
        }

        // ---- 멀티 「방 참여」 — 오른쪽 칸이 열린 방 목록
        if (multi && myRoom < 0 && joining) {
            g.text(font, "참여할 방 (2~4명)", rightX(), bodyY() + 3, C_SUB, false);
            if (rooms.isEmpty()) {
                g.text(font, "아직 열린 방이 없어요", rightX() + 3, bodyY() + 17, C_SUB, false);
            }
            for (int i = 0; i < Math.min(roomRows(), rooms.size()); i++) {
                StoryWindow.RoomEntry room = rooms.get(i);
                int[] r = roomRow(i);
                drawRoom(g, r, room);
                int[] b = roomButton(i);
                String label = room.starting() ? "출발 중" : room.size() >= room.capacity() ? "가득" : "참가";
                boolean on = room.joinable();
                drawButton(g, font, b[0], b[1], b[2], b[3], label, on ? BUTTON_ON : BUTTON_OFF,
                        on && inside(mouseX, mouseY, b[0], b[1], b[2], b[3]));
            }
            return;
        }

        // ---- 장 미리보기
        StoryWindow.ChapterEntry entry = picked();
        int[] p = picture();
        box(g, p[0] - 1, p[1] - 1, p[2] + 2, p[3] + 2, 2, C_PANEL_SHADE, C_CARD_EDGE);
        if (entry != null && entry.state() != StoryWindow.ChapterEntry.LOCKED && hasPicture(entry)) {
            g.blit(RenderPipelines.GUI_TEXTURED, pictureOf(entry), p[0], p[1], 0, 0, p[2], p[3], 512, 288, 512, 288);
        } else {
            String empty = entry == null ? "" : entry.state() == StoryWindow.ChapterEntry.LOCKED ? "🔒 " + status(entry) : "미리보기 준비 중";
            centered(g, font, empty, p[0] + p[2] / 2, p[1] + p[3] / 2 - 4, C_SUB);
        }

        int ty = p[1] + p[3] + 5;
        if (entry != null) {
            g.text(font, fit(font, entry.label() + " · " + entry.title(), rightW()), rightX(), ty, C_TEXT, false);
        }
        String description;
        int color = C_SUB;
        if (entry != null && entry.state() != StoryWindow.ChapterEntry.NOW) {
            description = status(entry);
        } else if (noDifficulty) {
            description = multi ? "2~4명이 같이 가요" : "혼자 나만의 원정 판으로 가요";
        } else {
            description = DESCRIPTION[difficulty];
            color = difficulty == 3 ? C_BAD : C_SUB;
        }
        g.text(font, fit(font, description, rightW()), rightX(), ty + LINE, color, false);

        // ---- 멀티 · 방 안 — 내 방 한 줄
        StoryWindow.RoomEntry mine = mine();
        if (inRoom() && mine != null) {
            int[] r = myRoomRow();
            drawRoom(g, r, mine);
            int[] b = {r[0] + r[2] - 38, r[1] + 1, 36, r[3] - 2};
            drawButton(g, font, b[0], b[1], b[2], b[3], mine.starting() ? "출발 중" : "내 방", BUTTON_USED, false);
        }
    }

    private void drawRoom(GuiGraphicsExtractor g, int[] r, StoryWindow.RoomEntry room) {
        box(g, r[0], r[1], r[2], r[3], 2, room.mine() ? C_CARD_HOVER : C_CARD, room.mine() ? C_BUTTON : C_CARD_EDGE);
        g.text(font, fit(font, room.name(), r[2] - 74), r[0] + 4, r[1] + 3, C_TEXT, false);
        String count = room.size() + "/" + room.capacity();
        g.text(font, count, r[0] + r[2] - 42 - font.width(count), r[1] + 3, C_SUB, false);
    }

    private void cell(GuiGraphicsExtractor g, int[] c, String label, boolean picked, boolean hover, boolean danger) {
        int fill = picked ? (danger ? C_BAD : C_BUTTON) : hover ? C_CARD_HOVER : C_CARD;
        int edge = picked ? (danger ? 0xFF7A1E1A : C_BUTTON_EDGE) : C_CARD_EDGE;
        box(g, c[0], c[1], c[2], c[3], 2, fill, edge);
        centered(g, font, label, c[0] + c[2] / 2, c[1] + (c[3] - 8) / 2, picked ? C_WHITE : danger ? C_BAD : C_TEXT);
    }

    /** 확인 장면(큰 창 그대로) · 돌아가기 · 방 출발 확인(작은 창). */
    private void drawSmall(GuiGraphicsExtractor g) {

        int x = left + PAD + 2;
        int y = top + HEADER + 7;
        List<String> lines = new ArrayList<>();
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
            if (difficulty == 3 && !noDifficulty) {
                lines.add("하드코어 — 쓰러지면 이 장을 처음부터 해요.");
            }
            if (mode == StoryWindow.CONFIRM) {
                long seconds = Math.max(0, msLeft - (System.currentTimeMillis() - receivedAt)) / 1000;
                lines.add(seconds + "초 안에 정해 주세요");
            }
        }

        g.text(font, title, x, y, C_TEXT, false);
        for (int i = 0; i < lines.size(); i++) {
            String text = lines.get(i);
            int color = text.startsWith("하드코어") ? C_BAD : C_SUB;
            g.text(font, fit(font, text, w - PAD * 2 - 4), x, y + 15 + i * 11, color, false);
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
                    joining = false;
                    note = "";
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
            for (int i = 0; i < Math.min(chapterRows(), chapters.size()); i++) {
                int[] r = chapterRow(i);
                if (inside(mx, my, r[0], r[1], r[2], r[3])) {
                    click();
                    selected = i;
                    note = "";
                    return true;
                }
            }
            if (multi && myRoom < 0 && joining) {
                for (int i = 0; i < Math.min(roomRows(), rooms.size()); i++) {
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
            if (joining) {
                joining = false; // 뒤로
            } else if (i == 0) {
                send(new StoryWindow.Action(session, StoryWindow.Action.CREATE, difficulty));
            } else {
                joining = true;
                note = "";
            }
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

    /** 멀티 「방 참여」를 누른 것처럼. */
    void previewJoining() {
        multi = true;
        joining = true;
        init();
    }

    /** 장 선택 목록의 이 줄을 고른 것처럼. */
    void previewSelect(int index) {
        selected = index;
    }
}
