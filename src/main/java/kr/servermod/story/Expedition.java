package kr.servermod.story;

import kr.servermod.ServerMod;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.border.WorldBorder;

/**
 * 설산 원정 월드(10-28) — 차원 {@code log_servermod:expedition}(데이터팩 {@code dimension/expedition.json}).
 * 땅은 설산 후보 01 월드(시드 2531820822585202914)에서 옮겨 심었다({@code tools/world/expedition_transplant.py}) — 좌표는 후보 월드와 같아
 * 사용자가 고른 자리 (-1683, 286, 1939) 그대로다. 생성기는 빈 하늘이라 옮겨 심은 땅(청크 x -132..-77, z 84..153) 밖은 비어 있고,
 * 그보다 안쪽에 월드 경계를 둔다(서버를 켤 때마다 맞춘다). 이야기 장 파일에서는 월드 이름 {@code "expedition"}.
 */
public final class Expedition {

    public static final ResourceKey<Level> KEY = ResourceKey.create(Registries.DIMENSION,
            Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "expedition"));

    /**
     * 경계 640칸 정사각형 x -1980..-1340, z 1560..2200 — 큰 설산(고른 자리 바로 북쪽)과 서쪽 설산이 다 들어가고, 바깥으로도 땅이 보인다
     * (북서쪽 모서리만 땅이 끝남). 큰 설산의 북쪽 끝 40칸 정도는 밖이다.
     */
    static final double BORDER_X = -1660;
    static final double BORDER_Z = 1880;
    static final double BORDER_SIZE = 640;

    private Expedition() {
    }

    static void setUp(MinecraftServer server) {

        ServerLevel level = server.getLevel(KEY);
        if (level == null) {
            ServerMod.LOGGER.warn("설산 원정 월드가 없습니다(dimension/expedition.json)");
            return;
        }

        WorldBorder border = level.getWorldBorder();
        if (border.getCenterX() != BORDER_X || border.getCenterZ() != BORDER_Z) {
            border.setCenter(BORDER_X, BORDER_Z);
        }
        if (border.getSize() != BORDER_SIZE) {
            border.setSize(BORDER_SIZE);
        }
    }
}
