package kr.servermod.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import kr.servermod.fishing.FishSpecies;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 1인칭에서 대어를 들면 두 팔이 같이 보이게(1.7.0, 11-23 사용자 "손도 좀 보이게 만들어줘 들때").
 * 바닐라는 손에 뭘 들면 팔을 안 그린다 — 대어(3D 로 크게 보임)를 쓰는 손에 들었고 다른 손이 비었으면, 빈손일 때의 팔 두 개를
 * 화면 양쪽 아래에 그려서 물고기를 두 손으로 받친 것처럼 보이게 한다. 물고기 자리는 모델의 1인칭 표시 값({@code tools/fish/big3d.py}).
 */
@Mixin(ItemInHandRenderer.class)
public abstract class BigFishHandsMixin {

    @Shadow
    private void renderPlayerArm(PoseStack poseStack, SubmitNodeCollector collector, int light, float equippedProgress,
                                 float swingProgress, HumanoidArm arm) {
    }

    @Inject(method = "submitArmWithItem", at = @At("HEAD"))
    private void servermod$bigFishHands(AbstractClientPlayer player, float partialTick, float pitch, InteractionHand hand,
                                        float swingProgress, ItemStack stack, float equippedProgress, PoseStack poseStack,
                                        SubmitNodeCollector collector, int light, CallbackInfo ci) {
        if (hand != InteractionHand.MAIN_HAND || player.isInvisible() || player.isScoping()
                || !player.getOffhandItem().isEmpty()) {
            return;
        }
        FishSpecies species = FishSpecies.of(stack.getItem());
        if (species == null || !species.tier.big()) {
            return;
        }
        HumanoidArm main = player.getMainArm();
        poseStack.pushPose();
        renderPlayerArm(poseStack, collector, light, equippedProgress, swingProgress, main);
        poseStack.popPose();
        poseStack.pushPose();
        renderPlayerArm(poseStack, collector, light, equippedProgress, 0, main.getOpposite());
        poseStack.popPose();
    }
}
