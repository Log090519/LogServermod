package kr.servermod.ranking;

import kr.servermod.ServerMod;
import kr.servermod.database.Database;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.PlayerAdvancements;
import net.minecraft.server.level.ServerPlayer;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * 발전 과제 순위(10-08 시즌 랭킹) — 사람마다 깬 발전 과제 수. 바닐라와 농부의 기쁨 과제 중 화면에 보이는 것만 센다
 * (레시피 해금 같은 숨은 과제는 뺀다 — 수백 개라 순위가 그걸로 갈린다).
 *
 * <p>발전 과제는 접속한 사람 것만 읽을 수 있어서, 들어올 때와 1분마다 접속한 사람 수를 DB 에 적어 두고 순위판은
 * 그걸 읽는다. 나간 사람은 마지막으로 센 값으로 남는다. 나갈 때는 세지 않는다 — 서버를 끌 때는 DB 가 먼저 닫힌다.
 */
public final class AdvancementTally {

    private static final int UPDATE_TICKS = 1200;

    private final Database database;

    private MinecraftServer server;
    private int sinceUpdate;

    public AdvancementTally(Database database) {
        this.database = database;
    }

    public void register() {
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> update(handler.getPlayer()));
    }

    public void onServerStarted(MinecraftServer server) {
        this.server = server;
        createTable();
    }

    public void tick() {

        if (server == null || ++sinceUpdate < UPDATE_TICKS) {
            return;
        }

        sinceUpdate = 0;

        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            update(player);
        }
    }

    /** 이 사람이 깬 발전 과제 수(화면에 보이는 것만). */
    public int count(ServerPlayer player) {

        PlayerAdvancements progress = player.getAdvancements();
        int done = 0;

        for (AdvancementHolder holder : player.level().getServer().getAdvancements().getAllAdvancements()) {
            if (holder.value().display().isPresent() && progress.getOrStartProgress(holder).isDone()) {
                done++;
            }
        }

        return done;
    }

    public void update(ServerPlayer player) {
        record(player.getUUID(), player.getName().getString(), count(player));
    }

    /** 이 사람 수를 적는다(이름도 같이 — 순위판에 쓴다). */
    public void record(UUID uuid, String name, int count) {

        String sql = """
                INSERT INTO advancement_counts (uuid, name, count) VALUES (?, ?, ?)
                ON CONFLICT(uuid) DO UPDATE SET name = excluded.name, count = excluded.count
                """;

        try (PreparedStatement statement = database.getConnection().prepareStatement(sql)) {
            statement.setString(1, uuid.toString());
            statement.setString(2, name);
            statement.setInt(3, count);
            statement.executeUpdate();
        } catch (SQLException e) {
            ServerMod.LOGGER.error("발전 과제 수를 적지 못했습니다: {}", uuid, e);
        }
    }

    /** 많이 깬 순. 같으면 이름 순. */
    public List<RankingBoard.Row> top(int limit) {

        List<RankingBoard.Row> rows = new ArrayList<>();

        try (PreparedStatement statement = database.getConnection().prepareStatement(
                "SELECT uuid, name, count FROM advancement_counts WHERE count > 0 ORDER BY count DESC, name ASC LIMIT ?")) {

            statement.setInt(1, Math.max(0, limit));

            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    rows.add(new RankingBoard.Row(UUID.fromString(result.getString("uuid")),
                            result.getString("name"), result.getInt("count")));
                }
            }

        } catch (SQLException | IllegalArgumentException e) {
            ServerMod.LOGGER.error("발전 과제 순위를 읽지 못했습니다.", e);
        }

        return rows;
    }

    private void createTable() {

        String sql = """
                CREATE TABLE IF NOT EXISTS advancement_counts (
                    uuid TEXT PRIMARY KEY,
                    name TEXT,
                    count INTEGER NOT NULL DEFAULT 0
                )
                """;

        try (PreparedStatement statement = database.getConnection().prepareStatement(sql)) {
            statement.executeUpdate();
        } catch (SQLException e) {
            ServerMod.LOGGER.error("발전 과제 수 표 생성에 실패했습니다.", e);
        }
    }
}
