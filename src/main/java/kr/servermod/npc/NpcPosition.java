package kr.servermod.npc;

import net.minecraft.core.BlockPos;

/** NPC 가 서 있을 자리. 오버월드 고정이라 월드는 안 들고 있는다. */
public record NpcPosition(double x, double y, double z, float yaw) {

    public BlockPos blockPos() {
        return BlockPos.containing(x, y, z);
    }

    /** 밀려났는지 판정 — 조금이라도 움직였으면 제자리로 돌려놓는다. */
    public boolean isFarFrom(double ox, double oy, double oz) {

        double dx = x - ox;
        double dy = y - oy;
        double dz = z - oz;

        return dx * dx + dy * dy + dz * dz > 0.25;
    }

    public String describe() {
        return String.format("%.1f, %.1f, %.1f", x, y, z);
    }
}
