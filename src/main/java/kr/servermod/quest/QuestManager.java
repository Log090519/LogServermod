package kr.servermod.quest;

import kr.servermod.ServerMod;
import kr.servermod.coin.CoinManager;
import kr.servermod.database.Database;
import kr.servermod.gui.Sounds;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.BossEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.ToLongFunction;

/**
 * 일일 퀘스트. 난이도별로 하루 한 개씩 무작위로 배정되고, 셋을 한꺼번에 받아 함께 진행할 수 있다
 * (11-13 사용자 "퀘스트 한 번에 받을 수 있게" — 1.5.0 전엔 한 번에 하나만이었다).
 *
 * 레거시 QuestManager 를 옮긴 것이고 규칙(하루 3회, KST 자정 초기화)은 그대로다.
 * Fabric 으로 넘어오면서 바뀐 부분은 클래스 주석보다 각 메서드 주석에 적어뒀다.
 */
public class QuestManager {

    /** 하루에 수락할 수 있는 횟수. 난이도가 셋이라 사실상 전부. */
    static final int DAILY_ACCEPT_LIMIT = 3;

    private static final ZoneId KST = ZoneId.of("Asia/Seoul");

    /**
     * 자정을 넘겨 진행 중이던 퀘스트를 몇 시까지 살려둘지 (KST).
     *
     * 시작 시점이 아니라 정각으로 고정한 이유: "물어본 때부터 한 시간"으로 하면
     * 접속을 늦출수록 시간을 더 버는 꼴이 된다.
     */
    private static final int GRACE_END_HOUR = 1;

    /** 자정 감지 주기. 1분이면 충분하고 부담도 없다. */
    private static final int SWEEP_INTERVAL_TICKS = 1200;

    /** 납품 퀘스트 표시줄의 "가방 N개"를 고치는 주기. 제작·화로로 생긴 것은 이벤트가 없어서 센다. */
    private static final int BAG_REFRESH_TICKS = 20;

    /**
     * 믹스인에서 꺼내 쓰기 위한 정적 참조.
     *
     * 블록 놓기는 Fabric API 에 이벤트가 없어 믹스인으로 잡는데, 믹스인 클래스는
     * 모드 인스턴스를 들고 있을 수 없어서 여기를 거친다. 모드 초기화 때 한 번만 설정된다.
     */
    private static QuestManager instance;

    public static QuestManager instance() {
        return instance;
    }

    private final Database database;
    private final CoinManager coinManager;

    /** 상점 구매가. 상점에서 사서 내는 게 보상보다 싼 납품 퀘스트를 걸러낸다. */
    private final ToLongFunction<Item> buyPrice;

    private final PlacedBlocks placedBlocks = new PlacedBlocks();

    /** 보상을 받은 뒤(시즌패스 점수). 퀘스트는 패스를 몰라도 된다. */
    private BiConsumer<ServerPlayer, Difficulty> onCompleted = (player, difficulty) -> {
    };

    /** 하루 세 개를 다 깬 날이 이만큼 쌓이면 [삼시세퀘](10-08 사용자 — 연속이 아니라 모두 합쳐서). */
    public static final int TITLE_DAYS = 30;

    /** 오늘 세 개를 다 깨서 하루가 세어진 뒤 — 쌓인 날 수와 함께. 칭호는 퀘스트가 모르게 밖에서 건다. */
    private BiConsumer<ServerPlayer, Integer> onFullDay = (player, days) -> {
    };

    /** 퀘스트 ID → 정의. 설정에서 읽어 만든다. */
    private final Map<String, Quest> quests = new LinkedHashMap<>();

    /**
     * 플레이어별 상태 캐시.
     *
     * 레거시는 블록을 부술 때마다 SELECT 를 두세 번씩 날렸다(진행도 조회 + 초기화 날짜 확인).
     * 접속 중인 플레이어 데이터는 서버 스레드만 건드리므로 메모리에 들고 있어도 안전하다.
     */
    private final Map<UUID, QuestData> cache = new HashMap<>();

    /** 플레이어별 진행도 표시줄. 접속 중인 사람만 들어 있다. */
    private final Map<UUID, ServerBossEvent> bossBars = new HashMap<>();

    /** 마지막으로 보낸 퀘스트 도우미 내용 — 같으면 다시 안 보낸다. 끊기면 버린다. */
    private final Map<UUID, QuestHudPayload> hudSent = new HashMap<>();

    /** 연장 여부를 아직 안 물어본 사람. 접속 중이 아니면 다음 접속 때 묻는다. */
    private final Set<UUID> gracePrompt = new HashSet<>();

    private MinecraftServer server;

    /** 날짜가 바뀐 것을 알아채기 위한 직전 관측값. */
    private String lastSweepDate = "";

    private int sinceLastSweep;

    private int sinceBagRefresh;

    public QuestManager(Database database, CoinManager coinManager, ToLongFunction<Item> buyPrice) {
        this.database = database;
        this.coinManager = coinManager;
        this.buyPrice = buyPrice;

        instance = this;
    }

    public void onServerStarted(MinecraftServer server) {
        this.server = server;

        createTable();
        reload();
    }

