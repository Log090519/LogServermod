package kr.servermod.pass;

import kr.servermod.cosmetic.CosmeticSlots;
import kr.servermod.ServerMod;
import kr.servermod.database.Database;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 시즌패스(겨울) 꾸미기 — 발도장 · 오라 · 입장 연출 · 등 날개 · 손에 드는 것 · 머리 장식 · 옷(윗옷 · 바지 · 신발, 1.7.0). 유료 줄에서만 얻는다(상점에 없는 것만,
 * 10-04 사용자: "재활용하면 값어치가 떨어진다").
 *
 * <p>상점 발자국 부적과 달리 아이템이 없다. 사람에게 붙어서 잃어버리거나 남에게 넘어갈 일이 없고,
 * 패스 창의 "겨울 꾸미기"에서 종류마다 하나씩 켠다. 가진 것과 켠 것은 DB 에 남는다.
 *
 * <p>발도장만 예외 — 10-10 부터 발자국 부적의 "시즌패스" 줄에서 고른다(사용자: "발자국 부적에 합류").
 * 여기서는 받은 기록만 지키고, 찍는 건 부적({@code FootstepManager})이 한다.
 *
 * <p>손에 드는 것·머리 장식은 진짜 아이템이라 "켜기" 대신 "꺼내기"다. 받은 사람에게 귀속되고({@link WinterItem}),
 * 남의 가방에 들어간 것은 {@link #checkItems} 가 지운다.
 */
public class WinterCosmetics {

    public enum Kind {
        FOOTSTEP("footstep", "발도장", WinterFootstep.values()),
        AURA("aura", "오라", WinterAura.values()),
        ENTRANCE("entrance", "입장 연출", WinterEntrance.values()),
        WINGS("wings", "겉날개 스킨", WinterWings.values()),
        HELD("held", "손에 드는 것", WinterHeld.values()),
        HEAD("head", "머리 장식", WinterHead.values()),
        // 1.7.0 겨울 옷 — 31~40단계(11-24). 뒤에 붙였다: 창 신호가 종류 순서(ordinal)로 줄을 보낸다
        TOP("top", "윗옷", WinterCloth.of(net.minecraft.world.entity.EquipmentSlot.CHEST)),
        BOTTOM("bottom", "바지", WinterCloth.of(net.minecraft.world.entity.EquipmentSlot.LEGS)),
        SHOES("shoes", "신발", WinterCloth.of(net.minecraft.world.entity.EquipmentSlot.FEET));

        final String key;
        final String displayName;
        final List<WinterCosmetic> all;

        Kind(String key, String displayName, WinterCosmetic[] all) {
            this.key = key;
            this.displayName = displayName;
            this.all = Arrays.asList(all);
        }

        public String displayName() {
            return displayName;
        }

        public List<WinterCosmetic> all() {
            return all;
        }

        /** 켜는 게 아니라 아이템으로 꺼내는 종류(손에 드는 것 · 머리 장식 · 옷). */
        public boolean isItem() {
            return all.getFirst() instanceof WinterItem;
        }

        public WinterCosmetic byId(String id) {
            for (WinterCosmetic cosmetic : all) {
                if (cosmetic.id().equals(id)) {
                    return cosmetic;
                }
            }
            return null;
        }
    }

    /** 오라는 2틱마다 — 도는 것들이 끊겨 보이지 않을 만큼. */
    private static final int AURA_TICKS = 2;

    /** 남의 꾸미기 아이템 확인은 1초마다. */
    private static final int ITEM_CHECK_TICKS = 20;

    private static final class Profile {
        final Map<Kind, Set<String>> owned = new EnumMap<>(Kind.class);
        final Map<Kind, String> chosen = new EnumMap<>(Kind.class);
    }

    /** 접속 문구를 가로채는 믹스인이 꺼내 쓴다. */
    private static WinterCosmetics instance;

    private final Database database;
    private final Map<UUID, Profile> profiles = new HashMap<>();

    /** 여러 틱에 걸쳐 그리는 입장 연출. */
    private static final class Running {
        final WinterEntrance entrance;
        final ServerLevel level;
        final Vec3 feet;
        int age;

        Running(WinterEntrance entrance, ServerLevel level, Vec3 feet) {
            this.entrance = entrance;
            this.level = level;
            this.feet = feet;
        }
    }

    private final List<Running> running = new ArrayList<>();

    private MinecraftServer server;
    private int ticks;

    public WinterCosmetics(Database database) {
        this.database = database;
        instance = this;
    }

    /**
     * 입장 연출을 켠 사람이면 바닐라 "님이 게임에 참여했습니다"를 건너뛴다 — 대신 접속 직후
     * 전용 문구가 나간다({@link #register}).
     */
    public static boolean replacesJoinMessage(ServerPlayer player) {
        return instance != null && instance.chosen(player, Kind.ENTRANCE) != null;
    }

    /** 이 발도장을 받았는지 — 발자국 부적이 시즌패스 줄을 보여 주고 찍을 때 묻는다. */
    public static boolean ownsFootstep(ServerPlayer player, WinterFootstep step) {
        return instance != null && instance.owns(player, Kind.FOOTSTEP, step);
    }

    public void register() {

        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {

            ServerPlayer player = handler.getPlayer();

            // 날개는 클라이언트가 그린다 — 들어온 사람에게 모두의 날개를, 모두에게 들어온 사람의 날개를
            for (ServerPlayer other : server.getPlayerList().getPlayers()) {
                if (other != player) {
                    send(player, other.getUUID(), chosen(other, Kind.WINGS));
                }
            }
            broadcastWings(player);

            if (chosen(player, Kind.ENTRANCE) instanceof WinterEntrance entrance) {
                server.getPlayerList().broadcastSystemMessage(entrance.message(player.getDisplayName()), false);
                play(entrance, player.level(), player.position());
            }
        });

        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            // 나간 사람 날개를 지우라고 알린다 — 다시 들어오면 새로 받는다
            for (ServerPlayer other : server.getPlayerList().getPlayers()) {
                if (other != handler.getPlayer()) {
                    send(other, handler.getPlayer().getUUID(), null);
                }
            }
            profiles.remove(handler.getPlayer().getUUID());
        });
    }

    public void onServerStarted(MinecraftServer server) {
        this.server = server;
        createTables();
    }

    /** 입장 연출을 그 자리에서 튼다. 여러 틱짜리는 다음 틱부터 이어 그린다. */
    public void play(WinterEntrance entrance, ServerLevel level, Vec3 feet) {

        entrance.frame(level, feet, 0);

        if (entrance.frames() > 1) {
            running.add(new Running(entrance, level, feet));
        }
    }

    /** 설정 창에서 골랐을 때 보여 주기 — 입장 연출은 틱을 나눠 그려야 해서 여기를 거친다. */
    public void preview(ServerPlayer player, WinterCosmetic cosmetic) {

        if (cosmetic instanceof WinterEntrance entrance) {
            play(entrance, player.level(), player.position());
        } else {
            cosmetic.preview(player.level(), player.position());
        }
    }

    public void tick() {

        if (server == null) {
            return;
        }

        ticks++;

        for (Iterator<Running> it = running.iterator(); it.hasNext(); ) {
            Running run = it.next();
            run.entrance.frame(run.level, run.feet, ++run.age);
            if (run.age >= run.entrance.frames() - 1) {
                it.remove();
            }
        }

        if (ticks % ITEM_CHECK_TICKS == 0) {
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                checkItems(player);
            }
        }

        if (ticks % AURA_TICKS != 0) {
            return;
        }

        for (ServerPlayer player : server.getPlayerList().getPlayers()) {

            if (player.isInvisible() || player.isSpectator()) {
                continue;
            }

            Profile profile = profiles.get(player.getUUID());

            if (profile == null) {
                continue;
            }

            if (Kind.AURA.byId(profile.chosen.get(Kind.AURA)) instanceof WinterAura aura) {
                aura.tick(player.level(), player.position(), ticks / AURA_TICKS);
            }
        }
    }

    // =========================
    // 날개 알리기
    // =========================

    /** 이 사람의 지금 날개를 접속한 모두에게(본인 포함 — 3인칭에서 자기 날개도 보인다). */
    private void broadcastWings(ServerPlayer player) {

        if (server == null) {
            return;
        }

        WinterCosmetic wings = chosen(player, Kind.WINGS);

        for (ServerPlayer other : server.getPlayerList().getPlayers()) {
            send(other, player.getUUID(), wings);
        }
    }

    private static void send(ServerPlayer to, UUID who, WinterCosmetic wings) {
        if (ServerPlayNetworking.canSend(to, WingsPayload.TYPE)) {
            ServerPlayNetworking.send(to, new WingsPayload(who, wings == null ? "" : wings.id()));
        }
    }

    // =========================
    // 가진 것 · 켠 것
    // =========================

    public boolean owns(ServerPlayer player, Kind kind, WinterCosmetic cosmetic) {
        return profile(player.getUUID()).owned.getOrDefault(kind, Set.of()).contains(cosmetic.id());
    }

    /** 켠 것. 없으면 null. */
    public WinterCosmetic chosen(ServerPlayer player, Kind kind) {
        return kind.byId(profile(player.getUUID()).chosen.get(kind));
    }

    /** null 이면 끈다. 안 가진 것이면 false. */
    public boolean choose(ServerPlayer player, Kind kind, WinterCosmetic cosmetic) {

        Profile profile = profile(player.getUUID());

        if (cosmetic != null && !owns(player, kind, cosmetic)) {
            return false;
        }

        if (cosmetic == null) {
            profile.chosen.remove(kind);
        } else {
            profile.chosen.put(kind, cosmetic.id());
        }

        saveChoice(player.getUUID(), kind, cosmetic == null ? null : cosmetic.id());

        if (kind == Kind.WINGS) {
            broadcastWings(player);
        }

        return true;
    }

    /**
     * 시즌패스 보상으로 준다. 이미 가졌으면 false. 그 종류에 켠 게 없으면 바로 켜 준다 —
     * 받자마자 보이는 게 낫다. 발도장은 켜지 않는다 — 부적에서 고른다(10-10).
     */
    public boolean unlock(ServerPlayer player, Kind kind, String id) {

        UUID uuid = player.getUUID();
        Profile profile = profile(uuid);
        Set<String> owned = profile.owned.computeIfAbsent(kind, k -> new HashSet<>());

        if (owned.contains(id) || !insertOwned(uuid, kind, id)) {
            return false;
        }

        owned.add(id);

        // 손에 드는 것·머리 장식은 켜는 게 아니라 아이템을 바로 쥐여 준다
        if (kind.byId(id) instanceof WinterItem item) {
            giveItem(player, item);
            player.sendSystemMessage(Component.literal("[겨울 꾸미기] ").withStyle(ChatFormatting.AQUA)
                    .append(Component.literal(item.displayName() + kr.servermod.Josa.eulReul(item.displayName()) + " 받았습니다. ").withStyle(ChatFormatting.WHITE))
                    .append(Component.literal("잃어버려도 시즌패스 창의 \"겨울 꾸미기\"에서 다시 꺼낼 수 있습니다.")
                            .withStyle(ChatFormatting.GRAY)));
            return true;
        }

        if (kind == Kind.FOOTSTEP) {
            player.sendSystemMessage(Component.literal("[겨울 꾸미기] ").withStyle(ChatFormatting.AQUA)
                    .append(Component.literal("발도장 " + kind.byId(id).displayName() + kr.servermod.Josa.eulReul(kind.byId(id).displayName()) + " 받았습니다. ")
                            .withStyle(ChatFormatting.WHITE))
                    .append(Component.literal("인벤토리의 발자국 단추로 여는 창의 \"시즌패스\" 줄에서 고를 수 있습니다.")
                            .withStyle(ChatFormatting.GRAY)));
            return true;
        }

        if (!profile.chosen.containsKey(kind)) {
            profile.chosen.put(kind, id);
            saveChoice(uuid, kind, id);

            if (kind == Kind.WINGS) {
                broadcastWings(player);
            }
        }

        player.sendSystemMessage(Component.literal("[겨울 꾸미기] ").withStyle(ChatFormatting.AQUA)
                .append(Component.literal(kind.displayName + " " + kind.byId(id).displayName() + kr.servermod.Josa.eulReul(kind.byId(id).displayName()) + " 받았습니다. ")
                        .withStyle(ChatFormatting.WHITE))
                .append(Component.literal("시즌패스 창의 \"겨울 꾸미기\"에서 바꿀 수 있습니다.")
                        .withStyle(ChatFormatting.GRAY)));

        return true;
    }

    // =========================
    // 손에 드는 것 · 머리 장식 — 꺼내기 · 귀속
    // =========================

    public enum TakeOut { SUCCESS, NOT_OWNED, ALREADY_HAVE, FULL }

    /** 겨울 꾸미기 창에서 다시 꺼내기. 가방(머리 칸 포함)에 이미 있으면 또 주지 않는다(창고에 쌓아 둘 이유가 없다). */
    public TakeOut takeOut(ServerPlayer player, WinterItem item) {

        if (!owns(player, item.kind(), item)) {
            return TakeOut.NOT_OWNED;
        }

        if (countItem(player, item) > 0) {
            return TakeOut.ALREADY_HAVE;
        }

        ItemStack stack = item.stackFor(player);

        if (!player.getInventory().add(stack)) {
            return TakeOut.FULL;
        }

        return TakeOut.SUCCESS;
    }

    /** 가방(머리 칸·왼손 포함)과 장식품 칸에 가진 내 것 개수 — 장식품 칸에 둔 걸 못 보면 "다시 꺼내기"로 하나 더 생긴다. */
    public static int countItem(ServerPlayer player, WinterItem item) {

        int count = 0;
        Inventory inventory = player.getInventory();

        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            ItemStack stack = inventory.getItem(slot);
            if (stack.is(item.item()) && player.getUUID().equals(WinterItem.owner(stack))) {
                count += stack.getCount();
            }
        }

        count += CosmeticSlots.count(player, stack -> stack.is(item.item()) && player.getUUID().equals(WinterItem.owner(stack)));
        return count;
    }

    /** 받을 때 — 가방이 차 있으면 발밑에 떨군다(주워도 주인 것이고, 잃어버려도 다시 꺼내면 된다). */
    private static void giveItem(ServerPlayer player, WinterItem item) {

        ItemStack stack = item.stackFor(player);

        if (!player.getInventory().add(stack) && !stack.isEmpty()) {
            player.drop(stack, false);
        }
    }

    /**
     * 남에게 귀속된 꾸미기 아이템을 가방에서 지운다(머리에 쓴 것도). 지운 개수.
     *
     * <p>떨군 것을 줍거나 상자에서 꺼내거나 죽은 자리에서 주워도 결국 가방에 들어오니 여기 한 곳만 지키면 된다.
     * 주인은 언제든 다시 꺼낼 수 있어서 지워도 잃는 사람이 없다. 귀속 표시가 없는 것(관리자가 만든 것)은 둔다.
     */
    public int checkItems(ServerPlayer player) {

        int removed = 0;
        Inventory inventory = player.getInventory();

        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {

            ItemStack stack = inventory.getItem(slot);

            if (stack.isEmpty() || WinterItem.of(stack) == null) {
                continue;
            }

            UUID owner = WinterItem.owner(stack);

            if (owner != null && !owner.equals(player.getUUID())) {
                removed += stack.getCount();
                inventory.setItem(slot, ItemStack.EMPTY);
            }
        }

        // 장식품 칸 — 남의 것은 애초에 못 넣지만(CosmeticSlots.accepts) 명령어 등으로 들어온 것까지
        removed += CosmeticSlots.removeIf(player, stack -> {
            UUID owner = WinterItem.of(stack) == null ? null : WinterItem.owner(stack);
            return owner != null && !owner.equals(player.getUUID());
        });

        if (removed > 0) {
            player.sendSystemMessage(Component.literal("다른 사람의 시즌패스 물건이라 사라졌습니다. ")
                    .withStyle(ChatFormatting.GRAY)
                    .append(Component.literal("주인은 겨울 꾸미기에서 다시 꺼낼 수 있습니다.")
                            .withStyle(ChatFormatting.DARK_GRAY)));
        }

        return removed;
    }

    // =========================
    // DB
    // =========================

    private Profile profile(UUID uuid) {
        return profiles.computeIfAbsent(uuid, this::load);
    }

    private void createTables() {

        String owned = """
                CREATE TABLE IF NOT EXISTS pass_cosmetics (
                    uuid TEXT NOT NULL,
                    -- 'footstep' / 'aura' / 'entrance' / 'wings' / 'held' / 'head'
                    kind TEXT NOT NULL,
                    id TEXT NOT NULL,
                    unlocked_at INTEGER NOT NULL,
                    PRIMARY KEY (uuid, kind, id)
                )
                """;

        String chosen = """
                CREATE TABLE IF NOT EXISTS pass_cosmetic_choice (
                    uuid TEXT NOT NULL,
                    kind TEXT NOT NULL,
                    id TEXT NOT NULL,
                    PRIMARY KEY (uuid, kind)
                )
                """;

        try (PreparedStatement first = database.getConnection().prepareStatement(owned);
             PreparedStatement second = database.getConnection().prepareStatement(chosen)) {

            first.executeUpdate();
            second.executeUpdate();

        } catch (SQLException e) {
            ServerMod.LOGGER.error("겨울 꾸미기 표 생성에 실패했습니다.", e);
        }

        // 발자국을 두 번 바꿨다 — 0.26.2 오로라 빛 → 모닥불 불씨, 0.27.0 퐁퐁 발자국 넷 → 발도장 넷(같은 단계끼리).
        // 이미 받은 사람은 그 단계가 "받음"으로 남아 새 것을 못 받으니, 가진 것과 켠 것을 그대로 옮겨 준다.
        String[][] renames = {
                {"aurora", "ember"},
                {"stardust", "snow_boot"}, {"ice", "fox_paw"}, {"ember", "penguin"}, {"christmas", "reindeer"}};

        for (String[] rename : renames) {
            for (String table : new String[]{"pass_cosmetics", "pass_cosmetic_choice"}) {
                try (PreparedStatement statement = database.getConnection().prepareStatement(
                        "UPDATE OR IGNORE " + table + " SET id = ? WHERE kind = 'footstep' AND id = ?")) {
                    statement.setString(1, rename[1]);
                    statement.setString(2, rename[0]);
                    statement.executeUpdate();
                } catch (SQLException e) {
                    ServerMod.LOGGER.error("겨울 꾸미기 이름 옮기기 실패: {} {}", table, rename[0], e);
                }
            }
        }
    }

    private Profile load(UUID uuid) {

        Profile profile = new Profile();

        try (PreparedStatement statement = database.getConnection().prepareStatement(
                "SELECT kind, id FROM pass_cosmetics WHERE uuid = ?")) {

            statement.setString(1, uuid.toString());

            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    Kind kind = kind(result.getString("kind"));
                    if (kind != null) {
                        profile.owned.computeIfAbsent(kind, k -> new HashSet<>()).add(result.getString("id"));
                    }
                }
            }

            try (PreparedStatement choice = database.getConnection().prepareStatement(
                    "SELECT kind, id FROM pass_cosmetic_choice WHERE uuid = ?")) {

                choice.setString(1, uuid.toString());

                try (ResultSet result = choice.executeQuery()) {
                    while (result.next()) {
                        Kind kind = kind(result.getString("kind"));
                        if (kind != null) {
                            profile.chosen.put(kind, result.getString("id"));
                        }
                    }
                }
            }

        } catch (SQLException e) {
            ServerMod.LOGGER.error("겨울 꾸미기를 읽지 못했습니다: {}", uuid, e);
        }

        return profile;
    }

    private static Kind kind(String key) {
        for (Kind kind : Kind.values()) {
            if (kind.key.equals(key)) {
                return kind;
            }
        }
        return null;
    }

    private boolean insertOwned(UUID uuid, Kind kind, String id) {

        try (PreparedStatement statement = database.getConnection().prepareStatement(
                "INSERT INTO pass_cosmetics (uuid, kind, id, unlocked_at) VALUES (?, ?, ?, ?)")) {
            statement.setString(1, uuid.toString());
            statement.setString(2, kind.key);
            statement.setString(3, id);
            statement.setLong(4, System.currentTimeMillis());
            statement.executeUpdate();
            return true;
        } catch (SQLException e) {
            ServerMod.LOGGER.error("겨울 꾸미기 지급 기록 실패: {} / {} {}", uuid, kind.key, id, e);
            return false;
        }
    }

    private void saveChoice(UUID uuid, Kind kind, String id) {

        String sql = id == null
                ? "DELETE FROM pass_cosmetic_choice WHERE uuid = ? AND kind = ?"
                : "INSERT INTO pass_cosmetic_choice (uuid, kind, id) VALUES (?, ?, ?) "
                + "ON CONFLICT (uuid, kind) DO UPDATE SET id = excluded.id";

        try (PreparedStatement statement = database.getConnection().prepareStatement(sql)) {
            statement.setString(1, uuid.toString());
            statement.setString(2, kind.key);
            if (id != null) {
                statement.setString(3, id);
            }
            statement.executeUpdate();
        } catch (SQLException e) {
            ServerMod.LOGGER.error("겨울 꾸미기 선택 저장 실패: {} / {}", uuid, kind.key, e);
        }
    }
}
