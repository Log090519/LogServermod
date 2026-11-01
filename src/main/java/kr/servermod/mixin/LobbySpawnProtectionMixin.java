package kr.servermod.mixin;

import kr.servermod.lobby.LobbyProtection;
import net.minecraft.core.BlockPos;
import net.minecraft.server.dedicated.DedicatedServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 로비 보호({@link LobbyProtection})가 켜져 있으면 바닐라 스폰 보호(server.properties {@code spawn-protection})는 끈다(10-21).
 * 로비 보호가 둑 끝까지 더 넓게 바닐라와 같은 걸 막고(부수기 · 놓기 · 블록 우클릭 전부, 11-01), 바닐라는 블록 우클릭을 모드보다 먼저 막아
 * 강화석 · 망치 창(마법부여대 · 모루 가로채기)까지 안 떠서다. {@code /로비보호 끄기} 면 바닐라 그대로.
 */
@Mixin(DedicatedServer.class)
public abstract class LobbySpawnProtectionMixin {

    @Inject(method = "isUnderSpawnProtection", at = @At("HEAD"), cancellable = true)
    private void servermod$lobbyInstead(ServerLevel level, BlockPos pos, Player player, CallbackInfoReturnable<Boolean> info) {
        if (LobbyProtection.isOn()) {
            info.setReturnValue(false);
        }
    }
}
