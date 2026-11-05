package kr.servermod.mixin;

import kr.servermod.lobby.LobbyProtection;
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
 * 로비(본 월드 마을, {@link LobbyProtection}) 밖의 물 · 용암이 둑 안으로 흘러 들어오지 못하게 한다. 안에서 안으로는 그대로(분수 등).
 * (부지 월드에서 부지 밖으로 못 흐르게 하던 부분은 10-27 부지 폐지로 뺐다.)
 */
@Mixin(FlowingFluid.class)
public abstract class FluidSpreadMixin {

    @Inject(method = "spreadTo", at = @At("HEAD"), cancellable = true)
    private void servermod$stayOutOfLobby(LevelAccessor level, BlockPos pos, BlockState state,
                                      Direction direction, FluidState fluid, CallbackInfo info) {

        // 로비(본 월드 마을, 10-21): 밖의 물 · 용암이 둑 안으로 흘러 들어오지 못한다. 안에서 안으로는 그대로(분수 등)
        // 시즌패스 부지(1.5.0): 물 · 용암이 부지 밖(빈 땅 · 남의 부지)으로 안 흐른다
        if (level instanceof Level plots && kr.servermod.plot.PlotWorld.inWorld(plots)) {
            BlockPos from = pos.relative(direction.getOpposite());
            if (kr.servermod.plot.PlotWorld.indexAt(pos.getX(), pos.getZ()) != kr.servermod.plot.PlotWorld.indexAt(from.getX(), from.getZ())) {
                info.cancel();
            }
            return;
        }

        if (level instanceof Level world && LobbyProtection.protects(world, pos)
                && !LobbyProtection.protects(world, pos.relative(direction.getOpposite()))) {
            info.cancel();
        }
    }
}
