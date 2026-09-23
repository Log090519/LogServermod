package kr.servermod.cosmetic;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

/**
 * 발자국 부적이 남기는 파티클 종류.
 *
 * <p>전부 추가 설정이 필요 없는 바닐라 파티클(SimpleParticleType)이라 클라이언트가 따로
 * 알 것이 없다. 파티클마다 움직임이 달라서 뿌리는 높이·퍼짐을 따로 맞췄다 — 하트는 위로
 * 떠오르니 발목쯤에서, 벚꽃잎은 떨어지니 조금 높이서, 불꽃은 땅에 붙여서.
 *
 * <p>{@link #id} 는 부적에 저장되는 값이다. 한 번 배포한 뒤로는 바꾸지 말 것 — 바꾸면
 * 이미 설정해둔 부적이 기본값(하트)으로 돌아간다.
 */
public enum FootstepEffect {

    HEART("heart", "하트", ParticleTypes.HEART, Items.POPPY, 0.3, 0.12, 0.0, 1),
    NOTE("note", "음표", ParticleTypes.NOTE, Items.NOTE_BLOCK, 0.3, 0.15, 1.0, 1),
    CHERRY("cherry", "벚꽃잎", ParticleTypes.CHERRY_LEAVES, Items.PINK_PETALS, 0.5, 0.25, 0.0, 1),
    SPARKLE("sparkle", "반짝이", ParticleTypes.HAPPY_VILLAGER, Items.EMERALD, 0.1, 0.2, 0.0, 2),
    SNOW("snow", "눈송이", ParticleTypes.SNOWFLAKE, Items.SNOWBALL, 0.3, 0.15, 0.01, 1),
    FLAME("flame", "불꽃", ParticleTypes.FLAME, Items.BLAZE_POWDER, 0.05, 0.1, 0.005, 1),
    SOUL("soul", "영혼 불꽃", ParticleTypes.SOUL_FIRE_FLAME, Items.SOUL_TORCH, 0.05, 0.1, 0.005, 1),
    STAR("star", "별빛", ParticleTypes.END_ROD, Items.END_ROD, 0.1, 0.1, 0.01, 1),
    FIREFLY("firefly", "반딧불", ParticleTypes.FIREFLY, Items.FIREFLY_BUSH, 0.25, 0.2, 0.0, 1);

    private final String id;
    private final String displayName;
    private final SimpleParticleType particle;
    private final Item icon;
    private final double height;
    private final double spread;
    private final double speed;
    private final int count;

    FootstepEffect(String id, String displayName, SimpleParticleType particle, Item icon,
                   double height, double spread, double speed, int count) {
        this.id = id;
        this.displayName = displayName;
        this.particle = particle;
        this.icon = icon;
        this.height = height;
        this.spread = spread;
        this.speed = speed;
        this.count = count;
    }

    public String id() {
        return id;
    }

    public String displayName() {
        return displayName;
    }

    public Item icon() {
        return icon;
    }

    /** 걸음 한 번. 근처 모든 플레이어에게 보인다. */
    public void step(ServerLevel level, Vec3 feet) {
        level.sendParticles(particle, feet.x, feet.y + height, feet.z,
                count, spread, spread * 0.3, spread, speed);
    }

    /** 설정 창에서 골랐을 때 바로 보여주는 한 움큼. */
    public void burst(ServerLevel level, Vec3 feet) {
        level.sendParticles(particle, feet.x, feet.y + height, feet.z,
                10, 0.4, 0.2, 0.4, speed);
    }

    /** 저장된 값이 없거나 모르는 값이면 하트. */
    public static FootstepEffect byId(String id) {

        for (FootstepEffect effect : values()) {
            if (effect.id.equals(id)) {
                return effect;
            }
        }

        return HEART;
    }
}