    /** 설정 파일을 다시 읽는다. 진행 중인 퀘스트의 ID 가 사라지면 그 슬롯은 비어 보인다. */
    public void reload() {

        quests.clear();

        Set<Item> breakTargets = new HashSet<>();

        for (Quest quest : QuestConfig.load()) {

            if (isShopArbitrage(quest)) {
                continue;
            }

            quests.put(quest.id(), quest);

            if (quest.type() == Quest.Type.BREAK) {
                breakTargets.addAll(quest.items());
            }
        }

        placedBlocks.track(breakTargets);
    }

    /**
     * 상점에서 사서 그대로 내면 보상이 더 큰 납품 퀘스트. 매일 코인이 그냥 생긴다.
     * 상점 품목·가격은 바뀔 수 있어서 읽을 때마다 본다 (양털 15원 · 16개 납품 600 같은 것).
     */
    private boolean isShopArbitrage(Quest quest) {

        if (quest.type() != Quest.Type.DELIVER) {
            return false;
        }

        for (Item item : quest.items()) {

            long price = buyPrice.applyAsLong(item);

            if (price > 0 && price * quest.amount() < quest.reward()) {
                ServerMod.LOGGER.error("퀘스트 {} 를 건너뜁니다: 상점에서 {} 를 {}원에 사서 내면 보상({})보다 쌉니다.",
                        quest.id(), BuiltInRegistries.ITEM.getKey(item), price * quest.amount(), quest.reward());
                return true;
            }
        }

        return false;
    }

    // =========================
    // 데이터베이스
    // =========================

    private void createTable() {

        String sql = """
                CREATE TABLE IF NOT EXISTS quests (
                    uuid TEXT PRIMARY KEY,

                    easy_id TEXT,
                    easy_state INTEGER NOT NULL DEFAULT 0,
                    easy_progress INTEGER NOT NULL DEFAULT 0,

                    normal_id TEXT,
                    normal_state INTEGER NOT NULL DEFAULT 0,
                    normal_progress INTEGER NOT NULL DEFAULT 0,

                    hard_id TEXT,
                    hard_state INTEGER NOT NULL DEFAULT 0,
                    hard_progress INTEGER NOT NULL DEFAULT 0,

                    active_slot INTEGER NOT NULL DEFAULT -1,
                    accepted_count INTEGER NOT NULL DEFAULT 0,
                    reset_date TEXT NOT NULL DEFAULT '',
                    grace_until INTEGER NOT NULL DEFAULT 0
                )
                """;

        try (PreparedStatement statement = database.getConnection().prepareStatement(sql)) {
            statement.executeUpdate();
        } catch (SQLException e) {
            ServerMod.LOGGER.error("퀘스트 테이블 생성에 실패했습니다.", e);
        }

        addColumnIfMissing("grace_until", "INTEGER NOT NULL DEFAULT 0");

        // 하루 세 개를 다 깬 날 — 하루짜리 quests 표와 달리 시즌 내내 쌓인다
        String fullDays = """
                CREATE TABLE IF NOT EXISTS quest_full_days (
                    uuid TEXT PRIMARY KEY,
                    days INTEGER NOT NULL DEFAULT 0,
                    -- 마지막으로 센 날(KST). 같은 날 두 번 세지 않게
                    last_day TEXT NOT NULL DEFAULT ''
                )
                """;

        try (PreparedStatement statement = database.getConnection().prepareStatement(fullDays)) {
            statement.executeUpdate();
        } catch (SQLException e) {
            ServerMod.LOGGER.error("퀘스트 완주 날 표 생성에 실패했습니다.", e);
        }

        // 시즌 내내 보상까지 받은 퀘스트 수 — 퀘스트 순위판(10-08 시즌 랭킹)
        String counts = """
                CREATE TABLE IF NOT EXISTS quest_counts (
                    uuid TEXT PRIMARY KEY,
                    completed INTEGER NOT NULL DEFAULT 0
                )
                """;

        try (PreparedStatement statement = database.getConnection().prepareStatement(counts)) {
            statement.executeUpdate();
        } catch (SQLException e) {
            ServerMod.LOGGER.error("퀘스트 수 표 생성에 실패했습니다.", e);
        }
    }

    // =========================
    // 깬 퀘스트 수 — 퀘스트 순위판
    // =========================

    /** 한 사람의 깬 퀘스트 수. */
    public record Count(UUID uuid, long completed) {
    }

