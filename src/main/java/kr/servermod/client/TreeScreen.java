package kr.servermod.client;

import kr.servermod.event.ChristmasTree;
import kr.servermod.event.TreeWindow;
import kr.servermod.name.Title;
import kr.servermod.name.TitleCatalog;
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
 * 크리스마스 트리 창 — 모두의 기부로 트리를 꾸민다(10-12 사용자: 남은 상자 창 "싹다"). 트리를 누르거나 {@code /트리}.
 *
 * <pre>
 *   [크리스마스 트리                                   🍃 내 잎]
 *   [ [  트리  ]   모두의 기부                    1,234,567 잎 ]
 *   [ [ 그림  ]   ■■■■■■□□□□  다음 "구슬 줄"까지 456,789 잎   ]
 *   [  2/5단계    ✔ 1단계 전구 · 15만  …(다섯 줄)               ]
 *   [ 기부하기 (1,000 잎) (10,000 잎) (50,000 잎)               ]
 *   [ 내 기부 25,000 잎   ✔ [첫 장식] 2만  [반짝이 요정] 10만 … ]
 * </pre>
 *
 * <p>값은 서버가 보낸다({@link TreeWindow.Payload}) — 단계 표 · 단추 금액 · 칭호 기준은 공용 코드({@link ChristmasTree})에서
 * 읽는다. 기부는 상자 창과 같은 함수라 안내(채팅)·소리가 같다. 잎이 모자라거나 기부가 끝났으면 단추가 꺼진다(서버도 다시
 * 본다). 모양 확인은 {@link DevPreview} 의 {@code smallwindows}, 진짜 접속은 {@code smalllive}.
 */
public final class TreeScreen extends Screen {

    private static final int W = 300;
    private static final int H = 196;
    private static final int HEADER = 24;
    private static final int PAD = 7;
    private static final int TREE_W = 92;
    private static final int BUTTON_W = 70;

    private int session;
    private long total;
    private boolean donating;
    private long coins;
    private long mine;
    private String topName = "";
    private long topAmount;

    private int left;
    private int top;

    TreeScreen(TreeWindow.Payload payload) {
        super(Component.literal("크리스마스 트리"));
        apply(payload);
    }

    /** 서버가 보낸 창 내용을 받는다 — 새 창을 열거나, 열려 있는 창을 바꾼다. */
    static void register() {
        ClientPlayNetworking.registerGlobalReceiver(TreeWindow.Payload.TYPE, (payload, context) -> {

            Minecraft minecraft = Minecraft.getInstance();

            if (minecraft.gui.screen() instanceof TreeScreen open
                    && (payload.open() || open.session == payload.session())) {
                open.update(payload);
            } else if (payload.open()) {
                minecraft.gui.setScreen(new TreeScreen(payload));
            }
        });
    }

    void update(TreeWindow.Payload payload) {
        apply(payload);
    }

    private void apply(TreeWindow.Payload payload) {
        session = payload.session();
        total = payload.total();
        donating = payload.donating();
        coins = payload.coins();
        mine = payload.mine();
        topName = payload.topName();
        topAmount = payload.topAmount();
    }

    @Override
    protected void init() {
        left = (width - W) / 2;
        top = (height - H) / 2;
    }

    // =========================
    // 자리
    // =========================

    private int rightX() {
        return left + PAD + TREE_W + 8;
    }

    private int rightW() {
        return W - PAD * 2 - TREE_W - 8;
    }

    private int[] donateButton(int index) {
        return new int[]{left + PAD + 50 + index * (BUTTON_W + 6), top + 142, BUTTON_W, 14};
    }

    private boolean canDonate(int index) {
        return donating && coins >= ChristmasTree.DONATE_STEPS[index];
    }

    /** 기부 칭호 한 칸 글 — "✔ 첫 장식 2만"(받았으면 ✔). 괄호는 빼서 셋이 한 줄에 들어가게. */
    private String titleText(int index) {
        Title title = TitleCatalog.EVENT.get(index);
        String name = title.tag().getString().replace("[", "").replace("]", "");
        return (mine >= ChristmasTree.TITLE_STEPS[index] ? "✔ " : "") + name + " " + man(ChristmasTree.TITLE_STEPS[index]);
    }

    /** 기부 칭호 칸 {x, y, w} — 글 길이대로 왼쪽부터 이어 놓는다. */
    private int[] titleSpot(int index) {
        int x = left + PAD + 2;
        for (int i = 0; i < index; i++) {
            x += font.width(titleText(i)) + 14;
        }
        return new int[]{x, top + 176, font.width(titleText(index))};
    }

