package kr.servermod.cosmetic;

import kr.servermod.ServerMod;
import kr.servermod.database.Database;
import kr.servermod.gui.ChestGui;
import kr.servermod.gui.GuiItems;
import kr.servermod.pass.WinterCosmetics;
import kr.servermod.pass.WinterFootstep;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 발자국 부적. 산 사람이 켜 두면 걸을 때 발밑에 파티클이 남는다.
 *
 * <p><b>0.7.0 부터 부적은 아이템이 아니라 사람에게 붙는다</b>(10-10 사용자: 하나만 갖게 하고 상자에 못 넣게 막는 대신
 * "인벤토리의 시즌패스 단추처럼 옆에 발자국 부적 탭"). 상점에서 사면 해금되고({@link #unlock}), 인벤토리 화면의
 * 발자국 단추({@code client/InventoryButtons} → {@link OpenFootstepPayload})로 설정 창을 연다. 잃어버리거나 남에게
 * 넘어갈 일이 없으니 막을 것도 없다. 산 것·고른 모양·켜짐은 DB 표 {@code footstep_charms} 에 남는다.
 *
 * <p>그 전에 산 부적 아이템은 우클릭하거나 단추를 누르면 해금으로 옮기고 아이템을 없앤다({@link #migrate}) —
 * 설정(모양·켜짐)도 그대로 옮긴다. 이미 해금했으면 아이템은 건드리지 않는다(남에게 줄 수 있다).
 *
 * <p>발자국을 남기지 않는 때:
 * <ul>
 *   <li><b>투명 상태</b> — 투명 물약을 먹고 숨었는데 발자국이 보이면 안 된다</li>
 *   <li>관전 모드, 탈것 위, 물속</li>
 *   <li>제자리 — 틱마다 조금씩 움직이는 것까지 세면 서 있기만 해도 파티클이 샌다</li>
 * </ul>
 *
 * <p><b>공중에서도 남긴다.</b> 처음엔 "발자국이니 땅을 밟을 때만"으로 막았는데, 뛰면서
 * 점프하면 대부분 공중이라 자국이 뚝뚝 끊겨 고장 난 것처럼 보였다. 수직으로만 떨어질 때는
 * 가로로 안 움직이니 어차피 안 나온다.
 *
 * <p>시즌패스 발도장(10-10 부터 부적 창의 "시즌패스" 줄)은 걷는 방향으로 왼발·오른발을 번갈아 찍는다.
 * 부적을 산 사람이 그 발도장을 받았을 때만(10-10 사용자: 발도장도 부적을 사야 쓴다). 0.8.1 부터 발도장은 바닥에 눕는
 * 그림이라 <b>땅을 디딜 때만</b>(공중에 찍으면 허공에 뜬다 — 뛰어서 점프하면 내려앉는 자리에 찍힌다), 그리고
 * <b>걸음 폭({@link #STRIDE})마다</b> 찍는다(웅크려 걸어도 겹쳐 찍히지 않게).
 */
public class FootstepManager {

    /** 몇 틱마다 걸음을 확인할지. 3틱이면 걸을 때 초당 6~7번 — 발자국처럼 보이는 간격이다. */
    private static final int CHECK_INTERVAL_TICKS = 3;

    /** 그 사이에 이만큼(블록) 이상 움직였어야 걸은 것으로 친다. 웅크려 걷기(3틱에 0.2)도 들어간다. */
    private static final double MIN_STEP = 0.1;

    /** 시즌패스 발도장의 걸음 폭(블록) — 걸으면 확인마다(3틱에 약 0.65), 웅크리면 세 번에 한 발. */
    private static final double STRIDE = 0.55;

    private static FootstepManager instance;

    /**
     * 한 사람의 부적. 고른 모양은 상점 모양({@link FootstepEffect}) 또는 시즌패스 발도장({@link WinterFootstep})의 id —
     * 둘이 겹치지 않아서 한 칸에 담는다. 새로 산 부적은 "하트, 켜짐"이다(사자마자 바로 보이는 게 낫다).
     */
    private static final class Charm {
        boolean owned;
        String effect = FootstepEffect.HEART.id();
        boolean on = true;
    }

    private final Database database;

    /** 접속한 사람의 부적. 걸을 때마다 묻기 때문에 DB 는 처음 한 번만 읽는다. */
    private final Map<UUID, Charm> charms = new HashMap<>();

    private final Map<UUID, Vec3> lastPositions = new HashMap<>();

    /** 발도장의 다음 발이 왼발인지. 번갈아 찍는다. */
    private final Map<UUID, Boolean> leftFoot = new HashMap<>();

    /** 발도장을 마지막으로 찍은 뒤 걸은 거리. */
    private final Map<UUID, Double> walked = new HashMap<>();

    private MinecraftServer server;
    private int sinceLastCheck;

    public FootstepManager(Database database) {
        this.database = database;
        instance = this;
    }

    public static FootstepManager get() {
        return instance;
    }

    public void register() {

        // 0.7.0 전에 산 부적 아이템 — 우클릭하면 예전처럼 설정 창이 열리면서 해금으로 옮겨진다
        UseItemCallback.EVENT.register((player, level, hand) -> {

            if (level.isClientSide() || !(player instanceof ServerPlayer serverPlayer)) {
                return InteractionResult.PASS;
            }

            if (!FootstepCharm.is(player.getItemInHand(hand))) {
                return InteractionResult.PASS;
            }

            open(serverPlayer);
            return InteractionResult.SUCCESS;
        });

        // 안 샀으면 인벤토리에 발자국 단추를 안 띄운다(10-11 사용자) — 클라이언트에 샀는지 알려 준다
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> sync(handler.getPlayer()));

        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            UUID uuid = handler.getPlayer().getUUID();
            lastPositions.remove(uuid);
            leftFoot.remove(uuid);
            walked.remove(uuid);
            charms.remove(uuid);
        });
    }

    public void onServerStarted(MinecraftServer server) {
        this.server = server;
        createTable();
    }

    // =========================
    // 창
    // =========================

    /** 발자국 단추·옛 부적 우클릭. 아직 해금 전인데 옛 부적 아이템을 가졌으면 먼저 옮긴다. 새 창을 못 열면 상자 창. */
    public void open(ServerPlayer player) {

        if (!owns(player)) {
            migrate(player);
        }

        if (!FootstepWindow.open(player)) {
            ChestGui.open(player, new FootstepGui(this));
        }
    }

    /** 인벤토리에서 처음 찾은 옛 부적을 해금으로 바꾼다 — 설정을 옮기고 그 아이템은 없앤다. */
    private void migrate(ServerPlayer player) {

        Inventory inventory = player.getInventory();

        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {

            ItemStack stack = inventory.getItem(slot);

            if (!FootstepCharm.is(stack)) {
                continue;
            }

            if (!insert(player.getUUID(), FootstepCharm.effectId(stack), FootstepCharm.enabled(stack))) {
                return;
            }

            stack.shrink(1);
            inventory.setChanged();
            player.sendSystemMessage(GuiItems.text("발자국이 인벤토리 화면의 발자국 단추로 옮겨졌습니다.",
                    ChatFormatting.GREEN));
            return;
        }
    }

    // =========================
    // 가진 것 · 고른 것
    // =========================

    /** 부적을 샀는지. */
    public static boolean owns(ServerPlayer player) {
        return instance != null && instance.charm(player.getUUID()).owned;
    }

    /** 상점에서 샀다. 이미 있거나 저장에 실패하면 false — 코인을 돌려줘야 한다. */
    public static boolean unlock(ServerPlayer player) {
        return instance != null && !owns(player)
                && instance.insert(player.getUUID(), FootstepEffect.HEART.id(), true);
    }

    public boolean enabled(ServerPlayer player) {
        Charm charm = charm(player.getUUID());
        return charm.owned && charm.on;
    }

    /** 고른 상점 모양. 발도장을 골랐으면 하트(시즌패스 줄이 고른 것으로 보인다). */
    public FootstepEffect effect(ServerPlayer player) {
        return FootstepEffect.byId(charm(player.getUUID()).effect);
    }

    /** 찍을 시즌패스 발도장. 상점 모양을 골랐거나, 부적이 없거나, 그 발도장을 안 받았으면 null. */
    public WinterFootstep seasonFor(ServerPlayer player) {

        Charm charm = charm(player.getUUID());
        WinterFootstep season = WinterFootstep.byId(charm.effect);

        return charm.owned && season != null && WinterCosmetics.ownsFootstep(player, season) ? season : null;
    }

    /** 켜고 끈다. 부적이 없으면 false. */
    public boolean setEnabled(ServerPlayer player, boolean on) {

        Charm charm = charm(player.getUUID());

        if (!charm.owned) {
            return false;
        }

        charm.on = on;
        save(player.getUUID(), charm);
        return true;
    }

    /** 상점 모양을 고른다 — 고른 건 쓰려는 것이라 꺼져 있었으면 같이 켠다. 부적이 없으면 false. */
    public boolean setEffect(ServerPlayer player, FootstepEffect effect) {
        return choose(player, effect.id());
    }

    /** 시즌패스 발도장을 고른다. 부적이 없거나 그 발도장을 안 받았으면 false. */
    public boolean setSeasonStep(ServerPlayer player, WinterFootstep step) {
        return WinterCosmetics.ownsFootstep(player, step) && choose(player, step.id());
    }

    private boolean choose(ServerPlayer player, String id) {

        Charm charm = charm(player.getUUID());

        if (!charm.owned) {
            return false;
        }

        charm.effect = id;
        charm.on = true;
        save(player.getUUID(), charm);
        return true;
    }

    // =========================
    // 걸음
    // =========================

    public void tick() {

        if (server == null || ++sinceLastCheck < CHECK_INTERVAL_TICKS) {
            return;
        }

        sinceLastCheck = 0;

        for (ServerPlayer player : server.getPlayerList().getPlayers()) {

            Vec3 now = player.position();
            Vec3 before = lastPositions.put(player.getUUID(), now);

            if (before == null) {
                continue;
            }

            double dx = now.x - before.x;
            double dz = now.z - before.z;

            if (dx * dx + dz * dz < MIN_STEP * MIN_STEP) {
                continue;
            }

            if (!canLeaveFootsteps(player) || !enabled(player)) {
                continue;
            }

            WinterFootstep season = seasonFor(player);

            if (season != null) {
                double length = Math.sqrt(dx * dx + dz * dz);
                double sinceStamp = walked.merge(player.getUUID(), length, Double::sum);
                if (!player.onGround() || sinceStamp < STRIDE) {
                    continue;
                }
                walked.put(player.getUUID(), 0.0);
                boolean left = leftFoot.getOrDefault(player.getUUID(), true);
                leftFoot.put(player.getUUID(), !left);
                season.stamp(player.level(), now, dx / length, dz / length, left);
            } else {
                effect(player).step(player.level(), now);
            }
        }
    }

    private static boolean canLeaveFootsteps(ServerPlayer player) {
        return !player.isInvisible()
                && !player.isSpectator()
                && !player.isPassenger()
                && !player.isInWater();
    }

    // =========================
    // DB
    // =========================

    private Charm charm(UUID uuid) {
        return charms.computeIfAbsent(uuid, this::load);
    }

    private void createTable() {

        String sql = """
                CREATE TABLE IF NOT EXISTS footstep_charms (
                    uuid TEXT PRIMARY KEY,
                    -- 상점 모양 id(heart, note …) 또는 시즌패스 발도장 id(snow_boot …)
                    effect TEXT NOT NULL,
                    enabled INTEGER NOT NULL,
                    bought_at INTEGER NOT NULL
                )
                """;

        try (PreparedStatement statement = database.getConnection().prepareStatement(sql)) {
            statement.executeUpdate();
        } catch (SQLException e) {
            ServerMod.LOGGER.error("발자국 부적 표 생성에 실패했습니다.", e);
        }
    }

    private Charm load(UUID uuid) {

        Charm charm = new Charm();

        try (PreparedStatement statement = database.getConnection().prepareStatement(
                "SELECT effect, enabled FROM footstep_charms WHERE uuid = ?")) {

            statement.setString(1, uuid.toString());

            try (ResultSet result = statement.executeQuery()) {
                if (result.next()) {
                    charm.owned = true;
                    charm.effect = result.getString("effect");
                    charm.on = result.getInt("enabled") != 0;
                }
            }

        } catch (SQLException e) {
            ServerMod.LOGGER.error("발자국 부적을 읽지 못했습니다: {}", uuid, e);
        }

        return charm;
    }

    /** 해금. 이미 있으면(표에 줄이 있으면) false. */
    private boolean insert(UUID uuid, String effect, boolean on) {

        try (PreparedStatement statement = database.getConnection().prepareStatement(
                "INSERT INTO footstep_charms (uuid, effect, enabled, bought_at) VALUES (?, ?, ?, ?)")) {

            statement.setString(1, uuid.toString());
            statement.setString(2, effect);
            statement.setInt(3, on ? 1 : 0);
            statement.setLong(4, System.currentTimeMillis());
            statement.executeUpdate();

        } catch (SQLException e) {
            ServerMod.LOGGER.error("발자국 부적 해금에 실패했습니다: {}", uuid, e);
            return false;
        }

        Charm charm = charm(uuid);
        charm.owned = true;
        charm.effect = effect;
        charm.on = on;

        // 사자마자(옮기자마자) 인벤토리에 단추가 생기게
        ServerPlayer player = server == null ? null : server.getPlayerList().getPlayer(uuid);
        if (player != null) {
            sync(player);
        }
        return true;
    }

    /** 이 사람 클라이언트에 샀는지 알린다 — 인벤토리 발자국 단추를 띄울지. 우리 모드가 없으면 아무 일도 없다. */
    private static void sync(ServerPlayer player) {
        if (ServerPlayNetworking.canSend(player, FootstepOwnedPayload.TYPE)) {
            ServerPlayNetworking.send(player, new FootstepOwnedPayload(owns(player)));
        }
    }

    private void save(UUID uuid, Charm charm) {

        try (PreparedStatement statement = database.getConnection().prepareStatement(
                "UPDATE footstep_charms SET effect = ?, enabled = ? WHERE uuid = ?")) {

            statement.setString(1, charm.effect);
            statement.setInt(2, charm.on ? 1 : 0);
            statement.setString(3, uuid.toString());
            statement.executeUpdate();

        } catch (SQLException e) {
            ServerMod.LOGGER.error("발자국 부적 설정을 저장하지 못했습니다: {}", uuid, e);
        }
    }
}
