package kr.servermod.plot;

import kr.servermod.StartupLog;
import kr.servermod.ServerMod;
import kr.servermod.coin.CoinManager;
import kr.servermod.database.Database;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * 4x8 = 32개 구획의 소유권과 경계 블록을 관리한다.
 *
 * 레거시 PlotManager 를 그대로 옮겼고 좌표/가격/경계 규칙은 손대지 않았다.
 * Bukkit 의존만 걷어냈다: World → ServerLevel, Material → BlockState,
 * BukkitRunnable 반복 작업 → 서버 틱마다 조금씩 처리하는 큐.
 */
public class PlotManager {

    /**
     * 본 월드 부지 한 칸. 10-15 에 2만 → 10만(사용자: "본 서버 땅이 너무 싸다"). 2만은 보통 하루 수입도 안 돼서 첫날 32칸이
     * 다 팔릴 값이었다. 10만이면 보통 사흘 · 열심히 하루쯤 — 2차 부지 월드(1.5만, 무제한)가 싼 쪽으로 남는다.
     */
    public static final long PLOT_PRICE = 100_000L;

    /** 반납 환급. 구매가의 25% 다 — 함부로 사고팔지 못하게 하는 장치다. */
    public static final long SELL_REFUND = 25_000L;

    /**
     * 한 사람이 가질 수 있는 부지 수.
     *
     * <p>제한이 없으면 부자 한 명이 32칸을 다 산다. 열심히 하면 하루 10만을 벌 수 있으니
     * 시즌 안에 가능하다. 예상 인원 20~30명에 상한 4칸이면 수요가 공급을 크게 넘어서
     * 경매가 살아난다 — 대신 먼저 산 여덟 명이면 부지가 동나므로, 중반에 2차 구역을
     * 열 준비를 해둘 것.
     */
    public static final int MAX_PLOTS_PER_PLAYER = 4;

    private static final int PLOT_Y = 69;
    private static final int RESET_COLUMNS_PER_TICK = 8;

    private static final int MIN_X = -80;
    private static final int MAX_X = -44;
    private static final int MIN_Z = 118;
    private static final int MAX_Z = 190;

    /** 블록을 바꾸되 이웃 블록 물리 갱신은 일으키지 않는다 (레거시의 applyPhysics=false). */
    private static final int BLOCK_FLAGS = Block.UPDATE_CLIENTS;

    private final Database database;
    private final CoinManager coinManager;

    private final Map<Integer, Plot> plots = new HashMap<>();

    /** 부지가 누군가에게 넘어간 뒤(구매·낙찰·관리자 지정). 업적 칭호([지주])가 여기 걸린다. */
    private Consumer<UUID> onAcquired = owner -> {
    };

    /** 반납 시 초기화할 좌표를 쌓아두고 틱마다 조금씩 비운다. */
    private final Deque<int[]> resetQueue = new ArrayDeque<>();

    private MinecraftServer server;

    public PlotManager(Database database, CoinManager coinManager) {
        this.database = database;
        this.coinManager = coinManager;

        createPlots();
    }

    /** 서버가 떠서 월드를 만질 수 있게 된 뒤에 호출한다. */
    public void onServerStarted(MinecraftServer server) {
        this.server = server;

        createTable();
        loadOwners();
        updateAllBoundaries();
    }

    private ServerLevel level() {
        return server != null ? server.getLevel(Level.OVERWORLD) : null;
    }

    // =========================
    // 데이터베이스
    // =========================

    private void createTable() {

        String sql = """
                CREATE TABLE IF NOT EXISTS plots (
                    plot_id INTEGER PRIMARY KEY,
                    owner_uuid TEXT
                )
                """;

        try (PreparedStatement statement = database.getConnection().prepareStatement(sql)) {
            statement.executeUpdate();
        } catch (SQLException e) {
            ServerMod.LOGGER.error("부지 테이블 생성에 실패했습니다.", e);
        }
    }

    private void loadOwners() {

        String sql = "SELECT plot_id, owner_uuid FROM plots";

        try (PreparedStatement statement = database.getConnection().prepareStatement(sql);
             ResultSet result = statement.executeQuery()) {

            while (result.next()) {

                Plot plot = plots.get(result.getInt("plot_id"));
                String ownerUuid = result.getString("owner_uuid");

                if (plot == null || ownerUuid == null || ownerUuid.isBlank()) {
                    continue;
                }

                try {
                    plot.setOwner(UUID.fromString(ownerUuid));
                } catch (IllegalArgumentException e) {
                    ServerMod.LOGGER.warn("잘못된 부지 소유자 UUID: {}", ownerUuid);
                }
            }

        } catch (SQLException e) {
            ServerMod.LOGGER.error("부지 소유권 데이터를 불러오지 못했습니다.", e);
        }
    }

