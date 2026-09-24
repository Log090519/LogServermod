package kr.servermod.mixin;

import kr.servermod.cosmetic.WandManager;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 폭죽 지팡이가 쏜 폭죽은 터져도 아무도 다치지 않게 한다.
 *
 * <p>바닐라 폭죽은 별(폭발 효과)이 달려 있으면 터질 때 주변 5칸 안의 생명체에게 피해를 준다
 * ({@code FireworkRocketEntity.dealExplosionDamage}). 코스메틱으로 쏜 폭죽에 친구가 맞아 죽으면
 * 안 되므로, 지팡이가 붙인 표식이 있는 폭죽만 피해 계산을 건너뛴다. 불꽃·소리는 그대로다
 * (터지는 모양은 별도의 엔티티 이벤트로 클라이언트가 그린다).
 */
@Mixin(FireworkRocketEntity.class)
public class FireworkNoDamageMixin {

    @Inject(method = "dealExplosionDamage", at = @At("HEAD"), cancellable = true)
    private void servermod$cosmeticNoDamage(ServerLevel level, CallbackInfo info) {

        if (((Entity) (Object) this).entityTags().contains(WandManager.COSMETIC_TAG)) {
            info.cancel();
        }
    }
}
