package kr.servermod.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import kr.servermod.event.VoyageEvent;
import kr.servermod.fishing.FishingSpots;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.projectile.FishingHook;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/**
 * 낚시 스팟에서 낚시 2배 — 입질까지 기다리는 시간과 물고기가 다가오는 시간(20~80틱)을 반으로. 10-24 엔 바다 월드(선장 여행,
 * {@link VoyageEvent}) 어디서나 2배였는데, 1.7.0(11-22 사용자 "모든 물 스팟이 낚시 속도 2배였으나, 이를 수정하고 … 낚시 스팟이
 * 보이게")부터는 찌가 눈에 보이는 낚시 스팟({@link FishingSpots}) 안에 떨어졌을 때만이다. 찌가 잠겨 있는 틈(20~40틱, 낚아챌 시간)은 그대로 둔다 — 줄이면 빨라지는 게 아니라 놓치기 쉬워진다.
 *
 * <p>입질 기다림은 바닐라가 100~600틱을 뽑고 미끼 몫(한 단계 100틱)을 빼며, 0 이하면 다음 틱에 다시 뽑는다. 예전엔 뽑은 값을 먼저
 * 반으로 줄여서(50~300) 미끼 III(300)을 빼면 늘 0 이하 — 입질이 영영 안 와 미끼 낚싯대가 오히려 느렸다(11-02 사용자). 그래서 미끼를
 * 뺀 <b>남은 시간</b>을 반으로 줄인다({@link VoyageEvent#seaLure}).
 */
@Mixin(FishingHook.class)
public abstract class FishingSpeedMixin {

    @Shadow
    private int timeUntilLured;

    /** 물고기가 다가오는 시간(20~80틱)만 반으로 — 입질 기다림(100~600)은 아래에서 미끼를 뺀 뒤에. */
    @WrapOperation(method = "catchingFish", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/util/Mth;nextInt(Lnet/minecraft/util/RandomSource;II)I"))
    private int servermod$seaSpeed(RandomSource random, int min, int max, Operation<Integer> original) {
        int value = original.call(random, min, max);
        if (max == 80 && FishingSpots.inSpot((FishingHook) (Object) this)) {
            return Math.max(1, value / 2);
        }
        return value;
    }

    /** 입질 기다림 = 뽑은 값 - 미끼 몫 — 바다에선 그 남은 시간이 반이 되게 미끼 몫을 바꿔 준다. */
    @ModifyExpressionValue(method = "catchingFish", at = @At(value = "FIELD",
            target = "Lnet/minecraft/world/entity/projectile/FishingHook;lureSpeed:I", opcode = Opcodes.GETFIELD))
    private int servermod$seaLure(int lure) {
        if (!FishingSpots.inSpot((FishingHook) (Object) this)) {
            return lure;
        }
        return VoyageEvent.seaLure(timeUntilLured, lure);
    }
}
