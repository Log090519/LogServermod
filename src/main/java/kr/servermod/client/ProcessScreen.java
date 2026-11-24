package kr.servermod.client;

import kr.servermod.enchant.ModItems;
import kr.servermod.shop.ProcessActionPayload;
import kr.servermod.shop.ProcessWindowPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import static kr.servermod.client.LeafUi.*;

/**
 * 강화석 가공 창(1.6.0 — 11-19 사용자 "가공은 강화 특별 인챈트처럼 모루로 이전"). 모루 창 옆 셋째 탭으로 연다.
 * 가운데 카드는 상점 창에 있던 「가공」 칸 그대로(10-10 사용자 그림: 강화석 · 모루 · 가공된 강화석, 위로 둥근 화살표).
 * 값은 전부 서버가 보낸다({@link ProcessWindowPayload}).
 */
public final class ProcessScreen extends Screen {

    private static final int W = 190;
    private static final int H = 186;
    private static final int HEADER = 24;
    private static final int PAD = 7;
    private static final int CARD_W = 150;
    private static final int CARD_H = 138;

    private int session;
    private int stones;
    private int processed;
    private long coins;
    private long cost;

    private int left;
    private int top;

    /** 미리보기({@link DevPreview}) — 마우스 자리를 흉내 낸다. 아니면 -1. */
    int previewMouseX = -1;
    int previewMouseY = -1;

    ProcessScreen(ProcessWindowPayload payload) {
        super(Component.literal("강화석 가공"));
        apply(payload);
    }

    /** 서버가 보낸 창 내용을 받는다 — 새 창을 열거나, 열려 있는 창을 바꾼다. */
    static void register() {
        ClientPlayNetworking.registerGlobalReceiver(ProcessWindowPayload.TYPE, (payload, context) -> {

            Minecraft minecraft = Minecraft.getInstance();

            if (minecraft.gui.screen() instanceof ProcessScreen open
                    && (payload.open() || open.session == payload.session())) {
                open.apply(payload);
            } else if (payload.open()) {
                StationTabUi.leaveVanilla(minecraft);
                minecraft.gui.setScreen(new ProcessScreen(payload));
            }
        });
    }

    private void apply(ProcessWindowPayload payload) {
        session = payload.session();
        stones = payload.stones();
        processed = payload.processed();
        coins = payload.coins();
        cost = payload.cost();
    }

    @Override
    protected void init() {
        left = (width - W) / 2;
        top = (height - H) / 2;
    }

    private int cardX() {
        return left + (W - CARD_W) / 2;
    }

    private int cardY() {
        return top + HEADER + 10;
    }

    int[] processButton() {
        return new int[]{cardX() + 35, cardY() + 114, 80, 18};
    }

    private boolean canProcess() {
        return stones > 0 && coins >= cost;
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
        // 판 뒤에 그린다 — 보는 쪽 탭이 창 테두리를 덮어 붙어 보이게
        StationTabUi.draw(g, font, left + W, top, true, StationTabUi.PROCESS, mouseX, mouseY);
        g.text(font, "강화석 가공", left + PAD + 2, top + 8, C_TEXT, false);
        String leaves = String.format("%,d 잎", coins);
        g.text(font, leaves, left + W - PAD - 2 - font.width(leaves), top + 8, C_SUB, false);

        int x = cardX();
        int y = cardY();

        box(g, x, y, CARD_W, CARD_H, 3, C_CARD, C_CARD_EDGE);

        drawBig(g, new ItemStack(ModItems.ENCHANT_STONE), x + 15, y + 20);
        drawBig(g, new ItemStack(Items.ANVIL), x + 59, y + 20);
        drawBig(g, new ItemStack(ModItems.PROCESSED_ENCHANT_STONE), x + 103, y + 20);
        drawArcArrow(g, x + 75, y + 15, 44, 9);

        badge(g, stones, x + 47, y + 42);
        badge(g, processed, x + 135, y + 42);

        centered(g, font, String.format("강화석 1개 + %,d 잎", cost), x + 75, y + 60, C_TEXT);
        centered(g, font, "→ 가공된 강화석 1개", x + 75, y + 71, C_TEXT);
        centered(g, font, String.format("가진 강화석 %,d개", stones), x + 75, y + 86, stones > 0 ? C_GOOD : C_BAD);

        int[] b = processButton();
        boolean ok = canProcess();
        boolean hover = ok && inside(mouseX, mouseY, b[0], b[1], b[2], b[3]);
        drawButton(g, font, b[0], b[1], b[2], b[3], "가공하기", ok ? BUTTON_ON : BUTTON_OFF, hover);

        if (!ok && inside(mouseX, mouseY, b[0], b[1], b[2], b[3])) {
            g.setTooltipForNextFrame(font, Component.literal(stones <= 0 ? "강화석이 없습니다"
                    : String.format("잎이 %,d 부족합니다", cost - coins)), mouseX, mouseY);
        }
    }

    /** 아이템 그림 왼쪽 아래 개수 — 0 이면 안 그린다. {@code right} 는 글자 오른쪽 끝. */
    private void badge(GuiGraphicsExtractor g, int count, int right, int y) {
        if (count <= 0) {
            return;
        }
        String text = String.format("%,d", count);
        int cx = right - font.width(text);
        round(g, cx - 2, y, font.width(text) + 3, 11, 1, C_BADGE);
        g.text(font, text, cx, y + 2, C_TEXT, false);
    }

    /**
     * 위로 볼록한 반원 화살표 — 왼쪽 끝(가운데 - a)에서 올라가 오른쪽 끝(가운데 + a)으로 내려와 아래를 가리킨다
     * (상점 창 「가공」 칸에서 옮겨 옴).
     */
    private void drawArcArrow(GuiGraphicsExtractor g, int cx, int base, int a, int b) {
        int steps = a * 4;
        for (int i = 0; i <= steps; i++) {
            double angle = Math.PI * i / steps;
            int px = (int) Math.round(cx - a * Math.cos(angle)) - 1;
            int py = (int) Math.round(base - b * Math.sin(angle));
            g.fill(px, py, px + 2, py + 2, C_SUB);
        }
        // 왼쪽 끝은 강화석 바로 위까지 내려 거기서 떠나는 것처럼
        g.fill(cx - a - 1, base, cx - a + 1, base + 4, C_SUB);
        int ex = cx + a - 1;
        for (int i = 0; i < 4; i++) {
            g.fill(ex - 3 + i, base + 2 + i, ex + 5 - i, base + 3 + i, C_SUB);
        }
    }

    // =========================
    // 누름
    // =========================

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {

        if (event.button() != 0) {
            return super.mouseClicked(event, doubleClick);
        }

        double mx = event.x();
        double my = event.y();

        int tab = StationTabUi.hit(mx, my, left + W, top, true);
        if (tab == StationTabUi.VANILLA) {
            send(new ProcessActionPayload(session, ProcessActionPayload.BACK));
            click();
            return true;
        }
        if (tab == StationTabUi.OURS) {
            send(new ProcessActionPayload(session, ProcessActionPayload.REINFORCE));
            click();
            return true;
        }
        if (tab >= 0) {
            return true;
        }

        int[] b = processButton();
        if (inside(mx, my, b[0], b[1], b[2], b[3]) && canProcess()) {
            send(new ProcessActionPayload(session, ProcessActionPayload.PROCESS));
            return true;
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
        send(new ProcessActionPayload(session, ProcessActionPayload.CLOSE));
        super.removed();
    }
}
