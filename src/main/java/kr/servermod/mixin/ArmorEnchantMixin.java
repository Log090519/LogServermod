package kr.servermod.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import kr.servermod.enchant.ArmorEffects;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * 방어구 특별 인챈트 셋(1.7.0, {@link ArmorEffects}) — Fabric 이벤트로는 못 바꾸는 값.
 *
 * <ul>
 *   <li>맑은 정신: 효과가 걸리는 길목({@code addEffect})에서 멀미 · 실명 · 어둠의 시간을 줄인다.</li>
 *   <li>사뿐: 몬스터가 사람을 알아채는 거리 배수({@code getVisibilityPercent} — 바닐라가 웅크림 · 투명 · 머리 장식을 여기서
 *       곱한다)에 더 곱한다.</li>
 *   <li>재빠른 몸놀림: 사다리 · 덩굴 · 비계에서 오를 때 맞추는 세로 속도(0.2)와 내려갈 때 막는 속도(-0.15). 사람 움직임은
 *       클라이언트가 계산하므로 이 믹스인은 공용(양쪽)이어야 한다.</li>
 * </ul>
 */
@Mixin(LivingEntity.class)
public class ArmorEnchantMixin {

    @ModifyVariable(method = "addEffect(Lnet/minecraft/world/effect/MobEffectInstance;Lnet/minecraft/world/entity/Entity;)Z",
            at = @At("HEAD"), argsOnly = true)
    private MobEffectInstance servermod$clearMind(MobEffectInstance effect) {
        return ArmorEffects.clearMind((LivingEntity) (Object) this, effect);
    }

    @ModifyReturnValue(method = "getVisibilityPercent", at = @At("RETURN"))
    private double servermod$softStep(double percent, Entity looker) {
        return ArmorEffects.softStep((LivingEntity) (Object) this, looker, percent);
    }

    @ModifyExpressionValue(method = "handleRelativeFrictionAndCalculateMovement", at = @At(value = "CONSTANT", args = "doubleValue=0.2"))
    private double servermod$climbUp(double up) {
        return ArmorEffects.climbUp((LivingEntity) (Object) this, up);
    }

    @WrapOperation(method = "handleOnClimbable", at = @At(value = "INVOKE", target = "Ljava/lang/Math;max(DD)D"))
    private double servermod$climbDown(double y, double floor, Operation<Double> original) {
        return original.call(y, ArmorEffects.climbDown((LivingEntity) (Object) this, floor));
    }
}
