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
 * 로비 보호가 둑 끝까지 더 넓게 지키고, 바닐라는 보호 안에서 문 · 상자 · 모루 · 마법부여대 우클릭까지 막아서다.
 * {@code /로비보호 끄기} 면 바닐라 그대로.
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
