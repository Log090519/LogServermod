package kr.servermod.dev;

import it.unimi.dsi.fastutil.ints.IntList;
import kr.servermod.coin.CoinManager;
import kr.servermod.cosmetic.FootstepCharm;
import kr.servermod.cosmetic.FootstepEffect;
import kr.servermod.cosmetic.FootstepManager;
import kr.servermod.cosmetic.WandManager;
import kr.servermod.dev.SelfTest.Bot;
import kr.servermod.dev.SelfTest.Report;
import kr.servermod.enchant.ModItems;
import kr.servermod.enchant.SpecialEnchant;
import kr.servermod.gui.ChestGui;
import kr.servermod.npc.NpcManager;
import kr.servermod.npc.NpcPosition;
import kr.servermod.npc.NpcType;
import kr.servermod.pass.SeasonPassManager;
import kr.servermod.pass.WinterCosmetics;
import kr.servermod.pass.WinterFootstep;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.LevelBasedPermissionSet;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.animal.pig.Pig;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.item.BoneMealItem;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.FireworkExplosion;
import net.minecraft.world.item.component.Fireworks;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.FarmlandBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.level.storage.LevelData;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

import static kr.servermod.dev.SelfTest.click;
import static kr.servermod.dev.SelfTest.count;
import static kr.servermod.dev.SelfTest.online;
import static kr.servermod.dev.SelfTest.shown;
import static kr.servermod.dev.ShopTest.fresh;

/**
 * /selftest misc — 주민 우클릭, 지팡이, 발자국 부적 창, 귀환 주문서, 도를 넘은 행운, 폭죽 지팡이 폭죽의 피해, 주민 자리
 * (10-08 전체 기능 시험 때 붙임).
 *
 * <p>귀환 주문서 3초 뒤 이동과 도를 넘은 행운은 접속 목록의 사람만 보므로 가짜 플레이어를 잠깐 접속 목록에 넣는다
 * ({@link SelfTest#online}). 이동은 {@link Bot#teleports} 에 남는다. 시간이 걸리는 것은 몇 초 뒤 따로 확인해서
 * 결과가 "(몇 초 뒤 확인)" 묶음으로 찍힌다 — 다 찍히려면 20초쯤 걸린다.
 */
final class MiscTest {

    /** 창 칸 — 상점 첫 화면 가공 · 퀘스트 쉬움 · 부지 목록 · 부지 지도 · 부적 켜짐 · 주문서 스폰/침대/닫기. */
    private static final int SHOP_PROCESS = 15;
    private static final int QUEST_EASY = 10;
    private static final int CHARM_TOGGLE = 4;
    private static final int SCROLL_SPAWN = 11;
    private static final int SCROLL_BED = 15;
    private static final int SCROLL_CLOSE = 22;

    private MiscTest() {
    }

    static int run(CommandSourceStack source, SelfTest.Managers m) {

        Report report = new Report(source);
        ServerLevel level = source.getServer().overworld();
        BlockPos base = new BlockPos(5200, 300, 5000);
        level.getChunk(base);
        EnchantTest.clear(level, base, 10);

        npcClicks(report, level, m, base);
        wands(report, level, m.coins(), base);
        footstepCharm(report, level, m.coins(), base);
        Bot traveler = scrollWindow(report, level, m.coins(), base);
        scrollInArena(report, m.pvp());
        wildCrops(report, level, base.offset(-24, 0, 0));
        homeCommand(report, source, level, base.offset(0, 0, 24));
        noMending(report, level, base.offset(0, 0, -24));
        int result = report.finish("주민·지팡이·부적·귀환 주문서 창");

        returnScroll(source, level, traveler);
        overgrownLuck(source, level, m, base.offset(32, 0, 0));
        fireworkDamage(source, level, base);
        npcPlaces(source, level, m.npcs());
        return result;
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
        recipeBook(report, level);
    }

    /** 접속하면 모드 조합법이 레시피북에(11-02 사용자) — 강화석 파편 · 강화석, 두 번째부턴 새로 넣는 것 없음. */
    private static void recipeBook(Report report, ServerLevel level) {
        Bot reader = new Bot(level, java.util.UUID.randomUUID());
        int first = kr.servermod.ServerMod.unlockRecipes(reader, level.getServer());
        int again = kr.servermod.ServerMod.unlockRecipes(reader, level.getServer());
        boolean fragment = reader.getRecipeBook().contains(net.minecraft.resources.ResourceKey.create(
                net.minecraft.core.registries.Registries.RECIPE, Identifier.fromNamespaceAndPath(kr.servermod.ServerMod.MOD_ID, "enchant_stone_fragment")));
        boolean stone = reader.getRecipeBook().contains(net.minecraft.resources.ResourceKey.create(
                net.minecraft.core.registries.Registries.RECIPE, Identifier.fromNamespaceAndPath(kr.servermod.ServerMod.MOD_ID, "enchant_stone")));
        report.check("접속하면 레시피북에 강화석 파편 · 강화석 조합법 (처음 " + first + "개 · 다시 " + again + "개)",
                fragment && stone && first >= 2 && again == 0);
        reader.discard();

        // 강화석 파편 재료: 네더라이트 파편 → 석탄(11-13 사용자)
        report.check("강화석 파편 — 석탄으로 만들어짐 · 네더라이트 파편으론 안 됨",
                fragmentFrom(level, net.minecraft.world.item.Items.COAL) && !fragmentFrom(level, net.minecraft.world.item.Items.NETHERITE_SCRAP));
    }

