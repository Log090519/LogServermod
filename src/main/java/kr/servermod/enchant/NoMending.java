package kr.servermod.enchant;

import kr.servermod.ServerMod;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.loot.v3.LootTableEvents;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.EnchantmentTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.EnchantmentInstance;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.item.trading.MerchantOffers;

import java.util.ArrayList;
import java.util.List;

/**
 * 수선(Mending)은 특별 인챈트로만(11-02 사용자 "수선은 특별 인챈트로만 획득하는건데 계속 나오는중").
 *
 * <p><b>주민 거래</b> — 주민이 고르는 책은 {@code #minecraft:tradeable} 에서 나오는데, 모드의
 * {@code data/minecraft/tags/enchantment/tradeable.json} 이 바닐라 목록에서 수선만 뺀 것으로 갈아 끼운다. 이 태그를 바꾸기 전에 이미
 * 거래가 정해진 주민(수선 책을 파는 사서)은 누를 때 그 거래를 뺀다 — 창이 열리기 전이라 처음부터 안 보인다.
 *
 * <p><b>전리품</b> — <b>갑옷만 수선이 붙은 채로 나온다</b>(11-11 사용자 "전리품 상자(유적 · 광산 · 엔드시티 등)에서 갑옷에 수선이 나온
 * 채로 나올 수 있게, 무기류는 수선 없이 유지"). 그래서 낚시 보물 · 상자 마법 목록({@code #minecraft:on_random_loot})은 바닐라 그대로
 * 두고(11-02~11-10 엔 여기서 수선을 뺐다), 전리품이 나올 때마다 갑옷이 아닌 것에서만 수선을 떼어 낸다 — 다른 마법은 그대로,
 * 수선 하나만 붙어 있던 것(책 · 도구 · 무기)은 같은 목록에서 다른 마법 하나를 대신 붙인다. 이미 받아 둔 물건 · 이미 열어 본 상자 안
 * 물건은 그대로다(특별 인챈트로 얻은 수선과 구별할 수 없다).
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
        LootTableEvents.MODIFY_DROPS.register((table, context, drops) -> drops.replaceAll(
                each -> swap(each, context.getLevel().registryAccess(), context.getRandom())));
    }

    /** 수선이 붙은 채로 둬도 되는 물건 — 갑옷(투구 · 흉갑 · 레깅스 · 부츠). */
    public static boolean keeps(ItemStack stack) {
        return stack.is(ItemTags.ARMOR_ENCHANTABLE);
    }

    /**
     * 전리품 하나 — 갑옷은 그대로, 나머지는 수선을 떼고 수선 하나뿐이었으면 전리품 마법 목록에서 다른 것 하나를 대신 붙인다
     * (책은 아무 마법, 도구 · 무기는 그 물건에 붙는 마법). 대신 붙일 게 없으면 뗀 그대로.
     */
    public static ItemStack swap(ItemStack stack, RegistryAccess registries, RandomSource random) {
        if (!hasMending(stack) || keeps(stack)) {
            return stack;
        }
        boolean book = stack.is(Items.ENCHANTED_BOOK);
        ItemStack left = strip(stack);
        if (EnchantmentHelper.hasAnyEnchantments(left)) {
            return left;
        }
        List<Holder<Enchantment>> pool = new ArrayList<>();
        for (Holder<Enchantment> each : registries.lookupOrThrow(Registries.ENCHANTMENT).getTagOrEmpty(EnchantmentTags.ON_RANDOM_LOOT)) {
            if (!each.is(Enchantments.MENDING) && (book || each.value().canEnchant(left))) {
                pool.add(each);
            }
        }
        if (pool.isEmpty()) {
            return left;
        }
        Holder<Enchantment> pick = pool.get(random.nextInt(pool.size()));
        int level = Mth.nextInt(random, pick.value().getMinLevel(), pick.value().getMaxLevel());
        if (book) {
            ItemStack other = EnchantmentHelper.createBook(new EnchantmentInstance(pick, level));
            other.setCount(left.getCount());
            return other;
        }
        left.enchant(pick, level);
        return left;
    }

    /** 수선 책(· 수선이 붙은 물건)을 파는 거래를 뺀다. 뺀 수. */
    public static int stripTrades(Villager villager) {
        MerchantOffers offers = villager.getOffers();
        int before = offers.size();
        offers.removeIf(offer -> hasMending(offer.getResult()));
        return before - offers.size();
    }

    /** 수선만 뗀 물건 — 수선만 붙은 마법이 부여된 책은 그냥 책. 수선이 없거나 갑옷이면 받은 그대로. */
    public static ItemStack strip(ItemStack stack) {
        if (!hasMending(stack) || keeps(stack)) {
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
