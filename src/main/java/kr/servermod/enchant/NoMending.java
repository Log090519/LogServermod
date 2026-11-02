package kr.servermod.enchant;

import kr.servermod.ServerMod;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.loot.v3.LootTableEvents;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.item.trading.MerchantOffers;

/**
 * 수선(Mending)은 특별 인챈트로만(11-02 사용자 "수선은 특별 인챈트로만 획득하는건데 계속 나오는중").
 *
 * <p><b>주민 거래</b> — 주민이 고르는 책은 {@code #minecraft:tradeable} 에서 나오는데, 모드의
 * {@code data/minecraft/tags/enchantment/tradeable.json} 이 바닐라 목록에서 수선만 뺀 것으로 갈아 끼운다. 이 태그를 바꾸기 전에 이미
 * 거래가 정해진 주민(수선 책을 파는 사서)은 누를 때 그 거래를 뺀다 — 창이 열리기 전이라 처음부터 안 보인다.
 *
 * <p><b>전리품</b> — 낚시 보물 · 상자(폐광 · 엔드 도시 …)의 마법은 {@code #minecraft:on_random_loot} 에서 고르는데, 같은 식으로
 * {@code on_random_loot.json} 에서 수선을 뺐다(수선 대신 다른 마법이 붙는다). 목록을 안 거치고 수선을 콕 집어 주는 표(시련의 금고 ·
 * 다른 모드)는 전리품이 나올 때마다 수선만 떼어 낸다 — 다른 마법은 그대로, 수선만 붙은 책은 그냥 책. 이미 받아 둔 물건 · 이미 열어 본
 * 상자 안 물건은 그대로다(특별 인챈트로 얻은 수선과 구별할 수 없다).
 */
public final class NoMending {

    private NoMending() {
    }

    public static void register() {
        UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
            if (!level.isClientSide() && hand == InteractionHand.MAIN_HAND && entity instanceof Villager villager
                    && villager.entityTags().stream().noneMatch(tag -> tag.startsWith(ServerMod.MOD_ID))) {
                stripTrades(villager);
            }
            return InteractionResult.PASS;
        });
        LootTableEvents.MODIFY_DROPS.register((table, context, drops) -> drops.replaceAll(NoMending::strip));
    }

    /** 수선 책(· 수선이 붙은 물건)을 파는 거래를 뺀다. 뺀 수. */
    public static int stripTrades(Villager villager) {
        MerchantOffers offers = villager.getOffers();
        int before = offers.size();
        offers.removeIf(offer -> hasMending(offer.getResult()));
        return before - offers.size();
    }

    /** 수선만 뗀 물건 — 수선만 붙은 마법이 부여된 책은 그냥 책. 수선이 없으면 받은 그대로. */
    public static ItemStack strip(ItemStack stack) {
        if (!hasMending(stack)) {
            return stack;
        }
        without(stack, DataComponents.ENCHANTMENTS);
        without(stack, DataComponents.STORED_ENCHANTMENTS);
        ItemEnchantments stored = stack.get(DataComponents.STORED_ENCHANTMENTS);
        if (stack.is(Items.ENCHANTED_BOOK) && (stored == null || stored.isEmpty())) {
            return new ItemStack(Items.BOOK, stack.getCount());
        }
        return stack;
    }

    public static boolean hasMending(ItemStack stack) {
        return has(stack.get(DataComponents.STORED_ENCHANTMENTS)) || has(stack.get(DataComponents.ENCHANTMENTS));
    }

    private static void without(ItemStack stack, DataComponentType<ItemEnchantments> type) {
        ItemEnchantments enchantments = stack.get(type);
        if (!has(enchantments)) {
            return;
        }
        ItemEnchantments.Mutable left = new ItemEnchantments.Mutable(enchantments);
        left.removeIf(each -> each.is(Enchantments.MENDING));
        stack.set(type, left.toImmutable());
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
