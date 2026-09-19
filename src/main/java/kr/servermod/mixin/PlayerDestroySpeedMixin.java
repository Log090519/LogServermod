package kr.servermod.mixin;

import kr.servermod.enchant.EnchantEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 맥가이버 도끼로 거미줄·돌을 빠르게 캐게 한다.
 *
 * <p>레거시는 Bukkit 이 채굴 속도를 못 건드려서 바닐라 채굴을 취소하고 8틱 타이머를 직접
 * 돌렸다(균열 애니메이션이 겹쳐 보이는 버그의 원인). 모드에서는 속도 자체를 바꾸면 된다.
 */
@Mixin(Player.class)
public class PlayerDestroySpeedMixin {

    @Inject(method = "getDestroySpeed", at = @At("RETURN"), cancellable = true)
    private void servermod$macgyverSpeed(BlockState state, CallbackInfoReturnable<Float> info) {

        float speed = EnchantEffects.modifyDestroySpeed(
                (Player) (Object) this, state, info.getReturnValue());

        if (speed != info.getReturnValueF()) {
            info.setReturnValue(speed);
        }
    }
}
