package kr.servermod.client;

import kr.servermod.quest.Difficulty;
import kr.servermod.quest.QuestActionPayload;
import kr.servermod.quest.QuestWindowPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

import static kr.servermod.client.LeafUi.*;

/**
 * 퀘스트 창 — 오늘의 쉬움·보통·어려움을 카드 셋으로(10-10 사용자: 상자 창 대신 "우리가 바꾼 듯이 직접 만들어서").
 *
 * <pre>
 *   [퀘스트                                   잎 123,456]
 *   [ 쉬움 ]   [ 보통 ]   [ 어려움 ]
 *   [ 아이콘 ] [ 아이콘 ] [ 아이콘 ]
 *   [ 이름   ] [ 이름   ] [ 이름   ]
 *   [ ▬▬▬    ] [ ▬▬▬    ] [ ▬▬▬    ]   ← 진행 막대 · 12 / 30
 *   [ +1,620잎] …                       ← 보상
 *   [  수락  ] [  납품  ] [보상 받기]   ← 상태마다 단추
 *   [오늘 수락 1 / 3]                 [모두 수락]   ← 11-13 셋을 한꺼번에
 * </pre>
 *
 * <p>값은 전부 서버가 보낸다({@link QuestWindowPayload}) — 누를 때마다 새 값이 오면 그 자리에서 바꿔 그린다.
 * 모양은 상점 창과 같은 공용 틀({@link LeafUi}). 모양 확인은 {@link DevPreview} 의 {@code quest}, 진짜 접속은 {@code questlive}.
 */
public final class QuestScreen extends Screen {

    // =========================
    // 크기 (GUI 픽셀)
    // =========================

    private static final int W = 252;
    private static final int H = 188;
    private static final int HEADER = 24;
    private static final int PAD = 7;
    private static final int CARD_W = 76;
    private static final int CARD_GAP = 5;
    private static final int CARD_H = 130;
    private static final int BAND_H = 14;
    private static final int BTN_H = 15;

    /** 난이도 띠 색 — 쉬움 초록 · 보통 노랑 · 어려움 빨강(상자 창의 염료 색과 같은 뜻). */
    private static final int[] BAND = {0xFF5AA83C, 0xFFD39B1E, 0xFFC9483C};

    /** 상태 — {@code QuestState} 순서. */
    private static final int NONE = 0;
    private static final int ACTIVE = 1;
    private static final int COMPLETABLE = 2;
    private static final int COMPLETED = 3;

    /** 종류 — {@code Quest.Type} 순서. */
    private static final int DELIVER = 0;
    private static final int BREAK = 1;

    private int session;
    private long coins;
    private int accepted;
    private int limit;
    private List<QuestWindowPayload.Card> cards = List.of();

    /** 방금 들어온 잎(보상) — 머리의 잎 아래 잠깐 떠오른다. */
    private long delta;
    private int deltaTicks;

    private int left;
    private int top;

    QuestScreen(QuestWindowPayload payload) {
        super(Component.literal("퀘스트"));
        apply(payload);
    }

    /** 서버가 보낸 창 내용을 받는다 — 새 창을 열거나, 열려 있는 창을 바꾼다. */
    static void register() {
        ClientPlayNetworking.registerGlobalReceiver(QuestWindowPayload.TYPE, (payload, context) -> {

            Minecraft minecraft = Minecraft.getInstance();

            if (minecraft.gui.screen() instanceof QuestScreen open
                    && (payload.open() || open.session == payload.session())) {
                open.update(payload);
            } else if (payload.open()) {
                minecraft.gui.setScreen(new QuestScreen(payload));
            }
        });
    }

    void update(QuestWindowPayload payload) {

        long before = coins;

        apply(payload);

        if (coins != before) {
            delta = coins - before;
            deltaTicks = DELTA_TICKS;
        }
    }

    private void apply(QuestWindowPayload payload) {
        session = payload.session();
        coins = payload.coins();
        accepted = payload.accepted();
        limit = payload.limit();
        cards = payload.cards();
    }

    @Override
    protected void init() {
        left = (width - W) / 2;
        top = (height - H) / 2;
    }

    // =========================
    // 자리
    // =========================

    private int cardX(int index) {
        return left + PAD + index * (CARD_W + CARD_GAP);
    }

    private int cardY() {
        return top + HEADER + 6;
    }

    private int[] button(int index) {
        return new int[]{cardX(index) + 6, cardY() + CARD_H - BTN_H - 6, CARD_W - 12, BTN_H};
    }

    /** 맨 아래 "오늘 수락" 줄의 글자 높이. */
    private int bottomTextY() {
        return cardY() + CARD_H + 8;
    }

    private int cardAt(double mx, double my) {
        for (int i = 0; i < cards.size(); i++) {
            if (inside(mx, my, cardX(i), cardY(), CARD_W, CARD_H)) {
                return i;
            }
        }
        return -1;
    }

    // =========================
    // 단추 — 상태마다
    // =========================

