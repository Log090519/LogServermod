package kr.servermod.event;

import kr.servermod.ServerMod;
import kr.servermod.coin.CoinManager;
import kr.servermod.database.Database;
import kr.servermod.gui.Sounds;
import kr.servermod.npc.NpcPosition;
import kr.servermod.npc.PlaceConfig;
import kr.servermod.npc.Placeable;
import kr.servermod.pass.SeasonPassManager;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.advancements.AdvancementProgress;
import net.minecraft.advancements.AdvancementType;
import net.minecraft.advancements.CriterionProgress;
import net.minecraft.advancements.DisplayInfo;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.npc.wanderingtrader.WanderingTrader;
import net.minecraft.world.level.ChunkPos;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/**
 * 떠돌이 상인 이벤트 — 마을에 떠돌이 상인이 찾아와 <b>바닐라 도전 과제(보라색) 하나</b>를 오늘의 부탁으로 낸다.
 * 그 도전 과제를 <b>그날 깼으면</b> 보상을 준다. 판정은 바닐라 발전 과제 기록을 그대로 본다(10-07 사용자
 * "이름 그대로 가져오고 그날에 깬지 안 깬지 유무만 파악하면 될 거 아니야" — 0.1.11 의 직접 만든 도전 판정을 버림).
 *
 * <p>규칙(10-07 사용자): <b>매시 정각마다 5% 확률</b>로 나타나고 <b>하루 최대 한 번</b>, 마감은 <b>그날 자정</b>(KST).
 * 나타나면 "떠돌이 상인이 마을에 찾아왔습니다!". 하루 내내 열려 있으니 나중에 들어온 사람에게도 들어올 때 같은 줄을 보여 준다.
 * 자리는 사용자가 정한 마을 좌표(기본값) — {@code /상인이벤트 설치·방향} 으로 바꾸면 {@link PlaceConfig} 에 남는다
 * (명령 한 벌은 순위판·트리와 같다 — {@link kr.servermod.npc.PlaceCommands}).
 *
 * <p>부탁 후보는 서버에 있는 도전 과제 전부(바닐라 25개). 이미 예전에 깬 사람은 바닐라 기록이 다시 생기지 않아 그날은 못 한다.
 * 상인은 바닐라 떠돌이 상인에 태그를 붙인 것이라 클라이언트 모드가 필요 없다. 진행 중인 이벤트·받은 사람·이번 시각에
 * 굴렸는지·오늘 열렸는지는 DB 라 재시작해도 이어지고, 끝난 이벤트의 상인이 닫힌 청크에 남아 있으면 다시 열릴 때 지운다.
 */
public final class TraderEvent implements Placeable {

    public static final String TAG = "log_servermod_trader";

    /** 사용자가 정한 자리(10-07) — 마을, 방향 85. */
    public static final NpcPosition DEFAULT_PLACE = new NpcPosition(-100.5, 70.0, 115.5, 85.0F);

    public static final double CHANCE = 0.05;

    /**
     * 도전 과제는 다 어렵다 — 크게 받는 맛이 나게 보통 플레이 며칠치(10-08 사용자, 1만 → 5만). 하루 많아야 한 번이고
     * 같은 과제로는 한 사람이 한 번뿐이라, 마지막 한 단계를 남겨 뒀다 부탁받는 날 끝내는 사람도 시즌에 수십만 정도다.
     */
    public static final long REWARD = 500_000; // 1.6.0 — 11-19 사용자 "떠돌이 상인 보상을 50만 잎 + 시즌패스 점수 70점으로"

    private static final ZoneId KST = ZoneId.of("Asia/Seoul");
    private static final DateTimeFormatter HOUR = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH");

    private static final int CHECK_TICKS = 20;
    private static final int ENSURE_TICKS = 1200;

    public enum StartResult { STARTED, ALREADY_RUNNING, NO_CHALLENGE }

    /** 진행 중인 이벤트 — 부탁은 도전 과제 id. */
    public record Active(int id, Identifier advancement, long endsAt) {
    }

    private final Database database;
    private final CoinManager coins;
    private final SeasonPassManager pass;
    private final Random random = new Random();

    private MinecraftServer server;
    private NpcPosition place = DEFAULT_PLACE;

    private Active active;
    private final Set<UUID> done = new HashSet<>();

