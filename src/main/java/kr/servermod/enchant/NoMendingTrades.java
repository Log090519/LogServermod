package kr.servermod.enchant;

import kr.servermod.ServerMod;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.item.trading.MerchantOffers;

/**
 * 일반 주민에게서 수선(Mending)을 못 사게(11-02 사용자 "일반 주민한테서 수선 나오는거 금지").
 *
 * <p>새로 정해지는 거래는 데이터팩 태그로 막는다 — 주민이 고르는 책은 {@code #minecraft:tradeable} 에서 나오는데, 모드의
 * {@code data/minecraft/tags/enchantment/tradeable.json} 이 바닐라 목록에서 수선만 뺀 것으로 갈아 끼운다. 이 태그를 바꾸기 전에 이미
 * 거래가 정해진 주민(수선 책을 파는 사서)은 누를 때 그 거래를 뺀다 — 창이 열리기 전이라 처음부터 안 보인다.
 */
public final class NoMendingTrades {

    private NoMendingTrades() {
    }

    public static void register() {
        UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
            if (!level.isClientSide() && hand == InteractionHand.MAIN_HAND && entity instanceof Villager villager
                    && villager.entityTags().stream().noneMatch(tag -> tag.startsWith(ServerMod.MOD_ID))) {
                strip(villager);
            }
            return InteractionResult.PASS;
        });
    }

    /** 수선 책(· 수선이 붙은 물건)을 파는 거래를 뺀다. 뺀 수. */
    public static int strip(Villager villager) {
        MerchantOffers offers = villager.getOffers();
        int before = offers.size();
        offers.removeIf(offer -> hasMending(offer.getResult()));
        return before - offers.size();
    }

    static boolean hasMending(ItemStack stack) {
        return has(stack.get(DataComponents.STORED_ENCHANTMENTS)) || has(stack.get(DataComponents.ENCHANTMENTS));
    }

    private static boolean has(ItemEnchantments enchantments) {
        if (enchantments == null) {
            return false;
        }
        for (Holder<Enchantment> each : enchantments.keySet()) {
            if (each.is(Enchantments.MENDING)) {
                return true;
            }
        }
        return false;
    }
}
