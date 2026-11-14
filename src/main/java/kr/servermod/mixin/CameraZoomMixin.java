package kr.servermod.mixin;

import kr.servermod.client.CutsceneScreen;
import net.minecraft.client.Camera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 이야기 장면의 망원경 확대({@link CutsceneScreen}) — 장면 중에만 시야를 줄인다(바닐라 망원경과 같은 0.1배). */
@Mixin(Camera.class)
public abstract class CameraZoomMixin {

    @Inject(method = "calculateFov", at = @At("RETURN"), cancellable = true)
    private void servermod$cutsceneZoom(float partialTick, CallbackInfoReturnable<Float> cir) {
        float zoom = CutsceneScreen.zoom() * kr.servermod.client.StorySceneScreen.zoom();
        if (zoom != 1F) {
            cir.setReturnValue(cir.getReturnValue() * zoom);
        }
    }
}
