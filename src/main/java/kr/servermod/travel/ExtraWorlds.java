package kr.servermod.travel;

import kr.servermod.ServerMod;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.dimension.BuiltinDimensionTypes;
import xyz.nucleoid.fantasy.Fantasy;
import xyz.nucleoid.fantasy.RuntimeLevelConfig;

import java.util.List;
import java.util.Random;

/**
 * 월드 2 · 3 — 본 월드(월드 1, 로비가 있는 곳)와 따로 된 생존 월드 둘(11-11 사용자 "기존 로비가 포함된 월드는 그대로 두고, 월드 파일
 * 두 개를 더 갖고 온 다음 로비 월드 입구 근처에 있는 주민에게 우클릭을 하면 월드 어디로 이동하겠냐 묻기" → 새로 만드는 것은 Claude).
 *
 * <p>데이터팩 차원은 시드가 서버 하나뿐이라 본 월드와 땅이 똑같이 나온다. 그래서 원정 판처럼 Fantasy 로 열고 시드를 따로 준다
 * (본 월드 시드에서 정해진 식으로 만들어 늘 같은 값 — 저장할 것이 없다). 폴더는 {@code world/dimensions/log_servermod/world_2 · 3},
 * 서버를 켤 때마다 다시 연다(접속보다 먼저). 시간 · 게임 규칙 · 난이도는 본 월드를 따른다. 땅은 본 월드와 같은 생성기(바이옴 · 구조물
 * 그대로). 네더 · 엔드 차원문은 모두가 쓰는 네더 · 엔드로 이어지고, 네더에서 나오면 본 월드로 간다(11-11 사용자 "공용 네더로" —
 * 불붙이기는 {@code mixin.ExtraWorldPortalMixin}).
 */
public final class ExtraWorlds {

    /** 월드 번호(2, 3) 순서. 하나 더 늘리려면 여기 하나만. */
    public static final List<Integer> NUMBERS = List.of(2, 3);

    private ExtraWorlds() {
    }

    public static ResourceKey<Level> key(int number) {
        return ResourceKey.create(Registries.DIMENSION, Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "world_" + number));
    }

    /** 월드 2 · 3 인지. 본 월드(월드 1)는 아니다. */
    public static boolean isExtra(Level level) {
        return number(level) > 0;
    }

    /** 월드 2 · 3 이면 그 번호, 아니면 0. */
    public static int number(Level level) {
        for (int number : NUMBERS) {
            if (level.dimension().equals(key(number))) {
                return number;
            }
        }
        return 0;
    }

    public static String name(int number) {
        return "월드 " + number;
    }

    /** 본 월드 시드에서 만든 이 월드의 시드 — 서버를 다시 켜도 같다. */
    static long seed(MinecraftServer server, int number) {
        long base = server.overworld().getSeed();
        return new Random(base ^ (0x9E3779B97F4A7C15L * number)).nextLong();
    }

    /** 서버가 켜질 때 — 둘 다 연다(없으면 새로 만든다). */
    public static void open(MinecraftServer server) {
        for (int number : NUMBERS) {
            level(server, number);
        }
    }

    /** 이 월드(열려 있지 않으면 연다). */
    public static ServerLevel level(MinecraftServer server, int number) {

        ServerLevel open = server.getLevel(key(number));
        if (open != null) {
            return open;
        }

        RuntimeLevelConfig config = new RuntimeLevelConfig()
                .setDimensionType(BuiltinDimensionTypes.OVERWORLD)
                .setGenerator(server.overworld().getChunkSource().getGenerator())
                .setSeed(seed(server, number))
                .mirrorOverworldGameState();

        ServerLevel level = Fantasy.get(server).getOrOpenPersistentLevel(key(number).identifier(), config).asLevel();
        ServerMod.LOGGER.info("{} 열림 (시드 {})", name(number), level.getSeed());
        return level;
    }
}
