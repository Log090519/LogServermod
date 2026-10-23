package kr.servermod.client;

import kr.servermod.ServerMod;
import kr.servermod.coin.CoinsPayload;
import kr.servermod.mixin.AbstractContainerScreenAccessor;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;

/**
 * 인벤토리 화면 위에 내 잎 — 반투명 칸에 잎 그림과 숫자(10-07 사용자가 인벤토리 왼쪽 위에 그려 보여 준 자리와 모양).
 *
 * <p>잎은 서버가 {@link CoinsPayload} 로 알려 준다(접속할 때, 바뀔 때마다). 받은 적이 없으면(다른 서버·혼자 하는 월드)
 * 안 그린다. 패널이 레시피북에 밀려도 따라가게 그릴 때마다 패널 자리를 읽는다. 그림은 {@code tools/leaf/draw.py}.
 */
final class CoinsHud {

    private static final Identifier LEAF = Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "coins/leaf");
    private static final int LEAF_WIDTH = 14;
    private static final int LEAF_HEIGHT = 15;

    /** 칸 안쪽 여백·높이, 패널 위 간격. */
    private static final int PAD = 3;
    private static final int HEIGHT = LEAF_HEIGHT + PAD * 2;
    private static final int GAP = 3;

    /** 반투명 검정 — 바닐라 채팅 바탕과 비슷한 짙기. */
    private static final int BACKGROUND = 0x99000000;

    /** 서버가 알려 준 내 잎. -1 이면 아직 모름(그리지 않는다). */
    private static volatile long coins = -1;

    private CoinsHud() {
    }

    static void register() {

        ClientPlayNetworking.registerGlobalReceiver(CoinsPayload.TYPE, (payload, context) -> coins = payload.coins());
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> coins = -1);

        ScreenEvents.AFTER_INIT.register((minecraft, screen, width, height) -> {
            if (screen instanceof InventoryScreen inventory) {
                ScreenEvents.afterExtract(screen).register((current, graphics, mouseX, mouseY, delta) -> draw(inventory, graphics));
            }
        });
    }

    /** 미리보기({@link DevPreview})는 서버 기능이 꺼진 혼자 월드라 값을 직접 넣는다. */
    static void preview(long value) {
        coins = value;
    }

    /** 서버가 알려 준 내 잎. 모르면 -1 — 인벤토리 새 창이 가방 판 맨 위 줄에 그린다({@link InventoryLayout}). */
    static long coins() {
        return coins;
    }

    private static void draw(InventoryScreen screen, GuiGraphicsExtractor graphics) {

        long value = coins;

        // 인벤토리 새 창은 가방 판 안에 잎을 그린다(10-23 사용자 "잎이 창과 하나가 되게")
        if (value < 0 || InventoryLayout.enabled()) {
            return;
        }

        AbstractContainerScreenAccessor panel = (AbstractContainerScreenAccessor) screen;
        String text = String.format("%,d", value);
        var font = Minecraft.getInstance().font;

        int width = PAD + LEAF_WIDTH + 3 + font.width(text) + PAD + 1;
        int left = panel.servermod$getLeftPos() + 2;
        int top = panel.servermod$getTopPos() - GAP - HEIGHT;

        // 모서리 한 칸씩 깎은 반투명 칸
        graphics.fill(left + 1, top, left + width - 1, top + HEIGHT, BACKGROUND);
        graphics.fill(left, top + 1, left + 1, top + HEIGHT - 1, BACKGROUND);
        graphics.fill(left + width - 1, top + 1, left + width, top + HEIGHT - 1, BACKGROUND);

        graphics.blitSprite(RenderPipelines.GUI_TEXTURED, LEAF, left + PAD, top + PAD, LEAF_WIDTH, LEAF_HEIGHT);
        graphics.text(font, text, left + PAD + LEAF_WIDTH + 3, top + (HEIGHT - 8) / 2 + 1, 0xFFFFFFFF, true);
    }
}
