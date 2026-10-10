package kr.servermod.client;

import kr.servermod.ServerMod;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ItemStack;

/**
 * 우리 창들이 같이 쓰는 모양 — 잎 색 판·둥근 상자·초록 단추·머리의 내 잎. 상점 창({@link ShopScreen})에서 뺐다(10-10):
 * 퀘스트·추가 강화·부지 창도 상자 창 대신 같은 모양의 창으로 바꾸면서(사용자 "우리가 바꾼 듯이 직접 만들어서").
 * 색·모서리는 여기만 바꾸면 모든 창이 같이 바뀐다.
 */
final class LeafUi {

    // =========================
    // 색 — 잎(초록) 계열
    // =========================

    static final int C_OUTLINE = 0xFF3B5A2B;
    static final int C_PANEL = 0xFFE7EFD9;
    static final int C_PANEL_LIGHT = 0xFFF4F8EC;
    static final int C_PANEL_SHADE = 0xFFCCDAB6;
    static final int C_TAB = 0xFFC3D5AA;
    static final int C_TAB_HOVER = 0xFFD2E1BC;
    static final int C_CARD = 0xFFF8FBF1;
    static final int C_CARD_HOVER = 0xFFFFFFFF;
    static final int C_CARD_EDGE = 0xFFBCCFA2;
    static final int C_TEXT = 0xFF2E3A25;
    static final int C_SUB = 0xFF6E7E60;
    static final int C_BUTTON = 0xFF4E9A37;
    static final int C_BUTTON_HOVER = 0xFF6CC04F;
    static final int C_BUTTON_EDGE = 0xFF2D6620;
    static final int C_BUTTON_SHADE = 0xFF3F822B;
    static final int C_BUTTON_OFF = 0xFFB7C1AA;
    static final int C_BUTTON_OFF_EDGE = 0xFF97A28A;
    static final int C_OFF_TEXT = 0xFFEEF1E8;
    static final int C_WHITE = 0xFFFFFFFF;
    static final int C_TRACK = 0xFFD3E0C0;
    static final int C_THUMB = 0xFF7DA35C;
    static final int C_THUMB_HOVER = 0xFF6A9049;
    static final int C_FADE = 0xA0E7EFD9;
    static final int C_BADGE = 0xE6FFFFFF;
    static final int C_SHADOW = 0x50000000;
    static final int C_PLATE = 0xB0000000;

    static final int C_GOOD = 0xFF3F8F2C;
    static final int C_OK = 0xFFB8901A;
    static final int C_LOW = 0xFFD07A22;
    static final int C_BAD = 0xFFC2443A;

