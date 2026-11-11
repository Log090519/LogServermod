package kr.servermod.client;

import kr.servermod.cosmetic.CosmeticSlots;
import kr.servermod.cosmetic.CosmeticSlots.Part;
import kr.servermod.mixin.AbstractContainerScreenAccessor;
import kr.servermod.mixin.SlotAccessor;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.Slot;

import java.util.ArrayList;
import java.util.List;

import static kr.servermod.client.LeafUi.*;

/**
 * 인벤토리 새 창 — 사용자가 고른 A안(10-23): 왼쪽 [갑옷 · 장식품 · 눈 단추 + 보조 손], 가운데 [크게 그린 캐릭터 + 제작],
 * 오른쪽 [맨 위 줄에 잎 · 시즌패스 · 발자국 단추, 그 아래 가방 · 핫바]. 우리 창 모양(LeafUi)으로 그린다.
 *
 * <pre>
 *  ┌갑옷──────┐ ┌캐릭터─────┐ ┌가방────────────────────────┐
 *  │[투][장]👁│ │           │ │ (잎 1,191,691)       [패][발]│
 *  │[갑][장]👁│ │   사람    │ │ □□□□□□□□□                  │
 *  │[다][장]👁│ │           │ │ □□□□□□□□□                  │
 *  │[발][장]👁│ │[책] ▦▦→□ │ │ □□□□□□□□□                  │
 *  │[보조]    │ │     ▦▦    │ │ ───────── 핫바 ─────────   │
 *  └──────────┘ └───────────┘ └────────────────────────────┘
 * </pre>
 *
 * <p>바닐라 인벤토리 화면을 그대로 쓰고({@code mixin/InventoryScreenLayoutMixin}) 크기 · 칸 자리 · 바탕만 바꾼다 — 칸 동작 ·
 * 레시피북 · 다른 모드는 바닐라대로. 레시피북은 넓어진 창 왼쪽에 붙는다({@code mixin/RecipeBookComponentMixin}).
 * 자리 숫자는 전부 창 왼쪽 위에서(칸은 아이템 그림 자리 — 칸 테두리는 그보다 1 바깥).
 */
public final class InventoryLayout {

    public static final int WIDTH = 351;
    public static final int HEIGHT = 126;

    private static final int ARMOR_PANEL_W = 67;
    private static final int CHARACTER_PANEL_X = 71;
    private static final int CHARACTER_PANEL_W = 100;
    private static final int BAG_PANEL_X = 175;
    private static final int BAG_PANEL_W = 176;

    public static final int CHARACTER_X0 = 75;
    public static final int CHARACTER_Y0 = 4;
    public static final int CHARACTER_X1 = 167;
    public static final int CHARACTER_Y1 = 80;
    public static final int CHARACTER_SIZE = 35;

    public static final int RECIPE_BUTTON_X = 75;
    public static final int RECIPE_BUTTON_Y = 92;

    /** 레시피북(바닐라 147)과 창 사이. 이 폭보다 좁은 화면이면 레시피북만 보이는 바닐라 "좁은 화면" 모드. */
    public static final int BOOK_WIDTH = 147;
    public static final int BOOK_GAP = 2;
    public static final int NARROW_BELOW = BOOK_WIDTH + BOOK_GAP + WIDTH + 8;

    private static final int ARMOR_X = 8;
    private static final int ROW_Y = 8;
    private static final int ROW_STEP = CosmeticSlots.SLOT_STEP;
    private static final int OFFHAND_Y = 90;
    private static final int CRAFT_X = 100;
    private static final int CRAFT_Y = 84;
    private static final int RESULT_X = 150;
    private static final int RESULT_Y = 93;
    private static final int BAG_X = 183;
    private static final int BAG_Y = 35;
    private static final int HOTBAR_Y = 95;

    /** 잎 띠 · 오른쪽 끝 단추 줄. */
    private static final int HEADER_X = 182;
    private static final int HEADER_Y = 12;
    private static final int HEADER_RIGHT = 344;
    /** 오른쪽 끝 단추가 셋(시즌패스 · 발자국 · 배낭, 11-03)이면 맨 왼쪽 단추가 x 280 에서 시작해 112 면 겹친다 — 1천만 잎도 들어가는 94. */
    private static final int COINS_W = 94;

    /** 눈 단추(누르는 자리 11 × 9) — 장식품 칸 오른쪽. */
    private static final int EYE_X = 48;
    private static final int EYE_Y = 11;

