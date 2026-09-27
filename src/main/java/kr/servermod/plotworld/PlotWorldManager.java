package kr.servermod.plotworld;

import kr.servermod.ServerMod;
import kr.servermod.coin.CoinManager;
import kr.servermod.database.Database;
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
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 2차 부지 월드 — 평지에 16×16 부지를 원하는 만큼 산다(1차와 달리 개수 제한 없음, 사용자 결정).
 *
 * <p>1차 부지(본 월드 32칸, {@code PlotManager})와는 따로 돈다. 1차는 경매·경계 블록·4칸 제한이
 * 얽혀 있고 이미 게임에서 검증됐다. 칸이 넉넉한 2차에는 경매가 필요 없어서, 1차를 뜯어고치는
 * 대신 새로 만들었다.
 *
 * <p>드나드는 길은 NPC 뿐이다(사용자 결정). 본 월드 부지 NPC → "부지 월드로", 부지 월드
 * 광장의 부지 관리인 → "돌아가기". 돌아갈 때는 넘어오기 전 자리로 보낸다.
 */
public class PlotWorldManager {

    /** 1차(8×8, 2만)의 네 배 넓이. 개수 제한이 없어서 값이 곧 제한이다. */
    public static final long PRICE = 50_000L;

    /** 반납 환급 — 1차와 같이 25%. 함부로 사고팔지 못하게. */
    public static final long REFUND = 12_500L;

    private static final int RESET_COLUMNS_PER_TICK = 8;
    private static final int ACTIONBAR_INTERVAL_TICKS = 10;

    private final Database database;
    private final CoinManager coinManager;

    /** 칸 → 주인. 산 칸만 들어 있다. */
    private final Map<Long, UUID> owners = new HashMap<>();

    /** 넘어오기 전 자리. 돌아가기가 여기로 보낸다. 서버가 꺼지면 날아가고, 그땐 스폰으로. */
    private final Map<UUID, Departure> departures = new HashMap<>();

    /** 플레이어가 마지막으로 서 있던 칸. 칸이 바뀔 때만 액션바를 띄운다. */
    private final Map<UUID, Long> lastCell = new HashMap<>();

    private final Map<UUID, String> nameCache = new HashMap<>();

    private final Deque<int[]> resetQueue = new ArrayDeque<>();

    private MinecraftServer server;
    private int ticks;

    /**
     * 1차 부지 창의 "부지 월드로" 버튼이 꺼내 쓴다. 그 창은 페이지를 오갈 때마다 새로 만들어져서
     * 생성자로 넘기려면 경매 화면까지 전부 고쳐야 했다. 모드 초기화 때 한 번만 정해진다.
     */
    private static PlotWorldManager instance;

    public static PlotWorldManager instance() {
        return instance;
    }

    private record Departure(ServerLevel level, Vec3 position, float yRot, float xRot) {
    }

    public enum BuyResult {
        SUCCESS, TAKEN, NOT_PLOT, NOT_ENOUGH_COINS, FAILED
    }

    public PlotWorldManager(Database database, CoinManager coinManager) {
        this.database = database;
        this.coinManager = coinManager;
    }

