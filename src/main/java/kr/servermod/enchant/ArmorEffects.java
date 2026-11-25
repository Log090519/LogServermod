package kr.servermod.enchant;

import kr.servermod.ServerMod;
import kr.servermod.pvp.PvpArena;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.Holder;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 방어구 특별 인챈트 넷(1.7.0, 11-25 사용자 "머2 몸1 다1 발2") — 부위마다 하나.
 *
 * <p>후보 문서(PC 세션 11-24)에 한 값만 적힌 것은 <b>III 이 그 값</b>, I · II 는 그보다 작게(낚싯대 {@link FishingEffects} 와 같은 규칙).
 * 스택의 인챈트 키만 본다({@link SpecialEnchants#levelOnStack}).
 *
 * <ul>
 *   <li><b>맑은 정신</b>(투구): 멀미 · 실명 · 어둠이 I · II · III 에 75 · 60 · 50% 시간만 간다. 걸리는 순간 줄인다
 *       ({@code mixin/ArmorEnchantMixin}). 끝없는 효과(비콘 같은 것)는 그대로.</li>
 *   <li><b>불굴</b>(갑옷): 맞고 체력이 30% 아래면 저항 I 이 3 · 4 · 5초. 1분에 한 번.</li>
 *   <li><b>질주</b>(바지): 달릴 때 이동 속도 +4 · 7 · 10%. 매 틱 달리는지 보고 속도 덧셈을 붙였다 뗀다(저장 안 되는 덧셈).</li>
 *   <li><b>사뿐</b>(신발): 웅크리면 몬스터가 알아채는 거리가 80 · 65 · 50%(바닐라 웅크림 위에 더). 사람 · 동물에겐 그대로.</li>
 * </ul>
 *
 * <p>대결장(PVP 월드)에서는 싸움에 닿는 불굴 · 질주가 꺼진다(후보 문서 "12월 PVP 베팅 때 공정하게").
 */
public final class ArmorEffects {

    /** 질주 속도 덧셈의 이름 — 붙였다 뗄 때 이걸로 찾는다. */
    public static final Identifier DASH_ID = Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "dash");

    /** 불굴이 다시 걸리기까지(틱) — 1분. */
    public static final int UNYIELDING_COOLDOWN = 60 * 20;
    /** 불굴이 걸리는 체력 비율. */
    public static final float UNYIELDING_HEALTH = 0.3f;

    /** 불굴이 마지막으로 걸린 서버 틱. */
    private static final Map<UUID, Integer> LAST_UNYIELDING = new HashMap<>();

    private ArmorEffects() {
    }

    static void register() {

        ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, baseDamage, damageTaken, blocked) -> {
            if (entity instanceof ServerPlayer player) {
                unyielding(player);
            }
        });

        ServerTickEvents.END_SERVER_TICK.register(server -> {
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                dash(player);
            }
        });

        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> LAST_UNYIELDING.remove(handler.getPlayer().getUUID()));
    }

    private static int level(LivingEntity entity, EquipmentSlot slot, SpecialEnchant enchant) {
        return Math.max(0, Math.min(3, SpecialEnchants.levelOnStack(entity.getItemBySlot(slot), enchant)));
    }

    // =========================
    // 수치
    // =========================

    /** 맑은 정신 — 남는 시간 비율(없으면 1). */
    public static double clearMindScale(int level) {
        return switch (level) {
            case 1 -> 0.75;
            case 2 -> 0.6;
            case 3 -> 0.5;
            default -> 1.0;
        };
    }

    /** 불굴 — 저항 I 시간(틱, 없으면 0). */
    public static int unyieldingTicks(int level) {
        return level <= 0 ? 0 : (2 + Math.min(3, level)) * 20;
    }

    /** 질주 — 달릴 때 이동 속도 덧셈(없으면 0). 전체 속도에 곱한다(+10% = 0.10). */
    public static double dashBonus(int level) {
        return switch (level) {
            case 1 -> 0.04;
            case 2 -> 0.07;
            case 3 -> 0.10;
            default -> 0.0;
        };
    }

    /** 사뿐 — 웅크렸을 때 몬스터가 알아채는 거리 배수(없으면 1). */
    public static double softStepScale(int level) {
        return switch (level) {
            case 1 -> 0.8;
            case 2 -> 0.65;
            case 3 -> 0.5;
            default -> 1.0;
        };
    }

    // =========================
    // 맑은 정신 (믹스인 — LivingEntity.addEffect)
    // =========================

    /** 걸리려는 효과. 줄일 것이면 시간을 줄인 새 효과를, 아니면 그대로. */
    public static MobEffectInstance clearMind(LivingEntity entity, MobEffectInstance effect) {

        if (effect == null || !(entity instanceof ServerPlayer) || effect.isInfiniteDuration() || !clouding(effect.getEffect())) {
            return effect;
        }
        double scale = clearMindScale(level(entity, EquipmentSlot.HEAD, SpecialEnchant.CLEAR_MIND));
        if (scale >= 1.0) {
            return effect;
        }
        int duration = Math.max(1, (int) Math.round(effect.getDuration() * scale));
        return new MobEffectInstance(effect.getEffect(), duration, effect.getAmplifier(), effect.isAmbient(), effect.isVisible(),
                effect.showIcon());
    }

    /** 멀미 · 실명 · 어둠. */
    public static boolean clouding(Holder<MobEffect> effect) {
        return effect.is(MobEffects.NAUSEA) || effect.is(MobEffects.BLINDNESS) || effect.is(MobEffects.DARKNESS);
    }

    // =========================
    // 불굴
    // =========================

    /** 맞은 뒤 — 걸렸으면 true(시험이 본다). */
    public static boolean unyielding(ServerPlayer player) {

        int ticks = unyieldingTicks(level(player, EquipmentSlot.CHEST, SpecialEnchant.UNYIELDING));
        if (ticks <= 0 || player.isDeadOrDying() || player.getHealth() >= player.getMaxHealth() * UNYIELDING_HEALTH
                || PvpArena.inWorld(player.level())) {
            return false;
        }

        int now = player.level().getServer().getTickCount();
        Integer last = LAST_UNYIELDING.get(player.getUUID());
        if (last != null && now - last < UNYIELDING_COOLDOWN && now >= last) {
            return false;
        }

        LAST_UNYIELDING.put(player.getUUID(), now);
        player.addEffect(new MobEffectInstance(MobEffects.RESISTANCE, ticks, 0));
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ARMOR_EQUIP_NETHERITE.value(),
                SoundSource.PLAYERS, 1.0f, 0.7f);
        return true;
    }

    /** 시험용 — 불굴 쉬는 시간을 지운다. */
    public static void resetUnyieldingForTest(ServerPlayer player) {
        LAST_UNYIELDING.remove(player.getUUID());
    }

    // =========================
    // 질주
    // =========================

    /** 매 틱 — 달리는 동안만 속도 덧셈을 붙인다. 붙은 값이 맞으면 아무것도 안 한다. */
    public static void dash(ServerPlayer player) {

        AttributeInstance speed = player.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed == null) {
            return;
        }

        double want = player.isSprinting() && !PvpArena.inWorld(player.level())
                ? dashBonus(level(player, EquipmentSlot.LEGS, SpecialEnchant.DASH)) : 0.0;
        AttributeModifier now = speed.getModifier(DASH_ID);

        if (want <= 0) {
            if (now != null) {
                speed.removeModifier(DASH_ID);
            }
            return;
        }
        if (now != null && now.amount() == want) {
            return;
        }
        speed.addOrUpdateTransientModifier(new AttributeModifier(DASH_ID, want, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
    }

    // =========================
    // 사뿐 (믹스인 — LivingEntity.getVisibilityPercent)
    // =========================

    /** 몬스터가 이 사람을 알아채는 거리 배수(바닐라 값에 곱한다). */
    public static double softStep(LivingEntity self, Entity looker, double percent) {

        if (!(self instanceof Player) || !(looker instanceof Enemy) || !self.isDiscrete()) {
            return percent;
        }
        return percent * softStepScale(level(self, EquipmentSlot.FEET, SpecialEnchant.SOFT_STEP));
    }
}
