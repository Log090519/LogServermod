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

    static int C_OUTLINE = 0xFF3B5A2B;
    static int C_PANEL = 0xFFE7EFD9;
    static int C_PANEL_LIGHT = 0xFFF4F8EC;
    static int C_PANEL_SHADE = 0xFFCCDAB6;
    static int C_TAB = 0xFFC3D5AA;
    static int C_TAB_HOVER = 0xFFD2E1BC;
    static int C_CARD = 0xFFF8FBF1;
    static int C_CARD_HOVER = 0xFFFFFFFF;
    static int C_CARD_EDGE = 0xFFBCCFA2;
    static int C_TEXT = 0xFF2E3A25;
    static int C_SUB = 0xFF6E7E60;
    static int C_BUTTON = 0xFF4E9A37;
    static int C_BUTTON_HOVER = 0xFF6CC04F;
    static int C_BUTTON_EDGE = 0xFF2D6620;
    static int C_BUTTON_SHADE = 0xFF3F822B;
    static int C_BUTTON_OFF = 0xFFB7C1AA;
    static int C_BUTTON_OFF_EDGE = 0xFF97A28A;
    static int C_OFF_TEXT = 0xFFEEF1E8;
    static int C_WHITE = 0xFFFFFFFF;
    static int C_TRACK = 0xFFD3E0C0;
    static int C_THUMB = 0xFF7DA35C;
    static int C_THUMB_HOVER = 0xFF6A9049;
    static int C_FADE = 0xA0E7EFD9;
    static int C_BADGE = 0xE6FFFFFF;
    static int C_SHADOW = 0x50000000;
    static int C_PLATE = 0xB0000000;

    static int C_GOOD = 0xFF3F8F2C;
    static int C_OK = 0xFFB8901A;
    static int C_LOW = 0xFFD07A22;
    static int C_BAD = 0xFFC2443A;

    // 그라데이션 · 틀(1.5.0 창 색감 — 11-11 사용자 "초록 + 연한 갈색 그라데이션", 시안 B · C 를 게임에서 비교 중).
    // 기본값이면 예전 그대로(단색, 틀 없음, 머리 줄 없음).
    /** 창 바탕 아래쪽 색 — 위 {@link #C_PANEL} 에서 여기로. */
    static int C_PANEL_BOTTOM = C_PANEL;
    /** 카드 아래쪽 색 — 위 {@link #C_CARD} 에서 여기로. */
    static int C_CARD_BOTTOM = C_CARD;
    /** 나무 틀(0 이면 없음) 위 · 아래 색. */
    static int C_FRAME = 0;
    static int C_FRAME_BOTTOM = 0;
    /** 창 바깥 얇은 나무 테두리(11-11 사용자 "C안으로, B안 테두리를 조금 더 바깥쪽에 얇게") — 테두리 · 나무 위 · 아래(0 이면 없음). */
    static int C_RING_EDGE = 0;
    static int C_RING_TOP = 0;
    static int C_RING_BOTTOM = 0;
    /** 머리 줄(탭 · 제목 줄) 위 · 아래 색(0 이면 없음). */
    static int C_HEAD_TOP = 0;
    static int C_HEAD_BOTTOM = 0;

    /** 지금 입힌 색 이름("b" · "c", 기본은 null). */
    static String theme;

    // 인벤토리 칸(11-20 사용자 "기본 GUI 시인성이 안 좋다는 이야기 — 인벤토리 GUI"): 크림색 칸 위에선 흰 개수 글씨 · 유리 · 철괴처럼
    // 밝은 아이템이 묻혔다. 칸 바탕 · 아래쪽 · 테두리 · 안쪽 위왼쪽 그늘 · 아래오른쪽 빛(0 이면 안 그림). {@link #slotStyle}
    static int C_SLOT;
    static int C_SLOT_BOTTOM;
    static int C_SLOT_EDGE;
    static int C_SLOT_SHADOW;
    static int C_SLOT_SHINE;
    /** 지금 칸 모양 이름. */
    static String slotStyle;

    // 11-11 사용자 "C안으로 … 이대로 정해" — C안(초록 바탕 → 노란 갈색, 갈색 카드) + 바깥 얇은 나무 테두리가 기본(1.5.0).
    // 위 필드의 처음 값은 예전(1.4.x) 연한 잎 색 — 미리보기에서 -Dservermod.theme=old 로 볼 수 있다.
    static {
        theme(System.getProperty("servermod.theme", "c"));
        slotStyle(System.getProperty("servermod.slot", "cream"));
    }

    /**
     * 인벤토리 칸 색 — 미리보기에서 바꿔 비교한다({@code -Dservermod.slot=…}).
     * <ul>
     *   <li>cream — 1.5.0 C안 카드 색(연한 갈색), 지금 배포된 것</li>
     *   <li>wood — 짙은 나무 갈색, 안쪽이 파인 칸</li>
     *   <li>moss — 짙은 이끼 초록, 안쪽이 파인 칸</li>
     *   <li>stone — 바닐라 회색 칸(아이템 그림이 원래 이 바탕에 맞춰 그려졌다)</li>
     * </ul>
     */
    static void slotStyle(String name) {
        slotStyle = name;
        switch (name) {
            case "wood" -> {
                C_SLOT = 0xFF8A6E4B; C_SLOT_BOTTOM = 0xFF7B6142; C_SLOT_EDGE = 0xFF4A3519;
                C_SLOT_SHADOW = 0xFF5E4A2E; C_SLOT_SHINE = 0xFFB59872;
            }
            case "moss" -> {
                C_SLOT = 0xFF6A8C55; C_SLOT_BOTTOM = 0xFF5E7E4B; C_SLOT_EDGE = 0xFF2F4A22;
                C_SLOT_SHADOW = 0xFF46613A; C_SLOT_SHINE = 0xFF97B57F;
            }
            case "stone" -> {
                C_SLOT = 0xFF8B8B8B; C_SLOT_BOTTOM = 0xFF8B8B8B; C_SLOT_EDGE = 0xFF4A4A4A;
                C_SLOT_SHADOW = 0xFF373737; C_SLOT_SHINE = 0xFFFFFFFF;
            }
            default -> {
                slotStyle = "cream";
                C_SLOT = C_CARD; C_SLOT_BOTTOM = C_CARD_BOTTOM; C_SLOT_EDGE = C_CARD_EDGE;
                C_SLOT_SHADOW = 0; C_SLOT_SHINE = 0;
            }
        }
    }

    /** 색을 입힌다 — 기본은 "c"(1.5.0). 미리보기는 {@code -Dservermod.theme=b|c|old} 로 바꿔 본다("old" = 예전 그대로). */
    static void theme(String name) {
        theme = name;
        if ("b".equals(name)) {
            // B · 나무 틀에 초록 머리 줄 — 몸통은 연한 갈색
            C_OUTLINE = 0xFF6E4F2B; C_FRAME = 0xFFC99D63; C_FRAME_BOTTOM = 0xFFA87C47;
            C_PANEL = 0xFFF5EEDC; C_PANEL_BOTTOM = 0xFFE8D8B6; C_PANEL_LIGHT = 0xFFFFF9EA; C_PANEL_SHADE = 0xFFCDB58A;
            C_HEAD_TOP = 0xFFA9D08A; C_HEAD_BOTTOM = 0xFF86BC62;
            C_TAB = 0xFFE9DCBC; C_TAB_HOVER = 0xFFF3E8CC;
            C_CARD = 0xFFFFFDF6; C_CARD_BOTTOM = 0xFFFFFDF6; C_CARD_HOVER = 0xFFFFFFFF; C_CARD_EDGE = 0xFFC9AF80;
            C_TEXT = 0xFF33281A; C_SUB = 0xFF76643F;
            C_BUTTON = 0xFF4C9634; C_BUTTON_HOVER = 0xFF66B04A; C_BUTTON_EDGE = 0xFF2C6020; C_BUTTON_SHADE = 0xFF3B7B28;
            C_BUTTON_OFF = 0xFFD6CAB0; C_BUTTON_OFF_EDGE = 0xFFB5A684; C_OFF_TEXT = 0xFF7A6A4A;
            C_TRACK = 0xFFDCCBA6; C_THUMB = 0xFF8C6C42; C_THUMB_HOVER = 0xFF6E4F2B; C_FADE = 0xA0F5EEDC;
        } else if ("c".equals(name)) {
            // C · 초록 바탕(짙은 초록 → 노란 갈색)에 갈색 카드
            C_OUTLINE = 0xFF2F4A22;
            C_PANEL = 0xFF8FBC6B; C_PANEL_BOTTOM = 0xFFD9D2A4; C_PANEL_LIGHT = 0xFFB2D592; C_PANEL_SHADE = 0xFF5E8A44;
            C_TAB = 0xFFE9DCBC; C_TAB_HOVER = 0xFFF4EAD0;
            C_CARD = 0xFFF6ECD5; C_CARD_BOTTOM = 0xFFE9D6B0; C_CARD_HOVER = 0xFFFFF8E6; C_CARD_EDGE = 0xFF9C7F52;
            C_TEXT = 0xFF2A2012; C_SUB = 0xFF5A4A2E;
            C_BUTTON = 0xFF3B8529; C_BUTTON_HOVER = 0xFF52A23C; C_BUTTON_EDGE = 0xFF1F4F14; C_BUTTON_SHADE = 0xFF2E6C1F;
            C_BUTTON_OFF = 0xFFC9BC9E; C_BUTTON_OFF_EDGE = 0xFF9C8E70; C_OFF_TEXT = 0xFF5F543F;
            C_TRACK = 0xFFE3D6B4; C_THUMB = 0xFF2F6B1F; C_THUMB_HOVER = 0xFF1F4F14; C_FADE = 0xA0E9DCBC;
            C_RING_EDGE = 0xFF5A3F20; C_RING_TOP = 0xFFD2A86C; C_RING_BOTTOM = 0xFFA87C47;
        }
        // 크림 칸은 카드 색을 따라가므로 색을 바꾸면 다시
        if (slotStyle != null) {
            slotStyle(slotStyle);
        }
    }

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

    /** 테두리 한 칸이 있는 둥근 상자. 바탕이 창 · 카드 색이면 그 아래쪽 색으로 그라데이션(정해 둔 경우). */
    static void box(GuiGraphicsExtractor g, int x, int y, int w, int h, int r, int fill, int edge) {
        round(g, x, y, w, h, r, edge);
        round(g, x + 1, y + 1, w - 2, h - 2, Math.max(r - 1, 0), fill);
        int bottom = fill == C_PANEL ? C_PANEL_BOTTOM : fill == C_CARD ? C_CARD_BOTTOM : fill;
        if (bottom != fill && h > 6) {
            g.fillGradient(x + 2, y + 2, x + w - 2, y + h - 2, fill, bottom);
        }
    }

    /**
     * 아이템 칸 하나 — 둥근 테두리 · 바탕(아래로 그라데이션) · 안쪽 위왼쪽 그늘과 아래오른쪽 빛(바닐라 칸처럼 파여 보이게, 정해 둔 경우).
     */
    static void slot(GuiGraphicsExtractor g, int x, int y, int w, int h, int edge) {
        round(g, x, y, w, h, 2, edge);
        round(g, x + 1, y + 1, w - 2, h - 2, 1, C_SLOT);
        if (C_SLOT_BOTTOM != C_SLOT) {
            g.fillGradient(x + 2, y + 2, x + w - 2, y + h - 2, C_SLOT, C_SLOT_BOTTOM);
        }
        if (C_SLOT_SHADOW != 0) {
            g.fill(x + 2, y + 1, x + w - 2, y + 2, C_SLOT_SHADOW);
            g.fill(x + 1, y + 2, x + 2, y + h - 2, C_SLOT_SHADOW);
        }
        if (C_SLOT_SHINE != 0) {
            g.fill(x + 2, y + h - 2, x + w - 2, y + h - 1, C_SLOT_SHINE);
            g.fill(x + w - 2, y + 2, x + w - 1, y + h - 2, C_SLOT_SHINE);
        }
    }

    /** 창 바깥 얇은 나무 테두리 — 창 테두리에서 한 칸 띄우지 않고 바로 바깥에 나무 두 칸 + 짙은 갈색 한 칸. 정해 둔 색이 없으면 안 그림. */
    static void ring(GuiGraphicsExtractor g, int left, int top, int w, int h) {
        if (C_RING_EDGE == 0) {
            return;
        }
        round(g, left - 3, top - 3, w + 6, h + 6, 3, C_RING_EDGE);
        round(g, left - 2, top - 2, w + 4, h + 4, 3, C_RING_TOP);
        g.fillGradient(left - 2, top + 1, left + w + 2, top + h - 1, C_RING_TOP, C_RING_BOTTOM);
        round(g, left - 2, top + h - 2, w + 4, 4, 2, C_RING_BOTTOM);
    }

    /** 창 바탕 — 그림자 · 잎 색 판 · 위아래 밝고 어두운 줄 · 머리 아래 구분선. */
    static void panel(GuiGraphicsExtractor g, int left, int top, int w, int h, int header, int pad) {
        round(g, left + 2, top + 3, w, h, 3, C_SHADOW);
        ring(g, left, top, w, h);
        box(g, left, top, w, h, 3, C_PANEL, C_OUTLINE);
        if (C_FRAME != 0) {
            // 나무 틀 — 바깥 세 칸, 안쪽은 바탕 그라데이션
            g.fillGradient(left + 1, top + 1, left + w - 1, top + h - 1, C_FRAME, C_FRAME_BOTTOM);
            g.fill(left + 3, top + 3, left + w - 3, top + h - 3, C_OUTLINE);
            g.fillGradient(left + 4, top + 4, left + w - 4, top + h - 4, C_PANEL, C_PANEL_BOTTOM);
        }
        if (C_HEAD_TOP != 0) {
            int inset = C_FRAME != 0 ? 4 : 2;
            g.fillGradient(left + inset, top + inset, left + w - inset, top + header, C_HEAD_TOP, C_HEAD_BOTTOM);
            g.fill(left + inset, top + header, left + w - inset, top + header + 1, C_BUTTON_EDGE);
        }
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