    public void savePlot(Plot plot) {

        String sql = """
                INSERT INTO plots (plot_id, owner_uuid)
                VALUES (?, ?)
                ON CONFLICT(plot_id)
                DO UPDATE SET owner_uuid = excluded.owner_uuid
                """;

        try (PreparedStatement statement = database.getConnection().prepareStatement(sql)) {

            statement.setInt(1, plot.getId());

            if (plot.getOwner() == null) {
                statement.setNull(2, Types.VARCHAR);
            } else {
                statement.setString(2, plot.getOwner().toString());
            }

            statement.executeUpdate();

        } catch (SQLException e) {
            ServerMod.LOGGER.error("부지 {}번 저장에 실패했습니다.", plot.getId(), e);
        }
    }

    // =========================
    // 부지 생성
    // =========================

    private void createPlots() {

        int id = 1;

        for (int row = 0; row < 4; row++) {

            int minX = -52 - (row * 9);
            int maxX = -45 - (row * 9);

            for (int column = 0; column < 8; column++) {

                int minZ = 119 + (column * 9);
                int maxZ = 126 + (column * 9);

                plots.put(id, new Plot(id, minX, maxX, minZ, maxZ));
                id++;
            }
        }

        StartupLog.add("부지", plots.size() + "개");
    }

    // =========================
    // 부지 조회
    // =========================

    public Plot getPlot(int id) {
        return plots.get(id);
    }

    public Map<Integer, Plot> getPlots() {
        return plots;
    }

    public Plot getPlotAt(int x, int z) {

        for (Plot plot : plots.values()) {
            if (plot.contains(x, z)) {
                return plot;
            }
        }

        return null;
    }

    public boolean isPlotArea(int x, int z) {
        return x >= MIN_X && x <= MAX_X && z >= MIN_Z && z <= MAX_Z;
    }

    // =========================
    // 구매 / 반납
    // =========================

    /** 이 사람이 가진 부지 수. */
    public int ownedCount(UUID uuid) {

        int count = 0;

        for (Plot plot : plots.values()) {
            if (plot.isOwner(uuid)) {
                count++;
            }
        }

        return count;
    }

    public boolean buyPlot(UUID uuid, int plotId) {

        Plot plot = plots.get(plotId);

        if (plot == null || plot.isOwned()) {
            return false;
        }

        if (ownedCount(uuid) >= MAX_PLOTS_PER_PLAYER) {
            return false;
        }

        if (coinManager.getCoins(uuid) < PLOT_PRICE) {
            return false;
        }

        if (!coinManager.removeCoins(uuid, PLOT_PRICE)) {
            return false;
        }

        plot.setOwner(uuid);

        savePlot(plot);
        updateBoundaries(plot);
        updateAllCorners();

        ServerMod.LOGGER.info("부지 구매: {}번 / {}", plotId, uuid);

        onAcquired.accept(uuid);

        return true;
    }

    public boolean sellPlot(UUID uuid, int plotId) {

        Plot plot = plots.get(plotId);

        if (plot == null || !plot.isOwner(uuid)) {
            return false;
        }

        plot.setOwner(null);
        savePlot(plot);

        coinManager.addCoins(uuid, SELL_REFUND);

        resetPlotArea(plot);
        updateBoundaries(plot);
        updateAllCorners();

        ServerMod.LOGGER.info("부지 반납: {}번 / {} / 환급 {}", plotId, uuid, SELL_REFUND);

        return true;
    }

    // =========================
    // 소유권 직접 관리
    // =========================

    public void setOwner(int plotId, UUID uuid) {

        Plot plot = plots.get(plotId);

        if (plot == null) {
            return;
        }

        plot.setOwner(uuid);

        savePlot(plot);
        updateBoundaries(plot);
        updateAllCorners();

        if (uuid != null) {
            onAcquired.accept(uuid);
        }
    }

    public void onAcquired(Consumer<UUID> listener) {
        this.onAcquired = listener;
    }

    public void removeOwner(int plotId) {
        setOwner(plotId, null);
    }

    /** 경매 낙찰 처리 (코인 이동은 경매 쪽에서 한다). */
    public void transferOwnershipViaAuction(int plotId, UUID newOwner, boolean resetFirst) {

        Plot plot = plots.get(plotId);

        if (plot == null) {
            return;
        }

        if (resetFirst) {
            resetPlotArea(plot);
        }

        setOwner(plotId, newOwner);
    }

