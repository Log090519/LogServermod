package kr.servermod.pass;

import kr.servermod.ServerMod;
import kr.servermod.coin.CoinManager;
import kr.servermod.database.Database;
import kr.servermod.gui.Sounds;
import kr.servermod.name.NameStyleManager;
import kr.servermod.quest.Difficulty;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 시즌패스 — 점수 쌓기, 단계 보상 받기, 유료 줄 열기. 표는 {@link SeasonPass}.
 *
 * <p>유료 줄은 운영자가 명령어로 연다({@code /시즌패스 지급}). 후원을 어떻게 받을지는 사용자가
 * 아직 정하는 중이라(10-04), 확인 후 명령으로 열든 후원 사이트와 잇든 이 한 곳을 부르면 된다.
 *
 * <p>접속한 사람 것만 메모리에 들고, 바뀔 때마다 바로 DB 에 쓴다. 받은 기록은 DB 의 기본 키가
 * 막아 주므로 두 번 눌러도 두 번 받지 않는다 — 기록을 먼저 넣고, 넣어졌을 때만 준다.
 */
public class SeasonPassManager {

    private static final ZoneId KST = ZoneId.of("Asia/Seoul");

    /** 자정을 넘겨 계속 접속해 있는 사람의 출석을 잡는 주기. */
    private static final int ATTENDANCE_SWEEP_TICKS = 1200;

    public enum Track {
        FREE("free"), PAID("paid");

        final String key;

        Track(String key) {
            this.key = key;
        }
    }

    public enum ClaimResult {
        SUCCESS, NO_REWARD, NOT_REACHED, NEED_PREMIUM, NOT_READY, ALREADY, FAILED
    }

    private static final class State {
        int points;
        boolean premium;
        String attended;
        final Set<String> claims = new HashSet<>();
    }

    private final Database database;
    private final CoinManager coinManager;
    private final NameStyleManager nameStyles;
    private final WinterCosmetics cosmetics;

    private final Map<UUID, State> cache = new HashMap<>();

    private MinecraftServer server;
    private int sinceSweep;

    public SeasonPassManager(Database database, CoinManager coinManager, NameStyleManager nameStyles,
                             WinterCosmetics cosmetics) {
        this.database = database;
        this.coinManager = coinManager;
        this.nameStyles = nameStyles;
        this.cosmetics = cosmetics;
    }

    public WinterCosmetics cosmetics() {
        return cosmetics;
    }

