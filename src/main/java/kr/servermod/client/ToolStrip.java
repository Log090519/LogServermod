package kr.servermod.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.item.ItemStack;

import java.util.List;

import static kr.servermod.client.LeafUi.*;

/**
 * 「가방의 도구」 줄 — 특별 부여 · 추가 강화 창 아래에서 가방 속 도구를 눌러 고른다(11-16 사용자: 보조 손 · 주 손에 드는 대신).
 *
 * <p>무엇이 고를 수 있는 것인지(칸 번호)는 서버가 보내고, 그림은 내 가방의 그 칸을 그대로 그린다. 고르면 창이 서버에 칸 번호만
 * 알린다 — 아이템은 움직이지 않는다. 칸이 줄보다 많으면 줄 위에서 휠로 넘긴다.
 */
final class ToolStrip {

    static final int H = 22;
    private static final int SLOT = 18;
    private static final int STEP = 20;
    private static final String LABEL = "가방의 도구";

    /** 넘친 만큼 왼쪽으로 민 칸 수. */
    private int offset;

    private static ItemStack stack(int slot) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || slot < 0 || slot >= minecraft.player.getInventory().getContainerSize()) {
            return ItemStack.EMPTY;
        }
        return minecraft.player.getInventory().getItem(slot);
    }

    /** 고른 칸의 아이템 — 창의 큰 그림도 이걸 쓴다. */
    static ItemStack selected(int slot) {
        return stack(slot);
    }

    private static int slotsX(Font font, int x) {
        return x + 6 + font.width(LABEL) + 6;
    }

    private static int visible(Font font, int x, int w) {
        return Math.max(1, (x + w - 4 - slotsX(font, x)) / STEP);
    }

    private void clamp(Font font, int x, int w, int count) {
        offset = Math.max(0, Math.min(offset, count - visible(font, x, w)));
    }

    void draw(GuiGraphicsExtractor g, Font font, int x, int y, int w, List<Integer> tools, int selected,
              String empty, int mouseX, int mouseY) {

        clamp(font, x, w, tools.size());
        round(g, x, y, w, H, 3, C_PANEL_SHADE);
        g.text(font, LABEL, x + 6, y + 7, C_TEXT, false);

        int sx = slotsX(font, x);

        if (tools.isEmpty()) {
            g.text(font, empty, sx, y + 7, C_SUB, false);
            return;
        }

        int shown = Math.min(visible(font, x, w), tools.size() - offset);

        for (int i = 0; i < shown; i++) {
            int slot = tools.get(offset + i);
            int cx = sx + i * STEP;
            boolean on = slot == selected;
            boolean hover = inside(mouseX, mouseY, cx, y + 2, SLOT, SLOT);
            box(g, cx, y + 2, SLOT, SLOT, 2, on || hover ? C_CARD_HOVER : C_CARD, on ? C_OUTLINE : C_CARD_EDGE);
            g.item(stack(slot), cx + 1, y + 3);
            if (hover) {
                g.setTooltipForNextFrame(font, stack(slot), mouseX, mouseY);
            }
        }
    }

    /** 누른 자리의 가방 칸 번호 — 없으면 -1. */
    int hit(Font font, double mx, double my, int x, int y, int w, List<Integer> tools) {

        clamp(font, x, w, tools.size());
        int sx = slotsX(font, x);
        int shown = Math.min(visible(font, x, w), tools.size() - offset);

        for (int i = 0; i < shown; i++) {
            if (inside(mx, my, sx + i * STEP, y + 2, SLOT, SLOT)) {
                return tools.get(offset + i);
            }
        }

        return -1;
    }

    /** 줄 위에서 휠을 굴렸으면 넘기고 true. */
    boolean scroll(Font font, double mx, double my, int x, int y, int w, List<Integer> tools, double amount) {

        if (!inside(mx, my, x, y, w, H)) {
            return false;
        }

        offset -= (int) Math.signum(amount);
        clamp(font, x, w, tools.size());

        return true;
    }

    /** 미리보기({@link DevPreview}) — {@code index} 번째 칸의 가운데. */
    static int[] previewSlot(Font font, int x, int y, int index) {
        return new int[]{slotsX(font, x) + index * STEP + SLOT / 2, y + 2 + SLOT / 2};
    }
}