    private static boolean fragmentFrom(ServerLevel level, net.minecraft.world.item.Item last) {
        List<ItemStack> grid = new java.util.ArrayList<>();
        for (net.minecraft.world.item.Item item : List.of(net.minecraft.world.item.Items.AMETHYST_SHARD, net.minecraft.world.item.Items.REDSTONE,
                net.minecraft.world.item.Items.DIAMOND, net.minecraft.world.item.Items.IRON_INGOT, net.minecraft.world.item.Items.GOLD_INGOT,
                net.minecraft.world.item.Items.COPPER_INGOT, net.minecraft.world.item.Items.LAPIS_LAZULI, net.minecraft.world.item.Items.EMERALD, last)) {
            grid.add(new ItemStack(item));
        }
        net.minecraft.world.item.crafting.CraftingInput input = net.minecraft.world.item.crafting.CraftingInput.of(3, 3, grid);
        return level.getServer().getRecipeManager().getRecipeFor(net.minecraft.world.item.crafting.RecipeType.CRAFTING, input, level)
                .map(holder -> holder.value().assemble(input).is(kr.servermod.enchant.ModItems.ENCHANT_STONE_FRAGMENT))
                .orElse(false);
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

    // =========================
    // 야생 작물 — 뼛가루가 안 먹는다(10-15 경제 점검: 덤불 하나와 뼈로 얼마든지 늘릴 수 있었다)
    // =========================

    private static void wildCrops(Report report, ServerLevel level, BlockPos pos) {

        // 야생 벼(물속 두 칸)도 같은 장치로 막히니 시험은 풀밭에 놓는 양배추 하나로 본다
        EnchantTest.clear(level, pos, 4);
        Block wild = BuiltInRegistries.BLOCK.getOptional(Identifier.fromNamespaceAndPath("farmersdelight", "wild_cabbages")).orElseThrow();
        level.setBlock(pos.below(), Blocks.GRASS_BLOCK.defaultBlockState(), Block.UPDATE_ALL);
        level.setBlock(pos, wild.defaultBlockState(), Block.UPDATE_ALL);
        boolean grew = false;
        for (int i = 0; i < 20; i++) {
            grew |= BoneMealItem.growCrop(new ItemStack(Items.BONE_MEAL), level, pos);
        }
        int count = 0;
        for (BlockPos each : BlockPos.betweenClosed(pos.offset(-4, -1, -4), pos.offset(4, 1, 4))) {
            if (level.getBlockState(each).is(wild)) {
                count++;
            }
        }
        report.check("야생 양배추에 뼛가루 20번 — 안 먹고 옆으로 안 퍼짐(" + count + "개)", level.getBlockState(pos).is(wild) && !grew && count == 1);
        EnchantTest.clear(level, pos, 4);
    }

    // =========================
    // 주민 우클릭
    // =========================

    private static void npcClicks(Report report, ServerLevel level, SelfTest.Managers m, BlockPos base) {

        Bot bot = fresh(level, m.coins(), 0, base.above());

        for (NpcType type : NpcType.values()) {
            bot.closeContainer();
            bot.teleports.clear();
            InteractionResult result = interact(bot, level, npc(level, type.tag()), InteractionHand.MAIN_HAND);
            String what;
            boolean ok;
            switch (type) {
                case SHOP -> {
                    what = "상점 창";
                    ok = shown(bot, SHOP_PROCESS).equals("가공");
                }
                case QUEST -> {
                    what = "퀘스트 창";
                    ok = shown(bot, QUEST_EASY).contains("쉬움");
                }
                case PVP -> {
                    // 대결장(10-14)은 새 창뿐 — 우리 모드 신호를 못 받는 가짜 플레이어에겐 안내만, 상자 창 · 이동 없음
                    what = "대결장(새 창만 — 가짜 플레이어엔 안내만)";
                    ok = bot.containerMenu == bot.inventoryMenu && bot.teleports.isEmpty();
                }
                case WORLD -> {
                    // 월드 이동(1.5.0)도 새 창뿐 — 가짜 플레이어엔 안내만, 이동 없음
                    what = "월드 이동(새 창만 — 가짜 플레이어엔 안내만)";
                    ok = bot.containerMenu == bot.inventoryMenu && bot.teleports.isEmpty();
                }
                case FISHING -> {
                    // 낚시꾼(10-24)도 새 창뿐(상점 창의 낚시 모드)
                    what = "낚시꾼(새 창만 — 가짜 플레이어엔 안내만)";
                    ok = bot.containerMenu == bot.inventoryMenu && bot.teleports.isEmpty();
                }
                default -> {
                    what = "(시험이 모르는 주민)";
                    ok = false;
                }
            }
            report.check(type.displayName() + " 주민 우클릭 → " + what, result.consumesAction() && ok);
        }

        bot.closeContainer();
        InteractionResult offHand = interact(bot, level, npc(level, NpcType.SHOP.tag()), InteractionHand.OFF_HAND);
        InteractionResult plain = interact(bot, level, npc(level, "something_else"), InteractionHand.MAIN_HAND);
        report.check("보조 손 신호는 막기만 하고 창은 한 번만 · 표식 없는 주민은 그냥 둠(바닐라 거래)",
                offHand.consumesAction() && bot.containerMenu == bot.inventoryMenu && plain == InteractionResult.PASS);

        // 말 건 사람 쪽을 보고 연다 · 둘이 열면 마지막으로 연 사람 쪽(11-13 사용자)
        bot.closeContainer();
        Villager shop = npc(level, NpcType.SHOP.tag());
        shop.snapTo(bot.getX(), bot.getY(), bot.getZ() + 4, 0F, 0F); // 첫 사람은 주민의 북쪽
        interact(bot, level, shop, InteractionHand.MAIN_HAND);
        boolean first = faces(shop, bot);
        bot.closeContainer();
        Bot second = fresh(level, m.coins(), 0, base.above().offset(4, 0, 4)); // 둘째는 주민의 동쪽
        interact(second, level, shop, InteractionHand.MAIN_HAND);
        second.closeContainer();
        report.check("로비 주민이 말 건 사람 쪽을 봄 · 둘이 열면 마지막으로 연 사람 쪽",
                first && faces(shop, second) && !faces(shop, bot));

        // 2초 동안 아무도 안 걸면 제자리 방향으로 천천히(1.6.0 — 11-18 사용자 "2초 동안 추가 반응이 없으면 다시 기본 시야로")
        // 둘째(동쪽)는 마침 상점 주민의 제자리 방향일 수 있어서, 돌아가는 걸 보려고 첫째(북쪽)가 다시 건다
        Float home = kr.servermod.npc.NpcLook.homeYaw(shop);
        kr.servermod.npc.NpcLook.pass(kr.servermod.npc.NpcLook.RETURN_TICKS - 10);
        interact(bot, level, shop, InteractionHand.MAIN_HAND); // 2초 되기 전에 또 걸면 다시 2초
        bot.closeContainer();
        kr.servermod.npc.NpcLook.pass(kr.servermod.npc.NpcLook.RETURN_TICKS - 1);
        boolean stillFacing = faces(shop, bot) && home != null
                && Math.abs(net.minecraft.util.Mth.wrapDegrees(shop.getYHeadRot() - home)) > 15F;
        float before = shop.getYHeadRot();
        kr.servermod.npc.NpcLook.pass(1);
        float step = Math.abs(net.minecraft.util.Mth.wrapDegrees(shop.getYHeadRot() - before));
        kr.servermod.npc.NpcLook.pass(20);
        boolean homeAgain = home != null && Math.abs(net.minecraft.util.Mth.wrapDegrees(shop.getYHeadRot() - home)) < 1F
                && Math.abs(net.minecraft.util.Mth.wrapDegrees(shop.getYRot() - home)) < 1F && Math.abs(shop.getXRot()) < 1F
                && !kr.servermod.npc.NpcLook.busy(shop);
        report.check("2초(" + kr.servermod.npc.NpcLook.RETURN_TICKS + "틱) 안에 또 걸면 계속 봄(" + stillFacing + ") · 지나면 한 틱에 15도 이하로("
                        + String.format("%.1f", step) + "도) · 제자리 방향(" + home + ")으로 돌아감(" + homeAgain + ")",
                stillFacing && step > 0F && step <= 15.01F && homeAgain);
    }

    private static boolean faces(Villager npc, ServerPlayer player) {
        float want = (float) Math.toDegrees(Math.atan2(player.getZ() - npc.getZ(), player.getX() - npc.getX())) - 90F;
        return Math.abs(net.minecraft.util.Mth.wrapDegrees(npc.getYHeadRot() - want)) < 1F
                && Math.abs(net.minecraft.util.Mth.wrapDegrees(npc.getYRot() - want)) < 1F;
    }

    private static Villager npc(ServerLevel level, String tag) {
        Villager villager = EntityTypes.VILLAGER.create(level, EntitySpawnReason.COMMAND);
        villager.addTag(tag);
        return villager;
    }

    private static InteractionResult interact(Bot bot, ServerLevel level, Villager villager, InteractionHand hand) {
        return UseEntityCallback.EVENT.invoker().interact(bot, level, hand, villager, new EntityHitResult(villager));
    }

    // =========================
    // 지팡이
    // =========================

    private static void wands(Report report, ServerLevel level, CoinManager coins, BlockPos base) {

        Bot waver = fresh(level, coins, 0, base.above());
        waver.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.BUBBLE_WAND));
        use(waver, level);
        boolean once = waver.getMainHandItem().getDamageValue() == 1
                && waver.getCooldowns().isOnCooldown(waver.getMainHandItem());
        use(waver, level);
        report.check("비눗방울 막대 — 한 번 쓰면 내구도 1 닳고 0.5초 대기, 대기 중엔 안 나감", once
                && waver.getMainHandItem().getDamageValue() == 1);