    /** 20,000 → "2만" — 칭호 기준처럼 만 단위로 떨어지는 수. */
    private static String man(long amount) {
        return amount % 10_000 == 0 ? amount / 10_000 + "만" : String.format("%,d", amount);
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
        g.text(font, "크리스마스 트리", left + PAD + 2, top + 8, C_TEXT, false);
        drawLeaves(g, font, left + W - PAD - 2, top, coins);

        int stage = ChristmasTree.stageOf(total);
        int last = ChristmasTree.STAGES.length - 1;

        // 왼쪽 — 지금 단계의 트리
        int ty = top + HEADER + 6;
        box(g, left + PAD, ty, TREE_W, 106, 3, C_CARD, C_CARD_EDGE);
        g.pose().pushMatrix();
        g.pose().translate(left + PAD + (TREE_W - 48) / 2f, ty + 8);
        g.pose().scale(3f, 3f);
        g.item(ChristmasTree.model(stage), 0, 0);
        g.pose().popMatrix();
        centered(g, font, stage + "/" + last + "단계", left + PAD + TREE_W / 2, ty + 66, C_TEXT);
        centered(g, font, ChristmasTree.STAGE_NAMES[stage], left + PAD + TREE_W / 2, ty + 78, C_SUB);
        if (stage >= last) {
            centered(g, font, "다 꾸몄습니다!", left + PAD + TREE_W / 2, ty + 90, C_GOOD);
        }

        // 오른쪽 — 모두의 기부 · 다음 단계 · 단계 표
        int rx = rightX();
        int rw = rightW();
        g.text(font, "모두의 기부", rx, ty + 2, C_SUB, false);
        String sum = String.format("%,d 잎", total);
        g.text(font, sum, rx + rw - font.width(sum), ty + 2, C_TEXT, false);

        round(g, rx, ty + 15, rw, 8, 2, C_TRACK);
        if (stage < last) {
            long from = ChristmasTree.STAGES[stage];
            long to = ChristmasTree.STAGES[stage + 1];
            int fill = (int) ((rw - 2) * (total - from) / Math.max(1, to - from));
            if (fill > 0) {
                round(g, rx + 1, ty + 16, fill, 6, 1, C_BUTTON);
            }
            g.text(font, "다음 \"" + ChristmasTree.STAGE_NAMES[stage + 1] + "\"까지 "
                    + String.format("%,d 잎", to - total), rx, ty + 27, C_TEXT, false);
        } else {
            round(g, rx + 1, ty + 16, rw - 2, 6, 1, C_OK);
            g.text(font, "트리를 다 꾸몄습니다! 모두 감사합니다", rx, ty + 27, C_GOOD, false);
        }

        for (int i = 1; i <= last; i++) {
            boolean reached = stage >= i;
            String line = (reached ? "✔ " : "   ") + i + "단계 " + ChristmasTree.STAGE_NAMES[i] + " · "
                    + man(ChristmasTree.STAGES[i]) + " 잎";
            g.text(font, line, rx, ty + 41 + (i - 1) * 11, reached ? C_GOOD : C_SUB, false);
        }

        // 기부 단추
        int[] first = donateButton(0);
        g.text(font, "기부하기", left + PAD + 2, first[1] + 3, C_SUB, false);
        for (int i = 0; i < ChristmasTree.DONATE_STEPS.length; i++) {
            int[] b = donateButton(i);
            drawButton(g, font, b[0], b[1], b[2], b[3], String.format("%,d 잎", ChristmasTree.DONATE_STEPS[i]),
                    canDonate(i) ? BUTTON_ON : BUTTON_OFF, inside(mouseX, mouseY, b[0], b[1], b[2], b[3]));
        }
        if (!donating) {
            g.text(font, "기부가 끝났습니다", left + W - PAD - 2 - font.width("기부가 끝났습니다"), first[1] - 11, C_BAD, false);
        }

        // 내 기부 · 칭호
        int my = top + 163;
        g.text(font, "내 기부 " + String.format("%,d 잎", mine), left + PAD + 2, my, C_TEXT, false);
        // 기부 1등 — [산타] 칭호를 가진 사람(10-14)
        String top1 = topLine();
        g.text(font, top1, left + W - PAD - 2 - font.width(top1), my, topName.isEmpty() ? C_SUB : TOP_COLOR, false);
        for (int i = 0; i < ChristmasTree.TITLE_STEPS.length; i++) {
            int[] t = titleSpot(i);
            boolean got = mine >= ChristmasTree.TITLE_STEPS[i];
            g.text(font, titleText(i), t[0], t[1], got ? C_GOOD : C_SUB, false);
        }

        tooltips(g, mouseX, mouseY);
    }

