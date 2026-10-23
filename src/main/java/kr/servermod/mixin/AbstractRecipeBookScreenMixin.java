package kr.servermod.mixin;

import kr.servermod.client.InventoryBookCover;
import kr.servermod.client.InventoryLayout;
import kr.servermod.client.InventoryRecipeBook;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.AbstractRecipeBookScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.gui.screens.recipebook.RecipeBookComponent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.RecipeBookMenu;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 인벤토리 새 창(넓다)일 때 레시피북 자리 — 창 폭을 레시피북에 알려 주고({@link RecipeBookComponentMixin}), "좁은 화면" 기준도
 * 넓힌다. 바닐라는 화면 폭 379 아래면 레시피북만 보이게 하는데(인벤토리 176 + 레시피북 147 + 여백), 새 창은 그보다 넓다.
 */
@Mixin(AbstractRecipeBookScreen.class)
public abstract class AbstractRecipeBookScreenMixin<T extends RecipeBookMenu> extends AbstractContainerScreen<T>
        implements InventoryBookCover {

    @Shadow
    @Final
    private RecipeBookComponent<?> recipeBookComponent;

    @Shadow
    private boolean widthTooNarrow;

    private AbstractRecipeBookScreenMixin(T menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
    }

    @Unique
    private boolean servermod$newInventory() {
        return (Object) this instanceof InventoryScreen && InventoryLayout.enabled();
    }

    @Inject(method = "init", at = @At("HEAD"))
    private void servermod$tellPanelWidth(CallbackInfo info) {
        ((InventoryRecipeBook) recipeBookComponent)
                .servermod$setPanelWidth(servermod$newInventory() ? this.imageWidth : 0);
    }

    @Override
    public boolean servermod$bookCovers() {
        return widthTooNarrow && recipeBookComponent.isVisible();
    }

    @ModifyConstant(method = "init", constant = @Constant(intValue = 379))
    private int servermod$narrowBelow(int vanilla) {
        return servermod$newInventory() ? InventoryLayout.NARROW_BELOW : vanilla;
    }
}
