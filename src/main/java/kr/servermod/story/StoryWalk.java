package kr.servermod.story;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;

/**
 * 걸어서 가는 이야기 인물(11-26 사용자 "한겨울이 직접 걸으면서 이동하고, 유저가 그걸 따라가는 식으로 이동하는 방법을 바꿨으면 좋겠음").
 * 장 파일 주민 칸 {@code "walk"}({@link StoryChapter.Walk})가 있는 주민은 앞 단계 자리에 나타나 길을 따라 걸어 자기 자리로 간다.
 *
 * <p>마네킹(사람 모양)은 스스로 움직이지 않으니 매 틱 자리를 옮겨 준다 — 다리 흔드는 모습은 클라이언트가 자리 변화로 그린다.
 * 높이는 그 칸의 땅(눈 한 겹 · 반 블록 포함)에 맞춘다. 판 사람이 대사를 읽는 동안은 출발하지 않고, 뒤처지면 서서 돌아본다.
 */
public final class StoryWalk {

    /**
     * 걷는 중인 몸 하나 — points 는 길 점들(처음 = 지금 자리, 끝 = 주민 자리). hold = 출발 전에 멈춰 서는 점(이음점 — 앞 단계 자리).
     * 앞 단계 길을 덜 걸은 채 단계가 바뀌면 그 남은 길을 앞에 붙이고, 이음점까지는 마저 걸어가 멈춘다(11-27 사용자 "빨간 깃발에서도
     * 한겨울이 멈추지 않고, 먼저 출발해버리는 현상"). 이음점에선 대사를 다 읽고 누가 가까이 와서 잠깐 쉰 뒤에 출발한다.
     */
    private static final class Walking {
        final LivingEntity body;
        final StoryChapter.Npc npc;
        final List<Vec3> points;
        final int hold;
        int next = 1;
        boolean started;
        int pause;

        Walking(LivingEntity body, StoryChapter.Npc npc, List<Vec3> points, int hold) {
            this.body = body;
            this.npc = npc;
            this.points = points;
            this.hold = hold;
        }

        Vec3 end() {
            return points.getLast();
        }
    }

    /** 사람이 이보다 가까우면 뒤처졌다가도 다시 걷는다(멈춘 뒤 바로 다시 걸었다 멈췄다 하지 않게 wait 보다 짧게). */
    private static final double RESUME = 0.7;
    /** 사람이 앞서 있으면 이만큼 빨리 — 도착 자리에서 기다리는 사람을 오래 세워 두지 않게. */
    private static final double CATCH_UP = 1.6;
    /** 이음점에서 출발하려면 누가 이만큼 가까이 와 있어야 한다(일기장을 닫자마자 혼자 떠나지 않게, 11-27). */
    public static final double START_NEAR = 5.0;
    /** 이음점에서 대사를 다 읽고 누가 가까이 온 뒤 이만큼(틱) 쉬었다가 출발. */
    public static final int START_PAUSE = 20;

    private final Map<UUID, Walking> walking = new HashMap<>();
    /** 몸마다 지금 뒤처진 사람을 기다리는 중인지 — 다시 걸을 때 RESUME 기준을 쓴다. */
    private final Map<UUID, Boolean> waitingFor = new HashMap<>();

    /** 걷기를 시작한다 — 몸은 이미 path 첫 점에 서 있다. hold = 출발 전에 멈춰 서는 점의 번호(0 = 지금 자리). */
    void start(LivingEntity body, StoryChapter.Npc npc, List<Vec3> path, int hold) {
        walking.put(body.getUUID(), new Walking(body, npc, new ArrayList<>(path), Math.max(0, Math.min(hold, path.size() - 1))));
    }

    boolean walking(LivingEntity body) {
        return walking.containsKey(body.getUUID());
    }

