package kr.servermod.cosmetic;

import net.minecraft.world.item.ItemStack;

/**
 * 사람 그리기 상태에 붙인 칸 하나 — 겉날개를 입은 채 몸통 장식품(시즌패스 겨울 옷, 1.7.0)을 보일 때 그 옷.
 *
 * <p>바닐라는 몸통 칸 하나({@code chestEquipment})로 갑옷도 겉날개도 그린다. 그래서 장식품을 그 칸에 넣으면 겉날개가 사라진다.
 * 겉날개를 입었으면 그 칸은 겉날개로 두고 옷은 여기에 두었다가, 갑옷 겹을 그릴 때만 옷으로 바꿔 그린다
 * ({@code mixin/HumanoidCosmeticRenderMixin} · {@code mixin/CosmeticChestArmorMixin}).
 */
public interface CosmeticChestState {

    ItemStack servermod$cosmeticChest();

    void servermod$setCosmeticChest(ItemStack stack);
}
