package kr.servermod.mixin;

import kr.servermod.travel.ExtraWorlds;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseFireBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 월드 2 · 3 에서도 네더 차원문에 불이 붙게(11-11 사용자 "공용 네더로"). 바닐라는 본 월드 · 네더에서만 차원문을 연다.
 * 타면 모두가 쓰는 네더로 가고(바닐라가 네더가 아닌 곳에서 타면 네더로 보냄), 네더에서 나오면 본 월드로 간다.
 */
@Mixin(BaseFireBlock.class)
public abstract class ExtraWorldPortalMixin {

    @Inject(method = "inPortalDimension", at = @At("HEAD"), cancellable = true)
    private static void servermod$portalInExtraWorlds(Level level, CallbackInfoReturnable<Boolean> info) {
        if (ExtraWorlds.isExtra(level)) {
            info.setReturnValue(true);
        }
    }
}