    private InventoryLayout() {
    }

    /**
     * 창 꾸미기 리소스팩에만 든 표시 그림 — 이게 있으면 팩이 켜진 것(11-04 사용자 "인벤토리도 기본으로 되돌릴 수 있게 리소스팩의 역할을").
     * 팩을 끄면 리소스를 다시 읽어 이 그림이 사라지고, 다음에 여는 인벤토리부터 바닐라 창이다.
     */
    static final net.minecraft.resources.Identifier MARKER =
            net.minecraft.resources.Identifier.fromNamespaceAndPath(kr.servermod.ServerMod.MOD_ID, "inventory/new_layout");

    /**
     * 새 창을 쓸지 — 창 꾸미기 리소스팩이 켜져 있으면(옵션 → 리소스 팩의 「Log Server 창 꾸미기」). 끄면 바닐라 인벤토리(칸 자리 ·
     * 바탕 · 캐릭터 · 레시피북 그대로, 장식품 칸은 숨김 · 잎은 창 위에 · 시즌패스 단추들은 레시피북 단추 옆).
     * 비교 사진을 찍을 때는 {@code -Dservermod.vanillaInventory=true} 로도 바닐라.
     */
    public static boolean enabled() {
        return !Boolean.getBoolean("servermod.vanillaInventory") && packOn();
    }

    private static boolean packOn() {
        try {
            net.minecraft.client.renderer.texture.TextureAtlas atlas =
                    Minecraft.getInstance().getAtlasManager().getAtlasOrThrow(net.minecraft.data.AtlasIds.GUI);
            return atlas.getSprite(MARKER) != atlas.missingSprite();
        } catch (RuntimeException e) {
            return true; // 리소스를 아직 다 못 읽은 처음 — 기본(켜짐)으로
        }
    }

    /** 이 서버에 마지막으로 알린 장식품 칸 보임 — 다른 서버에 붙으면 다시 알린다. */
    private static Boolean shownSent;

    static void register() {

        CosmeticSlots.clientSupported = () -> ClientPlayNetworking.canSend(CosmeticSlots.TogglePayload.TYPE);
        CosmeticSlots.clientShown = InventoryLayout::enabled;
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents.JOIN.register(
                (handler, sender, client) -> shownSent = null);

        ScreenEvents.AFTER_INIT.register((minecraft, screen, width, height) -> {

            if (!(screen instanceof InventoryScreen)) {
                return;
            }

            // 장식품 칸이 보이는지 서버에 알린다 — 바닐라 창(팩을 끔)이면 서버가 Shift+클릭으로 안 보이는 칸에 넣지 않게.
            // 클릭보다 먼저 가도록 창을 열 때, 바뀌었을 때만
            boolean layout = enabled();
            if (!Boolean.valueOf(layout).equals(shownSent) && ClientPlayNetworking.canSend(CosmeticSlots.ShownPayload.TYPE)) {
                ClientPlayNetworking.send(new CosmeticSlots.ShownPayload(layout));
                shownSent = layout;
            }

            if (!layout) {
                return;
            }

            List<EyeButton> eyes = new ArrayList<>();
            for (Part part : Part.values()) {
                EyeButton eye = new EyeButton(part);
                eyes.add(eye);
                Screens.getWidgets(screen).add(eye);
            }

            // 레시피북을 여닫으면 창이 옆으로 밀린다 — 그릴 때마다 장식품 칸 옆에 다시 붙인다
            ScreenEvents.beforeExtract(screen).register((current, graphics, mouseX, mouseY, delta) -> {
                AbstractContainerScreenAccessor panel = (AbstractContainerScreenAccessor) current;
                boolean shown = CosmeticSlots.clientSupported.getAsBoolean();
                for (EyeButton eye : eyes) {
                    eye.setPosition(panel.servermod$getLeftPos() + EYE_X, panel.servermod$getTopPos() + EYE_Y + eye.part.ordinal() * ROW_STEP);
                    eye.visible = shown;
                }
            });
        });
    }

    /** 처음 옮기기 전 바닐라 자리 — 팩을 끄면 되돌린다. 메뉴는 플레이어마다 하나라 몇 개 안 된다. */
    private static final java.util.Map<Slot, int[]> VANILLA = new java.util.WeakHashMap<>();

