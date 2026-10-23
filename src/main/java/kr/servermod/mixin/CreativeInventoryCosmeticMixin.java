package kr.servermod.mixin;

import kr.servermod.cosmetic.CosmeticSlots;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.CreativeModeTab;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 창작 인벤토리의 "가방" 탭은 인벤토리 메뉴 칸을 번호로 다시 늘어놓는데, 46번 이후(장식품 칸)는 핫바 줄에 겹쳐 버린다
 * ({@link CosmeticSlots}). 그래서 탭을 고를 때마다 장식품 칸을 화면 밖으로 뺀다 — 창작 화면에선 장식품 칸을 쓰지 않는다.
 */
@Mixin(CreativeModeInventoryScreen.class)
public abstract class CreativeInventoryCosmeticMixin {

    @Inject(method = "selectTab", at = @At("TAIL"))
    private void servermod$hideCosmeticSlots(CreativeModeTab tab, CallbackInfo info) {
        for (Slot slot : ((CreativeModeInventoryScreen) (Object) this).getMenu().slots) {
            if (slot.container instanceof CosmeticSlots.ClientContainer) {
                ((SlotAccessor) slot).servermod$setX(-2000);
                ((SlotAccessor) slot).servermod$setY(-2000);
            }
        }
    }
}
