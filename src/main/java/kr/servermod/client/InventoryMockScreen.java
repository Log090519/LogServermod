package kr.servermod.client;

import kr.servermod.enchant.ModItems;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.List;

import static kr.servermod.client.LeafUi.*;

/**
 * 인벤토리 새 창 시안(10-23 사용자 "갑옷 장식품 칸 · 잎이 가방 안에 들어간 모습, 우리 창 모양 유지") — 누를 수 없는 그림이다.
 * 배치를 고르려고 두 가지를 그린다({@link DevPreview} {@code invmock}).
 *
 * <ul>
 *   <li>A — 사용자가 보여 준 사진처럼 가로: [갑옷 · 장식품 · 눈 단추] [캐릭터 + 제작] [잎이 붙은 가방]</li>
 *   <li>B — 바닐라처럼 위아래: 위 [갑옷 · 장식품 · 눈] [캐릭터] [제작], 아래 [잎이 붙은 가방]</li>
 * </ul>
 */
final class InventoryMockScreen extends Screen {

    private static final int SLOT = 18;
    private static final int PAD = 7;
    private static final int GAP = 4;

    private final boolean horizontal;
    private List<ItemStack> armor;
    private List<ItemStack> cosmetic;
    private List<ItemStack> bag;
    private List<ItemStack> hotbar;

    InventoryMockScreen(boolean horizontal) {
        super(Component.literal("인벤토리 시안"));
        this.horizontal = horizontal;
    }

    @Override
    protected void init() {
        // 아이템은 월드가 열린 뒤에 만든다
        armor = List.of(new ItemStack(Items.NETHERITE_HELMET), new ItemStack(Items.NETHERITE_CHESTPLATE),
                new ItemStack(Items.NETHERITE_LEGGINGS), new ItemStack(Items.NETHERITE_BOOTS));
        cosmetic = List.of(new ItemStack(ModItems.SANTA_HAT), new ItemStack(Items.LEATHER_CHESTPLATE), ItemStack.EMPTY,
                ItemStack.EMPTY);
        bag = List.of(new ItemStack(Items.OAK_LOG, 64), new ItemStack(Items.WHEAT, 64), new ItemStack(Items.CARROT, 32),
                ItemStack.EMPTY, new ItemStack(Items.COBBLESTONE, 64), new ItemStack(Items.TORCH, 16), ItemStack.EMPTY,
                ItemStack.EMPTY, new ItemStack(Items.BREAD, 12),
                new ItemStack(ModItems.ENCHANT_STONE, 3), ItemStack.EMPTY, new ItemStack(Items.IRON_INGOT, 20),
                ItemStack.EMPTY, ItemStack.EMPTY, new ItemStack(Items.GLASS, 64), ItemStack.EMPTY, ItemStack.EMPTY,
                new ItemStack(Items.DIAMOND, 5));
        hotbar = List.of(new ItemStack(Items.DIAMOND_SWORD), new ItemStack(Items.DIAMOND_PICKAXE),
                new ItemStack(Items.DIAMOND_AXE), new ItemStack(ModItems.REINFORCE_HAMMER), new ItemStack(Items.COOKED_BEEF, 32),
                ItemStack.EMPTY, new ItemStack(ModItems.RETURN_SCROLL, 2), ItemStack.EMPTY, new ItemStack(Items.FISHING_ROD));
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(g, mouseX, mouseY, partialTick);
        if (horizontal) {
            drawHorizontal(g);
        } else {
            drawVertical(g);
        }
    }

    // =========================
    // A — 가로
    // =========================

    private void drawHorizontal(GuiGraphicsExtractor g) {

        int h = 136;
        int bagW = PAD * 2 + 9 * SLOT;
        int armorW = PAD * 2 + SLOT + 3 + SLOT + 3 + 11;
        int charW = 100;
        int total = armorW + GAP + charW + GAP + bagW;
        int left = (width - total) / 2;
        int top = (height - h) / 2;

        armorColumn(g, left, top, armorW, h);

        // 캐릭터(크게) + 아래 제작
        int cx = left + armorW + GAP;
        box(g, cx, top, charW, h, 3, C_PANEL, C_OUTLINE);
        int crafting = top + h - PAD - 2 * SLOT;
        character(g, cx + 4, top + 4, cx + charW - 4, crafting - 4, 38);
        craftingGrid(g, cx + 28, crafting);

        bagPanel(g, cx + charW + GAP, top, bagW, h);
    }

