package kr.servermod.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import kr.servermod.fishing.FishSpecies;
import net.minecraft.client.renderer.item.CuboidItemModelWrapper;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * 대어 반짝임은 가방 칸(gui)에서만(1.7.0, 11-23 대어 3D). 대어는 귀한 표시로 마법부여 반짝임을 켜 두는데, 손 · 땅 · 액자에선
 * 크게 입체로 보여서 반짝임이 몸 전체를 보랏빛으로 덮는다(미리보기로 확인). 그 자리에선 반짝임을 끈다.
 */
@Mixin(CuboidItemModelWrapper.class)
public abstract class BigFishFoilMixin {

    @ModifyExpressionValue(method = "update", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/item/ItemStack;hasFoil()Z"))
    private boolean servermod$bigFishFoil(boolean foil, @Local(argsOnly = true) ItemStack stack,
                                          @Local(argsOnly = true) ItemDisplayContext context) {
        if (!foil || context == ItemDisplayContext.GUI) {
            return foil;
        }
        FishSpecies species = FishSpecies.of(stack.getItem());
        return species == null || !species.tier.big();
    }
}
