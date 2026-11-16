package kr.servermod.name;

import kr.servermod.ServerMod;
import kr.servermod.coin.CoinManager;
import kr.servermod.database.Database;
import kr.servermod.gui.Sounds;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 이름 색 · 칭호. 채팅, 머리 위 이름표, 탭 목록에 {@code [칭호]닉네임} 으로 보인다.
 *
 * <p>색도 칭호도 한 번 사면 영구히 갖고, 가진 것끼리는 공짜로 바꿔 낀다(사용자 결정,
 * 2026-09-24). 색은 한 가지에 10만, 무지개는 50만. 닉네임 색은 닉네임에만 칠하고
 * 칭호는 제 색을 따로 갖는다.
 *
 * <p>어떻게 보이게 하나: 스코어보드 팀을 쓰면 바닐라만으로 되지만 팀 색은 16가지 고정색이라
 * 무지개를 못 한다. 그래서 {@code Player.getDisplayName} 자체를 바꿨다
 * ({@code PlayerDisplayNameMixin}). 서버에서 바꾸면 채팅·입장·죽음 메시지가 한 번에 바뀌고,
 * 이름표는 클라이언트가 그리므로 탭 목록 이름을 통해 넘겨준다({@link NameStyles}).
 *
 * <p>상태는 접속한 사람 것만 메모리에 들고 있다. 이름은 채팅 한 줄마다, 탭 목록 갱신마다
 * 불리므로 매번 DB 를 읽을 수 없다. 모든 변경이 이 클래스를 거치므로 메모리와 DB 가 어긋나지 않는다.
 */
public class NameStyleManager {

    public static final long COLOR_PRICE = 100_000L;
    public static final long RAINBOW_PRICE = 500_000L;

    private static final String KIND_COLOR = "color";
    private static final String KIND_TITLE = "title";

    public enum Result {
        SUCCESS, ALREADY_OWNED, NOT_ENOUGH_COINS, FAILED
    }

    /** 한 사람의 상태. */
    private static final class Profile {

        final Set<NameColor> colors = EnumSet.noneOf(NameColor.class);
        final Set<String> titles = new LinkedHashSet<>();

        /** null 이면 기본(하양). */
        NameColor color;

        /** null 이면 칭호 없음. */
        Title title;
    }

    private final Database database;
    private final CoinManager coinManager;

    private final Map<UUID, Profile> profiles = new HashMap<>();

    private MinecraftServer server;

    public NameStyleManager(Database database, CoinManager coinManager) {
        this.database = database;
        this.coinManager = coinManager;
    }