    // =========================
    // 부지 초기화 (반납 시)
    // =========================

    /**
     * 한 틱에 전부 처리하면 렉이 걸리므로 좌표를 큐에 넣고 틱마다 조금씩 비운다.
     * 레거시의 BukkitRunnable 틱 분산과 같은 방식.
     */
    private void resetPlotArea(Plot plot) {

        for (int x = plot.getMinX(); x <= plot.getMaxX(); x++) {
            for (int z = plot.getMinZ(); z <= plot.getMaxZ(); z++) {
                resetQueue.add(new int[]{x, z});
            }
        }

        ServerMod.LOGGER.info("부지 {}번 초기화 예약 (대기 {}칸)", plot.getId(), resetQueue.size());
    }

    /** 서버 틱마다 호출된다. */
    public void tick() {

        if (resetQueue.isEmpty()) {
            return;
        }

        ServerLevel level = level();

        if (level == null) {
            resetQueue.clear();
            return;
        }

        BlockState grass = Blocks.GRASS_BLOCK.defaultBlockState();
        BlockState air = Blocks.AIR.defaultBlockState();

        int maxY = level.getMaxY();

        for (int processed = 0; processed < RESET_COLUMNS_PER_TICK && !resetQueue.isEmpty(); processed++) {

            int[] column = resetQueue.poll();
            int x = column[0];
            int z = column[1];

            level.setBlock(new BlockPos(x, PLOT_Y, z), grass, BLOCK_FLAGS);

            for (int y = PLOT_Y + 1; y <= maxY; y++) {
                level.setBlock(new BlockPos(x, y, z), air, BLOCK_FLAGS);
            }
        }

        if (resetQueue.isEmpty()) {
            ServerMod.LOGGER.info("부지 영역 초기화를 마쳤습니다.");
        }
    }

    // =========================
    // 경계 블록
    // =========================

    private void updateAllBoundaries() {

        for (Plot plot : plots.values()) {
            updateBoundaries(plot);
        }

        updateAllCorners();
    }

    /**
     * 이 칸과 맞닿은 칸들(앞뒤·양옆, 최대 넷)과의 경계를 다시 깐다.
     *
     * <p>레거시는 축마다 이웃을 하나(먼저 찾은 쪽 — 번호가 작은 쪽)만 봤다. 그래서 내 칸 둘 사이의 가운데 칸을
     * 반납하면 반대쪽 내 칸과의 경계가 잔디로 남았고, 반대로 사면 안 터졌다. 서버를 다시 켤 때 전부 다시 깔아서
     * 그때까지만 틀려 보였다(10-08 전체 기능 시험에서 찾음). 보호는 소유자로 판정해서 블록 모양과는 상관없었다.
     */
    private void updateBoundaries(Plot plot) {

        ServerLevel level = level();

        if (level == null) {
            return;
        }

        for (Plot neighbor : plots.values()) {

            BlockState state = boundaryState(merged(plot, neighbor));

            if (isAdjacentX(plot, neighbor)) {

                int boundaryX = plot.getMaxX() < neighbor.getMinX()
                        ? plot.getMaxX() + 1
                        : plot.getMinX() - 1;

                for (int z = plot.getMinZ(); z <= plot.getMaxZ(); z++) {
                    level.setBlock(new BlockPos(boundaryX, PLOT_Y, z), state, BLOCK_FLAGS);
                }

            } else if (isAdjacentZ(plot, neighbor)) {

                int boundaryZ = plot.getMaxZ() < neighbor.getMinZ()
                        ? plot.getMaxZ() + 1
                        : plot.getMinZ() - 1;

                for (int x = plot.getMinX(); x <= plot.getMaxX(); x++) {
                    level.setBlock(new BlockPos(x, PLOT_Y, boundaryZ), state, BLOCK_FLAGS);
                }
            }
        }
    }

    /** 같은 사람이 양쪽을 다 가지면 경계를 잔디로 터서 한 필지처럼 보이게 한다. */
    private static boolean merged(Plot a, Plot b) {
        return a.isOwned() && b.isOwned() && a.getOwner().equals(b.getOwner());
    }

    private static BlockState boundaryState(boolean merged) {
        return merged
                ? Blocks.GRASS_BLOCK.defaultBlockState()
                : Blocks.SMOOTH_STONE.defaultBlockState();
    }

