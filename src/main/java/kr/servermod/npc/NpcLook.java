package kr.servermod.npc;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;

/**
 * 로비 주민이 말 건 사람 쪽을 보게(11-13 사용자 "앞으로 로비 주민은 모두 대화 시 유저의 위치를 보고 창을 열기. 두 명 이상이
 * 창을 연다면 마지막으로 연 사람의 위치를 보기"). 창을 열 때 한 번 돌린다 — 다음 사람이 열면 그 사람 쪽으로, 그래서 늘
 * 마지막으로 연 사람을 본다. 주민은 AI 가 꺼져 있어 스스로 돌아가지 않는다(자리 점검은 밀려났을 때만 방향을 되돌린다).
 *
 * <p>안내 주민({@link NpcManager}) · 선장 · 떠돌이 상인이 부른다. 원정 주민은 장 파일의 {@code look_at_player} 를 따른다.
 */
public final class NpcLook {

    private NpcLook() {
    }

    public static void face(Mob npc, ServerPlayer player) {
        double dx = player.getX() - npc.getX();
        double dz = player.getZ() - npc.getZ();
        double dy = player.getEyeY() - npc.getEyeY();
        if (dx * dx + dz * dz < 1.0E-6) {
            return; // 바로 위 · 아래 — 방향이 없다
        }
        float yaw = (float) Math.toDegrees(Math.atan2(dz, dx)) - 90F;
        float pitch = (float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)));
        npc.setYRot(yaw);
        npc.setYBodyRot(yaw);
        npc.setYHeadRot(yaw);
        npc.setXRot(Math.max(-40F, Math.min(40F, pitch)));
    }
}
