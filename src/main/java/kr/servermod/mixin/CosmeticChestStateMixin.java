package kr.servermod.mixin;

import kr.servermod.cosmetic.CosmeticChestState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/** 사람 그리기 상태에 "겉날개와 같이 입은 몸통 옷" 칸을 붙인다({@link CosmeticChestState}). */
@Mixin(HumanoidRenderState.class)
public abstract class CosmeticChestStateMixin implements CosmeticChestState {

    @Unique
    private ItemStack servermod$cosmeticChest = ItemStack.EMPTY;

    @Override
    public ItemStack servermod$cosmeticChest() {
        return servermod$cosmeticChest;
    }

    @Override
    public void servermod$setCosmeticChest(ItemStack stack) {
        servermod$cosmeticChest = stack;
    }
}