    /** 카드 단추. 없으면(배정된 퀘스트 없음) null. */
    private record Action(String label, int style, int action, String reason) {
    }

    private Action action(QuestWindowPayload.Card card) {

        if (!card.assigned()) {
            return null;
        }

        return switch (card.state()) {
            case NONE -> {
                String reason = accepted >= limit ? "오늘 수락할 수 있는 퀘스트를 모두 수락했습니다" : null;
                yield new Action("수락", reason == null ? BUTTON_ON : BUTTON_OFF, QuestActionPayload.ACCEPT, reason);
            }
            case ACTIVE -> card.type() == DELIVER
                    ? new Action("납품", card.inBag() > 0 ? BUTTON_ON : BUTTON_OFF, QuestActionPayload.DELIVER,
                    card.inBag() > 0 ? null : "가방에 낼 물건이 없습니다")
                    : new Action("진행 중", BUTTON_OFF, -1,
                    card.type() == BREAK ? "직접 캐면 저절로 오릅니다" : "직접 처치하면 저절로 오릅니다");
            case COMPLETABLE -> new Action("보상 받기", BUTTON_ON, QuestActionPayload.CLAIM, null);
            default -> new Action("완료 ✔", BUTTON_USED, -1, null);
        };
    }

    /**
     * 「모두 수락」 단추(11-13 사용자 "퀘스트 한 번에 받을 수 있게") — 셋을 함께 진행할 수 있게 되면서 생겼다. 아래 줄 오른쪽.
     * 안 받은 퀘스트가 있고 오늘 수락할 수가 남았을 때만 켜진다.
     */
    private int[] allButton() {
        int w = 62;
        return new int[]{left + W - PAD - w, cardY() + CARD_H + 4, w, BTN_H};
    }

    private String allReason() {
        boolean any = cards.stream().anyMatch(card -> card.assigned() && card.state() == NONE);
        return !any ? "새로 받을 퀘스트가 없습니다" : accepted >= limit ? "오늘 수락할 수 있는 퀘스트를 모두 수락했습니다" : null;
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
        g.text(font, "오늘의 퀘스트", left + PAD + 2, top + 8, C_TEXT, false);
        drawLeaves(g, font, left + W - PAD, top, coins);

        for (int i = 0; i < cards.size() && i < Difficulty.values().length; i++) {
            drawCard(g, i, cards.get(i), mouseX, mouseY);
        }

        // 아래 — 오늘 수락한 수. 시즌패스 단추는 10-11 에 뺐다(사용자: 인벤토리 단추로 연다, "한 번에 하나씩"도 삭제)
        g.text(font, String.format("오늘 수락 %d / %d", Math.min(accepted, limit), limit),
                left + PAD + 2, bottomTextY(), C_SUB, false);

        int[] all = allButton();
        boolean allOn = allReason() == null;
        drawButton(g, font, all[0], all[1], all[2], all[3], "모두 수락", allOn ? BUTTON_ON : BUTTON_OFF,
                allOn && inside(mouseX, mouseY, all[0], all[1], all[2], all[3]));

        LeafUi.drawDelta(g, font, left + W - PAD, top + HEADER - 1, delta, deltaTicks);

        tooltips(g, mouseX, mouseY);
    }

    private void drawCard(GuiGraphicsExtractor g, int index, QuestWindowPayload.Card card, int mouseX, int mouseY) {

        int x = cardX(index);
        int y = cardY();
        Difficulty difficulty = Difficulty.values()[index];
        boolean done = card.state() == COMPLETED;
        boolean hover = inside(mouseX, mouseY, x, y, CARD_W, CARD_H);

        box(g, x, y, CARD_W, CARD_H, 3, hover && !done ? C_CARD_HOVER : C_CARD, C_CARD_EDGE);

        // 난이도 띠 — 위만 둥글게
        round(g, x + 1, y + 1, CARD_W - 2, BAND_H, 2, BAND[index]);
        g.fill(x + 1, y + BAND_H - 4, x + CARD_W - 1, y + BAND_H + 1, BAND[index]);
        centered(g, font, difficulty.displayName(), x + CARD_W / 2, y + 4, C_WHITE);

        if (!card.assigned()) {
            centered(g, font, "오늘 배정된", x + CARD_W / 2, y + 52, C_SUB);
            centered(g, font, "퀘스트가 없습니다", x + CARD_W / 2, y + 63, C_SUB);
            return;
        }

        ItemStack icon = new ItemStack(BuiltInRegistries.ITEM.getValue(card.icon()));
        drawBig(g, icon, x + (CARD_W - 32) / 2, y + BAND_H + 5);
        if (done) {
            g.fill(x + (CARD_W - 32) / 2, y + BAND_H + 5, x + (CARD_W + 32) / 2, y + BAND_H + 37, C_FADE);
        }

        // 이름 — 두 줄까지
        List<FormattedCharSequence> lines = font.split(Component.literal(card.title()), CARD_W - 8);
        for (int i = 0; i < Math.min(2, lines.size()); i++) {
            FormattedCharSequence line = lines.get(i);
            g.text(font, line, x + (CARD_W - font.width(line)) / 2, y + 55 + i * 10, done ? C_SUB : C_TEXT, false);
        }

        // 진행 — 막대와 숫자
        int progress = done || card.state() == COMPLETABLE ? card.amount() : Math.min(card.progress(), card.amount());
        int barX = x + 7;
        int barW = CARD_W - 14;
        int barY = y + 77;
        round(g, barX, barY, barW, 5, 1, C_TRACK);
        int filled = card.amount() <= 0 ? 0 : barW * progress / card.amount();
        if (filled > 0) {
            round(g, barX, barY, filled, 5, 1, done || card.state() == COMPLETABLE ? C_GOOD : BAND[index]);
        }
        centered(g, font, String.format("%,d / %,d", progress, card.amount()), x + CARD_W / 2, barY + 8, C_SUB);

        // 보상
        centered(g, font, String.format("+%,d 잎", card.reward()), x + CARD_W / 2, barY + 19, done ? C_SUB : C_GOOD);

        Action action = action(card);
        if (action != null) {
            int[] b = button(index);
            boolean over = action.style() == BUTTON_ON && inside(mouseX, mouseY, b[0], b[1], b[2], b[3]);
            drawButton(g, font, b[0], b[1], b[2], b[3], action.label(), action.style(), over);
        }
    }

