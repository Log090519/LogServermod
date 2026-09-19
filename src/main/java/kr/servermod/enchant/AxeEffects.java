package kr.servermod.enchant;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** 도끼 3종: 체인소맨 모드 / 맥가이버 도끼 / 충격타. */
final class AxeEffects {

    private static final int CHAINSAW_MAX_BLOCKS = 200;

    /** 철 곡괭이로 돌을 캐는 속도. 레거시가 맞춰둔 8틱과 같은 값이 나온다. */
    private static final float MACGYVER_DESTROY_SPEED = 6.0F;

    /** 맥가이버 도끼로 빠르게 캘 수 있는 것 — 거미줄 + 돌 종류. 레거시 목록 그대로. */
    private static final Set<Block> MACGYVER_TARGETS = Set.of(
            Blocks.COBWEB,
            Blocks.STONE, Blocks.COBBLESTONE, Blocks.MOSSY_COBBLESTONE,
            Blocks.ANDESITE, Blocks.POLISHED_ANDESITE,
            Blocks.DIORITE, Blocks.POLISHED_DIORITE,
            Blocks.GRANITE, Blocks.POLISHED_GRANITE,
            Blocks.DEEPSLATE, Blocks.COBBLED_DEEPSLATE, Blocks.POLISHED_DEEPSLATE,
            Blocks.TUFF, Blocks.CALCITE, Blocks.BLACKSTONE, Blocks.BASALT
    );

    private static final float CRITICAL_HIT_MIN_COOLDOWN = 0.848F;
    private static final double DEFAULT_ATTACK_SPEED = 4.0;

    /** 플레이어별 마지막 공격 시각 (치명타 판정용 충전률을 직접 계산한다). */
    private final Map<UUID, Long> lastAttack = new HashMap<>();

    /** 체인소맨이 재귀로 자기를 다시 부르지 않게 하는 빗장. */
    private boolean chainsawing;

    // =========================
    // 블록 파괴
    // =========================

    void onBlockBroken(SpecialEnchants enchants, ServerLevel level, ServerPlayer player,
                       ItemStack tool, BlockPos pos, BlockState state) {

        if (chainsawing || enchants.level(tool, SpecialEnchant.CHAINSAW_MODE) <= 0) {
            return;
        }

        if (!isTreePart(state)) {
            return;
        }

        chainsawing = true;

        try {
            Set<BlockPos> visited = new HashSet<>();
            Deque<BlockPos> queue = new ArrayDeque<>();

            visited.add(pos);
            queue.add(pos);

            int broken = 0;

            while (!queue.isEmpty() && broken < CHAINSAW_MAX_BLOCKS) {

                BlockPos current = queue.poll();

                if (!current.equals(pos)) {
                    // 나뭇잎은 드롭 없이 치운다 (레거시와 동일)
                    boolean leaf = level.getBlockState(current).is(BlockTags.LEAVES);
                    level.destroyBlock(current, !leaf, player);
                    broken++;
                }

                for (BlockPos around : PickaxeEffects.around(current)) {

                    BlockPos neighbor = around.immutable();

                    if (!visited.add(neighbor)) {
                        continue;
                    }

                    if (isTreePart(level.getBlockState(neighbor))) {
                        queue.add(neighbor);
                    }
                }
            }

        } finally {
            chainsawing = false;
        }
    }

    private static boolean isTreePart(BlockState state) {
        return state.is(BlockTags.LOGS) || state.is(BlockTags.LEAVES);
    }

    // =========================
    // 맥가이버 도끼 — 빠른 채굴
    // =========================

    /**
     * 레거시는 바닐라 채굴을 취소하고 8틱짜리 타이머를 직접 돌리면서 균열 애니메이션을
     * 손으로 그렸다(그래서 애니메이션이 바닐라 것과 겹쳐 보이는 버그가 있었다).
     * 모드에서는 채굴 속도 자체를 바꿀 수 있으므로 그 장치가 통째로 필요 없다.
     */
    float modifyDestroySpeed(Player player, BlockState state, float speed) {

        if (!MACGYVER_TARGETS.contains(state.getBlock())) {
            return speed;
        }

        if (SpecialEnchants.levelOnStack(
                player.getMainHandItem(), SpecialEnchant.MACGYVER_AXE) <= 0) {
            return speed;
        }

        // 효율·성급함으로 이미 더 빠르면 그대로 둔다
        return Math.max(speed, MACGYVER_DESTROY_SPEED);
    }

    /** 제대로 된 도구로 친 것으로 쳐준다 — 그래야 돌이 조약돌을 떨군다. */
    boolean canDrop(ItemStack stack, BlockState state) {

        return MACGYVER_TARGETS.contains(state.getBlock())
                && SpecialEnchants.levelOnStack(stack, SpecialEnchant.MACGYVER_AXE) > 0;
    }

    // =========================
    // 전투
    // =========================

    float modifyDamage(SpecialEnchants enchants, ServerPlayer attacker,
                       LivingEntity target, ItemStack weapon, float amount) {

        if (enchants.level(weapon, SpecialEnchant.MACGYVER_AXE) > 0 && target instanceof Monster) {
            return amount * 1.10F;
        }

        return amount;
    }

    void afterDamage(SpecialEnchants enchants, ServerPlayer attacker,
                     LivingEntity target, ItemStack weapon) {

        int level = enchants.level(weapon, SpecialEnchant.CONCUSSION);

        float cooldownScale = attackCooldownScale(attacker);

        lastAttack.put(attacker.getUUID(), System.currentTimeMillis());

        if (level <= 0 || !isCriticalHit(attacker, cooldownScale)) {
            return;
        }

        int amplifier = level == 3 ? 1 : 0;
        int duration = switch (level) {
            case 1 -> 60;
            case 2 -> 140;
            default -> 100;
        };

        target.addEffect(new MobEffectInstance(
                MobEffects.SLOWNESS, duration, amplifier, true, false));
    }

    /**
     * 공격 시점엔 바닐라 공격 쿨타임이 이미 리셋돼 있어서 그대로는 못 쓴다.
     * 마지막 공격 시각을 직접 들고 있다가 충전률을 계산한다 (레거시에서 실측으로 확인된 방식).
     */
    private float attackCooldownScale(ServerPlayer player) {

        Long last = lastAttack.get(player.getUUID());

        if (last == null) {
            return 1.0F;
        }

        long elapsed = System.currentTimeMillis() - last;

        return (float) Math.min(1.0, elapsed / (1000.0 / DEFAULT_ATTACK_SPEED));
    }

    /** 바닐라 치명타 조건. 레거시가 쓰던 것과 같다. */
    private static boolean isCriticalHit(ServerPlayer player, float cooldownScale) {

        return cooldownScale >= CRITICAL_HIT_MIN_COOLDOWN
                && player.getDeltaMovement().y < -0.1
                && !player.onGround()
                && !player.onClimbable()
                && !player.isInWater()
                && !player.isPassenger()
                && !player.hasEffect(MobEffects.BLINDNESS)
                && !player.hasEffect(MobEffects.SLOW_FALLING)
                && !player.hasEffect(MobEffects.LEVITATION);
    }
}
