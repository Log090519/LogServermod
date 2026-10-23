package kr.servermod.mixin;

import kr.servermod.client.InventoryLayout;
import kr.servermod.client.InventoryRecipeBook;
import net.minecraft.client.gui.screens.recipebook.RecipeBookComponent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 레시피북을 넓어진 인벤토리(새 창, {@link InventoryLayout}) 바로 왼쪽에 붙인다. 바닐라 자리 계산은 인벤토리 폭 176 을 전제로
 * 레시피북을 가운데에서 86 칸 왼쪽에 두어서, 넓은 창이면 둘이 겹친다. 인벤토리 화면이 열 때 창 폭을 알려 주고
 * ({@link InventoryRecipeBook#servermod$setPanelWidth}), 둘을 합친 덩어리를 가운데에 놓는다. 좁은 화면(레시피북만 보이는 모드)은 바닐라 그대로.
 */
@Mixin(RecipeBookComponent.class)
public abstract class RecipeBookComponentMixin implements InventoryRecipeBook {

    /** 인벤토리 화면이 알려 주는 창 폭 — 다른 화면(제작대 · 화로 …)의 레시피북이면 0. */
    @Unique
    private int servermod$panelWidth;

    @Shadow
    private int width;

    @Shadow
    private boolean widthTooNarrow;

    @Shadow
    public abstract boolean isVisible();

    @Override
    public void servermod$setPanelWidth(int panelWidth) {
        this.servermod$panelWidth = panelWidth;
    }

    /** 인벤토리 창 왼쪽 자리 — 레시피북이 열려 있으면 둘을 합친 덩어리를 가운데에. */
    @Inject(method = "updateScreenPosition", at = @At("HEAD"), cancellable = true)
    private void servermod$screenPosition(int screenWidth, int imageWidth, CallbackInfoReturnable<Integer> info) {
        if (servermod$panelWidth > 0) {
            info.setReturnValue(isVisible() && !widthTooNarrow
                    ? InventoryLayout.bookLeft(screenWidth, imageWidth) + InventoryLayout.BOOK_WIDTH + InventoryLayout.BOOK_GAP
                    : (screenWidth - imageWidth) / 2);
        }
    }

    /** 레시피북 왼쪽 자리 — 위 덩어리의 왼쪽 끝. */
    @Inject(method = "getXOrigin", at = @At("HEAD"), cancellable = true)
    private void servermod$xOrigin(CallbackInfoReturnable<Integer> info) {
        if (servermod$panelWidth > 0 && !widthTooNarrow) {
            info.setReturnValue(InventoryLayout.bookLeft(width, servermod$panelWidth));
        }
    }

    /** 분류 탭 자리 — 바닐라는 getXOrigin 을 안 쓰고 바닐라 자리로 다시 센다(그대로 두면 탭이 레시피북 검색창 위에 겹친다). */
    @ModifyVariable(method = "updateTabs", at = @At("STORE"), ordinal = 0)
    private int servermod$tabX(int x) {
        return servermod$panelWidth > 0 && !widthTooNarrow ? InventoryLayout.bookLeft(width, servermod$panelWidth) - 30 : x;
    }
}
