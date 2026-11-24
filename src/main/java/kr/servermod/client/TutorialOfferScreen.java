package kr.servermod.client;

import kr.servermod.tutorial.WelcomeTutorial;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import java.util.ArrayList;
import java.util.List;

import static kr.servermod.client.LeafUi.*;

/**
 * 처음 들어오면 "튜토리얼 시작 / 건너뛰기"(11-04 사용자 — 아래 왼쪽 · 오른쪽에 단추). 서버가 {@link WelcomeTutorial.Offer} 를
 * 보내면 월드가 뜨고 열린 창이 없을 때 띄운다. 고르면 {@link WelcomeTutorial.Choice} — 시작하면 서버가 튜토리얼 무대로 보낸다.
 * ESC 는 건너뛰기와 같다(다시 묻지 않는다).
 *
 * <pre>
 *   [ Log Server 에 오신 것을 환영해요!               ]
 *   [ (잎)  설명 몇 줄                                ]
 *   [ [튜토리얼 시작]                     [건너뛰기]  ]
 * </pre>
 */
public final class TutorialOfferScreen extends Screen {

    private static final int W = 270;
    private static final int HEADER = 24;
    private static final int PAD = 7;
    private static final int LINE = 10;
    private static final int BUTTON_W = 100;
    private static final int BUTTON_H = 20;

    /** 월드가 보이고 나서 2초 뒤 — 들어오자마자 화면을 덮지 않게(설명 창과 같다). */
    private static final int IDLE_TICKS = 40;

    private static final List<String> LINES = List.of(
            "튜토리얼 무대에서 상점 · 퀘스트 · 강화 · 시즌패스 · 대결장 같은 우리 서버만의 기능을 직접 해 볼 수 있습니다. 5분쯤 걸립니다.",
            "가지고 있는 물건 · 잎 · 경험치는 맡겨 두었다가 끝나면 그대로 돌려드립니다.",
            "건너뛰면 다시 묻지 않습니다.");

    private static boolean pending;
    private static int idle;

    private final List<List<FormattedCharSequence>> wrapped = new ArrayList<>();
    private boolean sent;
    private int left;
    private int top;
    private int height2;

    TutorialOfferScreen() {
        super(Component.literal("튜토리얼"));
    }

    static void register() {

        ClientPlayNetworking.registerGlobalReceiver(WelcomeTutorial.Offer.TYPE, (payload, context) -> {
            pending = true;
            idle = 0;
        });

        ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {

            if (minecraft.player == null) {
                pending = false;
                return;
            }

            // 개발 클라이언트는 이름이 매번 달라 늘 "처음 온 사람" — 다른 진짜 접속 시험에는 끼어들지 않게(튜토리얼 시험에서만)
            if (!pending || DevPreview.MODE != null && !DevPreview.MODE.startsWith("tutorial")) {
                return;
            }

            if (minecraft.gui.screen() != null) {
                idle = 0;
                return;
            }

            if (++idle >= IDLE_TICKS) {
                minecraft.gui.setScreen(new TutorialOfferScreen());
                pending = false;
            }
        });
    }

    @Override
    protected void init() {
        wrapped.clear();
        int count = 0;
        for (String line : LINES) {
            List<FormattedCharSequence> parts = font.split(Component.literal(line), W - PAD * 2 - 52);
            wrapped.add(parts);
            count += parts.size();
        }
        int text = count * LINE + (LINES.size() - 1) * 4;
        height2 = HEADER + 10 + Math.max(text, 40) + 14 + BUTTON_H + PAD;
        left = (width - W) / 2;
        top = (height - height2) / 2;
    }

    private int[] startButton() {
        return new int[]{left + PAD, top + height2 - PAD - BUTTON_H, BUTTON_W, BUTTON_H};
    }

    private int[] skipButton() {
        return new int[]{left + W - PAD - BUTTON_W, top + height2 - PAD - BUTTON_H, BUTTON_W, BUTTON_H};
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {

        super.extractRenderState(g, mouseX, mouseY, partialTick);

        if (previewMouseX >= 0) {
            mouseX = previewMouseX;
            mouseY = previewMouseY;
        }

        panel(g, left, top, W, height2, HEADER, PAD);
        g.text(font, "Log Server 에 오신 것을 환영합니다!", left + PAD + 2, top + 8, C_TEXT, false);

        int y = top + HEADER + 10;
        box(g, left + PAD + 2, y, 40, 40, 3, C_PANEL_LIGHT, C_CARD_EDGE);
        g.blitSprite(RenderPipelines.GUI_TEXTURED, LEAF, left + PAD + 8, y + 5, 28, 30);

        int tx = left + PAD + 52;
        for (List<FormattedCharSequence> parts : wrapped) {
            for (FormattedCharSequence part : parts) {
                g.text(font, part, tx, y, C_TEXT, false);
                y += LINE;
            }
            y += 4;
        }

        int[] s = startButton();
        drawButton(g, font, s[0], s[1], s[2], s[3], "튜토리얼 시작", BUTTON_ON, inside(mouseX, mouseY, s[0], s[1], s[2], s[3]));
        int[] k = skipButton();
        drawButton(g, font, k[0], k[1], k[2], k[3], "건너뛰기", BUTTON_USED, inside(mouseX, mouseY, k[0], k[1], k[2], k[3]));
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {

        if (event.button() == 0) {
            int[] s = startButton();
            int[] k = skipButton();
            if (inside(event.x(), event.y(), s[0], s[1], s[2], s[3])) {
                click();
                choose(true);
                return true;
            }
            if (inside(event.x(), event.y(), k[0], k[1], k[2], k[3])) {
                click();
                choose(false);
                return true;
            }
        }

        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        // 엔터 = 시작
        if (event.key() == 257 || event.key() == 335) {
            choose(true);
            return true;
        }
        return super.keyPressed(event);
    }

    private void choose(boolean start) {
        if (!sent) {
            sent = true;
            send(new WelcomeTutorial.Choice(start));
        }
        super.onClose();
    }

    /** ESC — 건너뛰기와 같다. */
    @Override
    public void onClose() {
        choose(false);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    // 미리보기({@link DevPreview})
    int[] previewStart() {
        int[] s = startButton();
        return new int[]{s[0] + s[2] / 2, s[1] + s[3] / 2};
    }
}
