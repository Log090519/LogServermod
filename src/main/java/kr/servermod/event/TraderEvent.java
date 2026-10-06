package kr.servermod.event;

import kr.servermod.ServerMod;
import kr.servermod.coin.CoinManager;
import kr.servermod.database.Database;
import kr.servermod.gui.Sounds;
import kr.servermod.npc.NpcPosition;
import kr.servermod.npc.PlaceConfig;
import kr.servermod.pass.SeasonPassManager;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.wanderingtrader.WanderingTrader;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/**
 * 떠돌이 상인 이벤트 — 마을에 떠돌이 상인이 찾아와 그날 자정까지 극한 도전 하나({@link TraderChallenge})를 낸다.
 * 접속한 사람 누구나 각자 한 번씩 해낼 수 있고, 해내는 순간 보상이 들어온다.
 *
 * <p>규칙(10-07 사용자): <b>매시 정각마다 5% 확률</b>로 나타나고 <b>하루 최대 한 번</b>, 도전 마감은 <b>그날 자정</b>(KST).
 * 나타나면 "떠돌이 상인이 마을에 찾아왔습니다!". 하루 내내 열려 있으니 나중에 들어온 사람에게도 들어올 때 같은 줄을 보여 준다.
 * 자리는 사용자가 정한 마을 좌표(기본값) — {@code /상인이벤트 위치} 로 옮기면 {@link PlaceConfig} 에 남는다.
 *
 * <p>상인은 바닐라 떠돌이 상인에 태그를 붙인 것이라 클라이언트 모드가 필요 없다. 우클릭하면 도전 내용을 보여 준다.
 * 진행 중인 이벤트·해낸 사람·이번 시각에 굴렸는지·오늘 열렸는지는 DB 라 재시작해도 이어지고, 끝난 이벤트의 상인이
 * 닫힌 청크에 남아 있으면 다시 열릴 때(ENTITY_LOAD) 지운다.
 */
public final class TraderEvent {

    public static final String TAG = "log_servermod_trader";

    /** 사용자가 정한 자리(10-07) — 마을, 서쪽(방향 85)을 보며 선다. */
    public static final NpcPosition DEFAULT_PLACE = new NpcPosition(-100.5, 70.0, 115.5, 85.0F);

    public static final double CHANCE = 0.05;

    private static final ZoneId KST = ZoneId.of("Asia/Seoul");
    private static final DateTimeFormatter HOUR = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH");

    private static final int CHECK_TICKS = 20;
    private static final int ENSURE_TICKS = 1200;

    /** 철퇴 도전 — 바닐라 "하늘에서 철퇴가 내린다면"과 같은 하트 50개. */
    private static final float MACE_DAMAGE = 100;
    private static final double SNIPER_DISTANCE = 50;

    public enum StartResult { STARTED, ALREADY_RUNNING }

    /** 진행 중인 이벤트. */
    public record Active(int id, TraderChallenge challenge, long endsAt) {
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

