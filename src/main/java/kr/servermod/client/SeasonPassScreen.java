package kr.servermod.client;

import kr.servermod.pass.PassReward;
import kr.servermod.pass.SeasonPass;
import kr.servermod.pass.SeasonPassActionPayload;
import kr.servermod.pass.SeasonPassWindowPayload;
import kr.servermod.pass.WinterCosmetic;
import kr.servermod.pass.WinterCosmetics;
import kr.servermod.quest.Difficulty;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.advancements.AdvancementType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;

import static kr.servermod.client.LeafUi.*;

/**
 * 시즌패스 창 — 단계 보상 받기와 겨울 꾸미기(10-11 사용자: "시즌패스 창 작업하자"). 인벤토리의 선물 상자 단추로 연다.
 *
 * <pre>
 *   [시즌패스  시즌 1 · 겨울                          ★ 1,240점 (유료 줄 잠김)]
 *   [12단계 ■■■■■■□□□□□□□□                                     40 / 100점]
 *   [다음 플레이 점수까지 23분                                점수 얻는 법 (?)]
 *   [(1~10단계) (11~20단계) (21~30단계) (31~40단계)                           ]
 *   [        1 ─ 2 ─ 3 ─ … ─ 10                                            ]   ← 닿은 단계는 초록, 다음 단계는 금색
 *   [무료  [ ] [잎] [ ] [병] …                                              ]   ← 받을 수 있는 칸은 노랑 + 깜박이는 테두리
 *   [유료  [발도장] [사탕] …                                                 ]   ← 유료 줄이 닫혀 있으면 자물쇠
 *   [다음 13단계 — 입장 연출 썰매 종소리                                       ]
 *   [(모두 받기 3개) (겨울 꾸미기)                                    (내 부지로)]   ← 11-13 부지는 여기서
 * </pre>
 *
 * <p>"겨울 꾸미기"는 같은 창의 다른 화면 — 종류마다 한 줄(오라 · 입장 연출 · 등 날개 · 손에 드는 것 · 머리 장식), 줄 이름
 * 아래 "끄기", 손에 드는 것·머리 장식은 눌러서 가방으로 꺼낸다. 발도장은 발자국 창에서 고른다. 1.7.0 겨울 옷(윗옷 · 바지 · 신발)은
 * 줄이 넘쳐서 아래 오른쪽 "옷" 단추로 넘기는 둘째 쪽에 있다.
 *
 * <p>값은 서버가 보낸다({@link SeasonPassWindowPayload}) — 보상 표·꾸미기 목록은 공용 코드에서 읽는다. 받을 수 없거나 안 가진
 * 칸은 눌러도 보내지 않고 말풍선으로 알려 준다(서버도 다시 본다). 모양 확인은 {@link DevPreview} 의 {@code pass},
 * 진짜 접속은 {@code passlive}.
 */
public final class SeasonPassScreen extends Screen {

    // =========================
    // 크기 (GUI 픽셀)
    // =========================

    private static final int W = 340;
    private static final int H = 212;
    private static final int HEADER = 24;
    private static final int PAD = 7;

    /** 한 쪽에 놓는 단계 수 — 40단계(1.7.0)를 네 쪽으로. */
    private static final int PER_PAGE = 10;
    private static final int PAGES = (SeasonPass.TIERS + PER_PAGE - 1) / PER_PAGE;
    /** 줄 이름("무료"·"유료") 칸. */
    private static final int LABEL_W = 26;
    private static final int COL_W = 30;
    private static final int CARD = 26;
    private static final int TAB_W = 62;
    private static final int TAB_H = 13;
    private static final int BAR_W = 196;

    /** 겨울 꾸미기 — 줄 이름 칸 · 칸 너비 · 줄 높이. */
    private static final int KIND_W = 62;
    private static final int COSMETIC_W = 62;
    private static final int ROW_H = 28;
    private static final int ROW_GAP = 3;

    /** 받을 수 있는 칸 바탕. */
    private static final int C_SELECT = 0xFFFFF4B0;
    private static final int C_GOLD = 0xFFE9BE45;
    private static final int C_GOLD_EDGE = 0xFFB8901A;
    private static final int C_GOLD_TEXT = 0xFF8A6410;
    private static final int C_PAID_STRIP = 0xFFF6EDCF;
    private static final int C_PAID_EDGE = 0xFFDCC27A;
    private static final int C_EMPTY_EDGE = 0xFFDCE6CC;

    /** 칸 하나의 지금 상태 — 서버 {@code SeasonPassManager.canClaim} 과 같은 차례로 본다. */
    private enum Slot { NONE, CLAIMABLE, CLAIMED, NOT_REACHED, NEED_PREMIUM, NOT_READY }

    private int session;
    private int points;
    private boolean premium;
    private int playLeft;
    private SeasonPassWindowPayload state;

    /** 보고 있는 쪽(0 = 1~10단계). */
    private int page;
    /** 겨울 꾸미기 화면인지. */
    private boolean cosmetics;
    /** 겨울 꾸미기의 쪽 — 0 = 오라 · 입장 · 날개 · 손 · 머리, 1 = 옷(윗옷 · 바지 · 신발, 1.7.0). 한 화면에 여덟 줄은 안 들어간다. */
    private int cosmeticPage;

    /** 옷 쪽에 놓는 종류. */
    private static final List<WinterCosmetics.Kind> CLOTHES = List.of(
            WinterCosmetics.Kind.TOP, WinterCosmetics.Kind.BOTTOM, WinterCosmetics.Kind.SHOES);
    private static final String[] COSMETIC_PAGES = {"꾸미기", "옷"};

