package kr.servermod.client;

import kr.servermod.name.Title;
import kr.servermod.name.TitleCatalog;
import kr.servermod.pvp.PvpManager;
import kr.servermod.pvp.PvpSkins;
import kr.servermod.pvp.PvpWindow;
import kr.servermod.pvp.TrophyBlock;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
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
 * <p>난투장은 방(10-14 사용자 — 방을 만들어 두고 사람이 들어오면 자동으로 시작, 만들 때 끝나면 스폰으로 / 시작 직전 자리로를
 * 고른다). 규칙은 서버가 정한다({@link PvpManager}) — 창은 보여 주고 누른 것만 보낸다. 들어가기 · 수락으로 대결장에 가면 서버가
 * 데려가고 창은 닫힌다. 모양 확인은 {@link DevPreview} 의 {@code pvp}, 진짜 접속은 {@code pvplive}.
 */
public final class PvpScreen extends Screen {

    private static final int W = 340;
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
    private int roomScroll;
    /** 받은 때 — 방 시작까지 남은 초를 여기서부터 센다. */
    private long receivedAt;

    /**
     * 난투 방 만들기 · 참가 창이 떠 있는지 · 고른 것(10-14 사용자: 스폰으로 / 시작 직전 자리로, 10-15 "참여하는 사람도 정해야 함").
     * {@code joining} 이 0 이 아니면 그 방 번호에 참가하는 창(돌아갈 곳만 고른다).
     */
    private boolean creating;
    private int joining;
    private String joiningOwner = "";
    private boolean createToSpawn = true;
    private int createSize = 4;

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
        receivedAt = System.currentTimeMillis();
        roomScroll = Math.min(roomScroll, Math.max(0, payload.rooms().size() - ROOM_ROWS));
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

    // ---- 난투장 탭 ----

    private static final int ROOM_ROWS = 3;
    private static final int ROOM_H = 17;

    private int ffaX() {
        return left + PAD + 100;
    }

    private int ffaW() {
        return W - PAD * 2 - 100;
    }

    private int roomY() {
        return bodyY() + 70;
    }

    /** 방 줄의 단추(참가 · 나가기). 안 보이는 줄이면 null. */
    private int[] roomButton(int row) {
        int shown = row - roomScroll;
        if (shown < 0 || shown >= ROOM_ROWS) {
            return null;
        }
        return new int[]{ffaX() + ffaW() - 44, roomY() + shown * ROOM_H + 2, 40, 12};
    }

    /** 방 만들기 · 방 나가기. */
    private int[] createButton() {
        return new int[]{ffaX(), bodyY() + 124, 100, 14};
    }

    private int[] createBox() {
        return new int[]{left + (W - 216) / 2, top + (H - 112) / 2, 216, 112};
    }

    /** 만들기 · 참가 창의 고르기 — kind 0 돌아갈 곳(0 스폰 · 1 시작 직전 자리), 1 인원(2 · 4 — 만들 때만). */
    private int[] createOption(int kind, int index) {
        int[] box = createBox();
        if (kind == 0) {
            return new int[]{box[0] + 48 + index * 80, box[1] + 26, 76, 13};
        }
        return new int[]{box[0] + 48 + index * 52, box[1] + 46, 48, 13};
    }

    private static final int[] SIZES = {2, 4};

    /** 만들기 · 참가 창 단추 — 0 만들기(참가) · 1 취소. */
    private int[] createConfirm(int index) {
        int[] box = createBox();
        return new int[]{box[0] + 10 + index * 102, box[1] + box[3] - 22, 94, 14};
    }

