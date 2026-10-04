package kr.servermod.pass;

import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.DustColorTransitionOptions;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

/**
 * 시즌패스(겨울) 입장 연출 — 접속하면 노란 "님이 게임에 참여했습니다" 대신 전용 문구가 모두에게
 * 뜨고, 들어온 자리에 파티클과 소리가 난다. 다른 사람 눈에 가장 잘 띄는 보상이다.
 *
 * <p>{@link #id} 는 DB 에 저장된다. 배포한 뒤로는 바꾸지 말 것.
 */
public enum WinterEntrance implements WinterCosmetic {

    BLIZZARD("blizzard", "눈보라", Items.POWDER_SNOW_BUCKET, ChatFormatting.AQUA,
            "❄ ", "님이 눈보라와 함께 나타났습니다") {
        @Override
        void frame(ServerLevel level, Vec3 feet, int age) {
            level.sendParticles(ParticleTypes.SNOWFLAKE, feet.x, feet.y + 1, feet.z, 80, 1.2, 1.0, 1.2, 0.05);
            level.sendParticles(new DustParticleOptions(0xFFFFFF, 1.5f), feet.x, feet.y + 1, feet.z, 30, 1.0, 0.8, 1.0, 0);
            level.playSound(null, feet.x, feet.y, feet.z, SoundEvents.POWDER_SNOW_BREAK, SoundSource.PLAYERS, 1.0f, 0.8f);
        }
    },

    SLEIGH_BELLS("sleigh_bells", "썰매 종소리", Items.BELL, ChatFormatting.GOLD,
            "♪ 딸랑딸랑, ", "님이 썰매를 타고 도착했습니다") {
        @Override
        void frame(ServerLevel level, Vec3 feet, int age) {
            level.sendParticles(ParticleTypes.NOTE, feet.x, feet.y + 2.2, feet.z, 8, 0.8, 0.3, 0.8, 1);
            level.sendParticles(new DustParticleOptions(0xFFD54F, 1.0f), feet.x, feet.y + 1, feet.z, 30, 0.8, 0.8, 0.8, 0);
            level.playSound(null, feet.x, feet.y, feet.z, SoundEvents.NOTE_BLOCK_BELL.value(), SoundSource.PLAYERS, 1.0f, 1.2f);
            level.playSound(null, feet.x, feet.y, feet.z, SoundEvents.NOTE_BLOCK_BELL.value(), SoundSource.PLAYERS, 1.0f, 1.6f);
        }
    },

    /**
     * 발밑에서 머리 위로 1.5초에 걸쳐 빙글 돌며 올라가는 빛의 막. 아래는 청록, 위로 갈수록 보라.
     * 처음엔 한 번에 터뜨렸는데 아래서부터 자연스럽게 올라가야 한다는 말을 듣고 바꿨다(10-04).
     */
    AURORA("aurora", "오로라", Items.AMETHYST_SHARD, ChatFormatting.LIGHT_PURPLE,
            "✦ 오로라가 빛나며 ", "님이 들어왔습니다") {

        private static final int FRAMES = 30;
        private static final int TEAL = 0x6CFFC4;
        private static final int PURPLE = 0xC48CFF;

        @Override
        int frames() {
            return FRAMES;
        }

        @Override
        void frame(ServerLevel level, Vec3 feet, int age) {

            if (age == 0 || age == FRAMES - 1) {
                level.playSound(null, feet.x, feet.y, feet.z, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS,
                        1.5f, age == 0 ? 0.9f : 1.4f);
            }

            float t = (float) age / (FRAMES - 1);
            int from = mix(TEAL, PURPLE, t);
            int to = mix(TEAL, PURPLE, Math.min(1f, t + 0.25f));

            for (int i = 0; i < 12; i++) {
                float a = i * Mth.TWO_PI / 12 + age * 0.08f;
                level.sendParticles(new DustColorTransitionOptions(from, to, 1.3f),
                        feet.x + Mth.cos(a) * 1.2, feet.y + age * 0.1, feet.z + Mth.sin(a) * 1.2, 1, 0, 0.05, 0, 0);
            }
        }
    },

    SHOOTING_STAR("shooting_star", "별똥별", Items.FIREWORK_STAR, ChatFormatting.YELLOW,
            "★ ", "님이 별똥별을 타고 떨어졌습니다") {
        @Override
        void frame(ServerLevel level, Vec3 feet, int age) {
            for (int i = 0; i < 12; i++) {
                level.sendParticles(ParticleTypes.END_ROD, feet.x + 3 - i * 0.25, feet.y + 6 - i * 0.5, feet.z,
                        1, 0, 0, 0, 0);
            }
            level.sendParticles(ParticleTypes.FIREWORK, feet.x, feet.y + 0.5, feet.z, 40, 0.3, 0.3, 0.3, 0.2);
            level.playSound(null, feet.x, feet.y, feet.z, SoundEvents.FIREWORK_ROCKET_TWINKLE, SoundSource.PLAYERS, 1.0f, 1.0f);
        }
    };

    private final String id;
    private final String displayName;
    private final Item icon;
    private final ChatFormatting color;
    private final String before;
    private final String after;

    WinterEntrance(String id, String displayName, Item icon, ChatFormatting color, String before, String after) {
        this.id = id;
        this.displayName = displayName;
        this.icon = icon;
        this.color = color;
        this.before = before;
        this.after = after;
    }

    /** 몇 틱에 걸쳐 그리는지. 1 이면 한 번에 다 그린다. 여러 틱이면 {@link WinterCosmetics} 가 틱마다 부른다. */
    int frames() {
        return 1;
    }

    /** {@code age} 번째 틱의 그림(0 부터). */
    abstract void frame(ServerLevel level, Vec3 feet, int age);

    /** 한 번에 몰아 그린다 — 틱을 나눠 줄 수 없을 때만. 보통은 {@link WinterCosmetics#play} 를 쓴다. */
    @Override
    public void preview(ServerLevel level, Vec3 feet) {
        for (int age = 0; age < frames(); age++) {
            frame(level, feet, age);
        }
    }

    private static int mix(int a, int b, float t) {
        int r = Math.round(Mth.lerp(t, (a >> 16) & 0xFF, (b >> 16) & 0xFF));
        int g = Math.round(Mth.lerp(t, (a >> 8) & 0xFF, (b >> 8) & 0xFF));
        int bl = Math.round(Mth.lerp(t, a & 0xFF, b & 0xFF));
        return (r << 16) | (g << 8) | bl;
    }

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

    /** 모두에게 보낼 한 줄. {@code name} 은 칭호·이름 색까지 칠해진 이름이다. */
    public Component message(Component name) {
        return Component.literal(before).withStyle(color)
                .append(name)
                .append(Component.literal(after).withStyle(color));
    }

    public static WinterEntrance byId(String id) {
        for (WinterEntrance entrance : values()) {
            if (entrance.id.equals(id)) {
                return entrance;
            }
        }
        return null;
    }
}