    /** 바닐라 칸을 A안 자리로(장식품 칸은 처음부터 제자리). 인벤토리 화면이 열 때마다 — 같은 값이라 여러 번 해도 된다. */
    public static void placeSlots(InventoryMenu menu) {

        List<Slot> slots = menu.slots;
        for (int i = 0; i < InventoryMenu.SHIELD_SLOT + 1 && i < slots.size(); i++) {
            Slot slot = slots.get(i);
            VANILLA.computeIfAbsent(slot, key -> new int[]{key.x, key.y});
        }
        move(slots.get(InventoryMenu.RESULT_SLOT), RESULT_X, RESULT_Y);

        for (int i = 0; i < InventoryMenu.CRAFT_SLOT_COUNT; i++) {
            move(slots.get(InventoryMenu.CRAFT_SLOT_START + i), CRAFT_X + (i % 2) * 18, CRAFT_Y + (i / 2) * 18);
        }
        for (int i = 0; i < InventoryMenu.ARMOR_SLOT_COUNT; i++) {
            move(slots.get(InventoryMenu.ARMOR_SLOT_START + i), ARMOR_X, ROW_Y + i * ROW_STEP);
        }
        for (int i = 0; i < 27; i++) {
            move(slots.get(InventoryMenu.INV_SLOT_START + i), BAG_X + (i % 9) * 18, BAG_Y + (i / 9) * 18);
        }
        for (int i = 0; i < 9; i++) {
            move(slots.get(InventoryMenu.USE_ROW_SLOT_START + i), BAG_X + i * 18, HOTBAR_Y);
        }
        move(slots.get(InventoryMenu.SHIELD_SLOT), ARMOR_X, OFFHAND_Y);
    }

    /** 새 창이 꺼졌으면(팩을 끔) 옮겼던 칸을 바닐라 자리로. 옮긴 적 없으면 그대로. */
    public static void restoreSlots(InventoryMenu menu) {
        for (Slot slot : menu.slots) {
            int[] at = VANILLA.get(slot);
            if (at != null) {
                move(slot, at[0], at[1]);
            }
        }
    }

    private static void move(Slot slot, int x, int y) {
        ((SlotAccessor) slot).servermod$setX(x);
        ((SlotAccessor) slot).servermod$setY(y);
    }

    /** 레시피북을 붙일 때 덩어리(레시피북 + 틈 + 창)의 왼쪽 끝. */
    public static int bookLeft(int screenWidth, int panelWidth) {
        return (screenWidth - (BOOK_WIDTH + BOOK_GAP + panelWidth)) / 2;
    }

    /** 시즌패스 · 발자국 단추 자리 — 가방 판 맨 위 줄 오른쪽 끝부터 왼쪽으로. */
    static int headerButtonX(int left, int index, int count) {
        return left + HEADER_RIGHT - 20 - (count - 1 - index) * 22;
    }

    static int headerButtonY(int top) {
        return top + HEADER_Y;
    }

    // =========================
    // 바탕
    // =========================

    /** 판 셋 · 칸 테두리 · 잎 띠 · 제작 화살표 · 핫바 구분선. 아이템과 눈 단추는 그 위에 따로 그려진다. */
    public static void drawBackground(GuiGraphicsExtractor g, Font font, int left, int top, InventoryMenu menu) {

        box(g, left, top, ARMOR_PANEL_W, HEIGHT, 3, C_PANEL, C_OUTLINE);
        box(g, left + CHARACTER_PANEL_X, top, CHARACTER_PANEL_W, HEIGHT, 3, C_PANEL, C_OUTLINE);
        box(g, left + BAG_PANEL_X, top, BAG_PANEL_W, HEIGHT, 3, C_PANEL, C_OUTLINE);

        for (Slot slot : menu.slots) {
            if (!slot.isActive()) {
                continue;
            }
            boolean cosmetic = slot instanceof CosmeticSlots.CosmeticSlot;
            // 칸은 바닐라 창(창 꾸미기 팩)과 같은 카드 색(1.5.0 C안 — 연한 갈색), 장식품 칸은 초록 테두리로 구분
            box(g, left + slot.x - 1, top + slot.y - 1, 18, 18, 2, C_CARD,
                    cosmetic ? C_BUTTON : C_CARD_EDGE);
        }

        // 캐릭터 발밑 그림자 · 제작 화살표 · 보조 손 이름
        int feet = (CHARACTER_X0 + CHARACTER_X1) / 2;
        g.fill(left + feet - 18, top + CHARACTER_Y1 - 4, left + feet + 18, top + CHARACTER_Y1 - 1, C_PANEL_SHADE);
        g.text(font, "→", left + CRAFT_X + 2 * 18 + 2, top + CRAFT_Y + 13, C_SUB, false);
        g.text(font, "보조", left + ARMOR_X + 21, top + OFFHAND_Y + 4, C_SUB, false);

        // 잎 — 서버가 알려 준 값이 있을 때만(다른 서버 · 혼자 하는 월드엔 띠를 안 그린다)
        long coins = CoinsHud.coins();
        if (coins >= 0) {
            box(g, left + HEADER_X, top + HEADER_Y, COINS_W, 18, 8, C_PANEL, C_CARD_EDGE);
            g.blitSprite(RenderPipelines.GUI_TEXTURED, LEAF, left + HEADER_X + 4, top + HEADER_Y + 1, 14, 15);
            g.text(font, String.format("%,d", coins), left + HEADER_X + 22, top + HEADER_Y + 5, C_TEXT, false);
        }

        // 가방과 핫바 사이
        g.fill(left + BAG_X - 1, top + HOTBAR_Y - 5, left + BAG_X - 1 + 9 * 18, top + HOTBAR_Y - 4, C_PANEL_SHADE);
    }

