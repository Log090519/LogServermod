package kr.servermod.mixin;

import kr.servermod.enchant.EnchantEffects;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 맥가이버 도끼로 캔 돌이 드롭을 남기게 한다.
 *
 * <p>속도만 올리면 도끼는 여전히 "맞는 도구"가 아니라서 돌이 아무것도 안 떨군다.
 * 레거시는 드롭을 끄고 아이템을 직접 떨궈서 흉내냈는데(그래서 돌→조약돌 변환표를 따로
 * 들고 있었다), 여기서는 맞는 도구로 쳐주기만 하면 바닐라 전리품표가 알아서 한다.
 */
@Mixin(ItemStack.class)
public class ItemStackCorrectToolMixin {

    @Inject(method = "isCorrectToolForDrops", at = @At("RETURN"), cancellable = true)
    private void servermod$macgyverDrops(BlockState state, CallbackInfoReturnable<Boolean> info) {

        if (info.getReturnValueZ()) {
            return;
        }

        if (EnchantEffects.isMacgyverDroppable((ItemStack) (Object) this, state)) {
            info.setReturnValue(true);
        }
    }
}
