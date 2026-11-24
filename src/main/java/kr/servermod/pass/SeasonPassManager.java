package kr.servermod.pass;

import kr.servermod.ServerMod;
import kr.servermod.coin.CoinManager;
import kr.servermod.cosmetic.FootstepManager;
import kr.servermod.database.Database;
import kr.servermod.gui.Sounds;
import kr.servermod.name.NameStyleManager;
import kr.servermod.quest.Difficulty;
import kr.servermod.tutorial.TutorialRun;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Input;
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
import java.util.function.LongSupplier;

/**
 * 시즌패스 — 점수 쌓기, 단계 보상 받기, 유료 줄 열기. 표는 {@link SeasonPass}.
 *
 * <p>유료 줄은 운영자가 명령어로 연다({@code /시즌패스 지급}). 값을 어떻게 받을지는 사용자가
 * 정한다(10-04) — 확인 후 명령으로 열든 결제 사이트와 잇든 이 한 곳을 부르면 된다. 받는 게 있으니 "후원"이 아니라 "구매"(1.5.0).
 * 유료 줄이 있으면 전용 부지도 쓴다({@code plot.PlotManager}) — 거두면 부지는 잠긴다.
 *
 * <p>접속한 사람 것만 메모리에 들고, 바뀔 때마다 바로 DB 에 쓴다(1초마다 바뀌는 플레이 시간만 1분마다·
 * 나갈 때·서버를 끌 때 모아 쓴다). 받은 기록은 DB 의 기본 키가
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

    /** 플레이 시간을 1초씩 센다. */
    private static final int PLAY_TICK = 20;

    /** 플레이 시간은 1초마다 바뀌어서 바로 쓰지 않고 이 주기로 모아 쓴다(나갈 때·서버를 끌 때도 쓴다). */
    private static final int PLAY_SAVE_TICKS = 1200;

    private static final class State {
        int points;
        boolean premium;
        /** 구매 혜택(발자국 또는 그 값의 잎)을 받았는지 — {@link #deliverGift}. */
        boolean gifted;
        String attended;
        final Set<String> claims = new HashSet<>();

        /** 다음 플레이 점수까지 쌓인 초 — 날이 바뀌어도, 나갔다 와도 이어진다. */
        int playSeconds;
        boolean playDirty;

        // 잠수 판단 — 저장하지 않는다
        float lastYaw;
        float lastPitch;
        Input lastInput;
        int idleSeconds;
    }

    private final Database database;
    private final CoinManager coinManager;
    private final NameStyleManager nameStyles;
    private final WinterCosmetics cosmetics;
    private final LongSupplier footstepPrice;

    private final Map<UUID, State> cache = new HashMap<>();

    /** 발전 과제 믹스인이 부른다 — 믹스인은 매니저를 넘겨받을 길이 없다. */
    private static SeasonPassManager instance;

    private MinecraftServer server;
    private int sinceSweep;
    private int sincePlayTick;
    private int sincePlaySave;

    public SeasonPassManager(Database database, CoinManager coinManager, NameStyleManager nameStyles,
                             WinterCosmetics cosmetics, LongSupplier footstepPrice) {
        this.database = database;
        this.coinManager = coinManager;
        this.nameStyles = nameStyles;
        this.cosmetics = cosmetics;
        this.footstepPrice = footstepPrice;
        instance = this;
    }

    public static SeasonPassManager instance() {
        return instance;
    }

    public WinterCosmetics cosmetics() {
        return cosmetics;
    }

    public void register() {

        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> attend(handler.getPlayer()));

        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> unload(handler.getPlayer().getUUID()));
    }

    public void onServerStarted(MinecraftServer server) {
        this.server = server;
        createTables();
    }

    /** 서버를 끌 때 DB 를 닫기 전에 — 접속해 있던 사람의 플레이 시간을 쓴다. */
    public void saveAll() {
        cache.forEach(this::savePlayIfDirty);
    }

    /** 나간 사람 — 플레이 시간을 쓰고 메모리에서 지운다. 시험에서도 부른다. */
    public void unload(UUID uuid) {
        State state = cache.remove(uuid);
        if (state != null) {
            savePlayIfDirty(uuid, state);
        }
    }

    public void tick() {

        if (server == null) {
            return;
        }

        if (++sincePlayTick >= PLAY_TICK) {
            sincePlayTick = 0;
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                playSecond(player);
                deliverGift(player);
            }
        }

        if (++sincePlaySave >= PLAY_SAVE_TICKS) {
            sincePlaySave = 0;
            saveAll();
        }

        if (++sinceSweep < ATTENDANCE_SWEEP_TICKS) {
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

    /** 떠돌이 상인의 부탁을 들어줬을 때 TraderEvent 가 부른다. */
    public void onTraderEvent(ServerPlayer player) {
        addPoints(player, SeasonPass.EVENT_POINTS, "떠돌이 상인의 부탁");
    }

    /** 하루 퀘스트 셋을 다 끝낸 날(하루 한 번) — QuestManager 의 onFullDay. */
    public void onQuestFullDay(ServerPlayer player) {
        addPoints(player, SeasonPass.FULL_DAY_POINTS, "오늘 퀘스트 셋 다");
    }

    /** 선장 배에 올랐을 때 VoyageEvent 가 부른다. */
    public void onVoyageBoarded(ServerPlayer player) {
        addPoints(player, SeasonPass.VOYAGE_POINTS, "선장 배 승선");
    }

    /** 설산 원정 한 장을 끝냈을 때 StoryManager 가 부른다. */
    public void onChapterDone(ServerPlayer player, String chapter) {
        addPoints(player, SeasonPass.CHAPTER_POINTS, "설산 원정 " + chapter);
    }

    /** 대결장 결투에서 이겼을 때(PVP 코인을 받는 판만) PvpManager 가 부른다. */
    public void onDuelWon(ServerPlayer player) {
        addPoints(player, SeasonPass.DUEL_POINTS, "결투 승리");
    }

    /**
     * 발전 과제를 막 깼을 때 — {@code mixin/PlayerAdvancementsPassMixin} 이 부른다(안 깬 것이 깬 것으로 바뀔 때 한 번뿐이라 따로
     * 기억할 것이 없다). 화면에 안 보이는 과제(레시피 해금 등 수백 개)는 뺀다. 들어오는 도중(아직 연결 전)에 저절로 깨지는 과제는
     * 채팅을 보낼 수 없어 건너뛴다. 이름은 바로 위 바닐라 채팅이 알려 주니 "발전 과제"만.
     */
    public void onAdvancement(ServerPlayer player, AdvancementHolder holder) {

        // 튜토리얼 무대에서 깬 과제(연습 물건)는 점수 없음
        if (server == null || player.connection == null || kr.servermod.tutorial.TutorialRun.inStage(player)) {
            return;
        }

        holder.value().display().ifPresent(display ->
                addPoints(player, SeasonPass.advancementPoints(display.getType()), "발전 과제"));
    }

    /**
     * 1초에 한 번. 시선이 돌았거나 누른 키가 바뀌었으면 움직이는 중이고, 그대로인 채
     * {@link SeasonPass#IDLE_SECONDS} 가 지나면 잠수라 세지 않는다. 시험에서도 직접 부른다.
     */
    public void playSecond(ServerPlayer player) {

        // 시즌패스 부지(1.5.0)에서 짓는 시간은 플레이 시간 점수에 안 친다 — 부지가 점수 · 무료 줄 잎이 되는 길
        if (kr.servermod.plot.PlotManager.busy(player)) {
            return;
        }

        State state = onlineState(player);

        boolean active = Math.abs(player.getYRot() - state.lastYaw) + Math.abs(player.getXRot() - state.lastPitch) > 0.01f
                || !player.getLastClientInput().equals(state.lastInput);

        state.lastYaw = player.getYRot();
        state.lastPitch = player.getXRot();
        state.lastInput = player.getLastClientInput();
        state.idleSeconds = active ? 0 : state.idleSeconds + 1;

        if (state.idleSeconds >= SeasonPass.IDLE_SECONDS) {
            return;
        }

        state.playSeconds++;
        state.playDirty = true;

        if (state.playSeconds < SeasonPass.PLAY_SECONDS) {
            return;
        }

        state.playSeconds -= SeasonPass.PLAY_SECONDS;
        savePlayIfDirty(player.getUUID(), state);
        addPoints(player, SeasonPass.PLAY_POINTS, "플레이 1시간");
    }

    /** 다음 플레이 점수까지 남은 초. */
    public int playSecondsLeft(ServerPlayer player) {
        return SeasonPass.PLAY_SECONDS - onlineState(player).playSeconds;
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
                .append(Component.literal("인벤토리의 시즌패스 단추에서 받으세요.").withStyle(ChatFormatting.GRAY)));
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
                    .append(Component.literal("유료 줄이 열렸습니다. 구매해 주셔서 감사합니다! /부지 로 전용 부지에 갈 수 있습니다.").withStyle(ChatFormatting.YELLOW)));
            Sounds.achievement(player);
        }

        return true;
    }

    /**
     * 구매 혜택(11-08 사용자) — 발자국을 준다. 이미 샀으면 그 값만큼 잎을 돌려준다: 안 산 구매자는 그 값을 아끼는 셈이라 둘이 같아진다.
     * 패스로 받는 발도장은 발자국이 있어야 쓴다. 회수해도 되찾지 않는다.
     *
     * <p>{@link #tick} 이 1초마다 부르는 한 길뿐이다 — 오프라인 지급 · 이미 산 사람 소급 · 튜토리얼이 끝난 뒤가 다 여기서 잡힌다.
     * 기록을 먼저 넣고, 넣어졌을 때만 준다. 맡긴 기록이 남은 동안(튜토리얼 중 · 끊겼다 돌아와 돌려받기 전)은 미룬다 — 그때 준 잎은
     * 돌려받을 때 맡긴 값으로 덮여 사라진다. 시험에서도 직접 부른다.
     */
    public void deliverGift(ServerPlayer player) {

        State state = onlineState(player);

        if (!state.premium || state.gifted) {
            return;
        }

        UUID uuid = player.getUUID();
        TutorialRun tutorial = TutorialRun.instance();

        if (tutorial != null && tutorial.hasStash(uuid)) {
            return;
        }

        // 실패해도 매초 다시 하지 않는다 — 다음 접속 때 다시
        state.gifted = true;

        if (!recordGift(uuid)) {
            return;
        }

        boolean owned = FootstepManager.owns(player);
        long price = footstepPrice.getAsLong();

        if (!(owned ? coinManager.addCoins(uuid, price) : FootstepManager.unlock(player))) {
            forgetGift(uuid);
            return;
        }

        ServerMod.LOGGER.info("시즌패스 구매 혜택: {} — {}", player.getName().getString(), owned ? price + " 잎" : "발자국");
        player.sendSystemMessage(Component.literal("[시즌패스] ").withStyle(ChatFormatting.GOLD)
                .append(Component.literal(owned
                        ? "이미 발자국이 있어 구매 혜택으로 " + String.format("%,d", price) + " 잎을 돌려드렸습니다."
                        : "구매 혜택으로 발자국을 받았습니다.").withStyle(ChatFormatting.YELLOW)));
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

        // 받은 기록을 먼저 남기고 준다(거꾸로면 기록이 실패했을 때 몇 번이고 받는다). 잎이 안 들어갔으면 기록을 되돌려 다시 받을 수 있게
        // (11-13 — 전엔 기록만 남고 잎은 못 받은 채 끝났다). 물건은 가방이 차도 발밑에 떨어지고, 칭호 · 꾸미기는 이미 가진 것도
        // "안 줌"이라 실패로 보지 않는다.
        if (!give(player, reward(tier, track))) {
            onlineState(player).claims.remove(claimKey(tier, track));
            forgetClaim(uuid, tier, track);
            return ClaimResult.FAILED;
        }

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

    /** 준다. 잎이 안 들어갔을 때만 false(받은 기록을 되돌린다). */
    private boolean give(ServerPlayer player, PassReward reward) {

        switch (reward) {

            case PassReward.Coins coins -> {
                return coinManager.addCoins(player.getUUID(), coins.amount());
            }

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
                            .append(Component.literal(kr.servermod.Josa.eulReul(color.color().displayName()) + " 받았습니다. 상점의 이름 꾸미기에서 바꿀 수 있습니다.")
                                    .withStyle(ChatFormatting.GREEN)));
                }
            }

            case PassReward.Effect effect -> cosmetics.unlock(player, effect.kind(), effect.id());

            case PassReward.Soon soon -> ServerMod.LOGGER.warn("준비 중인 보상을 주려 했습니다: {}", soon.name());
        }

        return true;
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

        // 구매 혜택을 받은 사람 — 한 사람 한 번(deliverGift)
        String gift = """
                CREATE TABLE IF NOT EXISTS season_pass_gift (
                    uuid TEXT NOT NULL,
                    season INTEGER NOT NULL,
                    given_at INTEGER NOT NULL,
                    PRIMARY KEY (uuid, season)
                )
                """;

        // 따로 둔 이유: 이미 있는 season_pass 표에 칸을 더하려면 ALTER 가 필요해서(10-06 에 더함)
        String play = """
                CREATE TABLE IF NOT EXISTS season_pass_play (
                    uuid TEXT NOT NULL,
                    season INTEGER NOT NULL,
                    -- 다음 플레이 점수까지 쌓인 초
                    -- (0.1.8 에서 만든 표엔 하루 횟수 칸 day·rewards 가 더 있다 — 안 쓴다, 오픈 날 DB 를 새로 만들면 없어짐)
                    seconds INTEGER NOT NULL DEFAULT 0,
                    PRIMARY KEY (uuid, season)
                )
                """;

        try (PreparedStatement first = database.getConnection().prepareStatement(progress);
             PreparedStatement second = database.getConnection().prepareStatement(claims);
             PreparedStatement third = database.getConnection().prepareStatement(play);
             PreparedStatement fourth = database.getConnection().prepareStatement(gift)) {

            first.executeUpdate();
            second.executeUpdate();
            third.executeUpdate();
            fourth.executeUpdate();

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

        try (PreparedStatement statement = database.getConnection().prepareStatement(
                "SELECT 1 FROM season_pass_gift WHERE uuid = ? AND season = ?")) {

            statement.setString(1, uuid.toString());
            statement.setInt(2, SeasonPass.SEASON);

            try (ResultSet result = statement.executeQuery()) {
                state.gifted = result.next();
            }

        } catch (SQLException e) {
            // 못 읽었으면 받은 것으로 친다 — 두 번 주는 것보다 다음 접속으로 미루는 게 낫다
            state.gifted = true;
            ServerMod.LOGGER.error("시즌패스 구매 혜택 기록을 읽지 못했습니다: {}", uuid, e);
        }

        try (PreparedStatement statement = database.getConnection().prepareStatement(
                "SELECT seconds FROM season_pass_play WHERE uuid = ? AND season = ?")) {

            statement.setString(1, uuid.toString());
            statement.setInt(2, SeasonPass.SEASON);

            try (ResultSet result = statement.executeQuery()) {
                if (result.next()) {
                    state.playSeconds = result.getInt("seconds");
                }
            }

        } catch (SQLException e) {
            ServerMod.LOGGER.error("시즌패스 플레이 시간을 읽지 못했습니다: {}", uuid, e);
        }

        return state;
    }

    private void savePlayIfDirty(UUID uuid, State state) {

        if (!state.playDirty) {
            return;
        }

        String sql = """
                INSERT INTO season_pass_play (uuid, season, seconds) VALUES (?, ?, ?)
                ON CONFLICT (uuid, season) DO UPDATE SET seconds = excluded.seconds
                """;

        try (PreparedStatement statement = database.getConnection().prepareStatement(sql)) {
            statement.setString(1, uuid.toString());
            statement.setInt(2, SeasonPass.SEASON);
            statement.setInt(3, state.playSeconds);
            statement.executeUpdate();
            state.playDirty = false;
        } catch (SQLException e) {
            ServerMod.LOGGER.error("시즌패스 플레이 시간 저장 실패: {}", uuid, e);
        }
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

    /** 받은 기록을 되돌린다 — 잎이 안 들어갔을 때({@link #claim}). */
    private void forgetClaim(UUID uuid, int tier, Track track) {

        ServerMod.LOGGER.error("시즌패스 보상을 주지 못해 받은 기록을 되돌립니다: {} / {}단계 {}", uuid, tier, track.key);

        try (PreparedStatement statement = database.getConnection().prepareStatement(
                "DELETE FROM season_pass_claims WHERE uuid = ? AND season = ? AND tier = ? AND track = ?")) {
            statement.setString(1, uuid.toString());
            statement.setInt(2, SeasonPass.SEASON);
            statement.setInt(3, tier);
            statement.setString(4, track.key);
            statement.executeUpdate();
        } catch (SQLException e) {
            ServerMod.LOGGER.error("시즌패스 받은 기록을 되돌리지 못했습니다: {} / {}단계 {}", uuid, tier, track.key, e);
        }
    }

    private boolean recordGift(UUID uuid) {

        try (PreparedStatement statement = database.getConnection().prepareStatement(
                "INSERT INTO season_pass_gift (uuid, season, given_at) VALUES (?, ?, ?)")) {
            statement.setString(1, uuid.toString());
            statement.setInt(2, SeasonPass.SEASON);
            statement.setLong(3, System.currentTimeMillis());
            statement.executeUpdate();
            return true;
        } catch (SQLException e) {
            ServerMod.LOGGER.error("시즌패스 구매 혜택 기록 실패: {}", uuid, e);
            return false;
        }
    }

    /** 기록은 넣었는데 주지 못했을 때 — 다음 접속 때 다시 준다. */
    private void forgetGift(UUID uuid) {

        ServerMod.LOGGER.error("시즌패스 구매 혜택을 주지 못했습니다: {}", uuid);

        try (PreparedStatement statement = database.getConnection().prepareStatement(
                "DELETE FROM season_pass_gift WHERE uuid = ? AND season = ?")) {
            statement.setString(1, uuid.toString());
            statement.setInt(2, SeasonPass.SEASON);
            statement.executeUpdate();
        } catch (SQLException e) {
            ServerMod.LOGGER.error("시즌패스 구매 혜택 기록을 지우지 못했습니다: {}", uuid, e);
        }
    }
}
