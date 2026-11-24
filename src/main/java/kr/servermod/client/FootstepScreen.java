package kr.servermod.client;

import kr.servermod.ServerMod;
import kr.servermod.cosmetic.FootstepActionPayload;
import kr.servermod.cosmetic.FootstepEffect;
import kr.servermod.cosmetic.FootstepWindowPayload;
import kr.servermod.pass.SeasonPass;
import kr.servermod.pass.WinterCosmetics;
import kr.servermod.pass.WinterFootstep;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

import static kr.servermod.client.LeafUi.*;

/**
 * 발자국 창 — 걸을 때 발밑에 남는 모양을 고르고 켜고 끈다(10-11 사용자: 상자 창 대신 직접 그린 창, "발자국 부적" → "발자국").
 * 인벤토리 화면의 발자국 단추로 연다.
 *
 * <pre>
 *   [발자국                                        (켜짐 ●)]
 *   [상점 모양                                              ]
 *   [하트 ][음표 ][벚꽃잎][반짝이][눈송이]                     ← 고른 것은 노란 바탕
 *   [   불꽃 ][영혼 불꽃][별빛 ][반딧불]
 *   [시즌패스                                               ]
 *   [눈 장화 자국][북극여우 발바닥][펭귄 발][순록 발굽]         ← 안 받은 것은 흐리게 "N단계 (유료)"
 *   [(안 샀으면) 발자국이 없어요 — 상점의 특수 아이템에서 50,000 잎]
 * </pre>
 *
 * <p>값은 서버가 보낸다({@link FootstepWindowPayload}) — 모양 목록은 공용 코드에서 읽는다. 누를 때마다 새 값이 오면 그
 * 자리에서 바꿔 그린다. 안 샀거나 안 받은 칸은 눌러도 보내지 않고 말풍선으로 알려 준다(서버도 다시 본다).
 * 모양 확인은 {@link DevPreview} 의 {@code footstep}, 진짜 접속은 {@code footsteplive}.
 */
public final class FootstepScreen extends Screen {

    // =========================
    // 크기 (GUI 픽셀)
    // =========================

    private static final int W = 300;
    private static final int H = 188;
    private static final int HEADER = 24;
    private static final int PAD = 7;
    private static final int GAP = 4;
    private static final int CARD_W = 54;
    private static final int CARD_H = 34;
    private static final int SEASON_W = 68;
    private static final int TOGGLE_W = 52;
    private static final int TOGGLE_H = 13;
    /** 한 줄에 놓는 상점 모양 수. */
    private static final int PER_ROW = 5;

    /** 고른 칸 바탕. */
    private static final int C_SELECT = 0xFFFFF4B0;

    private int session;
    private boolean owned;
    private boolean on;
    private String selected = "";
    private int seasonOwned;
    private long price;

    private int left;
    private int top;

    FootstepScreen(FootstepWindowPayload payload) {
        super(Component.literal("발자국"));
        apply(payload);
    }

    /** 서버가 보낸 창 내용을 받는다 — 새 창을 열거나, 열려 있는 창을 바꾼다. */
    static void register() {
        ClientPlayNetworking.registerGlobalReceiver(FootstepWindowPayload.TYPE, (payload, context) -> {

            Minecraft minecraft = Minecraft.getInstance();

            if (minecraft.gui.screen() instanceof FootstepScreen open
                    && (payload.open() || open.session == payload.session())) {
                open.update(payload);
            } else if (payload.open()) {
                minecraft.gui.setScreen(new FootstepScreen(payload));
            }
        });
    }

    void update(FootstepWindowPayload payload) {
        apply(payload);
    }

    private void apply(FootstepWindowPayload payload) {
        session = payload.session();
        owned = payload.owned();
        on = payload.on();
        selected = payload.selected();
        seasonOwned = payload.seasonOwned();
        price = payload.price();
    }

    @Override
    protected void init() {
        left = (width - W) / 2;
        top = (height - H) / 2;
    }

    // =========================
    // 자리
    // =========================

    private int[] toggle() {
        return new int[]{left + W - PAD - TOGGLE_W, top + 6, TOGGLE_W, TOGGLE_H};
    }

    /** 상점 모양 칸 {x, y, w, h} — 5개씩, 둘째 줄은 가운데로. */
    private int[] shapeCard(int index) {
        int row = index / PER_ROW;
        int col = index % PER_ROW;
        int count = Math.min(PER_ROW, FootstepEffect.values().length - row * PER_ROW);
        int rowWidth = count * CARD_W + (count - 1) * GAP;
        int x0 = left + PAD + (W - PAD * 2 - rowWidth) / 2;
        return new int[]{x0 + col * (CARD_W + GAP), top + HEADER + 18 + row * (CARD_H + GAP), CARD_W, CARD_H};
    }

