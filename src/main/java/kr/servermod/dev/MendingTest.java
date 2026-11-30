package kr.servermod.dev;

import kr.servermod.coin.CoinManager;
import kr.servermod.dev.SelfTest.Bot;
import kr.servermod.dev.SelfTest.Report;
import kr.servermod.enchant.EnchantManager;
import kr.servermod.enchant.NoMending;
import kr.servermod.enchant.SpecialEnchant;
import kr.servermod.enchant.SpecialEnchants;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * /selftest mending — 수선 시험만 따로(11-25 사용자 "수정해서 영향이 없을 다른 시험도 같이 돌리는거같아서" → 떼어 둠).
 *
 * <ul>
 *   <li>주민 거래에서 수선 금지(11-02)</li>
 *   <li>전리품에서 수선 떼기 · 갑옷만 남되 특별 수선으로(11-11 → 1.7.0) · 진짜 전리품 표</li>
 *   <li>가지고 있는 갑옷의 바닐라 수선 → 특별 수선(1.7.0, 접속할 때 한 번)</li>
 * </ul>
 * 예전엔 앞의 둘은 {@code misc}, 마지막은 {@code enchant} 안에 있었다.
 */
final class MendingTest {

    private MendingTest() {
    }

    static int run(CommandSourceStack source, EnchantManager enchanting, CoinManager coins) {

        Report report = new Report(source);
        ServerLevel level = source.getServer().overworld();
        BlockPos base = new BlockPos(5200, 300, 4976);
        level.getChunk(base);
        EnchantTest.clear(level, base, 10);

        noMending(report, level, base);
        armor(report, level, enchanting, coins, base);

        EnchantTest.clear(level, base, 10);
        return report.finish("수선");
    }

    /** 일반 주민에게서 수선 금지(11-02 사용자) — 거래로 나올 수 있는 마법에 수선이 없음 · 이미 수선 책을 파는 사서는 누르면 그 거래가 빠짐. */
    private static void noMending(Report report, ServerLevel level, BlockPos at) {
        var enchantments = level.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT);
        var mending = enchantments.getOrThrow(net.minecraft.world.item.enchantment.Enchantments.MENDING);
        var efficiency = enchantments.getOrThrow(net.minecraft.world.item.enchantment.Enchantments.EFFICIENCY);
        boolean tagged = mending.is(net.minecraft.tags.EnchantmentTags.TRADEABLE);
        boolean others = efficiency.is(net.minecraft.tags.EnchantmentTags.TRADEABLE)
                && enchantments.getOrThrow(net.minecraft.world.item.enchantment.Enchantments.FROST_WALKER).is(net.minecraft.tags.EnchantmentTags.TRADEABLE);