    private int left;
    private int top;

    SeasonPassScreen(SeasonPassWindowPayload payload) {
        super(Component.literal("시즌패스"));
        apply(payload);
        page = firstPage();
    }

    /** 서버가 보낸 창 내용을 받는다 — 새 창을 열거나, 열려 있는 창을 바꾼다. */
    static void register() {
        ClientPlayNetworking.registerGlobalReceiver(SeasonPassWindowPayload.TYPE, (payload, context) -> {

            Minecraft minecraft = Minecraft.getInstance();

            if (minecraft.gui.screen() instanceof SeasonPassScreen open
                    && (payload.open() || open.session == payload.session())) {
                open.update(payload);
            } else if (payload.open()) {
                minecraft.gui.setScreen(new SeasonPassScreen(payload));
            }
        });
    }

    void update(SeasonPassWindowPayload payload) {
        apply(payload);
    }

    private void apply(SeasonPassWindowPayload payload) {
        session = payload.session();
        points = payload.points();
        premium = payload.premium();
        playLeft = payload.playLeft();
        state = payload;
    }

    @Override
    protected void init() {
        left = (width - W) / 2;
        top = (height - H) / 2;
    }

    // =========================
    // 상태
    // =========================

    private int tier() {
        return SeasonPass.tierOf(points);
    }

    private static PassReward reward(int tier, boolean paid) {
        return paid ? SeasonPass.paid(tier) : SeasonPass.free(tier);
    }

    private Slot slot(int tier, boolean paid) {

        PassReward reward = reward(tier, paid);

        if (reward == null) {
            return Slot.NONE;
        }
        if (state.claimed(tier, paid)) {
            return Slot.CLAIMED;
        }
        if (tier > tier()) {
            return Slot.NOT_REACHED;
        }
        if (paid && !premium) {
            return Slot.NEED_PREMIUM;
        }
        return reward.ready() ? Slot.CLAIMABLE : Slot.NOT_READY;
    }

    private int claimable(int fromTier, int toTier) {
        int count = 0;
        for (int tier = fromTier; tier <= toTier; tier++) {
            count += (slot(tier, false) == Slot.CLAIMABLE ? 1 : 0) + (slot(tier, true) == Slot.CLAIMABLE ? 1 : 0);
        }
        return count;
    }

    private int claimable() {
        return claimable(1, SeasonPass.TIERS);
    }

    /** 처음 보여 줄 쪽 — 받을 게 남은 가장 앞 쪽, 없으면 다음 단계가 있는 쪽(상자 창과 같다). */
    private int firstPage() {
        for (int p = 0; p < PAGES; p++) {
            if (claimable(p * PER_PAGE + 1, Math.min(SeasonPass.TIERS, (p + 1) * PER_PAGE)) > 0) {
                return p;
            }
        }
        return Math.min(PAGES - 1, tier() / PER_PAGE);
    }

    private int firstTier() {
        return page * PER_PAGE + 1;
    }

    // =========================
    // 자리 — 시즌패스 화면
    // =========================

    private int progressY() {
        return top + HEADER + 8;
    }

    private int infoY() {
        return top + HEADER + 22;
    }

    private int[] tab(int index) {
        return new int[]{left + PAD + index * (TAB_W + 4), top + 63, TAB_W, TAB_H};
    }

    private int badgeY() {
        return top + 86;
    }

    private int rowY(boolean paid) {
        return paid ? top + 135 : top + 103;
    }

    private int columnX(int column) {
        return left + PAD + LABEL_W + column * COL_W;
    }

    /** 보상 칸 {x, y, w, h}. 이 쪽에 없는 단계면 null. */
    private int[] card(int tier, boolean paid) {
        int column = tier - firstTier();
        if (column < 0 || column >= PER_PAGE || tier > SeasonPass.TIERS) {
            return null;
        }
        return new int[]{columnX(column) + (COL_W - CARD) / 2, rowY(paid), CARD, CARD};
    }

    private int nextY() {
        return top + 172;
    }

    private int[] claimAllButton() {
        return new int[]{left + PAD, top + H - PAD - 14, 96, 14};
    }

    private int[] cosmeticsButton() {
        return new int[]{left + PAD + 100, top + H - PAD - 14, 80, 14};
    }

    /**
     * 「내 부지로」(11-13 사용자 "부지 들어가는걸 시즌패스 창에 두자") — 아래 줄 오른쪽 끝. 유료 줄이 열린 사람만 켜진다.
     * 전에 그 자리에 있던 "유료 줄은 구매하면 열려요" 글은 단추 말풍선으로 옮겼다(위 머리줄에도 "유료 줄 잠김"이 있다).
     */
    private int[] plotButton() {
        return new int[]{left + W - PAD - 64, top + H - PAD - 14, 64, 14};
    }

    /** "점수 얻는 법 (?)" — 말풍선 자리. */
    private int[] howTo() {
        int w = font.width("점수 얻는 법") + 15;
        return new int[]{left + W - PAD - w, infoY() - 2, w, 12};
    }

    // =========================
    // 자리 — 겨울 꾸미기 화면
    // =========================

    private int kindY(int row) {
        return top + HEADER + 6 + row * (ROW_H + ROW_GAP);
    }

    private int[] cosmeticCard(int row, int index) {
        return new int[]{left + PAD + KIND_W + index * (COSMETIC_W + 3), kindY(row), COSMETIC_W, ROW_H};
    }

