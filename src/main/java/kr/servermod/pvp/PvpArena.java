package kr.servermod.pvp;

import kr.servermod.ServerMod;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * 대결장의 생김새 — <b>대결장만 있는 따로 된 월드</b>(아무것도 없는 하늘, void 생물군계라 몹이 안 생긴다)에 모드가 직접 짓는다
 * (10-14 사용자 "PVP장 만들기" → 같은 날 "월드를 새로 하나 파서 거따가"). 차원 파일 {@code dimension/pvp_arena.json}.
 * 처음(0.8.6)엔 부지 월드 바둑판 동쪽 바깥에 지었다 — 그 자리는 {@link #clearOldSite} 가 풀밭으로 되돌린다.
 * 블록은 {@link PvpProtection} 이 지킨다. 좌표 계산은 여기 한 곳에만 둔다.
 *
 * <pre>
 *            북(z−)
 *   ┌───────────────────────┐
 *   │▀                     ▀│   난투장 31 × 31, 벽 7칸 · ▀ = 금 블록(나가기, 네 귀퉁이)
 *   │                       │   네 귀퉁이에서 들어온다
 *   │           ◆           │   ◆ = 가운데 표시(지었는지 확인)
 *   │                       │
 *   └───────────────────────┘
 *     ┌────────┐  ┌────────┐
 *     │   A    │  │   A    │    결투장 둘(13 × 23, 벽 7칸 + 보이지 않는 천장)
 *     │        │  │        │    A(빨강) ↔ B(파랑)
 *     │   B    │  │   B    │
 *     └────────┘  └────────┘
 * </pre>
 */
public final class PvpArena {

    public static final ResourceKey<Level> KEY = ResourceKey.create(Registries.DIMENSION,
            Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "pvp_arena"));

    /** 대결장 월드 한가운데. */
    public static final int OX = 0;
    public static final int OZ = 0;

    /** 바닥 블록 높이. 사람은 한 칸 위에 선다. 아래는 허공. */
    public static final int FLOOR_Y = 64;
    private static final int WALL_HEIGHT = 7;

    /** 난투장 안쪽 반지름(가운데 빼고 양쪽으로 이만큼) — 31 × 31. */
    public static final int FFA_R = 15;

    /** 결투장 수와 안쪽 크기(반지름) — 13 × 23. */
    public static final int ROOMS = 2;
    private static final int ROOM_RX = 6;
    private static final int ROOM_RZ = 11;
    private static final int ROOM_CZ = OZ + FFA_R + 1 + 6 + ROOM_RZ + 1;

    /** 결투장에서 두 사람이 서는 자리 — 가운데에서 남북으로 이만큼. */
    private static final int SPOT_OFFSET = 9;

    private static final BlockState FLOOR = Blocks.POLISHED_ANDESITE.defaultBlockState();
    private static final BlockState EDGE = Blocks.STONE_BRICKS.defaultBlockState();
    private static final BlockState LIGHT = Blocks.SEA_LANTERN.defaultBlockState();
    private static final BlockState WALL = Blocks.STONE_BRICKS.defaultBlockState();
    private static final BlockState WALL_TOP = Blocks.CHISELED_STONE_BRICKS.defaultBlockState();
    private static final BlockState MARK = Blocks.CHISELED_STONE_BRICKS.defaultBlockState();
    private static final BlockState EXIT = Blocks.GOLD_BLOCK.defaultBlockState();
    private static final BlockState SPOT_A = Blocks.CONCRETE.pick(DyeColor.RED).defaultBlockState();
    private static final BlockState SPOT_B = Blocks.CONCRETE.pick(DyeColor.BLUE).defaultBlockState();
    private static final BlockState CEILING = Blocks.BARRIER.defaultBlockState();

    private PvpArena() {
    }

    // =========================
    // 자리
    // =========================

    /** 사람이 대결장 월드에 있는지. */
    public static boolean inWorld(Level level) {
        return level.dimension() == KEY;
    }

    /** 난투장 안 — 벽 안쪽, 바닥부터 벽 위 조금까지. */
    public static boolean inFfa(Level level, Vec3 pos) {
        return inWorld(level) && Math.abs(pos.x - (OX + 0.5)) <= FFA_R + 0.5 && Math.abs(pos.z - (OZ + 0.5)) <= FFA_R + 0.5
                && pos.y >= FLOOR_Y && pos.y <= FLOOR_Y + WALL_HEIGHT + 6;
    }

    /** 결투장 {@code room} 안쪽 상자. */
    public static AABB room(int room) {
        int cx = roomX(room);
        return new AABB(cx - ROOM_RX, FLOOR_Y + 1, ROOM_CZ - ROOM_RZ, cx + ROOM_RX + 1, FLOOR_Y + WALL_HEIGHT + 1,
                ROOM_CZ + ROOM_RZ + 1);
    }

    /** 결투장 {@code room} 안 — 몇 번 방인지, 아니면 -1. */
    public static int roomAt(Level level, Vec3 pos) {
        if (!inWorld(level)) {
            return -1;
        }
        for (int i = 0; i < ROOMS; i++) {
            if (room(i).inflate(0.5).contains(pos)) {
                return i;
            }
        }
        return -1;
    }

    /** 대결장 어디든(난투장 · 결투장). 다시 들어왔을 때 밖으로 보낼지 정한다. */
    public static boolean inside(Level level, Vec3 pos) {
        return inFfa(level, pos) || roomAt(level, pos) >= 0;
    }

    private static int roomX(int room) {
        return OX + (room == 0 ? -(ROOM_RX + 3) : ROOM_RX + 3);
    }

    /** 결투장 서는 자리 — {@code first} 면 A(북쪽, 남쪽을 봄), 아니면 B(남쪽, 북쪽을 봄). */
    public static Vec3 spot(int room, boolean first) {
        return new Vec3(roomX(room) + 0.5, FLOOR_Y + 1, ROOM_CZ + (first ? -SPOT_OFFSET : SPOT_OFFSET) + 0.5);
    }

    public static float spotYaw(boolean first) {
        return first ? 0.0F : 180.0F;
    }

    /** 난투장에 들어오는 자리 넷(귀퉁이) — 가운데를 본다. */
    public static Vec3 ffaSpawn(int corner) {
        int sx = (corner & 1) == 0 ? -1 : 1;
        int sz = (corner & 2) == 0 ? -1 : 1;
        return new Vec3(OX + sx * (FFA_R - 4) + 0.5, FLOOR_Y + 1, OZ + sz * (FFA_R - 4) + 0.5);
    }

    public static float ffaSpawnYaw(int corner) {
        Vec3 at = ffaSpawn(corner);
        double dx = (OX + 0.5) - at.x;
        double dz = (OZ + 0.5) - at.z;
        return (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0);
    }

    /** 나가는 금 블록 위에 서 있는지 — 네 귀퉁이에 하나씩(10-14 사용자 "각 모서리마다 하나씩", 처음엔 북쪽 벽 가운데 세 칸). */
    public static boolean onExit(Level level, Vec3 pos) {
        if (!inFfa(level, pos)) {
            return false;
        }
        BlockPos below = BlockPos.containing(pos.x, pos.y - 0.2, pos.z);
        return level.getBlockState(below).is(Blocks.GOLD_BLOCK);
    }

    /** 대결장 월드 안 난투장 · 결투장 밖 빈 하늘 — 시험에서 가짜 플레이어를 세우는 자리(움직이지 않아 안 떨어진다). */
    public static Vec3 outside() {
        return new Vec3(OX - FFA_R - 6 + 0.5, FLOOR_Y + 1, OZ + 0.5);
    }

    // =========================
    // 짓기
    // =========================

    /**
     * 0.8.6 때 부지 월드(720, 0)에 지었던 대결장 — 남아 있으면 그 둘레를 원래 풀밭(풀 · 그 위 허공)으로 되돌린다. 바둑판 밖이라
     * 처음부터 풀밭이었다. 되돌렸으면 true.
     */
    public static boolean clearOldSite(ServerLevel plotWorld) {

        int ox = 720;
        BlockPos mark = new BlockPos(ox, FLOOR_Y, 0);

        if (!plotWorld.getBlockState(mark).is(Blocks.CHISELED_STONE_BRICKS)) {
            return false;
        }

        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int x = ox - FFA_R - 2; x <= ox + FFA_R + 2; x++) {
            for (int z = -FFA_R - 2; z <= ROOM_CZ + ROOM_RZ + 2; z++) {
                plotWorld.setBlock(pos.set(x, FLOOR_Y, z), Blocks.GRASS_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS);
                for (int y = 1; y <= WALL_HEIGHT + 3; y++) {
                    plotWorld.setBlock(pos.set(x, FLOOR_Y + y, z), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                }
            }
        }

        ServerMod.LOGGER.info("부지 월드에 남은 예전 대결장(720, 0)을 풀밭으로 되돌렸습니다");
        return true;
    }

    /** 이미 지었는지 — 난투장 가운데 표시 블록과 귀퉁이 금 블록(예전 모양이면 다시 짓는다). */
    public static boolean built(ServerLevel level) {
        return level.getBlockState(new BlockPos(OX, FLOOR_Y, OZ)).is(Blocks.CHISELED_STONE_BRICKS)
                && level.getBlockState(new BlockPos(OX - FFA_R, FLOOR_Y, OZ - FFA_R)).is(Blocks.GOLD_BLOCK);
    }

    /** 난투장 · 결투장을 짓는다(다시 지으면 같은 모양으로 덮는다). 블록 수 대략 2만 — 서버가 뜰 때 한 번. */
    public static void build(ServerLevel level) {

        long started = System.currentTimeMillis();
        int flags = Block.UPDATE_CLIENTS;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();

        // 난투장
        for (int dx = -FFA_R - 1; dx <= FFA_R + 1; dx++) {
            for (int dz = -FFA_R - 1; dz <= FFA_R + 1; dz++) {
                int x = OX + dx;
                int z = OZ + dz;
                boolean wall = Math.abs(dx) == FFA_R + 1 || Math.abs(dz) == FFA_R + 1;
                level.setBlock(pos.set(x, FLOOR_Y, z), wall ? EDGE : ffaFloor(dx, dz), flags);
                for (int y = 1; y <= WALL_HEIGHT + 3; y++) {
                    BlockState state = !wall || y > WALL_HEIGHT ? Blocks.AIR.defaultBlockState()
                            : y == WALL_HEIGHT ? WALL_TOP : WALL;
                    level.setBlock(pos.set(x, FLOOR_Y + y, z), state, flags);
                }
            }
        }

        // 결투장 둘
        for (int room = 0; room < ROOMS; room++) {
            int cx = roomX(room);
            for (int dx = -ROOM_RX - 1; dx <= ROOM_RX + 1; dx++) {
                for (int dz = -ROOM_RZ - 1; dz <= ROOM_RZ + 1; dz++) {
                    int x = cx + dx;
                    int z = ROOM_CZ + dz;
                    boolean wall = Math.abs(dx) == ROOM_RX + 1 || Math.abs(dz) == ROOM_RZ + 1;
                    level.setBlock(pos.set(x, FLOOR_Y, z), wall ? EDGE : roomFloor(dx, dz), flags);
                    for (int y = 1; y <= WALL_HEIGHT + 3; y++) {
                        BlockState state = wall ? (y < WALL_HEIGHT ? WALL : y == WALL_HEIGHT ? WALL_TOP
                                : Blocks.AIR.defaultBlockState())
                                : y == WALL_HEIGHT ? CEILING : Blocks.AIR.defaultBlockState();
                        level.setBlock(pos.set(x, FLOOR_Y + y, z), state, flags);
                    }
                }
            }
        }

        ServerMod.LOGGER.info("대결장을 지었습니다 ({}, {}) — {}ms", OX, OZ, System.currentTimeMillis() - started);
    }

    private static BlockState ffaFloor(int dx, int dz) {
        if (dx == 0 && dz == 0) {
            return MARK;
        }
        // 네 귀퉁이 — 나가는 곳
        if (Math.abs(dx) == FFA_R && Math.abs(dz) == FFA_R) {
            return EXIT;
        }
        if (Math.abs(dx) == FFA_R || Math.abs(dz) == FFA_R) {
            return EDGE;
        }
        // 빛 — 6칸마다(몹은 원래 안 생기지만 밤에도 잘 보이게)
        if (dx % 6 == 0 && dz % 6 == 0) {
            return LIGHT;
        }
        return FLOOR;
    }

    private static BlockState roomFloor(int dx, int dz) {
        if (dx == 0 && dz == -SPOT_OFFSET) {
            return SPOT_A;
        }
        if (dx == 0 && dz == SPOT_OFFSET) {
            return SPOT_B;
        }
        if (Math.abs(dx) == ROOM_RX || Math.abs(dz) == ROOM_RZ) {
            return EDGE;
        }
        if (dx % 4 == 0 && dz % 5 == 0) {
            return LIGHT;
        }
        return FLOOR;
    }
}
