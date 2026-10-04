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

    STARDUST("stardust", "별가루", Items.GLOWSTONE_DUST) {
        @Override
        ParticleOptions particle(RandomSource random) {
            return new DustParticleOptions(random.nextBoolean() ? 0xFFF2A8 : 0xFFFFFF, 0.6f);
        }
    },

    AURORA("aurora", "오로라 빛", Items.PRISMARINE_CRYSTALS) {
        @Override
        ParticleOptions particle(RandomSource random) {
            return new DustColorTransitionOptions(0x6CFFC4, 0xC48CFF, 0.9f);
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

    /** 걸음 한 번 — 발목 높이에 서너 알. */
    void step(ServerLevel level, Vec3 feet) {
        for (int i = 0; i < 3; i++) {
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