    public void register() {

        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> attend(handler.getPlayer()));

        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) ->
                cache.remove(handler.getPlayer().getUUID()));
    }

    public void onServerStarted(MinecraftServer server) {
        this.server = server;
        createTables();
    }

    public void tick() {

        if (server == null || ++sinceSweep < ATTENDANCE_SWEEP_TICKS) {
            return;
        }

        sinceSweep = 0;

        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            attend(player);
        }
    }

    // =========================
    // 조회
    // =========================

    public int points(ServerPlayer player) {
        return onlineState(player).points;
    }

    public int tier(ServerPlayer player) {
        return SeasonPass.tierOf(points(player));
    }

    public boolean premium(ServerPlayer player) {
        return onlineState(player).premium;
    }

    public boolean claimed(ServerPlayer player, int tier, Track track) {
        return onlineState(player).claims.contains(claimKey(tier, track));
    }

    /** 지금 받을 수 있는 칸 수 — 창 단추와 안내에 쓴다. */
    public int claimable(ServerPlayer player) {

        int count = 0;

        for (int tier = 1; tier <= tier(player); tier++) {
            for (Track track : Track.values()) {
                if (canClaim(player, tier, track) == ClaimResult.SUCCESS) {
                    count++;
                }
            }
        }

        return count;
    }

    // =========================
    // 점수
    // =========================

    /** 하루 첫 접속(KST). 접속해 있는 채로 자정을 넘기면 다음 확인 때 잡힌다. */
    private void attend(ServerPlayer player) {

        State state = onlineState(player);
        String today = LocalDate.now(KST).toString();

        if (today.equals(state.attended)) {
            return;
        }

        state.attended = today;
        addPoints(player, SeasonPass.ATTENDANCE_POINTS, "출석");
    }

    /** 퀘스트 보상을 받았을 때 QuestManager 가 부른다. */
    public void onQuestCompleted(ServerPlayer player, Difficulty difficulty) {
        addPoints(player, SeasonPass.questPoints(difficulty), difficulty.displayName() + " 퀘스트");
    }

    private void addPoints(ServerPlayer player, int amount, String reason) {

        State state = onlineState(player);
        int before = SeasonPass.tierOf(state.points);

        // 다 채운 뒤에도 출석 날짜는 저장해야 해서 여기까지는 온다
        state.points = Math.min(SeasonPass.MAX_POINTS, state.points + amount);
        save(player.getUUID(), state);

        int after = SeasonPass.tierOf(state.points);

        if (after > before) {
            announceTier(player, after);
        } else if (state.points < SeasonPass.MAX_POINTS) {
            player.sendSystemMessage(Component.literal("[시즌패스] ").withStyle(ChatFormatting.GOLD)
                    .append(Component.literal(reason + " +" + amount + "점").withStyle(ChatFormatting.GRAY)));
        }
    }

    private void announceTier(ServerPlayer player, int tier) {

        player.sendSystemMessage(Component.literal("[시즌패스] ").withStyle(ChatFormatting.GOLD)
                .append(Component.literal(tier + "단계 달성! ").withStyle(ChatFormatting.YELLOW))
                .append(Component.literal("[보상 받기]").withStyle(style -> style
                        .withColor(ChatFormatting.GREEN)
                        .withClickEvent(new ClickEvent.RunCommand("/시즌패스"))
                        .withHoverEvent(new HoverEvent.ShowText(Component.literal("/시즌패스"))))));
        Sounds.ding(player);
    }

    /** 운영자 명령 — 보상·시험용. 접속하지 않은 사람에게도 된다. 음수면 뺀다. */
    public int adjustPoints(UUID uuid, int amount) {

        State state = state(uuid);
        state.points = Math.max(0, Math.min(SeasonPass.MAX_POINTS, state.points + amount));
        save(uuid, state);

        return state.points;
    }

    // =========================
    // 유료 줄
    // =========================

    /** 바뀌었으면 true. 접속 중이면 알려 준다. */
    public boolean setPremium(UUID uuid, boolean premium) {

        State state = state(uuid);

        if (state.premium == premium) {
            return false;
        }

        state.premium = premium;
        save(uuid, state);
        ServerMod.LOGGER.info("시즌패스 유료 줄 {}: {}", premium ? "지급" : "회수", uuid);

        ServerPlayer player = server == null ? null : server.getPlayerList().getPlayer(uuid);

        if (player != null && premium) {
            player.sendSystemMessage(Component.literal("[시즌패스] ").withStyle(ChatFormatting.GOLD)
                    .append(Component.literal("유료 줄이 열렸습니다. 후원 감사합니다! ").withStyle(ChatFormatting.YELLOW))
                    .append(Component.literal("[열기]").withStyle(style -> style
                            .withColor(ChatFormatting.GREEN)
                            .withClickEvent(new ClickEvent.RunCommand("/시즌패스")))));
            Sounds.achievement(player);
        }

        return true;
    }

    // =========================
    // 받기
    // =========================

    public static PassReward reward(int tier, Track track) {
        return track == Track.FREE ? SeasonPass.free(tier) : SeasonPass.paid(tier);
    }

    public ClaimResult canClaim(ServerPlayer player, int tier, Track track) {

        PassReward reward = reward(tier, track);

        if (reward == null) {
            return ClaimResult.NO_REWARD;
        }

        if (claimed(player, tier, track)) {
            return ClaimResult.ALREADY;
        }

        if (tier > tier(player)) {
            return ClaimResult.NOT_REACHED;
        }

        if (track == Track.PAID && !premium(player)) {
            return ClaimResult.NEED_PREMIUM;
        }

        return reward.ready() ? ClaimResult.SUCCESS : ClaimResult.NOT_READY;
    }

    public ClaimResult claim(ServerPlayer player, int tier, Track track) {

        ClaimResult check = canClaim(player, tier, track);

        if (check != ClaimResult.SUCCESS) {
            return check;
        }

        UUID uuid = player.getUUID();

        if (!recordClaim(uuid, tier, track)) {
            return ClaimResult.FAILED;
        }

        onlineState(player).claims.add(claimKey(tier, track));
        give(player, reward(tier, track));

        ServerMod.LOGGER.info("시즌패스 보상: {} / {}단계 {}", player.getName().getString(), tier, track.key);
        return ClaimResult.SUCCESS;
    }

    /** 받을 수 있는 걸 전부. 받은 개수. */
    public int claimAll(ServerPlayer player) {

        int count = 0;

        for (int tier = 1; tier <= tier(player); tier++) {
            for (Track track : Track.values()) {
                if (claim(player, tier, track) == ClaimResult.SUCCESS) {
                    count++;
                }
            }
        }

        return count;
    }

    private void give(ServerPlayer player, PassReward reward) {

        switch (reward) {

            case PassReward.Coins coins -> coinManager.addCoins(player.getUUID(), coins.amount());

            case PassReward.Give give -> {
                ItemStack stack = new ItemStack(give.item(), give.count());

                // 가방이 차 있으면 발밑에 떨군다 — 받은 기록은 이미 남았으니 잃어버리면 안 된다
                if (!player.getInventory().add(stack) && !stack.isEmpty()) {
                    player.drop(stack, false);
                }
            }

            case PassReward.TitleReward title -> nameStyles.grant(player.getUUID(), title.titleId());

            case PassReward.ColorReward color -> {
                if (nameStyles.grantColor(player.getUUID(), color.color())) {
                    player.sendSystemMessage(Component.literal("이름 색 ").withStyle(ChatFormatting.GREEN)
                            .append(color.color().paint(color.color().displayName()))
                            .append(Component.literal("을(를) 받았습니다. /칭호 에서 바꿀 수 있습니다.")
                                    .withStyle(ChatFormatting.GREEN)));
                }
            }

            case PassReward.Effect effect -> cosmetics.unlock(player, effect.kind(), effect.id());

            case PassReward.Soon soon -> ServerMod.LOGGER.warn("준비 중인 보상을 주려 했습니다: {}", soon.name());
        }
    }

    // =========================
    // DB
    // =========================

    private static String claimKey(int tier, Track track) {
        return tier + ":" + track.key;
    }

    /** 접속한 사람 — 메모리에 들고 있다(나가면 지운다). */
    private State onlineState(ServerPlayer player) {
        return cache.computeIfAbsent(player.getUUID(), this::load);
    }

    /** 운영자 명령용. 접속 중이면 메모리 것, 아니면 DB 에서 새로 읽은 것(메모리에 남기지 않는다). */
    private State state(UUID uuid) {
        State cached = cache.get(uuid);
        return cached != null ? cached : load(uuid);
    }

    private void createTables() {

        String progress = """
                CREATE TABLE IF NOT EXISTS season_pass (
                    uuid TEXT NOT NULL,
                    season INTEGER NOT NULL,
                    points INTEGER NOT NULL DEFAULT 0,
                    -- 1 이면 유료 줄이 열렸다
                    premium INTEGER NOT NULL DEFAULT 0,
                    -- 마지막으로 출석 점수를 받은 날 (KST, 2026-10-04)
                    attended TEXT,
                    PRIMARY KEY (uuid, season)
                )
                """;

        String claims = """
                CREATE TABLE IF NOT EXISTS season_pass_claims (
                    uuid TEXT NOT NULL,
                    season INTEGER NOT NULL,
                    tier INTEGER NOT NULL,
                    -- 'free' 또는 'paid'
                    track TEXT NOT NULL,
                    claimed_at INTEGER NOT NULL,
                    PRIMARY KEY (uuid, season, tier, track)
                )
                """;

        try (PreparedStatement first = database.getConnection().prepareStatement(progress);
             PreparedStatement second = database.getConnection().prepareStatement(claims)) {

            first.executeUpdate();
            second.executeUpdate();

        } catch (SQLException e) {
            ServerMod.LOGGER.error("시즌패스 표 생성에 실패했습니다.", e);
        }
    }

    /** 실패해도 빈 상태 — 창이 0점으로 보일 뿐 접속은 된다. */
    private State load(UUID uuid) {

        State state = new State();

        try (PreparedStatement statement = database.getConnection().prepareStatement(
                "SELECT points, premium, attended FROM season_pass WHERE uuid = ? AND season = ?")) {

            statement.setString(1, uuid.toString());
            statement.setInt(2, SeasonPass.SEASON);

            try (ResultSet result = statement.executeQuery()) {
                if (result.next()) {
                    state.points = result.getInt("points");
                    state.premium = result.getInt("premium") == 1;
                    state.attended = result.getString("attended");
                }
            }

        } catch (SQLException e) {
            ServerMod.LOGGER.error("시즌패스를 읽지 못했습니다: {}", uuid, e);
        }

        try (PreparedStatement statement = database.getConnection().prepareStatement(
                "SELECT tier, track FROM season_pass_claims WHERE uuid = ? AND season = ?")) {

            statement.setString(1, uuid.toString());
            statement.setInt(2, SeasonPass.SEASON);

            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    state.claims.add(result.getInt("tier") + ":" + result.getString("track"));
                }
            }

        } catch (SQLException e) {
            ServerMod.LOGGER.error("시즌패스 받은 기록을 읽지 못했습니다: {}", uuid, e);
        }

        return state;
    }

    private void save(UUID uuid, State state) {

        String sql = """
                INSERT INTO season_pass (uuid, season, points, premium, attended) VALUES (?, ?, ?, ?, ?)
                ON CONFLICT (uuid, season) DO UPDATE SET
                    points = excluded.points, premium = excluded.premium, attended = excluded.attended
                """;

        try (PreparedStatement statement = database.getConnection().prepareStatement(sql)) {
            statement.setString(1, uuid.toString());
            statement.setInt(2, SeasonPass.SEASON);
            statement.setInt(3, state.points);
            statement.setInt(4, state.premium ? 1 : 0);
            statement.setString(5, state.attended);
            statement.executeUpdate();
        } catch (SQLException e) {
            ServerMod.LOGGER.error("시즌패스 저장 실패: {}", uuid, e);
        }
    }

    /** 기본 키에 막히면(이미 받음) false. */
    private boolean recordClaim(UUID uuid, int tier, Track track) {

        try (PreparedStatement statement = database.getConnection().prepareStatement(
                "INSERT INTO season_pass_claims (uuid, season, tier, track, claimed_at) VALUES (?, ?, ?, ?, ?)")) {
            statement.setString(1, uuid.toString());
            statement.setInt(2, SeasonPass.SEASON);
            statement.setInt(3, tier);
            statement.setString(4, track.key);
            statement.setLong(5, System.currentTimeMillis());
            statement.executeUpdate();
            return true;
        } catch (SQLException e) {
            ServerMod.LOGGER.error("시즌패스 받은 기록 실패: {} / {}단계 {}", uuid, tier, track.key, e);
            return false;
        }
    }
}
