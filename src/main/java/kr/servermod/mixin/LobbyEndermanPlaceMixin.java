package kr.servermod.mixin;

import kr.servermod.lobby.LobbyProtection;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 엔더맨이 들고 있던 블록을 로비({@link LobbyProtection}) 안에 내려놓지 못하게 한다(11-30 사용자 "보호구역에 엔더맨이 자꾸 블록 갖다놓는거좀 고쳐둘래").
 * 집어 가기는 {@link LobbyEndermanMixin} 이 막는다. 내려놓을 자리를 고른 뒤 그 칸이 로비면 놓을 수 없는 자리로 본다 —
 * 엔더맨은 블록을 계속 들고 다니다가 로비 밖에서 내려놓는다.
 */
@Mixin(targets = "net.minecraft.world.entity.monster.EnderMan$EndermanLeaveBlockGoal")
public abstract class LobbyEndermanPlaceMixin {

    @Inject(method = "canPlaceBlock", at = @At("HEAD"), cancellable = true)
    private void servermod$keepLobby(Level level, BlockPos pos, BlockState carried, BlockState target, BlockState below,
                                     BlockPos belowPos, CallbackInfoReturnable<Boolean> info) {
        if (LobbyProtection.protects(level, pos)) {
            info.setReturnValue(false);
        }
    }
}
