package kr.servermod.plotworld;

import kr.servermod.ServerMod;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;

import java.util.UUID;
import java.util.function.Function;

/**
 * 2차 부지 월드의 생김새. 평지에 16×16 부지가 바둑판처럼 깔리고, 부지 사이는 폭 4 도로다.
 *
 * <pre>
 *   x 를 20 으로 나눈 나머지:  0 1 | 2 … 17 | 18 19
 *                              도로 |  부지   | 도로
 * </pre>
 *
 * <p>한 칸(cell)은 20×20 이고 가운데 16×16 이 부지다. 이웃 칸의 도로 두 줄씩이 붙어서
 * 부지 사이 도로가 폭 4 가 된다. 한가운데 칸 (0, 0) 은 부지가 아니라 광장이다 —
 * 부지 관리인이 서 있고 NPC 로 넘어오면 여기 도착한다.
 *
 * <p>좌표 계산은 여기 한 곳에만 둔다. 월드 생성(도로 칠하기), 보호, 구매 창이 모두 이걸 본다.
 *
 * <p><b>붙은 내 칸 사이 도로는 내 땅이다.</b> 이웃한 두 칸이 같은 사람 것이면 그 사이 도로(4 × 16)를,
 * 교차로를 둘러싼 네 칸이 모두 같은 사람 것이면 교차로(4 × 4)도 그 사람이 쓴다. 큰 건물을 지을 수
 * 있게 하려는 것 — 칸끼리 붙어 있어도 도로에 막혀 이어 짓지 못했다.
 */
public final class PlotWorld {

