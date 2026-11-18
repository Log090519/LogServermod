package kr.servermod.npc;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Mob;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/**
 * 로비 주민이 말 건 사람 쪽을 보게(11-13 사용자 "앞으로 로비 주민은 모두 대화 시 유저의 위치를 보고 창을 열기. 두 명 이상이
 * 창을 연다면 마지막으로 연 사람의 위치를 보기"). 창을 열 때 한 번 돌린다 — 다음 사람이 열면 그 사람 쪽으로, 그래서 늘
 * 마지막으로 연 사람을 본다.
 *
 * <p><b>2초 뒤 원래 방향으로</b>(1.6.0 — 11-18 사용자 "주민이 마지막으로 본 위치를 기억하는지라 2초 동안 추가 반응이 없으면 다시
 * 기본 시야로"): 마지막으로 말을 건 뒤 {@link #RETURN_TICKS} 동안 아무도 안 걸면 제자리 방향으로 천천히 고개를 돌린다(원정 주민
 * {@code StoryManager.turnNpcs} 와 같은 빠르기). 주민은 AI 가 꺼져 있어 스스로는 안 돌아간다.
 *
 * <p>안내 주민({@link NpcManager}) · 선장 · 떠돌이 상인이 부른다. 원정 주민은 장 파일의 {@code look_at_player} 를 따른다.
 */
public final class NpcLook {

    /** 마지막으로 말을 건 뒤 이만큼(2초) 아무도 안 걸면 원래 방향으로 돌아간다. */
    public static final int RETURN_TICKS = 40;
    /** 한 틱에 도는 각도(도) — 원정 주민과 같게(반 바퀴에 0.6초쯤). */
    private static final float TURN_YAW = 15F;
    private static final float TURN_PITCH = 6F;

    /** 돌아갈 주민 — 제자리 방향 · 돌아가기 시작할 틱. */
    private record Back(Mob npc, float yaw, int[] at) {
    }

    private static final Map<UUID, Back> BACK = new HashMap<>();
    private static int ticks;

    private NpcLook() {
    }

    /** 말 건 사람 쪽을 보고, 2초 뒤 {@code homeYaw}(설정된 제자리 방향)로 돌아가게 적어 둔다. */
    public static void face(Mob npc, ServerPlayer player, float homeYaw) {
        double dx = player.getX() - npc.getX();
        double dz = player.getZ() - npc.getZ();
        double dy = player.getEyeY() - npc.getEyeY();
        if (dx * dx + dz * dz < 1.0E-6) {
            return; // 바로 위 · 아래 — 방향이 없다
        }
        float yaw = (float) Math.toDegrees(Math.atan2(dz, dx)) - 90F;
        float pitch = (float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)));
        turn(npc, yaw, Math.max(-40F, Math.min(40F, pitch)));
        BACK.put(npc.getUUID(), new Back(npc, homeYaw, new int[]{ticks + RETURN_TICKS}));
    }

    /** 누군가를 돌아본 뒤 아직 제자리로 안 돌아간 주민인지(자리 점검 · 시험이 본다). */
    public static boolean busy(Mob npc) {
        return BACK.containsKey(npc.getUUID());
    }

    /** 시험용 — 돌아갈 제자리 방향. 돌아갈 일이 없으면 null. */
    public static Float homeYaw(Mob npc) {
        Back back = BACK.get(npc.getUUID());
        return back == null ? null : back.yaw();
    }

    /** 매 틱(ServerMod 이 부른다). */
    public static void tick() {
        ticks++;
        turnBack();
    }

    /** 시험용 — n 틱이 지난 것처럼. */
    public static void pass(int n) {
        for (int i = 0; i < n; i++) {
            tick();
        }
    }

    /** 2초가 지난 주민의 고개를 제자리 방향으로 조금씩. 다 돌면 목록에서 뺀다. */
    private static void turnBack() {
        for (Iterator<Back> it = BACK.values().iterator(); it.hasNext(); ) {
            Back back = it.next();
            Mob npc = back.npc();
            if (npc.isRemoved()) {
                it.remove();
                continue;
            }
            if (ticks < back.at()[0]) {
                continue;
            }
            float turn = Mth.wrapDegrees(back.yaw() - npc.getYHeadRot());
            float nod = -npc.getXRot();
            float nextYaw = Math.abs(turn) <= TURN_YAW ? back.yaw() : npc.getYHeadRot() + Math.copySign(TURN_YAW, turn);
            float nextPitch = Math.abs(nod) <= TURN_PITCH ? 0F : npc.getXRot() + Math.copySign(TURN_PITCH, nod);
            turn(npc, nextYaw, nextPitch);
            if (Math.abs(turn) <= TURN_YAW && Math.abs(nod) <= TURN_PITCH) {
                it.remove();
            }
        }
    }

    private static void turn(Mob npc, float yaw, float pitch) {
        npc.setYRot(yaw);
        npc.setYBodyRot(yaw);
        npc.setYHeadRot(yaw);
        npc.setXRot(pitch);
    }
}