    /** 같은 z 줄에서 경계 한 칸을 사이에 두고 붙어 있는지. */
    private static boolean isAdjacentX(Plot plot, Plot other) {
        return other != plot
                && other.getMinZ() == plot.getMinZ() && other.getMaxZ() == plot.getMaxZ()
                && (other.getMaxX() + 2 == plot.getMinX() || plot.getMaxX() + 2 == other.getMinX());
    }

    /** 같은 x 줄에서 경계 한 칸을 사이에 두고 붙어 있는지. */
    private static boolean isAdjacentZ(Plot plot, Plot other) {
        return other != plot
                && other.getMinX() == plot.getMinX() && other.getMaxX() == plot.getMaxX()
                && (other.getMaxZ() + 2 == plot.getMinZ() || plot.getMaxZ() + 2 == other.getMinZ());
    }

    // =========================
    // 코너 (네 부지가 만나는 교차점)
    // =========================

    private void updateAllCorners() {

        ServerLevel level = level();

        if (level == null) {
            return;
        }

        for (int x : boundaryXs()) {
            for (int z : boundaryZs()) {
                updateCorner(level, x, z);
            }
        }
    }

    private static List<Integer> boundaryXs() {

        List<Integer> result = new ArrayList<>();

        for (int x = MIN_X + 1; x < MAX_X; x++) {
            if ((x + 8) % 9 == 0) {
                result.add(x);
            }
        }

        return result;
    }

    private static List<Integer> boundaryZs() {

        List<Integer> result = new ArrayList<>();

        for (int z = MIN_Z + 1; z < MAX_Z; z++) {
            if ((z - 118) % 9 == 0) {
                result.add(z);
            }
        }

        return result;
    }

    private void updateCorner(ServerLevel level, int x, int z) {

        boolean allMerged = allSameOwner(
                getPlotAt(x - 1, z - 1),
                getPlotAt(x + 1, z - 1),
                getPlotAt(x - 1, z + 1),
                getPlotAt(x + 1, z + 1)
        );

        level.setBlock(new BlockPos(x, PLOT_Y, z), boundaryState(allMerged), BLOCK_FLAGS);
    }

    private static boolean allSameOwner(Plot... targets) {

        for (Plot plot : targets) {
            if (plot == null || !plot.isOwned()) {
                return false;
            }
        }

        UUID owner = targets[0].getOwner();

        for (Plot plot : targets) {
            if (!owner.equals(plot.getOwner())) {
                return false;
            }
        }

        return true;
    }

    // =========================
    // 내부 경계 판정
    // =========================

    public boolean isInternalBoundary(int x, int z) {

        if (!isPlotArea(x, z)) {
            return false;
        }

        return isBoundaryX(x) || isBoundaryZ(z);
    }

    private static boolean isBoundaryX(int x) {
        return x > MIN_X && x < MAX_X && (x + 8) % 9 == 0;
    }

    private static boolean isBoundaryZ(int z) {
        return z > MIN_Z && z < MAX_Z && (z - 118) % 9 == 0;
    }

    /** 양쪽 부지를 다 가진 사람만 경계를 건드릴 수 있다. */
    public boolean canModifyBoundary(int x, int z, UUID uuid) {

        if (!isInternalBoundary(x, z)) {
            return false;
        }

        boolean xMatch = isBoundaryX(x);
        boolean zMatch = isBoundaryZ(z);

        // 진짜 코너는 대각선 네 부지를 전부 가져야 허용
        if (xMatch && zMatch) {
            return isOwnedByAll(uuid,
                    getPlotAt(x - 1, z - 1),
                    getPlotAt(x + 1, z - 1),
                    getPlotAt(x - 1, z + 1),
                    getPlotAt(x + 1, z + 1));
        }

        Plot first = null;
        Plot second = null;

        if (xMatch) {
            Plot left = getPlotAt(x - 1, z);
            Plot right = getPlotAt(x + 1, z);

            if (left != null && right != null) {
                first = left;
                second = right;
            }
        }

        if (first == null && zMatch) {
            Plot before = getPlotAt(x, z - 1);
            Plot after = getPlotAt(x, z + 1);

            if (before != null && after != null) {
                first = before;
                second = after;
            }
        }

        return first != null && second != null
                && first.isOwner(uuid) && second.isOwner(uuid);
    }

    private static boolean isOwnedByAll(UUID uuid, Plot... targets) {

        for (Plot plot : targets) {
            if (plot == null || !plot.isOwner(uuid)) {
                return false;
            }
        }

        return true;
    }
}
