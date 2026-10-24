package kr.servermod.pvp;

import kr.servermod.ServerMod;
import kr.servermod.cosmetic.WeaponSkin;
import kr.servermod.database.Database;
import kr.servermod.gui.Sounds;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.UUID;

/**
 * 대결장 상점의 무기 겉모습 · 트로피(10-24 사용자). 겉모습은 <b>해금형</b> — 한 번 사면 손에 든 내 무기에 창에서 몇 번이고
 * 입혔다 벗겼다 하고, 같은 장비 결투에선 고른 것이 지급 장비에 저절로 입혀진다. 입힌 무기를 남에게 줘도 겉모습이 따라간다
 * (아이템의 {@code item_model} 이라서). 검 겉모습은 검이면 다(나무 ~ 네더라이트), 활 겉모습은 활에만.
 *
 * <p>상점 칸 번호 = 겉모습 순서 × 2 + (활이면 1). DB {@code pvp_skins}(가진 것) · {@code pvp_skin_kit}(결투에 쓸 것).
 */
public final class PvpSkins {

    public static final int PRICE = 120;
    public static final int COUNT = WeaponSkin.values().length * 2;

    private final Database database;
    private final PvpManager pvp;

    PvpSkins(Database database, PvpManager pvp) {
        this.database = database;
        this.pvp = pvp;
    }

    public static WeaponSkin skin(int index) {
        return WeaponSkin.values()[index / 2];
    }

    public static boolean bow(int index) {
        return index % 2 == 1;
    }

    public static int index(WeaponSkin skin, boolean bow) {
        return skin.ordinal() * 2 + (bow ? 1 : 0);
    }

    /** DB 에 적는 이름 — {@code frost_sword} 처럼. */
    private static String key(int index) {
        return skin(index).id() + (bow(index) ? "_bow" : "_sword");
    }

    private static int indexOf(String key) {
        for (int i = 0; i < COUNT; i++) {
            if (key(i).equals(key)) {
                return i;
            }
        }
        return -1;
    }

    /** 이 겉모습을 입힐 수 있는 무기인지 — 검 겉모습은 검, 활 겉모습은 활. */
    public static boolean fits(ItemStack stack, boolean bow) {
        return !stack.isEmpty() && (bow ? stack.is(Items.BOW) : stack.is(ItemTags.SWORDS));
    }

    // =========================
    // 가진 것 · 결투에 쓸 것
    // =========================