    public void register() {
        instance = this;
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            lastCell.remove(handler.getPlayer().getUUID());
        });
        new PlotWorldProtection(this).register();
    }

    public void onServerStarted(MinecraftServer server) {
        this.server = server;
        createTable();
        loadOwners();

        if (level() == null) {
            ServerMod.LOGGER.error("부지 월드({})가 없습니다. 차원 파일이 읽히지 않았습니다.", PlotWorld.KEY.identifier());
        }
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

        owners.remove(cell.key());
        coinManager.addCoins(uuid, REFUND);
        reset(cell);

        ServerMod.LOGGER.info("부지 월드 반납: {} / {}", cell.label(), player.getName().getString());
        return true;
    }

    // =========================
    // 오가기
    // =========================

    /** 본 월드에서 넘어온다. 지금 자리를 기억해 뒀다가 돌아갈 때 쓴다. */
    public void enter(ServerPlayer player) {

        ServerLevel level = level();

        if (level == null) {
            player.sendSystemMessage(Component.literal("부지 월드를 열 수 없습니다.").withStyle(ChatFormatting.RED));
            return;
        }

        departures.put(player.getUUID(), new Departure(player.level(), player.position(),
                player.getYRot(), player.getXRot()));

        BlockPos arrival = PlotWorld.arrival();
        teleport(player, level, Vec3.atBottomCenterOf(arrival), 180.0F);

        player.sendSystemMessage(Component.literal("부지 월드에 왔습니다. 광장의 부지 관리인에게 말을 거세요.")
                .withStyle(ChatFormatting.GREEN));
    }

    /** 넘어오기 전 자리로. 기억이 없으면(서버 재시작 등) 스폰으로. */
    public void leave(ServerPlayer player) {

        Departure departure = departures.remove(player.getUUID());

        TeleportTransition transition = departure == null
                ? TeleportTransition.createDefault(player, TeleportTransition.DO_NOTHING)
                : new TeleportTransition(departure.level(), departure.position(), Vec3.ZERO,
                        departure.yRot(), departure.xRot(), TeleportTransition.DO_NOTHING);

        player.teleport(transition);
        playTeleportSound(player);
    }

    /** 칸 앞 도로로 데려다준다. 부지 월드 안에서만 쓴다(창에서 고른 칸으로 이동). */
    public void goTo(ServerPlayer player, PlotWorld.Cell cell) {

        ServerLevel level = level();

        if (level == null) {
            return;
        }

        // 부지 월드 밖에서 바로 칸으로 가는 길은 없다 — 들어올 때의 자리를 기억해야 돌아갈 수 있다
        if (!isPlotWorld(player.level())) {
            departures.put(player.getUUID(), new Departure(player.level(), player.position(),
                    player.getYRot(), player.getXRot()));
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
            text = Component.literal(cell.label() + " 빈 부지 · " + PRICE + " 코인 — 광장의 부지 관리인에게서 삽니다")
                    .withStyle(ChatFormatting.GRAY);
        } else if (owner.equals(player.getUUID())) {
            text = Component.literal(cell.label() + " 내 부지").withStyle(ChatFormatting.GREEN);
        } else {
            text = Component.literal(cell.label() + " " + ownerName(owner) + "님의 부지").withStyle(ChatFormatting.WHITE);
        }

        player.sendOverlayMessage(text);
    }

    /** 반납한 칸의 블록을 기둥 단위로 큐에 넣는다. 한 번에 다 하면 서버가 멈칫한다. */
    private void reset(PlotWorld.Cell cell) {

        ServerLevel level = level();

        if (level == null) {
            return;
        }

        // 액자·갑옷 거치대·떨어진 아이템 같은 것부터 치운다
        AABB box = new AABB(cell.minX(), PlotWorld.BEDROCK_Y, cell.minZ(),
                cell.maxX() + 1, level.getMaxY() + 1, cell.maxZ() + 1);

        for (Entity entity : level.getEntities((Entity) null, box, e -> !(e instanceof Player))) {
            entity.discard();
        }

        for (int x = cell.minX(); x <= cell.maxX(); x++) {
            for (int z = cell.minZ(); z <= cell.maxZ(); z++) {
                resetQueue.add(new int[]{x, z});
            }
        }
    }

    private void processReset() {

        ServerLevel level = level();

        if (level == null || resetQueue.isEmpty()) {
            return;
        }

        int maxY = level.getMaxY();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();

        for (int done = 0; done < RESET_COLUMNS_PER_TICK && !resetQueue.isEmpty(); done++) {

            int[] column = resetQueue.poll();

            for (int y = PlotWorld.BEDROCK_Y + 1; y <= maxY; y++) {

                BlockState want = groundAt(y);
                pos.set(column[0], y, column[1]);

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

        ServerMod.LOGGER.info("부지 월드: 팔린 칸 {}개를 불러왔습니다.", owners.size());
    }
}
