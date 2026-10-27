package kr.servermod.mixin;

import kr.servermod.lobby.LobbyProtection;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.piston.PistonStructureResolver;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

/**
 * 로비(본 월드 마을, 10-21) 밖의 피스톤이 로비 블록을 밀거나 끌거나 깨거나 머리를 내밀지 못하게 한다 — 막지 않으면 둑 밖에 놓은
 * 피스톤으로 보호 구역 블록을 밀어 넣거나 빼낼 수 있다. 하나라도 걸리면 피스톤이 막힌 것처럼 그대로 있는다.
 * (부지 월드에서 부지 밖을 못 건드리게 하던 부분은 10-27 부지 폐지로 뺐다.)
 */
@Mixin(PistonStructureResolver.class)
public abstract class PistonLobbyMixin {

    @Shadow @Final private Level level;
    @Shadow @Final private BlockPos pistonPos;
    @Shadow @Final private boolean extending;
    @Shadow @Final private BlockPos startPos;
    @Shadow @Final private Direction pushDirection;
    @Shadow @Final private List<BlockPos> toPush;
    @Shadow @Final private List<BlockPos> toDestroy;

    @Inject(method = "resolve", at = @At("RETURN"), cancellable = true)
    private void servermod$stayOutOfLobby(CallbackInfoReturnable<Boolean> info) {

        if (!info.getReturnValueZ()) {
            return;
        }

        // 로비(본 월드 마을, 10-21): 둑 밖(부지 등)의 피스톤은 로비 블록을 밀거나 끌거나 깨거나 머리를 내밀지 못한다
        if (!LobbyProtection.protects(level, pistonPos)) {
            boolean touches = extending && LobbyProtection.protects(level, startPos);
            for (BlockPos pos : toPush) {
                touches |= LobbyProtection.protects(level, pos) || LobbyProtection.protects(level, pos.relative(pushDirection));
            }
            for (BlockPos pos : toDestroy) {
                touches |= LobbyProtection.protects(level, pos);
            }
            if (touches) {
                info.setReturnValue(false);
            }
        }
    }
}
