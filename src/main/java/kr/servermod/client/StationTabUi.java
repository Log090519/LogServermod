package kr.servermod.client;

import kr.servermod.enchant.ModItems;
import kr.servermod.gui.StationTabPayload;
import kr.servermod.mixin.AbstractContainerScreenAccessor;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AnvilScreen;
import net.minecraft.client.gui.screens.inventory.EnchantmentScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import static kr.servermod.client.LeafUi.*;

/**
 * 마법부여대 · 모루 창의 옆 탭(11-16 사용자: 보조 손에 드는 대신 "GUI에 버튼을 추가해 전용 GUI를 띄우는 방식", 시안 A 옆 탭).
 *
 * <p>창 오른쪽 바깥에 탭 둘 — 위는 바닐라 창(회색), 아래는 우리 창(잎색: 특별 부여 / 추가 강화). 지금 보는 쪽이 창에 붙어 있다.
 * 모루엔 셋째 탭으로 강화석 가공({@link ProcessScreen}, 1.6.0 — 상점에서 옮김).
 * 바닐라 창에서는 여기서 그리고 누름을 받고, 우리 창({@link EnchantScreen} · {@link ReinforceScreen})은 같은 그림을 불러 쓴다.
 * 서버 쪽은 {@code gui/StationTabs}.
 */
final class StationTabUi {

    static final int TAB_W = 24;
    static final int TAB_H = 22;
    private static final int TAB_STEP = 24;
    private static final int TAB_TOP = 6;

    /** 바닐라 창 색(탭이 그 창의 일부로 보이게). */
    private static final int C_VANILLA = 0xFFC6C6C6;
    private static final int C_VANILLA_OFF = 0xFFA6A6A6;
    private static final int C_VANILLA_EDGE = 0xFF373737;

    /** 창 꾸미기 팩이 켜졌을 때 바닐라 창 색 — 팩의 블록 면 창(D2, blockface.py) 오른쪽 가장자리에서 잰 판 · 바깥 선 색. */
    private static final int C_LIBRARY = 0xFF968EA6;
    private static final int C_LIBRARY_OFF = 0xFF807890;
    private static final int C_LIBRARY_EDGE = 0xFF140E1E;
    private static final int C_SMITHY = 0xFF949698;
    private static final int C_SMITHY_OFF = 0xFF7C7E82;
    private static final int C_SMITHY_EDGE = 0xFF1E1E22;

    static final int VANILLA = 0;
    static final int OURS = 1;
    /** 모루 셋째 탭 — 강화석 가공(1.6.0, 상점에서 옮김). 마법부여대엔 없다. */
    static final int PROCESS = 2;

    private StationTabUi() {
    }

    static void register() {

        ScreenEvents.AFTER_INIT.register((minecraft, screen, width, height) -> {

            boolean anvil = screen instanceof AnvilScreen;

            if (!anvil && !(screen instanceof EnchantmentScreen)) {
                return;
            }

            // 탭을 받는 서버가 아니면(다른 서버 · 옛 서버) 그리지 않는다
            if (!ClientPlayNetworking.canSend(StationTabPayload.TYPE)) {
                return;
            }

            ScreenEvents.afterExtract(screen).register((current, graphics, mouseX, mouseY, delta) -> {
                AbstractContainerScreenAccessor panel = (AbstractContainerScreenAccessor) current;
                draw(graphics, minecraft.font, panel.servermod$getLeftPos() + panel.servermod$getImageWidth(),
                        panel.servermod$getTopPos(), anvil, VANILLA, mouseX, mouseY);
            });

            // 탭 자리는 창 바깥이라 그냥 두면 "밖을 눌렀다"로 들고 있던 걸 떨어뜨린다 — 탭을 눌렀으면 창엔 안 넘긴다
            ScreenMouseEvents.allowMouseClick(screen).register((current, event) ->
                    event.button() != 0 || !pressed(current, event.x(), event.y(), anvil));
        });
    }

    /** 바닐라 창에서 이 자리를 눌렀다 — 탭이면 true(아래 탭이면 서버에 알린다). */
    static boolean pressed(net.minecraft.client.gui.screens.Screen current, double x, double y, boolean anvil) {

        AbstractContainerScreenAccessor panel = (AbstractContainerScreenAccessor) current;
        int hit = hit(x, y, panel.servermod$getLeftPos() + panel.servermod$getImageWidth(), panel.servermod$getTopPos(), anvil);

        if (hit < 0) {
            return false;
        }

        if (hit == OURS) {
            send(new StationTabPayload(anvil ? StationTabPayload.REINFORCE : StationTabPayload.ENCHANT));
            click();
        } else if (hit == PROCESS) {
            send(new StationTabPayload(StationTabPayload.PROCESS));
            click();
        }

        return true;
    }

    /** 미리보기({@link DevPreview}) — 탭의 가운데. {@code right} · {@code top} 은 창의 오른쪽 끝 · 위 끝. */
    static int[] previewTab(int right, int top, int tab) {
        return new int[]{right + TAB_W / 2, top + TAB_TOP + tab * TAB_STEP + TAB_H / 2};
    }

