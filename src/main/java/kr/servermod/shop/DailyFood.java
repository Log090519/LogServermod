package kr.servermod.shop;

import kr.servermod.ServerMod;
import kr.servermod.database.Database;
import net.minecraft.world.item.Item;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;

/**
 * 오늘의 음식 — 날마다 하나({@link ShopCatalog#dailyFood}), 한 사람 하루 {@link ShopCatalog#DAILY_FOOD_LIMIT} 개까지
 * (11-03 사용자). 산 개수는 DB {@code food_buys} 에 날짜(한국 시간)째 적는다 — 메모리에만 두면 서버를 다시 켤 때마다 한도가 새로 찬다.
 */
public final class DailyFood {

    private static final ZoneId KST = ZoneId.of("Asia/Seoul");

    /** 며칠치를 남길지. 오늘 것만 쓴다. */
    private static final int KEEP_DAYS = 3;

    private final Database database;

    public DailyFood(Database database) {
        this.database = database;
    }

    public static Item today() {
        return ShopCatalog.dailyFood(LocalDate.now(KST));
    }

    /** 오늘 더 살 수 있는 개수. 오늘의 음식이 아니면 0. */
    public int left(UUID uuid, Item item) {
        if (item != today()) {
            return 0;
        }
        return Math.max(0, ShopCatalog.DAILY_FOOD_LIMIT - bought(uuid, LocalDate.now(KST).toString()));
    }

    private int bought(UUID uuid, String day) {

        try (PreparedStatement statement = database.getConnection().prepareStatement(
                "SELECT amount FROM food_buys WHERE uuid = ? AND day = ?")) {
            statement.setString(1, uuid.toString());
            statement.setString(2, day);
            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? result.getInt("amount") : 0;
            }
        } catch (SQLException e) {
            // 못 읽으면 다 산 것으로 친다 — 한도가 뚫리는 쪽보다 하루 못 사는 쪽이 낫다
            ServerMod.LOGGER.error("오늘의 음식 기록을 읽지 못했습니다: {}", uuid, e);
            return ShopCatalog.DAILY_FOOD_LIMIT;
        }
    }

    public void record(UUID uuid, int amount) {

        try (PreparedStatement statement = database.getConnection().prepareStatement("""
                INSERT INTO food_buys (uuid, day, amount) VALUES (?, ?, ?)
                ON CONFLICT (uuid, day) DO UPDATE SET amount = amount + excluded.amount
                """)) {
            statement.setString(1, uuid.toString());
            statement.setString(2, LocalDate.now(KST).toString());
            statement.setInt(3, amount);
            statement.executeUpdate();
        } catch (SQLException e) {
            ServerMod.LOGGER.error("오늘의 음식 기록을 적지 못했습니다: {} {}개", uuid, amount, e);
        }
    }

    public void onServerStarted() {

        try (PreparedStatement statement = database.getConnection().prepareStatement("""
                CREATE TABLE IF NOT EXISTS food_buys (
                    uuid TEXT NOT NULL,
                    day TEXT NOT NULL,
                    amount INTEGER NOT NULL DEFAULT 0,
                    PRIMARY KEY (uuid, day)
                )
                """)) {
            statement.executeUpdate();
        } catch (SQLException e) {
            ServerMod.LOGGER.error("오늘의 음식 표를 만들지 못했습니다.", e);
            return;
        }

        try (PreparedStatement statement = database.getConnection().prepareStatement(
                "DELETE FROM food_buys WHERE day < ?")) {
            statement.setString(1, LocalDate.now(KST).minusDays(KEEP_DAYS).toString());
            statement.executeUpdate();
        } catch (SQLException e) {
            ServerMod.LOGGER.error("오늘의 음식 기록 정리에 실패했습니다.", e);
        }
    }
}
