package kr.servermod.plotworld;

import kr.servermod.StartupLog;
import kr.servermod.ServerMod;
import kr.servermod.coin.CoinManager;
import kr.servermod.database.Database;
import kr.servermod.npc.NpcPosition;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * 2차 부지 월드 — 평지에 16×16 부지를 원하는 만큼 산다(1차와 달리 개수 제한 없음, 사용자 결정).
 *
 * <p>1차 부지(본 월드 32칸, {@code PlotManager})와는 따로 돈다. 1차는 경매·경계 블록·4칸 제한이
 * 얽혀 있고 이미 게임에서 검증됐다. 칸이 넉넉한 2차에는 경매가 필요 없어서, 1차를 뜯어고치는
 * 대신 새로 만들었다.
 *
 * <p>드나드는 길은 NPC 뿐이다(사용자 결정). 본 월드의 부지 이동 주민을 우클릭하면 부지 관리인
 * 앞으로, 부지 관리인의 "돌아가기"는 부지 이동 주민 앞으로. 두 NPC 를 어디로 옮기든 도착 자리가
 * 따라간다 — 좌표를 따로 적어둘 곳이 없다.
 */
public class PlotWorldManager {

    /**
     * 1차(본 월드 8×8, 2만)보다 조금 싸다. 넓이는 네 배지만 본 월드에서 안 보이는 땅이라
     * 값어치가 덜하다(사용자 판단, 09-27). 처음엔 5만이었다.
     */
    public static final long PRICE = 15_000L;

    /** 반납 환급 — 1차와 같이 25%. 함부로 사고팔지 못하게. */
    public static final long REFUND = 3_750L;

    private static final int RESET_COLUMNS_PER_TICK = 8;
    private static final int ACTIONBAR_INTERVAL_TICKS = 10;

    /** 부지 사이 도로 폭. 칸 둘레로 이만큼이 이 칸과 맞닿은 도로다. */
    private static final int ROAD_WIDTH = PlotWorld.PITCH - PlotWorld.PLOT_SIZE;

    private final Database database;
    private final CoinManager coinManager;

    /** 칸 → 주인. 산 칸만 들어 있다. */
    private final Map<Long, UUID> owners = new HashMap<>();

    /** 플레이어가 마지막으로 서 있던 칸. 칸이 바뀔 때만 액션바를 띄운다. */
    private final Map<UUID, Long> lastCell = new HashMap<>();

    private final Map<UUID, String> nameCache = new HashMap<>();

    /** 되돌릴 기둥 하나. 도로면 맨 위를 풀 대신 도로 블록으로 깐다. */
    private record Column(int x, int z, boolean road) {
    }

    private final Deque<Column> resetQueue = new ArrayDeque<>();

    private MinecraftServer server;
    private int ticks;

    /** 본 월드의 부지 이동 주민 / 부지 월드의 부지 관리인 자리. NpcManager 가 넣어준다. */
    private Supplier<NpcPosition> worldAnchor = () -> null;
    private Supplier<NpcPosition> plotAnchor = () -> null;

    public enum BuyResult {
        SUCCESS, TAKEN, NOT_PLOT, NOT_ENOUGH_COINS, FAILED
    }

    public PlotWorldManager(Database database, CoinManager coinManager) {
        this.database = database;
        this.coinManager = coinManager;
        PlotWorld.setOwnerLookup(cell -> owners.get(cell.key()));
    }

