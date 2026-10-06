package kr.servermod.event;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import kr.servermod.ServerMod;
import kr.servermod.coin.CoinManager;
import kr.servermod.database.Database;
import kr.servermod.gui.Sounds;
import kr.servermod.npc.NpcPosition;
import kr.servermod.pass.SeasonPass;
import kr.servermod.pass.SeasonPassManager;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.npc.wanderingtrader.WanderingTrader;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/**
 * 떠돌이 상인 이벤트(아이디어 5, 10-06) — 3~5시간마다 정해 둔 자리에 떠돌이 상인이 30분 동안 와서
 * 큰 납품 하나({@link TraderRequest})를 부탁한다. 접속한 사람 누구나 각자 한 번씩 해낼 수 있다 —
 * 먼저 한 사람이 가져가는 게 아니라서 늦게 온 사람도 손해가 없다.
 *
 * <ul>
 *   <li>자리는 관리자가 {@code /상인이벤트 위치} 로 정한다. <b>정하기 전엔 저절로 열리지 않는다</b> — 엉뚱한 데 서지 않게.
 *       자리는 설정 파일({@code log_servermod-event.json})이라 오픈 날 DB 를 새로 만들어도 남는다.</li>
 *   <li>진행 중인 이벤트·누가 해냈는지·다음 시각은 DB 에 둬서 재시작해도 이어진다.</li>
 *   <li>상인은 바닐라 떠돌이 상인에 태그를 붙인 것이라 클라이언트 모드가 필요 없다. 끝나면 치우고, 닫힌 청크에
 *       남아 있던 것은 다시 열릴 때(ENTITY_LOAD) 지운다.</li>
 *   <li><b>한 번에 다 내야 한다</b> — 나눠 내게 하면 다 못 채우고 끝났을 때 낸 물건을 돌려줄 길이 없다.</li>
 * </ul>
 */
public final class TraderEvent {

    public static final String TAG = "log_servermod_trader";

    private static final long LENGTH_MS = 30 * 60_000L;
    private static final long WARN_MS = 5 * 60_000L;
    private static final long GAP_MIN_MS = 3 * 3_600_000L;
    private static final long GAP_MAX_MS = 5 * 3_600_000L;

    private static final int CHECK_TICKS = 20;
    private static final int ENSURE_TICKS = 1200;

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    public enum StartResult { STARTED, ALREADY_RUNNING, NO_PLACE }

    public enum DeliverResult { SUCCESS, NOT_ACTIVE, ALREADY, NOT_ENOUGH, FAILED }

    /** 진행 중인 이벤트. */
    public record Active(int id, TraderRequest request, long endsAt) {
    }

    private final Database database;
    private final CoinManager coins;
    private final SeasonPassManager pass;
    private final Random random = new Random();

    private MinecraftServer server;

    /** 상인이 설 자리. null 이면 아직 안 정함 — 저절로 열리지 않는다. */
    private NpcPosition place;

    private Active active;
    private final Set<UUID> done = new HashSet<>();
    private boolean warned;
    private long nextAt;

    /** 지금 열린 청크에 있는 이번 이벤트의 상인. */
    private final Set<WanderingTrader> traders = Collections.newSetFromMap(new IdentityHashMap<>());

    private int sinceCheck;
    private int sinceEnsure;

    public TraderEvent(Database database, CoinManager coins, SeasonPassManager pass) {
        this.database = database;
        this.coins = coins;
        this.pass = pass;
    }

