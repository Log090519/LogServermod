package kr.servermod.mixin;

import kr.servermod.plot.LobbyProtection;
import kr.servermod.plotworld.PlotWorld;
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
 * 부지 월드에서 피스톤이 자기 부지 밖의 블록을 건드리지 못하게 한다.
 *
 * <p>막지 않으면 가장자리 피스톤으로 블록을 도로에 밀어 놓거나(부술 수 없는 쓰레기가 된다),
 * 끈끈이 피스톤으로 도로 블록을 끌어와 도로에 구멍을 낼 수 있다. 밀릴 블록·도착 자리·부서질
 * 블록·내밀 머리 자리가 모두 피스톤과 같은 부지(붙은 내 칸 사이 도로 포함) 안일 때만 움직인다.
 * 하나라도 벗어나면 피스톤이 막힌 것처럼 그대로 있는다(바닐라에서 밀 블록이 너무 많을 때와 같다).
 *
 * <p>높이는 보지 않는다 — 부지는 기둥째 내 것이라 위아래로 미는 건 괜찮다.
 */
@Mixin(PistonStructureResolver.class)
public abstract class PistonStayInPlotMixin {

    @Shadow @Final private Level level;
    @Shadow @Final private BlockPos pistonPos;
    @Shadow @Final private boolean extending;
    @Shadow @Final private BlockPos startPos;
    @Shadow @Final private Direction pushDirection;
    @Shadow @Final private List<BlockPos> toPush;
    @Shadow @Final private List<BlockPos> toDestroy;

    @Inject(method = "resolve", at = @At("RETURN"), cancellable = true)
    private void servermod$stayInPlot(CallbackInfoReturnable<Boolean> info) {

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
                return;
            }
        }

        if (level.dimension() != PlotWorld.KEY) {
            return;
        }

        // 머리는 밀 게 없어도 앞 칸으로 나온다
        boolean inside = !extending || PlotWorld.sameArea(pistonPos, startPos);

        for (BlockPos pos : toPush) {
            inside &= PlotWorld.sameArea(pistonPos, pos)
                    && PlotWorld.sameArea(pistonPos, pos.relative(pushDirection));
        }

        for (BlockPos pos : toDestroy) {
            inside &= PlotWorld.sameArea(pistonPos, pos);
        }

        if (!inside) {
            info.setReturnValue(false);
        }
    }
}
