package kr.servermod.dev;

import kr.servermod.coin.CoinManager;
import kr.servermod.dev.SelfTest.Bot;
import kr.servermod.dev.SelfTest.Report;
import kr.servermod.enchant.ArmorEffects;
import kr.servermod.enchant.EnchantManager;
import kr.servermod.enchant.EnchantWindow;
import kr.servermod.enchant.EnchantWindowPayload;
import kr.servermod.enchant.FishingEffects;
import kr.servermod.enchant.NoMending;
import kr.servermod.enchant.ToolCategory;
import kr.servermod.fishing.FishSpecies;
import kr.servermod.fishing.FishTable;
import kr.servermod.fishing.FishingDuel;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import kr.servermod.enchant.ModItems;
import kr.servermod.enchant.SpecialEnchant;
import kr.servermod.enchant.SpecialEnchants;
import kr.servermod.name.NameStyleManager;
import kr.servermod.name.TitleCatalog;
import kr.servermod.reinforce.ReinforceConfig;
import kr.servermod.reinforce.ReinforceManager;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.pig.Pig;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.entity.projectile.arrow.Arrow;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.EnchantmentMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.UUID;

import static kr.servermod.dev.SelfTest.count;

/**
 * /selftest enchant — 강화석 부여, 특별 인챈트 효과, 추가 강화(망치), 모루가 강화 레벨을 깎지 않는지(10-07 전체 기능 시험 때 붙임).
 *
 * <p>효과는 실제 경로를 탄다: 캐기는 {@code gameMode.destroyBlock}(Fabric 블록 파괴 이벤트), 피해는 {@code hurtServer}
 * (피해량 믹스인). 확률로만 터지는 풍작, 가만히 서 있어야 하는 도를 넘은 행운(접속 목록의 사람만 본다), 바닐라 양이 무작위인
 * 지식 광맥 경험치는 정확히 잴 수 없어 이름만 남긴다.
 */
final class EnchantTest {

    private EnchantTest() {
    }

