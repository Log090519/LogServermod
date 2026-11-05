package kr.servermod.mixin;

import kr.servermod.plot.PlotWorld;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 시즌패스 부지(1.5.0)는 건축 전용 — 몹(스폰 알 · 골렘 · 위더 · 번식 · 발사기) · 불붙은 TNT · TNT 광산 수레 · 엔드 수정 · 번개 · 화염구는
 * 생기지 않는다({@link PlotWorld#denied}). 「부지 나가기」 주민은 태그가 있어 들어간다.
 */
@Mixin(ServerLevel.class)
public abstract class PlotEntityMixin {

    @Inject(method = "addFreshEntity", at = @At("HEAD"), cancellable = true)
    private void servermod$buildOnly(Entity entity, CallbackInfoReturnable<Boolean> info) {
        if (PlotWorld.inWorld((ServerLevel) (Object) this) && PlotWorld.denied(entity)) {
            info.setReturnValue(false);
        }
    }
}