    // =========================
    // B — 위아래
    // =========================

    private void drawVertical(GuiGraphicsExtractor g) {

        int armorW = PAD * 2 + SLOT + 3 + SLOT + 3 + 11;
        int craftW = PAD * 2 + 22 + 2 * SLOT + 14 + SLOT;
        int charW = 70;
        int w = armorW + GAP + charW + GAP + craftW;
        int topH = PAD * 2 + 4 * SLOT + 3 * 2 + SLOT + 2;
        int bagH = PAD * 2 + 22 + 3 * SLOT + 6 + SLOT;
        int left = (width - w) / 2;
        int top = (height - (topH + GAP + bagH)) / 2;

        armorColumn(g, left, top, armorW, topH);

        int cx = left + armorW + GAP;
        box(g, cx, top, charW, topH, 3, C_PANEL, C_OUTLINE);
        character(g, cx + 4, top + 4, cx + charW - 4, top + topH - 4, 36);

        int fx = cx + charW + GAP;
        box(g, fx, top, craftW, topH, 3, C_PANEL, C_OUTLINE);
        g.text(font, "제작", fx + PAD + 2, top + PAD + 2, C_SUB, false);
        craftingGrid(g, fx + PAD + 22, top + (topH - 2 * SLOT) / 2 + 4);

        bagPanel(g, left, top + topH + GAP, w, bagH);
    }

    // =========================
    // 조각
    // =========================

    /** 갑옷 칸 · 장식품 칸 · 눈 단추(보이기/숨기기)가 한 줄씩, 맨 아래 보조 손. */
    private void armorColumn(GuiGraphicsExtractor g, int x, int y, int w, int h) {

        box(g, x, y, w, h, 3, C_PANEL, C_OUTLINE);
        int sx = x + PAD;
        int sy = y + PAD;

        for (int i = 0; i < 4; i++) {
            int row = sy + i * (SLOT + 2);
            slot(g, sx, row, armor.get(i), false);
            slot(g, sx + SLOT + 3, row, cosmetic.get(i), true);
            // 장식품이 있는 칸만 "보이기" — 0 번 · 1 번은 보이기, 나머지는 갑옷이 보임
            eye(g, sx + 2 * SLOT + 6, row + 5, !cosmetic.get(i).isEmpty());
        }

        int offhand = sy + 4 * (SLOT + 2) + 2;
        if (offhand + SLOT <= y + h - PAD + 2) {
            slot(g, sx, offhand, new ItemStack(ModItems.ENCHANT_STONE), false);
            g.text(font, "보조", sx + SLOT + 4, offhand + 5, C_SUB, false);
        }
    }