    /** 마지막으로 확률을 굴린 시각("2026-10-07T13") — 재시작해도 같은 시각에 두 번 굴리지 않는다. */
    private String rolledHour;
    /** 마지막으로 이벤트가 열린 날 — 하루 한 번. */
    private String eventDay;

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
                kr.servermod.npc.NpcLook.face(trader, serverPlayer, place().yaw()); // 말 건 사람 쪽을 보고 연다(11-13) · 2초 뒤 제자리 방향(11-18)
                Sounds.greet(serverPlayer);
                // 우리 모드가 있으면 직접 그린 새 창(10-12), 아니면 예전 상자 창
                if (!TraderWindow.open(serverPlayer, this)) {
                    TraderEventGui.open(serverPlayer, this);
                }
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

        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            ServerPlayer player = handler.getPlayer();
            if (active != null && !done.contains(player.getUUID())) {
                player.sendSystemMessage(arrival());
            }
        });
    }

    public void onServerStarted(MinecraftServer server) {

        this.server = server;
        place = PlaceConfig.get("trader", DEFAULT_PLACE);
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

        if (active != null) {
            if (System.currentTimeMillis() >= active.endsAt) {
                end();
                return;
            }
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                check(player);
            }
            return;
        }

        ZonedDateTime now = ZonedDateTime.now(KST);
        String hour = HOUR.format(now);

        if (!hour.equals(rolledHour)) {
            rolledHour = hour;
            saveState();
            roll(now.toLocalDate().toString(), random.nextDouble());
        }
    }

    // =========================
    // 부탁 — 도전 과제
    // =========================

    /** 서버에 있는 도전(보라색) 과제 전부. 데이터팩이 더하면 그것도. */
    public List<AdvancementHolder> challenges() {
        List<AdvancementHolder> all = new ArrayList<>();
        for (AdvancementHolder holder : server.getAdvancements().getAllAdvancements()) {
            if (holder.value().display().map(display -> display.getType() == AdvancementType.CHALLENGE).orElse(false)) {
                all.add(holder);
            }
        }
        all.sort(Comparator.comparing(holder -> holder.id().toString()));
        return all;
    }

    /** 오늘의 부탁. 진행 중이 아니거나 데이터팩이 빠져 없어졌으면 null. */
    public AdvancementHolder challenge() {
        return active == null ? null : server.getAdvancements().get(active.advancement);
    }

    public static DisplayInfo display(AdvancementHolder holder) {
        return holder.value().display().orElseThrow();
    }

    /** "[전해지지 않은 러브레터]" — 바닐라 도전 알림처럼 보라색, 올리면 설명. 이름·설명은 바닐라 번역 그대로. */
    public static Component tag(AdvancementHolder holder) {
        DisplayInfo display = display(holder);
        return Component.literal("[").append(display.getTitle()).append("]").withStyle(style -> style
                .withColor(ChatFormatting.DARK_PURPLE)
                .withHoverEvent(new net.minecraft.network.chat.HoverEvent.ShowText(Component.empty()
                        .append(display.getTitle().copy().withStyle(ChatFormatting.DARK_PURPLE))
                        .append("\n")
                        .append(display.getDescription().copy().withStyle(ChatFormatting.DARK_PURPLE)))));
    }

    /**
     * 그 도전 과제를 <b>오늘(KST)</b> 깼는지 — 바닐라가 조건마다 적어 두는 시각 중 가장 늦은 것이 깬 시각이다.
     * 예전에 깬 사람은 다시 생기지 않으니 false.
     */
    public static boolean doneToday(ServerPlayer player, AdvancementHolder holder) {
        return doneToday(player.getAdvancements().getOrStartProgress(holder));
    }

    public static boolean doneToday(AdvancementProgress progress) {

        if (!progress.isDone()) {
            return false;
        }

        Instant last = null;
        for (String criterion : progress.getCompletedCriteria()) {
            CriterionProgress each = progress.getCriterion(criterion);
            if (each != null && each.getObtained() != null && (last == null || each.getObtained().isAfter(last))) {
                last = each.getObtained();
            }
        }

        return last != null && last.atZone(KST).toLocalDate().equals(LocalDate.now(KST));
    }

    /** 예전에 이미 깨서 오늘은 못 하는지. */
    public static boolean doneBefore(ServerPlayer player, AdvancementHolder holder) {
        return player.getAdvancements().getOrStartProgress(holder).isDone() && !doneToday(player, holder);
    }

    /** 1초마다 접속한 사람마다. 오늘 깼고 아직 안 받았으면 준다. */
    public boolean check(ServerPlayer player) {
        AdvancementHolder holder = challenge();
        return holder != null && check(player, player.getAdvancements().getOrStartProgress(holder));
    }

    /**
     * 그 사람의 기록으로 판정한다. 시험은 기록을 직접 만들어 넣는다 — Fabric 이 가짜 플레이어에게는 발전 과제를
     * 주지 않아서(10-07 확인) 봇으로는 도전 과제를 깰 수 없다.
     */
    public boolean check(ServerPlayer player, AdvancementProgress progress) {

        if (active == null || done.contains(player.getUUID()) || !doneToday(progress)) {
            return false;
        }

        // 기록을 먼저 — 기본 키가 두 번 받는 걸 막는다
        if (!recordDone(active.id, player.getUUID())) {
            return false;
        }

        done.add(player.getUUID());
        coins.addCoins(player.getUUID(), REWARD);
        pass.onTraderEvent(player);

        // 도전 과제 완료는 바닐라가 모두에게 알린다 — 여기선 보상만 본인에게
        Sounds.achievement(player);
        player.sendSystemMessage(Component.literal("떠돌이 상인: 해냈군! 약속한 보상이네. ").withStyle(ChatFormatting.YELLOW)
                .append(Component.literal("+" + String.format("%,d", REWARD) + " 잎").withStyle(ChatFormatting.GREEN)));

        ServerMod.LOGGER.info("떠돌이 상인 이벤트 {}번: {} 해냄", active.id, player.getName().getString());
        return true;
    }

    // =========================
    // 열고 닫기
    // =========================

    /**
     * 매시 한 번 — {@code dice} 가 {@link #CHANCE} 보다 작고 오늘 아직 안 열렸으면 연다. 열었으면 true.
     * 시험은 주사위 값을 직접 넣는다.
     */
    public boolean roll(String today, double dice) {

        if (active != null || today.equals(eventDay) || dice >= CHANCE) {
            return false;
        }

        return start(null) == StartResult.STARTED;
    }

    /** 정해 둔 자리에 지금 연다. 부탁이 null 이면 아무거나. 관리자가 연 것도 그날의 한 번으로 친다. */
    public StartResult start(AdvancementHolder challenge) {

        if (active != null) {
            return StartResult.ALREADY_RUNNING;
        }

        List<AdvancementHolder> all = challenges();

        if (challenge == null && all.isEmpty()) {
            return StartResult.NO_CHALLENGE;
        }

        startAt(server.overworld(), place, challenge != null ? challenge : all.get(random.nextInt(all.size())));
        return StartResult.STARTED;
    }

    /** 그 자리에 연다 — 시험은 정해 둔 자리 대신 여기로 부른다. 세운 상인을 돌려준다(못 세웠으면 null). */
    public WanderingTrader startAt(ServerLevel level, NpcPosition at, AdvancementHolder challenge) {

        ZonedDateTime now = ZonedDateTime.now(KST);
        long endsAt = now.toLocalDate().plusDays(1).atStartOfDay(KST).toInstant().toEpochMilli();
        int id = insertEvent(challenge.id().toString(), now.toInstant().toEpochMilli(), endsAt);

        if (id < 0) {
            return null;
        }

        active = new Active(id, challenge.id(), endsAt);
        done.clear();
        eventDay = now.toLocalDate().toString();
        saveState();

        level.getChunkAt(at.blockPos());
        WanderingTrader trader = spawn(level, at, id);

        server.getPlayerList().broadcastSystemMessage(arrival(), false);

        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            Sounds.ding(player);
        }

        ServerMod.LOGGER.info("떠돌이 상인 이벤트 {}번 시작: {}", id, challenge.id());
        return trader;
    }

    /** 지금 끝낸다(자정). 상인을 치운다. 진행 중이 아니면 false. */
    public boolean end() {

        if (active == null) {
            return false;
        }

        markEnded(active.id);

        traders.forEach(Entity::discard);
        traders.clear();

        ServerMod.LOGGER.info("떠돌이 상인 이벤트 {}번 끝: {}명", active.id, done.size());
        active = null;
        done.clear();
        return true;
    }

    /** 사용자가 정한 문구 그대로(10-07). */
    private static Component arrival() {
        return Component.literal("떠돌이 상인이 마을에 찾아왔습니다!").withStyle(ChatFormatting.GOLD);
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

    /** 오늘 이미 열렸는지(하루 한 번). */
    public boolean openedToday() {
        return LocalDate.now(KST).toString().equals(eventDay);
    }

    @Override
    public NpcPosition place() {
        return place;
    }

    @Override
    public NpcPosition defaultPlace() {
        return DEFAULT_PLACE;
    }

    @Override
    public void turn(float yaw) {
        move(new NpcPosition(place.x(), place.y(), place.z(), yaw));
    }

    /** 그 자리로 옮긴다. 진행 중이면 상인도 옮긴다. */
    @Override
    public void move(NpcPosition at) {

        place = at;
        PlaceConfig.set("trader", at);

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
        trader.setYBodyRot(at.yaw());
        trader.setNoAi(true);
        trader.setInvulnerable(true);
        trader.setSilent(true);
        trader.setPersistenceRequired();
        // 바닐라 상인은 이 시간이 지나면 스스로 사라진다 — 0 이면 안 사라진다. 자정에 우리가 치운다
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

        if (active == null || !traders.isEmpty()) {
            return;
        }

        ServerLevel level = server.overworld();
        BlockPos at = place.blockPos();

        if (level.isLoaded(at) && level.areEntitiesLoaded(ChunkPos.pack(at))) {
            spawn(level, place, active.id);
        }
    }

    // =========================
    // DB
    // =========================

    private void createTables() {

        String events = """
                CREATE TABLE IF NOT EXISTS trader_event (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    -- 부탁한 도전 과제 id(minecraft:nether/return_to_sender). 옛 판(0.1.10~0.1.11)의 이름이 남아 있으면 읽을 때 닫는다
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

        // 한 줄짜리 — 이번 시각에 굴렸는지, 오늘 열렸는지
        String state = """
                CREATE TABLE IF NOT EXISTS trader_event_state (
                    id INTEGER PRIMARY KEY CHECK (id = 1),
                    rolled_hour TEXT,
                    event_day TEXT
                )
                """;

        try (Statement statement = database.getConnection().createStatement()) {
            statement.executeUpdate(events);
            statement.executeUpdate(done);
            statement.executeUpdate(state);
        } catch (SQLException e) {
            ServerMod.LOGGER.error("떠돌이 상인 이벤트 표 생성에 실패했습니다.", e);
        }
    }

    /** 재시작 — 진행 중이던 이벤트를 이어 가고, 굴린 시각·연 날을 읽는다. */
    private void loadState() {

        try (PreparedStatement statement = database.getConnection().prepareStatement(
                "SELECT id, request, ends_at FROM trader_event WHERE ended = 0 ORDER BY id DESC LIMIT 1");
             ResultSet result = statement.executeQuery()) {

            if (result.next()) {
                Identifier advancement = Identifier.tryParse(result.getString("request"));
                int id = result.getInt("id");
                long endsAt = result.getLong("ends_at");

                if (advancement != null && server.getAdvancements().get(advancement) != null
                        && endsAt > System.currentTimeMillis()) {
                    active = new Active(id, advancement, endsAt);
                    loadDone(id);
                    // 상인은 월드에 저장돼 있다 — 청크가 열리면 ENTITY_LOAD 가 알아본다. 없으면 ensureTrader 가 세운다
                } else {
                    markEnded(id);
                }
            }

        } catch (SQLException e) {
            ServerMod.LOGGER.error("떠돌이 상인 이벤트를 읽지 못했습니다.", e);
        }

        try (PreparedStatement statement = database.getConnection().prepareStatement(
                "SELECT rolled_hour, event_day FROM trader_event_state WHERE id = 1");
             ResultSet result = statement.executeQuery()) {

            if (result.next()) {
                rolledHour = result.getString("rolled_hour");
                eventDay = result.getString("event_day");
            }

        } catch (SQLException e) {
            ServerMod.LOGGER.error("떠돌이 상인 상태를 읽지 못했습니다.", e);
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

    private void saveState() {

        try (PreparedStatement statement = database.getConnection().prepareStatement(
                "INSERT INTO trader_event_state (id, rolled_hour, event_day) VALUES (1, ?, ?) "
                        + "ON CONFLICT (id) DO UPDATE SET rolled_hour = excluded.rolled_hour, event_day = excluded.event_day")) {
            statement.setString(1, rolledHour);
            statement.setString(2, eventDay);
            statement.executeUpdate();
        } catch (SQLException e) {
            ServerMod.LOGGER.error("떠돌이 상인 상태를 저장하지 못했습니다.", e);
        }
    }

    /** 새 이벤트 번호. 실패하면 -1. */
    private int insertEvent(String request, long startedAt, long endsAt) {

        try (PreparedStatement insert = database.getConnection().prepareStatement(
                "INSERT INTO trader_event (request, started_at, ends_at) VALUES (?, ?, ?)");
             Statement lastId = database.getConnection().createStatement()) {

            insert.setString(1, request);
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

    /** 기본 키에 막히면(이미 받음) false. */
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
}
