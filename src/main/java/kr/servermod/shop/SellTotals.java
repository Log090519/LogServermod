package kr.servermod.shop;

import kr.servermod.ServerMod;
import kr.servermod.database.Database;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.UUID;

/**
 * 품목마다 지금까지 판 개수(DB {@code sell_totals}). {@link SellLedger} 는 오늘치 값 계산용이라 며칠 뒤 지워져서 따로 둔다.
 * 지금은 [양배추] 칭호(11-03)만 본다.
 */
public final class SellTotals {

    private final Database database;

    public SellTotals(Database database) {
        this.database = database;
    }

    /** 더하고 새 합계를 돌려준다. 못 적으면 -1. */
    public long add(UUID uuid, Item item, int amount) {

        String id = BuiltInRegistries.ITEM.getKey(item).toString();

        try (PreparedStatement statement = database.getConnection().prepareStatement("""
                INSERT INTO sell_totals (uuid, item, amount) VALUES (?, ?, ?)
                ON CONFLICT (uuid, item) DO UPDATE SET amount = amount + excluded.amount
                """)) {
            statement.setString(1, uuid.toString());
            statement.setString(2, id);
            statement.setInt(3, amount);
            statement.executeUpdate();
        } catch (SQLException e) {
            ServerMod.LOGGER.error("판매 누적을 적지 못했습니다: {} {} {}개", uuid, id, amount, e);
            return -1;
        }

        return total(uuid, item);
    }

    public long total(UUID uuid, Item item) {

        try (PreparedStatement statement = database.getConnection().prepareStatement(
                "SELECT amount FROM sell_totals WHERE uuid = ? AND item = ?")) {
            statement.setString(1, uuid.toString());
            statement.setString(2, BuiltInRegistries.ITEM.getKey(item).toString());
            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? result.getLong("amount") : 0;
            }
        } catch (SQLException e) {
            ServerMod.LOGGER.error("판매 누적을 읽지 못했습니다: {}", uuid, e);
            return -1;
        }
    }

    public void onServerStarted() {

        try (PreparedStatement statement = database.getConnection().prepareStatement("""
                CREATE TABLE IF NOT EXISTS sell_totals (
                    uuid TEXT NOT NULL,
                    item TEXT NOT NULL,
                    amount INTEGER NOT NULL DEFAULT 0,
                    PRIMARY KEY (uuid, item)
                )
                """)) {
            statement.executeUpdate();
        } catch (SQLException e) {
            ServerMod.LOGGER.error("판매 누적 표를 만들지 못했습니다.", e);
        }
    }
}
