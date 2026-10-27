package kr.servermod.mixin;

import kr.servermod.lobby.LobbyProtection;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.monster.EnderMan;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 엔더맨이 로비({@link LobbyProtection}) 블록(둑의 잔디 등)을 집어 가지 못하게 한다(10-21). 집을 자리는 엔더맨 둘레 몇 칸에서
 * 고르니, 엔더맨 자리나 둘레 네 귀퉁이가 로비에 닿으면 그 틱은 아예 안 집는다.
 */
@Mixin(targets = "net.minecraft.world.entity.monster.EnderMan$EndermanTakeBlockGoal")
public abstract class LobbyEndermanMixin {

    @Shadow @Final private EnderMan enderman;

    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void servermod$keepLobby(CallbackInfo info) {

        BlockPos at = enderman.blockPosition();

        if (LobbyProtection.protects(enderman.level(), at)
                || LobbyProtection.protects(enderman.level(), at.offset(3, 0, 3))
                || LobbyProtection.protects(enderman.level(), at.offset(-3, 0, 3))
                || LobbyProtection.protects(enderman.level(), at.offset(3, 0, -3))
                || LobbyProtection.protects(enderman.level(), at.offset(-3, 0, -3))) {
            info.cancel();
        }
    }
}