    static int run(CommandSourceStack source, EnchantManager enchanting, ReinforceManager reinforce,
                   NameStyleManager styles, CoinManager coins) {

        Report report = new Report(source);
        ServerLevel level = source.getServer().overworld();
        SpecialEnchants enchants = enchanting.enchants();
        // 하늘 바로 밑 — 작물은 밝기 8 이상이어야 심기는데, 땅을 파낸 자리는 빛 계산이 다음 틱에야 따라와서
        // 지형 높이에 따라 농사기계가 안 심기는 일이 있었다(y 100). 이 높이 위로는 지형이 없다
        BlockPos base = new BlockPos(5100, 300, 5000);
        level.getChunk(base);
        clear(level, base, 12);

        // ---- 강화석 부여 ----
        Bot bot = bot(level, coins, base.above());
        bot.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.DIAMOND_PICKAXE));
        bot.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(ModItems.ENCHANT_STONE));
        bot.giveExperienceLevels(30);
        EnchantManager.EnchantResult result = enchanting.attempt(bot);
        ItemStack pick = bot.getMainHandItem();
        SpecialEnchant got = null;
        for (SpecialEnchant each : SpecialEnchant.values()) {
            if (enchants.level(pick, each) > 0) {
                got = each;
            }
        }
        report.check("강화석 부여 — 곡괭이 특별 인챈트(또는 수선) 하나, 강화석 1개·" + EnchantManager.LEVEL_COST + "레벨 씀 → "
                        + (got == null ? "없음" : got.displayName() + " " + enchants.level(pick, got)),
                result == EnchantManager.EnchantResult.SUCCESS && got != null
                        && (got.category() == kr.servermod.enchant.ToolCategory.PICKAXE || got == SpecialEnchant.MENDING)
                        && bot.getOffhandItem().isEmpty() && bot.experienceLevel == 30 - EnchantManager.LEVEL_COST);

        bot.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BREAD));
        bot.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(ModItems.ENCHANT_STONE));
        report.check("도구가 아니면 안 됨", enchanting.attempt(bot) == EnchantManager.EnchantResult.NOT_A_TOOL);
        bot.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.DIAMOND_SWORD));
        bot.giveExperienceLevels(-bot.experienceLevel);
        bot.giveExperienceLevels(5);
        report.check("레벨이 모자라면 안 됨(강화석 그대로)", enchanting.attempt(bot) == EnchantManager.EnchantResult.NOT_ENOUGH_LEVELS
                && count(bot, ModItems.ENCHANT_STONE) == 1);
        bot.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
        bot.giveExperienceLevels(30);
        report.check("강화석이 없으면 안 됨", enchanting.attempt(bot) == EnchantManager.EnchantResult.NO_STONE);

        // 마법부여대: 보조 손에 강화석 → 우리 창, 없으면 바닐라 창
        BlockPos table = base.offset(0, 1, 6);
        level.setBlockAndUpdate(table, Blocks.ENCHANTING_TABLE.defaultBlockState());
        bot.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(ModItems.ENCHANT_STONE));
        use(bot, level, table);
        boolean ours = bot.containerMenu.getClass().getName().contains("ChestGui");
        bot.closeContainer();
        bot.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
        use(bot, level, table);
        boolean vanilla = bot.containerMenu instanceof EnchantmentMenu;
        bot.closeContainer();
        report.check("마법부여대 — 보조 손에 강화석이면 강화석 창, 없으면 바닐라 창", ours && vanilla);

        // ---- 곡괭이: 연결 채굴·채광의 광기 ----
        BlockPos ore = base.offset(2, 1, 0);
        for (int i = 0; i < 5; i++) {
            level.setBlockAndUpdate(ore.offset(i, 0, 0), Blocks.IRON_ORE.defaultBlockState());
        }
        level.setBlockAndUpdate(ore.offset(7, 0, 0), Blocks.IRON_ORE.defaultBlockState());
        bot.setItemInHand(InteractionHand.MAIN_HAND, tool(Items.DIAMOND_PICKAXE, enchants, SpecialEnchant.VEIN_MINING, 1));
        bot.gameMode.destroyBlock(ore);
        boolean allGone = true;
        for (int i = 0; i < 5; i++) {
            allGone &= level.getBlockState(ore.offset(i, 0, 0)).isAir();
        }
        report.check("연결 채굴 — 붙은 철광석 5개가 한 번에, 떨어진 것은 그대로",
                allGone && level.getBlockState(ore.offset(7, 0, 0)).is(Blocks.IRON_ORE));

        bot.setItemInHand(InteractionHand.MAIN_HAND, tool(Items.DIAMOND_PICKAXE, enchants, SpecialEnchant.MINING_MADNESS, 3));
        bot.gameMode.destroyBlock(ore.offset(7, 0, 0));
        var haste = bot.getEffect(MobEffects.HASTE);
        report.check("채광의 광기 III — 광물을 캐면 성급함 II", haste != null && haste.getAmplifier() == 1);
        bot.removeAllEffects();

        // ---- 도끼: 체인소맨·맥가이버 ----
        BlockPos trunk = base.offset(-4, 1, 0);
        level.setBlockAndUpdate(trunk.below(), Blocks.DIRT.defaultBlockState());
        for (int y = 0; y < 5; y++) {
            level.setBlockAndUpdate(trunk.above(y), Blocks.OAK_LOG.defaultBlockState());
        }
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                for (int y = 4; y <= 5; y++) {
                    BlockPos leaf = trunk.offset(dx, y, dz);
                    if (level.getBlockState(leaf).isAir()) {
                        level.setBlockAndUpdate(leaf, Blocks.OAK_LEAVES.defaultBlockState());
                    }
                }
            }
        }
        bot.setItemInHand(InteractionHand.MAIN_HAND, tool(Items.DIAMOND_AXE, enchants, SpecialEnchant.CHAINSAW_MODE, 1));
        bot.gameMode.destroyBlock(trunk);
        boolean felled = true;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                for (int y = 0; y <= 5; y++) {
                    felled &= level.getBlockState(trunk.offset(dx, y, dz)).isAir();
                }
            }
        }
        report.check("체인소맨 — 밑동을 베면 통나무 5개·잎까지 한 번에", felled);

        ItemStack macgyver = tool(Items.DIAMOND_AXE, enchants, SpecialEnchant.MACGYVER_AXE, 1);
        ItemStack plainAxe = new ItemStack(Items.DIAMOND_AXE);
        BlockState stone = Blocks.STONE.defaultBlockState();
        bot.setItemInHand(InteractionHand.MAIN_HAND, macgyver);
        float fast = bot.getDestroySpeed(stone);
        bot.setItemInHand(InteractionHand.MAIN_HAND, plainAxe);
        float slow = bot.getDestroySpeed(stone);
        report.check("맥가이버 — 돌 캐는 속도(" + slow + " → " + fast + ")·돌이 조약돌을 떨굼",
                fast >= 6.0F && fast > slow && macgyver.isCorrectToolForDrops(stone) && !plainAxe.isCorrectToolForDrops(stone));

        float plainHit = damage(level, bot, plainAxe, zombie(level, base), 10F);
        float macHit = damage(level, bot, macgyver, zombie(level, base), 10F);
        float pigHit = damage(level, bot, macgyver, pig(level, base), 10F);
        report.check("맥가이버 — 몬스터에게 1.1배(" + plainHit + " → " + macHit + "), 몬스터 아니면 그대로(" + pigHit + ")",
                Math.abs(macHit / plainHit - 1.1F) < 0.01F && Math.abs(pigHit - 10F) < 0.01F);

        // 충격타 — 떨어지며 친 치명타면 둔화
        Bot falling = bot(level, coins, base.above(3));
        falling.setOnGround(false);
        falling.setDeltaMovement(0, -0.5, 0);
        Pig dazed = pig(level, base);
        damage(level, falling, tool(Items.DIAMOND_AXE, enchants, SpecialEnchant.CONCUSSION, 1), dazed, 4F);
        Pig calm = pig(level, base);
        Bot standing = bot(level, coins, base.above());
        standing.setOnGround(true);
        damage(level, standing, tool(Items.DIAMOND_AXE, enchants, SpecialEnchant.CONCUSSION, 1), calm, 4F);
        report.check("충격타 — 떨어지며 친 치명타는 둔화, 땅에서 친 건 아님",
                dazed.hasEffect(MobEffects.SLOWNESS) && !calm.hasEffect(MobEffects.SLOWNESS));

        // ---- 검: 광폭·선빵필승·피의 갈증 ----
        Bot fighter = bot(level, coins, base.above());
        ItemStack fury = tool(Items.DIAMOND_SWORD, enchants, SpecialEnchant.FURY, 3);
        Pig target = pig(level, base);
        float h1 = damage(level, fighter, fury, target, 5F);
        float h2 = damage(level, fighter, fury, target, 5F);
        float h3 = damage(level, fighter, fury, target, 5F);
        report.check("광폭 III — 칠수록 +0.5씩(" + h1 + " · " + h2 + " · " + h3 + ")",
                near(h1, 5F) && near(h2, 5.5F) && near(h3, 6F));

        Bot opener = bot(level, coins, base.above());
        ItemStack strike = tool(Items.DIAMOND_SWORD, enchants, SpecialEnchant.FIRST_STRIKE, 3);
        Pig first = pig(level, base);
        float s1 = damage(level, opener, strike, first, 5F);
        float s2 = damage(level, opener, strike, first, 5F);
        report.check("선빵필승 III — 오랜만의 첫 공격만 +3.5(" + s1 + " → " + s2 + ")", near(s1, 8.5F) && near(s2, 5F));

        Bot vampire = bot(level, coins, base.above());
        vampire.setHealth(10F);
        damage(level, vampire, tool(Items.DIAMOND_SWORD, enchants, SpecialEnchant.BLOODTHIRST, 3), pig(level, base), 8F);
        report.check("피의 갈증 III — 피해 8 → 체력 +1(10 → " + vampire.getHealth() + ")", near(vampire.getHealth(), 11F));

        // ---- 괭이: 농사기계 ----
        BlockPos farm = base.offset(0, 1, 3);
        level.setBlockAndUpdate(farm.below(), Blocks.FARMLAND.defaultBlockState());
        level.setBlockAndUpdate(farm, ((CropBlock) Blocks.WHEAT).getStateForAge(7));
        Bot farmer = bot(level, coins, base.above());
        farmer.setItemInHand(InteractionHand.MAIN_HAND, tool(Items.DIAMOND_HOE, enchants, SpecialEnchant.AUTO_FARMER, 1));
        farmer.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.WHEAT_SEEDS, 5));
        int light = level.getRawBrightness(farm, 0);
        farmer.gameMode.destroyBlock(farm);
        BlockState replanted = level.getBlockState(farm);
        report.check("농사기계 — 다 자란 밀을 캐면 보조 손 씨앗으로 다시 심음(밝기 " + light + ", 씨앗 5 → "
                        + farmer.getOffhandItem().getCount() + ")",
                replanted.is(Blocks.WHEAT) && ((CropBlock) Blocks.WHEAT).getAge(replanted) == 0
                        && farmer.getOffhandItem().getCount() == 4);
        farmer.gameMode.destroyBlock(farm);
        report.check("농사기계 — 방금 심은 새싹은 왼쪽 버튼을 누르고 있어도 안 깨짐", level.getBlockState(farm).is(Blocks.WHEAT));
        farmer.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.DIAMOND_HOE));
        farmer.gameMode.destroyBlock(farm);
        report.check("농사기계가 없는 괭이로는 새싹이 그대로 깨짐", level.getBlockState(farm).isAir());

        report.note("풍작(5% 확률)·도를 넘은 행운(접속한 사람이 3초 가만히)·지식 광맥(경험치 양이 무작위)은 정확히 잴 수 없어 건너뜀");

        // ---- 낚싯대 · 방어구 (1.7.0) ----
        rodAndArmor(report, level, enchanting, coins, base);

        // ---- 추가 강화 ----
        reinforce(report, level, reinforce, styles, coins, base);

        clear(level, base, 12);
        return report.finish("강화석·인챈트·추가 강화");
    }

    /**
     * 낚싯대 · 방어구 특별 인챈트(1.7.0, 11-25 사용자 "낚1 낚2 낚3 머2 몸1 다1 발2"). 낚시 판에 걸린 것(손맛 · 만선)은
     * {@code FishingTest} 가 진짜 판으로 본다 — 여기는 등록 · 붙는 곳 · 강화석 부여 · 수치 · 방어구 효과.
     */
    private static void rodAndArmor(Report report, ServerLevel level, EnchantManager enchanting, CoinManager coins, BlockPos base) {

        SpecialEnchants enchants = enchanting.enchants();

        int found = 0;
        for (SpecialEnchant each : SpecialEnchant.values()) {
            found += enchants.holder(each) != null ? 1 : 0;
        }
        report.check("특별 인챈트 " + found + "종 등록(도구 12 · 낚싯대 3 · 방어구 12 · 수선)",
                found == 28 && SpecialEnchant.values().length == 28);

        report.check("붙는 곳: 낚싯대 · 투구(거북 등딱지 포함) · 갑옷 · 바지 · 신발 — 겉날개 · 방패 · 겨울 옷(장식품)은 아님",
                ToolCategory.of(new ItemStack(Items.FISHING_ROD)) == ToolCategory.FISHING_ROD
                        && ToolCategory.of(new ItemStack(Items.TURTLE_HELMET)) == ToolCategory.HELMET
                        && ToolCategory.of(new ItemStack(Items.IRON_HELMET)) == ToolCategory.HELMET
                        && ToolCategory.of(new ItemStack(Items.NETHERITE_CHESTPLATE)) == ToolCategory.CHESTPLATE
                        && ToolCategory.of(new ItemStack(Items.LEATHER_LEGGINGS)) == ToolCategory.LEGGINGS
                        && ToolCategory.of(new ItemStack(Items.DIAMOND_BOOTS)) == ToolCategory.BOOTS
                        && ToolCategory.of(new ItemStack(Items.ELYTRA)) == null
                        && ToolCategory.of(new ItemStack(Items.SHIELD)) == null
                        && ToolCategory.of(new ItemStack(ModItems.SANTA_COAT)) == null
                        && ToolCategory.of(new ItemStack(ModItems.SANTA_BOOTS)) == null);

        report.check("종류마다 나오는 것: 낚싯대 손맛 · 대어 사냥꾼 · 만선 / 투구 맑은 정신 · 돌머리 · AI 어시스트 / 갑옷 불굴 · 더욱 단단하게 · 든든한 배"
                        + " / 바지 질주 · 재빠른 몸놀림 · 물살 / 신발 사뿐 · 신속한 접근 · 농사꾼의 감각",
                SpecialEnchant.forCategory(ToolCategory.FISHING_ROD).equals(
                        List.of(SpecialEnchant.FINE_TOUCH, SpecialEnchant.BIG_GAME, SpecialEnchant.FULL_HAUL))
                        && SpecialEnchant.forCategory(ToolCategory.HELMET).equals(
                        List.of(SpecialEnchant.CLEAR_MIND, SpecialEnchant.STONE_HEAD, SpecialEnchant.AI_ASSIST))
                        && SpecialEnchant.forCategory(ToolCategory.CHESTPLATE).equals(
                        List.of(SpecialEnchant.UNYIELDING, SpecialEnchant.STURDY, SpecialEnchant.HEARTY))
                        && SpecialEnchant.forCategory(ToolCategory.LEGGINGS).equals(
                        List.of(SpecialEnchant.DASH, SpecialEnchant.NIMBLE, SpecialEnchant.CURRENT))
                        && SpecialEnchant.forCategory(ToolCategory.BOOTS).equals(
                        List.of(SpecialEnchant.SOFT_STEP, SpecialEnchant.SWIFT_APPROACH, SpecialEnchant.FARMER_SENSE)));

        // 강화석 부여 — 낚싯대 · 갑옷에 여섯 번씩
        Bot smith = bot(level, coins, base.above());
        smith.giveExperienceLevels(200);
        boolean rodOk = true;
        boolean armorOk = true;
        StringBuilder seen = new StringBuilder();
        for (int i = 0; i < 6; i++) {
            smith.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.FISHING_ROD));
            smith.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(ModItems.ENCHANT_STONE));
            EnchantManager.EnchantResult rod = enchanting.attempt(smith);
            SpecialEnchant onRod = enchants.current(smith.getMainHandItem());
            rodOk &= rod == EnchantManager.EnchantResult.SUCCESS && onRod != null
                    && (onRod.category() == ToolCategory.FISHING_ROD || onRod == SpecialEnchant.MENDING);
            smith.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_CHESTPLATE));
            smith.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(ModItems.ENCHANT_STONE));
            EnchantManager.EnchantResult chest = enchanting.attempt(smith);
            SpecialEnchant onChest = enchants.current(smith.getMainHandItem());
            armorOk &= chest == EnchantManager.EnchantResult.SUCCESS && onChest != null
                    && (onChest.category() == ToolCategory.CHESTPLATE || onChest == SpecialEnchant.MENDING);
            seen.append(onRod == null ? "-" : onRod.displayName()).append("/").append(onChest == null ? "-" : onChest.displayName()).append(" ");
        }
        report.check("강화석 부여 — 낚싯대엔 낚싯대 것, 갑옷엔 갑옷 것(또는 수선)만: " + seen.toString().trim(), rodOk && armorOk);

        // 레벨이 하나뿐인 것은 가공된 강화석이 II · III 을 뽑아도 I
        smith.giveExperienceLevels(400);
        int single = 0;
        boolean singleOk = true;
        for (int i = 0; i < 30; i++) {
            smith.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_BOOTS));
            smith.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(ModItems.PROCESSED_ENCHANT_STONE));
            enchanting.attempt(smith);
            SpecialEnchant onBoots = enchants.current(smith.getMainHandItem());
            if (onBoots == SpecialEnchant.FARMER_SENSE) {
                single++;
                singleOk &= enchants.level(smith.getMainHandItem(), onBoots) == 1;
            }
        }
        report.check("레벨 하나뿐인 것(AI 어시스트 · 물살 · 농사꾼의 감각)은 늘 I — 가공 강화석으로 신발 30번, 농사꾼의 감각 " + single + "번 모두 I",
                single > 0 && singleOk && SpecialEnchant.AI_ASSIST.maxLevel() == 1 && SpecialEnchant.CURRENT.maxLevel() == 1
                        && SpecialEnchant.FARMER_SENSE.maxLevel() == 1 && SpecialEnchant.STONE_HEAD.maxLevel() == 3);

        // 입은 갑옷도 창의 가방 줄에 나온다(가방 칸 38 = 갑옷 자리)
        Bot wearer = bot(level, coins, base.above());
        wearer.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
        wearer.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BREAD));
        int window = EnchantWindow.begin(wearer);
        EnchantWindowPayload shown = EnchantWindow.payload(wearer, window, false, EnchantWindowPayload.NO_RESULT);
        EnchantWindow.forget(wearer);
        report.check("입고 있는 갑옷도 특별 마법 부여 창에서 고를 수 있음(가방 줄 " + shown.tools() + " · 고른 칸 " + shown.slot() + ")",
                shown.tools().size() == 1 && wearer.getInventory().getItem(shown.slot()).is(Items.IRON_CHESTPLATE)
                        && shown.category() == ToolCategory.CHESTPLATE.ordinal());

        // ---- 낚싯대 수치(판 쪽은 FishingTest) ----
        ItemStack plainRod = new ItemStack(Items.FISHING_ROD);
        report.check("손맛 판정 구역 배수 I · II · III = 1.15 · 1.3 · 1.45(없으면 1)",
                FishingEffects.touchScale(plainRod) == 1.0f
                        && near(FishingEffects.touchScale(tool(Items.FISHING_ROD, enchants, SpecialEnchant.FINE_TOUCH, 1)), 1.15)
                        && near(FishingEffects.touchScale(tool(Items.FISHING_ROD, enchants, SpecialEnchant.FINE_TOUCH, 2)), 1.30)
                        && near(FishingEffects.touchScale(tool(Items.FISHING_ROD, enchants, SpecialEnchant.FINE_TOUCH, 3)), 1.45));
        StringBuilder windows = new StringBuilder();
        boolean wider = true;
        for (FishSpecies.Tier tier : FishSpecies.Tier.values()) {
            FishingDuel duel = FishingDuel.forTier(tier, 1L);
            FishingDuel best = duel.widened(1.45f);
            wider &= best.good() > best.perfect() && near(best.perfect() / duel.perfect(), 1.45) && near(best.good() / duel.good(), 1.45)
                    && best.speed() == duel.speed() && best.required() == duel.required();
            windows.append(String.format("%d→%d ", Math.round(duel.perfectWindowMs()), Math.round(best.perfectWindowMs())));
        }
        long commonBest = Math.round(FishingDuel.forTier(FishSpecies.Tier.COMMON, 1L).widened(1.45f).perfectWindowMs());
        long legendBest = Math.round(FishingDuel.forTier(FishSpecies.Tier.LEGEND, 1L).widened(1.45f).perfectWindowMs());
        report.check("손맛 III 정확 창(ms, 흔함 ~ 전설): " + windows.toString().trim() + " — 좋음도 같이 넓어지고 빠르기 · 연속 수는 그대로",
                wider && Math.abs(commonBest - 189) <= 1 && Math.abs(legendBest - 70) <= 1
                        && FishingDuel.forTier(FishSpecies.Tier.COMMON, 1L).widened(1.0f).equals(FishingDuel.forTier(FishSpecies.Tier.COMMON, 1L)));

        report.check("대어 사냥꾼 대어 확률 배수 I · II · III = 1.2 · 1.35 · 1.5 · 만선 확률 6 · 8 · 10%(없으면 1 · 0)",
                FishingEffects.bigScale(plainRod) == 1.0 && FishingEffects.haulChance(plainRod) == 0.0
                        && near(FishingEffects.bigScale(tool(Items.FISHING_ROD, enchants, SpecialEnchant.BIG_GAME, 1)), 1.2)
                        && near(FishingEffects.bigScale(tool(Items.FISHING_ROD, enchants, SpecialEnchant.BIG_GAME, 2)), 1.35)
                        && near(FishingEffects.bigScale(tool(Items.FISHING_ROD, enchants, SpecialEnchant.BIG_GAME, 3)), 1.5)
                        && near(FishingEffects.haulChance(tool(Items.FISHING_ROD, enchants, SpecialEnchant.FULL_HAUL, 1)), 0.06)
                        && near(FishingEffects.haulChance(tool(Items.FISHING_ROD, enchants, SpecialEnchant.FULL_HAUL, 3)), 0.10));
        FishTable.Water sea = new FishTable.Water(true, false);
        int plainBig = 0;
        int hunterBig = 0;
        RandomSource dice = RandomSource.create(20261125L);
        for (int i = 0; i < 40_000; i++) {
            plainBig += FishTable.roll(sea, 0, false, 1.0, dice).tier.big() ? 1 : 0;
            hunterBig += FishTable.roll(sea, 0, false, 1.5, dice).tier.big() ? 1 : 0;
        }
        double ratio = plainBig == 0 ? 0 : (double) hunterBig / plainBig;
        report.check(String.format("대어 사냥꾼 III — 4만 번 굴려 대어 %d → %d(%.2f배)", plainBig, hunterBig, ratio),
                ratio > 1.3 && ratio < 1.7);

        // ---- 방어구 ----
        Bot mind = bot(level, coins, base.above());
        mind.setItemSlot(EquipmentSlot.HEAD, tool(Items.IRON_HELMET, enchants, SpecialEnchant.CLEAR_MIND, 3));
        mind.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 200));
        mind.addEffect(new MobEffectInstance(MobEffects.NAUSEA, 200));
        mind.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 260));
        mind.addEffect(new MobEffectInstance(MobEffects.SPEED, 200));
        boolean halved = duration(mind, MobEffects.BLINDNESS) == 100 && duration(mind, MobEffects.NAUSEA) == 100
                && duration(mind, MobEffects.DARKNESS) == 130 && duration(mind, MobEffects.SPEED) == 200;
        mind.removeAllEffects();
        mind.setItemSlot(EquipmentSlot.HEAD, tool(Items.IRON_HELMET, enchants, SpecialEnchant.CLEAR_MIND, 1));
        mind.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 200));
        boolean levelOne = duration(mind, MobEffects.BLINDNESS) == 150;
        mind.removeAllEffects();
        mind.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
        mind.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 200));
        boolean plain = duration(mind, MobEffects.BLINDNESS) == 200;
        mind.removeAllEffects();
        report.check("맑은 정신 III — 실명 · 멀미 200 → 100틱, 어둠 260 → 130, 신속은 그대로 / I 은 150 · 없으면 200",
                halved && levelOne && plain);

        Bot tough = bot(level, coins, base.above());
        tough.setItemSlot(EquipmentSlot.CHEST, tool(Items.IRON_CHESTPLATE, enchants, SpecialEnchant.UNYIELDING, 2));
        ArmorEffects.resetUnyieldingForTest(tough);
        tough.setHealth(tough.getMaxHealth());
        boolean calm = !ArmorEffects.unyielding(tough);
        tough.setHealth(5.0f);
        ServerLivingEntityEvents.AFTER_DAMAGE.invoker().afterDamage(tough, tough.damageSources().generic(), 3.0f, 3.0f, false);
        MobEffectInstance resistance = tough.getEffect(MobEffects.RESISTANCE);
        boolean rose = resistance != null && resistance.getDuration() == 80 && resistance.getAmplifier() == 0;
        tough.removeAllEffects();
        boolean waits = !ArmorEffects.unyielding(tough);
        ArmorEffects.resetUnyieldingForTest(tough);
        boolean again = ArmorEffects.unyielding(tough);
        tough.removeAllEffects();
        tough.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
        ArmorEffects.resetUnyieldingForTest(tough);
        boolean none = !ArmorEffects.unyielding(tough);
        report.check("불굴 II — 체력이 넉넉하면 안 걸림 · 30% 아래로 맞으면 저항 I 4초(80틱) · 1분 안엔 다시 안 걸림 · 인챈트 없으면 없음",
                calm && rose && waits && again && none);
        report.check("불굴 시간 I · II · III = 3 · 4 · 5초", ArmorEffects.unyieldingTicks(1) == 60 && ArmorEffects.unyieldingTicks(2) == 80
                && ArmorEffects.unyieldingTicks(3) == 100 && ArmorEffects.unyieldingTicks(0) == 0);

        Bot runner = bot(level, coins, base.above());
        runner.setItemSlot(EquipmentSlot.LEGS, tool(Items.IRON_LEGGINGS, enchants, SpecialEnchant.DASH, 3));
        runner.setSprinting(true);
        ArmorEffects.dash(runner);
        AttributeModifier sprint = runner.getAttribute(Attributes.MOVEMENT_SPEED).getModifier(ArmorEffects.DASH_ID);
        boolean fast = sprint != null && near(sprint.amount(), 0.10) && sprint.operation() == AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL;
        runner.setSprinting(false);
        ArmorEffects.dash(runner);
        boolean walk = runner.getAttribute(Attributes.MOVEMENT_SPEED).getModifier(ArmorEffects.DASH_ID) == null;
        runner.setItemSlot(EquipmentSlot.LEGS, tool(Items.IRON_LEGGINGS, enchants, SpecialEnchant.DASH, 1));
        runner.setSprinting(true);
        ArmorEffects.dash(runner);
        AttributeModifier slow = runner.getAttribute(Attributes.MOVEMENT_SPEED).getModifier(ArmorEffects.DASH_ID);
        boolean levelOneDash = slow != null && near(slow.amount(), 0.04);
        runner.setItemSlot(EquipmentSlot.LEGS, ItemStack.EMPTY);
        ArmorEffects.dash(runner);
        boolean off = runner.getAttribute(Attributes.MOVEMENT_SPEED).getModifier(ArmorEffects.DASH_ID) == null;
        report.check("질주 — 달릴 때만 이동 속도 +10%(III) · +4%(I), 걸으면 · 바지를 벗으면 바로 빠짐", fast && walk && levelOneDash && off);

        Bot sneaker = bot(level, coins, base.above());
        Zombie watcher = zombie(level, base);
        Pig animal = pig(level, base);
        sneaker.setShiftKeyDown(true);
        double plainSneak = sneaker.getVisibilityPercent(watcher);
        sneaker.setItemSlot(EquipmentSlot.FEET, tool(Items.IRON_BOOTS, enchants, SpecialEnchant.SOFT_STEP, 3));
        double softSneak = sneaker.getVisibilityPercent(watcher);
        double pigSees = sneaker.getVisibilityPercent(animal);
        sneaker.setShiftKeyDown(false);
        double standing = sneaker.getVisibilityPercent(watcher);
        sneaker.setItemSlot(EquipmentSlot.FEET, ItemStack.EMPTY);
        double standingPlain = sneaker.getVisibilityPercent(watcher);
        report.check(String.format("사뿐 III — 웅크리면 좀비가 알아채는 거리 %.2f → %.2f(절반) · 돼지는 그대로 · 서 있으면 그대로",
                        plainSneak, softSneak),
                near(softSneak, plainSneak * 0.5) && near(pigSees, plainSneak) && near(standing, standingPlain));

        armorSecond(report, level, enchants, coins, base);

    }

    /** 방어구 2차 일곱(11-25 사용자가 직접 정함). */
    private static void armorSecond(Report report, ServerLevel level, SpecialEnchants enchants, CoinManager coins, BlockPos base) {

        // ---- 돌머리: 진짜 공격(뛰어서 때린 치명타)으로 — 투구만 다른 좀비 둘 ----
        Bot fighter = bot(level, coins, base.above());
        fighter.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
        Zombie plainHead = zombie(level, base);
        plainHead.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
        Zombie stoneHead = zombie(level, base);
        stoneHead.setItemSlot(EquipmentSlot.HEAD, tool(Items.IRON_HELMET, enchants, SpecialEnchant.STONE_HEAD, 3));
        float critPlain = attackLoss(fighter, plainHead, true);
        float critStone = attackLoss(fighter, stoneHead, true);
        float flatStone = attackLoss(fighter, stoneHead, false);
        float flatPlain = attackLoss(fighter, plainHead, false);
        report.check(String.format("돌머리 III — 뛰어서 때린 치명타 %.2f → %.2f(85%%) · 땅에서 때리면 %.2f · %.2f 그대로",
                        critPlain, critStone, flatPlain, flatStone),
                critPlain > flatPlain && near(critStone, critPlain * 0.85f) && near(flatStone, flatPlain));

        Arrow arrow = EntityTypes.ARROW.create(level, EntitySpawnReason.COMMAND);
        arrow.setOwner(fighter);
        arrow.setCritArrow(true);
        float critArrow = ArmorEffects.stoneHead(stoneHead, fighter.damageSources().arrow(arrow, fighter), 10.0f);
        arrow.setCritArrow(false);
        float flatArrow = ArmorEffects.stoneHead(stoneHead, fighter.damageSources().arrow(arrow, fighter), 10.0f);
        float plainArrow = ArmorEffects.stoneHead(plainHead, fighter.damageSources().arrow(arrow, fighter), 10.0f);
        report.check("돌머리 III — 꽉 당긴 화살 10 → 8.5 · 덜 당긴 화살 · 돌머리 없음은 10, I · II 는 95 · 90%",
                near(critArrow, 8.5f) && near(flatArrow, 10.0f) && near(plainArrow, 10.0f)
                        && ArmorEffects.stoneHeadScale(1) == 0.95 && ArmorEffects.stoneHeadScale(2) == 0.90);

        // ---- AI 어시스트 ----
        Bot scout = bot(level, coins, base.above());
        scout.setYRot(0); // 남쪽(+Z)을 본다 — 동쪽(+X)이 왼쪽
        scout.setItemSlot(EquipmentSlot.HEAD, tool(Items.IRON_HELMET, enchants, SpecialEnchant.AI_ASSIST, 1));
        ArmorEffects.resetWatchForTest(scout);
        EnderMan stalker = EntityTypes.ENDERMAN.create(level, EntitySpawnReason.COMMAND);
        stalker.setPos(scout.getX() + 5, scout.getY(), scout.getZ() - 5);
        level.addFreshEntity(stalker);
        Zombie weak = EntityTypes.ZOMBIE.create(level, EntitySpawnReason.COMMAND);
        weak.setPos(scout.getX() - 3, scout.getY(), scout.getZ() + 3);
        level.addFreshEntity(weak);
        weak.setTarget(scout);
        String quiet = ArmorEffects.watch(scout);
        stalker.setTarget(scout);
        String alert = ArmorEffects.watch(scout);
        String again = ArmorEffects.watch(scout);
        scout.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
        ArmorEffects.resetWatchForTest(scout);
        String bare = ArmorEffects.watch(scout);
        stalker.discard();
        weak.discard();
        report.check("AI 어시스트 — 좀비(체력 20)가 노리면 조용, 엔더맨(40)이 노리면 「" + alert + "」 · 같은 엔더맨은 다시 안 알림 · 투구를 바꾸면 없음",
                quiet == null && alert != null && alert.contains("↙ 왼쪽 뒤") && alert.contains("7칸") && again == null && bare == null);
        report.check("AI 어시스트 방향 — 앞 · 오른쪽 · 뒤 · 왼쪽 앞, 높이 5칸 위",
                ArmorEffects.direction(scout, scout.getX(), scout.getY(), scout.getZ() + 6).equals("↑ 앞")
                        && ArmorEffects.direction(scout, scout.getX() - 6, scout.getY(), scout.getZ()).equals("→ 오른쪽")
                        && ArmorEffects.direction(scout, scout.getX(), scout.getY(), scout.getZ() - 6).equals("↓ 뒤")
                        && ArmorEffects.direction(scout, scout.getX() + 4, scout.getY(), scout.getZ() + 4).equals("↖ 왼쪽 앞")
                        && ArmorEffects.direction(scout, scout.getX(), scout.getY() + 5, scout.getZ() + 6).equals("↑ 앞 · 위"));

        // ---- 더욱 단단하게 · 신속한 접근 ----
        Bot tank = bot(level, coins, base.above());
        var health = tank.getAttribute(Attributes.MAX_HEALTH);
        var speed = tank.getAttribute(Attributes.MOVEMENT_SPEED);
        tank.setItemSlot(EquipmentSlot.CHEST, tool(Items.IRON_CHESTPLATE, enchants, SpecialEnchant.STURDY, 3));
        ArmorEffects.attributes(tank);
        double hp3 = tank.getMaxHealth();
        boolean saved = health.getPermanentModifiers().stream().anyMatch(each -> each.id().equals(ArmorEffects.STURDY_HEALTH_ID));
        double slow3 = speed.getValue();
        tank.setItemSlot(EquipmentSlot.CHEST, tool(Items.IRON_CHESTPLATE, enchants, SpecialEnchant.STURDY, 1));
        ArmorEffects.attributes(tank);
        double hp1 = tank.getMaxHealth();
        tank.setHealth(24.0f);
        tank.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
        ArmorEffects.attributes(tank);
        refreshAttributes(tank); // 바닐라는 틱마다 — 최대 체력이 줄면 체력도 깎는다(가짜 플레이어는 틱이 없다)
        boolean back = tank.getMaxHealth() == 20.0f && tank.getHealth() == 20.0f && near(speed.getValue(), 0.1);
        report.check(String.format("더욱 단단하게 — 최대 체력 III %.0f(+8칸) · I %.0f(+2칸), 저장되는 덧셈 · 걷는 속도 III %.2f m/s(-0.3) · 벗으면 20으로",
                        hp3, hp1, slow3 / 0.1 * ArmorEffects.WALK_METERS_PER_SECOND),
                hp3 == 36.0 && hp1 == 24.0 && saved && near(slow3, 0.1 - 0.3 * 0.1 / ArmorEffects.WALK_METERS_PER_SECOND) && back);

        tank.setItemSlot(EquipmentSlot.FEET, tool(Items.IRON_BOOTS, enchants, SpecialEnchant.SWIFT_APPROACH, 3));
        ArmorEffects.attributes(tank);
        double swift3 = speed.getValue();
        tank.setItemSlot(EquipmentSlot.FEET, tool(Items.IRON_BOOTS, enchants, SpecialEnchant.SWIFT_APPROACH, 1));
        ArmorEffects.attributes(tank);
        double swift1 = speed.getValue();
        tank.setItemSlot(EquipmentSlot.FEET, ItemStack.EMPTY);
        ArmorEffects.attributes(tank);
        report.check(String.format("신속한 접근 — 걷는 속도 III %.2f m/s(+1.0) · I %.2f m/s(+0.3) · 벗으면 4.32",
                        swift3 / 0.1 * ArmorEffects.WALK_METERS_PER_SECOND, swift1 / 0.1 * ArmorEffects.WALK_METERS_PER_SECOND),
                near(swift3 / 0.1 * ArmorEffects.WALK_METERS_PER_SECOND, 5.317) && near(swift1 / 0.1 * ArmorEffects.WALK_METERS_PER_SECOND, 4.617)
                        && near(speed.getValue(), 0.1) && speed.getModifier(ArmorEffects.SWIFT_ID) == null);

        // ---- 재빠른 몸놀림: 사다리에 선 갑옷 거치대로 바닐라 움직임 함수를 그대로 부른다 ----
        BlockPos rung = base.offset(4, 1, -4);
        level.setBlockAndUpdate(rung.south(), Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(rung, Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.NORTH));
        ArmorStand climber = EntityTypes.ARMOR_STAND.create(level, EntitySpawnReason.COMMAND);
        climber.setPos(rung.getX() + 0.5, rung.getY(), rung.getZ() + 0.5);
        climber.setJumping(true);
        double plainUp = climb(climber, true);
        double plainDown = climb(climber, false);
        climber.setItemSlot(EquipmentSlot.LEGS, tool(Items.IRON_LEGGINGS, enchants, SpecialEnchant.NIMBLE, 3));
        double fastUp = climb(climber, true);
        double fastDown = climb(climber, false);
        double gravity = climber.getGravity();
        double upRatio = (fastUp - gravity) / (plainUp - gravity);
        climber.setPos(rung.getX() + 3.5, rung.getY(), rung.getZ() + 0.5);
        double offLadder = ArmorEffects.climbUp(climber, 0.2);
        level.setBlockAndUpdate(rung, Blocks.AIR.defaultBlockState());
        level.setBlockAndUpdate(rung.south(), Blocks.AIR.defaultBlockState());
        report.check(String.format("재빠른 몸놀림 III — 사다리 오르기 %.3f → %.3f(중력 빼고 %.2f배) · 내려가기 %.3f → %.3f · 사다리 밖은 그대로",
                        plainUp, fastUp, upRatio, plainDown, fastDown),
                near(plainUp, 0.2) && near(upRatio, 1.25) && near(plainDown, -0.15) && near(fastDown, -0.1875) && near(offLadder, 0.2)
                        && ArmorEffects.nimbleScale(1) == 1.10 && ArmorEffects.nimbleScale(2) == 1.15);

        // ---- 든든한 배(11-25 밤 사용자가 갑옷 셋째 칸으로 고름) — 바닐라 길목으로 배고픔을 넣고 쌓인 소모량을 본다 ----
        Bot eater = bot(level, coins, base.above());
        eater.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        float plainHunger = exhaustion(eater, 1.0f);
        eater.setItemSlot(EquipmentSlot.CHEST, tool(Items.IRON_CHESTPLATE, enchants, SpecialEnchant.HEARTY, 3));
        float hearty3 = exhaustion(eater, 1.0f);
        eater.setItemSlot(EquipmentSlot.CHEST, tool(Items.IRON_CHESTPLATE, enchants, SpecialEnchant.HEARTY, 1));
        float hearty1 = exhaustion(eater, 1.0f);
        eater.setItemSlot(EquipmentSlot.LEGS, tool(Items.IRON_LEGGINGS, enchants, SpecialEnchant.HEARTY, 3));
        eater.setItemSlot(EquipmentSlot.CHEST, ItemStack.EMPTY);
        float wrongSlot = exhaustion(eater, 1.0f);
        report.check(String.format("든든한 배 — 배고픔 1.0 이 III %.2f · I %.2f(맨 갑옷 %.2f) · 갑옷 칸이 아니면 그대로 %.2f · II 0.85",
                        hearty3, hearty1, plainHunger, wrongSlot),
                near(plainHunger, 1.0) && near(hearty3, 0.8) && near(hearty1, 0.9) && near(wrongSlot, 1.0)
                        && ArmorEffects.heartyScale(2) == 0.85);

        // ---- 물살 ----
        Bot diver = bot(level, coins, base.above());
        diver.setItemSlot(EquipmentSlot.LEGS, tool(Items.IRON_LEGGINGS, enchants, SpecialEnchant.CURRENT, 1));
        boolean dry = !ArmorEffects.current(diver);
        submerged(diver, true);
        boolean wet = ArmorEffects.current(diver);
        MobEffectInstance grace = diver.getEffect(MobEffects.DOLPHINS_GRACE);
        diver.removeAllEffects();
        diver.setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.IRON_LEGGINGS));
        boolean plainDiver = !ArmorEffects.current(diver);
        submerged(diver, false);
        report.check("물살 — 머리까지 잠기면 돌고래의 가호 I(2초씩 채움) · 물 밖 · 인챈트 없음은 없음",
                dry && wet && grace != null && grace.getAmplifier() == 0 && grace.getDuration() == 40 && plainDiver);

        // ---- 농사꾼의 감각: 진짜 밭에 떨어뜨려 본다 ----
        BlockPos soilPos = base.offset(-4, 1, 4);
        BlockState soil = Blocks.FARMLAND.defaultBlockState();
        Bot farmer = bot(level, coins, soilPos.above());
        farmer.setItemSlot(EquipmentSlot.FEET, tool(Items.IRON_BOOTS, enchants, SpecialEnchant.FARMER_SENSE, 1));
        level.setBlockAndUpdate(soilPos, soil);
        Blocks.FARMLAND.fallOn(level, soil, soilPos, farmer, 3.0);
        boolean kept = level.getBlockState(soilPos).is(Blocks.FARMLAND);
        farmer.setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.IRON_BOOTS));
        Blocks.FARMLAND.fallOn(level, soil, soilPos, farmer, 3.0);
        boolean trampled = level.getBlockState(soilPos).is(Blocks.DIRT);
        level.setBlockAndUpdate(soilPos, Blocks.STONE.defaultBlockState());
        report.check("농사꾼의 감각 — 3칸 위에서 밭에 떨어져도 밭 그대로 · 그냥 신발은 흙으로", kept && trampled);
    }

    /** 공격 쿨타임을 다 채우고(땅/공중) 한 대 — 깎인 체력. 가짜 플레이어는 틱이 없어 든 칼의 공격력이 안 붙으므로 맨손 값이지만 비율은 같다. */
    private static float attackLoss(Bot attacker, LivingEntity target, boolean jumping) {
        try {
            java.lang.reflect.Field ticker = LivingEntity.class.getDeclaredField("attackStrengthTicker");
            ticker.setAccessible(true);
            ticker.setInt(attacker, 100);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
        attacker.setSprinting(false);
        attacker.setOnGround(!jumping);
        attacker.fallDistance = jumping ? 1.0 : 0.0;
        attacker.setDeltaMovement(0, jumping ? -0.2 : 0, 0);
        target.invulnerableTime = 0;
        target.setHealth(target.getMaxHealth());
        float before = target.getHealth();
        attacker.attack(target);
        attacker.setOnGround(true);
        attacker.fallDistance = 0;
        return before - target.getHealth();
    }

    /** 바닐라가 틱마다 부르는 속성 정리(최대 체력이 줄면 체력을 깎는 곳). */
    private static void refreshAttributes(LivingEntity entity) {
        try {
            java.lang.reflect.Method refresh = LivingEntity.class.getDeclaredMethod("refreshDirtyAttributes");
            refresh.setAccessible(true);
            refresh.invoke(entity);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /** 바닐라 사다리 함수 — 오를 때(뛰는 중) 세로 속도, 내려갈 때 막는 속도. */
    private static double climb(ArmorStand stand, boolean up) {
        try {
            if (up) {
                java.lang.reflect.Method move = LivingEntity.class.getDeclaredMethod("handleRelativeFrictionAndCalculateMovement", Vec3.class, float.class);
                move.setAccessible(true);
                stand.setDeltaMovement(Vec3.ZERO);
                return ((Vec3) move.invoke(stand, Vec3.ZERO, 0.6f)).y;
            }
            java.lang.reflect.Method onClimbable = LivingEntity.class.getDeclaredMethod("handleOnClimbable", Vec3.class);
            onClimbable.setAccessible(true);
            return ((Vec3) onClimbable.invoke(stand, new Vec3(0, -1, 0))).y;
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /** 물속에 있는 것처럼(바닐라는 틱마다 이 둘을 정한다 — 가짜 플레이어는 틱이 없다). */
    private static void submerged(Bot bot, boolean wet) {
        try {
            for (String name : List.of("wasTouchingWater", "wasEyeInWater")) {
                java.lang.reflect.Field field = net.minecraft.world.entity.Entity.class.getDeclaredField(name);
                field.setAccessible(true);
                field.setBoolean(bot, wet);
            }
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static boolean near(double a, double b) {
        return Math.abs(a - b) < 1e-4;
    }

    private static int duration(LivingEntity entity, Holder<net.minecraft.world.effect.MobEffect> effect) {
        MobEffectInstance instance = entity.getEffect(effect);
        return instance == null ? -1 : instance.getDuration();
    }

    private static void reinforce(Report report, ServerLevel level, ReinforceManager reinforce, NameStyleManager styles,
                                  CoinManager coins, BlockPos base) {

        Holder<Enchantment> efficiency = enchantment(level, Enchantments.EFFICIENCY);
        Holder<Enchantment> protection = enchantment(level, Enchantments.PROTECTION);
        Holder<Enchantment> fortune = enchantment(level, Enchantments.FORTUNE);
        ReinforceConfig config = reinforce.config();
        int max = config.maxLevel("minecraft:efficiency");

        Bot smith = bot(level, coins, base.above());
        ItemStack pick = new ItemStack(Items.DIAMOND_PICKAXE);
        pick.enchant(efficiency, 5);
        pick.enchant(fortune, 3);
        smith.setItemInHand(InteractionHand.MAIN_HAND, pick);
        for (int i = 0; i < 4; i++) {
            smith.getInventory().add(new ItemStack(ModItems.REINFORCE_HAMMER, 64));
        }
        smith.giveExperienceLevels(100_000);

        List<ReinforceManager.Entry> entries = reinforce.entries(pick);
        report.check("허용 목록에 없는 행운은 강화 목록에 없음, 효율은 있음(최대 " + max + ")",
                entries.stream().noneMatch(e -> e.enchantment().is(Enchantments.FORTUNE))
                        && entries.stream().anyMatch(e -> e.enchantment().is(Enchantments.EFFICIENCY)));

        boolean costsRight = true;
        int successes = 0;
        int failures = 0;
        int tries = 0;
        while (EnchantmentHelper.getItemEnchantmentLevel(efficiency, smith.getMainHandItem()) < max && tries < 400) {
            int levelBefore = EnchantmentHelper.getItemEnchantmentLevel(efficiency, smith.getMainHandItem());
            ReinforceConfig.Step step = config.step(levelBefore - 5);
            int hammers = reinforce.countHammers(smith);
            int xp = smith.experienceLevel;
            ReinforceManager.Outcome outcome = reinforce.attempt(smith, efficiency, levelBefore);
            int levelAfter = EnchantmentHelper.getItemEnchantmentLevel(efficiency, smith.getMainHandItem());
            costsRight &= reinforce.countHammers(smith) == hammers - step.hammers() && smith.experienceLevel == xp - step.levels();
            if (outcome == ReinforceManager.Outcome.SUCCESS) {
                successes++;
                costsRight &= levelAfter == levelBefore + 1;
            } else {
                failures++;
                costsRight &= outcome == ReinforceManager.Outcome.FAILURE && levelAfter == levelBefore;
            }
            tries++;
        }
        int reached = EnchantmentHelper.getItemEnchantmentLevel(efficiency, smith.getMainHandItem());
        report.check("효율 V → " + reached + " (성공 " + successes + " · 실패 " + failures + ") — 매번 망치·레벨을 정확히 쓰고,"
                + " 실패하면 레벨 그대로", reached == max && costsRight);
        report.check("끝까지 올리면 [대장장이]", styles.owners(TitleCatalog.BLACKSMITH).contains(smith.getUUID()));
        report.check("최대면 더 못 올림", reinforce.attempt(smith, efficiency, max) == ReinforceManager.Outcome.CHANGED);
        styles.revoke(smith.getUUID(), TitleCatalog.BLACKSMITH);

        Bot poor = bot(level, coins, base.above());
        ItemStack fresh = new ItemStack(Items.DIAMOND_PICKAXE);
        fresh.enchant(efficiency, 5);
        poor.setItemInHand(InteractionHand.MAIN_HAND, fresh);
        poor.giveExperienceLevels(100);
        report.check("망치가 없으면 안 됨(레벨 그대로)", reinforce.attempt(poor, efficiency, 5) == ReinforceManager.Outcome.NO_HAMMERS
                && poor.experienceLevel == 100);
        poor.getInventory().add(new ItemStack(ModItems.REINFORCE_HAMMER, 5));
        poor.giveExperienceLevels(-100);
        report.check("레벨이 모자라면 안 됨(망치 그대로)", reinforce.attempt(poor, efficiency, 5) == ReinforceManager.Outcome.NO_LEVELS
                && reinforce.countHammers(poor) == 5);
        ItemStack low = new ItemStack(Items.DIAMOND_PICKAXE);
        low.enchant(efficiency, 4);
        poor.setItemInHand(InteractionHand.MAIN_HAND, low);
        poor.giveExperienceLevels(100);
        report.check("바닐라 최대(V) 전이면 망치를 안 씀", reinforce.attempt(poor, efficiency, 4) == ReinforceManager.Outcome.CHANGED
                && reinforce.countHammers(poor) == 5);
        report.check("보호 최대는 V(코드 기본값 — 옛 설정 파일의 VI 가 남아 있지 않음)", config.maxLevel("minecraft:protection") == 5);

        // 모루: 보조 손에 망치면 강화 창, 없으면 바닐라
        BlockPos anvil = base.offset(2, 1, 6);
        level.setBlockAndUpdate(anvil, Blocks.ANVIL.defaultBlockState());
        poor.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(ModItems.REINFORCE_HAMMER));
        use(poor, level, anvil);
        boolean ours = poor.containerMenu.getClass().getName().contains("ChestGui");
        poor.closeContainer();
        poor.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
        use(poor, level, anvil);
        boolean vanilla = poor.containerMenu instanceof AnvilMenu;
        poor.closeContainer();
        report.check("모루 — 보조 손에 망치면 강화 창, 없으면 바닐라 모루", ours && vanilla);

        // 모루가 추가 강화 레벨을 깎지 않는다(효율 VII 곡괭이 + 효율 V 책)
        ItemStack strong = new ItemStack(Items.DIAMOND_PICKAXE);
        strong.enchant(efficiency, 7);
        ItemStack book = new ItemStack(Items.ENCHANTED_BOOK);
        EnchantmentHelper.updateEnchantments(book, mutable -> mutable.set(efficiency, 5));
        AnvilMenu menu = new AnvilMenu(1, poor.getInventory(), ContainerLevelAccess.create(level, anvil));
        menu.getSlot(AnvilMenu.INPUT_SLOT).set(strong);
        menu.getSlot(AnvilMenu.ADDITIONAL_SLOT).set(book);
        menu.createResult();
        ItemStack combined = menu.getSlot(AnvilMenu.RESULT_SLOT).getItem();
        int kept = EnchantmentHelper.getItemEnchantmentLevel(efficiency, combined);
        report.check("모루에서 효율 VII 곡괭이 + 효율 V 책 → VII 그대로(바닐라는 V 로 깎음, 지금 " + kept + ")",
                !combined.isEmpty() && kept == 7);

        // 강화한 도구를 오른쪽 칸에 놓아도 깎이지 않는다(11-11 제보) — 올려 주지는 않는다(VI + VI 는 VI)
        ItemStack plain = new ItemStack(Items.DIAMOND_PICKAXE);
        plain.enchant(efficiency, 3);
        int moved = anvilLevel(menu, plain, strong.copy(), efficiency);
        report.check("모루에서 효율 III 곡괭이 + 효율 VII 곡괭이(오른쪽) → VII(지금 " + moved + ")", moved == 7);
        ItemStack six = new ItemStack(Items.DIAMOND_PICKAXE);
        six.enchant(efficiency, 6);
        int same = anvilLevel(menu, six.copy(), six.copy(), efficiency);
        report.check("모루에서 효율 VI + VI → VI 그대로(VII 로 올려 주지 않음, 지금 " + same + ")", same == 6);
        int normal = anvilLevel(menu, plain.copy(), plain.copy(), efficiency);
        report.check("모루에서 효율 III + III → IV(바닐라 그대로, 지금 " + normal + ")", normal == 4);
    }

    private static int anvilLevel(AnvilMenu menu, ItemStack left, ItemStack right,
                                  net.minecraft.core.Holder<net.minecraft.world.item.enchantment.Enchantment> enchantment) {
        menu.getSlot(AnvilMenu.INPUT_SLOT).set(left);
        menu.getSlot(AnvilMenu.ADDITIONAL_SLOT).set(right);
        menu.createResult();
        return EnchantmentHelper.getItemEnchantmentLevel(enchantment, menu.getSlot(AnvilMenu.RESULT_SLOT).getItem());
    }

    // =========================
    // 도우미
    // =========================

    static Bot bot(ServerLevel level, CoinManager coins, BlockPos at) {
        Bot bot = new Bot(level, UUID.randomUUID());
        coins.createPlayer(bot.getUUID(), "SelfTestBot");
        bot.setPos(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
        return bot;
    }

    /** 바닐라 배고픔 길목(causeFoodExhaustion)으로 amount 를 넣었을 때 실제로 쌓인 소모량. 소모량 칸은 숨은 칸이라 리플렉션으로(개발 환경 이름). */
    private static float exhaustion(Bot bot, float amount) {
        try {
            java.lang.reflect.Field field = net.minecraft.world.food.FoodData.class.getDeclaredField("exhaustionLevel");
            field.setAccessible(true);
            field.setFloat(bot.getFoodData(), 0f);
            bot.causeFoodExhaustion(amount);
            return field.getFloat(bot.getFoodData());
        } catch (ReflectiveOperationException e) {
            return -1f;
        }
    }

    static ItemStack tool(net.minecraft.world.item.Item item, SpecialEnchants enchants, SpecialEnchant enchant, int level) {
        ItemStack stack = new ItemStack(item);
        enchants.apply(stack, enchant, level);
        return stack;
    }

    static Holder<Enchantment> enchantment(ServerLevel level, ResourceKey<Enchantment> key) {
        return level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(key);
    }

    private static void use(Bot bot, ServerLevel level, BlockPos pos) {
        bot.gameMode.useItemOn(bot, level, bot.getMainHandItem(), InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false));
    }

    /** 체력 100 돼지(갑옷 없음) — 피해가 그대로 들어간다. 엔티티는 월드에 넣지 않는다(맞는 계산만 본다). */
    private static Pig pig(ServerLevel level, BlockPos at) {
        Pig pig = EntityTypes.PIG.create(level, EntitySpawnReason.COMMAND);
        pig.setPos(at.getX() + 0.5, at.getY() + 1, at.getZ() + 2.5);
        pig.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100);
        pig.setHealth(100);
        return pig;
    }

    private static Zombie zombie(ServerLevel level, BlockPos at) {
        Zombie zombie = EntityTypes.ZOMBIE.create(level, EntitySpawnReason.COMMAND);
        zombie.setPos(at.getX() + 0.5, at.getY() + 1, at.getZ() + 2.5);
        zombie.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100);
        zombie.setHealth(100);
        return zombie;
    }

    /** 이 무기를 들고 때린 것처럼 피해를 주고, 실제로 깎인 체력을 돌려준다. */
    private static float damage(ServerLevel level, Bot attacker, ItemStack weapon, LivingEntity target, float amount) {
        attacker.setItemInHand(InteractionHand.MAIN_HAND, weapon);
        target.invulnerableTime = 0;
        float before = target.getHealth();
        target.hurtServer(level, attacker.damageSources().playerAttack(attacker), amount);
        return before - target.getHealth();
    }

    private static boolean near(float a, float b) {
        return Math.abs(a - b) < 0.01F;
    }

    /** 시험 자리를 비운다 — 바닥은 돌, 위는 공기. */
    static void clear(ServerLevel level, BlockPos base, int radius) {
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                level.setBlockAndUpdate(base.offset(dx, 0, dz), Blocks.STONE.defaultBlockState());
                for (int dy = 1; dy <= 8; dy++) {
                    level.setBlockAndUpdate(base.offset(dx, dy, dz), Blocks.AIR.defaultBlockState());
                }
            }
        }
    }
}
