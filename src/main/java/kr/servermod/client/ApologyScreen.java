package kr.servermod.client;

import kr.servermod.admin.Apology;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

import static kr.servermod.client.LeafUi.*;

/**
 * 사과 보상 창(11-20 사용자 "창으로 1회성 띄우는 게 필요") — 서버가 보상을 준 순간 {@link Apology.Notice} 를 보내면, 열린 창이 없을 때
 * 한 번 띄운다. 여럿이면 하나씩 차례로. 운영자가 {@code /사과보상 <잎>} 을 치면 같은 창이 「미리보기」로 뜬다(잎은 안 줌).
 *
 * <pre>
 *   [ 운영진의 사과 말씀                         ]
 *   [ (잎)  내용 몇 줄                           ]
 *   [ [ 받은 보상    (잎) +100,000 잎          ] ]
 *   [               [ 확인 ]                     ]
 * </pre>
 */
public final class ApologyScreen extends Screen {

    private static final int W = 260;
    private static final int HEADER = 24;
    private static final int PAD = 7;
    private static final int LINE = 10;
    private static final int REWARD_H = 24;
    private static final int BUTTON_W = 90;
    private static final int BUTTON_H = 20;

    /** 월드가 보이고 1초 뒤 — 들어오자마자 화면을 덮지 않게. */
    private static final int IDLE_TICKS = 20;

    private static final ArrayDeque<Apology.Notice> QUEUE = new ArrayDeque<>();
    private static int idle;

    private final Apology.Notice notice;
    private final List<FormattedCharSequence> lines = new ArrayList<>();
    private int left;
    private int top;
    private int height2;

    ApologyScreen(Apology.Notice notice) {
        super(Component.literal("사과 보상"));
        this.notice = notice;
    }

    static void register() {

        ClientPlayNetworking.registerGlobalReceiver(Apology.Notice.TYPE, (payload, context) -> {
            QUEUE.add(payload);
            idle = 0;
        });

        ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {

            if (minecraft.player == null) {
                QUEUE.clear();
                return;
            }

            if (QUEUE.isEmpty()) {
                return;
            }

            if (minecraft.gui.screen() != null) {
                idle = 0;
                return;
            }

            if (++idle >= IDLE_TICKS) {
                idle = 0;
                minecraft.gui.setScreen(new ApologyScreen(QUEUE.poll()));
                minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.PLAYER_LEVELUP, 1.3f, 0.35f));
            }
        });
    }

    @Override
    protected void init() {
        lines.clear();
        lines.addAll(font.split(Component.literal(notice.message()), W - PAD * 2 - 52));
        int text = Math.max(lines.size() * LINE, 40);
        height2 = HEADER + 10 + text + 10 + REWARD_H + 10 + BUTTON_H + PAD;
        left = (width - W) / 2;
        top = (height - height2) / 2;
    }

    private int[] okButton() {
        return new int[]{left + (W - BUTTON_W) / 2, top + height2 - PAD - BUTTON_H, BUTTON_W, BUTTON_H};
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {

        super.extractRenderState(g, mouseX, mouseY, partialTick);

        if (previewMouseX >= 0) {
            mouseX = previewMouseX;
            mouseY = previewMouseY;
        }

        panel(g, left, top, W, height2, HEADER, PAD);
        g.text(font, "운영진의 사과 말씀", left + PAD + 2, top + 8, C_TEXT, false);
        if (notice.preview()) {
            String tag = "미리보기";
            int tw = font.width(tag) + 8;
            box(g, left + W - PAD - tw, top + 5, tw, 13, 2, C_CARD, C_LOW);
            g.text(font, tag, left + W - PAD - tw + 4, top + 8, C_LOW, false);
        }

        int y = top + HEADER + 10;
        box(g, left + PAD + 2, y, 40, 40, 3, C_PANEL_LIGHT, C_CARD_EDGE);
        g.blitSprite(RenderPipelines.GUI_TEXTURED, LEAF, left + PAD + 8, y + 5, 28, 30);

        int tx = left + PAD + 52;
        int ty = y + Math.max(0, (40 - lines.size() * LINE) / 2);
        for (FormattedCharSequence line : lines) {
            g.text(font, line, tx, ty, C_TEXT, false);
            ty += LINE;
        }

        // 받은 보상 — 가운데 카드
        int ry = y + Math.max(lines.size() * LINE, 40) + 10;
        int rx = left + PAD + 2;
        int rw = W - (PAD + 2) * 2;
        box(g, rx, ry, rw, REWARD_H, 3, C_CARD, C_CARD_EDGE);
        g.text(font, notice.preview() ? "받을 보상 (아직 안 줬어요)" : "받은 보상", rx + 8, ry + 8, C_SUB, false);
        String amount = "+" + String.format("%,d", notice.coins()) + " 잎";
        int ax = rx + rw - 8 - font.width(amount);
        g.text(font, amount, ax, ry + 8, C_GOOD, false);
        g.blitSprite(RenderPipelines.GUI_TEXTURED, LEAF, ax - 16, ry + 4, 13, 14);

        int[] ok = okButton();
        drawButton(g, font, ok[0], ok[1], ok[2], ok[3], "확인", BUTTON_ON, inside(mouseX, mouseY, ok[0], ok[1], ok[2], ok[3]));
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (event.button() == 0) {
            int[] ok = okButton();
            if (inside(event.x(), event.y(), ok[0], ok[1], ok[2], ok[3])) {
                click();
                onClose();
                return true;
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        // 엔터 = 확인
        if (event.key() == 257 || event.key() == 335) {
            onClose();
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    /** 미리보기({@link DevPreview}) — 창을 바로 띄운다. */
    static void openNow(Apology.Notice notice) {
        Minecraft.getInstance().gui.setScreen(new ApologyScreen(notice));
    }
}
