package kr.servermod.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import kr.servermod.event.VoyageEvent;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.projectile.FishingHook;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * 바다 월드(선장 여행, {@link VoyageEvent})에서 낚시 2배(10-24 사용자) — 입질까지 기다리는 시간(100~600틱)과 물고기가 다가오는 시간
 * (20~80틱)을 반으로. 찌가 잠겨 있는 틈(20~40틱, 낚아챌 시간)은 그대로 둔다 — 줄이면 빨라지는 게 아니라 놓치기 쉬워진다.
 */
@Mixin(FishingHook.class)
public abstract class FishingSpeedMixin {

    @WrapOperation(method = "catchingFish", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/util/Mth;nextInt(Lnet/minecraft/util/RandomSource;II)I"))
    private int servermod$seaSpeed(RandomSource random, int min, int max, Operation<Integer> original) {
        int value = original.call(random, min, max);
        if (max != 40 && VoyageEvent.inSea(((FishingHook) (Object) this).level())) {
            return Math.max(1, value / 2);
        }
        return value;
    }
}
