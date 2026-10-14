package kr.servermod.mixin;

import kr.servermod.pvp.PvpManager;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 사람끼리 때릴 수 있는지는 대결장이 정한다(10-14) — 대결장 안이면 서버 PVP 규칙이 꺼져 있어도 되고, 밖이면 막는다.
 * 바닐라는 맞는 쪽({@code Player.hurtServer})에서도, 쏜 쪽(화살 · 물약)에서도 이걸 묻는다. 정할 게 없으면(대결장이 안
 * 켜졌을 때) 바닐라 그대로.
 */
@Mixin(ServerPlayer.class)
public class ServerPlayerPvpMixin {

    @Inject(method = "canHarmPlayer", at = @At("HEAD"), cancellable = true)
    private void servermod$arenaPvp(Player other, CallbackInfoReturnable<Boolean> cir) {

        Boolean decided = PvpManager.decide((ServerPlayer) (Object) this, other);

        if (decided != null) {
            cir.setReturnValue(decided);
        }
    }
}
