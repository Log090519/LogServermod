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
 * 시즌패스 부지(1.5.0) 월드에서는 제 부지 안의 블록만 — 아래 {@link #servermod$plotOnly}.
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
        if (kr.servermod.plot.PlotWorld.inWorld(level)) {
            if (servermod$plotOnly()) {
                info.setReturnValue(false);
            }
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

    /**
     * 시즌패스 부지 월드 — 피스톤 머리 · 밀리는 블록(과 밀려 갈 자리) · 부서질 블록이 하나라도 피스톤이 선 부지 밖(사이 빈 땅 ·
     * 남의 부지)이면 막는다. 10-27 옛 부지 때 있던 막기를 부지 폐지로 뺀 뒤, 1.5.0 새 부지에 다시 넣지 않았다(1.6.0 점검) —
     * 슬라임 비행 기계를 제 부지에서 띄워 보내면 100칸 빈 땅을 건너 남의 부지 블록을 밀고 끌고 갔다. 둘레 돌벽도 못 민다.
     */
    @org.spongepowered.asm.mixin.Unique
    private boolean servermod$plotOnly() {
        int home = kr.servermod.plot.PlotWorld.indexAt(pistonPos.getX(), pistonPos.getZ());
        if (home < 0) {
            return true;
        }
        java.util.List<BlockPos> touched = new java.util.ArrayList<>();
        touched.add(startPos);
        if (extending) {
            touched.add(pistonPos.relative(pushDirection));
        }
        for (BlockPos pos : toPush) {
            touched.add(pos);
            touched.add(pos.relative(pushDirection));
        }
        touched.addAll(toDestroy);
        for (BlockPos pos : touched) {
            if (kr.servermod.plot.PlotWorld.indexAt(pos.getX(), pos.getZ()) != home) {
                return true;
            }
        }
        return false;
    }
}
