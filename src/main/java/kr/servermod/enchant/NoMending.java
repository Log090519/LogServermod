package kr.servermod.enchant;

import kr.servermod.ServerMod;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.PlayerEnderChestContainer;
import net.minecraft.world.inventory.Slot;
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
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.EnchantmentInstance;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.item.trading.MerchantOffers;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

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
 *
 * <p><b>갑옷의 수선은 특별 수선으로</b>(1.7.0, 11-25 사용자 "기존 갑옷에 있던 일반수선은 특별수선으로 알아서 바뀌게끔") — 갑옷에도 특별
 * 인챈트가 붙게 되면서, 바닐라 수선(minecraft:mending)이 붙은 갑옷은 특별 인챈트 칸을 차지하는 특별 수선(log_servermod:mending, 효과 같음)
 * 으로 바꾼다({@link #toSpecial}). 특별 인챈트는 하나만이라 강화석으로 다른 힘을 붙이면 수선은 덮어씌워진다.
 * 사용자 "유저마다 갑옷 한번 훑고 수선있으면 특별로만 바꾸면 되는거여서 그리 크게 안해도 돼" — 접속할 때 가방 · 입은 것 · 엔더 상자를
 * 한 번 훑는다({@link #scan}). 상자에서 새로 나오는 수선 갑옷도 처음부터 특별 수선으로 나온다({@link #swap}).
 * 11-28 사용자 "셜커 상자 안에있던 수선 갑바들이 특별로 안바뀐거같다" — 셜커 상자 · 꾸러미 속까지 훑고({@link #convert}),
 * 땅에 놓아 둔 상자 · 통 · 셜커 상자 같은 창을 열 때도 그 안을 훑는다({@link #opened}).
 * 도구 · 무기 · 겉날개의 바닐라 수선은 그대로 둔다(사용자가 갑옷만 말함).
 */
public final class NoMending {

    /** 특별 수선 — 서버가 켜질 때 특별 인챈트를 찾으며 묶는다({@code EnchantManager.onServerStarted}). */
    private static Holder<Enchantment> special;
    /** 사람마다 마지막으로 훑은 창 번호 — 새 창이 열릴 때 한 번만 훑는다. */
    private static final Map<UUID, Integer> seenMenu = new HashMap<>();

    private NoMending() {
    }

    static void bind(Holder<Enchantment> specialMending) {
        special = specialMending;
    }

    public static void register() {
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> scan(handler.getPlayer()));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> seenMenu.remove(handler.getPlayer().getUUID()));
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (special == null) {
                return;
            }
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                AbstractContainerMenu menu = player.containerMenu;
                if (menu == player.inventoryMenu) {
                    seenMenu.remove(player.getUUID());
                    continue;
                }
                Integer last = seenMenu.put(player.getUUID(), menu.containerId);
                if (last == null || last != menu.containerId) {
                    opened(player, menu);
                }
            }
        });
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
        if (!hasMending(stack)) {
            return stack;
        }
        if (keeps(stack)) {
            // 갑옷 — 수선은 남기되 특별 수선으로(1.7.0)
            toSpecial(stack);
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

    // =========================
    // 갑옷의 바닐라 수선 → 특별 수선 (1.7.0)
    // =========================

    /** 특별 인챈트가 붙는 갑옷(투구 · 갑옷 · 바지 · 신발)인지. */
    public static boolean armor(ItemStack stack) {
        ToolCategory category = ToolCategory.of(stack);
        return category != null && category.armor();
    }

    /**
     * 갑옷에 붙은 바닐라 수선을 특별 수선으로 바꾼다(그 자리에서 고친다). 다른 특별 인챈트가 이미 있으면 그것을 두고 바닐라 수선만 뗀다
     * (특별 인챈트는 하나만). 갑옷이 아니거나 바닐라 수선이 없으면 손대지 않는다. 바꿨으면 true.
     */
    public static boolean toSpecial(ItemStack stack) {
        if (special == null || stack.isEmpty() || !armor(stack) || !has(stack.get(DataComponents.ENCHANTMENTS))) {
            return false;
        }
        boolean taken = otherSpecial(stack);
        EnchantmentHelper.updateEnchantments(stack, mutable -> {
            mutable.removeIf(each -> each.is(Enchantments.MENDING));
            if (!taken) {
                mutable.set(special, 1);
            }
        });
        return true;
    }

    /** 특별 인챈트(특별 수선 포함)가 이미 붙어 있는지. */
    public static boolean otherSpecial(ItemStack stack) {
        for (SpecialEnchant each : SpecialEnchant.values()) {
            if (SpecialEnchants.levelOnStack(stack, each) > 0) {
                return true;
            }
        }
        return false;
    }

    /**
     * 이 물건과 그 안(셜커 상자 · 꾸러미, 상자 속 상자까지)의 갑옷을 바꾼다 — 바꾼 갑옷 수. 셜커 상자는 칸 자리를 그대로 두고,
     * 꾸러미는 넣은 차례를 그대로 둔다.
     */
    public static int convert(ItemStack stack) {
        if (special == null || stack.isEmpty()) {
            return 0;
        }
        int changed = toSpecial(stack) ? 1 : 0;
        ItemContainerContents box = stack.get(DataComponents.CONTAINER);
        if (box != null && !box.equals(ItemContainerContents.EMPTY)) {
            List<ItemStack> items = box.allItemsCopyStream().toList();
            int inside = 0;
            for (ItemStack each : items) {
                inside += convert(each);
            }
            if (inside > 0) {
                stack.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(items));
                changed += inside;
            }
        }
        BundleContents bundle = stack.get(DataComponents.BUNDLE_CONTENTS);
        if (bundle != null && !bundle.isEmpty()) {
            List<ItemStack> items = bundle.itemCopyStream().toList();
            int inside = 0;
            for (ItemStack each : items) {
                inside += convert(each);
            }
            if (inside > 0) {
                List<ItemStackTemplate> kept = new ArrayList<>();
                for (ItemStack each : items) {
                    if (!each.isEmpty()) {
                        kept.add(ItemStackTemplate.fromNonEmptyStack(each));
                    }
                }
                stack.set(DataComponents.BUNDLE_CONTENTS, new BundleContents(kept));
                changed += inside;
            }
        }
        return changed;
    }

    /** 가방 · 입은 것 · 보조 손 · 엔더 상자의 갑옷을 바꾼다(셜커 상자 · 꾸러미 속까지). 바꾼 수 — 하나라도 있으면 본인에게 알린다. */
    public static int scan(ServerPlayer player) {
        if (special == null) {
            return 0;
        }
        int changed = 0;
        Inventory inventory = player.getInventory();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            changed += convert(inventory.getItem(slot));
        }
        PlayerEnderChestContainer ender = player.getEnderChestInventory();
        for (int slot = 0; slot < ender.getContainerSize(); slot++) {
            changed += convert(ender.getItem(slot));
        }
        if (changed > 0) {
            inventory.setChanged();
            ender.setChanged();
            player.inventoryMenu.broadcastChanges();
            tell(player, changed);
        }
        return changed;
    }

    /**
     * 연 창(상자 · 통 · 셜커 상자 · 엔더 상자 …)의 칸을 훑는다 — 땅에 놓아 둔 상자 안 갑옷은 접속 때 못 보니 열 때 바꾼다.
     * 바꾼 칸은 상자에 저장되게 알리고 창에 다시 보낸다. 바꾼 수.
     */
    public static int opened(ServerPlayer player, AbstractContainerMenu menu) {
        if (special == null) {
            return 0;
        }
        int changed = 0;
        for (Slot slot : menu.slots) {
            int n = convert(slot.getItem());
            if (n > 0) {
                slot.setChanged();
                changed += n;
            }
        }
        if (changed > 0) {
            menu.broadcastChanges();
            tell(player, changed);
        }
        return changed;
    }

    private static void tell(ServerPlayer player, int changed) {
        player.sendSystemMessage(Component.literal("갑옷 " + changed + "개의 수선이 특별 인챈트 「✦ 수선」으로 바뀌었습니다. 효과는 같습니다.")
                .withStyle(ChatFormatting.LIGHT_PURPLE));
        ServerMod.LOGGER.info("[수선] {} 갑옷 {}개의 바닐라 수선을 특별 수선으로", player.getName().getString(), changed);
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
