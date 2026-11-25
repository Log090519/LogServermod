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
        report.check("특별 인챈트 " + found + "종 등록(도구 12 · 낚싯대 3 · 방어구 4 · 수선)",
                found == 20 && SpecialEnchant.values().length == 20);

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

        report.check("종류마다 나오는 것: 낚싯대 손맛 · 대어 사냥꾼 · 만선 / 투구 맑은 정신 · 갑옷 불굴 · 바지 질주 · 신발 사뿐",
                SpecialEnchant.forCategory(ToolCategory.FISHING_ROD).equals(
                        List.of(SpecialEnchant.FINE_TOUCH, SpecialEnchant.BIG_GAME, SpecialEnchant.FULL_HAUL))
                        && SpecialEnchant.forCategory(ToolCategory.HELMET).equals(List.of(SpecialEnchant.CLEAR_MIND))
                        && SpecialEnchant.forCategory(ToolCategory.CHESTPLATE).equals(List.of(SpecialEnchant.UNYIELDING))
                        && SpecialEnchant.forCategory(ToolCategory.LEGGINGS).equals(List.of(SpecialEnchant.DASH))
                        && SpecialEnchant.forCategory(ToolCategory.BOOTS).equals(List.of(SpecialEnchant.SOFT_STEP)));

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
            armorOk &= chest == EnchantManager.EnchantResult.SUCCESS
                    && (onChest == SpecialEnchant.UNYIELDING || onChest == SpecialEnchant.MENDING);
            seen.append(onRod == null ? "-" : onRod.displayName()).append("/").append(onChest == null ? "-" : onChest.displayName()).append(" ");
        }
        report.check("강화석 부여 — 낚싯대엔 낚싯대 것, 갑옷엔 불굴(또는 수선)만: " + seen.toString().trim(), rodOk && armorOk);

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

        mending(report, level, enchanting, coins, base);
    }

    /** 갑옷의 바닐라 수선 → 특별 수선(1.7.0, 11-25 사용자 "기존 갑옷에 있던 일반수선은 특별수선으로 알아서 바뀌게끔"). */
    private static void mending(Report report, ServerLevel level, EnchantManager enchanting, CoinManager coins, BlockPos base) {

        SpecialEnchants enchants = enchanting.enchants();
        Holder<Enchantment> vanilla = enchantment(level, Enchantments.MENDING);
        Holder<Enchantment> protection = enchantment(level, Enchantments.PROTECTION);

        ItemStack chest = new ItemStack(Items.DIAMOND_CHESTPLATE);
        chest.enchant(vanilla, 1);
        chest.enchant(protection, 4);
        boolean changed = NoMending.toSpecial(chest);
        ItemStack pick = new ItemStack(Items.DIAMOND_PICKAXE);
        pick.enchant(vanilla, 1);
        ItemStack elytra = new ItemStack(Items.ELYTRA);
        elytra.enchant(vanilla, 1);
        ItemStack tough = tool(Items.IRON_CHESTPLATE, enchants, SpecialEnchant.UNYIELDING, 2);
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
        Bot owner = bot(level, coins, base.above());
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
        int scanned = NoMending.scan(owner);
        boolean all = enchants.level(owner.getInventory().getItem(3), SpecialEnchant.MENDING) == 1
                && enchants.level(owner.getItemBySlot(EquipmentSlot.FEET), SpecialEnchant.MENDING) == 1
                && enchants.level(owner.getEnderChestInventory().getItem(0), SpecialEnchant.MENDING) == 1
                && NoMending.hasMending(owner.getInventory().getItem(4));
        report.check("접속 · 5초마다 — 가방 · 입은 신발 · 엔더 상자의 갑옷 " + scanned + "개가 특별 수선으로, 곡괭이는 그대로 · 다시 봐도 0개",
                scanned == 3 && all && NoMending.scan(owner) == 0);

        // 강화석 부여 — 바닐라 수선 갑옷에 붙이면 특별 인챈트 하나만(수선이 남아 둘이 되지 않게)
        Bot smith = bot(level, coins, base.above());
        smith.giveExperienceLevels(100);
        boolean single = true;
        for (int i = 0; i < 4; i++) {
            ItemStack worn = new ItemStack(Items.IRON_CHESTPLATE);
            worn.enchant(vanilla, 1);
            smith.setItemInHand(InteractionHand.MAIN_HAND, worn);
            smith.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(ModItems.ENCHANT_STONE));
            enchanting.attempt(smith);
            ItemStack after = smith.getMainHandItem();
            int specials = 0;
            for (SpecialEnchant each : SpecialEnchant.values()) {
                specials += enchants.level(after, each) > 0 ? 1 : 0;
            }
            single &= specials == 1 && !NoMending.hasMending(after);
        }
        report.check("바닐라 수선 갑옷에 강화석 부여 → 특별 인챈트 하나만 남음(수선은 덮어씌워짐)", single);

        // 모루 — 옛 수선 책을 갑옷에: 그냥 갑옷이면 특별 수선, 불굴이 있으면 결과 없음
        BlockPos anvil = base.offset(4, 1, 6);
        level.setBlockAndUpdate(anvil, Blocks.ANVIL.defaultBlockState());
        Bot smithy = bot(level, coins, base.above());
        smithy.giveExperienceLevels(100);
        AnvilMenu menu = new AnvilMenu(2, smithy.getInventory(), ContainerLevelAccess.create(level, anvil));
        ItemStack book = EnchantmentHelper.createBook(new net.minecraft.world.item.enchantment.EnchantmentInstance(vanilla, 1));
        menu.getSlot(AnvilMenu.INPUT_SLOT).set(new ItemStack(Items.IRON_LEGGINGS));
        menu.getSlot(AnvilMenu.ADDITIONAL_SLOT).set(book.copy());
        menu.createResult();
        ItemStack plainResult = menu.getSlot(AnvilMenu.RESULT_SLOT).getItem().copy();
        menu.getSlot(AnvilMenu.INPUT_SLOT).set(tool(Items.IRON_LEGGINGS, enchants, SpecialEnchant.DASH, 2));
        menu.getSlot(AnvilMenu.ADDITIONAL_SLOT).set(book.copy());
        menu.createResult();
        ItemStack blocked = menu.getSlot(AnvilMenu.RESULT_SLOT).getItem();
        menu.getSlot(AnvilMenu.INPUT_SLOT).set(new ItemStack(Items.IRON_PICKAXE));
        menu.getSlot(AnvilMenu.ADDITIONAL_SLOT).set(book.copy());
        menu.createResult();
        ItemStack pickResult = menu.getSlot(AnvilMenu.RESULT_SLOT).getItem();
        report.check("모루: 바지 + 수선 책 → 특별 수선 바지 · 질주 바지 + 수선 책 → 결과 없음 · 곡괭이 + 수선 책 → 바닐라 그대로",
                enchants.level(plainResult, SpecialEnchant.MENDING) == 1 && !NoMending.hasMending(plainResult)
                        && blocked.isEmpty() && NoMending.hasMending(pickResult));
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

    private static Bot bot(ServerLevel level, CoinManager coins, BlockPos at) {
        Bot bot = new Bot(level, UUID.randomUUID());
        coins.createPlayer(bot.getUUID(), "SelfTestBot");
        bot.setPos(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
        return bot;
    }

    private static ItemStack tool(net.minecraft.world.item.Item item, SpecialEnchants enchants, SpecialEnchant enchant, int level) {
        ItemStack stack = new ItemStack(item);
        enchants.apply(stack, enchant, level);
        return stack;
    }

    private static Holder<Enchantment> enchantment(ServerLevel level, ResourceKey<Enchantment> key) {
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
