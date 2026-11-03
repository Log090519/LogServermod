package kr.servermod.mixin;

import kr.servermod.cosmetic.CosmeticSlots;
import kr.servermod.cosmetic.CosmeticSlots.CosmeticSlot;
import kr.servermod.cosmetic.CosmeticSlots.Part;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractCraftingMenu;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 인벤토리 메뉴 끝(46~49번)에 장식품 칸 넷({@link CosmeticSlots}, 10-23). 서버와 클라이언트가 같은 칸 수를 가져야 해서 공용이다.
 * 바닐라 Shift+클릭은 46번 이후 칸을 "그 밖" 으로 보고 가방으로 옮겨 주므로 꺼낼 때는 손댈 것이 없다 — 넣을 때만,
 * 장식품을 Shift+클릭하면 그 부위 장식품 칸이 비어 있을 때 거기로 먼저 보낸다(아니면 바닐라대로 투구 칸 · 핫바).
 */
@Mixin(InventoryMenu.class)
public abstract class InventoryMenuCosmeticMixin extends AbstractCraftingMenu {

    private InventoryMenuCosmeticMixin(MenuType<?> type, int containerId, int width, int height) {
        super(type, containerId, width, height);
    }

    @Inject(method = "<init>", at = @At("TAIL"))
    private void servermod$addCosmeticSlots(Inventory inventory, boolean active, Player owner, CallbackInfo info) {
        Container container = CosmeticSlots.container(owner);
        for (Part part : Part.values()) {
            this.addSlot(new CosmeticSlot(container, part, owner, CosmeticSlots.SLOT_X,
                    CosmeticSlots.SLOT_Y + part.ordinal() * CosmeticSlots.SLOT_STEP));
        }
    }

    @Inject(method = "quickMoveStack", at = @At("HEAD"), cancellable = true)
    private void servermod$quickMoveToCosmetic(Player player, int index, CallbackInfoReturnable<ItemStack> info) {

        // 가방(9~35) · 핫바(36~44)에서 Shift+클릭한 것만. 장식품 칸이 화면에 없는 사람(바닐라 창, 11-04)은 안 보이는 칸에 넣지 않는다
        if (index < InventoryMenu.INV_SLOT_START || index >= InventoryMenu.USE_ROW_SLOT_END || !CosmeticSlots.slotsShown(player)) {
            return;
        }

        Slot slot = this.slots.get(index);
        Part part = slot.hasItem() ? CosmeticSlots.partOf(slot.getItem()) : null;

        if (part == null) {
            return;
        }

        int target = CosmeticSlots.FIRST_MENU_SLOT + part.ordinal();

        if (target >= this.slots.size() || this.slots.get(target).hasItem() || !this.slots.get(target).mayPlace(slot.getItem())) {
            return;
        }

        ItemStack stack = slot.getItem();
        ItemStack before = stack.copy();

        if (!this.moveItemStackTo(stack, target, target + 1, false)) {
            return;
        }

        if (stack.isEmpty()) {
            slot.setByPlayer(ItemStack.EMPTY, before);
        } else {
            slot.setChanged();
        }

        slot.onTake(player, stack);
        info.setReturnValue(before);
    }
}
