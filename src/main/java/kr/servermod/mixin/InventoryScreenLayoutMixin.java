package kr.servermod.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import kr.servermod.client.InventoryBookCover;
import kr.servermod.client.InventoryLayout;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenPosition;
import net.minecraft.client.gui.screens.inventory.AbstractRecipeBookScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.gui.screens.recipebook.RecipeBookComponent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.InventoryMenu;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 인벤토리 화면을 새 창(A안, 10-23 사용자)으로 — 크기 · 칸 자리 · 바탕 그림 · 캐릭터 자리 · 레시피북 단추 자리를 바꾼다.
 * 그리는 것과 자리 숫자는 {@link InventoryLayout}. 창작 인벤토리는 다른 화면이라 그대로다.
 * 창 꾸미기 리소스팩을 끄면({@link InventoryLayout#enabled}) 바닐라 그대로 — 옮겼던 칸도 제자리로(11-04).
 */
@Mixin(InventoryScreen.class)
public abstract class InventoryScreenLayoutMixin extends AbstractRecipeBookScreen<InventoryMenu> {

    private InventoryScreenLayoutMixin(InventoryMenu menu, RecipeBookComponent<?> book, Inventory inventory, Component title) {
        super(menu, book, inventory, title);
    }

    /** 바닐라 init 이 크기로 가운데를 잡기 전에 새 크기와 칸 자리를 넣는다. */
    @Inject(method = "init", at = @At("HEAD"))
    private void servermod$layout(CallbackInfo info) {
        if (InventoryLayout.enabled()) {
            ((AbstractContainerScreenAccessor) (Object) this).servermod$setImageWidth(InventoryLayout.WIDTH);
            ((AbstractContainerScreenAccessor) (Object) this).servermod$setImageHeight(InventoryLayout.HEIGHT);
            InventoryLayout.placeSlots(this.menu);
        } else {
            // 창 꾸미기 팩을 끄면 바닐라 창 — 전에 옮겨 둔 칸을 제자리로(11-04)
            InventoryLayout.restoreSlots(this.menu);
        }
    }

    /** "제작" 제목 — 새 창엔 두지 않는다(칸 모양으로 보인다). */
    @Inject(method = "extractLabels", at = @At("HEAD"), cancellable = true)
    private void servermod$noLabels(GuiGraphicsExtractor graphics, int mouseX, int mouseY, CallbackInfo info) {
        if (InventoryLayout.enabled()) {
            info.cancel();
        }
    }

    /** 바닐라 인벤토리 그림 대신 우리 판 셋. */
    @WrapOperation(method = "extractBackground", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;blit(Lcom/mojang/blaze3d/pipeline/RenderPipeline;Lnet/minecraft/resources/Identifier;IIFFIIII)V"))
    private void servermod$panels(GuiGraphicsExtractor graphics, RenderPipeline pipeline, Identifier texture, int x, int y, float u, float v,
                                  int width, int height, int textureWidth, int textureHeight, Operation<Void> original) {
        if (InventoryLayout.enabled()) {
            // 좁은 화면에서 레시피북이 덮으면 아무것도 안 그린다(InventoryBookCover)
            if (!((InventoryBookCover) (Object) this).servermod$bookCovers()) {
                InventoryLayout.drawBackground(graphics, this.font, this.leftPos, this.topPos, this.menu);
            }
        } else {
            original.call(graphics, pipeline, texture, x, y, u, v, width, height, textureWidth, textureHeight);
        }
    }

    /** 캐릭터 — 가운데 판 위쪽에 크게. */
    @WrapOperation(method = "extractBackground", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/screens/inventory/InventoryScreen;extractEntityInInventoryFollowsMouse(Lnet/minecraft/client/gui/GuiGraphicsExtractor;IIIIIFFFLnet/minecraft/world/entity/LivingEntity;)V"))
    private void servermod$character(GuiGraphicsExtractor graphics, int x0, int y0, int x1, int y1, int size, float yOffset,
                                     float mouseX, float mouseY, LivingEntity entity, Operation<Void> original) {
        if (InventoryLayout.enabled()) {
            if (((InventoryBookCover) (Object) this).servermod$bookCovers()) {
                return;
            }
            original.call(graphics, this.leftPos + InventoryLayout.CHARACTER_X0, this.topPos + InventoryLayout.CHARACTER_Y0,
                    this.leftPos + InventoryLayout.CHARACTER_X1, this.topPos + InventoryLayout.CHARACTER_Y1,
                    InventoryLayout.CHARACTER_SIZE, yOffset, mouseX, mouseY, entity);
        } else {
            original.call(graphics, x0, y0, x1, y1, size, yOffset, mouseX, mouseY, entity);
        }
    }

    /** 레시피북 단추 — 제작 칸 왼쪽. */
    @Inject(method = "getRecipeBookButtonPosition", at = @At("HEAD"), cancellable = true)
    private void servermod$recipeButton(CallbackInfoReturnable<ScreenPosition> info) {
        if (InventoryLayout.enabled()) {
            info.setReturnValue(new ScreenPosition(this.leftPos + InventoryLayout.RECIPE_BUTTON_X,
                    this.topPos + InventoryLayout.RECIPE_BUTTON_Y));
        }
    }
}
