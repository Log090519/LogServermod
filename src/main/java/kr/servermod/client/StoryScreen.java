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
import net.minecraft.util.FormattedCharSequence;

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
 *   [ │         │   몹이 약해요 · ▶ 줄거리 펼치기(멀티 · 방 안: 내 방 한 줄)]
 *   [ └─────────┘   [ 시작 ] / 멀티 [ 방 생성 ][ 방 참여 ]       ]
 * </pre>
 * 줄거리(10-31 사용자 "나무위키처럼 접고 펴는"): 장 파일 summary — 펼치면 「줄거리 접기」 바로 아래(글 적는 자리)에 펼쳐진다
 * (사용자 "사진 자리 말고 원래 적는 곳에" — 그림은 그대로 두고 조금 줄여 자리를 낸다, 길면 휠로 내림). [닉네임] 은 내 이름.
 * 하드코어를 고르면 창이 1초에 걸쳐 붉어지고(아래로 갈수록 진하게) 천천히 숨 쉬듯, 시작 단추도 붉게 물든다
 * — 설명 글씨도 조금 크게(사용자 문장 그대로, N = 3).
 * 멀티(10-31 사용자 "멀티 누르면 방 생성 / 방 참여로 나뉘어서"): 「방 생성」= 고른 난이도로 바로 방, 「방 참여」= 오른쪽 칸이 열린 방
 * 목록으로 바뀌고 줄마다 「참가」 · 아래 「뒤로」. 방에 들어가면 미리보기 아래에 내 방 한 줄 + 「나가기」(방장은 「시작」도).
 * 장은 골라서 미리보기만 볼 수 있고, 시작 · 방 만들기는 지금 할 장(서버가 NOW 로 보낸 것)을 골랐을 때만 — 시작하는 장은 서버가 정한다.
 * 싱글 「시작」을 누르면 같은 큰 창이 "스토리 모드로 바뀝니다" 확인 장면으로 바뀐다. 방장 출발 확인(CONFIRM) · 설산 원정대장
 * "본 월드로 돌아갈까요?"(EXIT)는 예전 작은 창 그대로.
 * 크기는 화면에 맞춰 줄어든다(GUI 배율 4 의 1080p = 480×270 에서도 들어가게) — 모든 칸은 {@link #init()} 의 크기에서 나온다.
 */
public final class StoryScreen extends Screen {

    /** 10-31 밤 사용자 "가로로 조금만 넓히자" — 372 → 412. */
    private static final int W_GATE = 412;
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
    private static final String[] DESCRIPTION = {"몹이 약합니다", "기본 세기입니다", "몹이 세고 단단합니다",
            "이 난이도는 전투에 관한 난이도가 일반 월드에 비해 최소 3배 이상 강해집니다."};
    /** 하드코어 설명 글씨 크기(사용자 "아주 살짝 키워서") — 그릴 땐 {@link #snapped} 로 화면 점에 맞춘다. */
    private static final float HARD_SCALE = 1.12F;
    /**
     * 하드코어 설명 글씨 색 — 붉어진 창 바탕 위에서 읽히게 C_BAD 보다 짙게(11-19 사용자 "하드코어 안내 글자가 깨져 보인다":
     * 1.12배 점 글꼴이 획마다 2 · 3칸으로 들쭉날쭉했고, 붉은 바탕에 붉은 글씨라 더 흐렸다).
     */
    private static final int C_HARD = 0xFF8E1C12;
    /** 하드코어 붉은 기 — 다 붉어지는 데 걸리는 시간(ms) · 가장 짙을 때 투명도. */
    private static final long RED_MS = 1000; // 11-11 사용자 "1초"(처음 3초 → 6초 → 10-31 4초 → 1초)
    private static final int RED_ALPHA = 0x40;
    /** 확인 장면 "스토리 모드로 바뀝니다" 글씨 크기(10-31 사용자 "조금 더 키워"). */
    private static final float CONFIRM_SCALE = 1.3F;
    private static final int C_RED = 0xC23A2E;
    /** 펼친 줄거리가 적어도 차지할 높이 — 모자라면 그림을 줄인다. */
    private static final int SUMMARY_MIN = 76;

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
    /** 줄거리를 펼쳤나 · 얼마나 내렸나(픽셀). */
    private boolean summaryOpen;
    private int summaryScroll;
    /** 하드코어를 고른 때(붉어지기 시작) — 아니면 0. */
    private long hardcoreSince;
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

    /** 큰 창 — 원정 창 · 확인 장면 · 방장 출발 확인(문구가 길어서, 10-31). 돌아가기만 작은 창. */
    private boolean big() {
        return mode != StoryWindow.EXIT;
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

    /** 고른 장 아래 줄 — 난이도 설명은 지금 할 장이고 난이도가 있을 때만(하드코어는 조금 큰 글씨로 한두 줄). */
    private boolean showsDifficultyText() {
        StoryWindow.ChapterEntry entry = picked();
        return !noDifficulty && (entry == null || entry.state() == StoryWindow.ChapterEntry.NOW);
    }

    private List<FormattedCharSequence> hardLines() {
        return font.split(Component.literal(DESCRIPTION[3]), Math.round(rightW() / snapped(HARD_SCALE)));
    }

    /**
     * 글씨 배율을 화면 점에 맞게 — 점 글꼴은 글자 한 점이 화면 점 정수 개일 때만 고르게 그려진다. 화면 배율(GUI 크기) × 배율을
     * 가장 가까운 정수로 반올림해 나눈다(작아지지는 않음). GUI 크기 2 · 3 · 4 에서 1.12배는 1배, 1.3배는 1.5 · 1.33 · 1.25배.
     */
    static float snapped(float scale) {
        int gui = Math.max(1, Minecraft.getInstance().getWindow().getGuiScale());
        return Math.max(gui, Math.round(gui * scale)) / (float) gui;
    }

    private int difficultyTextH() {
        if (!showsDifficultyText()) {
            return 0;
        }
        return difficulty == 3 ? Math.round(hardLines().size() * LINE * snapped(HARD_SCALE)) : LINE;
    }

    private boolean showsStatus() {
        StoryWindow.ChapterEntry entry = picked();
        return entry != null && entry.state() != StoryWindow.ChapterEntry.NOW;
    }

    private boolean hasSummary() {
        StoryWindow.ChapterEntry entry = picked();
        return entry != null && !entry.summary().isEmpty();
    }

    /** 그림 아래: 제목 · 난이도 설명 · 상태 · 줄거리 접기/펴기 · (방 안) 내 방. */
    private int belowPicture() {
        return 5 + LINE + difficultyTextH() + (showsStatus() ? LINE : 0) + (hasSummary() ? LINE : 0) + (inRoom() ? ROOM_ROW + 2 : 0) + 2
                + (summaryShown() ? SUMMARY_MIN : 0);
    }

    private boolean summaryShown() {
        return summaryOpen && hasSummary();
    }

    /** 「▶ 줄거리 펼치기」 줄 — 누르는 자리. */
    private int[] toggleRect() {
        int[] p = picture();
        int y = p[1] + p[3] + 5 + LINE + difficultyTextH() + (showsStatus() ? LINE : 0);
        return new int[]{rightX(), y - 2, font.width(toggleLabel()) + 4, LINE};
    }

    private String toggleLabel() {
        return summaryOpen ? "▼ 줄거리 접기" : "▶ 줄거리 펼치기";
    }

    /** 펼친 줄거리 — 「줄거리 접기」 아래(방 안이면 내 방 줄 아래)부터 알림 줄 위까지. */
    private int[] summaryBox() {
        int[] t = toggleRect();
        int y = t[1] + LINE + 3 + (inRoom() ? ROOM_ROW + 2 : 0);
        return new int[]{rightX(), y, rightW(), Math.max(20, noteY() - 2 - y)};
    }

    /** 줄거리 글 줄들 — 문단 사이는 빈 줄, [닉네임] 은 내 이름. */
    private List<FormattedCharSequence> summaryLines(int width) {
        StoryWindow.ChapterEntry entry = picked();
        List<FormattedCharSequence> out = new ArrayList<>();
        if (entry == null) {
            return out;
        }
        String name = minecraft.player == null ? "나" : minecraft.player.getName().getString();
        String[] paragraphs = entry.summary().replace("[닉네임]", name).split("\n");
        for (String paragraph : paragraphs) {
            if (paragraph.isBlank()) {
                out.add(FormattedCharSequence.EMPTY);
            } else {
                out.addAll(font.split(Component.literal(paragraph), width));
            }
        }
        return out;
    }

    private int summaryMaxScroll() {
        int[] b = summaryBox();
        return Math.max(0, summaryLines(b[2] - 14).size() * (font.lineHeight + 2) - (b[3] - 10));
    }

    /** 미리보기 그림 — 16:9, 오른쪽 칸 폭에 맞추되 아래 줄들(제목 · 설명 · 줄거리 · 방 안이면 내 방)이 들어갈 만큼만. */
    private int[] picture() {
        int below = belowPicture();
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

    /** 방 안 — 그림 아래 줄들 밑의 내 방 한 줄. */
    private int[] myRoomRow() {
        int[] p = picture();
        int y = p[1] + p[3] + 5 + LINE + difficultyTextH() + (showsStatus() ? LINE : 0) + (hasSummary() ? LINE : 0) + 1;
        return new int[]{rightX(), y, rightW(), ROOM_ROW - 2};
    }

    private int[] roomButton(int i) {
        int[] r = roomRow(i);
        return new int[]{r[0] + r[2] - 38, r[1] + 1, 36, r[3] - 2};
    }

    /** 아래 단추들 — 원정 창은 오른쪽 칸 안, 확인 · 작은 창은 꽉 차게. 한 개면 꽉, 두 개면 반씩. */
    private int[] bottom(int i, int count) {
        boolean right = mode == StoryWindow.GATE && !confirming;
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
            case StoryWindow.ChapterEntry.DONE -> "이미 끝낸 장입니다";
            case StoryWindow.ChapterEntry.LATER -> "앞 장을 먼저 끝내야 합니다";
            case StoryWindow.ChapterEntry.LOCKED -> entry.month() + "월 " + entry.day() + "일에 열립니다";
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
        drawHardcoreRed(g);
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
        float red = redness();
        for (int i = 0; i < labels.length; i++) {
            int[] b = bottom(i, labels.length);
            boolean on = buttonOn(i);
            boolean hover = on && inside(mouseX, mouseY, b[0], b[1], b[2], b[3]);
            if (on && red > 0F && (labels[i].equals("시작") || labels[i].startsWith("방 생성"))) {
                drawRedButton(g, b, labels[i], hover, red);
            } else {
                drawButton(g, font, b[0], b[1], b[2], b[3], labels[i], on ? BUTTON_ON : BUTTON_OFF, hover);
            }
        }

        if (note != null && !note.isEmpty()) {
            int[] b = bottom(0, 1);
            centered(g, font, fit(font, note, b[2]), b[0] + b[2] / 2, b[1] - 11, good ? C_GOOD : C_BAD);
        }
    }

    /** 하드코어 붉은 기 세기(0~1) — 고른 때부터 1초에 걸쳐 차오르고(처음엔 느리게), 그 뒤엔 천천히 숨 쉬듯. 하드코어가 아니면 0. */
    private float redness() {
        if (mode != StoryWindow.GATE || noDifficulty || difficulty != 3) {
            hardcoreSince = 0;
            return 0F;
        }
        long now = System.currentTimeMillis();
        if (hardcoreSince == 0) {
            hardcoreSince = now;
        }
        long since = now - hardcoreSince;
        if (since <= RED_MS) {
            float t = since / (float) RED_MS;
            return t * t * (3F - 2F * t); // 부드럽게 시작해 부드럽게 멈춤
        }
        return 0.85F + 0.15F * (float) Math.cos((since - RED_MS) / 1400.0);
    }

    /** 창 바탕 붉은 기 — 위는 옅게, 아래로 갈수록 진하게(10-31 사용자). */
    private void drawHardcoreRed(GuiGraphicsExtractor g) {
        float strength = redness();
        if (strength <= 0F) {
            return;
        }
        int topAlpha = Math.round(RED_ALPHA * 0.35F * strength);
        int bottomAlpha = Math.round(RED_ALPHA * 2.3F * strength); // 아래 더 붉게(10-31 사용자 "티가 안 난다" — 1.4 → 2.3)
        // 둥근 모서리 두 줄은 비켜서
        g.fillGradient(left + 1, top + 3, left + w - 1, top + h - 3, (topAlpha << 24) | C_RED, (bottomAlpha << 24) | C_RED);
        g.fill(left + 3, top + 1, left + w - 3, top + 3, (topAlpha << 24) | C_RED);
        g.fill(left + 3, top + h - 3, left + w - 3, top + h - 1, (bottomAlpha << 24) | C_RED);
    }

    /** 하드코어일 때 시작 · 방 생성 단추 — 초록에서 붉은색 쪽으로 물든다(붉은 기만큼). */
    private void drawRedButton(GuiGraphicsExtractor g, int[] b, String label, boolean hover, float strength) {
        float t = 0.85F * strength; // 다 오르면 따뜻한 붉은색(0.65 는 갈색으로 보였다)
        int fill = blend(hover ? C_BUTTON_HOVER : C_BUTTON, C_BAD, t);
        int edge = blend(C_BUTTON_EDGE, 0xFF7A1E1A, t);
        box(g, b[0], b[1], b[2], b[3], 2, fill, edge);
        g.fill(b[0] + 2, b[1] + b[3] - 2, b[0] + b[2] - 2, b[1] + b[3] - 1, blend(hover ? C_BUTTON : C_BUTTON_SHADE, 0xFF8E2A22, t));
        g.text(font, label, b[0] + (b[2] - font.width(label)) / 2, b[1] + (b[3] - 8) / 2, C_WHITE, false);
    }

    private static int blend(int from, int to, float t) {
        int a = Math.round(((from >>> 24) & 0xFF) * (1 - t) + ((to >>> 24) & 0xFF) * t);
        int r = Math.round(((from >> 16) & 0xFF) * (1 - t) + ((to >> 16) & 0xFF) * t);
        int gr = Math.round(((from >> 8) & 0xFF) * (1 - t) + ((to >> 8) & 0xFF) * t);
        int bl = Math.round((from & 0xFF) * (1 - t) + (to & 0xFF) * t);
        return (a << 24) | (r << 16) | (gr << 8) | bl;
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
            centered(g, font, "난이도 없음", rightX() + rightW() / 2, c[1] + 6, C_SUB);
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
                g.text(font, "아직 열린 방이 없습니다", rightX() + 3, bodyY() + 17, C_SUB, false);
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

        // ---- 장 미리보기(펼치면 그 자리가 줄거리)
        StoryWindow.ChapterEntry entry = picked();
        int[] p = picture();
        box(g, p[0] - 1, p[1] - 1, p[2] + 2, p[3] + 2, 2, C_PANEL_SHADE, C_CARD_EDGE);
        if (entry != null && entry.state() != StoryWindow.ChapterEntry.LOCKED && hasPicture(entry)) {
            g.blit(RenderPipelines.GUI_TEXTURED, pictureOf(entry), p[0], p[1], 0, 0, p[2], p[3], 512, 288, 512, 288);
        } else {
            String empty = entry == null ? "" : entry.state() == StoryWindow.ChapterEntry.LOCKED ? "🔒 " + status(entry) : "미리보기 준비 중";
            centered(g, font, empty, p[0] + p[2] / 2, p[1] + p[3] / 2 - 4, C_SUB);
        }

        int y = p[1] + p[3] + 5;
        if (entry != null) {
            g.text(font, fit(font, entry.label() + " · " + entry.title(), rightW()), rightX(), y, C_TEXT, false);
        }
        y += LINE;
        if (showsDifficultyText()) {
            if (difficulty == 3) {
                g.pose().pushMatrix();
                g.pose().translate(rightX(), y);
                g.pose().scale(snapped(HARD_SCALE), snapped(HARD_SCALE));
                List<FormattedCharSequence> lines = hardLines();
                for (int i = 0; i < lines.size(); i++) {
                    g.text(font, lines.get(i), 0, i * LINE, C_HARD, false);
                }
                g.pose().popMatrix();
            } else {
                g.text(font, fit(font, DESCRIPTION[difficulty], rightW()), rightX(), y, C_SUB, false);
            }
            y += difficultyTextH();
        }
        if (showsStatus()) {
            g.text(font, fit(font, status(entry), rightW()), rightX(), y, C_SUB, false);
            y += LINE;
        }
        if (hasSummary()) {
            int[] t = toggleRect();
            boolean hover = inside(mouseX, mouseY, t[0], t[1], t[2], t[3]);
            g.text(font, toggleLabel(), rightX(), y, hover ? C_BUTTON_HOVER : C_BUTTON, false);
            if (hover) {
                g.fill(rightX(), y + font.lineHeight, rightX() + font.width(toggleLabel()), y + font.lineHeight + 1, C_BUTTON_HOVER);
            }
        }

        // ---- 멀티 · 방 안 — 내 방 한 줄
        StoryWindow.RoomEntry mine = mine();
        if (inRoom() && mine != null) {
            int[] r = myRoomRow();
            drawRoom(g, r, mine);
            int[] b = {r[0] + r[2] - 38, r[1] + 1, 36, r[3] - 2};
            drawButton(g, font, b[0], b[1], b[2], b[3], mine.starting() ? "출발 중" : "내 방", BUTTON_USED, false);
        }

        // ---- 펼친 줄거리 — 글 적는 자리(접기 줄 아래)
        if (summaryShown()) {
            drawSummary(g);
        }
    }

    /** 펼친 줄거리 — 접기 줄 아래에 글. 넘치면 휠로 내리고 오른쪽에 얇은 막대. */
    private void drawSummary(GuiGraphicsExtractor g) {
        int[] b = summaryBox();
        box(g, b[0], b[1], b[2], b[3], 2, C_CARD, C_CARD_EDGE);
        List<FormattedCharSequence> lines = summaryLines(b[2] - 14);
        int step = font.lineHeight + 2;
        summaryScroll = Math.max(0, Math.min(summaryScroll, summaryMaxScroll()));
        g.enableScissor(b[0] + 1, b[1] + 1, b[0] + b[2] - 1, b[1] + b[3] - 1);
        for (int i = 0; i < lines.size(); i++) {
            int y = b[1] + 5 + i * step - summaryScroll;
            if (y > b[1] - step && y < b[1] + b[3]) {
                g.text(font, lines.get(i), b[0] + 6, y, C_TEXT, false);
            }
        }
        g.disableScissor();
        int max = summaryMaxScroll();
        if (max > 0) {
            int track = b[3] - 6;
            int thumb = Math.max(10, track * (b[3] - 10) / (b[3] - 10 + max));
            int ty = b[1] + 3 + (track - thumb) * summaryScroll / max;
            g.fill(b[0] + b[2] - 4, b[1] + 3, b[0] + b[2] - 2, b[1] + 3 + track, C_TRACK);
            g.fill(b[0] + b[2] - 4, ty, b[0] + b[2] - 2, ty + thumb, C_THUMB);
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
        int width = w - PAD * 2 - 4;
        List<String> lines = new ArrayList<>();

        if (mode == StoryWindow.EXIT) {
            g.text(font, "본 월드로 돌아가시겠습니까?", x, y, C_TEXT, false);
            y += 15;
            lines.add("진행은 그대로 남아 있습니다.");
            lines.add("다음에 마을 원정대장에게 가면 이어서 합니다.");
        } else {
            if (mode == StoryWindow.CONFIRM) {
                g.text(font, "방장이 원정을 시작했습니다", x, y, C_TEXT, false);
                y += 13;
            }
            // 10-31 사용자: 빨간색 · 조금 크게
            g.pose().pushMatrix();
            g.pose().translate(x, y);
            g.pose().scale(snapped(CONFIRM_SCALE), snapped(CONFIRM_SCALE));
            g.text(font, "스토리 모드로 바뀝니다", 0, 0, C_BAD, false);
            g.pose().popMatrix();
            y += Math.round(font.lineHeight * snapped(CONFIRM_SCALE)) + 8;
            // 문구는 10-31 사용자가 준 그대로, 하드코어 줄 말투만 합니다체로(11-24 사용자)
            lines.add("시작하면 모험 모드로 변경됩니다.");
            lines.add("스토리 모드에서는 지정된 행동 외에는 상호작용이 제한되며,");
            lines.add("현재 진행 중인 퀘스트가 취소되고, 기타 서버 내의 상호작용 아이템도 제한됩니다.");
            if (difficulty == 3 && !noDifficulty) {
                lines.add("하드코어에서는 쓰러지면 이 장을 처음부터 합니다.");
            }
            lines.add("스토리 모드로 전환하시겠습니까?");
            if (mode == StoryWindow.CONFIRM) {
                long seconds = Math.max(0, msLeft - (System.currentTimeMillis() - receivedAt)) / 1000;
                lines.add(seconds + "초 안에 정해 주세요");
            }
        }

        for (String text : lines) {
            int color = text.startsWith("하드코어") ? C_BAD : text.endsWith("?") ? C_TEXT : C_SUB;
            for (FormattedCharSequence part : font.split(Component.literal(text), width)) {
                g.text(font, part, x, y, color, false);
                y += 11;
            }
            y += 2;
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
                    summaryScroll = 0;
                    note = "";
                    return true;
                }
            }
            if (!(multi && myRoom < 0 && joining) && hasSummary()) {
                int[] t = toggleRect();
                if (inside(mx, my, t[0], t[1], t[2], t[3])) {
                    click();
                    summaryOpen = !summaryOpen;
                    summaryScroll = 0;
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
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (mode == StoryWindow.GATE && !confirming && summaryShown()) {
            int[] b = summaryBox();
            if (inside(mouseX, mouseY, b[0], b[1], b[2], b[3])) {
                summaryScroll = Math.max(0, Math.min(summaryMaxScroll(), summaryScroll - (int) Math.round(scrollY * (font.lineHeight + 2) * 2)));
                return true;
            }
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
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

    /** 줄거리를 펼친 것처럼. */
    void previewSummary() {
        summaryOpen = true;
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
