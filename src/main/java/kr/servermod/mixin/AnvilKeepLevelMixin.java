package kr.servermod.mixin;

import net.minecraft.core.Holder;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * 모루가 추가 강화한 레벨을 깎지 못하게 한다.
 *
 * <p>바닐라 모루는 오른쪽 재료에 같은 인챈트가 있으면 결과 레벨을 계산한 뒤 <b>최대 레벨로
 * 자른다</b>({@code AnvilMenu.createResult}: {@code if (level > getMaxLevel()) level = getMaxLevel()}).
 * 그래서 효율 VII 곡괭이에 효율 V 책을 합치면 V 가 된다 — 망치 수십 개가 날아간다.
 *
 * <p>여기서는 결과를 적는 순간 "왼쪽 아이템에 원래 있던 레벨"보다 낮아지지 않게만 한다.
 * {@code set} 직전에는 아직 왼쪽 레벨이 그대로 들어 있어서 그걸 읽으면 된다. 바닐라 계산은
 * 원래 왼쪽 레벨보다 낮아질 일이 없으므로(같으면 +1, 아니면 큰 쪽), 낮아지는 경우는 자르기뿐이다.
 *
 * <p>일부러 <b>올려주지는 않는다.</b> VI 두 개를 합쳐 VII 를 만드는 길이 열리면 망치를 안 쓰고
 * 강화할 수 있다 — 결과는 바닐라대로 최대에서 잘리고, 왼쪽이 원래 더 높았을 때만 그 값을 지킨다.
 * 오른쪽(재료)에만 붙은 추가 강화는 옮겨지지 않는다. 강화는 그 도구에 묶인다.
 */
@Mixin(AnvilMenu.class)
public class AnvilKeepLevelMixin {

    @Redirect(
            method = "createResult",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/world/item/enchantment/ItemEnchantments$Mutable;set(Lnet/minecraft/core/Holder;I)V"))
    private void servermod$keepReinforced(ItemEnchantments.Mutable enchantments,
                                          Holder<Enchantment> enchantment, int level) {

        enchantments.set(enchantment, Math.max(level, enchantments.getLevel(enchantment)));
    }
}