    /** 가진 겉모습 — 칸 번호마다 한 비트. */
    public int ownedMask(UUID id) {
        int mask = 0;
        try (PreparedStatement statement = database.getConnection().prepareStatement(
                "SELECT skin FROM pvp_skins WHERE uuid = ?")) {
            statement.setString(1, id.toString());
            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    int index = indexOf(result.getString(1));
                    if (index >= 0) {
                        mask |= 1 << index;
                    }
                }
            }
        } catch (SQLException e) {
            ServerMod.LOGGER.error("무기 겉모습을 읽지 못했습니다: {}", id, e);
        }
        return mask;
    }

    public boolean owns(UUID id, int index) {
        return (ownedMask(id) & (1 << index)) != 0;
    }

    /** 결투에 쓸 겉모습의 칸 번호(검 · 활 따로). 안 골랐으면 -1. */
    public int kit(UUID id, boolean bow) {
        try (PreparedStatement statement = database.getConnection().prepareStatement(
                "SELECT " + (bow ? "bow" : "sword") + " FROM pvp_skin_kit WHERE uuid = ?")) {
            statement.setString(1, id.toString());
            try (ResultSet result = statement.executeQuery()) {
                if (result.next() && result.getString(1) != null) {
                    int index = indexOf(result.getString(1));
                    // 고른 뒤에 잃었으면(관리자가 지움 등) 안 쓴다
                    return index >= 0 && owns(id, index) ? index : -1;
                }
            }
        } catch (SQLException e) {
            ServerMod.LOGGER.error("결투 겉모습을 읽지 못했습니다: {}", id, e);
        }
        return -1;
    }

    // =========================
    // 사기 · 입히기 · 벗기기 · 결투에 쓰기
    // =========================

    public enum Result { OK, OWNED, NOT_OWNED, NOT_ENOUGH, WRONG_ITEM, NOTHING, UNKNOWN, FAILED }

    public Result buy(ServerPlayer player, int index) {
        if (index < 0 || index >= COUNT) {
            return Result.UNKNOWN;
        }
        UUID id = player.getUUID();
        if (owns(id, index)) {
            return Result.OWNED;
        }
        if (!pvp.spend(id, PRICE)) {
            return Result.NOT_ENOUGH;
        }
        try (PreparedStatement statement = database.getConnection().prepareStatement(
                "INSERT OR IGNORE INTO pvp_skins (uuid, skin) VALUES (?, ?)")) {
            statement.setString(1, id.toString());
            statement.setString(2, key(index));
            statement.executeUpdate();
        } catch (SQLException e) {
            ServerMod.LOGGER.error("무기 겉모습을 적지 못했습니다: {} {}", id, key(index), e);
            pvp.refund(id, PRICE);
            return Result.FAILED;
        }
        // 처음 산 겉모습은 결투에도 바로 쓴다(그 종류를 아직 안 골랐으면)
        if (kit(id, bow(index)) < 0) {
            setKit(id, bow(index), key(index));
        }
        Sounds.buy(player);
        return Result.OK;
    }

    /** 손에 든 무기에 입힌다 — 산 것만, 맞는 종류에만. */
    public Result apply(ServerPlayer player, int index) {
        if (index < 0 || index >= COUNT) {
            return Result.UNKNOWN;
        }
        if (!owns(player.getUUID(), index)) {
            return Result.NOT_OWNED;
        }
        ItemStack held = player.getItemInHand(InteractionHand.MAIN_HAND);
        if (!fits(held, bow(index))) {
            return Result.WRONG_ITEM;
        }
        held.set(DataComponents.ITEM_MODEL, skin(index).model(bow(index)));
        return Result.OK;
    }

    /** 손에 든 무기의 겉모습을 벗긴다(바닐라 모습으로). */
    public static Result strip(ServerPlayer player) {
        ItemStack held = player.getItemInHand(InteractionHand.MAIN_HAND);
        if (WeaponSkin.of(held) == null) {
            return Result.NOTHING;
        }
        // 기본값과 같은 값을 넣으면 덧붙인 값이 지워져 원래 아이템과 똑같아진다(쌓기 · 비교도 그대로)
        held.set(DataComponents.ITEM_MODEL, held.getItem().components().get(DataComponents.ITEM_MODEL));
        return Result.OK;
    }

    /** 결투에 쓸 겉모습 — 고른 것을 다시 누르면 안 쓴다(바닐라 모습). */
    public Result toggleKit(ServerPlayer player, int index) {
        if (index < 0 || index >= COUNT) {
            return Result.UNKNOWN;
        }
        UUID id = player.getUUID();
        if (!owns(id, index)) {
            return Result.NOT_OWNED;
        }
        boolean bow = bow(index);
        return setKit(id, bow, kit(id, bow) == index ? null : key(index)) ? Result.OK : Result.FAILED;
    }

    private boolean setKit(UUID id, boolean bow, String key) {
        String column = bow ? "bow" : "sword";
        try (PreparedStatement statement = database.getConnection().prepareStatement(
                "INSERT INTO pvp_skin_kit (uuid, " + column + ") VALUES (?, ?) ON CONFLICT (uuid) DO UPDATE SET "
                        + column + " = excluded." + column)) {
            statement.setString(1, id.toString());
            statement.setString(2, key);
            statement.executeUpdate();
            return true;
        } catch (SQLException e) {
            ServerMod.LOGGER.error("결투 겉모습을 적지 못했습니다: {}", id, e);
            return false;
        }
    }

    /** 같은 장비 결투의 지급 검 · 활에 고른 겉모습을 입힌다(시험도 부른다). */
    public ItemStack dressKit(UUID id, ItemStack stack, boolean bow) {
        int index = kit(id, bow);
        if (index >= 0) {
            stack.set(DataComponents.ITEM_MODEL, skin(index).model(bow));
        }
        return stack;
    }

    // =========================
    // 트로피
    // =========================

    public Result buyTrophy(ServerPlayer player, int tier) {
        TrophyBlock.Tier[] tiers = TrophyBlock.Tier.values();
        if (tier < 0 || tier >= tiers.length) {
            return Result.UNKNOWN;
        }
        if (!pvp.spend(player.getUUID(), tiers[tier].price())) {
            return Result.NOT_ENOUGH;
        }
        ItemStack trophy = new ItemStack(tiers[tier].item());
        if (!player.getInventory().add(trophy)) {
            player.drop(trophy, false);
        }
        Sounds.buy(player);
        return Result.OK;
    }

    // =========================
    // 표
    // =========================

    void createTables(Statement statement) throws SQLException {
        statement.execute("""
                CREATE TABLE IF NOT EXISTS pvp_skins (
                    uuid TEXT NOT NULL,
                    skin TEXT NOT NULL,
                    PRIMARY KEY (uuid, skin)
                )""");
        statement.execute("""
                CREATE TABLE IF NOT EXISTS pvp_skin_kit (
                    uuid TEXT PRIMARY KEY,
                    sword TEXT,
                    bow TEXT
                )""");
    }

    /** 시험용 — 이 사람의 겉모습 기록을 지운다. */
    public void resetForTest(UUID id) {
        for (String table : new String[]{"pvp_skins", "pvp_skin_kit"}) {
            try (PreparedStatement statement = database.getConnection().prepareStatement(
                    "DELETE FROM " + table + " WHERE uuid = ?")) {
                statement.setString(1, id.toString());
                statement.executeUpdate();
            } catch (SQLException e) {
                ServerMod.LOGGER.error("겉모습 기록을 지우지 못했습니다: {}", id, e);
            }
        }
    }
}