    private int seasonLabelY() {
        int rows = (FootstepEffect.values().length + PER_ROW - 1) / PER_ROW;
        return top + HEADER + 18 + rows * (CARD_H + GAP) + 3;
    }

    /** 시즌패스 발도장 칸 {x, y, w, h}. */
    private int[] seasonCard(int index) {
        int count = WinterFootstep.values().length;
        int rowWidth = count * SEASON_W + (count - 1) * GAP;
        int x0 = left + PAD + (W - PAD * 2 - rowWidth) / 2;
        return new int[]{x0 + index * (SEASON_W + GAP), seasonLabelY() + 12, SEASON_W, CARD_H};
    }

    private boolean ownsSeason(int index) {
        return (seasonOwned & (1 << index)) != 0;
    }

    private static int tier(WinterFootstep step) {
        return SeasonPass.tierOf(WinterCosmetics.Kind.FOOTSTEP, step);
    }

    /** 시즌패스 발도장의 실제 발자국 그림(GUI 칸) — 바닥에 찍히는 그림과 같다({@code tools/footprint/draw.py}). */
    static Identifier footprintSprite(String id) {
        return Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "footprint/" + id);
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
        g.text(font, "발자국", left + PAD + 2, top + 8, C_TEXT, false);
        drawToggle(g, mouseX, mouseY);

        g.text(font, "상점 모양", left + PAD + 2, top + HEADER + 6, C_SUB, false);
        FootstepEffect[] effects = FootstepEffect.values();
        for (int i = 0; i < effects.length; i++) {
            int[] c = shapeCard(i);
            drawCard(g, c, new ItemStack(effects[i].icon()), null, effects[i].displayName(), null,
                    effects[i].id().equals(selected), !owned, inside(mouseX, mouseY, c[0], c[1], c[2], c[3]));
        }

        g.text(font, "시즌패스", left + PAD + 2, seasonLabelY(), C_SUB, false);
        WinterFootstep[] steps = WinterFootstep.values();
        for (int i = 0; i < steps.length; i++) {
            int[] c = seasonCard(i);
            boolean have = ownsSeason(i);
            drawCard(g, c, null, footprintSprite(steps[i].id()), steps[i].displayName(),
                    have ? null : tier(steps[i]) + "단계 (유료)", steps[i].id().equals(selected), !have || !owned,
                    inside(mouseX, mouseY, c[0], c[1], c[2], c[3]));
        }

        if (!owned) {
            centered(g, font, String.format("발자국이 없습니다. 상점 특수 아이템에서 %,d 잎에 살 수 있습니다", price),
                    left + W / 2, seasonCard(0)[1] + CARD_H + 6, C_BAD);
        }