        int uses = 1;
        while (!waver.getMainHandItem().isEmpty() && uses < 200) {
            for (int i = 0; i < 10; i++) {
                waver.getCooldowns().tick();
            }
            use(waver, level);
            uses++;
        }
        report.check("100번 쓰면 사라짐(" + uses + "번째에)", waver.getMainHandItem().isEmpty() && uses == 100);

        waver.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.FIREWORK_WAND));
        use(waver, level);
        boolean fired = waver.getMainHandItem().getDamageValue() == 1
                && waver.getCooldowns().isOnCooldown(waver.getMainHandItem());
        for (int i = 0; i < 10; i++) {
            waver.getCooldowns().tick();
        }
        boolean waiting = waver.getCooldowns().isOnCooldown(waver.getMainHandItem());
        for (int i = 0; i < 10; i++) {
            waver.getCooldowns().tick();
        }
        report.check("폭죽 지팡이 — 한 번 쓰면 내구도 1 닳고 1초 대기(0.5초엔 아직 대기)", fired && waiting
                && !waver.getCooldowns().isOnCooldown(waver.getMainHandItem()));
    }

    private static void use(Bot bot, ServerLevel level) {
        bot.gameMode.useItem(bot, level, bot.getMainHandItem(), InteractionHand.MAIN_HAND);
    }

    // =========================
    // 발자국 부적 창
    // =========================

    /**
     * 진짜 접속 시험 {@code footsteplive} 용(10-11) — 접속한 사람에게 발자국 부적을 해금해 둔다(이미 있으면 그대로).
     * 창은 클라이언트가 인벤토리의 발자국 단추로 연다 — 그 신호가 진짜로 오가는지가 시험이다.
     */
    static int unlockForPlayers(CommandSourceStack source) {

        Report report = new Report(source);

        for (ServerPlayer player : source.getServer().getPlayerList().getPlayers()) {

            if (player instanceof FakePlayer) {
                continue;
            }

            FootstepManager.unlock(player);
            report.check(player.getName().getString() + " 의 발자국 해금", FootstepManager.owns(player));
        }

        return report.finish("발자국 해금(진짜 접속)");
    }

    /**
     * 진짜 접속 시험 {@code footprintlive} 용 — 접속한 사람에게 발자국 · 눈 장화 발도장을 주고, 하늘에 돌길(남쪽으로 25칸)을
     * 깔아 그 위 남쪽을 보게 세운다. 돌길은 서 있던 자리에서 동쪽으로 {@link #FOOTPRINT_AWAY} 칸 떨어진 하늘에 — 스폰 위에 깔면
     * 개발 월드의 리스폰 반경(10칸)이 그 돌을 땅으로 쳐서 {@code /home} · 첫 접속이 y 220 으로 갔다(10-29 /home 시험 실패 원인). 클라이언트가 걸어 보고 발목에서 피어오른 발자국 그림을 센다. 정품 인증 서버(진짜 서버)에서는
     * 하지 않는다 — 진짜 사람의 발자국을 바꾸고 하늘에 블록을 깐다.
     */
    static final int FOOTPRINT_AWAY = 200;

    static int footprintForPlayers(CommandSourceStack source, SeasonPassManager pass) {

        Report report = new Report(source);

        if (source.getServer().usesAuthentication()) {
            report.check("정품 인증 서버에서는 하지 않는다(진짜 사람의 발자국을 바꾸므로)", false);
            return report.finish("시즌패스 발도장 주기");
        }

        for (ServerPlayer player : source.getServer().getPlayerList().getPlayers()) {

            if (player instanceof FakePlayer) {
                continue;
            }

            ServerLevel level = player.level();
            BlockPos start = BlockPos.containing(player.getX() + FOOTPRINT_AWAY, 220, player.getZ());
            for (int dz = -1; dz <= 25; dz++) {
                for (int dx = -1; dx <= 1; dx++) {
                    level.setBlockAndUpdate(start.offset(dx, -1, dz), Blocks.STONE.defaultBlockState());
                    for (int dy = 0; dy <= 2; dy++) {
                        level.setBlockAndUpdate(start.offset(dx, dy, dz), Blocks.AIR.defaultBlockState());
                    }
                }
            }
            player.connection.teleport(start.getX() + 0.5, start.getY(), start.getZ() + 0.5, 0f, 30f);

            FootstepManager.unlock(player);
            pass.cosmetics().unlock(player, WinterCosmetics.Kind.FOOTSTEP, WinterFootstep.SNOW_BOOT.id());
            report.check(player.getName().getString() + " 에게 발자국 · 눈 장화 발도장(돌길 위)",
                    FootstepManager.get().setSeasonStep(player, WinterFootstep.SNOW_BOOT)
                            && FootstepManager.get().seasonFor(player) == WinterFootstep.SNOW_BOOT);
        }

        return report.finish("시즌패스 발도장 주기");
    }

    private static void footstepCharm(Report report, ServerLevel level, CoinManager coins, BlockPos base) {

        FootstepManager footsteps = FootstepManager.get();
        FootstepEffect[] effects = FootstepEffect.values();
        int[] slots = ChestGui.centeredSlots(effects.length, 1);

        // 0.7.0 — 부적은 아이템이 아니라 사람에게 붙는다. 안 샀어도 창은 열리되 잠김
        Bot walker = fresh(level, coins, 0, base.above());
        footsteps.open(walker);
        click(walker, slots[2]);
        report.check("부적이 없으면 창은 잠김 — 모양을 눌러도 그대로", shown(walker, CHARM_TOGGLE).contains("(잠김)")
                && !FootstepManager.owns(walker) && !footsteps.enabled(walker));

        FootstepManager.unlock(walker);
        footsteps.open(walker);
        report.check("산 부적은 하트·켜짐 · 두 번은 못 삼", shown(walker, CHARM_TOGGLE).startsWith("켜짐")
                && footsteps.enabled(walker) && footsteps.effect(walker) == FootstepEffect.HEART
                && !FootstepManager.unlock(walker));

        click(walker, CHARM_TOGGLE);
        report.check("켜짐 칸을 누르면 꺼짐", !footsteps.enabled(walker) && shown(walker, CHARM_TOGGLE).startsWith("꺼짐"));

        click(walker, slots[2]);
        report.check("모양(" + effects[2].displayName() + ")을 고르면 그걸로 바뀌고 다시 켜짐",
                footsteps.effect(walker) == effects[2] && footsteps.enabled(walker));

        // 시즌패스 줄(10-10) — 패스를 안 산 사람에겐 넷 다 잠김, 몇 단계 보상인지 보인다
        report.check("시즌패스 줄 — 안 받은 발도장 넷은 잠김(1단계 눈 장화 자국)", shown(walker, 18).startsWith("시즌패스")
                && shown(walker, 21).contains("(잠김)") && shown(walker, 21).contains("시즌패스 1단계 (유료)")
                && shown(walker, 24).contains("(잠김)"));
        click(walker, 21);
        report.check("안 받은 발도장은 눌러도 그대로", footsteps.seasonFor(walker) == null
                && footsteps.effect(walker) == effects[2]);

        click(walker, 31);
        report.check("닫기는 31번 칸", walker.containerMenu == walker.inventoryMenu);

        // 0.7.0 전에 산 부적 아이템 — 우클릭하면 설정째 해금으로 옮기고 아이템은 사라진다
        Bot old = fresh(level, coins, 0, base.above());
        old.setItemInHand(InteractionHand.MAIN_HAND, FootstepCharm.legacy(FootstepEffect.NOTE.id(), false));
        use(old, level);
        report.check("옛 부적 아이템을 우클릭하면 설정째(음표·꺼짐) 해금으로 옮기고 아이템은 사라짐, 창이 열림",
                FootstepManager.owns(old) && footsteps.effect(old) == FootstepEffect.NOTE && !footsteps.enabled(old)
                        && count(old, ModItems.FOOTSTEP_CHARM) == 0 && shown(old, CHARM_TOGGLE).startsWith("꺼짐"));
        old.closeContainer();

        old.setItemInHand(InteractionHand.MAIN_HAND, FootstepCharm.legacy(FootstepEffect.HEART.id(), true));
        use(old, level);
        report.check("이미 해금했으면 옛 부적은 건드리지 않음(남에게 줄 수 있다)", count(old, ModItems.FOOTSTEP_CHARM) == 1
                && footsteps.effect(old) == FootstepEffect.NOTE && !footsteps.enabled(old));
        old.closeContainer();
    }

    // =========================
    // 관리자 /home(10-24)
    // =========================

    /**
     * 진짜 명령으로 친다 — 관리자는 월드 스폰 근처로, 일반 사람은 명령이 없다(권한). performPrefixedCommand 는 /selftest 명령 안에서
     * 부르면 이 명령이 끝난 뒤로 미뤄져서 디스패처로 바로 실행한다.
     */
    private static void homeCommand(Report report, CommandSourceStack source, ServerLevel level, BlockPos base) {

        var server = source.getServer();
        BlockPos spawn = level.getRespawnData().pos();

        Bot plain = new Bot(level, java.util.UUID.randomUUID(), "HomePlain");
        plain.snapTo(base.getX() + 0.5, base.getY() + 1, base.getZ() + 0.5);
        boolean plainRefused = false;
        try {
            server.getCommands().getDispatcher().execute("home", plain.createCommandSourceStack());
        } catch (Exception e) {
            plainRefused = true;
        }

        Bot admin = new Bot(level, java.util.UUID.randomUUID(), "HomeAdmin");
        admin.snapTo(base.getX() + 0.5, base.getY() + 1, base.getZ() + 0.5);
        String error = "";
        try {
            server.getCommands().getDispatcher().execute("home",
                    admin.createCommandSourceStack().withPermission(LevelBasedPermissionSet.GAMEMASTER));
        } catch (Exception e) {
            error = " — " + e.getMessage();
        }

        TeleportTransition last = admin.teleports.isEmpty() ? null : admin.teleports.getLast();
        double away = last == null ? -1 : last.position().distanceTo(Vec3.atBottomCenterOf(spawn));
        report.check("관리자 /home — 월드 스폰(" + spawn.toShortString() + ") 근처로(" + (last == null ? "안 감" + error : (int) away + "칸") + ")"
                        + " · 일반 사람은 명령이 없음(거절 " + plainRefused + " · 보내짐 " + plain.teleports.size() + "번)",
                last != null && last.newLevel() == server.findRespawnDimension() && away < 16 && plainRefused && plain.teleports.isEmpty());
    }

    // =========================
    // 귀환 주문서
    // =========================

    private static Bot scrollWindow(Report report, ServerLevel level, CoinManager coins, BlockPos base) {

        Bot traveler = fresh(level, coins, 0, base.above());
        traveler.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.RETURN_SCROLL, 3));
        // 침대가 없으면 창 없이 바로 스폰으로 가므로(10-10) 창은 침대를 저장해 두고 본다 — 바로 가는 건 접속 시험에서
        traveler.setRespawnPosition(new ServerPlayer.RespawnConfig(
                LevelData.RespawnData.of(level.dimension(), base, 0F, 0F), false), false);
        use(traveler, level);
        report.check("침대가 있으면 주문서 우클릭 → 창(스폰으로 · 내 침대로)", shown(traveler, SCROLL_SPAWN).startsWith("스폰으로")
                && shown(traveler, SCROLL_BED).startsWith("내 침대로"));

        click(traveler, SCROLL_CLOSE);
        report.check("닫기", traveler.containerMenu == traveler.inventoryMenu && traveler.teleports.isEmpty());
        traveler.setRespawnPosition(null, false);
        return traveler;
    }

    /** 대결장 월드에선 주문서를 못 씀(11-02 사용자) — 창도 귀환도 없고 주문서 그대로. */
    private static void scrollInArena(Report report, kr.servermod.pvp.PvpManager pvp) {
        ServerLevel arena = pvp.level();
        if (arena == null) {
            report.check("대결장에선 귀환 주문서 못 씀 — 대결장 월드가 없음", false);
            return;
        }
        Vec3 at = kr.servermod.pvp.PvpArena.outside();
        arena.getChunk(BlockPos.containing(at));
        Bot fighter = new Bot(arena, java.util.UUID.randomUUID());
        fighter.snapTo(at.x, at.y, at.z, 0, 0);
        fighter.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.RETURN_SCROLL, 2));
        // 침대가 있어도(창이 뜨는 경우) · 없어도(바로 가는 경우) 막혀야 한다
        use(fighter, arena);
        boolean noBed = fighter.containerMenu == fighter.inventoryMenu && !kr.servermod.consumable.ReturnScrollWindow.casting(fighter);
        fighter.setRespawnPosition(new ServerPlayer.RespawnConfig(
                LevelData.RespawnData.of(Level.OVERWORLD, BlockPos.ZERO, 0F, 0F), false), false);
        use(fighter, arena);
        boolean withBed = fighter.containerMenu == fighter.inventoryMenu && !kr.servermod.consumable.ReturnScrollWindow.casting(fighter);
        report.check("대결장 월드에선 귀환 주문서 못 씀 — 창 · 귀환 없음 · 주문서 그대로(침대 없음 " + noBed + " · 있음 " + withBed + ")",
                noBed && withBed && scrolls(fighter) == 2 && fighter.teleports.isEmpty());
        fighter.discard();
    }

    /**
     * 접속한 사람으로 놓고 3초 뒤 이동을 끝까지 — 스폰 · 움직이면 취소 · 맞으면 취소 · 침대 · 침대가 없어지면 그대로.
     * 단계마다 70틱(3.5초)을 둔다.
     */
    private static void returnScroll(CommandSourceStack source, ServerLevel level, Bot traveler) {

        Report report = new Report(source);
        Vec3 start = traveler.position();
        BlockPos bed = BlockPos.containing(start).offset(4, 0, 4);

        online(traveler, true);
        use(traveler, level);
        boolean direct = traveler.containerMenu == traveler.inventoryMenu;
        use(traveler, level);
        boolean busy = traveler.containerMenu == traveler.inventoryMenu;

        SelfTest.later(70, () -> {
            report.check("침대가 없으면 창 없이 3초 뒤 스폰으로, 도착할 때 주문서 한 장(3 → 2) · 가는 중에 또 써도 창이 안 뜸",
                    direct && busy
                    && traveler.teleports.size() == 1 && traveler.teleports.getFirst().newLevel() == level
                    && traveler.position().distanceTo(start) > 2 && scrolls(traveler) == 2);
            back(traveler, start);
            use(traveler, level);
        });
        SelfTest.later(80, () -> traveler.setPos(start.x + 1, start.y, start.z));
        SelfTest.later(150, () -> {
            report.check("가는 중에 움직이면 취소 — 주문서 그대로", traveler.teleports.size() == 1 && scrolls(traveler) == 2);
            back(traveler, start);
            use(traveler, level);
        });
        SelfTest.later(160, () -> {
            traveler.vulnerable = true;
            traveler.hurtServer(level, level.damageSources().generic(), 1F);
            traveler.vulnerable = false;
        });
        SelfTest.later(230, () -> {
            report.check("가는 중에 맞으면 취소 — 주문서 그대로", traveler.teleports.size() == 1 && scrolls(traveler) == 2
                    && traveler.getHealth() < traveler.getMaxHealth());
            placeBed(level, bed);
            traveler.setRespawnPosition(new ServerPlayer.RespawnConfig(
                    LevelData.RespawnData.of(level.dimension(), bed, 0F, 0F), false), false);
            back(traveler, start);
            use(traveler, level);
            report.check("침대를 저장하면 창에 \"내 침대로\"", shown(traveler, SCROLL_BED).startsWith("내 침대로"));
            click(traveler, SCROLL_BED);
        });
        SelfTest.later(300, () -> {
            report.check("침대를 고르면 3초 뒤 침대 옆으로(주문서 2 → 1)", traveler.teleports.size() == 2
                    && traveler.position().distanceTo(Vec3.atBottomCenterOf(bed)) < 3 && scrolls(traveler) == 1);
            back(traveler, start);
            choose(traveler, level, SCROLL_BED);
            level.setBlock(bed, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
            level.setBlock(bed.north(), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        });
        SelfTest.later(370, () -> {
            report.check("가는 사이 침대가 없어지면 몰래 스폰으로 보내지 않고 그대로(주문서도 그대로)",
                    traveler.teleports.size() == 2 && scrolls(traveler) == 1);
            online(traveler, false);
            report.finish("귀환 주문서(접속 시험, 19초 뒤 확인)");
        });
    }

    /** 주문서를 들고 우클릭해 창에서 그 칸을 고른다. */
    private static void choose(Bot traveler, ServerLevel level, int slot) {
        use(traveler, level);
        click(traveler, slot);
    }

    private static void back(Bot traveler, Vec3 start) {
        traveler.snapTo(start.x, start.y, start.z, 0F, 0F);
    }

    private static int scrolls(Bot bot) {
        return count(bot, ModItems.RETURN_SCROLL);
    }

    /** 북쪽을 보는 침대 — 발치가 여기, 머리가 한 칸 북쪽. */
    private static void placeBed(ServerLevel level, BlockPos foot) {
        BlockState state = Blocks.BED.pick(DyeColor.RED).defaultBlockState()
                .setValue(BedBlock.FACING, Direction.NORTH).setValue(BedBlock.PART, BedPart.FOOT);
        level.setBlock(foot, state, Block.UPDATE_CLIENTS);
        level.setBlock(foot.north(), state.setValue(BedBlock.PART, BedPart.HEAD), Block.UPDATE_CLIENTS);
    }

    // =========================
    // 도를 넘은 행운
    // =========================

    /**
     * 7×7 젖은 밭 가운데에 괭이(도를 넘은 행운 III)를 들고 가만히 서 있게 한다. 사람이 없는 곳이라 바닐라 무작위 성장은 없다 —
     * 자라면 이 인챈트 덕이다. 반경(4) 밖 밀 하나는 그대로여야 한다. 3초 서 있은 뒤부터 1초에 세 포기씩 성장 한 번을
     * 시키는데 성장 한 번이 자랄 확률은 1/6 쯤이라, 20초를 두면 하나도 안 자랄 확률은 거의 없다.
     */
    private static void overgrownLuck(CommandSourceStack source, ServerLevel level, SelfTest.Managers m, BlockPos farm) {

        level.getChunk(farm);
        EnchantTest.clear(level, farm, 9);
        BlockState soil = Blocks.FARMLAND.defaultBlockState().setValue(FarmlandBlock.MOISTURE, FarmlandBlock.MAX_MOISTURE);
        BlockState seedling = ((CropBlock) Blocks.WHEAT).getStateForAge(0);
        List<BlockPos> field = new ArrayList<>();
        for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -3; dz <= 3; dz++) {
                level.setBlockAndUpdate(farm.offset(dx, 0, dz), soil);
                level.setBlockAndUpdate(farm.offset(dx, 1, dz), seedling);
                field.add(farm.offset(dx, 1, dz));
            }
        }
        BlockPos far = farm.offset(7, 1, 0);
        level.setBlockAndUpdate(far.below(), soil);
        level.setBlockAndUpdate(far, seedling);

        Bot gardener = fresh(level, m.coins(), 0, farm.above());
        ItemStack hoe = new ItemStack(Items.DIAMOND_HOE);
        m.enchanting().enchants().apply(hoe, SpecialEnchant.OVERGROWN_LUCK, 3);
        gardener.setItemInHand(InteractionHand.MAIN_HAND, hoe);
        online(gardener, true);

        SelfTest.later(400, () -> {
            Report report = new Report(source);
            int grown = 0;
            for (BlockPos pos : field) {
                grown += ((CropBlock) Blocks.WHEAT).getAge(level.getBlockState(pos)) > 0 ? 1 : 0;
            }
            int farAge = ((CropBlock) Blocks.WHEAT).getAge(level.getBlockState(far));
            report.check("도를 넘은 행운 III — 괭이 들고 20초 가만히 서 있으면 둘레 밀이 자람(49포기 중 " + grown
                    + "포기), 반경 밖은 그대로", grown > 0 && farAge == 0);
            online(gardener, false);
            report.finish("도를 넘은 행운(접속 시험, 20초 뒤 확인)");
        });
    }

    // =========================
    // 폭죽 지팡이 폭죽 — 아무도 안 다친다
    // =========================

    /** 엔티티가 바로 보이게 청크를 붙잡고 2초 뒤에 돼지 옆에서 터뜨려 본다. 보통 폭죽은 다쳐야 한다(대조). */
    private static void fireworkDamage(CommandSourceStack source, ServerLevel level, BlockPos base) {

        ChunkPos chunk = new ChunkPos(base.getX() >> 4, base.getZ() >> 4);
        level.setChunkForced(chunk.x(), chunk.z(), true);

        SelfTest.later(40, () -> {
            Report report = new Report(source);
            Pig target = EntityTypes.PIG.create(level, EntitySpawnReason.COMMAND);
            target.setPos(base.getX() + 0.5, base.getY() + 1, base.getZ() + 3.5);
            level.addFreshEntity(target);
            float full = target.getHealth();

            explode(level, rocket(level, base, true));
            float afterCosmetic = target.getHealth();
            target.invulnerableTime = 0;
            explode(level, rocket(level, base, false));
            float afterPlain = target.getHealth();

            report.check("폭죽 지팡이 폭죽은 터져도 옆 돼지가 안 다침(" + full + " → " + afterCosmetic
                    + "), 보통 폭죽은 다침(→ " + afterPlain + ")", afterCosmetic == full && afterPlain < full);
            target.discard();
            level.setChunkForced(chunk.x(), chunk.z(), false);
            report.finish("폭죽 지팡이 피해(2초 뒤 확인)");
        });
    }

    private static FireworkRocketEntity rocket(ServerLevel level, BlockPos base, boolean cosmetic) {
        ItemStack stack = new ItemStack(Items.FIREWORK_ROCKET);
        stack.set(DataComponents.FIREWORKS, new Fireworks(1, List.of(new FireworkExplosion(
                FireworkExplosion.Shape.SMALL_BALL, IntList.of(0xFF5A5A), IntList.of(), false, false))));
        FireworkRocketEntity rocket = new FireworkRocketEntity(level, base.getX() + 0.5, base.getY() + 1.5,
                base.getZ() + 0.5, stack);
        if (cosmetic) {
            rocket.addTag(WandManager.COSMETIC_TAG);
        }
        return rocket;
    }

    /** 폭죽이 터질 때 주변을 다치게 하는 부분만 부른다(private — 믹스인이 여기를 막는다). */
    private static void explode(ServerLevel level, FireworkRocketEntity rocket) {
        try {
            Method method = FireworkRocketEntity.class.getDeclaredMethod("dealExplosionDamage", ServerLevel.class);
            method.setAccessible(true);
            method.invoke(rocket, level);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    // =========================
    // 주민 자리
    // =========================

    /**
     * 본 월드 주민 청크를 붙잡아 두고 13초(자리 점검 두 번) 뒤에 다섯 다 서 있는지 본다. 사람이 없으면 마을 청크가
     * 닫혀 있어 점검이 건너뛰어지기 때문이다. 부지 관리인 청크는 원래 늘 열려 있다.
     */
    private static void npcPlaces(CommandSourceStack source, ServerLevel level, NpcManager npcs) {

        List<ChunkPos> held = new ArrayList<>();
        for (NpcType type : NpcType.values()) {
            NpcPosition at = npcs.positionOf(type);
            if (type.dimension() != Level.OVERWORLD || at == null) {
                continue;
            }
            ChunkPos chunk = new ChunkPos(at.blockPos().getX() >> 4, at.blockPos().getZ() >> 4);
            if (!level.getForceLoadedChunks().contains(chunk.pack()) && !held.contains(chunk)) {
                level.setChunkForced(chunk.x(), chunk.z(), true);
                held.add(chunk);
            }
        }

        SelfTest.later(260, () -> {
            Report report = new Report(source);
            for (NpcType type : NpcType.values()) {
                report.check(type.displayName() + " 주민이 제자리에 서 있음(" + type.worldName() + ")", npcs.isPresent(type));
            }
            held.forEach(chunk -> level.setChunkForced(chunk.x(), chunk.z(), false));
            report.finish("주민 자리(13초 뒤 확인)");
        });
    }
}
