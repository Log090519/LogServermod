package kr.servermod.client;

import kr.servermod.ServerMod;
import kr.servermod.pass.OpenPassPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.ImageButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.WidgetSprites;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.util.List;

/**
 * 인벤토리 화면의 시즌패스 단추 — 레시피북 단추 바로 오른쪽(10-05 사용자: "레시피북처럼 버튼 하나").
 *
 * <p>누르면 서버에 {@link OpenPassPayload} 를 보내고, 서버가 시즌패스 창을 연다. 그 신호를 받는 서버(우리 서버)에서만
 * 단추가 생긴다 — 다른 서버나 혼자 하는 월드에선 안 보인다(미리보기 중은 예외, {@link DevPreview}).
 *
 * <p>레시피북을 열고 닫으면 인벤토리가 옆으로 밀리며 레시피북 단추도 따라 옮겨진다. 그래서 그리기 직전마다
 * 레시피북 단추 자리를 보고 그 오른쪽에 붙인다. 그림은 {@code tools/passbutton/draw.py}.
 *
 * <p>창작 모드 인벤토리엔 레시피북 단추가 없어서 창 오른쪽 바깥 위에 붙인다(10-10 사용자: "/시즌패스" 를 관리자 전용으로
 * 돌리며 창작 화면에도 들어가는 길이 필요했다).
 */
final class PassButton {

    private static final WidgetSprites SPRITES = new WidgetSprites(
            Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "season_pass/button"),
            Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "season_pass/button_highlighted"));

    /** 레시피북 단추(20 × 18)와의 간격 포함 — 바로 옆 2칸 띄움. */
    private static final int OFFSET_X = 22;

    /** 창작 인벤토리 창 크기(바닐라 {@code CreativeModeInventoryScreen} 의 imageWidth·imageHeight). */
    private static final int CREATIVE_W = 195;
    private static final int CREATIVE_H = 136;

    private PassButton() {
    }

    static void register() {

        ScreenEvents.AFTER_INIT.register((minecraft, screen, width, height) -> {

            if (!(screen instanceof InventoryScreen) && !(screen instanceof CreativeModeInventoryScreen)) {
                return;
            }

            if (!ClientPlayNetworking.canSend(OpenPassPayload.TYPE) && DevPreview.MODE == null) {
                return;
            }

            if (screen instanceof CreativeModeInventoryScreen) {
                Screens.getWidgets(screen).add(button((width - CREATIVE_W) / 2 + CREATIVE_W + 2,
                        (height - CREATIVE_H) / 2));
                return;
            }

            List<AbstractWidget> widgets = Screens.getWidgets(screen);
            ImageButton recipeBook = recipeBookButton(widgets, null);

            if (recipeBook == null) {
                return;
            }

            ImageButton pass = button(recipeBook.getX() + OFFSET_X, recipeBook.getY());
            widgets.add(pass);

            // 레시피북을 여닫으면 그 단추가 옮겨진다 — 그릴 때마다 옆에 다시 붙인다
            ScreenEvents.beforeExtract(screen).register((current, graphics, mouseX, mouseY, delta) -> {
                ImageButton book = recipeBookButton(Screens.getWidgets(current), pass);
                if (book != null) {
                    pass.setX(book.getX() + OFFSET_X);
                    pass.setY(book.getY());
                }
            });
        });
    }

    private static ImageButton button(int x, int y) {
        ImageButton pass = new ImageButton(x, y, 20, 18, SPRITES,
                button -> {
                    if (ClientPlayNetworking.canSend(OpenPassPayload.TYPE)) {
                        ClientPlayNetworking.send(OpenPassPayload.INSTANCE);
                    }
                },
                Component.literal("시즌패스"));
        pass.setTooltip(Tooltip.create(Component.literal("시즌패스")));
        return pass;
    }

    /** 인벤토리 화면의 그림 단추는 레시피북 단추 하나뿐이다(우리 것은 빼고 찾는다). */
    private static ImageButton recipeBookButton(List<AbstractWidget> widgets, ImageButton except) {
        for (AbstractWidget widget : widgets) {
            if (widget instanceof ImageButton image && image != except) {
                return image;
            }
        }
        return null;
    }
}