    public static final ResourceKey<Level> KEY = ResourceKey.create(Registries.DIMENSION,
            Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "plot_world"));

    public static final int PITCH = 20;
    public static final int PLOT_SIZE = 16;

    /** 칸 안에서 부지가 시작하는 자리. 앞의 두 줄은 도로다. */
    private static final int PLOT_START = 2;

    /** 풀밭 높이. 차원 파일(dimension/plot_world.json)의 층 쌓기와 맞아야 한다. */
    public static final int SURFACE_Y = 64;

    /** 이 아래는 기반암. 지하실은 여기까지 팔 수 있다 (돌 12 · 흙 3). */
    public static final int BEDROCK_Y = 48;

    /** 가운데서 이만큼(칸)까지 부지가 있다. 51×51 칸, 대략 1,000×1,000 블록. */
    public static final int RADIUS = 25;

    private static final BlockState ROAD_EDGE = Blocks.STONE_BRICKS.defaultBlockState();
    private static final BlockState ROAD_MIDDLE = Blocks.SMOOTH_STONE.defaultBlockState();

    /** 칸 → 주인. 물·피스톤 믹스인도 주인을 알아야 해서 부지 월드 관리자가 여기 넣어 준다. */
    private static Function<Cell, UUID> ownerLookup = cell -> null;

    private PlotWorld() {
    }

    static void setOwnerLookup(Function<Cell, UUID> lookup) {
        ownerLookup = lookup;
    }

    /** 부지 한 칸의 자리. 광장 (0, 0) 도 좌표는 있지만 부지가 아니다. */
    public record Cell(int x, int z) {

        public boolean isPlaza() {
            return x == 0 && z == 0;
        }

        public boolean inGrid() {
            return Math.abs(x) <= RADIUS && Math.abs(z) <= RADIUS;
        }

        /** 살 수 있는 부지인지 — 바둑판 안이고 광장이 아니다. */
        public boolean isPlot() {
            return inGrid() && !isPlaza();
        }

        public int minX() {
            return x * PITCH + PLOT_START;
        }

        public int minZ() {
            return z * PITCH + PLOT_START;
        }

        public int maxX() {
            return minX() + PLOT_SIZE - 1;
        }

        public int maxZ() {
            return minZ() + PLOT_SIZE - 1;
        }

        /** 부지 앞(남쪽) 도로 한가운데 — 이 부지로 데려다줄 때 서는 자리. */
        public BlockPos entrance() {
            return new BlockPos(minX() + PLOT_SIZE / 2, SURFACE_Y + 1, maxZ() + 2);
        }

        public long key() {
            return ((long) x << 32) | (z & 0xFFFFFFFFL);
        }

        /** 창·채팅에 보이는 이름. 동서(x)·남북(z) 칸 번호 그대로다. */
        public String label() {
            return "(" + x + ", " + z + ")";
        }
    }

    public static Cell cellAt(int blockX, int blockZ) {
        return new Cell(Math.floorDiv(blockX, PITCH), Math.floorDiv(blockZ, PITCH));
    }

    /** 이 블록 좌표가 부지 안(도로가 아닌 곳)인지. 광장도 "안"으로 친다. */
    public static boolean isInsideCell(int blockX, int blockZ) {
        int lx = Math.floorMod(blockX, PITCH);
        int lz = Math.floorMod(blockZ, PITCH);
        return lx >= PLOT_START && lx < PLOT_START + PLOT_SIZE
                && lz >= PLOT_START && lz < PLOT_START + PLOT_SIZE;
    }

    /** 플레이어가 이 좌표의 부지 안에 있으면 그 칸, 도로·바둑판 밖이면 null. */
    public static Cell plotAt(BlockPos pos) {
        if (!isInsideCell(pos.getX(), pos.getZ())) {
            return null;
        }
        Cell cell = cellAt(pos.getX(), pos.getZ());
        return cell.isPlot() ? cell : null;
    }

    /** 두 자리가 같은 칸의 안쪽(도로 제외)인지. */
    public static boolean sameInterior(BlockPos a, BlockPos b) {
        return isInsideCell(a.getX(), a.getZ()) && isInsideCell(b.getX(), b.getZ())
                && cellAt(a.getX(), a.getZ()).equals(cellAt(b.getX(), b.getZ()));
    }

    /**
     * 이 자리의 주인. 부지 안이면 그 칸 주인, 도로면 맞닿은 칸(사이 도로는 둘, 교차로는 넷)이
     * 모두 같은 사람 것일 때만 그 사람. 그 밖엔 null.
     */
    public static UUID ownerAt(int blockX, int blockZ) {

        UUID owner = null;

        for (int cx : touching(blockX)) {
            for (int cz : touching(blockZ)) {

                UUID next = ownerLookup.apply(new Cell(cx, cz));

                if (next == null || (owner != null && !owner.equals(next))) {
                    return null;
                }

                owner = next;
            }
        }

        return owner;
    }

    public static UUID ownerAt(BlockPos pos) {
        return ownerAt(pos.getX(), pos.getZ());
    }

    /**
     * 물·피스톤·발사기가 a 에서 b 로 넘어가도 되는지 — 같은 칸 안이거나, 둘 다 같은 사람 땅
     * (합쳐진 도로 포함). 주인 없는 칸·광장은 그 칸 안에서만.
     */
    public static boolean sameArea(BlockPos a, BlockPos b) {

        if (sameInterior(a, b)) {
            return true;
        }

        UUID owner = ownerAt(a);
        return owner != null && owner.equals(ownerAt(b));
    }

    /** 한 축에서 이 블록이 닿는 칸 번호 — 부지 안이면 하나, 도로면 양옆 둘. */
    private static int[] touching(int block) {

        int cell = Math.floorDiv(block, PITCH);
        int local = Math.floorMod(block, PITCH);

        if (local < PLOT_START) {
            return new int[]{cell - 1, cell};
        }

        if (local >= PLOT_START + PLOT_SIZE) {
            return new int[]{cell, cell + 1};
        }

        return new int[]{cell};
    }

    /** NPC 로 넘어오면 서는 곳 — 광장 한가운데. */
    public static BlockPos arrival() {
        return new BlockPos(PLOT_START + PLOT_SIZE / 2, SURFACE_Y + 1, PLOT_START + PLOT_SIZE / 2);
    }

    /**
     * 새로 생긴 청크에 도로와 광장을 깐다. 월드 생성 단계에서 부르므로 한 번만 칠해진다
     * (플레이어가 부순 도로는 되살아나지 않는다 — 대신 보호가 도로를 못 부수게 막는다).
     */
    static void paint(ChunkAccess chunk) {

        int baseX = chunk.getPos().getMinBlockX();
        int baseZ = chunk.getPos().getMinBlockZ();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();

        for (int dx = 0; dx < 16; dx++) {
            for (int dz = 0; dz < 16; dz++) {

                int x = baseX + dx;
                int z = baseZ + dz;
                Cell cell = cellAt(x, z);

                if (!cell.inGrid()) {
                    continue;
                }

                boolean road = !isInsideCell(x, z);

                if (!road && !cell.isPlaza()) {
                    continue;
                }

                chunk.setBlockState(pos.set(x, SURFACE_Y, z), road ? roadAt(x, z) : ROAD_EDGE);
            }
        }
    }

    /**
     * 도로 바닥 블록. 폭 4 중 가운데 두 줄(나머지 19·0)은 매끄러운 돌, 바깥 두 줄은 석재 벽돌.
     * 교차로에서는 두 방향의 가운데 줄이 십자로 이어진다. 광장은 전부 석재 벽돌이다.
     */
    static BlockState roadAt(int x, int z) {
        return isMiddle(Math.floorMod(x, PITCH)) || isMiddle(Math.floorMod(z, PITCH)) ? ROAD_MIDDLE : ROAD_EDGE;
    }

    private static boolean isMiddle(int local) {
        return local == 0 || local == PITCH - 1;
    }
}
