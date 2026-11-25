package kr.servermod.mixin;

import kr.servermod.enchant.ArmorEffects;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * 든든한 배(1.7.0, {@link ArmorEffects#hearty}) — 걷기 · 뛰기 · 점프 · 캐기 · 싸우기가 모두 지나는 배고픔 길목
 * ({@code causeFoodExhaustion})에서 소모량을 줄인다. 배고픔은 서버가 세므로 서버에서만 쓰인다(클라이언트 쪽은 그대로 넘어간다).
 */
@Mixin(Player.class)
public class PlayerHungerMixin {

    @ModifyVariable(method = "causeFoodExhaustion", at = @At("HEAD"), argsOnly = true)
    private float servermod$hearty(float exhaustion) {
        return ArmorEffects.hearty((Player) (Object) this, exhaustion);
    }
}
