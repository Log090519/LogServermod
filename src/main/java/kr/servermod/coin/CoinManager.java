package kr.servermod.coin;

import kr.servermod.ServerMod;
import kr.servermod.database.Database;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

public class CoinManager {

    private final Database database;

    /** 잎이 바뀐 뒤 부른다 — 접속 중이면 클라이언트에 새 잎을 보낸다({@link CoinsPayload}). */
    private Consumer<UUID> onChange = uuid -> {
    };

    public CoinManager(Database database) {
        this.database = database;
    }

    public void onChange(Consumer<UUID> listener) {
        this.onChange = listener;
    }

    private boolean changed(UUID uuid, boolean success) {
        if (success) {
            onChange.accept(uuid);
        }
        return success;
    }

    /** 플레이어의 코인 조회. 조회 실패 시 0 을 반환한다. */
    public long getCoins(UUID uuid) {
        String sql = "SELECT coins FROM players WHERE uuid = ?";

        try (PreparedStatement statement = database.getConnection().prepareStatement(sql)) {
            statement.setString(1, uuid.toString());

            try (ResultSet result = statement.executeQuery()) {
                if (result.next()) {
                    return result.getLong("coins");
                }
            }
        } catch (SQLException e) {
            ServerMod.LOGGER.error("코인 조회 실패: {}", uuid, e);
        }

        return 0;
    }

    /** 코인 장부 한 줄. name 은 아직 한 번도 접속 안 한 플레이어면 null 일 수 있다. */
    public record CoinEntry(UUID uuid, String name, long coins) {
    }

    /**
     * 플레이어 데이터가 없으면 생성하고, 이름은 매번 갱신한다.
     * (닉네임을 바꿔도 장부에 최신 이름이 남도록)
     */
    public void createPlayer(UUID uuid, String name) {
        String insert = "INSERT OR IGNORE INTO players (uuid, name, coins) VALUES (?, ?, 0)";
        String updateName = "UPDATE players SET name = ? WHERE uuid = ?";

        try (PreparedStatement statement = database.getConnection().prepareStatement(insert)) {
            statement.setString(1, uuid.toString());
            statement.setString(2, name);
            statement.executeUpdate();
        } catch (SQLException e) {
            ServerMod.LOGGER.error("플레이어 데이터 생성 실패: {}", uuid, e);
            return;
        }

        if (name == null) {
            return;
        }

        try (PreparedStatement statement = database.getConnection().prepareStatement(updateName)) {
            statement.setString(1, name);
            statement.setString(2, uuid.toString());
            statement.executeUpdate();
        } catch (SQLException e) {
            ServerMod.LOGGER.error("플레이어 이름 갱신 실패: {}", uuid, e);
        }
    }

    /**
     * UUID 로 이름을 찾는다. 26.2 에는 서버에서 꺼낼 수 있는 프로필 캐시가 없어서
     * 접속할 때 저장해둔 players.name 을 쓴다. 없으면 null.
     */
    public String getName(UUID uuid) {

        String sql = "SELECT name FROM players WHERE uuid = ?";

        try (PreparedStatement statement = database.getConnection().prepareStatement(sql)) {
            statement.setString(1, uuid.toString());

            try (ResultSet result = statement.executeQuery()) {
                if (result.next()) {
                    return result.getString("name");
                }
            }
        } catch (SQLException e) {
            ServerMod.LOGGER.error("이름 조회 실패: {}", uuid, e);
        }

        return null;
    }

    /** DB 에 기록된 모든 플레이어를 코인 내림차순으로 반환 */
    public List<CoinEntry> getAllCoins() {
        return query("SELECT uuid, name, coins FROM players ORDER BY coins DESC, name ASC");
    }

    /** 잎 순위판 — 잔액이 있고 이름을 아는 사람 중 위에서 {@code limit} 명. */
    public List<CoinEntry> getTopCoins(int limit) {
        return query("SELECT uuid, name, coins FROM players WHERE coins > 0 AND name IS NOT NULL "
                + "ORDER BY coins DESC, name ASC LIMIT " + Math.max(0, limit));
    }

    private List<CoinEntry> query(String sql) {

        List<CoinEntry> entries = new ArrayList<>();

        try (PreparedStatement statement = database.getConnection().prepareStatement(sql);
             ResultSet result = statement.executeQuery()) {

            while (result.next()) {
                entries.add(new CoinEntry(
                        UUID.fromString(result.getString("uuid")),
                        result.getString("name"),
                        result.getLong("coins")
                ));
            }

        } catch (SQLException | IllegalArgumentException e) {
            ServerMod.LOGGER.error("전체 코인 목록 조회 실패", e);
        }

        return entries;
    }

    /** 코인 추가. 성공 여부를 반환한다. */
    public boolean addCoins(UUID uuid, long amount) {
        // 음수는 받지 않는다(1.6.0 점검) — 빼기는 removeCoins 로만(잔액 검사가 거기에만 있다)
        if (amount < 0) {
            ServerMod.LOGGER.warn("음수 잎 더하기를 막았습니다: {} ({})", uuid, amount);
            return false;
        }
        String sql = "UPDATE players SET coins = coins + ? WHERE uuid = ?";

        try (PreparedStatement statement = database.getConnection().prepareStatement(sql)) {
            statement.setLong(1, amount);
            statement.setString(2, uuid.toString());
            return changed(uuid, statement.executeUpdate() > 0);
        } catch (SQLException e) {
            ServerMod.LOGGER.error("코인 추가 실패: {} (+{})", uuid, amount, e);
            return false;
        }
    }

    /** 잔액이 부족하면 차감하지 않고 false 를 반환한다 (조건부 UPDATE 로 원자성 확보). */
    public boolean removeCoins(UUID uuid, long amount) {
        // 음수를 빼면 잎이 생긴다(coins - (-x)) — 부르는 곳은 다 0 이상을 보지만, 설정 오타 · 새 기능 실수가 바로 돈 복사가 되지 않게(1.6.0 점검)
        if (amount < 0) {
            ServerMod.LOGGER.warn("음수 잎 빼기를 막았습니다: {} ({})", uuid, amount);
            return false;
        }
        String sql = """
                UPDATE players
                SET coins = coins - ?
                WHERE uuid = ? AND coins >= ?
                """;

        try (PreparedStatement statement = database.getConnection().prepareStatement(sql)) {
            statement.setLong(1, amount);
            statement.setString(2, uuid.toString());
            statement.setLong(3, amount);

            return changed(uuid, statement.executeUpdate() > 0);

        } catch (SQLException e) {
            ServerMod.LOGGER.error("코인 차감 실패: {} (-{})", uuid, amount, e);
            return false;
        }
    }

    /** 코인 직접 설정 */
    public boolean setCoins(UUID uuid, long amount) {
        String sql = "UPDATE players SET coins = ? WHERE uuid = ?";

        try (PreparedStatement statement = database.getConnection().prepareStatement(sql)) {
            statement.setLong(1, amount);
            statement.setString(2, uuid.toString());
            return changed(uuid, statement.executeUpdate() > 0);
        } catch (SQLException e) {
            ServerMod.LOGGER.error("코인 설정 실패: {} (={})", uuid, amount, e);
            return false;
        }
    }
}
