package kr.servermod.event;

import kr.servermod.ServerMod;
import kr.servermod.gui.Sounds;
import kr.servermod.npc.NpcPosition;
import kr.servermod.npc.PlaceConfig;
import kr.servermod.npc.Placeable;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BoatItem;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.FishingRodItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.phys.Vec3;

import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 선장 · 바다 낚시 여행(10-24 사용자). 3시간마다(KST 0 · 3 · 6 … 21시) 마을에 선장이 나타나 "바다로 떠날 시간이 왔습니다!".
 * 나타난 뒤 <b>5분 안에</b> 선장 창에서 "승선"을 누른 사람만 바다 월드({@link #SEA})의 요트로 간다. 요트에서는 낚시가 2배 빠르다
 * ({@code mixin/FishingSpeedMixin}). 승선하고 <b>15분</b>이 지나면 요트 선장 창에서 "하선"할 수 있고, 선장이 온 지 <b>30분</b>이면
 * 여행이 끝나 요트에 남은 사람은 모두 마을 선장 자리로 돌아온다.
 *
 * <p>바다 월드는 끝없는 평평한 바다(데이터팩 {@code dimension/sea.json}, 물 위가 y 62) — 사용자가 직접 요트를 짓는다.
 * 요트 선장 · 도착 자리는 {@code /요트선장 설치} · {@code /요트도착 설치}(바다 월드에서). 생물군계는 버섯 들판이라 몬스터 · 드라운드가
 * 안 나온다. 관리자가 아니면 바다 월드에서 블록을 부수거나 놓지 못하고(낚시는 됨), 여행 중이 아닌데 바다에 있으면 마을로 보낸다.
 * 진행 상태는 메모리에만 둔다 — 서버를 다시 켜면 여행이 끝난 것으로 치고 바다에 있던 사람은 마을로 돌아온다.
 */
public final class VoyageEvent {

    public static final ResourceKey<Level> SEA = ResourceKey.create(Registries.DIMENSION,
            Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "sea"));

    public static final String TAG = ServerMod.MOD_ID + "_captain";
    private static final String LOBBY_TAG = TAG + "_lobby";
    private static final String YACHT_TAG = TAG + "_yacht";

    /** 마을 선장 — 사용자 지정(10-24 "-228.5 51 224.5 [-104.5 0.0]"). */
    public static final NpcPosition DEFAULT_CAPTAIN = new NpcPosition(-228.5, 51.0, 224.5, -104.5F);
    /** 요트 선장 · 도착 자리 — 요트를 지은 뒤 명령으로 정한다. 그 전엔 바다 한가운데 물 위. */
    public static final NpcPosition DEFAULT_YACHT_CAPTAIN = new NpcPosition(0.5, 63.0, 0.5, 0.0F);
    public static final NpcPosition DEFAULT_ARRIVAL = new NpcPosition(0.5, 63.0, 2.5, 180.0F);

    public static final int EVERY_HOURS = 3;
    public static final long BOARD_MS = 5 * 60_000L;
    public static final long LEAVE_AFTER_MS = 15 * 60_000L;
    public static final long VOYAGE_MS = 30 * 60_000L;

    public static final String ARRIVAL_MESSAGE = "바다로 떠날 시간이 왔습니다!";

    private static final ZoneId KST = ZoneId.of("Asia/Seoul");
    private static final DateTimeFormatter HOUR = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH");
    private static final int CHECK_TICKS = 20;

    public enum Result {
        OK, NO_VOYAGE, CLOSED, TOO_EARLY
    }

    private MinecraftServer server;

    /** 선장이 온 시각. 여행 중이 아니면 null. */
    private Long startedAt;
    /** 마지막으로 연 정시("2026-10-24T15") — 같은 정시에 두 번 열지 않는다. */
    private String openedHour;
    /** 승선한 사람과 그 시각. */
    private final Map<UUID, Long> boarded = new HashMap<>();
    /** 지금 열린 청크에 있는 선장들. */
    private final Set<Villager> captains = Collections.newSetFromMap(new IdentityHashMap<>());
    private int sinceCheck;

    public final Spot captain = new Spot("captain", DEFAULT_CAPTAIN, false);
    public final Spot yachtCaptain = new Spot("yacht_captain", DEFAULT_YACHT_CAPTAIN, true);
    public final Spot arrival = new Spot("yacht_arrival", DEFAULT_ARRIVAL, true);

    /** 이 월드가 바다 월드인지 — 낚시 2배(믹스인)가 본다. */
    public static boolean inSea(Level level) {
        return level.dimension() == SEA;
    }

    public void register() {

        UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {

            if (level.isClientSide() || !(player instanceof ServerPlayer serverPlayer)
                    || !(entity instanceof Villager villager) || !villager.entityTags().contains(TAG)) {
                return InteractionResult.PASS;
            }

            // 양손 모두 들어온다 — 한쪽만 열고, 둘 다 막아야 바닐라 거래 화면이 안 뜬다
            if (hand == InteractionHand.MAIN_HAND) {
                Sounds.greet(serverPlayer);
                boolean yacht = villager.entityTags().contains(YACHT_TAG);
                if (!VoyageWindow.open(serverPlayer, this, yacht)) {
                    tell(serverPlayer, yacht ? leave(serverPlayer) : board(serverPlayer), yacht);
                }
            }

            return InteractionResult.SUCCESS;
        });

        ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
            if (entity instanceof Villager villager && villager.entityTags().contains(TAG)) {
                if (expected(villager.entityTags().contains(YACHT_TAG))) {
                    captains.add(villager);
                } else {
                    // 끝난 여행의 선장이 닫힌 청크에 남아 있었다
                    villager.discard();
                }
            }
        });

        ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> captains.remove(entity));

        // 바다 월드 보호 — 낚시만. 막아도 안내는 안 띄운다(누가 봐도 안 되는 곳이라)
        PlayerBlockBreakEvents.BEFORE.register((level, player, pos, state, blockEntity) -> !inSea(level) || isAdmin(player));

        UseBlockCallback.EVENT.register((player, level, hand, hit) -> {

            if (level.isClientSide() || !inSea(level) || isAdmin(player)
                    || player.getItemInHand(hand).getItem() instanceof FishingRodItem) {
                return InteractionResult.PASS;
            }

            // 클라이언트가 미리 그린 블록 · 줄어든 손을 되돌린다
            if (player instanceof ServerPlayer serverPlayer) {
                serverPlayer.connection.send(new ClientboundBlockUpdatePacket(level, hit.getBlockPos()));
                serverPlayer.connection.send(new ClientboundBlockUpdatePacket(level,
                        hit.getBlockPos().relative(hit.getDirection())));
                serverPlayer.inventoryMenu.sendAllDataToRemote();
            }
            return InteractionResult.FAIL;
        });

        UseItemCallback.EVENT.register((player, level, hand) -> {

            if (level.isClientSide() || !inSea(level) || isAdmin(player)) {
                return InteractionResult.PASS;
            }

            Item item = player.getItemInHand(hand).getItem();
            return item instanceof BucketItem || item instanceof BoatItem || item instanceof SpawnEggItem
                    ? InteractionResult.FAIL : InteractionResult.PASS;
        });
    }

    public void onServerStarted(MinecraftServer server) {
        this.server = server;
        captain.load();
        yachtCaptain.load();
        arrival.load();
    }

    public void tick() {

        if (server == null || ++sinceCheck < CHECK_TICKS) {
            return;
        }

        sinceCheck = 0;
        long now = System.currentTimeMillis();

        if (startedAt != null && now >= startedAt + VOYAGE_MS) {
            end();
        } else if (startedAt == null) {
            ZonedDateTime kst = ZonedDateTime.now(KST);
            String hour = HOUR.format(kst);
            // 정시를 놓쳐도(그때 서버가 꺼져 있었다) 5분 안에 켜지면 연다
            if (kst.getHour() % EVERY_HOURS == 0 && kst.getMinute() < 5 && !hour.equals(openedHour)) {
                openedHour = hour;
                start();
            }
        }

        captains.removeIf(Entity::isRemoved);
        // 승선이 끝났으면 마을 선장은 떠난다(배가 떠났다)
        if (startedAt != null && !boardingOpen()) {
            captains.stream().filter(each -> each.entityTags().contains(LOBBY_TAG)).toList().forEach(Entity::discard);
            captains.removeIf(Entity::isRemoved);
        }
        ensureCaptains();

        // 여행 중이 아닌데(끝난 뒤 다시 들어왔거나 승선 안 하고 들어왔다) 바다에 있으면 마을로
        for (ServerPlayer player : new ArrayList<>(server.getPlayerList().getPlayers())) {
            if (inSea(player.level()) && !boarded.containsKey(player.getUUID()) && !isAdmin(player)) {
                sendHome(player);
                player.sendSystemMessage(Component.literal("여행이 끝나 마을로 돌아왔습니다.").withStyle(ChatFormatting.AQUA));
            }
        }
    }

    // =========================
    // 여행
    // =========================

    public boolean active() {
        return startedAt != null;
    }

    public boolean boardingOpen() {
        return startedAt != null && System.currentTimeMillis() < startedAt + BOARD_MS;
    }

    /** 승선이 닫히기까지 남은 초(닫혔으면 0). */
    public int boardingSecondsLeft() {
        return startedAt == null ? 0 : (int) Math.max(0, (startedAt + BOARD_MS - System.currentTimeMillis()) / 1000);
    }

    /** 하선할 수 있기까지 남은 초(지금 되면 0). 승선 안 한 사람(관리자 등)은 0. */
    public int leaveSecondsLeft(ServerPlayer player) {
        Long at = boarded.get(player.getUUID());
        return at == null ? 0 : (int) Math.max(0, (at + LEAVE_AFTER_MS - System.currentTimeMillis() + 999) / 1000);
    }

    public boolean isBoarded(ServerPlayer player) {
        return boarded.containsKey(player.getUUID());
    }

    /** 선장을 부른다(정시 또는 {@code /선장 시작}). 이미 여행 중이면 false. */
    public boolean start() {

        if (server == null || startedAt != null) {
            return false;
        }

        startedAt = System.currentTimeMillis();
        boarded.clear();
        ensureCaptains();
        server.getPlayerList().broadcastSystemMessage(Component.literal(ARRIVAL_MESSAGE).withStyle(ChatFormatting.AQUA), false);
        return true;
    }

    /** 여행을 끝낸다 — 요트에 남은 사람은 마을로. 여행 중이 아니었으면 false. */
    public boolean end() {

        if (startedAt == null) {
            return false;
        }

        startedAt = null;
        for (UUID uuid : new ArrayList<>(boarded.keySet())) {
            ServerPlayer player = server.getPlayerList().getPlayer(uuid);
            if (player != null && inSea(player.level())) {
                sendHome(player);
                player.sendSystemMessage(Component.literal("여행이 끝나 마을로 돌아왔습니다.").withStyle(ChatFormatting.AQUA));
            }
        }
        boarded.clear();
        captains.forEach(Entity::discard);
        captains.clear();
        return true;
    }

    /** 마을 선장 창의 "승선". */
    public Result board(ServerPlayer player) {

        if (startedAt == null) {
            return Result.NO_VOYAGE;
        }
        if (!boardingOpen()) {
            return Result.CLOSED;
        }

        ServerLevel sea = server.getLevel(SEA);
        if (sea == null) {
            return Result.NO_VOYAGE;
        }

        boarded.put(player.getUUID(), System.currentTimeMillis());
        NpcPosition at = arrival.place();
        teleport(player, sea, new Vec3(at.x(), at.y(), at.z()), at.yaw());
        return Result.OK;
    }

    /** 요트 선장 창의 "하선" — 승선하고 15분 뒤부터. */
    public Result leave(ServerPlayer player) {

        if (leaveSecondsLeft(player) > 0) {
            return Result.TOO_EARLY;
        }

        boarded.remove(player.getUUID());
        sendHome(player);
        return Result.OK;
    }

    /** 고른 결과를 채팅으로(창이 없는 클라이언트 · 창에서 누른 뒤). */
    void tell(ServerPlayer player, Result result, boolean yacht) {
        player.sendSystemMessage(switch (result) {
            case OK -> Component.literal(yacht ? "하선했습니다. 마을로 돌아왔습니다."
                    : "요트에 올랐습니다. 15분 뒤부터 하선할 수 있어요.").withStyle(ChatFormatting.AQUA);
            case NO_VOYAGE -> Component.literal("지금은 배가 없습니다.").withStyle(ChatFormatting.RED);
            case CLOSED -> Component.literal("이번 배는 이미 떠났습니다.").withStyle(ChatFormatting.RED);
            case TOO_EARLY -> Component.literal("하선은 " + clock(leaveSecondsLeft(player)) + " 뒤부터 할 수 있어요.")
                    .withStyle(ChatFormatting.RED);
        });
    }

    static String clock(int seconds) {
        return seconds / 60 + ":" + String.format("%02d", seconds % 60);
    }

    private void sendHome(ServerPlayer player) {
        NpcPosition at = captain.place();
        double rad = Math.toRadians(at.yaw());
        // 선장 앞 두 칸, 선장을 보게
        teleport(player, server.overworld(), new Vec3(at.x() - Math.sin(rad) * 2.0, at.y(), at.z() + Math.cos(rad) * 2.0),
                at.yaw() + 180.0F);
    }

    private static void teleport(ServerPlayer player, ServerLevel level, Vec3 position, float yRot) {
        player.teleport(new TeleportTransition(level, position, Vec3.ZERO, yRot, 0.0F, TeleportTransition.DO_NOTHING));
        level.playSound(null, position.x, position.y, position.z, SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.6f, 1.2f);
    }

    // =========================
    // 선장
    // =========================

    /** 지금 있어야 하는 선장인지 — 마을 선장은 승선 5분 동안, 요트 선장은 여행 내내. */
    private boolean expected(boolean yacht) {
        return yacht ? active() : boardingOpen();
    }

    private void ensureCaptains() {

        captains.removeIf(Entity::isRemoved);

        if (expected(false) && captains.stream().noneMatch(each -> each.entityTags().contains(LOBBY_TAG))) {
            spawn(server.overworld(), captain.place(), LOBBY_TAG);
        }
        ServerLevel sea = server.getLevel(SEA);
        if (sea != null && expected(true) && captains.stream().noneMatch(each -> each.entityTags().contains(YACHT_TAG))) {
            spawn(sea, yachtCaptain.place(), YACHT_TAG);
        }
    }

    private void respawn() {
        captains.forEach(Entity::discard);
        captains.clear();
        if (server != null) {
            ensureCaptains();
        }
    }

    private void spawn(ServerLevel level, NpcPosition at, String tag) {

        level.getChunkAt(at.blockPos());
        Villager villager = EntityTypes.VILLAGER.create(level, EntitySpawnReason.COMMAND);

        if (villager == null) {
            ServerMod.LOGGER.error("선장을 만들지 못했습니다.");
            return;
        }

        villager.snapTo(at.x(), at.y(), at.z(), at.yaw(), 0.0F);
        villager.setYHeadRot(at.yaw());
        villager.setYBodyRot(at.yaw());
        villager.setVillagerData(villager.getVillagerData().withProfession(level.registryAccess(), VillagerProfession.CARTOGRAPHER));
        // 직업을 확정해두지 않으면 일자리 블록을 찾아 스스로 바꾸려 든다
        villager.setVillagerDataFinalized(true);
        villager.setNoAi(true);
        villager.setInvulnerable(true);
        villager.setSilent(true);
        villager.setPersistenceRequired();
        villager.setCustomName(Component.literal("선장").withStyle(ChatFormatting.AQUA));
        villager.setCustomNameVisible(true);
        villager.addTag(TAG);
        villager.addTag(tag);

        level.addFreshEntity(villager);
        captains.add(villager);
    }

    /** 지금 열린 청크에 서 있는 선장 수 — 시험용. */
    public List<Villager> captainsForTest() {
        captains.removeIf(Entity::isRemoved);
        return List.copyOf(captains);
    }

    /** 시험용 — 선장이 온 시각 · 승선 시각을 앞당긴다. */
    public void backdateForTest(long millis) {
        if (startedAt != null) {
            startedAt -= millis;
        }
        boarded.replaceAll((uuid, at) -> at - millis);
    }

    static boolean isAdmin(Player player) {
        return player instanceof ServerPlayer serverPlayer
                && serverPlayer.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER);
    }

    /** 명령으로 옮기는 자리(마을 선장 · 요트 선장 · 요트 도착). */
    public final class Spot implements Placeable {

        private final String key;
        private final NpcPosition fallback;
        private final boolean sea;
        private NpcPosition at;

        Spot(String key, NpcPosition fallback, boolean sea) {
            this.key = key;
            this.fallback = fallback;
            this.sea = sea;
            this.at = fallback;
        }

        void load() {
            at = PlaceConfig.get(key, fallback);
        }

        @Override
        public NpcPosition place() {
            return at;
        }

        @Override
        public NpcPosition defaultPlace() {
            return fallback;
        }

        @Override
        public void turn(float yaw) {
            move(new NpcPosition(at.x(), at.y(), at.z(), yaw));
        }

        @Override
        public void move(NpcPosition to) {
            at = to;
            PlaceConfig.set(key, to);
            respawn();
        }

        @Override
        public String cannotPlace(ServerPlayer player) {
            boolean here = inSea(player.level());
            return sea == here ? null : sea ? "바다 월드(요트)에서 정해야 합니다" : "본 월드에서 정해야 합니다";
        }
    }
}
