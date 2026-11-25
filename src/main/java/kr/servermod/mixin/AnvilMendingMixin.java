package kr.servermod.mixin;

import kr.servermod.enchant.NoMending;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 모루 결과의 갑옷 수선을 특별 수선으로(1.7.0, {@link NoMending#anvilResult}). 옛 수선 책을 갑옷에 붙이면 특별 수선이 되고, 이미 다른 특별
 * 인챈트가 있는 갑옷이면 결과 칸을 비운다(특별 인챈트는 하나만 — 책만 날리지 않게).
 */
@Mixin(AnvilMenu.class)
public class AnvilMendingMixin {

    @Inject(method = "createResult", at = @At("TAIL"))
    private void servermod$specialMending(CallbackInfo ci) {
        AnvilMenu menu = (AnvilMenu) (Object) this;
        ItemStack result = menu.getSlot(AnvilMenu.RESULT_SLOT).getItem();
        if (!NoMending.anvilResult(result)) {
            menu.getSlot(AnvilMenu.RESULT_SLOT).set(ItemStack.EMPTY);
        }
    }
}