    public void register() {

        NameStyles.setServerLookup(this::styledName);

        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) ->
                profiles.remove(handler.getPlayer().getUUID()));
    }

    public void onServerStarted(MinecraftServer server) {
        this.server = server;
        createTables();
    }

    // =========================
    // 이름 만들기
    // =========================

    /** {@code [칭호]닉네임}. 닉네임 색은 닉네임에만 칠한다. */
    public static MutableComponent compose(String name, NameColor color, Title title) {

        MutableComponent out = Component.empty();

        if (title != null) {
            out.append(title.tag());
        }

        return out.append(color == null ? Component.literal(name) : color.paint(name));
    }

    /**
     * 보이는 닉네임 — 디스코드를 연동했으면 디스코드 이름(11-04 사용자, {@code discord.DiscordLink}), 아니면 마크 닉.
     * {@code getName} 은 그대로라 명령어 대상 · 귓속말은 마크 닉이다.
     */
    public static String shownName(Player player) {
        String discord = kr.servermod.discord.DiscordLink.displayName(player.getUUID());
        return discord != null ? discord : player.getName().getString();
    }

    /** 믹스인이 부른다. 꾸민 것도 디스코드 이름도 없으면 null — 바닐라 이름 그대로 둔다. */
    private Component styledName(Player player) {

        try {
            Profile profile = profile(player.getUUID());

            if (profile.color == null && profile.title == null
                    && kr.servermod.discord.DiscordLink.displayName(player.getUUID()) == null) {
                return null;
            }

            return compose(shownName(player), profile.color, profile.title);

        } catch (RuntimeException e) {
            // 이름 하나 때문에 채팅이나 접속이 막히면 안 된다
            ServerMod.LOGGER.error("꾸민 이름을 만들지 못했습니다: {}", player.getUUID(), e);
            return null;
        }
    }

    /** 창에 보여줄 "지금 내 이름". 꾸민 게 없어도 이름은 나온다. */
    public Component currentName(ServerPlayer player) {
        Profile profile = profile(player.getUUID());
        return compose(shownName(player), profile.color, profile.title);
    }

    /** 보이는 이름이 바뀌었다(디스코드 연동 · 별명) — 탭 목록 · 이름표를 다시 보낸다. */
    public void refreshName(UUID uuid) {
        broadcastName(uuid);
    }

    // =========================
    // 조회
    // =========================

    public NameColor color(ServerPlayer player) {
        return profile(player.getUUID()).color;
    }

    public Title title(ServerPlayer player) {
        return profile(player.getUUID()).title;
    }

    public boolean owns(ServerPlayer player, NameColor color) {
        return profile(player.getUUID()).colors.contains(color);
    }

    public boolean owns(ServerPlayer player, Title title) {
        return profile(player.getUUID()).titles.contains(title.id());
    }

    public int ownedColors(ServerPlayer player) {
        return profile(player.getUUID()).colors.size();
    }

    public int ownedTitles(ServerPlayer player) {
        return profile(player.getUUID()).titles.size();
    }

    /** 0 이면 살 수 없다(시즌패스 색). */
    public static long price(NameColor color) {

        if (color.passOnly()) {
            return 0;
        }

        return color == NameColor.RAINBOW ? RAINBOW_PRICE : COLOR_PRICE;
    }

    public long coins(ServerPlayer player) {
        return coinManager.getCoins(player.getUUID());
    }

    // =========================
    // 사기 / 바꿔 끼기
    // =========================

    /** 사자마자 그 색으로 바꾼다 — 사는 건 쓰려는 것이다. */
    public Result buy(ServerPlayer player, NameColor color) {

        Profile profile = profile(player.getUUID());

        if (profile.colors.contains(color)) {
            return Result.ALREADY_OWNED;
        }

        if (price(color) <= 0) {
            return Result.FAILED;
        }

        Result paid = pay(player, price(color), KIND_COLOR, color.id());

        if (paid == Result.SUCCESS) {
            profile.colors.add(color);
            setColor(player, color);
        }

        return paid;
    }

    public Result buy(ServerPlayer player, Title title) {

        Profile profile = profile(player.getUUID());

        if (profile.titles.contains(title.id())) {
            return Result.ALREADY_OWNED;
        }

        if (!title.purchasable()) {
            return Result.FAILED;
        }

        Result paid = pay(player, title.price(), KIND_TITLE, title.id());

        if (paid == Result.SUCCESS) {
            profile.titles.add(title.id());
            setTitle(player, title);
        }

        return paid;
    }

    /** 코인을 먼저 빼고 기록한다. 기록이 실패하면 코인을 돌려준다. */
    private Result pay(ServerPlayer player, long price, String kind, String id) {

        UUID uuid = player.getUUID();

        // 튜토리얼 무대에선 못 산다(11-16) — 나올 때 잎을 들어가기 전으로 되돌려서 칭호 · 이름 색이 공짜가 된다.
        // 이름 색은 창에서 막고 있었는데 칭호가 빠져 있었다. 길이 몇이든 여기 한 곳에서 막는다
        if (kr.servermod.tutorial.TutorialRun.inStage(player)) {
            return Result.FAILED;
        }

        if (!coinManager.removeCoins(uuid, price)) {
            return Result.NOT_ENOUGH_COINS;
        }

        if (!unlock(uuid, kind, id)) {
            coinManager.addCoins(uuid, price);
            return Result.FAILED;
        }

        ServerMod.LOGGER.info("이름 꾸미기 구매: {} / {} {} / {} 코인",
                player.getName().getString(), kind, id, price);

        return Result.SUCCESS;
    }

    /** null 이면 기본색으로. 안 가진 색이면 false. */
    public boolean setColor(ServerPlayer player, NameColor color) {

        Profile profile = profile(player.getUUID());

        if (color != null && !profile.colors.contains(color)) {
            return false;
        }

        profile.color = color;
        saveStyle(player.getUUID(), profile);
        broadcastName(player.getUUID());

        return true;
    }

    /** null 이면 칭호를 뗀다. 안 가진 칭호면 false. */
    public boolean setTitle(ServerPlayer player, Title title) {

        Profile profile = profile(player.getUUID());

        if (title != null && !profile.titles.contains(title.id())) {
            return false;
        }

        profile.title = title;
        saveStyle(player.getUUID(), profile);
        broadcastName(player.getUUID());

        return true;
    }

    // =========================
    // 칭호 주기 (업적 · 운영자)
    // =========================

    /**
     * 칭호를 준다. 이미 가졌으면 아무 일도 없이 false.
     *
     * <p>업적 칭호면 서버 전체에 알린다. 달고 있는 칭호가 없으면 바로 달아준다 — 처음 얻은
     * 칭호를 굳이 창을 열어 달 필요는 없다. 이미 다른 걸 달고 있으면 그대로 둔다.
     *
     * <p>접속하지 않은 사람에게도 줄 수 있다(운영자 명령). 그때는 다음 접속부터 보인다.
     */
    public boolean grant(UUID uuid, String titleId) {

        Title title = TitleCatalog.byId(titleId);

        if (title == null) {
            ServerMod.LOGGER.warn("없는 칭호를 주려 했습니다: {}", titleId);
            return false;
        }

        Profile profile = profile(uuid);

        if (profile.titles.contains(title.id()) || !unlock(uuid, KIND_TITLE, title.id())) {
            return false;
        }

        profile.titles.add(title.id());

        if (profile.title == null) {
            profile.title = title;
            saveStyle(uuid, profile);
            broadcastName(uuid);
        }

        ServerMod.LOGGER.info("칭호 지급: {} / {}", uuid, title.id());

        ServerPlayer player = server == null ? null : server.getPlayerList().getPlayer(uuid);

        if (player == null) {
            return true;
        }

        if (title.achievement()) {
            server.getPlayerList().broadcastSystemMessage(Component.empty()
                    .append(Component.literal("[칭호] ").withStyle(ChatFormatting.GOLD))
                    .append(Component.literal(player.getName().getString()).withStyle(ChatFormatting.WHITE))
                    .append(Component.literal("님이 ").withStyle(ChatFormatting.YELLOW))
                    .append(title.tag())
                    .append(Component.literal(" 칭호를 얻었습니다!").withStyle(ChatFormatting.YELLOW)), false);
        } else {
            player.sendSystemMessage(Component.empty()
                    .append(title.tag())
                    .append(Component.literal(" 칭호를 받았습니다.").withStyle(ChatFormatting.GREEN)));
        }

        // 업적은 축하 팡파르, 운영자가 준 칭호는 가볍게
        if (title.achievement()) {
            Sounds.achievement(player);
        } else {
            Sounds.select(player);
        }

        if (profile.title != title) {
            player.sendSystemMessage(Component.literal("상점의 이름 꾸미기에서 달 수 있습니다.")
                    .withStyle(ChatFormatting.GRAY));
        }

        return true;
    }

    /**
     * 이름 색을 준다(시즌패스). 이미 가졌으면 false. 기본색을 쓰고 있었으면 바로 칠해 준다.
     * 접속하지 않은 사람에게도 줄 수 있다.
     */
    public boolean grantColor(UUID uuid, NameColor color) {

        Profile profile = profile(uuid);

        if (profile.colors.contains(color) || !unlock(uuid, KIND_COLOR, color.id())) {
            return false;
        }

        profile.colors.add(color);

        if (profile.color == null) {
            profile.color = color;
            saveStyle(uuid, profile);
            broadcastName(uuid);
        }

        ServerMod.LOGGER.info("이름 색 지급: {} / {}", uuid, color.id());
        return true;
    }

    /** 이 칭호를 가진 사람들(접속 안 한 사람 포함). 한 사람만 갖는 칭호([잎 부자])를 넘길 때 쓴다. */
    public Set<UUID> owners(String titleId) {

        Set<UUID> owners = new LinkedHashSet<>();

        try (PreparedStatement statement = database.getConnection().prepareStatement(
                "SELECT uuid FROM name_unlocks WHERE kind = ? AND id = ?")) {

            statement.setString(1, KIND_TITLE);
            statement.setString(2, titleId);

            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    owners.add(UUID.fromString(result.getString("uuid")));
                }
            }

        } catch (SQLException | IllegalArgumentException e) {
            ServerMod.LOGGER.error("칭호 가진 사람 조회 실패: {}", titleId, e);
        }

        return owners;
    }

    /** 칭호를 뺏는다. 달고 있었으면 떼진다. 안 가졌으면 false. */
    public boolean revoke(UUID uuid, String titleId) {

        Profile profile = profile(uuid);

        if (!profile.titles.remove(titleId)) {
            return false;
        }

        try (PreparedStatement statement = database.getConnection().prepareStatement(
                "DELETE FROM name_unlocks WHERE uuid = ? AND kind = ? AND id = ?")) {

            statement.setString(1, uuid.toString());
            statement.setString(2, KIND_TITLE);
            statement.setString(3, titleId);
            statement.executeUpdate();

        } catch (SQLException e) {
            ServerMod.LOGGER.error("칭호 회수 실패: {} / {}", uuid, titleId, e);
        }

        if (profile.title != null && profile.title.id().equals(titleId)) {
            profile.title = null;
            saveStyle(uuid, profile);
            broadcastName(uuid);
        }

        return true;
    }

    // =========================
    // 이름 다시 알리기
    // =========================

    /**
     * 탭 목록 이름을 모두에게 다시 보낸다. 클라이언트는 이걸 받아 이름표도 새로 그린다.
     * 채팅은 다음 말부터 새 이름이 나간다(서버가 매번 이름을 새로 만든다).
     */
    private void broadcastName(UUID uuid) {

        if (server == null) {
            return;
        }

        ServerPlayer player = server.getPlayerList().getPlayer(uuid);

        if (player != null) {
            server.getPlayerList().broadcastAll(new ClientboundPlayerInfoUpdatePacket(
                    ClientboundPlayerInfoUpdatePacket.Action.UPDATE_DISPLAY_NAME, player));
        }
    }

    // =========================
    // DB
    // =========================

    private Profile profile(UUID uuid) {
        return profiles.computeIfAbsent(uuid, this::load);
    }

    private void createTables() {

        String styles = """
                CREATE TABLE IF NOT EXISTS name_styles (
                    uuid TEXT PRIMARY KEY,
                    -- 지금 쓰는 색 id. NULL 이면 기본(하양)
                    color TEXT,
                    -- 지금 단 칭호 id. NULL 이면 없음
                    title TEXT
                )
                """;

        String unlocks = """
                CREATE TABLE IF NOT EXISTS name_unlocks (
                    uuid TEXT NOT NULL,
                    -- 'color' 또는 'title'
                    kind TEXT NOT NULL,
                    id TEXT NOT NULL,
                    unlocked_at INTEGER NOT NULL,
                    PRIMARY KEY (uuid, kind, id)
                )
                """;

        try (PreparedStatement first = database.getConnection().prepareStatement(styles);
             PreparedStatement second = database.getConnection().prepareStatement(unlocks)) {

            first.executeUpdate();
            second.executeUpdate();

        } catch (SQLException e) {
            ServerMod.LOGGER.error("이름 꾸미기 표 생성에 실패했습니다.", e);
        }
    }

    /**
     * DB 에서 읽는다. 실패해도 빈 상태를 돌려준다 — 이름이 안 꾸며질 뿐 접속은 된다.
     *
     * <p>목록에서 빠진 색·칭호(코드에서 지운 것)는 조용히 건너뛴다.
     */
    private Profile load(UUID uuid) {

        Profile profile = new Profile();

        try (PreparedStatement statement = database.getConnection().prepareStatement(
                "SELECT kind, id FROM name_unlocks WHERE uuid = ?")) {

            statement.setString(1, uuid.toString());

            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {

                    String id = result.getString("id");

                    if (KIND_COLOR.equals(result.getString("kind"))) {
                        NameColor color = NameColor.byId(id);
                        if (color != null) {
                            profile.colors.add(color);
                        }
                    } else if (TitleCatalog.byId(id) != null) {
                        profile.titles.add(id);
                    }
                }
            }

        } catch (SQLException e) {
            ServerMod.LOGGER.error("이름 꾸미기 목록을 읽지 못했습니다: {}", uuid, e);
            return profile;
        }

        try (PreparedStatement statement = database.getConnection().prepareStatement(
                "SELECT color, title FROM name_styles WHERE uuid = ?")) {

            statement.setString(1, uuid.toString());

            try (ResultSet result = statement.executeQuery()) {
                if (result.next()) {

                    NameColor color = NameColor.byId(result.getString("color"));
                    String titleId = result.getString("title");

                    // 가진 것만 낀다 — 회수된 칭호가 남아 있으면 떼어진 것으로 본다
                    profile.color = profile.colors.contains(color) ? color : null;
                    profile.title = profile.titles.contains(titleId) ? TitleCatalog.byId(titleId) : null;
                }
            }

        } catch (SQLException e) {
            ServerMod.LOGGER.error("이름 꾸미기 설정을 읽지 못했습니다: {}", uuid, e);
        }

        return profile;
    }

    private boolean unlock(UUID uuid, String kind, String id) {

        try (PreparedStatement statement = database.getConnection().prepareStatement(
                "INSERT OR IGNORE INTO name_unlocks (uuid, kind, id, unlocked_at) VALUES (?, ?, ?, ?)")) {

            statement.setString(1, uuid.toString());
            statement.setString(2, kind);
            statement.setString(3, id);
            statement.setLong(4, System.currentTimeMillis());
            statement.executeUpdate();

            return true;

        } catch (SQLException e) {
            ServerMod.LOGGER.error("이름 꾸미기 기록 실패: {} / {} {}", uuid, kind, id, e);
            return false;
        }
    }

    private void saveStyle(UUID uuid, Profile profile) {

        String sql = """
                INSERT INTO name_styles (uuid, color, title) VALUES (?, ?, ?)
                ON CONFLICT(uuid) DO UPDATE SET color = excluded.color, title = excluded.title
                """;

        try (PreparedStatement statement = database.getConnection().prepareStatement(sql)) {

            statement.setString(1, uuid.toString());
            statement.setString(2, profile.color == null ? null : profile.color.id());
            statement.setString(3, profile.title == null ? null : profile.title.id());
            statement.executeUpdate();

        } catch (SQLException e) {
            ServerMod.LOGGER.error("이름 꾸미기 저장 실패: {}", uuid, e);
        }
    }
}
