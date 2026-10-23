package kr.servermod.mixin;

import kr.servermod.client.WinterHotbar;
import net.minecraft.client.gui.Hud;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/**
 * 핫바 판 그림을 겨울 꾸미기로 바꿔 그린다 — 켬/끔은 {@link WinterHotbar}(10-23). {@code extractItemHotbar} 의 첫 그리기가 핫바 판이다
 * (그다음이 고른 칸 테두리 · 보조 손 칸).
 */
@Mixin(Hud.class)
public class HotbarSpriteMixin {

    @ModifyArg(method = "extractItemHotbar", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;blitSprite(Lcom/mojang/blaze3d/pipeline/RenderPipeline;Lnet/minecraft/resources/Identifier;IIII)V",
            ordinal = 0), index = 1)
    private Identifier servermod$winterHotbar(Identifier sprite) {
        return WinterHotbar.sprite(sprite);
    }
}