    private boolean inRoom() {
        for (PvpWindow.RoomEntry room : state.rooms()) {
            if (room.mine()) {
                return true;
            }
        }
        return false;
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

    // ---- 상점 탭 — 칭호 · 무기 겉모습 · 트로피(10-24) ----

    private static final int PAGE_TITLES = 0;
    private static final int PAGE_SKINS = 1;
    private static final int PAGE_TROPHIES = 2;
    private static final String[] PAGES = {"칭호", "무기 겉모습", "트로피"};
    private static final String[] PAGE_NOTES = {"상점 이름 꾸미기에서 달아요", "성능은 그대로예요", "부지에 놓는 장식이에요"};
    /** 고른 갈래 — 창을 다시 열어도 남는다. */
    private static int shopPage = PAGE_TITLES;

    private int[] pageButton(int index) {
        return new int[]{left + PAD + index * 66, bodyY(), 62, 13};
    }

    private static final int CARD_W = 78;
    private static final int CARD_H = 48;

    /** 겉모습 카드 — 열은 겉모습 순서, 줄은 검(위) · 활(아래). */
    private int[] skinCard(int index) {
        return new int[]{left + PAD + (index / 2) * (CARD_W + 4), bodyY() + 18 + (index % 2) * (CARD_H + 4), CARD_W, CARD_H};
    }

    /** 카드 단추 — 안 샀으면 구매 하나, 샀으면 0 입히기 · 1 결투. */
    private int[] skinButton(int index, int which) {
        int[] c = skinCard(index);
        int y = c[1] + c[3] - 16;
        if (!owned(index)) {
            return new int[]{c[0] + 4, y, c[2] - 8, 13};
        }
        return which == 0 ? new int[]{c[0] + 4, y, 36, 13} : new int[]{c[0] + 42, y, c[2] - 46, 13};
    }

    private int[] stripButton() {
        return new int[]{left + W - PAD - 64, bodyY() + 18 + 2 * (CARD_H + 4), 64, 13};
    }

    private static final int TROPHY_W = 106;

    private int[] trophyCard(int tier) {
        return new int[]{left + PAD + tier * (TROPHY_W + 4), bodyY() + 20, TROPHY_W, 84};
    }

    private int[] trophyButton(int tier) {
        int[] c = trophyCard(tier);
        return new int[]{c[0] + 8, c[1] + c[3] - 18, c[2] - 16, 14};
    }

    private boolean owned(int index) {
        return (state.skinsOwned() & (1 << index)) != 0;
    }

    private boolean kitOn(int index) {
        return (PvpSkins.bow(index) ? state.kitBow() : state.kitSword()) == index;
    }

    private boolean heldFits(int index) {
        return state.heldKind() == (PvpSkins.bow(index) ? 2 : 1);
    }

    private static ItemStack skinIcon(int index) {
        boolean bow = PvpSkins.bow(index);
        ItemStack stack = new ItemStack(bow ? Items.BOW : Items.DIAMOND_SWORD);
        stack.set(DataComponents.ITEM_MODEL, PvpSkins.skin(index).model(bow));
        return stack;
    }

    /** "눈송이가" · "불꽃이" — 받침이 있으면 이, 없으면 가. */
    private static String subject(String word) {
        char last = word.charAt(word.length() - 1);
        boolean batchim = last >= 0xAC00 && last <= 0xD7A3 && (last - 0xAC00) % 28 != 0;
        return word + (batchim ? "이" : "가");
    }

    /** 겉모습마다 효과 이름 — 툴팁. */
    private static String effectName(int index) {
        return switch (PvpSkins.skin(index)) {
            case FROST -> "눈송이";
            case CHERRY -> "벚꽃잎";
            case LAVA -> "불꽃";
            case BONE -> "뼈 부스러기";
        };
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

        if (creating || joining != 0) {
            drawCreate(g, mouseX, mouseY);
        } else {
            tooltips(g, mouseX, mouseY);
        }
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
        box(g, left + PAD, y, 92, 138, 3, C_CARD, C_CARD_EDGE);
        drawBig(g, new ItemStack(Items.IRON_SWORD), left + PAD + 30, y + 12);
        centered(g, font, "난투장", left + PAD + 46, y + 52, C_TEXT);
        boolean playing = !state.matchOwner().isEmpty();
        centered(g, font, playing ? "경기 중" : "비어 있음", left + PAD + 46, y + 66, playing ? C_OK : C_SUB);
        if (playing) {
            centered(g, font, state.ffaCount() + "명 남음", left + PAD + 46, y + 78, C_SUB);
        }
        centered(g, font, "K " + state.kills(), left + PAD + 46, y + 104, C_SUB);
        centered(g, font, "D " + state.deaths(), left + PAD + 46, y + 116, C_SUB);

        // 문구는 10-14 사용자가 고친 그대로
        int x = ffaX();
        g.text(font, "자유 난투", x, y + 2, C_TEXT, false);
        g.text(font, "내 장비 그대로 들어가요", x, y + 13, C_SUB, false);
        g.text(font, "쓰러져도 아이템 · 경험치를 안 잃어요", x, y + 24, C_GOOD, false);
        g.text(font, "쓰러뜨리면 PVP 코인 +" + PvpManager.FFA_KILL, x, y + 35, C_OK, false);
        g.text(font, "10분마다 코인 지급", x, y + 46, C_SUB, false);

        // 방 — 먼저 만든 방부터
        g.text(font, "방", x, y + 59, C_TEXT, false);
        g.text(font, "2명 이상 모이면 10초 뒤 시작", x + font.width("방") + 6, y + 59, C_SUB, false);

        List<PvpWindow.RoomEntry> rooms = state.rooms();
        if (rooms.isEmpty()) {
            centered(g, font, "아직 방이 없어요 — 방을 만들어 보세요", x + ffaW() / 2, roomY() + 20, C_SUB);
        }
        for (int row = roomScroll; row < Math.min(rooms.size(), roomScroll + ROOM_ROWS); row++) {

            PvpWindow.RoomEntry room = rooms.get(row);
            int ry = roomY() + (row - roomScroll) * ROOM_H;
            box(g, x, ry, ffaW(), ROOM_H - 1, 2, room.mine() ? 0xFFFFF4D6 : C_CARD, room.mine() ? 0xFFE0B860 : C_CARD_EDGE);
            g.text(font, fit(font, room.owner() + "의 방", 62), x + 4, ry + 4, C_TEXT, false);
            g.text(font, room.size() + "/" + room.capacity(), x + 72, ry + 4, C_TEXT, false);
            if (room.mine()) {
                // 내가 고른 돌아갈 곳(사람마다 다르다)
                g.text(font, room.toSpawn() ? "스폰" : "제자리", x + 96, ry + 4, C_SUB, false);
            }
            g.text(font, roomState(room), x + 132, ry + 4, room.state() == PvpWindow.RoomEntry.GATHERING ? C_SUB : C_OK, false);

            int[] b = roomButton(row);
            if (room.mine()) {
                drawPlain(g, b, "나가기", C_BAD, mouseX, mouseY);
            } else {
                boolean can = !state.inDuel() && !state.inMatch() && room.size() < room.capacity();
                drawButton(g, font, b[0], b[1], b[2], b[3], "참가", can ? BUTTON_ON : BUTTON_OFF,
                        inside(mouseX, mouseY, b[0], b[1], b[2], b[3]));
            }
        }
        if (rooms.size() > ROOM_ROWS) {
            String more = (roomScroll + 1) + "~" + Math.min(rooms.size(), roomScroll + ROOM_ROWS) + " / " + rooms.size();
            g.text(font, more, x + ffaW() - font.width(more), bodyY() + 127, C_SUB, false);
        }

        int[] c = createButton();
        boolean busy = state.inDuel() || state.inMatch();
        drawButton(g, font, c[0], c[1], c[2], c[3], inRoom() ? "방 나가기" : "방 만들기", busy ? BUTTON_OFF : BUTTON_ON,
                inside(mouseX, mouseY, c[0], c[1], c[2], c[3]));
    }

    /** 방 상태 — 모이는 중 · N초 뒤 시작 · 차례 기다림. */
    private String roomState(PvpWindow.RoomEntry room) {
        return switch (room.state()) {
            case PvpWindow.RoomEntry.COUNTDOWN -> {
                long left = Math.max(0, room.msLeft() - (System.currentTimeMillis() - receivedAt));
                yield Math.max(1, (left + 999) / 1000) + "초 뒤 시작";
            }
            case PvpWindow.RoomEntry.QUEUED -> "차례 기다림";
            default -> "모이는 중";
        };
    }

    /** 난투 방 만들기(돌아갈 곳 · 인원) · 참가(돌아갈 곳만). 문구는 10-15 사용자가 고친 그대로. */
    private void drawCreate(GuiGraphicsExtractor g, int mouseX, int mouseY) {

        g.fill(left + 1, top + 1, left + W - 1, top + H - 1, 0x80000000);
        int[] box = createBox();
        box(g, box[0], box[1], box[2], box[3], 3, C_PANEL, C_OUTLINE);
        boolean create = joining == 0;
        g.text(font, create ? "난투 방 만들기" : fit(font, joiningOwner + "의 방 참가", box[2] - 20), box[0] + 10, box[1] + 9,
                C_TEXT, false);

        g.text(font, "끝나면", box[0] + 10, box[1] + 29, C_SUB, false);
        String[] returns = {"스폰으로", "시작 직전 자리로"};
        for (int i = 0; i < 2; i++) {
            pill(g, createOption(0, i), returns[i], createToSpawn == (i == 0), mouseX, mouseY);
        }
        int line = box[1] + 50;
        if (create) {
            g.text(font, "인원", box[0] + 10, box[1] + 49, C_SUB, false);
            for (int i = 0; i < SIZES.length; i++) {
                pill(g, createOption(1, i), SIZES[i] + "명", createSize == SIZES[i], mouseX, mouseY);
            }
            line = box[1] + 66;
        }
        g.text(font, "2명 이상 모이면 10초 뒤 시작", box[0] + 10, line, C_SUB, false);
        g.text(font, createToSpawn ? "끝나면 스폰으로 돌아가요" : "끝나면 시작 직전 자리로 돌아가요", box[0] + 10, line + 12,
                C_GOOD, false);

        int[] ok = createConfirm(0);
        drawButton(g, font, ok[0], ok[1], ok[2], ok[3], create ? "만들기" : "참가", BUTTON_ON,
                inside(mouseX, mouseY, ok[0], ok[1], ok[2], ok[3]));
        drawPlain(g, createConfirm(1), "취소", C_TEXT, mouseX, mouseY);
    }

    private void pill(GuiGraphicsExtractor g, int[] b, String label, boolean on, int mouseX, int mouseY) {
        box(g, b[0], b[1], b[2], b[3], 2, on ? C_BUTTON : inside(mouseX, mouseY, b[0], b[1], b[2], b[3]) ? C_TAB_HOVER : C_TAB,
                on ? C_BUTTON_EDGE : C_CARD_EDGE);
        centered(g, font, label, b[0] + b[2] / 2, b[1] + 3, on ? C_WHITE : C_TEXT);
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

        for (int i = 0; i < PAGES.length; i++) {
            int[] b = pageButton(i);
            boolean current = shopPage == i;
            box(g, b[0], b[1], b[2], b[3], 2, current ? C_BUTTON : inside(mouseX, mouseY, b[0], b[1], b[2], b[3])
                    ? C_TAB_HOVER : C_TAB, current ? C_BUTTON_EDGE : C_CARD_EDGE);
            centered(g, font, PAGES[i], b[0] + b[2] / 2, b[1] + 3, current ? C_WHITE : C_TEXT);
        }
        int noteX = pageButton(PAGES.length - 1)[0] + 68;
        g.text(font, fit(font, PAGE_NOTES[shopPage], left + W - PAD - noteX), noteX, bodyY() + 3, C_SUB, false);

        switch (shopPage) {
            case PAGE_SKINS -> drawSkins(g, mouseX, mouseY);
            case PAGE_TROPHIES -> drawTrophies(g, mouseX, mouseY);
            default -> drawTitles(g, mouseX, mouseY);
        }
    }

    private void drawSkins(GuiGraphicsExtractor g, int mouseX, int mouseY) {

        for (int index = 0; index < PvpSkins.COUNT; index++) {

            int[] c = skinCard(index);
            boolean hover = inside(mouseX, mouseY, c[0], c[1], c[2], c[3]);
            box(g, c[0], c[1], c[2], c[3], 3, hover ? C_CARD_HOVER : C_CARD, kitOn(index) ? C_BUTTON : C_CARD_EDGE);
            g.item(skinIcon(index), c[0] + 4, c[1] + 4);
            g.text(font, PvpWindow.skinName(index), c[0] + 23, c[1] + 5, C_TEXT, false);

            boolean has = owned(index);
            boolean enough = state.coins() >= PvpSkins.PRICE;
            g.text(font, has ? "가짐" : PvpSkins.PRICE + " 코인", c[0] + 23, c[1] + 16, has ? C_GOOD : enough ? C_OK : C_BAD, false);

            int[] first = skinButton(index, 0);
            if (!has) {
                drawButton(g, font, first[0], first[1], first[2], first[3], "구매", enough ? BUTTON_ON : BUTTON_OFF,
                        inside(mouseX, mouseY, first[0], first[1], first[2], first[3]));
                continue;
            }
            drawButton(g, font, first[0], first[1], first[2], first[3], "입히기", heldFits(index) ? BUTTON_ON : BUTTON_OFF,
                    inside(mouseX, mouseY, first[0], first[1], first[2], first[3]));
            int[] second = skinButton(index, 1);
            drawButton(g, font, second[0], second[1], second[2], second[3], "결투", kitOn(index) ? BUTTON_USED : BUTTON_ON,
                    inside(mouseX, mouseY, second[0], second[1], second[2], second[3]));
        }

        // 손에 든 것 · 벗기기
        int[] strip = stripButton();
        String held = switch (state.heldKind()) {
            case 1 -> "검";
            case 2 -> "활";
            default -> "무기 없음";
        };
        if (state.heldKind() != 0) {
            held += state.heldSkin() >= 0 ? " — " + kr.servermod.cosmetic.WeaponSkin.values()[state.heldSkin()].displayName()
                    + " 겉모습" : " — 바닐라 모습";
        }
        g.text(font, fit(font, "손에 든 것: " + held, strip[0] - left - PAD - 8), left + PAD + 2, strip[1] + 3, C_SUB, false);
        drawButton(g, font, strip[0], strip[1], strip[2], strip[3], "벗기기", state.heldSkin() >= 0 ? BUTTON_ON : BUTTON_OFF,
                inside(mouseX, mouseY, strip[0], strip[1], strip[2], strip[3]));
    }

    private void drawTrophies(GuiGraphicsExtractor g, int mouseX, int mouseY) {

        TrophyBlock.Tier[] tiers = TrophyBlock.Tier.values();
        for (int tier = 0; tier < tiers.length; tier++) {
            int[] c = trophyCard(tier);
            boolean hover = inside(mouseX, mouseY, c[0], c[1], c[2], c[3]);
            box(g, c[0], c[1], c[2], c[3], 3, hover ? C_CARD_HOVER : C_CARD, C_CARD_EDGE);
            drawBig(g, new ItemStack(tiers[tier].item()), c[0] + (c[2] - 32) / 2, c[1] + 6);
            centered(g, font, tiers[tier].displayName(), c[0] + c[2] / 2, c[1] + 42, C_TEXT);
            boolean enough = state.coins() >= tiers[tier].price();
            centered(g, font, tiers[tier].price() + " 코인", c[0] + c[2] / 2, c[1] + 53, enough ? C_OK : C_BAD);
            int[] b = trophyButton(tier);
            drawButton(g, font, b[0], b[1], b[2], b[3], "구매", enough ? BUTTON_ON : BUTTON_OFF,
                    inside(mouseX, mouseY, b[0], b[1], b[2], b[3]));
        }
    }

    private void drawTitles(GuiGraphicsExtractor g, int mouseX, int mouseY) {

        int y = bodyY();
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
                                    gray("다이아 검 · 사슬 갑옷 · 활"), gray("끝나면 그대로 돌려받아요")), mouseX, mouseY);
                    return;
                }
            }
        }

        if (tab == TAB_FFA) {
            List<PvpWindow.RoomEntry> rooms = state.rooms();
            for (int row = roomScroll; row < Math.min(rooms.size(), roomScroll + ROOM_ROWS); row++) {
                PvpWindow.RoomEntry room = rooms.get(row);
                int ry = roomY() + (row - roomScroll) * ROOM_H;
                if (inside(mouseX, mouseY, ffaX(), ry, ffaW() - 48, ROOM_H - 1)) {
                    List<Component> lines = new ArrayList<>(List.of(Component.literal(room.owner() + "의 방")
                            .withStyle(ChatFormatting.YELLOW), gray(room.size() + "명 / " + room.capacity() + "명까지")));
                    if (room.mine()) {
                        lines.add(gray("끝나면 " + (room.toSpawn() ? "스폰으로" : "시작 직전 자리로") + " 돌아가요"));
                    }
                    g.setComponentTooltipForNextFrame(font, lines, mouseX, mouseY);
                    return;
                }
            }
            int[] c = createButton();
            if ((state.inDuel() || state.inMatch()) && inside(mouseX, mouseY, c[0], c[1], c[2], c[3])) {
                g.setTooltipForNextFrame(font, Component.literal(state.inDuel() ? "결투가 끝나면 할 수 있어요"
                        : "난투가 끝나면 할 수 있어요").withStyle(ChatFormatting.RED), mouseX, mouseY);
            }
        }

        if (tab == TAB_SHOP && shopPage == PAGE_SKINS) {
            for (int index = 0; index < PvpSkins.COUNT; index++) {
                int[] first = skinButton(index, 0);
                if (owned(index) && !heldFits(index) && inside(mouseX, mouseY, first[0], first[1], first[2], first[3])) {
                    g.setTooltipForNextFrame(font, Component.literal(PvpSkins.bow(index) ? "활을 손에 들고 눌러요"
                            : "검을 손에 들고 눌러요").withStyle(ChatFormatting.RED), mouseX, mouseY);
                    return;
                }
                int[] c = skinCard(index);
                if (inside(mouseX, mouseY, c[0], c[1], c[2], c[3])) {
                    boolean bow = PvpSkins.bow(index);
                    List<Component> lines = new ArrayList<>(List.of(
                            Component.literal(PvpWindow.skinName(index) + " 겉모습").withStyle(ChatFormatting.YELLOW),
                            gray(bow ? "활에 입혀요" : "검이면 다 입혀요(나무 ~ 네더라이트)"),
                            gray("성능은 그대로 · 남에게 줘도 겉모습이 따라가요"),
                            gray(bow ? "맞히면 " + subject(effectName(index)) + " 터지고 화살에 꼬리가 남아요"
                                    : "때리면 " + subject(effectName(index)) + " 터져요"),
                            gray("한 번 사면 몇 번이고 입혔다 벗겼다 해요")));
                    if (owned(index)) {
                        lines.add(gray(kitOn(index) ? "같은 장비 결투에 이 겉모습을 써요(다시 누르면 안 써요)"
                                : "[결투]를 누르면 같은 장비 결투에 이 겉모습을 써요"));
                    }
                    g.setComponentTooltipForNextFrame(font, lines, mouseX, mouseY);
                    return;
                }
            }
        }

        if (tab == TAB_SHOP && shopPage == PAGE_TROPHIES) {
            TrophyBlock.Tier[] tiers = TrophyBlock.Tier.values();
            for (int tier = 0; tier < tiers.length; tier++) {
                int[] c = trophyCard(tier);
                if (inside(mouseX, mouseY, c[0], c[1], c[2], c[3])) {
                    List<Component> lines = new ArrayList<>(List.of(Component.literal(tiers[tier].displayName())
                                    .withStyle(ChatFormatting.YELLOW), gray("부지에 놓는 장식이에요"), gray("놓는 사람을 보고 서요"),
                            gray("여러 개 살 수 있어요")));
                    if (state.coins() < tiers[tier].price()) {
                        lines.add(Component.literal("PVP 코인이 " + (tiers[tier].price() - state.coins()) + " 모자라요")
                                .withStyle(ChatFormatting.RED));
                    }
                    g.setComponentTooltipForNextFrame(font, lines, mouseX, mouseY);
                    return;
                }
            }
        }

        if (tab == TAB_SHOP && shopPage == PAGE_TITLES) {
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

        if (creating || joining != 0) {
            for (int i = 0; i < 2; i++) {
                int[] b = createOption(0, i);
                if (inside(mx, my, b[0], b[1], b[2], b[3])) {
                    createToSpawn = i == 0;
                    click();
                }
            }
            if (creating) {
                for (int i = 0; i < SIZES.length; i++) {
                    int[] b = createOption(1, i);
                    if (inside(mx, my, b[0], b[1], b[2], b[3])) {
                        createSize = SIZES[i];
                        click();
                    }
                }
            }
            int[] ok = createConfirm(0);
            int[] no = createConfirm(1);
            if (inside(mx, my, ok[0], ok[1], ok[2], ok[3])) {
                if (creating) {
                    send(new PvpWindow.Action(session, PvpWindow.Action.CREATE, "", createSize * 10 + (createToSpawn ? 1 : 0)));
                } else {
                    send(new PvpWindow.Action(session, PvpWindow.Action.JOIN, "", joining * 10 + (createToSpawn ? 1 : 0)));
                }
                creating = false;
                joining = 0;
                click();
            } else if (inside(mx, my, no[0], no[1], no[2], no[3])) {
                creating = false;
                joining = 0;
                click();
            }
            return true;
        }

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
                boolean busy = state.inDuel() || state.inMatch();
                int[] c = createButton();
                if (inside(mx, my, c[0], c[1], c[2], c[3]) && !busy) {
                    if (inRoom()) {
                        send(new PvpWindow.Action(session, PvpWindow.Action.LEAVE, "", 0));
                    } else {
                        creating = true;
                    }
                    click();
                    return true;
                }
                List<PvpWindow.RoomEntry> rooms = state.rooms();
                for (int row = roomScroll; row < Math.min(rooms.size(), roomScroll + ROOM_ROWS); row++) {
                    PvpWindow.RoomEntry room = rooms.get(row);
                    int[] b = roomButton(row);
                    if (inside(mx, my, b[0], b[1], b[2], b[3])) {
                        if (room.mine()) {
                            send(new PvpWindow.Action(session, PvpWindow.Action.LEAVE, "", 0));
                            click();
                        } else if (!busy && room.size() < room.capacity()) {
                            // 참가하는 사람도 끝나면 돌아갈 곳을 고른다(10-15)
                            joining = room.id();
                            joiningOwner = room.owner();
                            click();
                        }
                        return true;
                    }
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
                for (int i = 0; i < PAGES.length; i++) {
                    int[] b = pageButton(i);
                    if (inside(mx, my, b[0], b[1], b[2], b[3])) {
                        if (shopPage != i) {
                            shopPage = i;
                            click();
                        }
                        return true;
                    }
                }
                if (shopPage == PAGE_SKINS) {
                    for (int index = 0; index < PvpSkins.COUNT; index++) {
                        int[] first = skinButton(index, 0);
                        if (inside(mx, my, first[0], first[1], first[2], first[3])) {
                            if (!owned(index) && state.coins() >= PvpSkins.PRICE) {
                                send(new PvpWindow.Action(session, PvpWindow.Action.BUY_SKIN, "", index));
                                click();
                            } else if (owned(index) && heldFits(index)) {
                                send(new PvpWindow.Action(session, PvpWindow.Action.APPLY_SKIN, "", index));
                                click();
                            }
                            return true;
                        }
                        int[] second = skinButton(index, 1);
                        if (owned(index) && inside(mx, my, second[0], second[1], second[2], second[3])) {
                            send(new PvpWindow.Action(session, PvpWindow.Action.KIT_SKIN, "", index));
                            click();
                            return true;
                        }
                    }
                    int[] strip = stripButton();
                    if (inside(mx, my, strip[0], strip[1], strip[2], strip[3]) && state.heldSkin() >= 0) {
                        send(new PvpWindow.Action(session, PvpWindow.Action.STRIP_SKIN, "", 0));
                        click();
                        return true;
                    }
                } else if (shopPage == PAGE_TROPHIES) {
                    TrophyBlock.Tier[] tiers = TrophyBlock.Tier.values();
                    for (int tier = 0; tier < tiers.length; tier++) {
                        int[] b = trophyButton(tier);
                        if (inside(mx, my, b[0], b[1], b[2], b[3]) && state.coins() >= tiers[tier].price()) {
                            send(new PvpWindow.Action(session, PvpWindow.Action.BUY_TROPHY, "", tier));
                            click();
                            return true;
                        }
                    }
                } else {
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
        }

        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (tab == TAB_DUEL) {
            scroll = Math.max(0, Math.min(maxScroll(), scroll - (int) Math.signum(scrollY)));
        } else if (tab == TAB_FFA && !creating && joining == 0) {
            roomScroll = Math.max(0, Math.min(Math.max(0, state.rooms().size() - ROOM_ROWS),
                    roomScroll - (int) Math.signum(scrollY)));
        }
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        // 만들기 창이 떠 있으면 Esc 는 그 창만 닫는다
        if ((creating || joining != 0) && event.key() == 256) {
            creating = false;
            joining = 0;
            return true;
        }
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

    /** 방 만들기 · 방 나가기. */
    int[] previewCreate() {
        return middle(createButton());
    }

    /** 만들기 창 고르기(kind 0 돌아갈 곳 · 1 인원). */
    int[] previewCreateOption(int kind, int index) {
        return middle(createOption(kind, index));
    }

    /** 만들기 창 단추(0 만들기 · 1 취소). */
    int[] previewCreateConfirm(int index) {
        return middle(createConfirm(index));
    }

    /** 방 번호 {@code id} 줄의 단추(참가 · 나가기). 없으면 창 밖. */
    int[] previewRoom(int id) {
        List<PvpWindow.RoomEntry> rooms = state.rooms();
        for (int row = 0; row < rooms.size(); row++) {
            if (rooms.get(row).id() == id) {
                roomScroll = Math.max(0, Math.min(Math.max(0, rooms.size() - ROOM_ROWS), row));
                int[] b = roomButton(row);
                return b == null ? new int[]{0, 0} : middle(b);
            }
        }
        return new int[]{0, 0};
    }

    int[] previewMode(int index) {
        return middle(modeButton(index));
    }

    /** 상점 갈래(0 칭호 · 1 무기 겉모습 · 2 트로피). */
    int[] previewPage(int index) {
        return middle(pageButton(index));
    }

    int[] previewSkinCard(int index) {
        int[] c = skinCard(index);
        return new int[]{c[0] + 30, c[1] + 10};
    }

    int[] previewTrophyCard(int tier) {
        int[] c = trophyCard(tier);
        return new int[]{c[0] + c[2] / 2, c[1] + 20};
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