    public void register() {

        UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {

            if (level.isClientSide() || !(player instanceof ServerPlayer serverPlayer)
                    || !(entity instanceof WanderingTrader trader) || !trader.entityTags().contains(TAG)) {
                return InteractionResult.PASS;
            }

            // 양손 모두 들어온다 — 한쪽만 열고, 둘 다 막아야 바닐라 거래 화면이 안 뜬다
            if (hand == InteractionHand.MAIN_HAND && active != null) {
                Sounds.greet(serverPlayer);
                TraderEventGui.open(serverPlayer, this);
            }

            return InteractionResult.SUCCESS;
        });

        ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
            if (entity instanceof WanderingTrader trader && trader.entityTags().contains(TAG)) {
                if (active != null && trader.entityTags().contains(eventTag(active.id))) {
                    traders.add(trader);
                } else {
                    // 끝난 이벤트의 상인이 닫힌 청크에 남아 있었다
                    trader.discard();
                }
            }
        });

        ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> traders.remove(entity));
    }

    public void onServerStarted(MinecraftServer server) {

        this.server = server;
        place = loadPlace();
        createTables();
        loadState();
    }

    public void tick() {

        if (server == null) {
            return;
        }

        if (++sinceEnsure >= ENSURE_TICKS) {
            sinceEnsure = 0;
            ensureTrader();
        }

        if (++sinceCheck < CHECK_TICKS) {
            return;
        }

        sinceCheck = 0;
        long now = System.currentTimeMillis();

        if (active != null) {
            if (now >= active.endsAt) {
                end();
            } else if (!warned && active.endsAt - now <= WARN_MS) {
                warned = true;
                broadcast(Component.literal("떠돌이 상인이 " + WARN_MS / 60_000 + "분 뒤 떠납니다."));
            }
            return;
        }

        // 아무도 없을 때 열면 아무도 못 본다 — 누가 들어오면 그때 연다
        if (place != null && now >= nextAt && server.getPlayerList().getPlayerCount() > 0) {
            start(null);
        }
    }

    // =========================
    // 열고 닫기
    // =========================

    /** 정해 둔 자리에 지금 연다. 부탁이 null 이면 아무거나(지난번과 다른 것). */
    public StartResult start(TraderRequest request) {

        if (active != null) {
            return StartResult.ALREADY_RUNNING;
        }

        if (place == null) {
            return StartResult.NO_PLACE;
        }

        startAt(server.overworld(), place, request != null ? request : pickRequest());
        return StartResult.STARTED;
    }

    /** 그 자리에 연다 — 시험은 정해 둔 자리 대신 여기로 부른다. 세운 상인을 돌려준다(못 세웠으면 null). */
    public WanderingTrader startAt(ServerLevel level, NpcPosition at, TraderRequest request) {

        long now = System.currentTimeMillis();
        int id = insertEvent(request, now, now + LENGTH_MS);

        if (id < 0) {
            return null;
        }

        active = new Active(id, request, now + LENGTH_MS);
        done.clear();
        warned = false;

        level.getChunkAt(at.blockPos());
        WanderingTrader trader = spawn(level, at, id);

        broadcast(Component.literal("떠돌이 상인이 왔습니다! " + LENGTH_MS / 60_000 + "분 동안 ")
                .append(Component.literal(request.describe()).withStyle(ChatFormatting.WHITE))
                .append(Component.literal("를 구합니다. 해 주면 "))
                .append(Component.literal(String.format("%,d", request.reward()) + " 잎")
                        .withStyle(ChatFormatting.YELLOW))
                .append(Component.literal(" · 시즌패스 +" + SeasonPass.EVENT_POINTS + "점 (상인 자리 "
                        + at.blockPos().toShortString() + ")")));

        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            Sounds.ding(player);
        }

        ServerMod.LOGGER.info("떠돌이 상인 이벤트 {}번 시작: {}", id, request.describe());
        return trader;
    }

    /** 지금 끝낸다. 상인을 치우고 다음 시각을 정한다. */
    public boolean end() {

        if (active == null) {
            return false;
        }

        markEnded(active.id);

        for (WanderingTrader trader : traders) {
            trader.discard();
        }
        traders.clear();

        broadcast(Component.literal(done.isEmpty()
                ? "떠돌이 상인이 떠났습니다. 이번엔 아무도 부탁을 들어주지 못했습니다."
                : "떠돌이 상인이 떠났습니다. " + done.size() + "명이 부탁을 들어줬습니다."));

        ServerMod.LOGGER.info("떠돌이 상인 이벤트 {}번 끝: {}명", active.id, done.size());
        active = null;
        done.clear();
        scheduleNext(System.currentTimeMillis());
        return true;
    }

    private TraderRequest pickRequest() {

        TraderRequest last = lastRequest();
        List<TraderRequest> choices = new ArrayList<>(TraderRequest.POOL);

        if (last != null && choices.size() > 1) {
            choices.remove(last);
        }

        return choices.get(random.nextInt(choices.size()));
    }

    private void scheduleNext(long from) {
        nextAt = from + GAP_MIN_MS + (long) (random.nextDouble() * (GAP_MAX_MS - GAP_MIN_MS));
        saveNextAt();
    }

    // =========================
    // 납품
    // =========================

    public DeliverResult deliver(ServerPlayer player) {

        if (active == null) {
            return DeliverResult.NOT_ACTIVE;
        }

        if (done.contains(player.getUUID())) {
            return DeliverResult.ALREADY;
        }

        TraderRequest request = active.request;

        if (countInBag(player, request) < request.amount()) {
            return DeliverResult.NOT_ENOUGH;
        }

        // 기록을 먼저 — 기본 키가 두 번 받는 걸 막는다
        if (!recordDone(active.id, player.getUUID())) {
            return DeliverResult.FAILED;
        }

        done.add(player.getUUID());
        take(player, request);
        coins.addCoins(player.getUUID(), request.reward());
        pass.onTraderEvent(player);

        Sounds.achievement(player);
        player.sendSystemMessage(Component.literal("[이벤트] ").withStyle(ChatFormatting.GOLD)
                .append(Component.literal("떠돌이 상인: 정말 고맙네! ").withStyle(ChatFormatting.YELLOW))
                .append(Component.literal("+" + String.format("%,d", request.reward()) + " 잎")
                        .withStyle(ChatFormatting.GREEN)));
        broadcast(Component.literal(player.getName().getString() + " 님이 떠돌이 상인의 부탁을 들어줬습니다!"));

        ServerMod.LOGGER.info("떠돌이 상인 이벤트 {}번: {} 해냄", active.id, player.getName().getString());
        return DeliverResult.SUCCESS;
    }

    /** 가방(보조 손 포함)에 이 부탁이 받는 물건이 몇 개 있는지. */
    public static int countInBag(ServerPlayer player, TraderRequest request) {

        Inventory inventory = player.getInventory();
        int count = 0;

        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            ItemStack stack = inventory.getItem(slot);
            if (request.accepts(stack)) {
                count += stack.getCount();
            }
        }

        return count;
    }

    private static void take(ServerPlayer player, TraderRequest request) {

        Inventory inventory = player.getInventory();
        int left = request.amount();

        for (int slot = 0; slot < inventory.getContainerSize() && left > 0; slot++) {
            ItemStack stack = inventory.getItem(slot);
            if (request.accepts(stack)) {
                int taken = Math.min(left, stack.getCount());
                stack.shrink(taken);
                left -= taken;
            }
        }
    }

    // =========================
    // 조회 · 자리
    // =========================

    public Active active() {
        return active;
    }

    public boolean hasDone(ServerPlayer player) {
        return done.contains(player.getUUID());
    }

    public int doneCount() {
        return done.size();
    }

    public long msLeft() {
        return active == null ? 0 : Math.max(0, active.endsAt - System.currentTimeMillis());
    }

    /** 다음 이벤트까지(밀리초). 자리를 안 정했으면 -1. */
    public long msUntilNext() {
        return place == null ? -1 : Math.max(0, nextAt - System.currentTimeMillis());
    }

    public NpcPosition place() {
        return place;
    }

    /** 관리자가 선 자리로 정한다. 진행 중이면 상인도 옮긴다. */
    public void setPlace(NpcPosition at) {

        place = at;
        savePlace(at);

        if (active != null) {
            traders.forEach(Entity::discard);
            traders.clear();
            server.overworld().getChunkAt(at.blockPos());
            spawn(server.overworld(), at, active.id);
        }
    }

    // =========================
    // 상인
    // =========================

    private static String eventTag(int id) {
        return TAG + "_" + id;
    }

    private WanderingTrader spawn(ServerLevel level, NpcPosition at, int id) {

        WanderingTrader trader = EntityTypes.WANDERING_TRADER.create(level, EntitySpawnReason.COMMAND);

        if (trader == null) {
            ServerMod.LOGGER.error("떠돌이 상인을 만들지 못했습니다.");
            return null;
        }

        trader.snapTo(at.x(), at.y(), at.z(), at.yaw(), 0.0F);
        trader.setYHeadRot(at.yaw());
        trader.setNoAi(true);
        trader.setInvulnerable(true);
        trader.setSilent(true);
        trader.setPersistenceRequired();
        // 바닐라 상인은 이 시간이 지나면 스스로 사라진다 — 0 이면 안 사라진다. 끝낼 때 우리가 치운다
        trader.setDespawnDelay(0);
        trader.setCustomName(Component.literal("떠돌이 상인").withStyle(ChatFormatting.GOLD));
        trader.setCustomNameVisible(true);
        trader.addTag(TAG);
        trader.addTag(eventTag(id));

        level.addFreshEntity(trader);
        traders.add(trader);
        return trader;
    }

    /** 누가 /kill 했거나 해서 없어졌으면 다시 세운다. 그 청크가 열려 있을 때만. */
    private void ensureTrader() {

        traders.removeIf(Entity::isRemoved);

        if (active == null || place == null || !traders.isEmpty()) {
            return;
        }

        ServerLevel level = server.overworld();
        BlockPos at = place.blockPos();

        if (level.isLoaded(at) && level.areEntitiesLoaded(ChunkPos.pack(at))) {
            spawn(level, place, active.id);
        }
    }

    private void broadcast(Component message) {

        if (server == null) {
            return;
        }

        MutableComponent line = Component.literal("[이벤트] ").withStyle(ChatFormatting.GOLD)
                .append(message.copy().withStyle(ChatFormatting.YELLOW));
        server.getPlayerList().broadcastSystemMessage(line, false);
    }

    // =========================
    // 자리 설정 파일
    // =========================

    private static Path placePath() {
        return FabricLoader.getInstance().getConfigDir().resolve(ServerMod.MOD_ID + "-event.json");
    }

    private static NpcPosition loadPlace() {

        Path path = placePath();

        if (!Files.exists(path)) {
            return null;
        }

        try {
            JsonObject root = GSON.fromJson(Files.readString(path, StandardCharsets.UTF_8), JsonObject.class);

            if (root == null || !root.has("trader")) {
                return null;
            }

            JsonObject at = root.getAsJsonObject("trader");
            return new NpcPosition(at.get("x").getAsDouble(), at.get("y").getAsDouble(),
                    at.get("z").getAsDouble(), at.get("yaw").getAsFloat());

        } catch (IOException | RuntimeException e) {
            ServerMod.LOGGER.error("떠돌이 상인 자리를 읽지 못했습니다 — 저절로 열리지 않습니다.", e);
            return null;
        }
    }

    private static void savePlace(NpcPosition at) {

        JsonObject trader = new JsonObject();
        trader.addProperty("x", at.x());
        trader.addProperty("y", at.y());
        trader.addProperty("z", at.z());
        trader.addProperty("yaw", at.yaw());

        JsonObject root = new JsonObject();
        root.add("trader", trader);

        try {
            Files.writeString(placePath(), GSON.toJson(root), StandardCharsets.UTF_8);
        } catch (IOException e) {
            ServerMod.LOGGER.error("떠돌이 상인 자리를 저장하지 못했습니다.", e);
        }
    }

    // =========================
    // DB
    // =========================

    private void createTables() {

        String events = """
                CREATE TABLE IF NOT EXISTS trader_event (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    request TEXT NOT NULL,
                    started_at INTEGER NOT NULL,
                    ends_at INTEGER NOT NULL,
                    -- 1 이면 끝남
                    ended INTEGER NOT NULL DEFAULT 0
                )
                """;

        String done = """
                CREATE TABLE IF NOT EXISTS trader_event_done (
                    event_id INTEGER NOT NULL,
                    uuid TEXT NOT NULL,
                    done_at INTEGER NOT NULL,
                    PRIMARY KEY (event_id, uuid)
                )
                """;

        // 한 줄짜리 — 다음 이벤트 시각
        String next = """
                CREATE TABLE IF NOT EXISTS trader_event_next (
                    id INTEGER PRIMARY KEY CHECK (id = 1),
                    next_at INTEGER NOT NULL
                )
                """;

        try (Statement statement = database.getConnection().createStatement()) {
            statement.executeUpdate(events);
            statement.executeUpdate(done);
            statement.executeUpdate(next);
        } catch (SQLException e) {
            ServerMod.LOGGER.error("떠돌이 상인 이벤트 표 생성에 실패했습니다.", e);
        }
    }

    /** 재시작 — 진행 중이던 이벤트를 이어 가고, 다음 시각을 읽는다. */
    private void loadState() {

        try (PreparedStatement statement = database.getConnection().prepareStatement(
                "SELECT id, request, ends_at FROM trader_event WHERE ended = 0 ORDER BY id DESC LIMIT 1")) {

            try (ResultSet result = statement.executeQuery()) {
                if (result.next()) {
                    TraderRequest request = TraderRequest.byKey(result.getString("request"));
                    int id = result.getInt("id");
                    long endsAt = result.getLong("ends_at");

                    if (request != null && endsAt > System.currentTimeMillis()) {
                        active = new Active(id, request, endsAt);
                        loadDone(id);
                        // 상인은 월드에 저장돼 있다 — 청크가 열리면 ENTITY_LOAD 가 알아본다. 없으면 ensureTrader 가 세운다
                    } else {
                        markEnded(id);
                    }
                }
            }

        } catch (SQLException e) {
            ServerMod.LOGGER.error("떠돌이 상인 이벤트를 읽지 못했습니다.", e);
        }

        try (PreparedStatement statement = database.getConnection().prepareStatement(
                "SELECT next_at FROM trader_event_next WHERE id = 1");
             ResultSet result = statement.executeQuery()) {

            if (result.next()) {
                nextAt = result.getLong("next_at");
            } else {
                scheduleNext(System.currentTimeMillis());
            }

        } catch (SQLException e) {
            ServerMod.LOGGER.error("다음 떠돌이 상인 시각을 읽지 못했습니다.", e);
            scheduleNext(System.currentTimeMillis());
        }
    }

    private void loadDone(int id) {

        try (PreparedStatement statement = database.getConnection().prepareStatement(
                "SELECT uuid FROM trader_event_done WHERE event_id = ?")) {

            statement.setInt(1, id);

            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    done.add(UUID.fromString(result.getString("uuid")));
                }
            }

        } catch (SQLException | IllegalArgumentException e) {
            ServerMod.LOGGER.error("떠돌이 상인 이벤트 기록을 읽지 못했습니다: {}", id, e);
        }
    }

    /** 새 이벤트 번호. 실패하면 -1. */
    private int insertEvent(TraderRequest request, long startedAt, long endsAt) {

        try (PreparedStatement insert = database.getConnection().prepareStatement(
                "INSERT INTO trader_event (request, started_at, ends_at) VALUES (?, ?, ?)");
             Statement lastId = database.getConnection().createStatement()) {

            insert.setString(1, request.key());
            insert.setLong(2, startedAt);
            insert.setLong(3, endsAt);
            insert.executeUpdate();

            try (ResultSet result = lastId.executeQuery("SELECT last_insert_rowid()")) {
                return result.next() ? result.getInt(1) : -1;
            }

        } catch (SQLException e) {
            ServerMod.LOGGER.error("떠돌이 상인 이벤트를 열지 못했습니다.", e);
            return -1;
        }
    }

    private void markEnded(int id) {

        try (PreparedStatement statement = database.getConnection().prepareStatement(
                "UPDATE trader_event SET ended = 1 WHERE id = ?")) {
            statement.setInt(1, id);
            statement.executeUpdate();
        } catch (SQLException e) {
            ServerMod.LOGGER.error("떠돌이 상인 이벤트를 닫지 못했습니다: {}", id, e);
        }
    }

    /** 기본 키에 막히면(이미 해냄) false. */
    private boolean recordDone(int id, UUID uuid) {

        try (PreparedStatement statement = database.getConnection().prepareStatement(
                "INSERT INTO trader_event_done (event_id, uuid, done_at) VALUES (?, ?, ?)")) {
            statement.setInt(1, id);
            statement.setString(2, uuid.toString());
            statement.setLong(3, System.currentTimeMillis());
            statement.executeUpdate();
            return true;
        } catch (SQLException e) {
            ServerMod.LOGGER.error("떠돌이 상인 이벤트 기록 실패: {} / {}", id, uuid, e);
            return false;
        }
    }

    private TraderRequest lastRequest() {

        try (PreparedStatement statement = database.getConnection().prepareStatement(
                "SELECT request FROM trader_event ORDER BY id DESC LIMIT 1");
             ResultSet result = statement.executeQuery()) {

            return result.next() ? TraderRequest.byKey(result.getString("request")) : null;

        } catch (SQLException e) {
            return null;
        }
    }

    private void saveNextAt() {

        try (PreparedStatement statement = database.getConnection().prepareStatement(
                "INSERT INTO trader_event_next (id, next_at) VALUES (1, ?) "
                        + "ON CONFLICT (id) DO UPDATE SET next_at = excluded.next_at")) {
            statement.setLong(1, nextAt);
            statement.executeUpdate();
        } catch (SQLException e) {
            ServerMod.LOGGER.error("다음 떠돌이 상인 시각을 저장하지 못했습니다.", e);
        }
    }
}
