package kr.servermod.mixin;

import kr.servermod.plot.PlotWorld;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 시즌패스 부지(1.5.0)에 지은 네더 · 엔드 차원문은 안 탄다 — 탔으면 부지 물건을 든 채 진짜 네더 · 엔드로 나갔다. */
@Mixin(Entity.class)
public abstract class PlotPortalMixin {

    @Inject(method = "canUsePortal", at = @At("HEAD"), cancellable = true)
    private void servermod$noPortalsInPlots(boolean allowPassengers, CallbackInfoReturnable<Boolean> info) {
        if (PlotWorld.inWorld(((Entity) (Object) this).level())) {
            info.setReturnValue(false);
        }
    }
}
