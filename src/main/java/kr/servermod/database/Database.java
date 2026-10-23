package kr.servermod.database;

import kr.servermod.StartupLog;
import kr.servermod.ServerMod;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

/**
 * SQLite 연결 관리.
 *
 * 레거시 Paper 판과 달리 {@link #getConnection()} 이 null 을 반환하지 않고 예외를 던진다.
 * 레거시에서는 재연결까지 실패하면 null 이 그대로 호출부로 나가서 NPE 가 날 여지가 있었는데,
 * 호출부가 이미 SQLException 을 잡고 있으므로 예외로 바꾸면 그 구멍이 근본적으로 사라진다.
 */
public class Database {

    private final Path databaseFile;
    private Connection connection;

    public Database() {
        Path dataDir = FabricLoader.getInstance()
                .getGameDir()
                .resolve(ServerMod.MOD_ID);

        this.databaseFile = dataDir.resolve("data.db");
    }

    /** 최초 연결. 실패하면 false 를 반환하며, 호출부가 모드를 어떻게 처리할지 결정한다. */
    public boolean connect() {

        if (!openConnection()) {
            ServerMod.LOGGER.error("SQLite 데이터베이스 연결에 실패했습니다.");
            return false;
        }

        StartupLog.add("데이터베이스", String.valueOf(databaseFile));
        return true;
    }

    // 최초 연결과 재연결에서 공통으로 사용
    private boolean openConnection() {
        try {
            Files.createDirectories(databaseFile.getParent());

            connection = DriverManager.getConnection(
                    "jdbc:sqlite:" + databaseFile.toAbsolutePath()
            );

            try (Statement statement = connection.createStatement()) {
                // 다른 프로세스가 짧게 락을 잡고 있을 때 바로 실패하지 않고 대기
                statement.execute("PRAGMA busy_timeout = 5000");
            }

            createTables();

            return true;

        } catch (SQLException | IOException e) {
            ServerMod.LOGGER.error("SQLite 데이터베이스 연결 중 오류가 발생했습니다.", e);
            connection = null;
            return false;
        }
    }

    private void createTables() throws SQLException {
        String sql = """
                CREATE TABLE IF NOT EXISTS players (
                    uuid TEXT PRIMARY KEY,
                    name TEXT,
                    coins INTEGER NOT NULL DEFAULT 0
                )
                """;

        try (Statement statement = connection.createStatement()) {
            statement.executeUpdate(sql);
        }

        migrateAddNameColumn();
    }

    /**
     * 레거시 스키마(uuid, coins)로 이미 만들어진 DB 에 name 컬럼을 덧붙인다.
     *
     * 이름을 DB 에 들고 있는 이유: 26.2 에는 서버에서 공개적으로 꺼낼 수 있는
     * 프로필 캐시가 없어서 UUID 만으로는 이름을 되살릴 방법이 마땅치 않다.
     * 접속할 때마다 갱신해두면 캐시 상태와 무관하게 장부를 만들 수 있다.
     */
    private void migrateAddNameColumn() throws SQLException {

        boolean hasName = false;

        try (Statement statement = connection.createStatement();
             ResultSet columns = statement.executeQuery("PRAGMA table_info(players)")) {

            while (columns.next()) {
                if ("name".equalsIgnoreCase(columns.getString("name"))) {
                    hasName = true;
                    break;
                }
            }
        }

        if (hasName) {
            return;
        }

        try (Statement statement = connection.createStatement()) {
            statement.executeUpdate("ALTER TABLE players ADD COLUMN name TEXT");
        }

        ServerMod.LOGGER.info("players 테이블에 name 컬럼을 추가했습니다 (레거시 스키마 마이그레이션).");
    }

    /**
     * 연결이 끊어져 있으면 재연결을 시도한 뒤 반환한다.
     *
     * @throws SQLException 재연결까지 실패한 경우 (null 을 반환하지 않는다)
     */
    public Connection getConnection() throws SQLException {

        if (connection != null && !connection.isClosed()) {
            return connection;
        }

        ServerMod.LOGGER.warn("SQLite 연결이 끊어져 재연결을 시도합니다.");

        if (openConnection()) {
            ServerMod.LOGGER.info("SQLite 데이터베이스 재연결에 성공했습니다.");
            return connection;
        }

        throw new SQLException("SQLite 데이터베이스 재연결에 실패했습니다.");
    }

    public void disconnect() {
        if (connection == null) {
            return;
        }

        try {
            connection.close();
            ServerMod.LOGGER.info("SQLite 데이터베이스 연결을 종료했습니다.");
        } catch (SQLException e) {
            ServerMod.LOGGER.error("SQLite 연결 종료 중 오류가 발생했습니다.", e);
        } finally {
            connection = null;
        }
    }
}