    /**
     * 우리 창 신호를 받았는데 바닐라 창이 떠 있으면 — 서버는 닫기 신호 없이 자기 쪽만 닫았다(신호가 오면 창이 한 번 닫히며
     * 마우스가 가운데로 튄다). 클라이언트도 조용히 가방 창으로 돌려놓고, 부르는 쪽이 바로 우리 창을 띄운다.
     */
    static void leaveVanilla(Minecraft minecraft) {
        if (minecraft.player != null && minecraft.player.containerMenu != minecraft.player.inventoryMenu) {
            minecraft.player.containerMenu = minecraft.player.inventoryMenu;
        }
    }

    /** 탭 둘을 그린다. {@code right} · {@code top} 은 창의 오른쪽 끝 · 위 끝, {@code active} 는 지금 보는 쪽. */
    static void draw(GuiGraphicsExtractor g, Font font, int right, int top, boolean anvil, int active,
                     int mouseX, int mouseY) {

        // 창 꾸미기 팩이 켜져 있으면 바닐라 창도 잎색이라 위 탭도 잎색으로(회색이면 따로 논다, 11-17 화면 확인)
        boolean leaf = InventoryLayout.enabled();

        for (int tab = 0; tab < tabs(anvil); tab++) {

            boolean on = tab == active;
            boolean hover = !on && hit(mouseX, mouseY, right, top, anvil) == tab;
            // 보는 쪽은 창 테두리를 덮어 붙어 보이게, 아닌 쪽은 테두리 밖에서 조금 짧게
            int x = on ? right - 2 : right;
            int w = on ? TAB_W + 2 : TAB_W - 2;
            int y = top + TAB_TOP + tab * TAB_STEP;

            if (tab == VANILLA && !leaf) {
                box(g, x, y, w, TAB_H, 2, on || hover ? C_VANILLA : C_VANILLA_OFF, C_VANILLA_EDGE);
            } else if (tab == VANILLA) {
                // 팩의 블록 면 창 색(tools/wintergui/blockface.py D2: 마법 부여대 = 흑요석, 모루 = 쇠)
                int panel = anvil ? C_SMITHY : C_LIBRARY;
                box(g, x, y, w, TAB_H, 2, on || hover ? panel : anvil ? C_SMITHY_OFF : C_LIBRARY_OFF,
                        anvil ? C_SMITHY_EDGE : C_LIBRARY_EDGE);
            } else {
                box(g, x, y, w, TAB_H, 2, on ? C_PANEL : hover ? C_TAB_HOVER : C_TAB, C_OUTLINE);
            }
            if (on && tab == VANILLA && !leaf) {
                // 바닐라 창과 맞닿은 테두리를 지워 한 판으로 보이게. 우리 창은 색 묶음(나무 틀 등)마다 테두리가 달라
                // 지우지 않고 테두리끼리 맞닿게 둔다
                g.fill(x, y + 1, x + 2, y + TAB_H - 1, C_VANILLA);
            }

            g.item(icon(anvil, tab), right + (on ? 3 : 2), y + 3);
        }

        int over = hit(mouseX, mouseY, right, top, anvil);
        if (over >= 0) {
            g.setTooltipForNextFrame(font, Component.literal(name(anvil, over)), mouseX, mouseY);
        }
    }

    /** 탭 수 — 모루는 셋(모루 · 추가 강화 · 가공), 마법부여대는 둘. */
    static int tabs(boolean anvil) {
        return anvil ? 3 : 2;
    }

    /** 누른 자리가 어느 탭인지(마법부여대 — 탭 둘) — 없으면 -1. */
    static int hit(double mx, double my, int right, int top) {
        return hit(mx, my, right, top, false);
    }

    /** 누른 자리가 어느 탭인지 — 없으면 -1. */
    static int hit(double mx, double my, int right, int top, boolean anvil) {
        for (int tab = 0; tab < tabs(anvil); tab++) {
            if (inside(mx, my, right - 2, top + TAB_TOP + tab * TAB_STEP, TAB_W + 2, TAB_H)) {
                return tab;
            }
        }
        return -1;
    }

    private static ItemStack icon(boolean anvil, int tab) {
        if (tab == VANILLA) {
            return new ItemStack(anvil ? Items.ANVIL : Items.ENCHANTING_TABLE);
        }
        if (tab == PROCESS) {
            return new ItemStack(ModItems.PROCESSED_ENCHANT_STONE);
        }
        return new ItemStack(anvil ? ModItems.REINFORCE_HAMMER : ModItems.ENCHANT_STONE);
    }

    private static String name(boolean anvil, int tab) {
        if (tab == VANILLA) {
            return anvil ? "모루" : "마법 부여";
        }
        if (tab == PROCESS) {
            return "강화석 가공";
        }
        return anvil ? "추가 강화 (강화 망치)" : "특별 마법 부여 (강화석)";
    }
}
