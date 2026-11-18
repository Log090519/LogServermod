package kr.servermod.mixin;

import kr.servermod.lobby.LobbyProtection;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.material.LavaFluid;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 용암이 로비({@link LobbyProtection}) 안 빈칸에 불을 붙이지 못하고, 로비 블록을 탈 것으로 보지 않는다(1.6.0) — 건축 허가 지역에 부은
 * 용암이 옆 로비 건물에 불을 붙이던 길. 불이 붙은 뒤의 일은 {@link LobbyFireMixin}.
 */
@Mixin(LavaFluid.class)
public abstract class LobbyLavaMixin {

    /** 이 빈칸에 불을 붙일지 — 로비 안이면 안 붙인다. */
    @Inject(method = "hasFlammableNeighbours", at = @At("HEAD"), cancellable = true)
    private void servermod$noFireInLobby(LevelReader level, BlockPos pos, CallbackInfoReturnable<Boolean> info) {
        if (level instanceof Level world && LobbyProtection.protects(world, pos)) {
            info.setReturnValue(false);
        }
    }

    /** 이 블록이 불붙을 블록인지 — 로비 블록이면 아니다(그 옆 · 위에 불을 안 붙인다). */
    @Inject(method = "isFlammable", at = @At("HEAD"), cancellable = true)
    private void servermod$lobbyNotFlammable(LevelReader level, BlockPos pos, CallbackInfoReturnable<Boolean> info) {
        if (level instanceof Level world && LobbyProtection.protects(world, pos)) {
            info.setReturnValue(false);
        }
    }
}
