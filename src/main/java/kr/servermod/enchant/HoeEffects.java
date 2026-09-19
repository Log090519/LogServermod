package kr.servermod.enchant;

import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.Property;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

/** 괭이 3종: 풍작 / 도를 넘은 행운 / 농사기계. */
final class HoeEffects {

    private static final int TICKS_PER_CHECK = 20;

    /** 이만큼 가만히 있어야 주변 작물이 빨리 자란다. */
    private static final long STILL_REQUIRED_MS = 3_000L;

    /** 수확물 → 다시 심을 때 쓰는 씨앗. 레거시 목록 그대로. */
    private static final Map<Block, Item> CROP_SEEDS = Map.of(
            Blocks.WHEAT, Items.WHEAT_SEEDS,
            Blocks.CARROTS, Items.CARROT,
            Blocks.POTATOES, Items.POTATO,
            Blocks.BEETROOTS, Items.BEETROOT_SEEDS,
            Blocks.NETHER_WART, Items.NETHER_WART
    );

    private final Random random = new Random();

    /** 플레이어 UUID → 지금 서 있는 칸에 들어온 시각. */
    private final Map<UUID, Long> stillSince = new HashMap<>();
    private final Map<UUID, BlockPos> lastPos = new HashMap<>();

    private int tickCounter;

    // =========================
    // 수확
    // =========================

    void onBlockBroken(SpecialEnchants enchants, ServerLevel level, ServerPlayer player,
                       ItemStack tool, BlockPos pos, BlockState state) {

        IntegerProperty age = ageProperty(state);

        // 다 자란 작물만 대상
        if (age == null || state.getValue(age) < maxValue(age)) {
            return;
        }

        Block crop = state.getBlock();

        bumperCrop(enchants, level, tool, pos, crop);
        autoFarmer(enchants, level, player, tool, pos, crop);
    }

    private void bumperCrop(SpecialEnchants enchants, ServerLevel level,
                            ItemStack tool, BlockPos pos, Block crop) {

        int enchantLevel = enchants.level(tool, SpecialEnchant.BUMPER_CROP);

        if (enchantLevel <= 0 || random.nextDouble() >= 0.05) {
            return;
        }

        int extra = switch (enchantLevel) {
            case 1 -> 2;
            case 2 -> 5;
            case 3 -> 10;
            default -> 0;
        };

        Item drop = CROP_SEEDS.get(crop);

        if (drop == null) {
            drop = crop.asItem();
        }

        if (drop == Items.AIR || extra <= 0) {
            return;
        }

        Block.popResource(level, pos, new ItemStack(drop, extra));
    }

    /** 보조 손에 맞는 씨앗을 들고 있어야 다시 심는다 (레거시와 동일). */
    private void autoFarmer(SpecialEnchants enchants, ServerLevel level, ServerPlayer player,
                            ItemStack tool, BlockPos pos, Block crop) {

        if (enchants.level(tool, SpecialEnchant.AUTO_FARMER) <= 0) {
            return;
        }

        Item seed = CROP_SEEDS.get(crop);
        ItemStack offHand = player.getOffhandItem();

        if (seed == null || !offHand.is(seed)) {
            return;
        }

        if (!level.getBlockState(pos).isAir()) {
            return;
        }

        level.setBlockAndUpdate(pos, crop.defaultBlockState());
        offHand.shrink(1);
    }

    // =========================
    // 도를 넘은 행운
    // =========================

    void tick(SpecialEnchants enchants, MinecraftServer server) {

        if (++tickCounter < TICKS_PER_CHECK) {
            return;
        }

        tickCounter = 0;

        long now = System.currentTimeMillis();

        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            tickPlayer(enchants, player, now);
        }
    }

    private void tickPlayer(SpecialEnchants enchants, ServerPlayer player, long now) {

        UUID uuid = player.getUUID();

        int level = enchants.level(player.getMainHandItem(), SpecialEnchant.OVERGROWN_LUCK);

        if (level <= 0) {
            stillSince.remove(uuid);
            lastPos.remove(uuid);
            return;
        }

        BlockPos pos = player.blockPosition();

        // 레거시는 이동 이벤트로 판정했는데, 어차피 1초마다 보므로 위치만 비교하면 된다
        if (!pos.equals(lastPos.get(uuid))) {
            lastPos.put(uuid, pos);
            stillSince.put(uuid, now);
            return;
        }

        Long since = stillSince.get(uuid);

        if (since == null || now - since < STILL_REQUIRED_MS) {
            return;
        }

        int radius = switch (level) {
            case 1 -> 2;
            case 2 -> 5;
            case 3 -> 7;
            default -> 0;
        };

        grow(player.level(), pos, radius);
    }

    /** 1.5배 성장속도 근사 — 매초 50% 확률로 성장 틱을 한 번 더 준다 (레거시 판단 유지). */
    private void grow(net.minecraft.world.level.Level level, BlockPos center, int radius) {

        for (BlockPos pos : BlockPos.betweenClosed(
                center.offset(-radius, -2, -radius),
                center.offset(radius, 2, radius))) {

            BlockState state = level.getBlockState(pos);
            IntegerProperty age = ageProperty(state);

            if (age == null) {
                continue;
            }

            int current = state.getValue(age);

            if (current >= maxValue(age) || random.nextDouble() >= 0.5) {
                continue;
            }

            level.setBlock(pos.immutable(), state.setValue(age, current + 1),
                    Block.UPDATE_CLIENTS);
        }
    }

    // =========================
    // 작물 나이 속성
    // =========================

    /**
     * 블록에 붙은 {@code age} 속성을 찾는다.
     *
     * 레거시는 Bukkit 의 {@code Ageable} 인터페이스를 썼는데 대응물이 없어서 속성을 직접
     * 뒤진다. 덕분에 Farmer's Delight 가 추가한 작물도 age 만 있으면 그대로 잡힌다.
     */
    private static IntegerProperty ageProperty(BlockState state) {

        for (Property<?> property : state.getProperties()) {
            if (property instanceof IntegerProperty integer && "age".equals(property.getName())) {
                return integer;
            }
        }

        return null;
    }

    private static int maxValue(IntegerProperty property) {
        return Collections.max(property.getPossibleValues());
    }
}