    /** 줄 이름 아래 "끄기". */
    private int[] offPill(int row) {
        return new int[]{left + PAD + 2, kindY(row) + 15, 34, 11};
    }

    private int[] kindLabel(int row) {
        return new int[]{left + PAD, kindY(row), KIND_W - 4, 13};
    }

    private int[] backButton() {
        return new int[]{left + PAD, top + H - PAD - 14, 80, 14};
    }

    /** 겨울 꾸미기 아래 오른쪽 "꾸미기" · "옷" 쪽 단추. */
    private int[] cosmeticPageButton(int index) {
        int w = 54;
        return new int[]{left + W - PAD - 2 * w - 4 + index * (w + 4), top + H - PAD - 14, w, 14};
    }

    private static int pageOf(WinterCosmetics.Kind kind) {
        return CLOTHES.contains(kind) ? 1 : 0;
    }

    /** 지금 쪽에 그리는 종류 — 줄 순서. */
    private List<WinterCosmetics.Kind> pageKinds() {
        List<WinterCosmetics.Kind> kinds = new ArrayList<>();
        for (WinterCosmetics.Kind kind : SeasonPassWindowPayload.kinds()) {
            if (pageOf(kind) == cosmeticPage) {
                kinds.add(kind);
            }
        }
        return kinds;
    }

    /** 머리 오른쪽 "?" — 겨울 꾸미기 안내. */
    private int[] infoBadge() {
        return new int[]{left + W - PAD - 12, top + 6, 12, 12};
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

        if (cosmetics) {
            drawCosmetics(g, mouseX, mouseY);
            cosmeticTooltips(g, mouseX, mouseY);
        } else {
            drawPass(g, mouseX, mouseY);
            passTooltips(g, mouseX, mouseY);
        }
    }

    private void drawPass(GuiGraphicsExtractor g, int mouseX, int mouseY) {

        // 머리 — 제목 · 점수 · 유료 줄
        g.text(font, "시즌패스", left + PAD + 2, top + 8, C_TEXT, false);
        g.text(font, "시즌 " + SeasonPass.SEASON + " · 겨울", left + PAD + 8 + font.width("시즌패스"), top + 8, C_SUB, false);

        String badge = premium ? "유료 줄 열림" : "유료 줄 잠김";
        int bw = font.width(badge) + 10;
        int bx = left + W - PAD - bw;
        box(g, bx, top + 5, bw, 13, 2, premium ? C_GOLD : C_BUTTON_OFF, premium ? C_GOLD_EDGE : C_BUTTON_OFF_EDGE);
        g.text(font, badge, bx + 5, top + 8, premium ? C_GOLD_TEXT : C_OFF_TEXT, false);

        String score = String.format("%,d점", points);
        int sx = bx - 6 - font.width(score);
        g.text(font, score, sx, top + 8, C_TEXT, false);
        g.item(new ItemStack(Items.NETHER_STAR), sx - 18, top + 4);

        drawProgress(g);
        drawTabs(g, mouseX, mouseY);
        drawTrack(g, mouseX, mouseY);
        drawNext(g);

        int claimable = claimable();
        int[] a = claimAllButton();
        drawButton(g, font, a[0], a[1], a[2], a[3], claimable > 0 ? "모두 받기 (" + claimable + "개)" : "받을 보상 없음",
                claimable > 0 ? BUTTON_ON : BUTTON_OFF, inside(mouseX, mouseY, a[0], a[1], a[2], a[3]));
        int[] c = cosmeticsButton();
        drawButton(g, font, c[0], c[1], c[2], c[3], "겨울 꾸미기", BUTTON_ON, inside(mouseX, mouseY, c[0], c[1], c[2], c[3]));

        int[] p = plotButton();
        drawButton(g, font, p[0], p[1], p[2], p[3], "내 부지로", premium ? BUTTON_ON : BUTTON_OFF,
                premium && inside(mouseX, mouseY, p[0], p[1], p[2], p[3]));
    }

    /** 지금 단계 · 다음 단계까지 막대 · 플레이 점수 · "점수 얻는 법". */
    private void drawProgress(GuiGraphicsExtractor g) {

        int y = progressY();
        int tier = tier();
        boolean done = tier >= SeasonPass.TIERS;
        int into = done ? SeasonPass.POINTS_PER_TIER : points - tier * SeasonPass.POINTS_PER_TIER;

        g.text(font, tier + "단계", left + PAD + 2, y, C_TEXT, false);

        int bx = left + PAD + 46;
        round(g, bx, y, BAR_W, 8, 2, C_TRACK);
        int fill = (BAR_W - 2) * into / SeasonPass.POINTS_PER_TIER;
        if (fill > 0) {
            round(g, bx + 1, y + 1, fill, 6, 1, done ? C_GOLD : C_BUTTON);
        }

        String count = done ? "완주!" : into + " / " + SeasonPass.POINTS_PER_TIER + "점";
        g.text(font, count, left + W - PAD - font.width(count), y, done ? C_GOLD_TEXT : C_TEXT, false);

        // 1분이 안 남았어도 "0분" 대신 1분으로(상자 창과 같다). 다 채우면 더 쌓이지 않으니 안 보인다
        if (!done) {
            g.text(font, "다음 플레이 점수까지 " + Math.max(1, (playLeft + 59) / 60) + "분", left + PAD + 2, infoY(),
                    C_SUB, false);
        }

        int[] h = howTo();
        g.text(font, "점수 얻는 법", h[0], infoY(), C_SUB, false);
        int qx = h[0] + h[2] - 11;
        round(g, qx, infoY() - 2, 11, 11, 2, C_TAB);
        g.text(font, "?", qx + 3, infoY(), C_TEXT, false);
    }

