package kr.servermod.mixin;

import kr.servermod.cosmetic.CosmeticChestState;
import kr.servermod.cosmetic.CosmeticSlots;
import kr.servermod.cosmetic.CosmeticSlots.Part;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 장식품 칸에 넣은 장식품을 갑옷 대신 그린다({@link CosmeticSlots}, 10-23) — 부위마다 눈 단추로 "장식품 보이기"일 때만.
 * 서버가 첨부를 주변 모두에게 보내 주니 남의 화면에서도 똑같이 보인다.
 *
 * <p>바닐라는 먼저 진짜 머리 칸으로 머리 위 아이템({@code headItem}, 모자처럼 갑옷 모양이 없는 것)을 정하고, 그다음
 * 이 함수에서 갑옷 모양이 있는 것만 부위별로 정한다. 그래서 여기 끝에서 바꾸면 둘 다 덮인다. 우리 머리 장식은 갑옷 모양이 없어
 * 머리 위 아이템으로 그리고 투구는 감춘다.
 */
@Mixin(HumanoidMobRenderer.class)
public abstract class HumanoidCosmeticRenderMixin {

    @Inject(method = "extractHumanoidRenderState", at = @At("TAIL"))
    private static void servermod$cosmetics(LivingEntity entity, HumanoidRenderState state, float partialTick,
                                            ItemModelResolver resolver, CallbackInfo info) {

        // 그리기 상태는 같은 렌더러가 여러 사람에게 돌려 쓴다 — 겉날개와 같이 입은 옷 칸은 매번 비우고 시작
        ((CosmeticChestState) state).servermod$setCosmeticChest(ItemStack.EMPTY);

        if (!(entity instanceof Player player)) {
            return;
        }

        CosmeticSlots.Data data = CosmeticSlots.data(player);

        for (Part part : Part.values()) {

            if (!data.showsCosmetic(part)) {
                continue;
            }

            ItemStack cosmetic = data.item(part);
            boolean armorModel = HumanoidArmorLayer.shouldRender(cosmetic, part.slot());

            switch (part) {
                case HEAD -> {
                    state.wornHeadType = null;
                    state.wornHeadProfile = null;
                    if (armorModel) {
                        state.headEquipment = cosmetic.copy();
                        state.headItem.clear();
                    } else {
                        state.headEquipment = ItemStack.EMPTY;
                        resolver.updateForLiving(state.headItem, cosmetic, ItemDisplayContext.HEAD, entity);
                    }
                }
                // 몸 · 다리 · 발은 갑옷 모양이 있는 장식품만 그릴 수 있다(1.7.0 시즌패스 겨울 옷)
                case CHEST -> {
                    if (armorModel && state.chestEquipment.has(DataComponents.GLIDER)) {
                        // 겉날개를 입었으면 몸통 칸은 겉날개로 둔다(겉날개 겹이 그 칸을 본다) — 옷은 갑옷 겹만 따로
                        ((CosmeticChestState) state).servermod$setCosmeticChest(cosmetic.copy());
                    } else if (armorModel) {
                        state.chestEquipment = cosmetic.copy();
                    }
                }
                case LEGS -> {
                    if (armorModel) {
                        state.legsEquipment = cosmetic.copy();
                    }
                }
                case FEET -> {
                    if (armorModel) {
                        state.feetEquipment = cosmetic.copy();
                    }
                }
            }
        }
    }
}
