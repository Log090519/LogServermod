package kr.servermod.mixin;

import kr.servermod.client.BigFishPose;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 대어를 든 사람은 두 팔로 안는다({@link BigFishPose}, 1.7.0). 모델 움직임(걷기 · 웅크리기 · 숨쉬기)을 다 정한 뒤 팔만 바꾼다.
 * 갑옷 모델도 같은 함수로 움직여서 갑옷 팔도 같이 따라온다.
 */
@Mixin(HumanoidModel.class)
public abstract class BigFishPoseMixin {

    @Inject(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/HumanoidRenderState;)V", at = @At("TAIL"))
    private void servermod$hugBigFish(HumanoidRenderState state, CallbackInfo ci) {
        BigFishPose.pose((HumanoidModel<?>) (Object) this, state);
    }
}
