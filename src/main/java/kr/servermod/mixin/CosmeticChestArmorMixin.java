package kr.servermod.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import kr.servermod.cosmetic.CosmeticChestState;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * 겉날개를 입은 채 몸통 장식품(겨울 옷)을 보이면 갑옷 겹은 그 옷으로 그린다({@link CosmeticChestState}, 1.7.0).
 * 몸통 칸은 겉날개 그대로라 겉날개 겹도 그대로 그려진다.
 */
@Mixin(HumanoidArmorLayer.class)
public abstract class CosmeticChestArmorMixin {

    @WrapOperation(method = "submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;ILnet/minecraft/client/renderer/entity/state/HumanoidRenderState;FF)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/entity/layers/HumanoidArmorLayer;renderArmorPiece(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/entity/EquipmentSlot;ILnet/minecraft/client/renderer/entity/state/HumanoidRenderState;)V"))
    private void servermod$chestCosmeticOverElytra(HumanoidArmorLayer<?, ?, ?> layer, PoseStack pose, SubmitNodeCollector collector,
                                                   ItemStack stack, EquipmentSlot slot, int light, HumanoidRenderState state,
                                                   Operation<Void> original) {
        if (slot == EquipmentSlot.CHEST && state instanceof CosmeticChestState holder
                && !holder.servermod$cosmeticChest().isEmpty()) {
            stack = holder.servermod$cosmeticChest();
        }
        original.call(layer, pose, collector, stack, slot, light, state);
    }
}