    /** 시즌 동안 보상까지 받은 퀘스트 수. 없으면 0. */
    public int completedCount(UUID uuid) {

        try (PreparedStatement statement = database.getConnection().prepareStatement(
                "SELECT completed FROM quest_counts WHERE uuid = ?")) {

            statement.setString(1, uuid.toString());

            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? result.getInt("completed") : 0;
            }

        } catch (SQLException e) {
            ServerMod.LOGGER.error("깬 퀘스트 수 조회 실패: {}", uuid, e);
            return 0;
        }
    }

    /** 많이 깬 순. 이름은 부르는 쪽이 붙인다(이름은 코인 표에 있다). */
    public List<Count> topCompleted(int limit) {

        List<Count> top = new ArrayList<>();

        try (PreparedStatement statement = database.getConnection().prepareStatement(
                "SELECT uuid, completed FROM quest_counts WHERE completed > 0 ORDER BY completed DESC LIMIT ?")) {

            statement.setInt(1, Math.max(0, limit));

            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    top.add(new Count(UUID.fromString(result.getString("uuid")), result.getLong("completed")));
                }
            }

        } catch (SQLException | IllegalArgumentException e) {
            ServerMod.LOGGER.error("퀘스트 순위 조회 실패", e);
        }

        return top;
    }

    private void addCompleted(UUID uuid) {

        String sql = """
                INSERT INTO quest_counts (uuid, completed) VALUES (?, 1)
                ON CONFLICT(uuid) DO UPDATE SET completed = completed + 1
                """;

        try (PreparedStatement statement = database.getConnection().prepareStatement(sql)) {
            statement.setString(1, uuid.toString());
            statement.executeUpdate();
        } catch (SQLException e) {
            ServerMod.LOGGER.error("깬 퀘스트 수 기록 실패: {}", uuid, e);
        }
    }

    // =========================
    // 하루 세 개를 다 깬 날 — [삼시세퀘]
    // =========================

    /** 하루 퀘스트 세 개를 다 깬 날 수(모두 합쳐). 없으면 0. */
    /** 가진 잎 — 퀘스트 창 머리에 보인다. */
    public long coins(ServerPlayer player) {
        return coinManager.getCoins(player.getUUID());
    }

    public int fullDays(UUID uuid) {

        try (PreparedStatement statement = database.getConnection().prepareStatement(
                "SELECT days FROM quest_full_days WHERE uuid = ?")) {

            statement.setString(1, uuid.toString());

            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? result.getInt("days") : 0;
            }

        } catch (SQLException e) {
            ServerMod.LOGGER.error("퀘스트 완주 날 조회 실패: {}", uuid, e);
            return 0;
        }
    }

    public void onFullDay(BiConsumer<ServerPlayer, Integer> listener) {
        this.onFullDay = listener;
    }

    /**
     * 그날({@code day}, KST 날짜) 세 개를 다 깼다고 하루를 센다 — 같은 날은 한 번만. 셌으면 쌓인 날 수를 알린다.
     * 보상을 받다가 세 개가 다 차면 부르고, 시험에서는 날짜를 바꿔 가며 직접 부른다.
     */
    public void countFullDay(ServerPlayer player, String day) {

        String sql = """
                INSERT INTO quest_full_days (uuid, days, last_day) VALUES (?, 1, ?)
                ON CONFLICT(uuid) DO UPDATE SET days = days + 1, last_day = excluded.last_day
                WHERE last_day <> excluded.last_day
                """;

        int counted;

        try (PreparedStatement statement = database.getConnection().prepareStatement(sql)) {
            statement.setString(1, player.getUUID().toString());
            statement.setString(2, day);
            counted = statement.executeUpdate();
        } catch (SQLException e) {
            ServerMod.LOGGER.error("퀘스트 완주 날 기록 실패: {}", player.getUUID(), e);
            return;
        }

        if (counted > 0) {
            onFullDay.accept(player, fullDays(player.getUUID()));
        }
    }

    /** 이미 만들어진 표에 칸을 덧붙인다. 이미 있으면 SQLite 가 거부하는데 그게 정상이다. */
    private void addColumnIfMissing(String column, String definition) {

        String sql = "ALTER TABLE quests ADD COLUMN " + column + " " + definition;

        try (PreparedStatement statement = database.getConnection().prepareStatement(sql)) {
            statement.executeUpdate();
            ServerMod.LOGGER.info("퀘스트 표에 {} 칸을 추가했습니다.", column);
        } catch (SQLException e) {
            // 이미 있는 경우 — 손댈 것 없다
        }
    }

    private static String today() {
        return LocalDate.now(KST).toString();
    }

    /** 오늘 날짜 기준으로 유효한 데이터를 돌려준다. 날짜가 바뀌었으면 새로 뽑는다. */
    public QuestData getData(UUID uuid) {

        QuestData cached = cache.get(uuid);

        if (cached != null) {
            return today().equals(cached.resetDate()) ? cached : rollOver(uuid, cached);
        }

        QuestData loaded = loadData(uuid);

        if (loaded == null) {
            return createDailyData(uuid);
        }

        if (!today().equals(loaded.resetDate())) {
            return rollOver(uuid, loaded);
        }

        cache.put(uuid, loaded);

        return loaded;
    }

    private QuestData loadData(UUID uuid) {

        String sql = "SELECT * FROM quests WHERE uuid = ?";

        try (PreparedStatement statement = database.getConnection().prepareStatement(sql)) {

            statement.setString(1, uuid.toString());

            try (ResultSet result = statement.executeQuery()) {

                if (!result.next()) {
                    return null;
                }

                QuestData data = new QuestData();

                for (Difficulty difficulty : Difficulty.values()) {
                    String prefix = difficulty.key();

                    data.setQuestId(difficulty, result.getString(prefix + "_id"));
                    data.setState(difficulty,
                            QuestState.byId(result.getInt(prefix + "_state")));
                    data.setProgress(difficulty, result.getInt(prefix + "_progress"));
                }

                data.setCarriedCode(result.getInt("active_slot"));
                data.setAcceptedCount(result.getInt("accepted_count"));
                data.setResetDate(result.getString("reset_date"));
                data.setGraceUntil(result.getLong("grace_until"));

                return data;
            }

        } catch (SQLException e) {
            ServerMod.LOGGER.error("퀘스트 데이터 조회 실패: {}", uuid, e);
            return null;
        }
    }

    /**
     * 날짜가 바뀌었을 때의 처리.
     *
     * 어제 진행 중이던 퀘스트가 있으면 그 칸들만 살려서 새벽 한 시까지 끌고 간다(셋을 함께 진행하니 여럿일 수 있다).
     * 나머지 칸은 오늘 것으로 새로 뽑는다. 살릴 게 없으면 평소대로 전부 초기화한다.
     */
    private QuestData rollOver(UUID uuid, QuestData yesterday) {

        // 이미 보상까지 받았거나 손도 안 댄 칸은 살릴 이유가 없다 — 받았고 보상 전인 칸만
        List<Difficulty> working = yesterday.working();

        if (working.isEmpty()) {
            return createDailyData(uuid);
        }

        long deadline = graceDeadline();

        // 마감이 이미 지난 뒤에 접속했으면 물어볼 것도 없다
        if (System.currentTimeMillis() >= deadline) {
            return createDailyData(uuid);
        }

        QuestData data = new QuestData();

        for (Difficulty difficulty : Difficulty.values()) {
            if (working.contains(difficulty)) {
                data.setQuestId(difficulty, yesterday.questId(difficulty));
                data.setState(difficulty, yesterday.state(difficulty));
                data.setProgress(difficulty, yesterday.progress(difficulty));
                data.carried().add(difficulty);
            } else {
                data.setQuestId(difficulty, randomQuestId(difficulty));
            }
        }

        data.setGraceUntil(deadline);
        data.setResetDate(today());

        // 수락 횟수는 물려받지 않는다 — 어제 쓴 몫이라 오늘 세 번은 그대로 남는다

        saveData(uuid, data);

        gracePrompt.add(uuid);

        return data;
    }

    /** 오늘 {@value #GRACE_END_HOUR} 시 정각 (KST) 의 epoch millis. */
    private static long graceDeadline() {

        return LocalDate.now(KST)
                .atTime(GRACE_END_HOUR, 0)
                .atZone(KST)
                .toInstant()
                .toEpochMilli();
    }

    /** 오늘치 퀘스트를 새로 뽑는다. 저장과 캐시 갱신까지 여기서 한다. */
    private QuestData createDailyData(UUID uuid) {

        QuestData data = new QuestData();

        for (Difficulty difficulty : Difficulty.values()) {
            data.setQuestId(difficulty, randomQuestId(difficulty));
        }

        data.setResetDate(today());

        saveData(uuid, data);

        return data;
    }

    private String randomQuestId(Difficulty difficulty) {

        List<String> ids = new ArrayList<>();

        for (Quest quest : quests.values()) {
            if (quest.difficulty() == difficulty) {
                ids.add(quest.id());
            }
        }

        if (ids.isEmpty()) {
            return null;
        }

        Collections.shuffle(ids);

        return ids.get(0);
    }

    public void saveData(UUID uuid, QuestData data) {

        cache.put(uuid, data);

        String sql = """
                INSERT INTO quests (
                    uuid,
                    easy_id, easy_state, easy_progress,
                    normal_id, normal_state, normal_progress,
                    hard_id, hard_state, hard_progress,
                    active_slot, accepted_count, reset_date, grace_until
                )
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT(uuid) DO UPDATE SET
                    easy_id = excluded.easy_id,
                    easy_state = excluded.easy_state,
                    easy_progress = excluded.easy_progress,

                    normal_id = excluded.normal_id,
                    normal_state = excluded.normal_state,
                    normal_progress = excluded.normal_progress,

                    hard_id = excluded.hard_id,
                    hard_state = excluded.hard_state,
                    hard_progress = excluded.hard_progress,

                    active_slot = excluded.active_slot,
                    accepted_count = excluded.accepted_count,
                    reset_date = excluded.reset_date,
                    grace_until = excluded.grace_until
                """;

        try (PreparedStatement statement = database.getConnection().prepareStatement(sql)) {

            statement.setString(1, uuid.toString());

            int index = 2;

            for (Difficulty difficulty : Difficulty.values()) {
                statement.setString(index++, data.questId(difficulty));
                statement.setInt(index++, data.state(difficulty).id());
                statement.setInt(index++, data.progress(difficulty));
            }

            statement.setInt(index++, data.carriedCode());
            statement.setInt(index++, data.acceptedCount());
            statement.setString(index++, data.resetDate());
            statement.setLong(index, data.graceUntil());

            statement.executeUpdate();

        } catch (SQLException e) {
            ServerMod.LOGGER.error("퀘스트 데이터 저장 실패: {}", uuid, e);
        }
    }

    // =========================
    // 조회
    // =========================

    public Quest getQuest(String id) {
        return id == null ? null : quests.get(id);
    }

    public Quest getQuest(QuestData data, Difficulty difficulty) {
        return getQuest(data.questId(difficulty));
    }

    public int questCount() {
        return quests.size();
    }

    // =========================
    // 수락
    // =========================

    public enum AcceptResult {
        SUCCESS,
        ALREADY_COMPLETED,
        ALREADY_TAKEN,
        LIMIT_REACHED,
        NO_QUEST
    }

    public AcceptResult acceptQuest(ServerPlayer player, Difficulty difficulty) {

        QuestData data = getData(player.getUUID());

        QuestState state = data.state(difficulty);

        if (state == QuestState.COMPLETED) {
            return AcceptResult.ALREADY_COMPLETED;
        }

        if (state != QuestState.NONE) {
            return AcceptResult.ALREADY_TAKEN;
        }

        if (data.acceptedCount() >= DAILY_ACCEPT_LIMIT) {
            return AcceptResult.LIMIT_REACHED;
        }

        if (getQuest(data, difficulty) == null) {
            return AcceptResult.NO_QUEST;
        }

        data.setState(difficulty, QuestState.ACTIVE);
        data.setAcceptedCount(data.acceptedCount() + 1);

        // 납품은 수락 전에 모아 둔 것도 낼 수 있다 — 진행도는 "낸 개수"라 0 에서 시작한다
        data.setProgress(difficulty, 0);

        saveData(player.getUUID(), data);
        updateHud(player);

        return AcceptResult.SUCCESS;
    }

    /**
     * 아직 안 받은 오늘 퀘스트를 한꺼번에 받는다(11-13 사용자 "퀘스트 한 번에 받을 수 있게") — 쉬움 · 보통 · 어려움 순으로,
     * 하루에 받을 수 있는 수까지. 받은 난이도들(없으면 빈 목록).
     */
    public List<Difficulty> acceptAll(ServerPlayer player) {
        List<Difficulty> taken = new ArrayList<>();
        for (Difficulty difficulty : Difficulty.values()) {
            if (getData(player.getUUID()).state(difficulty) == QuestState.NONE
                    && acceptQuest(player, difficulty) == AcceptResult.SUCCESS) {
                taken.add(difficulty);
            }
        }
        return taken;
    }

    // =========================
    // 진행도
    // =========================

    public void onCompleted(BiConsumer<ServerPlayer, Difficulty> listener) {
        this.onCompleted = listener;
    }

    /** 플레이어가 블록을 놓았다. Fabric API 에 이벤트가 없어 믹스인이 호출한다. */
    public void onBlockPlaced(Level level, BlockPos pos, BlockState state) {
        placedBlocks.onPlaced(level, pos, state);
    }

    /** 진단용 - 등록된 퀘스트 전체. */
    public java.util.Collection<Quest> allQuests() {
        return quests.values();
    }

    /** 진단용 - 서버가 보는 오늘 날짜(KST). */
    public static String todayKst() {
        return today();
    }

    // =========================
    // 납품
    // =========================

    /**
     * 진행 중인 납품 퀘스트에 가방의 물건을 낸다. 남은 수만큼만 가져간다.
     *
     * @return 이번에 낸 개수. 0 이면 낼 게 없었다
     */
    public int deliver(ServerPlayer player, Difficulty difficulty) {

        QuestData data = getData(player.getUUID());
        Quest quest = getQuest(data, difficulty);

        if (quest == null || quest.type() != Quest.Type.DELIVER || data.state(difficulty) != QuestState.ACTIVE) {
            return 0;
        }

        int remaining = quest.amount() - data.progress(difficulty);
        Inventory inventory = player.getInventory();
        int taken = 0;

        for (int slot = 0; slot < inventory.getContainerSize() && taken < remaining; slot++) {

            ItemStack stack = inventory.getItem(slot);

            if (!quest.accepts(stack)) {
                continue;
            }

            int take = Math.min(remaining - taken, stack.getCount());
            stack.shrink(take);
            taken += take;
        }

        if (taken == 0) {
            return 0;
        }

        int progress = data.progress(difficulty) + taken;
        data.setProgress(difficulty, progress);

        if (progress >= quest.amount()) {
            data.setState(difficulty, QuestState.COMPLETABLE);
        }

        saveData(player.getUUID(), data);
        updateHud(player);

        return taken;
    }

    /** 가방(보조 손·갑옷 칸 포함)에 이 납품 퀘스트가 받는 물건이 몇 개 있는지. */
    public int countInBag(ServerPlayer player, Quest quest) {

        Inventory inventory = player.getInventory();
        int count = 0;

        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {

            ItemStack stack = inventory.getItem(slot);

            if (quest.accepts(stack)) {
                count += stack.getCount();
            }
        }

        return count;
    }

    private void addProgress(ServerPlayer player, Quest.Type type,
                             Item item, EntityType<?> entityType, int amount) {

        // 원정 스토리 모드(10-29) · 시즌패스 부지(1.5.0)에서 한 일은 퀘스트에 안 친다
        if (amount <= 0 || kr.servermod.story.StoryMode.active(player) || kr.servermod.plot.PlotManager.busy(player)) {
            return;
        }

        QuestData data = getData(player.getUUID());
        boolean changed = false;

        // 진행 중인 것 전부 — 같은 일이 두 퀘스트에 맞으면 둘 다 오른다
        for (Difficulty difficulty : Difficulty.values()) {

            if (data.state(difficulty) != QuestState.ACTIVE) {
                continue;
            }

            Quest quest = getQuest(data, difficulty);

            if (quest == null || !quest.matches(type, item, entityType)) {
                continue;
            }

            int progress = Math.min(data.progress(difficulty) + amount, quest.amount());

            if (progress == data.progress(difficulty)) {
                continue;
            }

            data.setProgress(difficulty, progress);
            changed = true;

            if (progress >= quest.amount()) {

                data.setState(difficulty, QuestState.COMPLETABLE);

                player.sendSystemMessage(Component
                        .literal("[퀘스트] ").withStyle(ChatFormatting.AQUA)
                        .append(Component.literal(quest.title() + " 목표를 달성했습니다! 보상을 받아가세요.")
                                .withStyle(ChatFormatting.GREEN)));
                Sounds.ding(player);
            }
        }

        if (changed) {
            saveData(player.getUUID(), data);
            updateHud(player);
        }
    }

    // =========================
    // 보상 수령
    // =========================

    public boolean claimQuest(ServerPlayer player, Difficulty difficulty) {

        QuestData data = getData(player.getUUID());

        if (data.state(difficulty) != QuestState.COMPLETABLE) {
            return false;
        }

        Quest quest = getQuest(data, difficulty);

        if (quest == null) {
            return false;
        }

        // 잎을 못 넣었으면(DB 오류) 끝낸 것으로 치지 않는다 — 받을 수 있는 채로 남겨 다시 누르면 받게(11-16 점검)
        if (!coinManager.addCoins(player.getUUID(), quest.reward())) {
            return false;
        }
        addCompleted(player.getUUID());
        onCompleted.accept(player, difficulty);

        data.setState(difficulty, QuestState.COMPLETED);

        // 자정을 넘겨 이어받은 칸이면 오늘 것으로 되돌려준다.
        // 수락 한 번은 어제 이미 썼으므로, 이러지 않으면 이틀 합쳐 한 개를 손해 본다.
        if (data.graceUntil() > 0 && data.carried().remove(difficulty)) {
            data.setQuestId(difficulty, randomQuestId(difficulty));
            data.setState(difficulty, QuestState.NONE);
            data.setProgress(difficulty, 0);
            if (data.carried().isEmpty()) {
                data.setGraceUntil(0);
            }
        }

        saveData(player.getUUID(), data);
        updateHud(player);

        // 오늘 세 개를 다 깼으면 하루를 센다 — 자정을 넘겨 이어받은 칸은 위에서 오늘 것으로 바뀌어 여기 안 걸린다
        if (data.allCompleted()) {
            countFullDay(player, data.resetDate());
        }

        return true;
    }

    // =========================
    // 이벤트
    // =========================

    public void register() {

        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            ServerPlayer player = handler.getPlayer();

            getData(player.getUUID());
            updateHud(player);
            sendGracePrompt(player);
        });

        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            UUID uuid = handler.getPlayer().getUUID();

            dropHud(uuid);

            cache.remove(uuid);
        });

        // 레거시 BlockBreakEvent. 부순 블록의 아이템 형태로 비교한다(돌 → minecraft:stone).
        PlayerBlockBreakEvents.AFTER.register((level, player, pos, state, blockEntity) -> {

            // 놓은 블록이었으면 기록만 지우고 세지 않는다. 퀘스트가 없어도 지워야 기록이 안 쌓인다
            if (placedBlocks.consume(level, pos) || !(player instanceof ServerPlayer serverPlayer)) {
                return;
            }

            Item item = state.getBlock().asItem();

            if (item == Items.AIR) {
                return;
            }

            addProgress(serverPlayer, Quest.Type.BREAK, item, null, 1);
        });

        // 레거시 EntityDeathEvent + getKiller()
        ServerLivingEntityEvents.AFTER_DEATH.register((entity, damageSource) -> {

            if (!(damageSource.getEntity() instanceof ServerPlayer killer)) {
                return;
            }

            if (killer == entity) {
                return;
            }

            addProgress(killer, Quest.Type.KILL, null, entity.getType(), 1);
        });
    }

    // =========================
    // 진행도 표시
    // =========================

    /**
     * 레거시는 사이드바 스코어보드를 썼는데, Bukkit 의 "플레이어마다 다른 스코어보드" 는
     * Bukkit 이 만들어낸 개념이고 바닐라 서버에는 스코어보드가 하나뿐이다. 사람마다 다른
     * 사이드바를 띄우려면 패킷을 직접 조립해야 해서, 원래부터 1인용인 보스바로 바꿨다.
     * 진행률 막대가 있어 남은 양도 눈으로 보인다.
     */
    // =========================
    // 자정 연장
    // =========================

    /**
     * 1분에 한 번 날짜가 바뀌었는지 본다.
     *
     * 초기화 자체는 {@link #getData} 가 불릴 때 게으르게 일어나지만, 그것만으로는
     * 자정에 가만히 서 있는 사람이 아무것도 못 본다. 표시줄이 어제 것을 그대로 달고
     * 있게 되고 연장을 물어볼 기회도 없다. 그래서 여기서 먼저 깨운다.
     */
    public void tick() {

        if (server == null) {
            return;
        }

        if (++sinceBagRefresh >= BAG_REFRESH_TICKS) {

            sinceBagRefresh = 0;

            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                if (isDelivering(player)) {
                    updateHud(player);
                }
            }
        }

        if (++sinceLastSweep < SWEEP_INTERVAL_TICKS) {
            return;
        }

        sinceLastSweep = 0;

        String today = today();

        if (!today.equals(lastSweepDate)) {

            lastSweepDate = today;

            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                getData(player.getUUID());
                updateHud(player);
            }
        }

        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            sendGracePrompt(player);
            expireGrace(player);
        }
    }

    /** 아직 안 물어본 사람에게 한 번만 묻는다. */
    private void sendGracePrompt(ServerPlayer player) {

        UUID uuid = player.getUUID();

        if (!gracePrompt.remove(uuid)) {
            return;
        }

        QuestData data = getData(uuid);

        if (data.graceUntil() <= 0 || data.carried().isEmpty()) {
            return;
        }

        // 경매 알림 같은 것이 위아래로 끼면 어느 줄이 무슨 소리인지 알기 어렵다.
        // 머리글 한 줄로 묶어준다.
        player.sendSystemMessage(Component
                .literal("아직 끝내지 못한 퀘스트가 존재합니다.")
                .withStyle(ChatFormatting.GOLD));

        for (Difficulty difficulty : data.carried()) {
            Quest quest = getQuest(data, difficulty);
            if (quest == null) {
                continue;
            }
            player.sendSystemMessage(Component
                    .literal(quest.title() + " ")
                    .withStyle(difficulty.color())
                    .append(Component
                            .literal(data.progress(difficulty) + " / " + quest.amount())
                            .withStyle(ChatFormatting.YELLOW)));
        }

        player.sendSystemMessage(Component.literal(String.format(
                "%02d:00 까지 퀘스트를 연장 진행할 수 있습니다. 진행하시겠습니까?",
                GRACE_END_HOUR)));

        player.sendSystemMessage(Component.literal("  ")
                .append(button("[ 진행 ]", ChatFormatting.GREEN, "/quest grace continue"))
                .append(Component.literal("   "))
                .append(button("[ 포기 ]", ChatFormatting.RED, "/quest grace abandon")));
    }

    private static Component button(String label, ChatFormatting color, String command) {

        return Component.literal(label).withStyle(style -> style
                .withColor(color)
                .withBold(true)
                .withClickEvent(new ClickEvent.RunCommand(command))
                .withHoverEvent(new HoverEvent.ShowText(Component.literal(command))));
    }

    /** 마감이 지났으면 접는다. 답을 안 한 사람도 여기서 정리된다. */
    private void expireGrace(ServerPlayer player) {

        QuestData data = getData(player.getUUID());

        if (data.graceUntil() <= 0 || System.currentTimeMillis() < data.graceUntil()) {
            return;
        }

        // 연장 중에 보상까지 받았으면 정리할 것이 없다
        if (data.carried().isEmpty()) {
            data.setGraceUntil(0);
            saveData(player.getUUID(), data);
            return;
        }

        dropGrace(player, data);

        player.sendSystemMessage(Component
                .literal("연장 시간이 끝나 어제 퀘스트를 접었습니다.")
                .withStyle(ChatFormatting.GRAY));
    }

    /** 이월분을 버리고 그 칸들을 오늘 것으로 되돌린다. */
    private void dropGrace(ServerPlayer player, QuestData data) {

        for (Difficulty difficulty : data.carried()) {
            data.setQuestId(difficulty, randomQuestId(difficulty));
            data.setState(difficulty, QuestState.NONE);
            data.setProgress(difficulty, 0);
        }
        data.carried().clear();
        data.setGraceUntil(0);

        saveData(player.getUUID(), data);
        updateHud(player);
    }

    /**
     * 진행 중인 퀘스트를 취소한다 — 스토리 모드에 들어갈 때(10-31 사용자). 같은 퀘스트를 다시 받을 수 있게 그대로 두고,
     * 오늘 받은 횟수도 돌려준다(원정 때문에 하루 세 번을 잃지 않게). 셋을 함께 진행하니 진행 중인 것 전부(보상 대기는 그대로).
     * 어제에서 넘어온 칸은 오늘 것으로 되돌린다(받은 횟수는 어제 쓴 것이라 안 돌려줌). 하나라도 취소했으면 true.
     */
    public boolean cancelActive(ServerPlayer player) {

        QuestData data = getData(player.getUUID());
        boolean any = false;
        for (Difficulty difficulty : Difficulty.values()) {
            if (data.state(difficulty) != QuestState.ACTIVE) {
                continue;
            }
            any = true;
            if (data.carried().remove(difficulty)) {
                data.setQuestId(difficulty, randomQuestId(difficulty));
            } else {
                data.setAcceptedCount(Math.max(0, data.acceptedCount() - 1));
            }
            data.setState(difficulty, QuestState.NONE);
            data.setProgress(difficulty, 0);
        }
        if (!any) {
            return false;
        }
        if (data.carried().isEmpty()) {
            data.setGraceUntil(0);
            gracePrompt.remove(player.getUUID());
        }

        saveData(player.getUUID(), data);
        updateHud(player);
        return true;
    }

    public enum GraceResult {
        CONTINUED,
        ABANDONED,
        NONE
    }

    /** 안내 문구의 [진행] / [포기] 버튼이 부르는 곳. */
    public GraceResult answerGrace(ServerPlayer player, boolean keep) {

        QuestData data = getData(player.getUUID());

        if (data.graceUntil() <= 0 || data.carried().isEmpty()) {
            return GraceResult.NONE;
        }

        gracePrompt.remove(player.getUUID());

        if (keep) {
            return GraceResult.CONTINUED;
        }

        dropGrace(player, data);

        return GraceResult.ABANDONED;
    }

    /** 연장 마감까지 남은 분. 0 이면 연장 중이 아니다. */
    public long graceMinutesLeft(ServerPlayer player) {

        long until = getData(player.getUUID()).graceUntil();

        if (until <= 0) {
            return 0;
        }

        // 올림 — 30초 남았는데 "0분 남음"이라고 하면 이상하다
        return Math.max(0, (until - System.currentTimeMillis() + 59_999) / 60_000);
    }

    private boolean isDelivering(ServerPlayer player) {

        QuestData data = cache.get(player.getUUID());

        if (data == null) {
            return false;
        }

        for (Difficulty difficulty : Difficulty.values()) {
            Quest quest = data.state(difficulty) == QuestState.ACTIVE ? getQuest(data, difficulty) : null;
            if (quest != null && quest.type() == Quest.Type.DELIVER) {
                return true;
            }
        }

        return false;
    }

    /**
     * 퀘스트 도우미 창(화면 구석, {@link QuestHudPayload})을 지금 상태로 맞춘다. 1.5.0 전에는 위쪽 보스 막대에 진행 중인 하나만 띄웠다
     * (11-11 사용자 "엔더 드래곤 잡을 때 뜨는 바처럼 말고 메이플처럼 작게 따로") — 이제 막대는 원정 목표만 쓴다({@link #showStoryGoal}).
     */
    public void updateHud(ServerPlayer player) {

        // 스토리 모드 · 튜토리얼 동안은 원정 목표가 막대를 쓴다 — 자정 · 접속 때 불려도 덮지 않고, 도우미 창은 숨긴다
        if (kr.servermod.story.StoryMode.active(player) || kr.servermod.tutorial.TutorialRun.active(player)) {
            sendHud(player, QuestHudPayload.HIDDEN);
            return;
        }

        // 원정에서 돌아왔을 때 남은 원정 목표 막대를 치운다
        hideHud(player);

        QuestData data = getData(player.getUUID());
        List<QuestHudPayload.Line> lines = new ArrayList<>();

        for (Difficulty difficulty : Difficulty.values()) {

            Quest quest = getQuest(data, difficulty);

            if (quest == null) {
                continue;
            }

            QuestState state = data.state(difficulty);
            // 납품은 낸 개수만 진행도라 모으는 동안 안 움직인다 — 가방에 든 수를 옆에 보여 준다
            int inBag = state == QuestState.ACTIVE && quest.type() == Quest.Type.DELIVER ? countInBag(player, quest) : -1;

            lines.add(new QuestHudPayload.Line(difficulty.ordinal(), quest.title(), data.progress(difficulty), quest.amount(),
                    inBag, state.ordinal()));
        }

        sendHud(player, new QuestHudPayload(true, lines));
    }

    private void sendHud(ServerPlayer player, QuestHudPayload payload) {

        if (payload.equals(hudSent.put(player.getUUID(), payload))) {
            return;
        }

        if (ServerPlayNetworking.canSend(player, QuestHudPayload.TYPE)) {
            ServerPlayNetworking.send(player, payload);
        }
    }

    /** 시험용 — 이 사람에게 마지막으로 보낸 퀘스트 도우미 내용(보낸 적 없으면 null). */
    public QuestHudPayload hudPanelForTest(UUID uuid) {
        return hudSent.get(uuid);
    }

    /**
     * 원정 목표를 퀘스트 막대에 띄운다 — 퀘스트와 원정은 같이 못 해서(스토리 모드에 들어가면 퀘스트가 취소된다) 막대 하나를 같이 쓴다
     * (11-01 사용자 "어차피 동시에 진행 못 하니 하나를 우려먹자"). name null = 숨김. 스토리 모드가 끝나면 {@link #updateHud}로 되돌린다.
     */
    public void showStoryGoal(ServerPlayer player, Component name, float progress) {

        if (name == null) {
            hideHud(player);
            return;
        }

        sendHud(player, QuestHudPayload.HIDDEN);

        ServerBossEvent bar = bar(player);

        bar.setColor(BossEvent.BossBarColor.BLUE);
        bar.setName(name);
        bar.setProgress(Math.max(0.0F, Math.min(1.0F, progress)));
        bar.setVisible(true);
    }

    /** 접속이 끊김 — 막대를 버린다(다시 오면 새로 만든다). 시험이 끊김을 흉내 낼 때도. */
    public void dropHud(UUID uuid) {

        ServerBossEvent bar = bossBars.remove(uuid);
        hudSent.remove(uuid);

        if (bar != null) {
            bar.removeAllPlayers();
        }
    }

    /** 시험용 — 이 사람에게 보이는 막대 글(안 보이면 null). */
    public String hudForTest(UUID uuid) {
        ServerBossEvent bar = bossBars.get(uuid);
        return bar == null || !bar.isVisible() ? null : bar.getName().getString();
    }

    /** 이 사람의 막대(없으면 만든다). 색 · 글 · 진행은 부르는 쪽이 정한다. */
    private ServerBossEvent bar(ServerPlayer player) {

        return bossBars.computeIfAbsent(player.getUUID(), uuid -> {

            ServerBossEvent created = new ServerBossEvent(
                    UUID.randomUUID(),
                    Component.empty(),
                    BossEvent.BossBarColor.WHITE,
                    BossEvent.BossBarOverlay.PROGRESS);

            created.addPlayer(player);

            return created;
        });
    }

    private void hideHud(ServerPlayer player) {

        ServerBossEvent bar = bossBars.get(player.getUUID());

        if (bar != null) {
            bar.setVisible(false);
        }
    }
}