    /** 1~10 · 11~20 · 21~30 · 31~40 — 받을 게 남은 쪽엔 금색 점. */
    private void drawTabs(GuiGraphicsExtractor g, int mouseX, int mouseY) {

        for (int i = 0; i < PAGES; i++) {

            int[] t = tab(i);
            int from = i * PER_PAGE + 1;
            int to = Math.min(SeasonPass.TIERS, (i + 1) * PER_PAGE);
            boolean current = i == page;
            boolean hover = inside(mouseX, mouseY, t[0], t[1], t[2], t[3]);

            box(g, t[0], t[1], t[2], t[3], 2, current ? C_BUTTON : hover ? C_TAB_HOVER : C_TAB,
                    current ? C_BUTTON_EDGE : C_CARD_EDGE);
            centered(g, font, from + "~" + to + "단계", t[0] + t[2] / 2, t[1] + 3, current ? C_WHITE : C_TEXT);

            if (claimable(from, to) > 0) {
                round(g, t[0] + t[2] - 6, t[1] + 2, 4, 4, 1, C_GOLD);
            }
        }
    }

    /** 단계 번호 줄과 무료·유료 두 줄. */
    private void drawTrack(GuiGraphicsExtractor g, int mouseX, int mouseY) {

        int reached = tier();
        int first = firstTier();
        int last = Math.min(SeasonPass.TIERS, first + PER_PAGE - 1);

        // 줄 바탕 — 유료 줄은 금빛
        int stripX = left + PAD;
        int stripW = W - PAD * 2;
        box(g, stripX, rowY(false) - 2, stripW, CARD + 4, 2, C_PANEL_LIGHT, C_CARD_EDGE);
        box(g, stripX, rowY(true) - 2, stripW, CARD + 4, 2, C_PAID_STRIP, C_PAID_EDGE);
        centered(g, font, "무료", stripX + LABEL_W / 2 + 1, rowY(false) + 9, C_SUB);
        centered(g, font, "유료", stripX + LABEL_W / 2 + 1, rowY(true) + 9, C_GOLD_TEXT);

        // 단계 번호 — 이어진 선 위에
        int lineY = badgeY() + 5;
        for (int tier = first; tier < last; tier++) {
            int x0 = columnX(tier - first) + COL_W / 2;
            g.fill(x0, lineY, x0 + COL_W, lineY + 2, tier + 1 <= reached ? C_BUTTON : C_TRACK);
        }
        for (int tier = first; tier <= last; tier++) {
            int cx = columnX(tier - first) + COL_W / 2;
            boolean got = tier <= reached;
            boolean next = tier == reached + 1;
            box(g, cx - 9, badgeY(), 18, 11, 2, got ? C_BUTTON : next ? C_GOLD : C_PANEL_LIGHT,
                    got ? C_BUTTON_EDGE : next ? C_GOLD_EDGE : C_CARD_EDGE);
            centered(g, font, String.valueOf(tier), cx + 1, badgeY() + 2, got ? C_WHITE : next ? C_GOLD_TEXT : C_SUB);
        }

        // 받을 수 있는 칸 테두리는 깜박인다 — 상자 창의 반짝임 대신
        boolean blink = System.currentTimeMillis() / 400 % 2 == 0;

        for (int tier = first; tier <= last; tier++) {
            for (boolean paid : new boolean[]{false, true}) {
                int[] c = card(tier, paid);
                drawRewardCard(g, c, tier, paid, inside(mouseX, mouseY, c[0], c[1], c[2], c[3]), blink);
            }
        }
    }

    private void drawRewardCard(GuiGraphicsExtractor g, int[] c, int tier, boolean paid, boolean hover, boolean blink) {

        Slot slot = slot(tier, paid);

        if (slot == Slot.NONE) {
            box(g, c[0], c[1], c[2], c[3], 2, paid ? C_PAID_STRIP : C_PANEL_LIGHT, C_EMPTY_EDGE);
            return;
        }

        boolean claimable = slot == Slot.CLAIMABLE;
        int fill = claimable ? C_SELECT : hover ? C_CARD_HOVER : C_CARD;
        int edge = claimable ? (blink ? C_GOLD_EDGE : C_GOLD) : paid ? C_PAID_EDGE : C_CARD_EDGE;
        box(g, c[0], c[1], c[2], c[3], 2, fill, edge);
        if (claimable) {
            // 테두리 두 겹 — 확실히 보이게
            g.fill(c[0] + 1, c[1] + 1, c[0] + c[2] - 1, c[1] + 2, blink ? C_GOLD : C_GOLD_EDGE);
            g.fill(c[0] + 1, c[1] + c[3] - 2, c[0] + c[2] - 1, c[1] + c[3] - 1, blink ? C_GOLD : C_GOLD_EDGE);
        }

        // 발도장은 아이템 대신 바닥에 찍히는 그 발자국 그림
        if (reward(tier, paid) instanceof PassReward.Effect effect && effect.kind() == WinterCosmetics.Kind.FOOTSTEP) {
            g.blitSprite(RenderPipelines.GUI_TEXTURED, FootstepScreen.footprintSprite(effect.id()),
                    c[0] + (c[2] - 16) / 2, c[1] + (c[3] - 16) / 2, 16, 16);
        } else {
            g.item(new ItemStack(reward(tier, paid).icon()), c[0] + (c[2] - 16) / 2, c[1] + (c[3] - 16) / 2);
        }

        if (slot != Slot.CLAIMABLE) {
            g.fill(c[0] + 1, c[1] + 1, c[0] + c[2] - 1, c[1] + c[3] - 1, C_FADE);
        }

        if (slot == Slot.CLAIMED) {
            g.text(font, "✔", c[0] + c[2] - 8, c[1] + c[3] - 9, C_GOOD, false);
        } else if (slot == Slot.NEED_PREMIUM) {
            drawLock(g, c[0] + c[2] - 9, c[1] + c[3] - 10);
        }
    }

