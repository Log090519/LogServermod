package kr.servermod.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import vectorwing.farmersdelight.common.block.WildCropBlock;
import vectorwing.farmersdelight.common.block.WildRiceBlock;

/**
 * 야생 작물(덤불 일곱 종)에는 뼛가루가 안 먹게 한다.
 *
 * <p>상점은 야생 작물을 "심어서 늘릴 수 없어 돌아다녀야만 모이는 것"으로 보고 한 개 100 을 쳐준다
 * ({@code ShopCatalog.WILD}). 그런데 FD 는 뼛가루를 주면 80% 확률로 옆에 하나를 더 퍼뜨려서, 덤불 하나와
 * 뼈만 있으면 가위로 얼마든지 거둘 수 있었다 — 뼈 하나(뼛가루 셋)가 약 240 이었다(10-15 경제 점검).
 * 값을 내리는 대신 처음 생각대로 탐험해야만 모이게 막았다. 발사기 뼛가루도 같은 검사를 거친다.
 */
@Mixin({WildCropBlock.class, WildRiceBlock.class})
public class WildCropNoBonemealMixin {

    @Inject(method = "isValidBonemealTarget", at = @At("HEAD"), cancellable = true)
    private void servermod$noSpread(LevelReader level, BlockPos pos, BlockState state, CallbackInfoReturnable<Boolean> info) {
        info.setReturnValue(false);
    }
}