        ServerLivingEntityEvents.AFTER_DEATH.register(this::onDeath);
        ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, baseDamage, damage, blocked) ->
                onDamage(source, baseDamage));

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

        start(null);
        return true;
    }

    /** 정해 둔 자리에 지금 연다. 도전이 null 이면 아무거나. 관리자가 연 것도 그날의 한 번으로 친다. */
    public StartResult start(TraderChallenge challenge) {

        if (active != null) {
            return StartResult.ALREADY_RUNNING;
        }

        TraderChallenge[] all = TraderChallenge.values();
        startAt(server.overworld(), place, challenge != null ? challenge : all[random.nextInt(all.length)]);
        return StartResult.STARTED;
    }

    /** 그 자리에 연다 — 시험은 정해 둔 자리 대신 여기로 부른다. 세운 상인을 돌려준다(못 세웠으면 null). */
    public WanderingTrader startAt(ServerLevel level, NpcPosition at, TraderChallenge challenge) {

        ZonedDateTime now = ZonedDateTime.now(KST);
        long endsAt = now.toLocalDate().plusDays(1).atStartOfDay(KST).toInstant().toEpochMilli();
        int id = insertEvent(challenge, now.toInstant().toEpochMilli(), endsAt);

        if (id < 0) {
            return null;
        }

        active = new Active(id, challenge, endsAt);
        done.clear();
        eventDay = now.toLocalDate().toString();
        saveState();

        level.getChunkAt(at.blockPos());
        WanderingTrader trader = spawn(level, at, id);

        server.getPlayerList().broadcastSystemMessage(arrival(), false);

        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            Sounds.ding(player);
        }

        ServerMod.LOGGER.info("떠돌이 상인 이벤트 {}번 시작: {}", id, challenge.key());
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
    // 도전 판정
    // =========================

    /** 무엇이 죽었을 때(Fabric). 시험에서도 부른다. */
    public void onDeath(LivingEntity victim, DamageSource source) {

        if (active == null || !(victim.level() instanceof ServerLevel level)) {
            return;
        }

        TraderChallenge challenge = active.challenge;
        ServerPlayer killer = source.getEntity() instanceof ServerPlayer player ? player : null;
        Entity direct = source.getDirectEntity();

        boolean matched = switch (challenge) {
            // 되받아친 화염구·돌풍구는 친 사람이 주인이 된다
            case RETURN_LETTER -> victim.getType() == EntityTypes.GHAST && killer != null
                    && is(direct, EntityTypes.FIREBALL);
            case BLOWBACK -> victim.getType() == EntityTypes.BREEZE && killer != null
                    && is(direct, EntityTypes.BREEZE_WIND_CHARGE);
            case SNIPER -> victim.getType() == EntityTypes.SKELETON && killer != null
                    && (is(direct, EntityTypes.ARROW) || is(direct, EntityTypes.SPECTRAL_ARROW))
                    && horizontalDistance(killer, victim) >= SNIPER_DISTANCE;
            case WARDEN -> victim.getType() == EntityTypes.WARDEN;
            case WITHER -> victim.getType() == EntityTypes.WITHER;
            case DRAGON -> victim.getType() == EntityTypes.ENDER_DRAGON;
            case ELDER_GUARDIAN -> victim.getType() == EntityTypes.ELDER_GUARDIAN;
            case MACE -> false;
        };

        if (!matched) {
            return;
        }

        Set<ServerPlayer> winners = new LinkedHashSet<>();

        if (killer != null) {
            winners.add(killer);
        }

        if (challenge.shareRadius() > 0) {
            for (ServerPlayer player : level.players()) {
                if (!player.isSpectator() && player.distanceTo(victim) <= challenge.shareRadius()) {
                    winners.add(player);
                }
            }
        }

        winners.forEach(this::complete);
    }

    /** 맞혔을 때(Fabric) — 철퇴 도전만 본다. 시험에서도 부른다. */
    public void onDamage(DamageSource source, float baseDamage) {

        if (active == null || active.challenge != TraderChallenge.MACE
                || !(source.getDirectEntity() instanceof ServerPlayer player)) {
            return;
        }

        ItemStack weapon = source.getWeaponItem();

        if (weapon != null && weapon.is(Items.MACE) && baseDamage >= MACE_DAMAGE) {
            complete(player);
        }
    }

    private static boolean is(Entity entity, EntityType<?> type) {
        return entity != null && entity.getType() == type;
    }

    private static double horizontalDistance(Entity a, Entity b) {
        double dx = a.getX() - b.getX();
        double dz = a.getZ() - b.getZ();
        return Math.sqrt(dx * dx + dz * dz);
    }

    /** 해냈다 — 보상을 바로 준다. 이번 이벤트에서 이미 했으면 아무 일도 없다. 시험에서도 부른다. */
    public boolean complete(ServerPlayer player) {

        if (active == null || done.contains(player.getUUID())) {
            return false;
        }

        // 기록을 먼저 — 기본 키가 두 번 받는 걸 막는다
        if (!recordDone(active.id, player.getUUID())) {
            return false;
        }

        done.add(player.getUUID());

        TraderChallenge challenge = active.challenge;
        coins.addCoins(player.getUUID(), challenge.reward());
        pass.onTraderEvent(player);

        Sounds.achievement(player);
        player.sendSystemMessage(Component.literal("떠돌이 상인: 대단하군! 약속한 보상이네. ").withStyle(ChatFormatting.YELLOW)
                .append(Component.literal("+" + String.format("%,d", challenge.reward()) + " 잎")
                        .withStyle(ChatFormatting.GREEN)));

        // 바닐라 도전 발전과제 알림과 같은 꼴 — "OO이(가) [..] 도전을 완료했습니다"
        server.getPlayerList().broadcastSystemMessage(Component.empty()
                .append(Component.literal(player.getName().getString() + "이(가) 떠돌이 상인의 ")
                        .withStyle(ChatFormatting.WHITE))
                .append(tag(challenge))
                .append(Component.literal(" 도전을 완료했습니다!").withStyle(ChatFormatting.WHITE)), false);

        ServerMod.LOGGER.info("떠돌이 상인 이벤트 {}번: {} 해냄", active.id, player.getName().getString());
        return true;
    }

    /** "[반송된 러브레터]" — 바닐라 도전처럼 보라색, 올리면 설명. */
    public static MutableComponent tag(TraderChallenge challenge) {

        Component hover = Component.literal(challenge.title()).withStyle(ChatFormatting.DARK_PURPLE)
                .append(Component.literal("\n" + challenge.description()).withStyle(ChatFormatting.DARK_PURPLE));

        return Component.literal("[" + challenge.title() + "]").withStyle(style -> style
                .withColor(ChatFormatting.DARK_PURPLE)
                .withHoverEvent(new HoverEvent.ShowText(hover)));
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

    public NpcPosition place() {
        return place;
    }

    /** 관리자가 선 자리로 옮긴다. 진행 중이면 상인도 옮긴다. */
    public void setPlace(NpcPosition at) {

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
                    -- 도전 이름(TraderChallenge.key). 0.1.10 의 납품 이벤트 이름이 남아 있으면 읽을 때 닫는다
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
                TraderChallenge challenge = TraderChallenge.byKey(result.getString("request"));
                int id = result.getInt("id");
                long endsAt = result.getLong("ends_at");

                if (challenge != null && endsAt > System.currentTimeMillis()) {
                    active = new Active(id, challenge, endsAt);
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
    private int insertEvent(TraderChallenge challenge, long startedAt, long endsAt) {

        try (PreparedStatement insert = database.getConnection().prepareStatement(
                "INSERT INTO trader_event (request, started_at, ends_at) VALUES (?, ?, ?)");
             Statement lastId = database.getConnection().createStatement()) {

            insert.setString(1, challenge.key());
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
}