        Villager librarian = EntityTypes.VILLAGER.create(level, EntitySpawnReason.COMMAND);
        librarian.snapTo(at.getX() + 0.5, at.getY() + 1, at.getZ() + 0.5, 0, 0);
        librarian.setVillagerData(librarian.getVillagerData().withProfession(level.registryAccess(),
                net.minecraft.world.entity.npc.villager.VillagerProfession.LIBRARIAN));
        var offers = librarian.getOffers();
        int generated = offers.size();
        offers.add(new net.minecraft.world.item.trading.MerchantOffer(new net.minecraft.world.item.trading.ItemCost(Items.EMERALD, 30),
                net.minecraft.world.item.enchantment.EnchantmentHelper.createBook(
                        new net.minecraft.world.item.enchantment.EnchantmentInstance(mending, 1)), 12, 1, 0.2F));
        offers.add(new net.minecraft.world.item.trading.MerchantOffer(new net.minecraft.world.item.trading.ItemCost(Items.EMERALD, 5),
                net.minecraft.world.item.enchantment.EnchantmentHelper.createBook(
                        new net.minecraft.world.item.enchantment.EnchantmentInstance(efficiency, 1)), 12, 1, 0.2F));
        int removed = kr.servermod.enchant.NoMending.stripTrades(librarian);
        report.check("수선 금지: 주민 거래 마법 목록에 수선 없음(효율 · 차가운 걸음은 그대로) · 이미 수선 책을 팔던 사서는 그 거래만 빠짐 (뺀 "
                        + removed + ", 남은 " + librarian.getOffers().size() + " / 처음 " + generated + ")",
                !tagged && others && removed == 1 && librarian.getOffers().size() == generated + 1);
        librarian.discard();
        mendingLoot(report, level, at, enchantments, mending, efficiency);
    }

    /**
     * 전리품에서 수선 금지(11-02 사용자 "낚시, 광산, 엔드 등등에서 나오는 수선 템에서 수선 인챈트만 제거") — 수선만 떼고 나머지는 그대로 ·
     * 진짜 전리품 표를 굴려 봐도 수선이 안 나옴. 11-11 부터 갑옷만은 수선이 붙은 채로 나온다(사용자) — 목록은 바닐라 그대로.
     */
    private static void mendingLoot(Report report, ServerLevel level, BlockPos at,
                                    net.minecraft.core.Registry<net.minecraft.world.item.enchantment.Enchantment> enchantments,
                                    net.minecraft.core.Holder<net.minecraft.world.item.enchantment.Enchantment> mending,
                                    net.minecraft.core.Holder<net.minecraft.world.item.enchantment.Enchantment> efficiency) {
        var onRandomLoot = net.minecraft.tags.EnchantmentTags.ON_RANDOM_LOOT;
        boolean tagKept = enchantments.listElements().allMatch(each ->
                !each.is(net.minecraft.tags.EnchantmentTags.NON_TREASURE) || each.is(onRandomLoot))
                && enchantments.getOrThrow(net.minecraft.world.item.enchantment.Enchantments.FROST_WALKER).is(onRandomLoot);
        report.check("전리품 마법 목록(on_random_loot)은 바닐라 그대로 — 수선 있음(갑옷용, 11-11) · 다른 마법(농사 모드 것 포함)도 그대로",
                mending.is(onRandomLoot) && tagKept);

        ItemStack onlyBook = net.minecraft.world.item.enchantment.EnchantmentHelper.createBook(
                new net.minecraft.world.item.enchantment.EnchantmentInstance(mending, 1));
        onlyBook.setCount(2);
        ItemStack onlyAfter = kr.servermod.enchant.NoMending.strip(onlyBook);
        ItemStack mixedBook = net.minecraft.world.item.enchantment.EnchantmentHelper.createBook(
                new net.minecraft.world.item.enchantment.EnchantmentInstance(efficiency, 3));
        net.minecraft.world.item.enchantment.EnchantmentHelper.updateEnchantments(mixedBook, each -> each.set(mending, 1));
        ItemStack mixedAfter = kr.servermod.enchant.NoMending.strip(mixedBook);
        var stored = mixedAfter.get(DataComponents.STORED_ENCHANTMENTS);
        ItemStack rod = new ItemStack(Items.FISHING_ROD);
        rod.enchant(mending, 1);
        rod.enchant(efficiency, 2);
        ItemStack rodAfter = kr.servermod.enchant.NoMending.strip(rod);
        ItemStack plain = net.minecraft.world.item.enchantment.EnchantmentHelper.createBook(
                new net.minecraft.world.item.enchantment.EnchantmentInstance(efficiency, 1));
        report.check("수선만 떼기: 수선만 붙은 책 → 그냥 책(2권 그대로) · 수선+효율 책 → 효율 III 만 · 수선 낚싯대 → 낚싯대 그대로 효율만 · 수선 없는 책은 손 안 댐",
                onlyAfter.is(Items.BOOK) && onlyAfter.getCount() == 2
                        && mixedAfter.is(Items.ENCHANTED_BOOK) && stored != null && stored.size() == 1 && stored.getLevel(efficiency) == 3
                        && rodAfter.is(Items.FISHING_ROD) && rodAfter.getEnchantments().size() == 1 && rodAfter.getEnchantments().getLevel(efficiency) == 2
                        && kr.servermod.enchant.NoMending.strip(plain) == plain);

        // 갑옷은 수선이 남되 특별 수선으로(11-11 → 1.7.0) · 수선 하나뿐이던 책 · 곡괭이는 다른 마법 하나로
        var random = level.getRandom();
        ItemStack chestplate = new ItemStack(Items.DIAMOND_CHESTPLATE);
        chestplate.enchant(mending, 1);
        ItemStack boots = new ItemStack(Items.IRON_BOOTS);
        boots.enchant(mending, 1);
        ItemStack bootsAfter = kr.servermod.enchant.NoMending.swap(boots, level.registryAccess(), random);
        boolean armorKept = kr.servermod.enchant.NoMending.swap(chestplate, level.registryAccess(), random) == chestplate
                && !kr.servermod.enchant.NoMending.hasMending(chestplate) && specialMending(chestplate)
                && !kr.servermod.enchant.NoMending.hasMending(bootsAfter) && specialMending(bootsAfter);
        int swapped = 0;
        for (int i = 0; i < 200; i++) {
            ItemStack book = net.minecraft.world.item.enchantment.EnchantmentHelper.createBook(
                    new net.minecraft.world.item.enchantment.EnchantmentInstance(mending, 1));
            ItemStack bookAfter = kr.servermod.enchant.NoMending.swap(book, level.registryAccess(), random);
            ItemStack pick = new ItemStack(Items.DIAMOND_PICKAXE);
            pick.enchant(mending, 1);
            ItemStack pickAfter = kr.servermod.enchant.NoMending.swap(pick, level.registryAccess(), random);
            var bookStored = bookAfter.get(DataComponents.STORED_ENCHANTMENTS);
            if (bookAfter.is(Items.ENCHANTED_BOOK) && bookStored != null && bookStored.size() == 1
                    && !kr.servermod.enchant.NoMending.hasMending(bookAfter)
                    && pickAfter.is(Items.DIAMOND_PICKAXE) && pickAfter.getEnchantments().size() == 1
                    && !kr.servermod.enchant.NoMending.hasMending(pickAfter)) {
                swapped++;
            }
        }
        report.check("갑옷(흉갑 · 부츠)의 수선은 특별 수선으로 · 수선 하나뿐이던 책 · 곡괭이는 다른 마법 하나로 바뀜(200번 중 " + swapped + ")",
                armorKept && swapped == 200);

        // 진짜 전리품 표 — 시련의 금고 희귀 보상은 목록을 안 거치고 책 마법 다섯(그중 수선) 중 하나를 집는다: 3000번이면 수선 책이 50번쯤
        var tables = level.getServer().reloadableRegistries();
        Vec3 origin = Vec3.atCenterOf(at);
        var chest = new net.minecraft.world.level.storage.loot.LootParams.Builder(level)
                .withParameter(net.minecraft.world.level.storage.loot.parameters.LootContextParams.ORIGIN, origin)
                .create(net.minecraft.world.level.storage.loot.parameters.LootContextParamSets.CHEST);
        var vault = tables.getLootTable(net.minecraft.world.level.storage.loot.BuiltInLootTables.TRIAL_CHAMBERS_REWARD_RARE);
        int vaultMending = 0;
        int vaultPlainBooks = 0;
        int vaultEnchantedBooks = 0;
        for (int i = 0; i < 3000; i++) {
            for (ItemStack each : vault.getRandomItems(chest)) {
                vaultMending += kr.servermod.enchant.NoMending.hasMending(each) ? 1 : 0;
                vaultPlainBooks += each.is(Items.BOOK) ? 1 : 0;
                vaultEnchantedBooks += each.is(Items.ENCHANTED_BOOK) ? 1 : 0;
            }
        }
        var fishing = new net.minecraft.world.level.storage.loot.LootParams.Builder(level)
                .withParameter(net.minecraft.world.level.storage.loot.parameters.LootContextParams.ORIGIN, origin)
                .withParameter(net.minecraft.world.level.storage.loot.parameters.LootContextParams.TOOL, new ItemStack(Items.FISHING_ROD))
                .create(net.minecraft.world.level.storage.loot.parameters.LootContextParamSets.FISHING);
        var treasure = tables.getLootTable(net.minecraft.world.level.storage.loot.BuiltInLootTables.FISHING_TREASURE);
        int fishMending = 0;
        int fishEnchanted = 0;
        for (int i = 0; i < 3000; i++) {
            for (ItemStack each : treasure.getRandomItems(fishing)) {
                fishMending += kr.servermod.enchant.NoMending.hasMending(each) ? 1 : 0;
                fishEnchanted += net.minecraft.world.item.enchantment.EnchantmentHelper.hasAnyEnchantments(each) ? 1 : 0;
            }
        }
        report.check("진짜 전리품 3000번씩: 시련의 금고 희귀 보상 수선 " + vaultMending + "(그냥 책 " + vaultPlainBooks + " · 마법 책 "
                        + vaultEnchantedBooks + ") · 낚시 보물 수선 " + fishMending + "(마법 붙은 것 " + fishEnchanted + ")",
                vaultMending == 0 && vaultPlainBooks == 0 && vaultEnchantedBooks > 0 && fishMending == 0 && fishEnchanted > 100);

        // 엔드 도시 상자 — 갑옷엔 수선이 나오고(1.7.0 부터 특별 수선으로), 갑옷이 아닌 것(검 · 곡괭이 · 삽)엔 안 나온다(11-11)
        var endCity = tables.getLootTable(net.minecraft.world.level.storage.loot.BuiltInLootTables.END_CITY_TREASURE);
        int armorMending = 0;
        int armorVanilla = 0;
        int armorEnchanted = 0;
        int otherMending = 0;
        int otherEnchanted = 0;
        for (int i = 0; i < 3000; i++) {
            for (ItemStack each : endCity.getRandomItems(chest)) {
                if (!net.minecraft.world.item.enchantment.EnchantmentHelper.hasAnyEnchantments(each)) {
                    continue;
                }
                boolean armor = kr.servermod.enchant.NoMending.keeps(each);
                boolean has = kr.servermod.enchant.NoMending.hasMending(each);
                armorEnchanted += armor ? 1 : 0;
                armorMending += armor && specialMending(each) ? 1 : 0;
                armorVanilla += armor && has ? 1 : 0;
                otherEnchanted += armor ? 0 : 1;
                otherMending += !armor && has ? 1 : 0;
            }
        }
        report.check("엔드 도시 상자 3000번: 갑옷 특별 수선 " + armorMending + "(바닐라 수선 " + armorVanilla + ") / 마법 갑옷 " + armorEnchanted
                        + " · 갑옷 아닌 것 수선 " + otherMending + " / " + otherEnchanted,
                armorMending > 0 && armorVanilla == 0 && armorEnchanted > 100 && otherMending == 0 && otherEnchanted > 100);
    }

    private static boolean specialMending(ItemStack stack) {
        return kr.servermod.enchant.SpecialEnchants.levelOnStack(stack, kr.servermod.enchant.SpecialEnchant.MENDING) == 1;
    }

    /** 갑옷의 바닐라 수선 → 특별 수선(1.7.0, 11-25 사용자 "기존 갑옷에 있던 일반수선은 특별수선으로 알아서 바뀌게끔"). */
    private static void armor(Report report, ServerLevel level, EnchantManager enchanting, CoinManager coins, BlockPos base) {

        SpecialEnchants enchants = enchanting.enchants();
        Holder<Enchantment> vanilla = EnchantTest.enchantment(level, Enchantments.MENDING);
        Holder<Enchantment> protection = EnchantTest.enchantment(level, Enchantments.PROTECTION);

        ItemStack chest = new ItemStack(Items.DIAMOND_CHESTPLATE);
        chest.enchant(vanilla, 1);
        chest.enchant(protection, 4);
        boolean changed = NoMending.toSpecial(chest);
        ItemStack pick = new ItemStack(Items.DIAMOND_PICKAXE);
        pick.enchant(vanilla, 1);
        ItemStack elytra = new ItemStack(Items.ELYTRA);
        elytra.enchant(vanilla, 1);
        ItemStack tough = EnchantTest.tool(Items.IRON_CHESTPLATE, enchants, SpecialEnchant.UNYIELDING, 2);
        tough.enchant(vanilla, 1);
        NoMending.toSpecial(tough);
        report.check("갑옷의 바닐라 수선 → 특별 수선(보호 IV 는 그대로) · 곡괭이 · 겉날개의 수선은 그대로 · 불굴이 있던 갑옷은 불굴만 남음",
                changed && !NoMending.hasMending(chest) && enchants.level(chest, SpecialEnchant.MENDING) == 1
                        && EnchantmentHelper.getItemEnchantmentLevel(protection, chest) == 4
                        && !NoMending.toSpecial(pick) && NoMending.hasMending(pick)
                        && !NoMending.toSpecial(elytra) && NoMending.hasMending(elytra)
                        && !NoMending.hasMending(tough) && enchants.current(tough) == SpecialEnchant.UNYIELDING
                        && enchants.level(tough, SpecialEnchant.MENDING) == 0);

        // 가지고 있는 것 — 가방 · 입은 것 · 엔더 상자
        Bot owner = EnchantTest.bot(level, coins, base.above());
        ItemStack helmet = new ItemStack(Items.IRON_HELMET);
        helmet.enchant(vanilla, 1);
        ItemStack boots = new ItemStack(Items.IRON_BOOTS);
        boots.enchant(vanilla, 1);
        ItemStack legs = new ItemStack(Items.IRON_LEGGINGS);
        legs.enchant(vanilla, 1);
        ItemStack ownPick = new ItemStack(Items.IRON_PICKAXE);
        ownPick.enchant(vanilla, 1);
        owner.getInventory().setItem(3, helmet);
        owner.getInventory().setItem(4, ownPick);
        owner.setItemSlot(EquipmentSlot.FEET, boots);
        owner.getEnderChestInventory().setItem(0, legs);
        // 11-28 사용자 "셜커 상자 안에있던 수선 갑바들이 특별로 안바낀거같다" — 가방 속 셜커 상자 · 꾸러미 안까지
        ItemStack boxedChest = new ItemStack(Items.DIAMOND_CHESTPLATE);
        boxedChest.enchant(vanilla, 1);
        ItemStack boxedPick = new ItemStack(Items.DIAMOND_PICKAXE);
        boxedPick.enchant(vanilla, 1);
        List<ItemStack> boxItems = new java.util.ArrayList<>(java.util.Collections.nCopies(27, ItemStack.EMPTY));
        boxItems.set(0, boxedPick);
        boxItems.set(2, boxedChest);
        ItemStack shulker = new ItemStack(Items.SHULKER_BOX);
        shulker.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(boxItems));
        owner.getInventory().setItem(5, shulker);
        ItemStack bagged = new ItemStack(Items.IRON_HELMET);
        bagged.enchant(vanilla, 1);
        ItemStack bundle = new ItemStack(Items.BUNDLE);
        bundle.set(DataComponents.BUNDLE_CONTENTS, new BundleContents(List.of(ItemStackTemplate.fromNonEmptyStack(bagged))));
        owner.getInventory().setItem(6, bundle);
        int scanned = NoMending.scan(owner);
        boolean all = enchants.level(owner.getInventory().getItem(3), SpecialEnchant.MENDING) == 1
                && enchants.level(owner.getItemBySlot(EquipmentSlot.FEET), SpecialEnchant.MENDING) == 1
                && enchants.level(owner.getEnderChestInventory().getItem(0), SpecialEnchant.MENDING) == 1
                && NoMending.hasMending(owner.getInventory().getItem(4));
        List<ItemStack> boxAfter = owner.getInventory().getItem(5).get(DataComponents.CONTAINER).allItemsCopyStream().toList();
        List<ItemStack> bundleAfter = owner.getInventory().getItem(6).get(DataComponents.BUNDLE_CONTENTS).itemCopyStream().toList();
        boolean inside = boxAfter.size() >= 3 && boxAfter.get(1).isEmpty()
                && boxAfter.get(2).is(Items.DIAMOND_CHESTPLATE) && enchants.level(boxAfter.get(2), SpecialEnchant.MENDING) == 1
                && !NoMending.hasMending(boxAfter.get(2)) && NoMending.hasMending(boxAfter.get(0))
                && bundleAfter.size() == 1 && enchants.level(bundleAfter.get(0), SpecialEnchant.MENDING) == 1;
        report.check("접속할 때 한 번 — 가방 · 입은 신발 · 엔더 상자 · 셜커 상자 속(칸 자리 그대로) · 꾸러미 속 갑옷 " + scanned
                        + "개가 특별 수선으로, 곡괭이는 상자 속까지 그대로 · 다시 봐도 0개",
                scanned == 5 && all && inside && NoMending.scan(owner) == 0);

        // 땅에 놓아 둔 상자 — 창을 열 때 그 안(상자 속 셜커 상자까지)
        SimpleContainer placed = new SimpleContainer(27);
        ItemStack looseBoots = new ItemStack(Items.GOLDEN_BOOTS);
        looseBoots.enchant(vanilla, 1);
        ItemStack boxedLegs = new ItemStack(Items.DIAMOND_LEGGINGS);
        boxedLegs.enchant(vanilla, 1);
        List<ItemStack> innerItems = new java.util.ArrayList<>(java.util.Collections.nCopies(27, ItemStack.EMPTY));
        innerItems.set(7, boxedLegs);
        ItemStack innerBox = new ItemStack(Items.SHULKER_BOX);
        innerBox.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(innerItems));
        placed.setItem(4, looseBoots);
        placed.setItem(10, innerBox);
        ChestMenu menu = ChestMenu.threeRows(99, owner.getInventory(), placed);
        int opened = NoMending.opened(owner, menu);
        List<ItemStack> innerAfter = placed.getItem(10).get(DataComponents.CONTAINER).allItemsCopyStream().toList();
        report.check("놓아 둔 상자를 열면 — 칸의 갑옷 · 그 안 셜커 상자 속 갑옷 " + opened + "개가 특별 수선으로 · 다시 열어도 0개",
                opened == 2 && enchants.level(placed.getItem(4), SpecialEnchant.MENDING) == 1
                        && innerAfter.size() >= 8 && enchants.level(innerAfter.get(7), SpecialEnchant.MENDING) == 1
                        && NoMending.opened(owner, menu) == 0);
    }
}