    /** 작은 자물쇠(7×8) — 유료 줄이 닫혀 있을 때. */
    private static void drawLock(GuiGraphicsExtractor g, int x, int y) {
        g.fill(x + 1, y, x + 6, y + 1, C_SUB);
        g.fill(x + 1, y, x + 2, y + 4, C_SUB);
        g.fill(x + 5, y, x + 6, y + 4, C_SUB);
        g.fill(x, y + 3, x + 7, y + 8, C_GOLD_EDGE);
        g.fill(x + 3, y + 5, x + 4, y + 7, C_GOLD_TEXT);
    }

    /** 다음 단계에서 받는 것 — 창 바탕이 밝아서 채팅 색 대신 글자색 하나로. */
    private void drawNext(GuiGraphicsExtractor g) {

        int next = tier() + 1;
        int x = left + PAD + 2;

        if (next > SeasonPass.TIERS) {
            g.text(font, "모든 단계를 달성했습니다!", x, nextY(), C_GOOD, false);
            return;
        }

        List<String> labels = new ArrayList<>();
        for (boolean paid : new boolean[]{false, true}) {
            PassReward reward = reward(next, paid);
            if (reward != null) {
                labels.add((paid ? "유료: " : "무료: ") + reward.label().getString());
            }
        }

        String head = "다음 " + next + "단계 — ";
        g.text(font, head, x, nextY(), C_SUB, false);
        g.text(font, fit(font, String.join(" · ", labels), W - PAD * 2 - 4 - font.width(head)),
                x + font.width(head), nextY(), C_TEXT, false);
    }

    private void drawCosmetics(GuiGraphicsExtractor g, int mouseX, int mouseY) {

        g.text(font, "겨울 꾸미기", left + PAD + 2, top + 8, C_TEXT, false);
        g.text(font, "시즌패스 유료 줄 보상", left + PAD + 8 + font.width("겨울 꾸미기"), top + 8, C_SUB, false);
        int[] i = infoBadge();
        round(g, i[0], i[1], i[2], i[3], 2, inside(mouseX, mouseY, i[0], i[1], i[2], i[3]) ? C_TAB_HOVER : C_TAB);
        g.text(font, "?", i[0] + 4, i[1] + 2, C_TEXT, false);

        List<WinterCosmetics.Kind> kinds = pageKinds();

        for (int row = 0; row < kinds.size(); row++) {

            WinterCosmetics.Kind kind = kinds.get(row);
            int y = kindY(row);
            int chosen = state.chosen(kind);

            g.text(font, fit(font, kind.displayName(), KIND_W - 4), left + PAD + 2, y + 4, C_TEXT, false);

            if (!kind.isItem()) {
                int[] p = offPill(row);
                if (chosen >= 0) {
                    boolean hover = inside(mouseX, mouseY, p[0], p[1], p[2], p[3]);
                    box(g, p[0], p[1], p[2], p[3], 2, hover ? C_TAB_HOVER : C_TAB, C_CARD_EDGE);
                    centered(g, font, "끄기", p[0] + p[2] / 2, p[1] + 2, C_TEXT);
                } else {
                    centered(g, font, "꺼짐", p[0] + p[2] / 2, p[1] + 2, C_SUB);
                }
            }

            List<WinterCosmetic> all = kind.all();
            for (int index = 0; index < all.size(); index++) {
                int[] c = cosmeticCard(row, index);
                drawCosmeticCard(g, c, kind, index, all.get(index), chosen == index,
                        inside(mouseX, mouseY, c[0], c[1], c[2], c[3]));
            }
        }

        int[] b = backButton();
        drawButton(g, font, b[0], b[1], b[2], b[3], "시즌패스로", BUTTON_ON, inside(mouseX, mouseY, b[0], b[1], b[2], b[3]));

        for (int pageIndex = 0; pageIndex < COSMETIC_PAGES.length; pageIndex++) {
            int[] t = cosmeticPageButton(pageIndex);
            boolean current = pageIndex == cosmeticPage;
            boolean hover = inside(mouseX, mouseY, t[0], t[1], t[2], t[3]);
            box(g, t[0], t[1], t[2], t[3], 2, current ? C_BUTTON : hover ? C_TAB_HOVER : C_TAB,
                    current ? C_BUTTON_EDGE : C_CARD_EDGE);
            centered(g, font, COSMETIC_PAGES[pageIndex], t[0] + t[2] / 2, t[1] + 3, current ? C_WHITE : C_TEXT);
        }
    }

