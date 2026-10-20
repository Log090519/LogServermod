package kr.servermod.guide;

import kr.servermod.ServerMod;
import kr.servermod.database.Database;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 모드 전용 아이템을 처음 얻으면 안내 창을 한 번 띄운다({@link ItemGuide}, 10-20 사용자). 그 뒤로는 다시 안 띄운다.
 *
 * <p>얻는 길이 여럿이라(상점 · 퀘스트 · 시즌패스 · 제작 · 줍기 · 남에게 받기) 길마다 붙이지 않고, 접속한 사람의 가방
 * (머리 칸 · 보조 손 포함)을 1초마다 훑는다. 안내마다 본 적이 있는지는 DB {@code item_guides_seen} 에 — 보낸 순간 적는다.
 * 창은 클라이언트가 지금 열린 창(방금 산 상점 창 등)이 닫힌 뒤에 띄운다({@code ItemGuideScreen}).
 *
 * <p>우리 모드가 없는 클라이언트(가짜 플레이어 포함)는 받을 수 없으니 건너뛰고 적지도 않는다.
 */
public final class ItemGuides {

    private static final int SCAN_TICKS = 20;

    private final Database database;

    /** 접속한 사람이 본 안내 id. 처음 훑을 때 DB 에서 읽는다. */
    private final Map<UUID, Set<String>> seen = new HashMap<>();

    private MinecraftServer server;
    private int ticks;

    public ItemGuides(Database database) {
        this.database = database;
    }

    public void register() {
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> dropCache(handler.getPlayer().getUUID()));
    }

    public void onServerStarted(MinecraftServer server) {
        this.server = server;
        createTable();
    }

    private void createTable() {

        String sql = """
                CREATE TABLE IF NOT EXISTS item_guides_seen (
                    uuid TEXT NOT NULL,
                    guide TEXT NOT NULL,
                    seen_at INTEGER NOT NULL,
                    PRIMARY KEY (uuid, guide)
                )
                """;

        try (PreparedStatement statement = database.getConnection().prepareStatement(sql)) {
            statement.executeUpdate();
        } catch (SQLException e) {
            ServerMod.LOGGER.error("item_guides_seen 테이블을 만들지 못했습니다.", e);
        }
    }

    public void tick() {

        if (server == null || ++ticks < SCAN_TICKS) {
            return;
        }

        ticks = 0;

        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (ServerPlayNetworking.canSend(player, Payload.TYPE)) {
                for (Payload payload : newGuides(player)) {
                    ServerPlayNetworking.send(player, payload);
                }
            }
        }
    }

    /**
     * 가방에서 처음 보는 안내를 찾아 본 것으로 적고 돌려준다(가방 순서대로, 안내마다 한 번). 보내는 건 부르는 쪽 —
     * 시험은 이걸 직접 부른다.
     */
    public List<Payload> newGuides(ServerPlayer player) {

        Set<String> mine = seen(player.getUUID());
        List<Payload> found = new ArrayList<>();
        Inventory inventory = player.getInventory();

        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {

            ItemStack stack = inventory.getItem(slot);

            if (stack.isEmpty()) {
                continue;
            }

            for (ItemGuide guide : ItemGuide.of(stack.getItem())) {

                if (mine.contains(guide.id())) {
                    continue;
                }

                mine.add(guide.id());
                save(player.getUUID(), guide);
                found.add(new Payload(guide.id(), BuiltInRegistries.ITEM.getKey(stack.getItem())));
            }
        }

        return found;
    }

    public boolean hasSeen(UUID uuid, ItemGuide guide) {
        return seen(uuid).contains(guide.id());
    }

    /** 나갈 때 — 다음에 들어오면 DB 에서 다시 읽는다. */
    public void dropCache(UUID uuid) {
        seen.remove(uuid);
    }

    /** 시험용 — 본 기록을 지워 다시 뜨게. */
    public void forget(UUID uuid) {

        seen.remove(uuid);

        try (PreparedStatement statement = database.getConnection()
                .prepareStatement("DELETE FROM item_guides_seen WHERE uuid = ?")) {
            statement.setString(1, uuid.toString());
            statement.executeUpdate();
        } catch (SQLException e) {
            ServerMod.LOGGER.error("아이템 안내 기록을 지우지 못했습니다: {}", uuid, e);
        }
    }

    private Set<String> seen(UUID uuid) {
        return seen.computeIfAbsent(uuid, this::load);
    }

    private Set<String> load(UUID uuid) {

        Set<String> ids = new HashSet<>();

        try (PreparedStatement statement = database.getConnection()
                .prepareStatement("SELECT guide FROM item_guides_seen WHERE uuid = ?")) {
            statement.setString(1, uuid.toString());
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) {
                    ids.add(rows.getString(1));
                }
            }
        } catch (SQLException e) {
            ServerMod.LOGGER.error("아이템 안내 기록을 읽지 못했습니다: {}", uuid, e);
        }

        return ids;
    }

    private void save(UUID uuid, ItemGuide guide) {

        try (PreparedStatement statement = database.getConnection().prepareStatement(
                "INSERT OR IGNORE INTO item_guides_seen (uuid, guide, seen_at) VALUES (?, ?, ?)")) {
            statement.setString(1, uuid.toString());
            statement.setString(2, guide.id());
            statement.setLong(3, System.currentTimeMillis());
            statement.executeUpdate();
        } catch (SQLException e) {
            ServerMod.LOGGER.error("아이템 안내 기록을 쓰지 못했습니다: {} {}", uuid, guide.id(), e);
        }
    }

    /**
     * 서버 → 클라이언트: 이 안내를 띄워라. 글은 클라이언트가 {@link ItemGuide} 표에서 찾고, 아이콘은 실제로 얻은 아이템.
     */
    public record Payload(String guide, Identifier item) implements CustomPacketPayload {

        public static final Type<Payload> TYPE =
                new Type<>(Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "item_guide"));

        public static final StreamCodec<RegistryFriendlyByteBuf, Payload> CODEC = StreamCodec.of(
                (buf, payload) -> {
                    ByteBufCodecs.STRING_UTF8.encode(buf, payload.guide);
                    Identifier.STREAM_CODEC.encode(buf, payload.item);
                },
                buf -> new Payload(ByteBufCodecs.STRING_UTF8.decode(buf), Identifier.STREAM_CODEC.decode(buf)));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }
}
