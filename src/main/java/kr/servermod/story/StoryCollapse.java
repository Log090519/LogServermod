package kr.servermod.story;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;

/**
 * 무너지는 굴(4장 「끊어진 다리」 끝, 12-03) — 장 파일 단계 {@code "collapse"}({@link StoryChapter.Collapse}). 막 빠져나온 바위 틈이
 * 위층부터 무너져 메워진다. 한겨울은 그 너머에 남는다.
 *
 * <p>from ~ to 상자를 맨 위층부터 한 층씩 ticks 동안 고르게 메운다. 층마다 돌 부서지는 소리 · 먼지, 처음엔 우르릉. 메울 칸에 사람이 서
 * 있으면 safe 자리로 옮기고 메운다(갇혀 숨 막히지 않게). 판 월드 · 단계마다 한 번만.
 */
public final class StoryCollapse {

    private static final class Running {
        final ServerLevel level;
        final StoryChapter.Collapse collapse;
        final BlockState state;
        int age;
        int layersDone;

        Running(ServerLevel level, StoryChapter.Collapse collapse) {
            this.level = level;
            this.collapse = collapse;
            this.state = StoryManager.propState(collapse.block());
        }

        int top() {
            return Math.max(collapse.from().getY(), collapse.to().getY());
        }

        int bottom() {
            return Math.min(collapse.from().getY(), collapse.to().getY());
        }
    }

    private static final List<Running> RUNNING = new ArrayList<>();
    private static final Set<String> FIRED = new HashSet<>();

    private StoryCollapse() {
    }

    /** 단계가 시작됐다 — 이 판에서 이 단계의 굴이 아직 안 무너졌으면 무너뜨리기 시작. 시작했으면 true. */
    public static boolean fire(ServerLevel level, int chapter, int step, StoryChapter.Collapse collapse) {
        if (collapse == null || level == null || !FIRED.add(level.dimension().identifier() + "#" + chapter + "#" + step)) {
            return false;
        }
        Running run = new Running(level, collapse);
        RUNNING.add(run);
        Vec3 middle = middle(collapse);
        level.playSound(null, middle.x, middle.y, middle.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.BLOCKS, 1.2f, 0.45f);
        level.playSound(null, middle.x, middle.y, middle.z, SoundEvents.WARDEN_DIG, SoundSource.BLOCKS, 3.0f, 0.6f);
        return true;
    }

    /** 매 틱 — 차례가 온 층을 메운다. */
    public static void tick() {
        Iterator<Running> it = RUNNING.iterator();
        while (it.hasNext()) {
            Running run = it.next();
            int layers = run.top() - run.bottom() + 1;
            int due = run.collapse.ticks() <= 0 ? layers
                    : Math.min(layers, (int) Math.ceil((run.age + 1) * (double) layers / run.collapse.ticks()));
            run.age++;
            while (run.layersDone < due) {
                fill(run, run.top() - run.layersDone);
                run.layersDone++;
            }
            if (run.layersDone >= layers) {
                Vec3 middle = middle(run.collapse);
                run.level.playSound(null, middle.x, middle.y, middle.z, SoundEvents.GRAVEL_BREAK, SoundSource.BLOCKS, 2.5f, 0.5f);
                it.remove();
            }
        }
    }

    /** 한 층을 메운다 — 그 층에 선 사람은 먼저 safe 로. */
    private static void fill(Running run, int y) {
        StoryChapter.Collapse c = run.collapse;
        int x0 = Math.min(c.from().getX(), c.to().getX());
        int x1 = Math.max(c.from().getX(), c.to().getX());
        int z0 = Math.min(c.from().getZ(), c.to().getZ());
        int z1 = Math.max(c.from().getZ(), c.to().getZ());
        AABB layer = new AABB(x0, y, z0, x1 + 1, y + 1, z1 + 1);
        for (ServerPlayer player : run.level.getEntitiesOfClass(ServerPlayer.class, layer)) {
            StoryChapter.Warp safe = c.safe();
            if (safe != null) {
                player.teleport(new TeleportTransition(run.level, new Vec3(safe.x(), safe.y(), safe.z()), Vec3.ZERO, safe.yaw(), 0F,
                        TeleportTransition.DO_NOTHING));
            }
        }
        for (int x = x0; x <= x1; x++) {
            for (int z = z0; z <= z1; z++) {
                run.level.setBlockAndUpdate(new BlockPos(x, y, z), run.state);
            }
        }
        run.level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, run.state), true, true, (x0 + x1 + 1) / 2.0, y + 0.5,
                (z0 + z1 + 1) / 2.0, 30, (x1 - x0 + 1) / 2.0, 0.4, (z1 - z0 + 1) / 2.0, 0.1);
        run.level.sendParticles(ParticleTypes.POOF, true, true, (x0 + x1 + 1) / 2.0, y + 0.5, (z0 + z1 + 1) / 2.0, 8,
                (x1 - x0 + 1) / 2.0, 0.4, (z1 - z0 + 1) / 2.0, 0.02);
        run.level.playSound(null, (x0 + x1 + 1) / 2.0, y + 0.5, (z0 + z1 + 1) / 2.0, SoundEvents.STONE_BREAK, SoundSource.BLOCKS, 1.5f, 0.6f);
    }

    private static Vec3 middle(StoryChapter.Collapse c) {
        return new Vec3((c.from().getX() + c.to().getX() + 1) / 2.0, (c.from().getY() + c.to().getY() + 1) / 2.0,
                (c.from().getZ() + c.to().getZ() + 1) / 2.0);
    }

    /** 판이 닫혔다 — 그 판의 기록을 잊는다. */
    public static void forget(ServerLevel level) {
        String prefix = level.dimension().identifier() + "#";
        FIRED.removeIf(key -> key.startsWith(prefix));
        RUNNING.removeIf(run -> run.level == level);
    }

    /** 시험용 — 무너지는 중인 굴 수. */
    public static int runningForTest() {
        return RUNNING.size();
    }

    /** 시험용 — 모두 잊는다. */
    public static void resetForTest() {
        RUNNING.clear();
        FIRED.clear();
    }
}
