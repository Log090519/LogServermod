package kr.servermod.enchant;

import kr.servermod.ServerMod;
import kr.servermod.pvp.PvpArena;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 방어구 특별 인챈트(1.7.0). 1차 넷(11-25 사용자 "머2 몸1 다1 발2")은 후보 문서 값, 2차 일곱은 사용자가 직접 적은 값(11-25).
 *
 * <p>후보 문서(PC 세션 11-24)에 한 값만 적힌 것은 <b>III 이 그 값</b>, I · II 는 그보다 작게(낚싯대 {@link FishingEffects} 와 같은 규칙).
 * 사용자가 레벨 없이 적은 것(AI 어시스트 · 물살 · 농사꾼의 감각)은 레벨이 I 하나뿐이다. 스택의 인챈트 키만 본다
 * ({@link SpecialEnchants#levelOnStack}).
 *
 * <ul>
 *   <li><b>맑은 정신</b>(투구): 멀미 · 실명 · 어둠이 I · II · III 에 75 · 60 · 50% 시간만 간다. 걸리는 순간 줄인다
 *       ({@code mixin/ArmorEnchantMixin}). 끝없는 효과(비콘 같은 것)는 그대로.</li>
 *   <li><b>돌머리</b>(투구): 치명타로 받는 피해 -5 · 10 · 15%. 치명타는 사람만 낸다(뛰어서 때리기 · 꽉 당긴 화살) — 몬스터는
 *       치명타가 없어서 사실상 대결장 것이라 대결장에서도 켠다.</li>
 *   <li><b>AI 어시스트</b>(투구, I 만): 32칸 안 강한 몬스터(최대 체력 40 이상 — 엔더맨 · 호글린 · 조글린 · 피글린 야수 ·
 *       파괴수 · 엘더 가디언 · 워든 · 위더)가 나를 새로 노리면 그 몬스터 쪽에서 종소리 + 액션바에 방향 · 거리.</li>
 *   <li><b>불굴</b>(갑옷): 맞고 체력이 30% 아래면 저항 I 이 3 · 4 · 5초. 1분에 한 번.</li>
 *   <li><b>더욱 단단하게</b>(갑옷): 최대 체력 +2 · 4 · 8칸(하트 하나 = 체력 2), 대신 걷는 속도 -0.1 · 0.2 · 0.3 m/s.</li>
 *   <li><b>질주</b>(바지): 달릴 때 이동 속도 +4 · 7 · 10%. 매 틱 달리는지 보고 속도 덧셈을 붙였다 뗀다(저장 안 되는 덧셈).</li>
 *   <li><b>재빠른 몸놀림</b>(바지): 사다리 · 덩굴 · 비계를 오르내리는 속도 +10 · 15 · 25%({@code mixin/ArmorEnchantMixin} —
 *       사람 움직임은 클라이언트가 계산하므로 공용 믹스인이라 양쪽에서 같이 돈다).</li>
 *   <li><b>물살</b>(바지, I 만): 머리까지 물에 잠기면 돌고래의 가호 I. 물 밖으로 나오면 2초 안에 꺼진다.</li>
 *   <li><b>사뿐</b>(신발): 웅크리면 몬스터가 알아채는 거리가 80 · 65 · 50%(바닐라 웅크림 위에 더). 사람 · 동물에겐 그대로.</li>
 *   <li><b>신속한 접근</b>(신발): 걷는 속도 +0.3 · 0.5 · 1.0 m/s(바닐라 걷기 4.317 m/s 기준 — 달리기는 1.3배 더).</li>
 *   <li><b>농사꾼의 감각</b>(신발, I 만): 밭에 떨어져도 흙으로 안 바뀐다({@code mixin/FarmlandTrampleMixin}). 떨어진 피해는 그대로.</li>
 * </ul>
 *
 * <p>대결장(PVP 월드)에서는 싸움에 닿는 불굴 · 질주 · 더욱 단단하게 · 신속한 접근이 꺼진다(후보 문서 "12월 PVP 베팅 때 공정하게").
 * 돌머리만은 대결장 말고는 쓸 데가 없어 켜 둔다.
 */
public final class ArmorEffects {

    /** 질주 속도 덧셈의 이름 — 붙였다 뗄 때 이걸로 찾는다. */
    public static final Identifier DASH_ID = Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "dash");

    /** 불굴이 다시 걸리기까지(틱) — 1분. */
    public static final int UNYIELDING_COOLDOWN = 60 * 20;
    /** 불굴이 걸리는 체력 비율. */
    public static final float UNYIELDING_HEALTH = 0.3f;

    /** 더욱 단단하게 최대 체력 덧셈 — 저장되는 덧셈(다시 들어올 때 체력이 20으로 깎이지 않게). 벗으면 매 틱 검사에서 뗀다. */
    public static final Identifier STURDY_HEALTH_ID = Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "sturdy_health");
    /** 더욱 단단하게 속도 뺄셈. */
    public static final Identifier STURDY_SLOW_ID = Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "sturdy_slow");
    /** 신속한 접근 속도 덧셈. */
    public static final Identifier SWIFT_ID = Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "swift_approach");

    /** 바닐라 걷는 속도(m/s) — 이동 속도 값 0.1 이 이만큼. m/s 로 적힌 값을 속성 값으로 바꿀 때 쓴다. */
    public static final double WALK_METERS_PER_SECOND = 4.317;

    /** AI 어시스트가 보는 거리(칸). */
    public static final double ASSIST_RANGE = 32.0;
    /** AI 어시스트가 "강한" 몬스터로 치는 최대 체력. */
    public static final float ASSIST_STRONG_HEALTH = 40.0f;
    /** AI 어시스트 알림 사이 최소 간격(틱) — 여럿이 한꺼번에 노려도 한 번에 묶는다. */
    public static final int ASSIST_COOLDOWN = 40;

    /** 불굴이 마지막으로 걸린 서버 틱. */
    private static final Map<UUID, Integer> LAST_UNYIELDING = new HashMap<>();

    /** AI 어시스트 — 사람마다 지금 나를 노리는 강한 몬스터(이미 알린 것). */
    private static final Map<UUID, Set<UUID>> WATCHED = new HashMap<>();
    /** AI 어시스트 — 마지막으로 알린 서버 틱. */
    private static final Map<UUID, Integer> LAST_ALERT = new HashMap<>();

    /** 돌머리 — 지금 치명타로 때리는 중인 사람과 맞는 쪽({@code mixin/PlayerCritMixin} 이 공격 동안만 적어 둔다). */
    private static final ThreadLocal<Entity[]> CRIT = new ThreadLocal<>();

    private ArmorEffects() {
    }

    static void register() {

        ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, baseDamage, damageTaken, blocked) -> {
            if (entity instanceof ServerPlayer player) {
                unyielding(player);
            }
        });

        ServerTickEvents.END_SERVER_TICK.register(server -> {
            boolean slow = server.getTickCount() % 10 == 0;
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                dash(player);
                attributes(player);
                if (slow) {
                    current(player);
                    watch(player);
                }
            }
        });

        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            UUID id = handler.getPlayer().getUUID();
            LAST_UNYIELDING.remove(id);
            WATCHED.remove(id);
            LAST_ALERT.remove(id);
        });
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

    /** 돌머리 — 치명타 피해에 곱하는 값(없으면 1). */
    public static double stoneHeadScale(int level) {
        return switch (level) {
            case 1 -> 0.95;
            case 2 -> 0.90;
            case 3 -> 0.85;
            default -> 1.0;
        };
    }

    /** 더욱 단단하게 — 최대 체력 덧셈(체력 값, 하트 하나 = 2). 2 · 4 · 8칸. */
    public static double sturdyHealth(int level) {
        return switch (level) {
            case 1 -> 4.0;
            case 2 -> 8.0;
            case 3 -> 16.0;
            default -> 0.0;
        };
    }

    /** 더욱 단단하게 — 줄어드는 걷는 속도(m/s). */
    public static double sturdySlow(int level) {
        return switch (level) {
            case 1 -> 0.1;
            case 2 -> 0.2;
            case 3 -> 0.3;
            default -> 0.0;
        };
    }

    /** 신속한 접근 — 늘어나는 걷는 속도(m/s). */
    public static double swiftBonus(int level) {
        return switch (level) {
            case 1 -> 0.3;
            case 2 -> 0.5;
            case 3 -> 1.0;
            default -> 0.0;
        };
    }

    /** m/s → 이동 속도 속성 값(0.1 = 4.317 m/s). */
    public static double speedValue(double metersPerSecond) {
        return metersPerSecond * 0.1 / WALK_METERS_PER_SECOND;
    }

    /** 재빠른 몸놀림 — 오르내리는 속도 배수(없으면 1). */
    public static double nimbleScale(int level) {
        return switch (level) {
            case 1 -> 1.10;
            case 2 -> 1.15;
            case 3 -> 1.25;
            default -> 1.0;
        };
    }

    /** 든든한 배 — 배고픔(소모량)에 곱하는 값(없으면 1). 10 · 15 · 20% 천천히(11-25 사용자 "든든한 배 해둬라"). */
    public static double heartyScale(int level) {
        return switch (level) {
            case 1 -> 0.90;
            case 2 -> 0.85;
            case 3 -> 0.80;
            default -> 1.0;
        };
    }

    /** 든든한 배(믹스인 — {@code Player.causeFoodExhaustion}) — 갑옷의 단계만큼 소모량을 줄인다. 싸움과 상관없어 대결장에서도 켠다. */
    public static float hearty(Player player, float exhaustion) {
        double scale = heartyScale(level(player, EquipmentSlot.CHEST, SpecialEnchant.HEARTY));
        return scale >= 1.0 ? exhaustion : (float) (exhaustion * scale);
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

    // =========================
    // 돌머리 (믹스인 — Player.attack 이 치명타를 적어 두고, LivingEntity.hurtServer 에서 줄인다)
    // =========================

    /** 치명타 공격이 시작될 때(바닐라가 1.5배를 곱하기 직전). */
    public static void markCrit(Player attacker, Entity target) {
        CRIT.set(new Entity[]{attacker, target});
    }

    /** 공격이 끝나면 지운다. */
    public static void clearCrit() {
        CRIT.remove();
    }

    /** 맞는 쪽이 돌머리를 쓰고 있고 이 피해가 치명타면 줄인 값. */
    public static float stoneHead(LivingEntity target, DamageSource source, float amount) {

        int level = level(target, EquipmentSlot.HEAD, SpecialEnchant.STONE_HEAD);
        if (level <= 0 || !criticalHit(target, source)) {
            return amount;
        }
        return (float) (amount * stoneHeadScale(level));
    }

    /** 뛰어서 때린 치명타(공격 중 적어 둔 것) 또는 꽉 당긴 화살. */
    static boolean criticalHit(LivingEntity target, DamageSource source) {

        Entity direct = source.getDirectEntity();
        if (direct instanceof AbstractArrow arrow) {
            return arrow.isCritArrow();
        }
        Entity[] crit = CRIT.get();
        return crit != null && direct instanceof Player && crit[0] == direct && crit[1] == target;
    }

    // =========================
    // AI 어시스트 (0.5초마다)
    // =========================

    /** 강한 몬스터인지 — 적대적이고 최대 체력 40 이상. */
    public static boolean strong(Mob mob) {
        return mob instanceof Enemy && mob.getMaxHealth() >= ASSIST_STRONG_HEALTH;
    }

    /** 새로 노리는 강한 몬스터가 있으면 알리고 그 글을 돌려준다(시험이 본다). 없으면 null. */
    public static String watch(ServerPlayer player) {

        UUID id = player.getUUID();
        if (level(player, EquipmentSlot.HEAD, SpecialEnchant.AI_ASSIST) <= 0 || player.isSpectator()) {
            WATCHED.remove(id);
            return null;
        }

        List<Mob> hunters = new ArrayList<>(player.level().getEntitiesOfClass(Mob.class,
                player.getBoundingBox().inflate(ASSIST_RANGE),
                mob -> mob.isAlive() && strong(mob) && mob.getTarget() == player
                        && mob.distanceToSqr(player) <= ASSIST_RANGE * ASSIST_RANGE));

        Set<UUID> known = WATCHED.getOrDefault(id, Set.of());
        List<Mob> fresh = new ArrayList<>();
        Set<UUID> now = new HashSet<>();
        for (Mob mob : hunters) {
            now.add(mob.getUUID());
            if (!known.contains(mob.getUUID())) {
                fresh.add(mob);
            }
        }
        WATCHED.put(id, now);

        int tick = player.level().getServer().getTickCount();
        Integer last = LAST_ALERT.get(id);
        if (fresh.isEmpty() || (last != null && tick - last < ASSIST_COOLDOWN && tick >= last)) {
            return null;
        }
        LAST_ALERT.put(id, tick);

        fresh.sort(Comparator.comparingDouble(mob -> mob.distanceToSqr(player)));
        Mob nearest = fresh.get(0);
        String where = direction(player, nearest.getX(), nearest.getY(), nearest.getZ());
        int blocks = (int) Math.round(Math.sqrt(nearest.distanceToSqr(player)));

        Component message = Component.literal("⚠ ").withStyle(ChatFormatting.RED)
                .append(nearest.getName().copy().withStyle(ChatFormatting.GOLD))
                .append(Component.literal(fresh.size() > 1 ? " 외 " + (fresh.size() - 1) + "마리" : "").withStyle(ChatFormatting.GOLD))
                .append(Component.literal(" 노림 · " + where + " " + blocks + "칸").withStyle(ChatFormatting.YELLOW));
        player.sendOverlayMessage(message);
        // 몬스터 자리에서 나는 소리 — 귀로도 방향을 안다. 멀어도 들리게 크게(소리 거리 = 16 × 크기).
        player.connection.send(new ClientboundSoundPacket(SoundEvents.NOTE_BLOCK_BELL, SoundSource.HOSTILE,
                nearest.getX(), nearest.getEyeY(), nearest.getZ(), 3.0f, 1.4f, player.getRandom().nextLong()));

        return message.getString();
    }

    /** 내가 보는 쪽 기준으로 그 자리가 어디인지 — "↙ 왼쪽 뒤", 높이가 4칸 넘게 다르면 " · 위"/" · 아래". */
    public static String direction(LivingEntity viewer, double x, double y, double z) {

        double dx = x - viewer.getX();
        double dz = z - viewer.getZ();
        // 바닐라 방향: 0 = 남(+Z), 90 = 서(-X) — 오른쪽으로 돌수록 커진다
        float toward = (float) (Mth.atan2(-dx, dz) * Mth.RAD_TO_DEG);
        float relative = Mth.wrapDegrees(toward - viewer.getYRot());

        String side;
        if (relative >= -22.5f && relative < 22.5f) {
            side = "↑ 앞";
        } else if (relative >= 22.5f && relative < 67.5f) {
            side = "↗ 오른쪽 앞";
        } else if (relative >= 67.5f && relative < 112.5f) {
            side = "→ 오른쪽";
        } else if (relative >= 112.5f && relative < 157.5f) {
            side = "↘ 오른쪽 뒤";
        } else if (relative >= -67.5f && relative < -22.5f) {
            side = "↖ 왼쪽 앞";
        } else if (relative >= -112.5f && relative < -67.5f) {
            side = "← 왼쪽";
        } else if (relative >= -157.5f && relative < -112.5f) {
            side = "↙ 왼쪽 뒤";
        } else {
            side = "↓ 뒤";
        }

        double dy = y - viewer.getY();
        return dy > 4 ? side + " · 위" : dy < -4 ? side + " · 아래" : side;
    }

    /** 시험용 — 알린 기록을 지운다. */
    public static void resetWatchForTest(ServerPlayer player) {
        WATCHED.remove(player.getUUID());
        LAST_ALERT.remove(player.getUUID());
    }

    // =========================
    // 더욱 단단하게 · 신속한 접근 (매 틱 — 붙은 값이 맞으면 아무것도 안 한다)
    // =========================

    public static void attributes(ServerPlayer player) {

        boolean arena = PvpArena.inWorld(player.level());
        int sturdy = arena ? 0 : level(player, EquipmentSlot.CHEST, SpecialEnchant.STURDY);
        int swift = arena ? 0 : level(player, EquipmentSlot.FEET, SpecialEnchant.SWIFT_APPROACH);

        modifier(player, Attributes.MAX_HEALTH, STURDY_HEALTH_ID, sturdyHealth(sturdy), true);
        modifier(player, Attributes.MOVEMENT_SPEED, STURDY_SLOW_ID, -speedValue(sturdySlow(sturdy)), false);
        modifier(player, Attributes.MOVEMENT_SPEED, SWIFT_ID, speedValue(swiftBonus(swift)), false);
    }

    /** 더하기 하나를 원하는 값으로 — 0 이면 뗀다. */
    private static void modifier(ServerPlayer player, Holder<Attribute> attribute, Identifier id, double want, boolean saved) {

        AttributeInstance instance = player.getAttribute(attribute);
        if (instance == null) {
            return;
        }
        AttributeModifier now = instance.getModifier(id);
        if (want == 0) {
            if (now != null) {
                instance.removeModifier(id);
            }
            return;
        }
        if (now != null && now.amount() == want) {
            return;
        }
        AttributeModifier next = new AttributeModifier(id, want, AttributeModifier.Operation.ADD_VALUE);
        if (saved) {
            instance.addOrReplacePermanentModifier(next);
        } else {
            instance.addOrUpdateTransientModifier(next);
        }
    }

    // =========================
    // 재빠른 몸놀림 (믹스인 — LivingEntity 사다리 움직임, 클라이언트 · 서버 공용)
    // =========================

    /**
     * 오를 때 바닐라가 세로 속도를 0.2 로 맞춘다. 다음 틱에 중력(0.08)을 빼고 움직이므로 실제로 오르는 빠르기는 (0.2 - 0.08)
     * 이다 — 그 몫에 배수를 곱해야 "오르는 속도 +25%" 가 된다.
     */
    public static double climbUp(LivingEntity entity, double up) {

        double scale = nimbleScale(level(entity, EquipmentSlot.LEGS, SpecialEnchant.NIMBLE));
        if (scale <= 1.0 || !entity.onClimbable()) {
            return up;
        }
        double gravity = entity.getGravity();
        return gravity + (up - gravity) * scale;
    }

    /** 내려갈 때 바닐라가 막는 가장 빠른 속도(-0.15)를 배수만큼 넓힌다. */
    public static double climbDown(LivingEntity entity, double floor) {
        return floor * nimbleScale(level(entity, EquipmentSlot.LEGS, SpecialEnchant.NIMBLE));
    }

    // =========================
    // 물살 (0.5초마다)
    // =========================

    /** 머리까지 잠겨 있으면 돌고래의 가호 I 을 2초로 채운다. 걸었으면 true. */
    public static boolean current(ServerPlayer player) {

        if (level(player, EquipmentSlot.LEGS, SpecialEnchant.CURRENT) <= 0 || !player.isUnderWater()) {
            return false;
        }
        return player.addEffect(new MobEffectInstance(MobEffects.DOLPHINS_GRACE, 40, 0, true, false, true));
    }

    // =========================
    // 농사꾼의 감각 (믹스인 — FarmlandBlock.fallOn)
    // =========================

    /** 이 엔티티가 밟아도 밭이 그대로인지. */
    public static boolean farmerSense(Entity entity) {
        return entity instanceof LivingEntity living && level(living, EquipmentSlot.FEET, SpecialEnchant.FARMER_SENSE) > 0;
    }
}
