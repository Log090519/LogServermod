package kr.servermod.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import kr.servermod.client.BigFishPose;
import net.minecraft.client.model.ArmedModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.world.entity.HumanoidArm;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * 두 팔로 안는 대어({@link BigFishPose})는 들어 올린 팔을 따라가지 않고 몸 앞 예전 자리에 그린다(1.7.0) — 대어 3D 모델의
 * 3인칭 크기 · 자리 값이 바닐라 "물건 듦" 팔에 맞춰져 있어서, 그 팔 각도로 잠깐 되돌려 손 자리를 잡는다.
 */
@Mixin(ItemInHandLayer.class)
public abstract class BigFishCarryMixin {

    @WrapOperation(method = "submitArmWithItem", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/model/ArmedModel;translateToHand(Lnet/minecraft/client/renderer/entity/state/EntityRenderState;Lnet/minecraft/world/entity/HumanoidArm;Lcom/mojang/blaze3d/vertex/PoseStack;)V"))
    private void servermod$carryBigFish(ArmedModel<?> model, EntityRenderState state, HumanoidArm arm, PoseStack pose,
                                         Operation<Void> original) {
        if (model instanceof HumanoidModel<?> humanoid && state instanceof HumanoidRenderState humanoidState
                && BigFishPose.holding(humanoidState) == arm) {
            BigFishPose.translateToFish(humanoid, humanoidState, arm, () -> original.call(model, state, arm, pose));
            return;
        }
        original.call(model, state, arm, pose);
    }
}
