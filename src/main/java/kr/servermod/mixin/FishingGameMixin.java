package kr.servermod.mixin;

import kr.servermod.fishing.FishingGame;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 낚시 판정(1.7.0, {@link FishingGame}) — 입질(찌가 잠김) 중에 줄을 당기면 바닐라처럼 바로 낚지 않고 판정 창을 연다.
 * 판이 끝날 때까지는 줄을 다시 당겨도 걷히지 않고, 찌는 잠긴 채 멈춰 있다(입질이 풀리지 않게 {@code catchingFish} 를 건너뛴다).
 * 엔티티를 낚은 경우(찌가 몹에 걸림)와 입질이 없을 때는 바닐라 그대로.
 */
@Mixin(FishingHook.class)
public abstract class FishingGameMixin {

    @Shadow
    private int nibble;

    @Shadow
    private Entity hookedIn;

    @Shadow
    @Final
    private int luck;

    @Inject(method = "retrieve", at = @At("HEAD"), cancellable = true)
    private void servermod$duel(ItemStack rod, CallbackInfoReturnable<Integer> cir) {

        FishingHook self = (FishingHook) (Object) this;

        if (self.level().isClientSide()) {
            return;
        }
        if (FishingGame.fighting(self)) {
            // 판 중 — 줄은 그대로, 내구도도 안 준다
            cir.setReturnValue(0);
            return;
        }
        if (hookedIn == null && nibble > 0 && FishingGame.begin(self, rod, luck)) {
            cir.setReturnValue(0);
        }
    }

    @Inject(method = "catchingFish", at = @At("HEAD"), cancellable = true)
    private void servermod$hold(BlockPos pos, CallbackInfo ci) {
        if (FishingGame.fighting((FishingHook) (Object) this)) {
            ci.cancel();
        }
    }
}
