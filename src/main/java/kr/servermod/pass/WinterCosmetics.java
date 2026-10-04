package kr.servermod.pass;

import kr.servermod.ServerMod;
import kr.servermod.database.Database;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 시즌패스(겨울) 꾸미기 — 발자국 · 오라 · 입장 연출. 유료 줄에서만 얻는다(상점에 없는 것만,
 * 10-04 사용자: "재활용하면 값어치가 떨어진다").
 *
 * <p>상점 발자국 부적과 달리 아이템이 없다. 사람에게 붙어서 잃어버리거나 남에게 넘어갈 일이 없고,
 * 패스 창의 "겨울 꾸미기"에서 종류마다 하나씩 켠다. 가진 것과 켠 것은 DB 에 남는다.
 */
public class WinterCosmetics {

    public enum Kind {
        FOOTSTEP("footstep", "발자국", WinterFootstep.values()),
        AURA("aura", "오라", WinterAura.values()),
        ENTRANCE("entrance", "입장 연출", WinterEntrance.values());

        final String key;
        final String displayName;
        final List<WinterCosmetic> all;

        Kind(String key, String displayName, WinterCosmetic[] all) {
            this.key = key;
            this.displayName = displayName;
            this.all = Arrays.asList(all);
        }

        public String displayName() {
            return displayName;
        }

        public List<WinterCosmetic> all() {
            return all;
        }

        public WinterCosmetic byId(String id) {
            for (WinterCosmetic cosmetic : all) {
                if (cosmetic.id().equals(id)) {
                    return cosmetic;
                }
            }
            return null;
        }
    }

    /** 걸음 확인 간격·문턱 — 상점 발자국 부적({@code FootstepManager})과 같다. */
    private static final int STEP_TICKS = 3;
    private static final double MIN_STEP = 0.1;

    /** 오라는 2틱마다 — 도는 것들이 끊겨 보이지 않을 만큼. */
    private static final int AURA_TICKS = 2;

    private static final class Profile {
        final Map<Kind, Set<String>> owned = new EnumMap<>(Kind.class);
        final Map<Kind, String> chosen = new EnumMap<>(Kind.class);
    }

    /** 접속 문구를 가로채는 믹스인이 꺼내 쓴다. */
    private static WinterCosmetics instance;

    private final Database database;
    private final Map<UUID, Profile> profiles = new HashMap<>();
    private final Map<UUID, Vec3> lastPositions = new HashMap<>();

    /** 여러 틱에 걸쳐 그리는 입장 연출. */
    private static final class Running {
        final WinterEntrance entrance;
        final ServerLevel level;
        final Vec3 feet;
        int age;

        Running(WinterEntrance entrance, ServerLevel level, Vec3 feet) {
            this.entrance = entrance;
            this.level = level;
            this.feet = feet;
        }
    }

    private final List<Running> running = new ArrayList<>();

    private MinecraftServer server;
    private int ticks;

    public WinterCosmetics(Database database) {
        this.database = database;
        instance = this;
    }

    /**
     * 입장 연출을 켠 사람이면 바닐라 "님이 게임에 참여했습니다"를 건너뛴다 — 대신 접속 직후
     * 전용 문구가 나간다({@link #register}).
     */
    public static boolean replacesJoinMessage(ServerPlayer player) {
        return instance != null && instance.chosen(player, Kind.ENTRANCE) != null;
    }

