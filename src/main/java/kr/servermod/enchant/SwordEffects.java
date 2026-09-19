package kr.servermod.enchant;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** 검 3종: 광폭 / 피의 갈증 / 선빵필승. 수치는 레거시 그대로. */
final class SwordEffects {

    private static final long FURY_DURATION_MS = 20_000L;
    private static final long FIRST_STRIKE_COOLDOWN_MS = 60_000L;

    /** 기록이 계속 쌓이지 않게 가끔 치운다 (레거시는 1분 주기 태스크였다). */
    private static final long CLEANUP_INTERVAL_MS = 60_000L;

    private static final class FuryState {
        UUID attacker;
        int stacks;
        long expireAt;
    }

    /** 맞는 쪽 UUID → 광폭 상태. 때린 사람이 바뀌면 처음부터 다시 쌓는다. */
    private final Map<UUID, FuryState> fury = new HashMap<>();

    /** 플레이어 UUID → 마지막 전투 시각 (선빵필승 판정). */
    private final Map<UUID, Long> lastCombat = new HashMap<>();

    private long lastCleanup = System.currentTimeMillis();

    /** 어떤 수단으로 맞았든 광폭 유효시간은 갱신된다 (스택은 안 오름). */
    void refreshFury(LivingEntity target) {

        long now = System.currentTimeMillis();

        cleanup(now);

        FuryState state = fury.get(target.getUUID());

        if (state == null) {
            return;
        }

        if (state.expireAt <= now) {
            fury.remove(target.getUUID());
            return;
        }

        state.expireAt = now + FURY_DURATION_MS;
    }

    float modifyDamage(SpecialEnchants enchants, ServerPlayer attacker,
                       LivingEntity target, ItemStack weapon, float amount) {

        long now = System.currentTimeMillis();
        float result = amount;

        int furyLevel = enchants.level(weapon, SpecialEnchant.FURY);

        if (furyLevel > 0) {

            FuryState state = fury.get(target.getUUID());

            if (state == null || !state.attacker.equals(attacker.getUUID())) {
                state = new FuryState();
                state.attacker = attacker.getUUID();
                state.stacks = 0;
                fury.put(target.getUUID(), state);
            }

            result += (float) (furyIncrement(furyLevel) * state.stacks);

            state.stacks = Math.min(state.stacks + 1, furyMaxStack(furyLevel));
            state.expireAt = now + FURY_DURATION_MS;
        }

        int firstStrikeLevel = enchants.level(weapon, SpecialEnchant.FIRST_STRIKE);

        if (firstStrikeLevel > 0) {

            Long last = lastCombat.get(attacker.getUUID());

            if (last == null || now - last >= FIRST_STRIKE_COOLDOWN_MS) {
                result += (float) firstStrikeBonus(firstStrikeLevel);
            }
        }

        lastCombat.put(attacker.getUUID(), now);
        lastCombat.put(target.getUUID(), now);

        return result;
    }

    /**
     * 피의 갈증.
     *
     * 레거시는 방어구를 뚫고 실제로 들어간 피해로 계산했는데, 여기서는 방어 계산 <b>전</b>
     * 값을 쓴다 — 방어 적용 후 값을 잡으려면 훅이 하나 더 필요해서다. 그만큼 회복량이
     * 조금 더 후하다.
     */
    void afterDamage(SpecialEnchants enchants, ServerPlayer attacker,
                     ItemStack weapon, float damage) {

        int level = enchants.level(weapon, SpecialEnchant.BLOODTHIRST);

        if (level <= 0) {
            return;
        }

        attacker.heal((float) ((damage / 2.0) * bloodthirstRatio(level)));
    }

    private void cleanup(long now) {

        if (now - lastCleanup < CLEANUP_INTERVAL_MS) {
            return;
        }

        lastCleanup = now;

        fury.values().removeIf(state -> state.expireAt <= now);
        lastCombat.values().removeIf(time -> now - time >= FIRST_STRIKE_COOLDOWN_MS);
    }

    private static double furyIncrement(int level) {
        return switch (level) {
            case 1 -> 0.1;
            case 2 -> 0.2;
            case 3 -> 0.5;
            default -> 0;
        };
    }

    private static int furyMaxStack(int level) {
        return switch (level) {
            case 1 -> 15;
            case 2 -> 10;
            case 3 -> 6;
            default -> 0;
        };
    }

    private static double bloodthirstRatio(int level) {
        return switch (level) {
            case 1 -> 0.1;
            case 2 -> 0.15;
            case 3 -> 0.25;
            default -> 0;
        };
    }

    private static double firstStrikeBonus(int level) {
        return switch (level) {
            case 1 -> 1.0;
            case 2 -> 2.0;
            case 3 -> 3.5;
            default -> 0;
        };
    }
}
