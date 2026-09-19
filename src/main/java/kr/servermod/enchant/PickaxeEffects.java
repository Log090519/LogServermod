package kr.servermod.enchant;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** 곡괭이 3종: 지식 광맥 / 연결 채굴 / 채광의 광기. */
final class PickaxeEffects {

    private static final int VEIN_MINE_MAX_BLOCKS = 64;

    /**
     * 광물 → 바닐라가 떨구는 경험치의 평균값.
     *
     * 26.2 에는 "이 블록이 떨굴 경험치"를 밖에서 물어볼 방법이 없어서(레거시의
     * {@code event.getExpToDrop()} 대응물이 없음) 평균값으로 보너스를 계산한다.
     * 철·금·구리·고대 잔해는 원래 경험치를 안 주므로 0 이다.
     */
    private static final Map<Block, Integer> ORE_EXPERIENCE = Map.ofEntries(
            Map.entry(Blocks.COAL_ORE, 1),
            Map.entry(Blocks.DEEPSLATE_COAL_ORE, 1),
            Map.entry(Blocks.IRON_ORE, 0),
            Map.entry(Blocks.DEEPSLATE_IRON_ORE, 0),
            Map.entry(Blocks.GOLD_ORE, 0),
            Map.entry(Blocks.DEEPSLATE_GOLD_ORE, 0),
            Map.entry(Blocks.COPPER_ORE, 0),
            Map.entry(Blocks.DEEPSLATE_COPPER_ORE, 0),
            Map.entry(Blocks.LAPIS_ORE, 3),
            Map.entry(Blocks.DEEPSLATE_LAPIS_ORE, 3),
            Map.entry(Blocks.REDSTONE_ORE, 3),
            Map.entry(Blocks.DEEPSLATE_REDSTONE_ORE, 3),
            Map.entry(Blocks.EMERALD_ORE, 5),
            Map.entry(Blocks.DEEPSLATE_EMERALD_ORE, 5),
            Map.entry(Blocks.DIAMOND_ORE, 5),
            Map.entry(Blocks.DEEPSLATE_DIAMOND_ORE, 5),
            Map.entry(Blocks.NETHER_GOLD_ORE, 1),
            Map.entry(Blocks.NETHER_QUARTZ_ORE, 3),
            Map.entry(Blocks.ANCIENT_DEBRIS, 0)
    );

    /** 연결 채굴이 재귀로 돌면서 자기 자신을 다시 부르지 않게 하는 빗장. */
    private boolean veinMining;

    void onBlockBroken(SpecialEnchants enchants, ServerLevel level, ServerPlayer player,
                       ItemStack tool, BlockPos pos, BlockState state) {

        Block block = state.getBlock();

        if (!ORE_EXPERIENCE.containsKey(block)) {
            return;
        }

        knowledgeVein(enchants, level, tool, pos, block);
        miningMadness(enchants, player, tool);
        veinMining(enchants, level, player, tool, pos, block);
    }

    // =========================
    // 지식 광맥
    // =========================

    private void knowledgeVein(SpecialEnchants enchants, ServerLevel level,
                               ItemStack tool, BlockPos pos, Block block) {

        int enchantLevel = enchants.level(tool, SpecialEnchant.KNOWLEDGE_VEIN);

        if (enchantLevel <= 0) {
            return;
        }

        double bonusRate = switch (enchantLevel) {
            case 1 -> 0.05;
            case 2 -> 0.10;
            case 3 -> 0.25;
            default -> 0;
        };

        int bonus = (int) Math.round(ORE_EXPERIENCE.get(block) * bonusRate);

        if (bonus <= 0) {
            return;
        }

        ExperienceOrb.award(level, Vec3.atCenterOf(pos), bonus);
    }

    // =========================
    // 채광의 광기
    // =========================

    private void miningMadness(SpecialEnchants enchants, ServerPlayer player, ItemStack tool) {

        int level = enchants.level(tool, SpecialEnchant.MINING_MADNESS);

        if (level <= 0) {
            return;
        }

        int amplifier = level == 3 ? 1 : 0;
        int duration = switch (level) {
            case 1 -> 60;
            case 2 -> 200;
            default -> 160;
        };

        player.addEffect(new MobEffectInstance(MobEffects.HASTE, duration, amplifier, true, false));
    }

    // =========================
    // 연결 채굴
    // =========================

    private void veinMining(SpecialEnchants enchants, ServerLevel level, ServerPlayer player,
                            ItemStack tool, BlockPos start, Block type) {

        if (veinMining || enchants.level(tool, SpecialEnchant.VEIN_MINING) <= 0) {
            return;
        }

        veinMining = true;

        try {
            Set<BlockPos> visited = new HashSet<>();
            Deque<BlockPos> queue = new ArrayDeque<>();

            visited.add(start);
            queue.add(start);

            int broken = 0;

            while (!queue.isEmpty() && broken < VEIN_MINE_MAX_BLOCKS) {

                BlockPos current = queue.poll();

                if (!current.equals(start)) {
                    level.destroyBlock(current, true, player);
                    broken++;
                }

                for (BlockPos around : around(current)) {

                    // betweenClosed 는 같은 객체를 계속 바꿔가며 돌려주므로 복사해야 한다
                    BlockPos neighbor = around.immutable();

                    if (!visited.add(neighbor)) {
                        continue;
                    }

                    if (level.getBlockState(neighbor).is(type)) {
                        queue.add(neighbor);
                    }
                }
            }

        } finally {
            veinMining = false;
        }
    }

    /** 대각선을 포함한 26방향. 레거시와 같은 범위다. */
    static Iterable<BlockPos> around(BlockPos center) {
        return BlockPos.betweenClosed(center.offset(-1, -1, -1), center.offset(1, 1, 1));
    }
}