    /** 꾸미기 한 칸 — 아이콘 · 이름. 켠 것은 노란 바탕, 안 가진 것은 흐리게 "N단계 (유료)", 가방에 있는 것은 ✔. */
    private void drawCosmeticCard(GuiGraphicsExtractor g, int[] c, WinterCosmetics.Kind kind, int index,
                                  WinterCosmetic cosmetic, boolean chosen, boolean hover) {

        boolean owned = state.owns(kind, index);
        int fill = chosen ? C_SELECT : hover && owned ? C_CARD_HOVER : C_CARD;
        box(g, c[0], c[1], c[2], c[3], 2, fill, chosen ? C_OUTLINE : C_CARD_EDGE);
        g.item(new ItemStack(cosmetic.icon()), c[0] + (c[2] - 16) / 2, c[1] + 2);

        if (!owned) {
            g.fill(c[0] + 1, c[1] + 1, c[0] + c[2] - 1, c[1] + 18, C_FADE);
        } else if (kind.isItem() && state.inBag(kind, index)) {
            g.text(font, "✔", c[0] + c[2] - 9, c[1] + 3, C_GOOD, false);
        }

        String label = owned ? cosmetic.displayName() : SeasonPass.tierOf(kind, cosmetic) + "단계 (유료)";
        centered(g, font, fit(font, label, c[2] - 4), c[0] + c[2] / 2, c[1] + 19, owned ? C_TEXT : C_SUB);
    }

    // =========================
    // 말풍선
    // =========================

    private void passTooltips(GuiGraphicsExtractor g, int mouseX, int mouseY) {

        int first = firstTier();
        int last = Math.min(SeasonPass.TIERS, first + PER_PAGE - 1);

        for (int tier = first; tier <= last; tier++) {
            for (boolean paid : new boolean[]{false, true}) {
                int[] c = card(tier, paid);
                PassReward reward = reward(tier, paid);
                if (reward != null && inside(mouseX, mouseY, c[0], c[1], c[2], c[3])) {
                    g.setComponentTooltipForNextFrame(font, List.of(reward.label(),
                            gray((paid ? "유료" : "무료") + " 줄 · " + tier + "단계"), stateLine(tier, paid)), mouseX, mouseY);
                    return;
                }
            }

            int cx = columnX(tier - first) + COL_W / 2;
            if (inside(mouseX, mouseY, cx - 9, badgeY(), 18, 11)) {
                g.setTooltipForNextFrame(font, Component.literal(tier + "단계 · "
                        + tier * SeasonPass.POINTS_PER_TIER + "점에서 열립니다"), mouseX, mouseY);
                return;
            }
        }

        int[] h = howTo();
        if (inside(mouseX, mouseY, h[0], h[1], h[2], h[3])) {
            g.setComponentTooltipForNextFrame(font, List.of(
                    Component.literal("점수 얻는 법").withStyle(ChatFormatting.GOLD),
                    gray("출석(하루 첫 접속) +" + SeasonPass.ATTENDANCE_POINTS),
                    gray("퀘스트 쉬움 +" + SeasonPass.questPoints(Difficulty.EASY) + " · 보통 +"
                            + SeasonPass.questPoints(Difficulty.NORMAL) + " · 어려움 +"
                            + SeasonPass.questPoints(Difficulty.HARD)),
                    gray("오늘 퀘스트 셋 다 끝내면 +" + SeasonPass.FULL_DAY_POINTS + " 더"),
                    gray("플레이 1시간마다 +" + SeasonPass.PLAY_POINTS + " (가만히 "
                            + SeasonPass.IDLE_SECONDS / 60 + "분이 지나면 멈춥니다)"),
                    gray("발전 과제 일반 +" + SeasonPass.advancementPoints(AdvancementType.TASK) + " · 목표 +"
                            + SeasonPass.advancementPoints(AdvancementType.GOAL) + " · 도전 +"
                            + SeasonPass.advancementPoints(AdvancementType.CHALLENGE)),
                    gray("선장 배 승선 +" + SeasonPass.VOYAGE_POINTS),
                    gray("설산 원정 한 장 끝 +" + SeasonPass.CHAPTER_POINTS),
                    gray("대결장 결투 승리 +" + SeasonPass.DUEL_POINTS + " (PVP 코인을 받는 판)"),
                    gray("떠돌이 상인의 부탁 +" + SeasonPass.EVENT_POINTS)), mouseX, mouseY);
            return;
        }

        int bx = left + PAD + 46;
        if (inside(mouseX, mouseY, bx, progressY() - 1, BAR_W, 10)) {
            int tier = tier();
            g.setTooltipForNextFrame(font, Component.literal(tier >= SeasonPass.TIERS ? "모든 단계를 달성했습니다"
                    : "다음 단계까지 " + ((tier + 1) * SeasonPass.POINTS_PER_TIER - points) + "점"), mouseX, mouseY);
            return;
        }

        int[] p = plotButton();
        if (inside(mouseX, mouseY, p[0], p[1], p[2], p[3])) {
            g.setComponentTooltipForNextFrame(font, premium
                    ? List.of(Component.literal("내 부지").withStyle(ChatFormatting.AQUA),
                    gray("누르고 3초 동안 가만히 있으면 내 부지(100 × 100)로 갑니다"),
                    gray("나올 땐 부지 북서쪽 모서리의 「부지 나가기」 주민"))
                    : List.of(Component.literal("내 부지").withStyle(ChatFormatting.AQUA),
                    gray("유료 줄은 구매하면 열립니다 — 구매하면 나만의 건축 부지가 생깁니다")), mouseX, mouseY);
            return;
        }

        int[] c = cosmeticsButton();
        if (inside(mouseX, mouseY, c[0], c[1], c[2], c[3])) {
            g.setComponentTooltipForNextFrame(font, List.of(Component.literal("겨울 꾸미기").withStyle(ChatFormatting.AQUA),
                    gray("유료 줄에서 받은 오라 · 입장 연출 · 겉날개 스킨을 켜고 끄거나"),
                    gray("손에 드는 것 · 머리 장식 · 옷을 다시 꺼냅니다 (발도장은 발자국 창에서)")), mouseX, mouseY);
        }
    }