    public void register() {
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            lastCell.remove(handler.getPlayer().getUUID());
        });
        new PlotWorldProtection().register();
    }

    public void onServerStarted(MinecraftServer server) {
        this.server = server;
        createTable();
        loadOwners();

        if (level() == null) {
            ServerMod.LOGGER.error("부지 월드({})가 없습니다. 차원 파일이 읽히지 않았습니다.", PlotWorld.KEY.identifier());
        }
    }

    public void setAnchors(Supplier<NpcPosition> worldAnchor, Supplier<NpcPosition> plotAnchor) {
        this.worldAnchor = worldAnchor;
        this.plotAnchor = plotAnchor;
    }

    public ServerLevel level() {
        return server == null ? null : server.getLevel(PlotWorld.KEY);
    }

    public static boolean isPlotWorld(net.minecraft.world.level.Level level) {
        return level.dimension() == PlotWorld.KEY;
    }

    // =========================
    // 조회
    // =========================

    public UUID owner(PlotWorld.Cell cell) {
        return owners.get(cell.key());
    }

    public boolean isOwner(UUID uuid, PlotWorld.Cell cell) {
        return uuid.equals(owners.get(cell.key()));
    }

    /** 이 사람이 가진 칸들 — 광장에서 가까운 순. */
    public List<PlotWorld.Cell> ownedBy(UUID uuid) {

        List<PlotWorld.Cell> cells = new ArrayList<>();

        owners.forEach((key, owner) -> {
            if (owner.equals(uuid)) {
                cells.add(new PlotWorld.Cell((int) (key >> 32), (int) (long) key));
            }
        });

        cells.sort(Comparator.comparingInt((PlotWorld.Cell c) -> Math.abs(c.x()) + Math.abs(c.z()))
                .thenComparingInt(PlotWorld.Cell::z)
                .thenComparingInt(PlotWorld.Cell::x));

        return cells;
    }

    /** 창에 보여줄 주인 이름. DB 의 players 표에서 한 번 읽고 기억해 둔다. */
    public String ownerName(UUID uuid) {
        return nameCache.computeIfAbsent(uuid, id -> {
            String name = coinManager.getName(id);
            return name == null ? "알 수 없음" : name;
        });
    }

    public long coins(ServerPlayer player) {
        return coinManager.getCoins(player.getUUID());
    }

    // =========================
    // 사기 / 반납
    // =========================

    public BuyResult buy(ServerPlayer player, PlotWorld.Cell cell) {

        if (!cell.isPlot()) {
            return BuyResult.NOT_PLOT;
        }

        if (owners.containsKey(cell.key())) {
            return BuyResult.TAKEN;
        }

        UUID uuid = player.getUUID();

        if (!coinManager.removeCoins(uuid, PRICE)) {
            return BuyResult.NOT_ENOUGH_COINS;
        }

        String sql = "INSERT INTO plot_world_plots (x, z, owner, bought_at) VALUES (?, ?, ?, ?)";

        try (PreparedStatement statement = database.getConnection().prepareStatement(sql)) {
            statement.setInt(1, cell.x());
            statement.setInt(2, cell.z());
            statement.setString(3, uuid.toString());
            statement.setLong(4, System.currentTimeMillis());
            statement.executeUpdate();
        } catch (SQLException e) {
            // 같은 칸을 동시에 샀거나 DB 가 막혔다. 코인은 돌려준다
            ServerMod.LOGGER.error("부지 월드 구매 기록 실패: {} / {}", cell.label(), uuid, e);
            coinManager.addCoins(uuid, PRICE);
            return BuyResult.FAILED;
        }

        owners.put(cell.key(), uuid);
        nameCache.put(uuid, player.getName().getString());
        lastCell.remove(uuid);

        ServerMod.LOGGER.info("부지 월드 구매: {} / {}", cell.label(), player.getName().getString());
        return BuyResult.SUCCESS;
    }

    /** 반납 — 25% 를 돌려주고 칸을 처음 상태로 되돌린다. */
    public boolean sell(ServerPlayer player, PlotWorld.Cell cell) {

        UUID uuid = player.getUUID();

        if (!isOwner(uuid, cell)) {
            return false;
        }

        try (PreparedStatement statement = database.getConnection().prepareStatement(
                "DELETE FROM plot_world_plots WHERE x = ? AND z = ? AND owner = ?")) {
            statement.setInt(1, cell.x());
            statement.setInt(2, cell.z());
            statement.setString(3, uuid.toString());
            statement.executeUpdate();
        } catch (SQLException e) {
            ServerMod.LOGGER.error("부지 월드 반납 기록 실패: {} / {}", cell.label(), uuid, e);
            return false;
        }

        // 이 칸 덕분에 내 땅이던 도로 — 주인이 빠지면 아무도 못 쓰는 도로로 돌아가니 같이 치운다
        List<Column> mergedRoads = mergedRoads(cell, uuid);

        owners.remove(cell.key());
        coinManager.addCoins(uuid, REFUND);
        reset(cell, mergedRoads);

        ServerMod.LOGGER.info("부지 월드 반납: {} / {}", cell.label(), player.getName().getString());
        return true;
    }

    // =========================
    // 오가기
    // =========================

    /** 부지 이동 주민을 우클릭하면 — 부지 관리인 앞으로. */
    public void enter(ServerPlayer player) {

        ServerLevel level = level();

        if (level == null) {
            player.sendSystemMessage(Component.literal("부지 월드를 열 수 없습니다.").withStyle(ChatFormatting.RED));
            return;
        }

        NpcPosition anchor = plotAnchor.get();

        if (anchor == null) {
            teleport(player, level, Vec3.atBottomCenterOf(PlotWorld.arrival()), 180.0F);
        } else {
            teleport(player, level, front(anchor), anchor.yaw() + 180.0F);
        }

        player.sendSystemMessage(Component.literal("부지 월드에 왔습니다. 부지 관리인에게 말을 거세요.")
                .withStyle(ChatFormatting.GREEN));
    }

    /** 부지 관리인의 "돌아가기" — 본 월드의 부지 이동 주민 앞으로. */
    public void leave(ServerPlayer player) {

        NpcPosition anchor = worldAnchor.get();

        if (anchor == null || server == null) {
            player.teleport(TeleportTransition.createDefault(player, TeleportTransition.DO_NOTHING));
            playTeleportSound(player);
            return;
        }

        teleport(player, server.overworld(), front(anchor), anchor.yaw() + 180.0F);
    }

    /** NPC 가 바라보는 쪽으로 두 칸 앞 — 도착하면 NPC 를 마주 보고 선다. */
    private static Vec3 front(NpcPosition npc) {
        double rad = Math.toRadians(npc.yaw());
        return new Vec3(npc.x() - Math.sin(rad) * 2.0, npc.y(), npc.z() + Math.cos(rad) * 2.0);
    }

    /** 칸 앞 도로로 데려다준다. 부지 관리인 창에서 고른 칸으로 이동할 때. */
    public void goTo(ServerPlayer player, PlotWorld.Cell cell) {

        ServerLevel level = level();

        if (level == null) {
            return;
        }

        // 도로 위, 부지를 바라보게(북쪽)
        teleport(player, level, Vec3.atBottomCenterOf(cell.entrance()), 180.0F);
    }

    private void teleport(ServerPlayer player, ServerLevel level, Vec3 position, float yRot) {
        player.teleport(new TeleportTransition(level, position, Vec3.ZERO, yRot, 0.0F,
                TeleportTransition.DO_NOTHING));
        playTeleportSound(player);
    }

    private static void playTeleportSound(ServerPlayer player) {
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.6f, 1.2f);
    }

    // =========================
    // 틱 — 반납한 칸 되돌리기, 칸 이름 띄우기
    // =========================

    public void tick() {

        if (server == null) {
            return;
        }

        processReset();

        if (++ticks % ACTIONBAR_INTERVAL_TICKS != 0) {
            return;
        }

        ServerLevel level = level();

        if (level == null) {
            return;
        }

        for (ServerPlayer player : level.players()) {
            showCell(player);
        }
    }

    /** 다른 칸에 들어서면 액션바에 "(3, -5) 빈 부지 · 5만 코인" 처럼 띄운다. 도로 위에선 조용히. */
    private void showCell(ServerPlayer player) {

        PlotWorld.Cell cell = PlotWorld.plotAt(player.blockPosition());
        Long key = cell == null ? null : cell.key();

        if (java.util.Objects.equals(lastCell.get(player.getUUID()), key)) {
            return;
        }

        if (key == null) {
            lastCell.remove(player.getUUID());
            return;
        }

        lastCell.put(player.getUUID(), key);

        UUID owner = owners.get(key);
        Component text;

        if (owner == null) {
            text = Component.literal(cell.label() + " 빈 부지 · " + PRICE + " 잎 — 부지 관리인에게서 삽니다")
                    .withStyle(ChatFormatting.GRAY);
        } else if (owner.equals(player.getUUID())) {
            text = Component.literal(cell.label() + " 내 부지").withStyle(ChatFormatting.GREEN);
        } else {
            text = Component.literal(cell.label() + " " + ownerName(owner) + "님의 부지").withStyle(ChatFormatting.WHITE);
        }

        player.sendOverlayMessage(text);
    }

    /**
     * 반납한 칸(과 그 칸 덕분에 합쳐져 있던 도로)의 블록을 기둥 단위로 큐에 넣는다.
     * 한 번에 다 하면 서버가 멈칫한다.
     */
    private void reset(PlotWorld.Cell cell, List<Column> mergedRoads) {

        ServerLevel level = level();

        if (level == null) {
            return;
        }

        Set<Long> roadColumns = new HashSet<>();
        mergedRoads.forEach(column -> roadColumns.add(BlockPos.asLong(column.x(), 0, column.z())));

        // 액자·갑옷 거치대·떨어진 아이템 같은 것부터 치운다. 둘레 도로는 합쳐져 있던 곳만
        AABB box = new AABB(cell.minX() - ROAD_WIDTH, PlotWorld.BEDROCK_Y, cell.minZ() - ROAD_WIDTH,
                cell.maxX() + 1 + ROAD_WIDTH, level.getMaxY() + 1, cell.maxZ() + 1 + ROAD_WIDTH);

        for (Entity entity : level.getEntities((Entity) null, box, e -> !(e instanceof Player))) {

            BlockPos at = entity.blockPosition();

            if (cell.equals(PlotWorld.plotAt(at)) || roadColumns.contains(BlockPos.asLong(at.getX(), 0, at.getZ()))) {
                entity.discard();
            }
        }

        for (int x = cell.minX(); x <= cell.maxX(); x++) {
            for (int z = cell.minZ(); z <= cell.maxZ(); z++) {
                resetQueue.add(new Column(x, z, false));
            }
        }

        resetQueue.addAll(mergedRoads);
    }

    /** 반납 확인 창에서 "붙은 도로에 지은 것도 사라진다"를 띄울지. */
    public boolean hasMergedRoads(PlotWorld.Cell cell, UUID owner) {
        return !mergedRoads(cell, owner).isEmpty();
    }

    /** 이 칸 둘레 도로 중 지금 owner 땅인 기둥 — 이웃 내 칸과 합쳐진 도로·교차로. */
    private static List<Column> mergedRoads(PlotWorld.Cell cell, UUID owner) {

        List<Column> columns = new ArrayList<>();

        for (int x = cell.minX() - ROAD_WIDTH; x <= cell.maxX() + ROAD_WIDTH; x++) {
            for (int z = cell.minZ() - ROAD_WIDTH; z <= cell.maxZ() + ROAD_WIDTH; z++) {
                if (!PlotWorld.isInsideCell(x, z) && owner.equals(PlotWorld.ownerAt(x, z))) {
                    columns.add(new Column(x, z, true));
                }
            }
        }

        return columns;
    }

    private void processReset() {

        ServerLevel level = level();

        if (level == null || resetQueue.isEmpty()) {
            return;
        }

        int maxY = level.getMaxY();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();

        for (int done = 0; done < RESET_COLUMNS_PER_TICK && !resetQueue.isEmpty(); done++) {

            Column column = resetQueue.poll();

            // 그 사이 이웃 칸을 다시 사서 또 합쳐졌으면 손대지 않는다
            if (column.road() && PlotWorld.ownerAt(column.x(), column.z()) != null) {
                continue;
            }

            for (int y = PlotWorld.BEDROCK_Y + 1; y <= maxY; y++) {

                BlockState want = y == PlotWorld.SURFACE_Y && column.road()
                        ? PlotWorld.roadAt(column.x(), column.z())
                        : groundAt(y);
                pos.set(column.x(), y, column.z());

                if (level.getBlockState(pos) != want) {
                    level.setBlock(pos, want, Block.UPDATE_CLIENTS);
                }
            }
        }
    }

    /** 처음 생성된 땅의 층 — 차원 파일의 층 쌓기와 같다. */
    private static BlockState groundAt(int y) {
        if (y < PlotWorld.SURFACE_Y - 3) {
            return Blocks.STONE.defaultBlockState();
        }
        if (y < PlotWorld.SURFACE_Y) {
            return Blocks.DIRT.defaultBlockState();
        }
        if (y == PlotWorld.SURFACE_Y) {
            return Blocks.GRASS_BLOCK.defaultBlockState();
        }
        return Blocks.AIR.defaultBlockState();
    }

    // =========================
    // DB
    // =========================

    private void createTable() {

        String sql = """
                CREATE TABLE IF NOT EXISTS plot_world_plots (
                    -- 칸 번호 (블록 좌표가 아니다. PlotWorld.Cell)
                    x INTEGER NOT NULL,
                    z INTEGER NOT NULL,
                    owner TEXT NOT NULL,
                    bought_at INTEGER NOT NULL,
                    PRIMARY KEY (x, z)
                )
                """;

        try (PreparedStatement statement = database.getConnection().prepareStatement(sql)) {
            statement.executeUpdate();
        } catch (SQLException e) {
            ServerMod.LOGGER.error("부지 월드 표 생성에 실패했습니다.", e);
        }
    }

    private void loadOwners() {

        owners.clear();

        try (PreparedStatement statement = database.getConnection().prepareStatement(
                "SELECT x, z, owner FROM plot_world_plots");
             ResultSet result = statement.executeQuery()) {

            while (result.next()) {
                PlotWorld.Cell cell = new PlotWorld.Cell(result.getInt("x"), result.getInt("z"));
                owners.put(cell.key(), UUID.fromString(result.getString("owner")));
            }

        } catch (SQLException | IllegalArgumentException e) {
            ServerMod.LOGGER.error("부지 월드 주인 목록을 읽지 못했습니다.", e);
        }

        StartupLog.add("부지 월드", "팔린 칸 " + owners.size() + "개");
    }
}
