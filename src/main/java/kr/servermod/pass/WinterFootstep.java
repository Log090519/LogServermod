package kr.servermod.pass;

import net.minecraft.core.particles.DustColorTransitionOptions;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

/**
 * 시즌패스(겨울) 발자국. 상점 발자국 부적과 겹치지 않게 전부 색 먼지로 만들었다 — 바닐라
 * 단순 파티클은 상점 부적이 이미 거의 다 쓴다.
 *
 * <p>{@link #id} 는 DB 에 저장된다. 배포한 뒤로는 바꾸지 말 것.
 */
public enum WinterFootstep implements WinterCosmetic {

    /** 처음엔 크기 0.6 이었는데 너무 작다는 말을 듣고 키웠다(10-04). */
    STARDUST("stardust", "별가루", Items.GLOWSTONE_DUST) {
        @Override
        ParticleOptions particle(RandomSource random) {
            int[] colors = {0xFFF2A8, 0xFFFFFF, 0xFFD966};
            return new DustParticleOptions(colors[random.nextInt(colors.length)], 1.2f);
        }
    },

    /**
     * 주황·노랑 불티. 원래 이 자리는 "오로라 빛"이었는데 오로라가 이름 색·오라·입장 연출에 이미 있어서
     * 재탕이라는 말을 듣고 바꿨다(10-04). 상점 부적의 "불꽃"(FLAME)과 겹치지 않게 색 먼지로만.
     */
    EMBER("ember", "모닥불 불씨", Items.CAMPFIRE) {
        @Override
        ParticleOptions particle(RandomSource random) {
            return new DustParticleOptions(random.nextBoolean() ? 0xFF8A3D : 0xFFC94D, 0.8f);
        }
    },

    ICE("ice", "얼음 결정", Items.BLUE_ICE) {
        @Override
        ParticleOptions particle(RandomSource random) {
            return new DustColorTransitionOptions(0xFFFFFF, 0x8FD3FF, 0.7f);
        }
    },

    CHRISTMAS("christmas", "크리스마스 반짝이", Items.SWEET_BERRIES) {
        @Override
        ParticleOptions particle(RandomSource random) {
            return new DustParticleOptions(random.nextBoolean() ? 0xFF4A4A : 0x4ADB5A, 0.8f);
        }
    };

    private final String id;
    private final String displayName;
    private final Item icon;

    WinterFootstep(String id, String displayName, Item icon) {
        this.id = id;
        this.displayName = displayName;
        this.icon = icon;
    }

    abstract ParticleOptions particle(RandomSource random);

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

    /** 걸음 한 번 — 발목 높이에 네 알. */
    void step(ServerLevel level, Vec3 feet) {
        for (int i = 0; i < 4; i++) {
            level.sendParticles(particle(level.getRandom()), feet.x, feet.y + 0.15, feet.z, 1, 0.15, 0.05, 0.15, 0);
        }
    }

    @Override
    public void preview(ServerLevel level, Vec3 feet) {
        for (int i = 0; i < 12; i++) {
            level.sendParticles(particle(level.getRandom()), feet.x, feet.y + 0.2, feet.z, 1, 0.4, 0.1, 0.4, 0);
        }
    }

    public static WinterFootstep byId(String id) {
        for (WinterFootstep effect : values()) {
            if (effect.id.equals(id)) {
                return effect;
            }
        }
        return null;
    }
}
