package kr.servermod.cosmetic;

import kr.servermod.ServerMod;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * 무기 겉모습(10-24 사용자 — PVP 코인으로 사는 해금형, 결투 장비엔 자동, 본서버 내 무기에도 입혔다 벗겼다).
 * 겉모습은 아이템의 {@code item_model} 만 바꾼다 — 성능은 그대로이고 남에게 줘도 따라간다. 그림과 움직이는 프레임은
 * {@code tools/weaponskins/draw.py}.
 *
 * <p>겉모습마다 효과(10-24 사용자 "이펙트 같은 걸 추가할 수 있으면"): 그 무기로 때리면 맞은 자리에 터지고(검 · 활 둘 다),
 * 그 활로 쏜 화살은 날아가는 동안 꼬리를 남긴다. 눈높이에서 도는 파티클이 아니라 맞은 자리 · 화살 자리에만 나온다.
 */
public enum WeaponSkin {

    FROST("frost", "서리", ParticleTypes.SNOWFLAKE, ParticleTypes.ITEM_SNOWBALL, ParticleTypes.SNOWFLAKE),
    CHERRY("cherry", "벚꽃", ParticleTypes.CHERRY_LEAVES, ParticleTypes.CHERRY_LEAVES, ParticleTypes.CHERRY_LEAVES),
    LAVA("lava", "용암", ParticleTypes.FLAME, ParticleTypes.LAVA, ParticleTypes.FLAME),
    // 하얀 재는 하늘을 배경으로 안 보여서 꼬리도 뼈 부스러기로. 11-18 다시 그리며 해골 눈의 영혼불에 맞춰 맞은 자리에 영혼불도
    BONE("bone", "해골", new BlockParticleOption(ParticleTypes.BLOCK, Blocks.BONE_BLOCK.defaultBlockState()),
            ParticleTypes.SOUL_FIRE_FLAME, new BlockParticleOption(ParticleTypes.BLOCK, Blocks.BONE_BLOCK.defaultBlockState()));

    private final String id;
    private final String displayName;
    private final ParticleOptions burst;
    private final ParticleOptions extra;
    private final ParticleOptions trail;

    /** 날아가는 중인 겉모습 화살 — 꽂히거나 없어지면 뺀다. */
    private static final Map<AbstractArrow, WeaponSkin> FLYING = new HashMap<>();

    WeaponSkin(String id, String displayName, ParticleOptions burst, ParticleOptions extra, ParticleOptions trail) {
        this.id = id;
        this.displayName = displayName;
        this.burst = burst;
        this.extra = extra;
        this.trail = trail;
    }

    public String id() {
        return id;
    }

    public String displayName() {
        return displayName;
    }

    /** 검이면 {@code log_servermod:skin/<id>_sword}, 활이면 {@code ..._bow}. */
    public Identifier model(boolean bow) {
        return Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "skin/" + id + (bow ? "_bow" : "_sword"));
    }

    /** 이 아이템이 입은 겉모습. 안 입었으면 null. */
    public static WeaponSkin of(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return null;
        }
        Identifier model = stack.get(DataComponents.ITEM_MODEL);
        if (model == null || !model.getNamespace().equals(ServerMod.MOD_ID) || !model.getPath().startsWith("skin/")) {
            return null;
        }
        String rest = model.getPath().substring("skin/".length());
        for (WeaponSkin each : values()) {
            if (rest.startsWith(each.id + "_")) {
                return each;
            }
        }
        return null;
    }

    // =========================
    // 효과
    // =========================

    /** 맞은 자리(몸 가운데쯤)에 한 번 터진다. */
    public void burst(ServerLevel level, Entity target) {
        double y = target.getY(0.6);
        level.sendParticles(burst, target.getX(), y, target.getZ(), 12, 0.3, 0.35, 0.3, 0.05);
        level.sendParticles(extra, target.getX(), y, target.getZ(), 4, 0.25, 0.3, 0.25, 0.02);
    }

    /** 겉모습 활로 쏜 화살이면 꼬리를 단다. */
    public static void track(AbstractArrow arrow) {
        WeaponSkin skin = of(arrow.getWeaponItem());
        if (skin != null) {
            FLYING.put(arrow, skin);
        }
    }

    /** 날아가는 화살마다 한 점 — 꽂혀서 멈췄거나 없어졌으면 그만. */
    public static void tickTrails() {
        for (Iterator<Map.Entry<AbstractArrow, WeaponSkin>> it = FLYING.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<AbstractArrow, WeaponSkin> entry = it.next();
            AbstractArrow arrow = entry.getKey();
            boolean stopped = arrow.getX() == arrow.xo && arrow.getY() == arrow.yo && arrow.getZ() == arrow.zo;
            if (arrow.isRemoved() || stopped || !(arrow.level() instanceof ServerLevel level)) {
                it.remove();
                continue;
            }
            // 막 나간 화살은 쏜 사람 눈앞이다 — 처음 몇 틱은 꼬리를 안 남긴다(1인칭 화면을 가린다)
            if (arrow.tickCount < 4) {
                continue;
            }
            level.sendParticles(entry.getValue().trail, arrow.getX(), arrow.getY(), arrow.getZ(), 1, 0.02, 0.02, 0.02, 0);
        }
    }

    public static void register() {

        // 맞았을 때 — 화살이면 쏜 활, 직접 때렸으면 든 무기의 겉모습
        ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, baseDamage, damageTaken, blocked) -> {
            if (damageTaken <= 0 || !(entity.level() instanceof ServerLevel level)) {
                return;
            }
            WeaponSkin skin = null;
            if (source.getDirectEntity() instanceof AbstractArrow arrow) {
                skin = of(arrow.getWeaponItem());
            } else if (source.getDirectEntity() instanceof Player && source.getDirectEntity() == source.getEntity()) {
                skin = of(source.getWeaponItem());
            }
            if (skin != null) {
                skin.burst(level, entity);
            }
        });

        ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
            if (entity instanceof AbstractArrow arrow && arrow.getOwner() instanceof Player) {
                track(arrow);
            }
        });

        ServerTickEvents.END_SERVER_TICK.register(server -> tickTrails());
    }
}