    /** 걷는 중이면 남은 길(지금 자리 + 아직 안 간 점들, 끝 = 그 주민 자리), 아니면 null — 다음 주민이 이어 걸을 때. */
    List<Vec3> rest(LivingEntity body) {
        Walking w = walking.get(body.getUUID());
        if (w == null) {
            return null;
        }
        List<Vec3> out = new ArrayList<>();
        out.add(body.position());
        out.addAll(w.points.subList(Math.min(w.next, w.points.size()), w.points.size()));
        return out;
    }

    int count() {
        return walking.size();
    }

    /**
     * 매 틱. members = 그 판 월드에 있는 판 사람들, reading = 그 사람이 대사(장면)를 읽는 중인지.
     * 돌려주는 것 = 이번 틱에 도착한 몸(부른 쪽이 제자리 방향 등을 맞춘다).
     */
    List<LivingEntity> tick(Function<ServerLevel, List<ServerPlayer>> members, java.util.function.Predicate<ServerPlayer> reading) {
        List<LivingEntity> arrived = new ArrayList<>();
        for (Iterator<Walking> it = walking.values().iterator(); it.hasNext(); ) {
            Walking w = it.next();
            LivingEntity body = w.body;
            if (body.isRemoved() || !(body.level() instanceof ServerLevel level)) {
                it.remove();
                waitingFor.remove(body.getUUID());
                continue;
            }
            List<ServerPlayer> people = members.apply(level);
            if (people.isEmpty()) {
                continue; // 아무도 없으면 그 자리에서 기다린다
            }
            ServerPlayer near = null;
            double nearDist = Double.MAX_VALUE;
            for (ServerPlayer each : people) {
                double d = each.distanceTo(body);
                if (d < nearDist) {
                    nearDist = d;
                    near = each;
                }
            }
            Vec3 end = w.end();
            double bodyLeft = remaining(w, body.position());
            double personLeft = near.position().distanceTo(end);
            if (!w.started && w.next > w.hold) {
                // 이음점에 서 있다 — 대사를 다 읽고(대사 상자를 읽는 동안 떠나 버리지 않게), 누가 가까이 오거나 앞서 가 있고,
                // 잠깐 쉰 뒤에 출발. 한 번 걷기 시작하면 다음 대사에도 계속 걷는다
                boolean ready = people.stream().noneMatch(reading) && (nearDist <= START_NEAR || personLeft + 1 < bodyLeft);
                w.pause = ready ? w.pause + 1 : 0;
                if (w.pause < START_PAUSE) {
                    look(body, near.getX() - body.getX(), near.getZ() - body.getZ());
                    body.setPose(Pose.STANDING);
                    continue;
                }
                w.started = true;
            }
            StoryChapter.Walk how = w.npc.walk();
            boolean go;
            double speed = how.speed();
            if (how.behind()) {
                // 뒤를 지킨다 — 사람이 자기보다 도착 자리에 가까울 때만(사람이 앞장서 들어간다)
                go = personLeft + 2 < bodyLeft;
            } else {
                boolean waited = waitingFor.getOrDefault(body.getUUID(), false);
                boolean ahead = personLeft + 1 < bodyLeft;
                go = ahead || nearDist <= (waited ? how.lag() * RESUME : how.lag());
                if (ahead) {
                    speed *= CATCH_UP;
                }
            }
            waitingFor.put(body.getUUID(), !go);
            if (!go) {
                look(body, near.getX() - body.getX(), near.getZ() - body.getZ());
                continue;
            }
            if (step(level, w, speed, w.started ? w.points.size() - 1 : w.hold)) {
                it.remove();
                waitingFor.remove(body.getUUID());
                body.setPose(Pose.STANDING);
                arrived.add(body);
            }
        }
        return arrived;
    }