    static final Identifier LEAF = Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "coins/leaf");

    // =========================
    // 단추
    // =========================

    static final int BUTTON_ON = 0;
    static final int BUTTON_OFF = 1;
    /** "사용 중" — 테두리만. */
    static final int BUTTON_USED = 2;

    /** 들어오고 나간 잎이 머리에 떠 있는 시간(틱). */
    static final int DELTA_TICKS = 30;

    /** 미리보기({@link DevPreview})가 마우스 자리를 대신 정할 때(모든 창 같이). 평소엔 -1. */
    static int previewMouseX = -1;
    static int previewMouseY = -1;

    /** 모서리 깎기 — 반지름마다 줄별로 안으로 들이는 칸 수. */
    private static final int[][] INSETS = {{}, {1}, {2, 1}, {3, 1, 1}};

    private LeafUi() {
    }

    // =========================
    // 그리기
    // =========================

    /** 모서리를 깎은 사각형 하나. */
    static void round(GuiGraphicsExtractor g, int x, int y, int w, int h, int r, int color) {

        int[] inset = INSETS[Math.min(r, INSETS.length - 1)];

        for (int i = 0; i < inset.length; i++) {
            g.fill(x + inset[i], y + i, x + w - inset[i], y + i + 1, color);
            g.fill(x + inset[i], y + h - 1 - i, x + w - inset[i], y + h - i, color);
        }

        g.fill(x, y + inset.length, x + w, y + h - inset.length, color);
    }

    /** 테두리 한 칸이 있는 둥근 상자. */
    static void box(GuiGraphicsExtractor g, int x, int y, int w, int h, int r, int fill, int edge) {
        round(g, x, y, w, h, r, edge);
        round(g, x + 1, y + 1, w - 2, h - 2, Math.max(r - 1, 0), fill);
    }

    /** 창 바탕 — 그림자 · 잎 색 판 · 위아래 밝고 어두운 줄 · 머리 아래 구분선. */
    static void panel(GuiGraphicsExtractor g, int left, int top, int w, int h, int header, int pad) {
        round(g, left + 2, top + 3, w, h, 3, C_SHADOW);
        box(g, left, top, w, h, 3, C_PANEL, C_OUTLINE);
        g.fill(left + 3, top + 1, left + w - 3, top + 2, C_PANEL_LIGHT);
        g.fill(left + 3, top + h - 2, left + w - 3, top + h - 1, C_PANEL_SHADE);
        g.fill(left + pad, top + header, left + w - pad, top + header + 1, C_PANEL_SHADE);
    }

    /** 초록 단추 · 꺼진 단추 · "사용 중"(테두리만). 글자가 null 이면 바탕만. */
    static void drawButton(GuiGraphicsExtractor g, Font font, int x, int y, int w, int h, String label, int style,
                           boolean hover) {

        if (style == BUTTON_USED) {
            box(g, x, y, w, h, 2, C_CARD, C_BUTTON);
            if (label != null) {
                g.text(font, label, x + (w - font.width(label)) / 2, y + (h - 8) / 2, C_GOOD, false);
            }
            return;
        }

        boolean on = style == BUTTON_ON;
        int fill = !on ? C_BUTTON_OFF : hover ? C_BUTTON_HOVER : C_BUTTON;
        box(g, x, y, w, h, 2, fill, on ? C_BUTTON_EDGE : C_BUTTON_OFF_EDGE);

        if (on) {
            // 아래쪽 한 줄 어둡게 — 눌리는 단추처럼
            g.fill(x + 2, y + h - 2, x + w - 2, y + h - 1, hover ? C_BUTTON : C_BUTTON_SHADE);
        }

        if (label != null) {
            g.text(font, label, x + (w - font.width(label)) / 2, y + (h - 8) / 2, on ? C_WHITE : C_OFF_TEXT, false);
        }
    }

    /** 머리 오른쪽의 내 잎 — 잎 그림과 숫자. {@code right} 가 숫자 오른쪽 끝. */
    static void drawLeaves(GuiGraphicsExtractor g, Font font, int right, int top, long coins) {
        String text = String.format("%,d", coins);
        int tx = right - font.width(text);
        g.text(font, text, tx, top + 8, C_TEXT, false);
        g.blitSprite(RenderPipelines.GUI_TEXTURED, LEAF, tx - 17, top + 4, 14, 15);
    }

    /**
     * 방금 들어오거나 나간 잎 — 내 잎 바로 아래 작은 칸에 떴다가 살짝 오르며 사라진다.
     *
     * @param right 칸 오른쪽 끝
     * @param y     처음 높이(위로 오르며 사라진다)
     * @param ticks 남은 틱({@link #DELTA_TICKS} 에서 줄어든다)
     */
    static void drawDelta(GuiGraphicsExtractor g, Font font, int right, int y, long delta, int ticks) {

        if (ticks <= 0) {
            return;
        }

        String sign = (delta > 0 ? "+" : "-") + String.format("%,d 잎", Math.abs(delta));
        int alpha = Math.max(8, 255 * ticks / DELTA_TICKS);
        int rise = (DELTA_TICKS - ticks) / 8;
        int w = font.width(sign) + 6;
        int x = right - w;
        int rgb = (delta > 0 ? C_GOOD : C_BAD) & 0xFFFFFF;

        round(g, x, y - rise, w, 11, 1, (Math.min(alpha, 0xE6) << 24) | (C_CARD_HOVER & 0xFFFFFF));
        g.text(font, sign, x + 3, y - rise + 2, (alpha << 24) | rgb, false);
    }

    /** 아이템을 두 배로(32칸). */
    static void drawBig(GuiGraphicsExtractor g, ItemStack stack, int x, int y) {
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(2f, 2f);
        g.item(stack, 0, 0);
        g.pose().popMatrix();
    }

    static void centered(GuiGraphicsExtractor g, Font font, String text, int cx, int y, int color) {
        g.text(font, text, cx - font.width(text) / 2, y, color, false);
    }

    /** 칸에 안 들어가면 뒤를 자르고 "…". */
    static String fit(Font font, String text, int width) {

        if (font.width(text) <= width) {
            return text;
        }

        return font.plainSubstrByWidth(text, Math.max(0, width - font.width("…"))) + "…";
    }

    // =========================
    // 그 밖
    // =========================

    static boolean inside(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    static void send(CustomPacketPayload payload) {
        if (ClientPlayNetworking.canSend(payload.type())) {
            ClientPlayNetworking.send(payload);
        }
    }

    static void click() {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0f));
    }

    static MutableComponent gray(String text) {
        return Component.literal(text).withStyle(ChatFormatting.GRAY);
    }
}