    private Component stateLine(int tier, boolean paid) {
        return switch (slot(tier, paid)) {
            case CLAIMABLE -> Component.literal("클릭해서 받기").withStyle(ChatFormatting.GREEN);
            case CLAIMED -> gray("✔ 받음");
            case NOT_REACHED -> gray(tier + "단계에 닿으면 받을 수 있습니다");
            case NEED_PREMIUM -> Component.literal("유료 줄 — 구매하면 열립니다").withStyle(ChatFormatting.RED);
            case NOT_READY -> Component.literal("다음 패치에서 받을 수 있습니다").withStyle(ChatFormatting.LIGHT_PURPLE);
            case NONE -> Component.empty();
        };
    }

    private void cosmeticTooltips(GuiGraphicsExtractor g, int mouseX, int mouseY) {

        int[] i = infoBadge();
        if (inside(mouseX, mouseY, i[0], i[1], i[2], i[3])) {
            g.setComponentTooltipForNextFrame(font, List.of(
                    Component.literal("겨울 꾸미기").withStyle(ChatFormatting.AQUA),
                    gray("시즌패스 유료 줄에서만 얻는 것입니다"),
                    gray("종류마다 하나씩 켤 수 있습니다"),
                    gray("손에 드는 것 · 머리 장식 · 옷은 눌러서 가방으로 꺼냅니다"),
                    gray("옷은 장식품 칸에 넣으면 갑옷 대신 보입니다"),
                    gray("발도장은 발자국 창의 \"시즌패스\" 줄에서 고릅니다"),
                    gray("투명 상태 · 관전 중에는 보이지 않습니다")), mouseX, mouseY);
            return;
        }

        List<WinterCosmetics.Kind> kinds = pageKinds();

        for (int row = 0; row < kinds.size(); row++) {

            WinterCosmetics.Kind kind = kinds.get(row);

            int[] l = kindLabel(row);
            if (inside(mouseX, mouseY, l[0], l[1], l[2], l[3])) {
                g.setComponentTooltipForNextFrame(font, List.of(Component.literal(kind.displayName()),
                        gray(describe(kind))), mouseX, mouseY);
                return;
            }

            int[] p = offPill(row);
            if (!kind.isItem() && state.chosen(kind) >= 0 && inside(mouseX, mouseY, p[0], p[1], p[2], p[3])) {
                g.setTooltipForNextFrame(font, Component.literal("클릭 - 끄기"), mouseX, mouseY);
                return;
            }

            List<WinterCosmetic> all = kind.all();
            for (int index = 0; index < all.size(); index++) {
                int[] c = cosmeticCard(row, index);
                if (inside(mouseX, mouseY, c[0], c[1], c[2], c[3])) {
                    WinterCosmetic cosmetic = all.get(index);
                    Component line = !state.owns(kind, index)
                            ? Component.literal("시즌패스 " + SeasonPass.tierOf(kind, cosmetic) + "단계 (유료)")
                            .withStyle(ChatFormatting.GOLD)
                            : kind.isItem() ? (state.inBag(kind, index)
                            ? Component.literal("가방에 있습니다").withStyle(ChatFormatting.GREEN)
                            : gray("클릭 - 가방으로 꺼내기"))
                            : state.chosen(kind) == index ? Component.literal("사용 중").withStyle(ChatFormatting.GREEN)
                            : gray("클릭 - 켜기");
                    g.setComponentTooltipForNextFrame(font, List.of(
                            Component.literal(cosmetic.displayName()).withStyle(ChatFormatting.AQUA), line), mouseX, mouseY);
                    return;
                }
            }
        }
    }

    private static String describe(WinterCosmetics.Kind kind) {
        return switch (kind) {
            case FOOTSTEP -> "발자국 창의 \"시즌패스\" 줄에서 고릅니다";
            case AURA -> "늘 몸 주위에 떠 있습니다";
            case ENTRANCE -> "접속하면 모두에게 전용 문구가 뜹니다";
            case WINGS -> "겉날개를 입으면 겉날개가 이 모습으로 바뀝니다";
            case HELD -> "받은 사람 전용 아이템 · 잃어버려도 여기서 다시 꺼냅니다";
            case HEAD -> "머리 칸에 쓰는 받은 사람 전용 아이템 · 잃어버려도 여기서 다시 꺼냅니다";
            case TOP -> "장식품 칸 몸통에 넣는 받은 사람 전용 옷 · 잃어버려도 여기서 다시 꺼냅니다";
            case BOTTOM -> "장식품 칸 다리에 넣는 받은 사람 전용 옷 · 잃어버려도 여기서 다시 꺼냅니다";
            case SHOES -> "장식품 칸 발에 넣는 받은 사람 전용 신발 · 잃어버려도 여기서 다시 꺼냅니다";
        };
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

        if (cosmetics ? clickCosmetics(mx, my) : clickPass(mx, my)) {
            return true;
        }

        return super.mouseClicked(event, doubleClick);
    }