    /** 가방 — 맨 위 줄에 잎(사용자가 보여 준 사진)과 시즌패스 · 발자국 단추, 그 아래 가방 3줄, 한 칸 띄우고 핫바. */
    private void bagPanel(GuiGraphicsExtractor g, int x, int y, int w, int h) {

        box(g, x, y, w, h, 3, C_PANEL_LIGHT, C_OUTLINE);

        int sx = x + (w - 9 * SLOT) / 2;
        int rows = 22 + 3 * SLOT + 6 + SLOT;
        int sy0 = y + (h - rows) / 2;

        // 잎 줄 — 둥근 띠 안에 잎 그림과 숫자
        box(g, sx, sy0, 112, 18, 8, C_PANEL, C_CARD_EDGE);
        g.blitSprite(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED, LEAF, sx + 4, sy0 + 1, 14, 15);
        g.text(font, String.format("%,d", 1_191_691L), sx + 22, sy0 + 5, C_TEXT, false);

        // 오른쪽 끝 — 시즌패스(선물) · 발자국 단추
        iconButton(g, sx + 9 * SLOT - 18, sy0, new ItemStack(ModItems.FOOTSTEP_CHARM));
        iconButton(g, sx + 9 * SLOT - 38, sy0, new ItemStack(Items.NETHER_STAR));

        int sy = sy0 + 22;
        for (int i = 0; i < 27; i++) {
            slot(g, sx + (i % 9) * SLOT, sy + (i / 9) * SLOT, i < bag.size() ? bag.get(i) : ItemStack.EMPTY, false);
        }
        int hy = sy + 3 * SLOT + 6;
        g.fill(sx, hy - 4, sx + 9 * SLOT, hy - 3, C_PANEL_SHADE);
        for (int i = 0; i < 9; i++) {
            slot(g, sx + i * SLOT, hy, hotbar.get(i), false);
        }
    }

    private void iconButton(GuiGraphicsExtractor g, int x, int y, ItemStack icon) {
        box(g, x, y, 18, 18, 3, C_BUTTON, C_BUTTON_EDGE);
        g.item(icon, x + 1, y + 1);
    }

    private void craftingGrid(GuiGraphicsExtractor g, int x, int y) {
        iconButton(g, x - 22, y + SLOT / 2, new ItemStack(Items.KNOWLEDGE_BOOK));
        for (int i = 0; i < 4; i++) {
            slot(g, x + (i % 2) * SLOT, y + (i / 2) * SLOT, ItemStack.EMPTY, false);
        }
        g.text(font, "→", x + 2 * SLOT + 3, y + SLOT - 4, C_SUB, false);
        slot(g, x + 2 * SLOT + 14, y + SLOT / 2, ItemStack.EMPTY, false);
    }

    private void character(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1, int size) {
        // 받침 그림자
        g.fill(x0 + (x1 - x0) / 2 - 18, y1 - 8, x0 + (x1 - x0) / 2 + 18, y1 - 5, C_PANEL_SHADE);
        if (minecraft.player != null) {
            InventoryScreen.extractEntityInInventoryFollowsMouse(g, x0, y0, x1, y1, size, 0.0625f,
                    (x0 + x1) / 2f, y0 + (y1 - y0) / 3f, minecraft.player);
        }
    }

    /** 둥근 칸 하나. 장식품 칸은 점선 느낌의 연한 테두리. */
    private void slot(GuiGraphicsExtractor g, int x, int y, ItemStack stack, boolean cosmeticSlot) {
        box(g, x, y, SLOT, SLOT, 2, cosmeticSlot ? C_CARD : C_PANEL_LIGHT, cosmeticSlot ? C_BUTTON : C_CARD_EDGE);
        if (!stack.isEmpty()) {
            g.item(stack, x + 1, y + 1);
            g.itemDecorations(font, stack, x + 1, y + 1);
        }
    }

    /** 눈 모양 단추(9×7) — 장식품 보이기면 초록 눈, 갑옷 보이기면 회색 눈에 빗금. */
    private void eye(GuiGraphicsExtractor g, int x, int y, boolean showCosmetic) {
        int c = showCosmetic ? C_GOOD : C_SUB;
        g.fill(x + 2, y, x + 7, y + 1, c);
        g.fill(x + 1, y + 1, x + 8, y + 2, c);
        g.fill(x, y + 2, x + 9, y + 5, c);
        g.fill(x + 1, y + 5, x + 8, y + 6, c);
        g.fill(x + 2, y + 6, x + 7, y + 7, c);
        g.fill(x + 3, y + 2, x + 6, y + 5, C_PANEL_LIGHT);
        g.fill(x + 4, y + 3, x + 5, y + 4, c);
        if (!showCosmetic) {
            for (int i = 0; i < 9; i++) {
                g.fill(x + i, y + 7 - i * 7 / 8 - 1, x + i + 1, y + 7 - i * 7 / 8, C_BAD);
            }
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