    // =========================
    // 눈 단추
    // =========================

    /** 부위 하나의 "장식품 보이기 / 갑옷 보이기". 초록 눈 = 장식품, 회색 눈에 빗금 = 갑옷. 누르면 서버에 바꿔 달라고 보낸다. */
    static final class EyeButton extends AbstractWidget {

        private final Part part;
        private boolean lastArmorShown;
        private boolean tooltipSet;

        EyeButton(Part part) {
            super(0, 0, 11, 9, Component.literal("장식품 보이기"));
            this.part = part;
        }

        @Override
        protected void extractWidgetRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {

            Minecraft minecraft = Minecraft.getInstance();
            if (minecraft.player == null) {
                return;
            }

            CosmeticSlots.Data data = CosmeticSlots.data(minecraft.player);
            boolean armorShown = data.armorShown(part);
            boolean hasCosmetic = !data.item(part).isEmpty();

            if (!tooltipSet || armorShown != lastArmorShown) {
                setTooltip(Tooltip.create(Component.literal(armorShown
                        ? "갑옷 보이기 (누르면 장식품)"
                        : "장식품 보이기 (누르면 갑옷)")));
                lastArmorShown = armorShown;
                tooltipSet = true;
            }

            int color = armorShown ? C_SUB : hasCosmetic ? C_GOOD : C_CARD_EDGE;
            if (isHovered()) {
                round(g, getX(), getY(), getWidth(), getHeight(), 2, C_PANEL_SHADE);
            }
            eye(g, getX() + 1, getY() + 1, color, armorShown);
        }

        @Override
        public void onClick(MouseButtonEvent event, boolean doubleClick) {
            if (ClientPlayNetworking.canSend(CosmeticSlots.TogglePayload.TYPE)) {
                ClientPlayNetworking.send(new CosmeticSlots.TogglePayload(part.ordinal()));
            }
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            defaultButtonNarrationText(output);
        }

        int[] previewCenter() {
            return new int[]{getX() + getWidth() / 2, getY() + getHeight() / 2};
        }

        Part part() {
            return part;
        }
    }

    /** 눈 모양(9 × 7). 빗금이면 "갑옷 보이기". */
    private static void eye(GuiGraphicsExtractor g, int x, int y, int color, boolean slashed) {
        g.fill(x + 2, y, x + 7, y + 1, color);
        g.fill(x + 1, y + 1, x + 8, y + 2, color);
        g.fill(x, y + 2, x + 9, y + 5, color);
        g.fill(x + 1, y + 5, x + 8, y + 6, color);
        g.fill(x + 2, y + 6, x + 7, y + 7, color);
        g.fill(x + 3, y + 2, x + 6, y + 5, C_PANEL_LIGHT);
        g.fill(x + 4, y + 3, x + 5, y + 4, color);
        if (slashed) {
            for (int i = 0; i < 9; i++) {
                int sy = y + 6 - i * 7 / 8;
                g.fill(x + i, sy, x + i + 1, sy + 1, C_BAD);
            }
        }
    }
}