    private boolean clickPass(double mx, double my) {

        for (int i = 0; i < PAGES; i++) {
            int[] t = tab(i);
            if (inside(mx, my, t[0], t[1], t[2], t[3])) {
                if (page != i) {
                    page = i;
                    click();
                }
                return true;
            }
        }

        int first = firstTier();
        int last = Math.min(SeasonPass.TIERS, first + PER_PAGE - 1);
        for (int tier = first; tier <= last; tier++) {
            for (boolean paid : new boolean[]{false, true}) {
                int[] c = card(tier, paid);
                if (inside(mx, my, c[0], c[1], c[2], c[3])) {
                    if (slot(tier, paid) == Slot.CLAIMABLE) {
                        send(SeasonPassActionPayload.of(session, SeasonPassActionPayload.CLAIM, tier, paid ? 1 : 0));
                        click();
                    }
                    return true;
                }
            }
        }

        int[] a = claimAllButton();
        if (inside(mx, my, a[0], a[1], a[2], a[3])) {
            if (claimable() > 0) {
                send(SeasonPassActionPayload.of(session, SeasonPassActionPayload.CLAIM_ALL, 0, 0));
                click();
            }
            return true;
        }

        int[] c = cosmeticsButton();
        if (inside(mx, my, c[0], c[1], c[2], c[3])) {
            cosmetics = true;
            click();
            return true;
        }

        // 내 부지로 — 보내고 창을 닫는다(3초 기다리는 동안 채팅 안내가 보이게)
        int[] p = plotButton();
        if (inside(mx, my, p[0], p[1], p[2], p[3])) {
            if (premium) {
                send(SeasonPassActionPayload.of(session, SeasonPassActionPayload.PLOT, 0, 0));
                click();
                onClose();
            }
            return true;
        }

        return false;
    }

    private boolean clickCosmetics(double mx, double my) {

        int[] b = backButton();
        if (inside(mx, my, b[0], b[1], b[2], b[3])) {
            cosmetics = false;
            click();
            return true;
        }

        for (int i = 0; i < COSMETIC_PAGES.length; i++) {
            int[] t = cosmeticPageButton(i);
            if (inside(mx, my, t[0], t[1], t[2], t[3])) {
                if (cosmeticPage != i) {
                    cosmeticPage = i;
                    click();
                }
                return true;
            }
        }

        List<WinterCosmetics.Kind> kinds = pageKinds();

        for (int row = 0; row < kinds.size(); row++) {

            WinterCosmetics.Kind kind = kinds.get(row);

            int[] p = offPill(row);
            if (!kind.isItem() && inside(mx, my, p[0], p[1], p[2], p[3])) {
                if (state.chosen(kind) >= 0) {
                    send(SeasonPassActionPayload.of(session, SeasonPassActionPayload.OFF, kind.ordinal(), 0));
                    click();
                }
                return true;
            }

            for (int index = 0; index < kind.all().size(); index++) {
                int[] c = cosmeticCard(row, index);
                if (inside(mx, my, c[0], c[1], c[2], c[3])) {
                    boolean useful = state.owns(kind, index)
                            && (kind.isItem() ? !state.inBag(kind, index) : state.chosen(kind) != index);
                    if (useful) {
                        send(SeasonPassActionPayload.of(session, SeasonPassActionPayload.PRESS, kind.ordinal(), index));
                        click();
                    }
                    return true;
                }
            }
        }

        return false;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (!cosmetics && scrollY != 0) {
            page = Math.max(0, Math.min(PAGES - 1, page - (int) Math.signum(scrollY)));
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
    public boolean isPauseScreen() {
        return false;
    }

    /** 닫히거나 다른 창으로 바뀌면 서버에 알린다 — 서버는 그 뒤로 이 창의 누름을 안 받는다. */
    @Override
    public void removed() {
        send(SeasonPassActionPayload.close(session));
        super.removed();
    }

    // =========================
    // 미리보기({@link DevPreview})
    // =========================

    private static int[] middle(int[] r) {
        return new int[]{r[0] + r[2] / 2, r[1] + r[3] / 2};
    }

    /** 그 단계가 있는 쪽으로 넘긴 뒤 칸 가운데. */
    int[] previewCard(int tier, boolean paid) {
        page = (tier - 1) / PER_PAGE;
        return middle(card(tier, paid));
    }

    int[] previewTab(int index) {
        return middle(tab(index));
    }

    int[] previewClaimAll() {
        return middle(claimAllButton());
    }

    int[] previewPlotButton() {
        int[] b = plotButton();
        return new int[]{b[0] + b[2] / 2, b[1] + b[3] / 2};
    }

    int[] previewCosmeticsButton() {
        return middle(cosmeticsButton());
    }

    int[] previewHowTo() {
        return middle(howTo());
    }

    int[] previewCosmetic(WinterCosmetics.Kind kind, int index) {
        cosmeticPage = pageOf(kind);
        return middle(cosmeticCard(pageKinds().indexOf(kind), index));
    }

    int[] previewCosmeticPage(int index) {
        return middle(cosmeticPageButton(index));
    }

    int previewCosmeticPageShown() {
        return cosmeticPage;
    }

    int[] previewOff(WinterCosmetics.Kind kind) {
        cosmeticPage = pageOf(kind);
        return middle(offPill(pageKinds().indexOf(kind)));
    }

    int[] previewBack() {
        return middle(backButton());
    }

    int previewPage() {
        return page;
    }

    boolean previewCosmeticsShown() {
        return cosmetics;
    }

    int previewPoints() {
        return points;
    }

    boolean previewPremium() {
        return premium;
    }

    boolean previewClaimed(int tier, boolean paid) {
        return state.claimed(tier, paid);
    }

    int previewClaimable() {
        return claimable();
    }

    int previewChosen(WinterCosmetics.Kind kind) {
        return state.chosen(kind);
    }

    boolean previewOwns(WinterCosmetics.Kind kind, int index) {
        return state.owns(kind, index);
    }

    boolean previewInBag(WinterCosmetics.Kind kind, int index) {
        return state.inBag(kind, index);
    }
}
