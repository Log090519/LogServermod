package kr.servermod.client;

import kr.servermod.ServerMod;
import kr.servermod.story.StoryBook;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.util.List;

import static kr.servermod.client.LeafUi.*;

/**
 * 이야기 물건 창(10-29 프롤로그) — 지도 · 일기장을 우클릭하면 서버가 연다({@link StoryBook}). 보기만 한다.
 *
 * <ul>
 *   <li>지도: 낡은 지도 그림 위에 기호 12개. 풀린 단서는 빨간 점선 고리. 기호에 마우스를 올리거나 누르면 아래 칸에 그 단서 —
 *       안 풀린 건 "아직 무슨 뜻을 의미하는 지는 모르겠다."(사용자 문구)</li>
 *   <li>일기장: 젖은 한 장(사용자 수정본 그림 그대로)</li>
 * </ul>
 * 그림은 {@code tools/story/make_textures.sh} 가 만든다. 기호 자리 {@link #CLUE_AT} 는 {@code tools/story/textures.html} 의 C 와 같다.
 * 창 크기는 화면에 맞춰 늘고 준다(GUI 배율 4 의 1080p 에서도 들어가게).
 */
public final class StoryBookScreen extends Screen {

    private static final Identifier MAP = Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "textures/gui/story/map.png");
    private static final Identifier SYMBOLS = Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "textures/gui/story/symbols.png");
    private static final Identifier DIARY = Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "textures/gui/story/diary.png");
    /** 2장 낯선 지도(3번 캠프를 치려는 그림) — tools/story/make_attack_map.sh. */
    private static final Identifier ATTACK = Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "textures/gui/story/attack_map.png");
    private static final int ATTACK_TEX_W = 1360;
    private static final int ATTACK_TEX_H = 840;

    private static final int MAP_TEX_W = 1360;
    private static final int MAP_TEX_H = 840;
    /** 지도 그림의 단위(680 × 420). */
    private static final float MAP_UNITS_W = 680F;
    private static final float MAP_UNITS_H = 420F;
    private static final int SYMBOL_CELL = 192;
    private static final int SYMBOL_TEX_W = 2688;
    /** 기호 칸 하나 = 지도 단위 48(기호 28 · 고리 지름 40). */
    private static final float CELL_UNITS = 48F;
    private static final int RING = 12;
    private static final int GLOW = 13;
    private static final int DIARY_TEX_W = 1080;
    private static final int DIARY_TEX_H = 995;

    private static final int[][] CLUE_AT = {{548, 322}, {462, 340}, {386, 294}, {298, 328}, {212, 294}, {128, 244},
            {214, 190}, {318, 210}, {424, 172}, {524, 122}, {392, 84}, {186, 76}};

    private static final String LOCKED = "아직 무슨 뜻을 의미하는 지는 모르겠다.";

    private static final int HEADER = 20;
    private static final int PAD = 8;
    private static final int DETAIL = 30;

    private final int kind;
    private final List<StoryBook.Clue> clues;
    private int selected;

    private int left;
    private int top;
    private int w;
    private int h;
    private int mapW;
    private int mapH;

    StoryBookScreen(StoryBook.Payload payload) {
        super(Component.literal(payload.kind() == StoryBook.MAP ? "미상의 지도" : payload.kind() == StoryBook.ATTACK ? "낯선 지도" : "젖은 일기장"));
        kind = payload.kind();
        clues = payload.clues();
    }

    static void register() {
        ClientPlayNetworking.registerGlobalReceiver(StoryBook.Payload.TYPE, (payload, context) ->
                Minecraft.getInstance().gui.setScreen(new StoryBookScreen(payload)));
    }

    @Override
    protected void init() {
        if (kind == StoryBook.MAP) {
            mapH = Math.min(260, height - 16 - HEADER - DETAIL - PAD * 3);
            mapW = Math.round(mapH * MAP_UNITS_W / MAP_UNITS_H);
            if (mapW > width - 32) {
                mapW = width - 32;
                mapH = Math.round(mapW * MAP_UNITS_H / MAP_UNITS_W);
            }
            w = mapW + PAD * 2;
            h = HEADER + mapH + PAD + DETAIL + PAD;
        } else {
            int texW = kind == StoryBook.ATTACK ? ATTACK_TEX_W : DIARY_TEX_W;
            int texH = kind == StoryBook.ATTACK ? ATTACK_TEX_H : DIARY_TEX_H;
            h = Math.min(kind == StoryBook.ATTACK ? 280 : 320, height - 16);
            w = Math.round(h * (float) texW / texH);
            if (w > width - 16) {
                w = width - 16;
                h = Math.round(w * (float) texH / texW);
            }
        }
        left = (width - w) / 2;
        top = (height - h) / 2;
    }

    private float scale() {
        return mapW / MAP_UNITS_W;
    }

    private int mapX() {
        return left + PAD;
    }

    private int mapY() {
        return top + HEADER;
    }

    /** 이 기호 위에 마우스가 있는지 — 고리 반지름만큼. */
    private int clueAt(double mx, double my) {
        float s = scale();
        for (int i = 0; i < CLUE_AT.length && i < clues.size(); i++) {
            double dx = mx - (mapX() + CLUE_AT[i][0] * s);
            double dy = my - (mapY() + CLUE_AT[i][1] * s);
            double r = (i == 11 ? 30 : 20) * s;
            if (dx * dx + dy * dy <= r * r) {
                return i;
            }
        }
        return -1;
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

        if (kind == StoryBook.ATTACK) {
            g.blit(RenderPipelines.GUI_TEXTURED, ATTACK, left, top, 0, 0, w, h, ATTACK_TEX_W, ATTACK_TEX_H, ATTACK_TEX_W, ATTACK_TEX_H);
            return;
        }
        if (kind != StoryBook.MAP) {
            g.blit(RenderPipelines.GUI_TEXTURED, DIARY, left, top, 0, 0, w, h, DIARY_TEX_W, DIARY_TEX_H, DIARY_TEX_W, DIARY_TEX_H);
            return;
        }

        panel(g, left, top, w, h, HEADER, PAD);
        g.text(font, "미상의 지도", left + PAD + 2, top + 6, C_TEXT, false);
        long open = clues.stream().filter(StoryBook.Clue::unlocked).count();
        String count = "풀린 단서 " + open + "/" + clues.size();
        g.text(font, count, left + w - PAD - 2 - font.width(count), top + 6, C_SUB, false);

        g.blit(RenderPipelines.GUI_TEXTURED, MAP, mapX(), mapY(), 0, 0, mapW, mapH, MAP_TEX_W, MAP_TEX_H, MAP_TEX_W, MAP_TEX_H);

        int hover = clueAt(mouseX, mouseY);
        float s = scale();
        for (int i = 0; i < CLUE_AT.length && i < clues.size(); i++) {
            float big = i == 11 ? 52F / 28F : 1F;
            int cx = Math.round(mapX() + CLUE_AT[i][0] * s);
            int cy = Math.round(mapY() + CLUE_AT[i][1] * s);
            int size = Math.round(CELL_UNITS * s * big);
            if (i == selected || i == hover) {
                symbol(g, GLOW, cx, cy, Math.round(CELL_UNITS * s * (i == 11 ? 1.4F : 1F)));
            }
            symbol(g, i, cx, cy, size);
            if (clues.get(i).unlocked()) {
                symbol(g, RING, cx, cy, Math.round(CELL_UNITS * s * (i == 11 ? 1.5F : 1F)));
            }
        }

        drawDetail(g, hover >= 0 ? hover : selected);
    }

    private void symbol(GuiGraphicsExtractor g, int cell, int cx, int cy, int size) {
        g.blit(RenderPipelines.GUI_TEXTURED, SYMBOLS, cx - size / 2, cy - size / 2, cell * SYMBOL_CELL, 0, size, size,
                SYMBOL_CELL, SYMBOL_CELL, SYMBOL_TEX_W, SYMBOL_CELL);
    }

    private void drawDetail(GuiGraphicsExtractor g, int i) {
        if (i < 0 || i >= clues.size()) {
            return;
        }
        StoryBook.Clue clue = clues.get(i);
        int x = left + PAD;
        int y = top + HEADER + mapH + PAD;
        box(g, x, y, mapW, DETAIL, 2, C_CARD, C_CARD_EDGE);
        box(g, x + 3, y + 3, DETAIL - 6, DETAIL - 6, 2, 0xFFE4CF9F, 0xFFB89A68);
        symbol(g, i, x + DETAIL / 2, y + DETAIL / 2, DETAIL - 4);
        int tx = x + DETAIL + 4;
        int room = mapW - DETAIL - 8;
        g.text(font, fit(font, "단서 " + (i + 1) + " · " + clue.shape(), room), tx, y + 5, C_TEXT, false);
        g.text(font, fit(font, clue.unlocked() ? clue.meaning() : LOCKED, room), tx, y + 17, clue.unlocked() ? C_GOOD : C_SUB, false);
    }

    // =========================
    // 누르기
    // =========================

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (kind == StoryBook.MAP && event.button() == 0) {
            int i = clueAt(event.x(), event.y());
            if (i >= 0) {
                click();
                selected = i;
                return true;
            }
        }
        return super.mouseClicked(event, doubleClick);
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

    /** 미리보기({@link DevPreview}) — 이 단서 기호의 화면 자리(마우스를 올린 것처럼 찍을 때). */
    int[] cluePoint(int i) {
        float s = scale();
        return new int[]{Math.round(mapX() + CLUE_AT[i][0] * s), Math.round(mapY() + CLUE_AT[i][1] * s)};
    }
}