    private void tooltips(GuiGraphicsExtractor g, int mouseX, int mouseY) {

        int[] all = allButton();
        if (inside(mouseX, mouseY, all[0], all[1], all[2], all[3])) {
            String reason = allReason();
            g.setTooltipForNextFrame(font, Component.literal(reason != null ? reason : "아직 안 받은 퀘스트를 한꺼번에 받습니다"),
                    mouseX, mouseY);
            return;
        }

        int index = cardAt(mouseX, mouseY);

        if (index < 0) {
            return;
        }

        QuestWindowPayload.Card card = cards.get(index);
        Action action = action(card);
        int[] b = button(index);

        // 꺼진 단추 위면 왜 안 되는지
        if (action != null && action.reason() != null && inside(mouseX, mouseY, b[0], b[1], b[2], b[3])) {
            g.setTooltipForNextFrame(font, Component.literal(action.reason()), mouseX, mouseY);
            return;
        }

        if (!card.assigned()) {
            return;
        }

        List<Component> lines = new ArrayList<>();
        lines.add(Component.literal(card.title()).withStyle(ChatFormatting.WHITE));
        lines.add(gray(card.target()));
        lines.add(gray(switch (card.type()) {
            case DELIVER -> "(모아 와서 여기서 누르면 낸 만큼 오릅니다)";
            case BREAK -> "(직접 캐야 인정됩니다 · 놓았던 블록은 제외)";
            default -> "(직접 처치해야 인정됩니다)";
        }));
        if (card.type() == DELIVER && card.state() != COMPLETED) {
            lines.add(gray("가방에 있는 수: ").append(Component.literal(String.format("%,d개", card.inBag()))
                    .withStyle(ChatFormatting.WHITE)));
        }
        lines.add(Component.literal("보상: ").withStyle(ChatFormatting.YELLOW)
                .append(Component.literal(String.format("%,d 잎", card.reward())).withStyle(ChatFormatting.WHITE)));
        lines.add(gray("시즌패스 점수: ").append(Component.literal("+" + card.passPoints())
                .withStyle(ChatFormatting.WHITE)));

        g.setComponentTooltipForNextFrame(font, lines, mouseX, mouseY);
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

        int[] all = allButton();
        if (allReason() == null && inside(mx, my, all[0], all[1], all[2], all[3])) {
            send(new QuestActionPayload(session, QuestActionPayload.ACCEPT_ALL, -1));
            click();
            return true;
        }

        for (int i = 0; i < cards.size() && i < Difficulty.values().length; i++) {
            Action action = action(cards.get(i));
            int[] b = button(i);
            if (action != null && action.style() == BUTTON_ON && action.action() >= 0
                    && inside(mx, my, b[0], b[1], b[2], b[3])) {
                send(QuestActionPayload.of(session, action.action(), Difficulty.values()[i]));
                click();
                return true;
            }
        }

        return super.mouseClicked(event, doubleClick);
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
        send(QuestActionPayload.close(session));
        super.removed();
    }

    // =========================
    // 미리보기({@link DevPreview})
    // =========================

    int[] previewButton(int index) {
        int[] b = button(index);
        return new int[]{b[0] + b[2] / 2, b[1] + b[3] / 2};
    }

    int[] previewAllButton() {
        int[] b = allButton();
        return new int[]{b[0] + b[2] / 2, b[1] + b[3] / 2};
    }

    int[] previewCard(int index) {
        return new int[]{cardX(index) + CARD_W / 2, cardY() + 40};
    }

    QuestWindowPayload.Card previewCardData(int index) {
        return cards.get(index);
    }

    long previewCoins() {
        return coins;
    }
}
