package kr.servermod.client;

import kr.servermod.enchant.ModItems;
import kr.servermod.tutorial.WelcomeTutorial;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;

import static kr.servermod.client.LeafUi.*;

/**
 * 서버에 처음 들어오면 뜨는 튜토리얼 창(10-22 사용자 — 초안). 서버({@link WelcomeTutorial})가 "열어라"를 보내면, 월드가
 * 다 뜨고 열린 창이 없을 때 띄운다. 여러 장을 [이전] · [다음]으로 넘기고, [건너뛰기] · ESC 로 언제든 닫는다.
 *
 * <pre>
 *   [서버 안내                                    1 / 7]
 *   [ [아이콘]  어서 오세요!                              ]
 *   [           Log Server 시즌 1 · 겨울                  ]
 *   [ • …                                                 ]
 *   [ [건너뛰기]                         [이전] [다음]    ]
 * </pre>
 *
 * <p>처음 저절로 뜬 창은 닫힐 때(끝까지 · 건너뛰기 · ESC) "봤음"을 서버에 보낸다. 보다가 접속이 끊기면 안 보내므로 다음에
 * 또 뜬다. {@code /튜토리얼} 로 연 창은 아무것도 안 보낸다. 창 높이는 가장 긴 장에 맞춰 두어 넘길 때 흔들리지 않는다.
 */
public final class TutorialScreen extends Screen {

    /** 한 장 — 아이콘 · 제목 · 작은 제목 · 설명 줄. 아이콘이 null 이면 잎 그림(창 머리의 내 잎과 같은 것). */
    record Page(String title, String sub, Item icon, List<String> lines) {
    }

    /** 초안 — 짧게(10-22 사용자 "초안으로 간단하게"). 값이 바뀌기 쉬운 숫자(가격 · 확률)는 넣지 않는다 — 창이 보여 준다. */
    static final List<Page> PAGES = List.of(
            new Page("어서 오세요!", "Log Server 시즌 1 · 겨울", Items.OAK_SAPLING, List.of(
                    "농사짓고, 요리하고, 잎을 모아 꾸미기와 칭호를 사는 서버예요.",
                    "꼭 알아야 할 것만 일곱 장으로 짧게 알려 드릴게요.",
                    "나중에 다시 보려면 채팅에 /튜토리얼 을 치세요.")),
            new Page("안내 주민", "스폰 마을", Items.EMERALD, List.of(
                    "마을의 안내 주민을 우클릭하면 창이 열려요. 명령어는 거의 칠 일이 없어요.",
                    "상점 · 퀘스트 · 낚시꾼 · 대결장 관리인이 있어요.",
                    "창은 주민 근처(8칸 안)에서만 열려 있어요.",
                    "마을(잔디 안쪽)은 보호 구역이라 블록을 부수거나 놓거나 누를 수 없어요(문 · 상자도).")),
            new Page("돈은 \"잎\"", "인벤토리를 열면 위쪽에 보여요", null, List.of(
                    "상점에 팔기 · 하루 퀘스트 · 시즌패스 · 이벤트로 벌어요.",
                    "건축 자재 · 꾸미기 · 이름 색 · 칭호에 써요.",
                    "한 가지를 많이 팔수록 값이 내려가요. 여러 가지를 조금씩 파세요(자정에 다시 제값).")),
            new Page("하루 퀘스트", "퀘스트 주민", Items.WRITABLE_BOOK, List.of(
                    "매일 쉬움 · 보통 · 어려움이 하나씩 나와요. 한 번에 하나씩 해요.",
                    "모으는 퀘스트는 퀘스트 창에서 납품하면 끝나요.",
                    "자정에 새 퀘스트로 바뀌어요.")),
            new Page("설산 원정", "원정 기지 · 소문 많은 어부", ModItems.STORY_MAP, List.of(
                    "매주 한 장씩 이어지는 이야기예요. 11월 1일 프롤로그부터 시작해요.",
                    "도전 과제 [다이아몬드로 날 감싸줘]를 달성하면, 원정 기지의 소문 많은 어부가 원정 창을 열어 줘요.",
                    "혼자 또는 친구와 같이 해요. 원정 중엔 하던 퀘스트가 취소되고, 할 일은 화면 위쪽 막대에 보여요.")),
            new Page("도구 강화", "마법부여대 · 모루", ModItems.REINFORCE_HAMMER, List.of(
                    "특별 마법 부여: 강화석을 보조 손(F)에 들고 마법부여대를 우클릭해요.",
                    "추가 강화: 강화 망치를 보조 손에 들고 모루를 우클릭해요. 원래 최대 레벨보다 높게 올려요.",
                    "강화석은 제작대로 만들고, 강화 망치는 상점에서 사요.")),
            new Page("시즌패스 · 대결장", "더 놀 거리", Items.NETHER_STAR, List.of(
                    "인벤토리(E)의 선물 상자 단추를 누르면 시즌패스가 열려요. 출석 · 퀘스트 · 플레이 시간으로 점수가 쌓여요.",
                    "대결장 관리인에게 가면 난투장 · 1대1 결투를 할 수 있어요. 대결장에서는 져도 아무것도 잃지 않아요.",
                    "더 자세한 설명은 디스코드의 튜토리얼에 있어요. 즐거운 시간 되세요!")));

