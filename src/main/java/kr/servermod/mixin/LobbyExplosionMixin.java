package kr.servermod.mixin;

import kr.servermod.lobby.LobbyProtection;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ServerExplosion;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.ArrayList;
import java.util.List;

/**
 * 폭발(크리퍼 · TNT · 엔드 수정 …)이 로비({@link LobbyProtection}) 블록을 깨지 못하게 한다(10-21). 깰 자리 목록에서 로비
 * 자리만 뺀다 — 사람 · 몹이 다치는 건 그대로, 불(화염 폭발)도 같은 목록이라 로비엔 안 붙는다.
 */
@Mixin(ServerExplosion.class)
public abstract class LobbyExplosionMixin {

    @Shadow @Final private ServerLevel level;

    @Inject(method = "calculateExplodedPositions", at = @At("RETURN"), cancellable = true)
    private void servermod$keepLobby(CallbackInfoReturnable<List<BlockPos>> info) {

        // 시즌패스 부지(1.5.0)에선 폭발이 블록을 안 깬다(리스폰 정박기 · 침대 등 남은 길까지)
        if (kr.servermod.plot.PlotWorld.inWorld(level)) {
            info.setReturnValue(new ArrayList<>());
            return;
        }

        List<BlockPos> positions = info.getReturnValue();

        if (positions.stream().noneMatch(pos -> LobbyProtection.protects(level, pos))) {
            return;
        }

        List<BlockPos> kept = new ArrayList<>(positions.size());
        for (BlockPos pos : positions) {
            if (!LobbyProtection.protects(level, pos)) {
                kept.add(pos);
            }
        }
        info.setReturnValue(kept);
    }
}
