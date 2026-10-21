package kr.servermod.mixin;

import kr.servermod.plot.LobbyProtection;
import kr.servermod.plotworld.PlotWorld;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.FluidState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 부지 월드에서 물·용암이 자기 부지 밖으로 흐르지 못하게 한다.
 *
 * <p>부지 사이 도로는 폭 4 인데 물은 7 칸을 흐른다. 막지 않으면 가장자리에 부은 물이 도로를
 * 덮고 이웃 부지까지 번진다 — 일부러 하면 테러가 된다. 흘러갈 자리와 흘러온 자리가 같은 부지
 * 안일 때만 흐르게 둔다(아래로 떨어지는 것도 같은 기둥이라 그대로 된다). 붙은 내 칸끼리는
 * 사이 도로까지 한 땅이라 그 안에서는 흐른다. 본 월드 로비({@link LobbyProtection})로 밖에서 흘러 들어오는 것도 막는다.
 */
@Mixin(FlowingFluid.class)
public abstract class FluidSpreadMixin {

    @Inject(method = "spreadTo", at = @At("HEAD"), cancellable = true)
    private void servermod$stayInPlot(LevelAccessor level, BlockPos pos, BlockState state,
                                      Direction direction, FluidState fluid, CallbackInfo info) {

        if (level instanceof Level world && world.dimension() == PlotWorld.KEY
                && !PlotWorld.sameArea(pos.relative(direction.getOpposite()), pos)) {
            info.cancel();
        }

        // 로비(본 월드 마을, 10-21): 밖의 물 · 용암이 둑 안으로 흘러 들어오지 못한다. 안에서 안으로는 그대로(분수 등)
        if (level instanceof Level world && LobbyProtection.protects(world, pos)
                && !LobbyProtection.protects(world, pos.relative(direction.getOpposite()))) {
            info.cancel();
        }
    }
}