    private static final int W = 300;
    private static final int HEADER = 24;
    private static final int PAD = 7;
    private static final int LINE = 10;
    private static final int BUTTON_W = 56;
    private static final int BUTTON_H = 18;

    /** 처음 들어왔을 땐 월드가 보이고 나서 2초 뒤 — 들어오자마자 화면을 덮지 않게. /튜토리얼 은 채팅이 닫히고 바로. */
    private static final int FIRST_IDLE_TICKS = 40;
    private static final int COMMAND_IDLE_TICKS = 5;

    /** 서버가 열라고 했는데 아직 못 띄운 것. */
    private static WelcomeTutorial.Open pending;
    private static int idle;

    private final boolean first;
    private int page;
    private boolean doneSent;

    /** 장마다 · 줄마다 접은 글. */
    private final List<List<List<FormattedCharSequence>>> wrapped = new ArrayList<>();
    private final List<ItemStack> icons = new ArrayList<>();

    private int left;
    private int top;
    private int height2;

    TutorialScreen(boolean first) {
        super(Component.literal("서버 안내"));
        this.first = first;
    }

    static void register() {

        ClientPlayNetworking.registerGlobalReceiver(WelcomeTutorial.Open.TYPE, (payload, context) -> {
            pending = payload;
            idle = 0;
        });

        ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {

            if (minecraft.player == null) {
                pending = null;
                return;
            }

            // 미리보기는 장면이 직접 연다. 다른 진짜 접속 시험(개발 클라이언트는 이름이 매번 달라 늘 "처음 온 사람")에는
            // 끼어들지 않게 — 튜토리얼 시험(tutoriallive)에서만 띄운다
            if (pending == null || DevPreview.MODE != null && !DevPreview.MODE.equals("tutoriallive")) {
                return;
            }

            // 땅 불러오는 화면 · 상점 창 등이 열려 있으면 닫힐 때까지 기다린다
            if (minecraft.gui.screen() != null) {
                idle = 0;
                return;
            }

            if (++idle >= (pending.first() ? FIRST_IDLE_TICKS : COMMAND_IDLE_TICKS)) {
                minecraft.gui.setScreen(new TutorialScreen(pending.first()));
                pending = null;
            }
        });
    }

    @Override
    protected void init() {

        wrapped.clear();
        icons.clear();
        int textWidth = W - PAD * 2 - 14;
        int tallest = 0;

        for (Page each : PAGES) {

            List<List<FormattedCharSequence>> lines = new ArrayList<>();
            int count = 0;

            for (String line : each.lines()) {
                List<FormattedCharSequence> parts = font.split(Component.literal(line), textWidth);
                lines.add(parts);
                count += parts.size();
            }

            wrapped.add(lines);
            // 아이템은 월드가 열린 뒤에 만든다(클래스를 읽을 때 만들면 "Components not bound yet")
            icons.add(each.icon() == null ? ItemStack.EMPTY : new ItemStack(each.icon()));
            tallest = Math.max(tallest, count * LINE + (each.lines().size() - 1) * 4);
        }

        height2 = HEADER + 8 + 40 + 10 + tallest + 12 + BUTTON_H + PAD;
        left = (width - W) / 2;
        top = (height - height2) / 2;
    }

    private int buttonY() {
        return top + height2 - PAD - BUTTON_H;
    }

    private int[] skipButton() {
        return new int[]{left + PAD, buttonY(), BUTTON_W, BUTTON_H};
    }

    private int[] prevButton() {
        return new int[]{left + W - PAD - BUTTON_W * 2 - 4, buttonY(), BUTTON_W, BUTTON_H};
    }

    private int[] nextButton() {
        return new int[]{left + W - PAD - BUTTON_W, buttonY(), BUTTON_W, BUTTON_H};
    }

    private boolean last() {
        return page == PAGES.size() - 1;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {

        super.extractRenderState(g, mouseX, mouseY, partialTick);

        if (previewMouseX >= 0) {
            mouseX = previewMouseX;
            mouseY = previewMouseY;
        }

        Page current = PAGES.get(page);

        panel(g, left, top, W, height2, HEADER, PAD);
        g.text(font, "서버 안내", left + PAD + 2, top + 8, C_TEXT, false);
        String count = (page + 1) + " / " + PAGES.size();
        g.text(font, count, left + W - PAD - 2 - font.width(count), top + 8, C_SUB, false);

        // 아이콘 · 제목
        int y = top + HEADER + 8;
        box(g, left + PAD + 2, y, 40, 40, 3, C_PANEL_LIGHT, C_CARD_EDGE);
        if (current.icon() == null) {
            // 잎 그림(14×15)을 두 배로
            g.blitSprite(RenderPipelines.GUI_TEXTURED, LEAF, left + PAD + 8, y + 5, 28, 30);
        } else {
            drawBig(g, icons.get(page), left + PAD + 6, y + 4);
        }

        int tx = left + PAD + 52;
        g.text(font, current.title(), tx, y + 9, C_TEXT, false);
        g.text(font, current.sub(), tx, y + 23, C_SUB, false);

        // 설명 줄
        y += 40 + 10;
        int bx = left + PAD + 4;

        for (List<FormattedCharSequence> parts : wrapped.get(page)) {
            g.text(font, "•", bx, y, C_GOOD, false);
            for (FormattedCharSequence part : parts) {
                g.text(font, part, bx + 10, y, C_TEXT, false);
                y += LINE;
            }
            y += 4;
        }

        // 장 표시 점 — [건너뛰기]와 [이전] 사이 가운데
        int dots = PAGES.size();
        int gapLeft = skipButton()[0] + BUTTON_W;
        int dotsX = gapLeft + (prevButton()[0] - gapLeft - (dots * 8 - 3)) / 2;
        for (int i = 0; i < dots; i++) {
            g.fill(dotsX + i * 8, buttonY() + 7, dotsX + i * 8 + 5, buttonY() + 12, i == page ? C_BUTTON : C_CARD_EDGE);
        }

        int[] s = skipButton();
        drawButton(g, font, s[0], s[1], s[2], s[3], "건너뛰기", BUTTON_USED, false);
        int[] p = prevButton();
        drawButton(g, font, p[0], p[1], p[2], p[3], "이전", page == 0 ? BUTTON_OFF : BUTTON_ON,
                page > 0 && inside(mouseX, mouseY, p[0], p[1], p[2], p[3]));
        int[] n = nextButton();
        drawButton(g, font, n[0], n[1], n[2], n[3], last() ? "시작하기" : "다음", BUTTON_ON,
                inside(mouseX, mouseY, n[0], n[1], n[2], n[3]));
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {

        if (event.button() != 0) {
            return super.mouseClicked(event, doubleClick);
        }

        int[] s = skipButton();
        int[] p = prevButton();
        int[] n = nextButton();

        if (inside(event.x(), event.y(), n[0], n[1], n[2], n[3])) {
            click();
            next();
            return true;
        }

        if (page > 0 && inside(event.x(), event.y(), p[0], p[1], p[2], p[3])) {
            click();
            page--;
            return true;
        }

        if (inside(event.x(), event.y(), s[0], s[1], s[2], s[3])) {
            click();
            onClose();
            return true;
        }

        return super.mouseClicked(event, doubleClick);
    }

    /** 다음 장으로, 마지막 장이면 닫는다. */
    private void next() {
        if (last()) {
            onClose();
        } else {
            page++;
        }
    }

    @Override
    public boolean keyPressed(KeyEvent event) {

        // 엔터 · 오른쪽 화살표 = 다음, 왼쪽 화살표 = 이전. 인벤토리 키(E)로도 닫힌다
        if (event.key() == 257 || event.key() == 335 || event.key() == 262) {
            next();
            return true;
        }

        if (event.key() == 263) {
            page = Math.max(0, page - 1);
            return true;
        }

        if (minecraft.options.keyInventory.matches(event)) {
            onClose();
            return true;
        }

        return super.keyPressed(event);
    }

    @Override
    public void onClose() {
        // 처음 저절로 뜬 창만 "봤음" — 끝까지 · 건너뛰기 · ESC 모두. 끊겨서 닫힌 건 여기로 안 온다
        if (first && !doneSent) {
            doneSent = true;
            send(WelcomeTutorial.Done.INSTANCE);
        }
        super.onClose();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    // =========================
    // 미리보기({@link DevPreview})
    // =========================

    void previewPage(int index) {
        page = index;
    }

    int previewPageIndex() {
        return page;
    }

    int[] previewNext() {
        int[] n = nextButton();
        return new int[]{n[0] + n[2] / 2, n[1] + n[3] / 2};
    }

    int[] previewSkip() {
        int[] s = skipButton();
        return new int[]{s[0] + s[2] / 2, s[1] + s[3] / 2};
    }
}