    public void register() {

        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {

            ServerPlayer player = handler.getPlayer();

            if (chosen(player, Kind.ENTRANCE) instanceof WinterEntrance entrance) {
                server.getPlayerList().broadcastSystemMessage(entrance.message(player.getDisplayName()), false);
                play(entrance, player.level(), player.position());
            }
        });

        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            profiles.remove(handler.getPlayer().getUUID());
            lastPositions.remove(handler.getPlayer().getUUID());
        });
    }

    public void onServerStarted(MinecraftServer server) {
        this.server = server;
        createTables();
    }

    /** 입장 연출을 그 자리에서 튼다. 여러 틱짜리는 다음 틱부터 이어 그린다. */
    public void play(WinterEntrance entrance, ServerLevel level, Vec3 feet) {

        entrance.frame(level, feet, 0);

        if (entrance.frames() > 1) {
            running.add(new Running(entrance, level, feet));
        }
    }

    /** 설정 창에서 골랐을 때 보여 주기 — 입장 연출은 틱을 나눠 그려야 해서 여기를 거친다. */
    public void preview(ServerPlayer player, WinterCosmetic cosmetic) {

        if (cosmetic instanceof WinterEntrance entrance) {
            play(entrance, player.level(), player.position());
        } else {
            cosmetic.preview(player.level(), player.position());
        }
    }

    public void tick() {

        if (server == null) {
            return;
        }

        ticks++;

        for (Iterator<Running> it = running.iterator(); it.hasNext(); ) {
            Running run = it.next();
            run.entrance.frame(run.level, run.feet, ++run.age);
            if (run.age >= run.entrance.frames() - 1) {
                it.remove();
            }
        }

        boolean stepTick = ticks % STEP_TICKS == 0;
        boolean auraTick = ticks % AURA_TICKS == 0;

        if (!stepTick && !auraTick) {
            return;
        }

        for (ServerPlayer player : server.getPlayerList().getPlayers()) {

            if (player.isInvisible() || player.isSpectator()) {
                continue;
            }

            Profile profile = profiles.get(player.getUUID());

            if (profile == null) {
                continue;
            }

            if (stepTick && profile.chosen.get(Kind.FOOTSTEP) != null) {
                footstep(player, profile);
            }

            if (auraTick && Kind.AURA.byId(profile.chosen.get(Kind.AURA)) instanceof WinterAura aura) {
                aura.tick(player.level(), player.position(), ticks / AURA_TICKS);
            }
        }
    }

    private void footstep(ServerPlayer player, Profile profile) {

        Vec3 now = player.position();
        Vec3 before = lastPositions.put(player.getUUID(), now);

        if (before == null || player.isPassenger() || player.isInWater()) {
            return;
        }

        double dx = now.x - before.x;
        double dz = now.z - before.z;

        if (dx * dx + dz * dz >= MIN_STEP * MIN_STEP
                && Kind.FOOTSTEP.byId(profile.chosen.get(Kind.FOOTSTEP)) instanceof WinterFootstep step) {
            step.step(player.level(), now);
        }
    }

    // =========================
    // 가진 것 · 켠 것
    // =========================

    public boolean owns(ServerPlayer player, Kind kind, WinterCosmetic cosmetic) {
        return profile(player.getUUID()).owned.getOrDefault(kind, Set.of()).contains(cosmetic.id());
    }

    /** 켠 것. 없으면 null. */
    public WinterCosmetic chosen(ServerPlayer player, Kind kind) {
        return kind.byId(profile(player.getUUID()).chosen.get(kind));
    }

    /** null 이면 끈다. 안 가진 것이면 false. */
    public boolean choose(ServerPlayer player, Kind kind, WinterCosmetic cosmetic) {

        Profile profile = profile(player.getUUID());

        if (cosmetic != null && !owns(player, kind, cosmetic)) {
            return false;
        }

        if (cosmetic == null) {
            profile.chosen.remove(kind);
        } else {
            profile.chosen.put(kind, cosmetic.id());
        }

        saveChoice(player.getUUID(), kind, cosmetic == null ? null : cosmetic.id());
        return true;
    }

    /**
     * 시즌패스 보상으로 준다. 이미 가졌으면 false. 그 종류에 켠 게 없으면 바로 켜 준다 —
     * 받자마자 보이는 게 낫다.
     */
    public boolean unlock(ServerPlayer player, Kind kind, String id) {

        UUID uuid = player.getUUID();
        Profile profile = profile(uuid);
        Set<String> owned = profile.owned.computeIfAbsent(kind, k -> new HashSet<>());

        if (owned.contains(id) || !insertOwned(uuid, kind, id)) {
            return false;
        }

        owned.add(id);

        if (!profile.chosen.containsKey(kind)) {
            profile.chosen.put(kind, id);
            saveChoice(uuid, kind, id);
        }

        player.sendSystemMessage(Component.literal("[겨울 꾸미기] ").withStyle(ChatFormatting.AQUA)
                .append(Component.literal(kind.displayName + " " + kind.byId(id).displayName() + "을(를) 받았습니다. ")
                        .withStyle(ChatFormatting.WHITE))
                .append(Component.literal("시즌패스 창의 \"겨울 꾸미기\"에서 바꿀 수 있습니다.")
                        .withStyle(ChatFormatting.GRAY)));

        return true;
    }

    // =========================
    // DB
    // =========================

    private Profile profile(UUID uuid) {
        return profiles.computeIfAbsent(uuid, this::load);
    }

    private void createTables() {

        String owned = """
                CREATE TABLE IF NOT EXISTS pass_cosmetics (
                    uuid TEXT NOT NULL,
                    -- 'footstep' / 'aura' / 'entrance'
                    kind TEXT NOT NULL,
                    id TEXT NOT NULL,
                    unlocked_at INTEGER NOT NULL,
                    PRIMARY KEY (uuid, kind, id)
                )
                """;

        String chosen = """
                CREATE TABLE IF NOT EXISTS pass_cosmetic_choice (
                    uuid TEXT NOT NULL,
                    kind TEXT NOT NULL,
                    id TEXT NOT NULL,
                    PRIMARY KEY (uuid, kind)
                )
                """;

        try (PreparedStatement first = database.getConnection().prepareStatement(owned);
             PreparedStatement second = database.getConnection().prepareStatement(chosen)) {

            first.executeUpdate();
            second.executeUpdate();

        } catch (SQLException e) {
            ServerMod.LOGGER.error("겨울 꾸미기 표 생성에 실패했습니다.", e);
        }

        // 0.26.2: 16단계 발자국 "오로라 빛"(aurora)을 "모닥불 불씨"(ember)로 바꿨다. 이미 받은 사람은
        // 16단계가 "받음"으로 남아 새 것을 못 받으니, 가진 것과 켠 것을 그대로 옮겨 준다.
        for (String table : new String[]{"pass_cosmetics", "pass_cosmetic_choice"}) {
            try (PreparedStatement rename = database.getConnection().prepareStatement(
                    "UPDATE OR IGNORE " + table + " SET id = 'ember' WHERE kind = 'footstep' AND id = 'aurora'")) {
                rename.executeUpdate();
            } catch (SQLException e) {
                ServerMod.LOGGER.error("겨울 꾸미기 이름 옮기기 실패: {}", table, e);
            }
        }
    }

    private Profile load(UUID uuid) {

        Profile profile = new Profile();

        try (PreparedStatement statement = database.getConnection().prepareStatement(
                "SELECT kind, id FROM pass_cosmetics WHERE uuid = ?")) {

            statement.setString(1, uuid.toString());

            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    Kind kind = kind(result.getString("kind"));
                    if (kind != null) {
                        profile.owned.computeIfAbsent(kind, k -> new HashSet<>()).add(result.getString("id"));
                    }
                }
            }

            try (PreparedStatement choice = database.getConnection().prepareStatement(
                    "SELECT kind, id FROM pass_cosmetic_choice WHERE uuid = ?")) {

                choice.setString(1, uuid.toString());

                try (ResultSet result = choice.executeQuery()) {
                    while (result.next()) {
                        Kind kind = kind(result.getString("kind"));
                        if (kind != null) {
                            profile.chosen.put(kind, result.getString("id"));
                        }
                    }
                }
            }

        } catch (SQLException e) {
            ServerMod.LOGGER.error("겨울 꾸미기를 읽지 못했습니다: {}", uuid, e);
        }

        return profile;
    }

    private static Kind kind(String key) {
        for (Kind kind : Kind.values()) {
            if (kind.key.equals(key)) {
                return kind;
            }
        }
        return null;
    }

    private boolean insertOwned(UUID uuid, Kind kind, String id) {

        try (PreparedStatement statement = database.getConnection().prepareStatement(
                "INSERT INTO pass_cosmetics (uuid, kind, id, unlocked_at) VALUES (?, ?, ?, ?)")) {
            statement.setString(1, uuid.toString());
            statement.setString(2, kind.key);
            statement.setString(3, id);
            statement.setLong(4, System.currentTimeMillis());
            statement.executeUpdate();
            return true;
        } catch (SQLException e) {
            ServerMod.LOGGER.error("겨울 꾸미기 지급 기록 실패: {} / {} {}", uuid, kind.key, id, e);
            return false;
        }
    }

    private void saveChoice(UUID uuid, Kind kind, String id) {

        String sql = id == null
                ? "DELETE FROM pass_cosmetic_choice WHERE uuid = ? AND kind = ?"
                : "INSERT INTO pass_cosmetic_choice (uuid, kind, id) VALUES (?, ?, ?) "
                + "ON CONFLICT (uuid, kind) DO UPDATE SET id = excluded.id";

        try (PreparedStatement statement = database.getConnection().prepareStatement(sql)) {
            statement.setString(1, uuid.toString());
            statement.setString(2, kind.key);
            if (id != null) {
                statement.setString(3, id);
            }
            statement.executeUpdate();
        } catch (SQLException e) {
            ServerMod.LOGGER.error("겨울 꾸미기 선택 저장 실패: {} / {}", uuid, kind.key, e);
        }
    }
}
