package kr.servermod.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import kr.servermod.enchant.ArmorEffects;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * 방어구 특별 인챈트 둘(1.7.0, {@link ArmorEffects}) — Fabric 이벤트로는 못 바꾸는 값.
 *
 * <ul>
 *   <li>맑은 정신: 효과가 걸리는 길목({@code addEffect})에서 멀미 · 실명 · 어둠의 시간을 줄인다.</li>
 *   <li>사뿐: 몬스터가 사람을 알아채는 거리 배수({@code getVisibilityPercent} — 바닐라가 웅크림 · 투명 · 머리 장식을 여기서
 *       곱한다)에 더 곱한다.</li>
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
}
