package kr.servermod.pass;

import net.minecraft.core.particles.DustColorTransitionOptions;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

/**
 * 시즌패스(겨울) 오라 — 걷지 않아도 몸 주위에 늘 떠 있는 파티클. 상점에 없는 종류다.
 *
 * <p>2틱마다 {@link #tick} 이 불린다. {@code age} 는 그때마다 1씩 늘어서, 도는 것들은 이걸
 * 각도로 쓴다. 한 번에 두세 알만 뿌린다 — 열댓 명이 다 켜도 부담이 없게.
 *
 * <p>{@link #id} 는 DB 에 저장된다. 배포한 뒤로는 바꾸지 말 것.
 */
public enum WinterAura implements WinterCosmetic {

    /** 머리 위 작은 눈구름에서 눈이 조금씩 떨어진다. */
    SNOW_CLOUD("snow_cloud", "눈구름", Items.SNOWBALL) {
        @Override
        void tick(ServerLevel level, Vec3 feet, int age) {
            level.sendParticles(new DustParticleOptions(0xF4F8FF, 1.6f),
                    feet.x, feet.y + 2.45, feet.z, 2, 0.3, 0.03, 0.3, 0);

            if (age % 3 == 0) {
                level.sendParticles(ParticleTypes.SNOWFLAKE, feet.x, feet.y + 2.3, feet.z, 1, 0.25, 0, 0.25, 0);
            }
        }
    },

    /** 허리 높이에서 별빛 두 알이 마주 보며 돈다. */
    STAR_RING("star_ring", "별빛 고리", Items.END_ROD) {
        @Override
        void tick(ServerLevel level, Vec3 feet, int age) {
            float angle = age * 0.35f;

            for (int i = 0; i < 2; i++) {
                float a = angle + i * Mth.PI;
                level.sendParticles(ParticleTypes.END_ROD, feet.x + Mth.cos(a) * 0.8, feet.y + 1.0,
                        feet.z + Mth.sin(a) * 0.8, 1, 0, 0, 0, 0);
            }
        }
    },

    /**
     * 허리 아래에서 오로라 빛 세 알이 천천히 돈다. 처음엔 어깨 높이(1.6)였는데 1인칭에서 눈앞을
     * 지나가 시야를 가렸다(10-04 사용자 지적).
     */
    AURORA_BAND("aurora_band", "오로라 띠", Items.PRISMARINE_SHARD) {
        @Override
        void tick(ServerLevel level, Vec3 feet, int age) {
            float angle = age * 0.2f;

            for (int i = 0; i < 3; i++) {
                float a = angle + i * Mth.TWO_PI / 3;
                level.sendParticles(new DustColorTransitionOptions(0x6CFFC4, 0xC48CFF, 1.0f),
                        feet.x + Mth.cos(a) * 0.8, feet.y + 0.6, feet.z + Mth.sin(a) * 0.8, 1, 0, 0.05, 0, 0);
            }
        }
    },

    /** 눈송이가 몸을 감고 나선으로 올라간다. */
    SNOW_SWIRL("snow_swirl", "눈꽃 소용돌이", Items.SNOW_BLOCK) {
        @Override
        void tick(ServerLevel level, Vec3 feet, int age) {
            float angle = age * 0.5f;
            double height = (age % 20) / 10.0;

            level.sendParticles(ParticleTypes.SNOWFLAKE, feet.x + Mth.cos(angle) * 0.6, feet.y + height,
                    feet.z + Mth.sin(angle) * 0.6, 1, 0, 0, 0, 0);
        }
    };

    private final String id;
    private final String displayName;
    private final Item icon;

    WinterAura(String id, String displayName, Item icon) {
        this.id = id;
        this.displayName = displayName;
        this.icon = icon;
    }

    abstract void tick(ServerLevel level, Vec3 feet, int age);

    @Override
    public String id() {
        return id;
    }

    @Override
    public String displayName() {
        return displayName;
    }

    @Override
    public Item icon() {
        return icon;
    }

    @Override
    public void preview(ServerLevel level, Vec3 feet) {
        for (int age = 0; age < 20; age++) {
            tick(level, feet, age);
        }
    }

    public static WinterAura byId(String id) {
        for (WinterAura aura : values()) {
            if (aura.id.equals(id)) {
                return aura;
            }
        }
        return null;
    }
}