    /** 한 틱 걷기 — limit 번째 점까지만(출발 전엔 이음점까지). 끝까지 다 왔으면 true. */
    private static boolean step(ServerLevel level, Walking w, double speed, int limit) {
        LivingEntity body = w.body;
        double left = speed;
        double x = body.getX();
        double y = body.getY();
        double z = body.getZ();
        while (left > 0 && w.next < w.points.size() && w.next <= limit) {
            Vec3 target = w.points.get(w.next);
            double dx = target.x - x;
            double dz = target.z - z;
            double flat = Math.sqrt(dx * dx + dz * dz);
            if (flat <= left) {
                x = target.x;
                z = target.z;
                left -= flat;
                w.next++;
            } else {
                x += dx / flat * left;
                z += dz / flat * left;
                left = 0;
            }
        }
        boolean done = w.next >= w.points.size();
        if (done) {
            Vec3 end = w.end();
            body.snapTo(end.x, end.y, end.z, w.npc.yaw(), w.npc.pitch());
            body.setYBodyRot(w.npc.yaw());
            body.setYHeadRot(w.npc.yaw());
            return true;
        }
        double ground = groundY(level, x, z, y);
        Vec3 target = w.points.get(w.next);
        look(body, target.x - x, target.z - z);
        body.setPose(w.npc.walk().crouch() ? Pose.CROUCHING : Pose.STANDING);
        body.setPos(x, ground, z);
        return false;
    }

    /** 남은 길이(지금 자리 → 다음 점 → … → 끝). */
    private static double remaining(Walking w, Vec3 at) {
        double sum = 0;
        Vec3 from = at;
        for (int i = w.next; i < w.points.size(); i++) {
            sum += Math.sqrt(Math.pow(w.points.get(i).x - from.x, 2) + Math.pow(w.points.get(i).z - from.z, 2));
            from = w.points.get(i);
        }
        return sum;
    }

    private static void look(LivingEntity body, double dx, double dz) {
        if (dx * dx + dz * dz < 1.0E-4) {
            return;
        }
        float yaw = (float) Math.toDegrees(Math.atan2(dz, dx)) - 90F;
        // 몸은 천천히 돌고(한 틱 20도) 고개는 바로
        float body0 = body.getYRot();
        float turn = Mth.wrapDegrees(yaw - body0);
        float next = Math.abs(turn) <= 20F ? yaw : body0 + Math.copySign(20F, turn);
        body.setYRot(next);
        body.setYBodyRot(next);
        body.setYHeadRot(yaw);
        body.setXRot(0F);
    }

    /**
     * (x, z) 칸에서 refY 둘레(위 2칸 ~ 아래 4칸)로 설 수 있는 가장 높은 바닥 — 밟는 블록의 충돌 높이(눈 한 겹 · 반 블록) 그대로.
     * 머리 위 두 칸이 막혀 있으면 그 바닥은 건너뛴다(동굴 천장 위로 올라가지 않게). 못 찾으면 refY.
     */
    static double groundY(ServerLevel level, double x, double z, double refY) {
        int bx = Mth.floor(x);
        int bz = Mth.floor(z);
        int base = Mth.floor(refY);
        for (int y = base + 2; y >= base - 4; y--) {
            BlockPos pos = new BlockPos(bx, y, bz);
            VoxelShape shape = level.getBlockState(pos).getCollisionShape(level, pos);
            if (shape.isEmpty()) {
                continue;
            }
            double surface = y + shape.max(Direction.Axis.Y);
            if (clear(level, bx, surface, bz)) {
                return surface;
            }
        }
        return refY;
    }

    /** 바닥 위 1.8칸이 비었나. */
    private static boolean clear(ServerLevel level, int x, double floor, int z) {
        for (double h : new double[]{0.05, 0.9, 1.75}) {
            double at = floor + h;
            BlockPos pos = new BlockPos(x, Mth.floor(at), z);
            BlockState state = level.getBlockState(pos);
            VoxelShape shape = state.getCollisionShape(level, pos);
            if (!shape.isEmpty() && pos.getY() + shape.min(Direction.Axis.Y) < at && pos.getY() + shape.max(Direction.Axis.Y) > at) {
                return false;
            }
        }
        return true;
    }
}
