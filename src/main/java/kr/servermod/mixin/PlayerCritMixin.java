package kr.servermod.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import kr.servermod.enchant.ArmorEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 돌머리(1.7.0, {@link ArmorEffects#stoneHead}) — 맞는 쪽은 그 피해가 치명타였는지 모른다. 바닐라가 공격 중에 치명타를 정하는 곳
 * ({@code canCriticalAttack})에서 "누가 누구를 치명타로" 를 적어 두고, 공격이 끝나면 지운다. 피해는 그 사이에 들어간다.
 */
@Mixin(Player.class)
public class PlayerCritMixin {

    @ModifyExpressionValue(method = "attack", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/player/Player;canCriticalAttack(Lnet/minecraft/world/entity/Entity;)Z"))
    private boolean servermod$markCrit(boolean crit, Entity target) {
        if (crit) {
            ArmorEffects.markCrit((Player) (Object) this, target);
        }
        return crit;
    }

    @Inject(method = "attack", at = @At("RETURN"))
    private void servermod$clearCrit(Entity target, CallbackInfo ci) {
        ArmorEffects.clearCrit();
    }
}
