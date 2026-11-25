package kr.servermod.mixin;

import kr.servermod.enchant.EnchantEffects;
import kr.servermod.story.StoryMode;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * 특별 인챈트가 피해량을 바꿀 수 있게 한다 (광폭 / 선빵필승 / 맥가이버 도끼 / 돌머리). 원정 스토리 모드 난이도 배수도 여기서.
 *
 * <p>Fabric 의 {@code ServerLivingEntityEvents.ALLOW_DAMAGE} 는 허용/차단만 되고 값을
 * 못 고친다. 피해가 실제로 들어가는 길목인 {@code hurtServer} 의 인자를 직접 바꾼다.
 */
@Mixin(LivingEntity.class)
public class LivingEntityDamageMixin {

    @ModifyVariable(method = "hurtServer", at = @At("HEAD"), argsOnly = true)
    private float servermod$applySpecialEnchants(float amount, ServerLevel level,
                                                 DamageSource source) {

        float changed = EnchantEffects.modifyDamage((LivingEntity) (Object) this, source, amount);
        // 원정 스토리 모드 난이도 — 받는 피해 ×, 주는 피해 ÷ (10-29)
        return StoryMode.scale((LivingEntity) (Object) this, source, changed);
    }
}