    private static final int TOP_COLOR = 0xFFC62828;

    /** "기부 1등 Steve 420,000 잎" — 아직 아무도 없으면 비었다고. "내 기부" 와 겹치면 금액부터 뺀다(긴 이름). */
    private String topLine() {
        if (topName.isEmpty()) {
            return "기부 1등 — 아직 없습니다";
        }
        int room = W - PAD * 2 - 14 - font.width("내 기부 " + String.format("%,d 잎", mine));
        String full = "기부 1등 " + topName + " " + String.format("%,d 잎", topAmount);
        return font.width(full) <= room ? full : fit(font, "기부 1등 " + topName, room);
    }

    private void tooltips(GuiGraphicsExtractor g, int mouseX, int mouseY) {

        String top1 = topLine();
        int topX = left + W - PAD - 2 - font.width(top1);
        if (inside(mouseX, mouseY, topX, top + 162, font.width(top1), 10)) {
            Title santa = TitleCatalog.byId(TitleCatalog.TREE_TOP);
            List<Component> lines = new ArrayList<>(List.of(santa.tag(), gray("트리 기부 1등만 갖는 칭호입니다"),
                    gray("더 많이 기부한 사람이 나오면 넘어갑니다"), gray("12월 25일 기부가 끝나면 그대로 남습니다")));
            if (!topName.isEmpty()) {
                lines.add(Component.literal("지금 1등: " + topName + " " + String.format("%,d 잎", topAmount))
                        .withStyle(ChatFormatting.YELLOW));
            }
            g.setComponentTooltipForNextFrame(font, lines, mouseX, mouseY);
            return;
        }

        for (int i = 0; i < ChristmasTree.DONATE_STEPS.length; i++) {
            int[] b = donateButton(i);
            if (inside(mouseX, mouseY, b[0], b[1], b[2], b[3])) {
                long amount = ChristmasTree.DONATE_STEPS[i];
                g.setComponentTooltipForNextFrame(font, List.of(
                        Component.literal(String.format("%,d 잎 기부", amount)).withStyle(ChatFormatting.YELLOW),
                        !donating ? Component.literal("기부가 끝났습니다").withStyle(ChatFormatting.RED)
                                : coins < amount ? Component.literal("잎이 모자랍니다").withStyle(ChatFormatting.RED)
                                : gray("클릭 - 기부하기"),
                        gray("/트리 기부 <금액> 으로 원하는 만큼도 낼 수 있습니다")), mouseX, mouseY);
                return;
            }
        }

        for (int i = 0; i < ChristmasTree.TITLE_STEPS.length; i++) {
            int[] t = titleSpot(i);
            if (inside(mouseX, mouseY, t[0], t[1] - 1, t[2], 10)) {
                Title title = TitleCatalog.EVENT.get(i);
                g.setComponentTooltipForNextFrame(font, List.of(title.tag(),
                        gray("내 기부가 " + String.format("%,d", ChristmasTree.TITLE_STEPS[i]) + " 잎이 되면 받습니다")),
                        mouseX, mouseY);
                return;
            }
        }
    }

    // =========================
    // 누르기
    // =========================

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {

        if (event.button() == 0) {
            for (int i = 0; i < ChristmasTree.DONATE_STEPS.length; i++) {
                int[] b = donateButton(i);
                if (inside(event.x(), event.y(), b[0], b[1], b[2], b[3])) {
                    if (canDonate(i)) {
                        send(new TreeWindow.Action(session, TreeWindow.Action.DONATE, i));
                        click();
                    }
                    return true;
                }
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
    public boolean isPauseScreen() {
        return false;
    }

    /** 닫히거나 다른 창으로 바뀌면 서버에 알린다 — 서버는 그 뒤로 이 창의 누름을 안 받는다. */
    @Override
    public void removed() {
        send(new TreeWindow.Action(session, TreeWindow.Action.CLOSE, 0));
        super.removed();
    }

    // =========================
    // 미리보기({@link DevPreview})
    // =========================

    int[] previewDonate(int index) {
        int[] b = donateButton(index);
        return new int[]{b[0] + b[2] / 2, b[1] + b[3] / 2};
    }

    long previewTotal() {
        return total;
    }

    long previewMine() {
        return mine;
    }

    long previewCoins() {
        return coins;
    }
}