        tooltips(g, mouseX, mouseY);
    }

    /** 머리 오른쪽 켜짐/꺼짐 — 안 샀으면 "잠김". */
    private void drawToggle(GuiGraphicsExtractor g, int mouseX, int mouseY) {

        int[] t = toggle();

        if (!owned) {
            box(g, t[0], t[1], t[2], t[3], 2, C_BUTTON_OFF, C_BUTTON_OFF_EDGE);
            centered(g, font, "잠김", t[0] + t[2] / 2, t[1] + 3, C_OFF_TEXT);
            return;
        }

        boolean hover = inside(mouseX, mouseY, t[0], t[1], t[2], t[3]);
        int fill = on ? (hover ? C_BUTTON_HOVER : C_BUTTON) : (hover ? C_TAB_HOVER : C_BUTTON_OFF);
        box(g, t[0], t[1], t[2], t[3], 2, fill, on ? C_BUTTON_EDGE : C_BUTTON_OFF_EDGE);

        // 동그란 손잡이 — 켜지면 오른쪽, 꺼지면 왼쪽
        int knob = TOGGLE_H - 4;
        int kx = on ? t[0] + t[2] - knob - 2 : t[0] + 2;
        round(g, kx, t[1] + 2, knob, knob, 2, C_WHITE);

        String label = on ? "켜짐" : "꺼짐";
        int textX = on ? t[0] + 5 : t[0] + t[2] - 5 - font.width(label);
        g.text(font, label, textX, t[1] + 3, on ? C_WHITE : C_OFF_TEXT, false);
    }

    /**
     * 모양 한 칸 — 아이콘(아이템, 시즌패스 발도장은 발자국 그림) · 이름. 고른 것은 노란 바탕, 못 쓰는 것은 흐리게
     * (lockLabel 이 있으면 이름 대신).
     */
    private void drawCard(GuiGraphicsExtractor g, int[] c, ItemStack icon, Identifier sprite, String name,
                          String lockLabel, boolean chosen, boolean locked, boolean hover) {

        int fill = chosen ? C_SELECT : hover && !locked ? C_CARD_HOVER : C_CARD;
        box(g, c[0], c[1], c[2], c[3], 2, fill, chosen ? C_OUTLINE : C_CARD_EDGE);
        if (sprite != null) {
            g.blitSprite(RenderPipelines.GUI_TEXTURED, sprite, c[0] + (c[2] - 16) / 2, c[1] + 4, 16, 16);
        } else {
            g.item(icon, c[0] + (c[2] - 16) / 2, c[1] + 4);
        }

        if (locked) {
            g.fill(c[0] + 1, c[1] + 1, c[0] + c[2] - 1, c[1] + 21, C_FADE);
        }

        String label = lockLabel != null ? lockLabel : name;
        centered(g, font, fit(font, label, c[2] - 4), c[0] + c[2] / 2, c[1] + 23, locked ? C_SUB : C_TEXT);
    }

    private void tooltips(GuiGraphicsExtractor g, int mouseX, int mouseY) {

        int[] t = toggle();
        if (owned && inside(mouseX, mouseY, t[0], t[1], t[2], t[3])) {
            g.setTooltipForNextFrame(font, Component.literal(on ? "누르면 꺼집니다" : "누르면 켜집니다"), mouseX, mouseY);
            return;
        }

        FootstepEffect[] effects = FootstepEffect.values();
        for (int i = 0; i < effects.length; i++) {
            int[] c = shapeCard(i);
            if (inside(mouseX, mouseY, c[0], c[1], c[2], c[3])) {
                List<Component> lines = new ArrayList<>();
                lines.add(Component.literal(effects[i].displayName()));
                lines.add(!owned ? gray("발자국을 사면 고를 수 있습니다")
                        : effects[i].id().equals(selected) ? Component.literal("선택됨").withStyle(ChatFormatting.GREEN)
                        : gray("누르면 이걸로 바꿉니다"));
                g.setComponentTooltipForNextFrame(font, lines, mouseX, mouseY);
                return;
            }
        }

        WinterFootstep[] steps = WinterFootstep.values();
        for (int i = 0; i < steps.length; i++) {
            int[] c = seasonCard(i);
            if (inside(mouseX, mouseY, c[0], c[1], c[2], c[3])) {
                List<Component> lines = new ArrayList<>();
                lines.add(Component.literal(steps[i].displayName()).withStyle(ChatFormatting.AQUA));
                lines.add(!ownsSeason(i)
                        ? Component.literal("시즌패스 " + tier(steps[i]) + "단계 (유료)").withStyle(ChatFormatting.GOLD)
                        : !owned ? gray("발자국을 사면 쓸 수 있습니다")
                        : steps[i].id().equals(selected) ? Component.literal("선택됨").withStyle(ChatFormatting.GREEN)
                        : gray("누르면 이걸로 바꿉니다"));
                g.setComponentTooltipForNextFrame(font, lines, mouseX, mouseY);
                return;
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

        int[] t = toggle();
        if (owned && inside(mx, my, t[0], t[1], t[2], t[3])) {
            send(FootstepActionPayload.of(session, FootstepActionPayload.TOGGLE, 0));
            click();
            return true;
        }

        FootstepEffect[] effects = FootstepEffect.values();
        for (int i = 0; i < effects.length; i++) {
            int[] c = shapeCard(i);
            if (inside(mx, my, c[0], c[1], c[2], c[3])) {
                if (owned && !effects[i].id().equals(selected)) {
                    send(FootstepActionPayload.of(session, FootstepActionPayload.EFFECT, i));
                    click();
                }
                return true;
            }
        }

        WinterFootstep[] steps = WinterFootstep.values();
        for (int i = 0; i < steps.length; i++) {
            int[] c = seasonCard(i);
            if (inside(mx, my, c[0], c[1], c[2], c[3])) {
                if (owned && ownsSeason(i) && !steps[i].id().equals(selected)) {
                    send(FootstepActionPayload.of(session, FootstepActionPayload.SEASON, i));
                    click();
                }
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
    public boolean isPauseScreen() {
        return false;
    }

    /** 닫히거나 다른 창으로 바뀌면 서버에 알린다 — 서버는 그 뒤로 이 창의 누름을 안 받는다. */
    @Override
    public void removed() {
        send(FootstepActionPayload.close(session));
        super.removed();
    }

    // =========================
    // 미리보기({@link DevPreview})
    // =========================

    int[] previewToggle() {
        int[] t = toggle();
        return new int[]{t[0] + t[2] / 2, t[1] + t[3] / 2};
    }

    int[] previewShape(int index) {
        int[] c = shapeCard(index);
        return new int[]{c[0] + c[2] / 2, c[1] + c[3] / 2};
    }

    int[] previewSeason(int index) {
        int[] c = seasonCard(index);
        return new int[]{c[0] + c[2] / 2, c[1] + c[3] / 2};
    }

    boolean previewOn() {
        return on;
    }

    boolean previewOwned() {
        return owned;
    }

    String previewSelected() {
        return selected;
    }
}
