package kr.servermod.story;

import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 빛기둥 · 오로라(6장 「별우물」 좋은 결말, 12-04) — 장 파일 단계 {@code "glow"}({@link StoryChapter.Glow}).
 * pos 에서 하늘로 하얀 빛 입자 기둥이 서고, 북쪽 하늘에 초록 · 청록 · 보라 빛 물결(오로라)이 천천히 일렁인다. 입자는 거리 제한 없이
 * (구름 아래에서도 보이게). 신호기 빛기둥(단계 set 의 신호기)과 같이 쓴다. 판 월드 · 단계마다 한 번.
 */
public final class StoryGlow {

    /** 기둥 높이(칸) · 오로라 높이 · 북쪽으로 떨어진 거리 · 너비. */
    static final double PILLAR = 90;
    static final double AURORA_Y = 38;
    static final double AURORA_NORTH = 46;
    static final double AURORA_WIDTH = 70;
    private static final int[] COLORS = {0x5CFFB0, 0x3FE0D0, 0x7CFF7A, 0x8A7CFF};

    private static final class Running {
        final ServerLevel level;
        final StoryChapter.Glow glow;
        int age;

        Running(ServerLevel level, StoryChapter.Glow glow) {
            this.level = level;
            this.glow = glow;
        }
    }

    private static final List<Running> RUNNING = new ArrayList<>();
    private static final Set<String> FIRED = new HashSet<>();

    private StoryGlow() {
    }

    /** 단계가 시작됐다 — 이 판 · 단계에서 처음이면 시작. 시작했으면 true. */
    public static boolean fire(ServerLevel level, int chapter, int step, StoryChapter.Glow glow) {
        if (glow == null || level == null || !FIRED.add(level.dimension().identifier() + "#" + chapter + "#" + step)) {
            return false;
        }
        RUNNING.add(new Running(level, glow));
        level.playSound(null, glow.pos(), SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, 2.0f, 0.8f);
        level.playSound(null, glow.pos(), SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.BLOCKS, 2.0f, 0.6f);
        return true;
    }

    public static void tick() {
        RUNNING.removeIf(run -> {
            if (run.age++ >= run.glow.ticks()) {
                return true;
            }
            draw(run);
            return false;
        });
    }

    private static void draw(Running run) {
        ServerLevel level = run.level;
        RandomSource random = level.getRandom();
        double x = run.glow.pos().getX() + 0.5;
        double y = run.glow.pos().getY() + 0.5;
        double z = run.glow.pos().getZ() + 0.5;
        // 기둥 — 처음 40틱은 아래에서 위로 자라 오른다
        double top = PILLAR * Math.min(1.0, (run.age + 1) / 40.0);
        for (int i = 0; i < 6; i++) {
            double h = random.nextDouble() * top;
            level.sendParticles(ParticleTypes.END_ROD, true, true, x, y + h, z, 1, 0.12, 0.2, 0.12, 0.01);
        }
        if (run.age % 6 == 0) {
            level.sendParticles(ParticleTypes.GLOW, true, true, x, y + 1, z, 8, 0.6, 0.4, 0.6, 0.02);
        }
        // 오로라 — 북쪽 하늘에 물결 둘, 천천히 흐른다(3틱마다 그린다)
        if (run.age % 3 != 0 || run.age < 30) {
            return;
        }
        double t = run.age / 20.0;
        for (int band = 0; band < 2; band++) {
            for (double u = -AURORA_WIDTH / 2; u <= AURORA_WIDTH / 2; u += 2.5) {
                double wave = Math.sin(u / 9.0 + t * 0.6 + band * 1.7) * 6 + Math.sin(u / 4.0 - t * 0.9) * 2;
                double ax = x + u;
                double az = z - AURORA_NORTH - band * 10 + wave;
                double ay = y + AURORA_Y + band * 6 + Math.sin(u / 13.0 + t * 0.4) * 3;
                int color = COLORS[(int) Math.floorMod((long) Math.floor(u / 12.0 + band + t * 0.3), COLORS.length)];
                level.sendParticles(new DustParticleOptions(color, 3.0f), true, true, ax, ay + random.nextDouble() * 8, az, 2, 0.6, 2.5, 0.6, 0);
            }
        }
    }

    /** 판이 닫혔다. */
    public static void forget(ServerLevel level) {
        String prefix = level.dimension().identifier() + "#";
        FIRED.removeIf(key -> key.startsWith(prefix));
        RUNNING.removeIf(run -> run.level == level);
    }

    public static int runningForTest() {
        return RUNNING.size();
    }

    public static void resetForTest() {
        RUNNING.clear();
        FIRED.clear();
    }
}
