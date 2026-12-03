package kr.servermod.story;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.entity.projectile.arrow.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * 불화살 비(3장 「그믐」, 12-03) — 장 파일 단계 {@code "volley"}({@link StoryChapter.Volley}). 우리가 막 떠난 3번 캠프에 까마귀단의
 * 불화살이 쏟아지는 걸 능선에서 돌아본다. 화살은 과녁 위 높은 곳에서 비스듬히 내리꽂히고(멀리서 불꼬리가 보이게), 첫 화살이 닿을 즈음
 * ignite 의 모닥불을 켜고 burn 초 동안 과녁 둘레에 불꽃 · 큰 연기 · 튀는 불똥을 피운다. 입자는 거리 제한 없이(능선에서 40칸 넘게 떨어져 본다).
 *
 * <p>한 판 월드의 한 단계에 한 번만 — 여럿이 같은 단계에 들어와도 다시 쏘지 않는다({@link #fire} 가 false).
 */
public final class StoryVolley {

    /** 화살이 떨어지기 시작하는 높이(과녁 위). */
    static final double HEIGHT = 26;
    /** 화살이 퍼지는 반지름(과녁 둘레). */
    static final double SPREAD = 3.5;
    /** 첫 화살이 닿기까지(틱) — 이때 모닥불을 켜고 불길을 피운다. */
    static final int LAND_TICKS = 22;
    /** 떨어진 화살은 이만큼 뒤 치운다(주워 갈 수도 없고, 판에 쌓이지 않게). */
    static final int ARROW_LIFE = 20 * 30;

    private static final class Running {
        final ServerLevel level;
        final StoryChapter.Volley volley;
        int age;
        int shot;
        final List<Arrow> arrows = new ArrayList<>();

        Running(ServerLevel level, StoryChapter.Volley volley) {
            this.level = level;
            this.volley = volley;
        }
    }

    private static final List<Running> RUNNING = new ArrayList<>();
    /** 판 월드 · 단계마다 쏜 때(게임 틱) — 같은 단계에서 다시 쏘지 않게. */
    private static final Map<String, Long> FIRED = new HashMap<>();

    private StoryVolley() {
    }

    /** 단계가 시작됐다 — 이 판 월드에서 이 단계의 비를 아직 안 쏟았으면 시작한다. 시작했으면 true. */
    public static boolean fire(ServerLevel level, int chapter, int step, StoryChapter.Volley volley) {
        if (volley == null || level == null) {
            return false;
        }
        String key = level.dimension().identifier() + "#" + chapter + "#" + step;
        if (FIRED.containsKey(key)) {
            return false;
        }
        FIRED.put(key, level.getGameTime());
        RUNNING.add(new Running(level, volley));
        return true;
    }

    /** 판이 닫혔다 — 그 판의 기록을 잊는다(다시 열면 처음부터). */
    public static void forget(ServerLevel level) {
        String prefix = level.dimension().identifier() + "#";
        FIRED.keySet().removeIf(key -> key.startsWith(prefix));
        RUNNING.removeIf(run -> run.level == level);
    }

    /** 매 틱 — 화살을 나눠 쏘고, 불길을 피우고, 다 탄 비는 치운다. */
    public static void tick() {
        Iterator<Running> it = RUNNING.iterator();
        while (it.hasNext()) {
            Running run = it.next();
            if (!step(run)) {
                it.remove();
            }
        }
    }

    /** 한 틱. 끝났으면 false. */
    private static boolean step(Running run) {
        StoryChapter.Volley v = run.volley;
        ServerLevel level = run.level;
        RandomSource random = level.getRandom();
        int age = run.age++;

        // 화살 — ticks 동안 count 개를 고르게
        int due = v.ticks() <= 0 ? v.count() : Math.min(v.count(), (int) Math.ceil((age + 1) * (double) v.count() / v.ticks()));
        while (run.shot < due) {
            run.arrows.add(shoot(level, v.target(), random));
            run.shot++;
        }

        // 첫 화살이 닿을 즈음 — 모닥불을 켜고 불길 소리
        if (age == LAND_TICKS) {
            for (BlockPos pos : v.ignite()) {
                BlockState state = level.getBlockState(pos);
                if (state.hasProperty(CampfireBlock.LIT)) {
                    level.setBlockAndUpdate(pos, state.setValue(CampfireBlock.LIT, true));
                }
            }
            level.playSound(null, v.target().x, v.target().y, v.target().z, SoundEvents.BLAZE_SHOOT, SoundSource.HOSTILE, 3.0f, 0.6f);
        }

        // 불길 — burn 초 동안 4틱마다 불꽃 · 큰 연기 · 불똥, 1초마다 타는 소리
        int burnEnd = LAND_TICKS + v.burn() * 20;
        if (age >= LAND_TICKS && age < burnEnd && age % 4 == 0) {
            Vec3 t = v.target();
            level.sendParticles(ParticleTypes.FLAME, true, true, t.x, t.y + 0.8, t.z, 14, 1.6, 0.8, 1.6, 0.03);
            level.sendParticles(ParticleTypes.LARGE_SMOKE, true, true, t.x, t.y + 1.6, t.z, 6, 1.4, 0.8, 1.4, 0.02);
            level.sendParticles(ParticleTypes.LAVA, true, true, t.x, t.y + 0.5, t.z, 2, 1.2, 0.3, 1.2, 0.0);
            if (age % 20 == 0) {
                level.playSound(null, t.x, t.y, t.z, SoundEvents.FIRE_AMBIENT, SoundSource.BLOCKS, 2.5f, 0.8f + random.nextFloat() * 0.3f);
            }
        }

        // 화살 불꼬리 — 비 · 눈이 오는 곳이면 화살이 쏜 다음 틱에 꺼진다(바닐라 화살은 비를 맞으면 불이 꺼짐). 불길이 타는 동안은
        // 물에 빠진 게 아니면 다시 붙인다(땅에 꽂힌 화살도 그동안 탄다)
        if (age < burnEnd) {
            for (Arrow arrow : run.arrows) {
                if (!arrow.isRemoved() && !arrow.isInWater() && arrow.getRemainingFireTicks() < 20) {
                    arrow.igniteForTicks(40);
                }
            }
        }

        // 떨어진 화살 치우기
        if (age >= ARROW_LIFE) {
            run.arrows.forEach(arrow -> {
                if (!arrow.isRemoved()) {
                    arrow.discard();
                }
            });
            run.arrows.clear();
        }
        return age < Math.max(burnEnd, ARROW_LIFE);
    }

    /** 과녁 위 높은 곳에서 과녁 둘레로 비스듬히 내리꽂는 불화살 하나. */
    private static Arrow shoot(ServerLevel level, Vec3 target, RandomSource random) {
        double tx = target.x + (random.nextDouble() * 2 - 1) * SPREAD;
        double tz = target.z + (random.nextDouble() * 2 - 1) * SPREAD;
        // 동쪽 아래(까마귀단이 올라오는 큰길 쪽)에서 쏘아 올린 것처럼 — 위쪽 동쪽에서 출발해 과녁으로
        double sx = tx + 10 + random.nextDouble() * 4;
        double sy = target.y + HEIGHT;
        double sz = tz + (random.nextDouble() * 2 - 1) * 3;
        Arrow arrow = new Arrow(level, sx, sy, sz, new ItemStack(Items.ARROW), null);
        arrow.pickup = AbstractArrow.Pickup.DISALLOWED;
        arrow.igniteForSeconds(60);
        arrow.setBaseDamage(0.5);
        Vec3 dir = new Vec3(tx - sx, target.y - sy, tz - sz).normalize();
        arrow.shoot(dir.x, dir.y, dir.z, 1.6f, 0.0f);
        arrow.addTag(StoryManager.TAG_VOLLEY);
        level.addFreshEntity(arrow);
        return arrow;
    }

    /** 시험용 — 지금 쏟아지는 비 수. */
    public static int runningForTest() {
        return RUNNING.size();
    }

    /** 시험용 — 쏜 기록을 모두 잊는다. */
    public static void resetForTest() {
        RUNNING.clear();
        FIRED.clear();
    }
}
