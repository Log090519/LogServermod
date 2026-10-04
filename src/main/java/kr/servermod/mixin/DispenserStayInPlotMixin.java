package kr.servermod.mixin;

import kr.servermod.plotworld.PlotWorld;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.LevelEvent;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 부지 월드에서 부지 밖을 향한 발사기는 아무것도 내보내지 않는다.
 *
 * <p>가장자리 발사기로 용암·물 양동이를 쏘면 도로에 원천이 생긴다. 흐르지는 않지만
 * ({@code FluidSpreadMixin}) 도로는 아무도 못 건드려서 지나가는 사람이 용암에 빠진다.
 * 앞 칸이 발사기와 같은 부지(붙은 내 칸 사이 도로 포함)일 때만 평소대로 동작하고, 아니면 빈
 * 발사기처럼 딸깍 소리만 난다.
 *
 * <p>공급기(dropper)는 이 메서드를 따로 덮어써서 해당 없다 — 아이템만 떨어뜨리니 괜찮다.
 */
@Mixin(DispenserBlock.class)
public abstract class DispenserStayInPlotMixin {

    @Inject(method = "dispenseFrom", at = @At("HEAD"), cancellable = true)
    private void servermod$stayInPlot(ServerLevel level, BlockState state, BlockPos pos, CallbackInfo info) {

        if (level.dimension() == PlotWorld.KEY
                && !PlotWorld.sameArea(pos, pos.relative(state.getValue(DispenserBlock.FACING)))) {
            level.levelEvent(LevelEvent.SOUND_DISPENSER_FAIL, pos, 0);
            info.cancel();
        }
    }
}
