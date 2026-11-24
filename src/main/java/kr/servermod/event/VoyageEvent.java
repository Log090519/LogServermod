package kr.servermod.event;

import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.core.BlockPos;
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

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * 선장 · 바다 낚시 여행(10-24 사용자). 서버는 저녁 6시 ~ 새벽 2시 — 밤마다 두 번, 18:30 ~ 21:00 사이 아무 때 한 번과
 * 그 3시간 뒤 ~ 새벽 1시 사이 아무 때 한 번 마을에 선장이 나타나 "바다로 떠날 시간이 왔습니다!".
 * 나타난 뒤 <b>5분 안에</b> 선장 창에서 "승선"을 누른 사람만 바다 월드({@link #SEA})의 요트로 간다. 요트 둘레 물에 보이는
 * 낚시 스팟({@code fishing/FishingSpots}, 1.7.0 — 그 전엔 바다 어디서나)에 찌를 던지면 낚시가 2배 빠르다({@code mixin/FishingSpeedMixin}). 승선하고 <b>15분</b>이 지나면 요트 선장 창에서 "하선"할 수 있고, 선장이 온 지 <b>30분</b>이면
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
    /** 요트 선장 — 사용자 지정(10-24 "3.5 63 -1.5 [12.5 0.0]"). */
    public static final NpcPosition DEFAULT_YACHT_CAPTAIN = new NpcPosition(3.5, 63.0, -1.5, 12.5F);
    /** 승선하면 서는 자리 — 사용자 지정(10-24 "1.5 63 5.5 [-180.0 0.0]"). */
    public static final NpcPosition DEFAULT_ARRIVAL = new NpcPosition(1.5, 63.0, 5.5, -180.0F);

    /** 첫 배와 둘째 배 사이 — 처음 말한 "3시간에 한 번". */
    public static final long GAP_MS = 3 * 60 * 60_000L;
    /** 정한 시각에 서버가 꺼져 있었으면 이만큼 안에 켜질 때만 떠난다. */
    private static final long LATE_MS = 10 * 60_000L;
    public static final long BOARD_MS = 5 * 60_000L;
    public static final long LEAVE_AFTER_MS = 15 * 60_000L;
    public static final long VOYAGE_MS = 30 * 60_000L;

    public static final String ARRIVAL_MESSAGE = "바다로 떠날 시간이 왔습니다!";

    private static final ZoneId KST = ZoneId.of("Asia/Seoul");
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm");
    private static final int CHECK_TICKS = 20;

    public enum Result {
        OK, NO_VOYAGE, CLOSED, TOO_EARLY, BUSY
    }

    private MinecraftServer server;

    /** 선장이 온 시각. 여행 중이 아니면 null. */
    private Long startedAt;
    /** 오늘 밤(저녁 날짜의 epoch day) · 정한 두 시각 · 이미 떠난 배 수. */
    private long planNight = Long.MIN_VALUE;
    private final long[] plan = new long[2];
    private int sailed;
    private final Random random = new Random();
    /** 승선한 사람과 그 시각. */
    private final Map<UUID, Long> boarded = new HashMap<>();
    private int sinceCheck;
    private int spawned;

    public final Spot captain = new Spot("captain", DEFAULT_CAPTAIN, false);
    public final Spot yachtCaptain = new Spot("yacht_captain", DEFAULT_YACHT_CAPTAIN, true,
            new NpcPosition(0.5, 63.0, 0.5, 0.0F));
    public final Spot arrival = new Spot("yacht_arrival", DEFAULT_ARRIVAL, true,
            new NpcPosition(0.5, 63.0, 2.5, 180.0F), new NpcPosition(1.5, 63.0, 5.5, -164.0F));

    /** 이 월드가 바다 월드인지 — 낚시 스팟 · 바다 물고기가 본다. */
    public static boolean inSea(Level level) {
        return level.dimension() == SEA;
    }

    /**
     * 바다의 입질 기다림 — 바닐라는 뽑은 값(roll)에서 미끼 몫(lure)을 빼고, 0 이하면 다음 틱에 다시 뽑는다. 바다에선 남은 시간이 반
     * (올림, 최소 1)이 되게 뺄 몫을 돌려준다. 남은 시간이 0 이하면 그대로(다시 뽑기) — 미끼 III 도 바다에서 그대로 2배(11-02).
     */
    public static int seaLure(int roll, int lure) {
        int rest = roll - lure;
        if (rest <= 0) {
            return lure;
        }
        return roll - Math.max(1, (rest + 1) / 2);
    }

    public void register() {

        UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {

            if (level.isClientSide() || !(player instanceof ServerPlayer serverPlayer)
                    || !(entity instanceof Villager villager) || !villager.entityTags().contains(TAG)) {
                return InteractionResult.PASS;
            }

            // 양손 모두 들어온다 — 한쪽만 열고, 둘 다 막아야 바닐라 거래 화면이 안 뜬다
            if (hand == InteractionHand.MAIN_HAND) {
                boolean yacht = villager.entityTags().contains(YACHT_TAG);
                // 말 건 사람 쪽을 보고 연다(11-13) · 2초 뒤 제자리 방향(11-18)
                kr.servermod.npc.NpcLook.face(villager, serverPlayer, (yacht ? yachtCaptain : captain).place().yaw());
                Sounds.greet(serverPlayer);
                if (!VoyageWindow.open(serverPlayer, this, yacht)) {
                    tell(serverPlayer, yacht ? leave(serverPlayer) : board(serverPlayer), yacht);
                }
            }

            return InteractionResult.SUCCESS;
        });

        ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
            if (entity instanceof Villager villager && villager.entityTags().contains(TAG)) {
                if (!expected(villager.entityTags().contains(YACHT_TAG))) {
                    // 끝난 여행의 선장이 닫힌 청크에 남아 있었다
                    villager.discard();
                }
            }
        });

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
        kr.servermod.fishing.FishingSpots.VoyageAnchor.set(arrival::place);
    }

    public void tick() {

        if (server == null) {
            return;
        }

        // 낚시 스팟(1.7.0) — 여행 중 바다에 누가 있으면 요트 둘레에 보이는 스팟을 세우고 옮긴다. 물결은 반 초마다라 매 틱
        kr.servermod.fishing.FishingSpots.tick(server.getLevel(SEA), active(), arrival.place());

        if (++sinceCheck < CHECK_TICKS) {
            return;
        }

        sinceCheck = 0;
        long now = System.currentTimeMillis();

        if (startedAt != null && now >= startedAt + VOYAGE_MS) {
            end();
        } else if (startedAt == null) {
            planTonight();
            // 정한 시각을 놓쳤으면(그때 서버가 꺼져 있었다) 10분 안에 켜질 때만 연다
            for (int i = 0; i < 2; i++) {
                if (sailed <= i && now >= plan[i] && now < plan[i] + LATE_MS) {
                    sailed = i + 1;
                    savePlan();
                    start();
                    break;
                }
            }
        }

        // 승선이 끝났으면 마을 선장은 떠난다(배가 떠났다) — ensure 가 있어야 할 때만 남긴다
        ensureCaptains(false);

        // 여행 중이 아닌데(끝난 뒤 다시 들어왔거나 승선 안 하고 들어왔다) 바다에 있으면 마을로
        for (ServerPlayer player : new ArrayList<>(server.getPlayerList().getPlayers())) {
            if (inSea(player.level()) && !boarded.containsKey(player.getUUID()) && !isAdmin(player)) {
                sendHome(player);
                player.sendSystemMessage(Component.literal("여행이 끝나 마을로 돌아왔습니다.").withStyle(ChatFormatting.AQUA));
            }
        }
    }

    // =========================
    // 오늘 밤 일정
    // =========================

    /**
     * 오늘 밤 두 시각을 정한다(이미 정했으면 그대로). 밤은 저녁 6시에 시작해 새벽 2시에 끝나서, 새벽(6시 전)은 전날 밤으로 친다.
     * 정한 시각 · 몇 번 떠났는지는 {@code config/log_servermod-places.json} 에 적어 둬서 서버를 다시 켜도 다시 뽑지 않는다.
     */
    private void planTonight() {

        ZonedDateTime kst = ZonedDateTime.now(KST);
        LocalDate night = kst.getHour() < 6 ? kst.toLocalDate().minusDays(1) : kst.toLocalDate();
        long key = night.toEpochDay();

        if (key == planNight) {
            return;
        }

        if (key == (long) PlaceConfig.number("voyage_night", -1)) {
            planNight = key;
            plan[0] = (long) PlaceConfig.number("voyage_first", 0);
            plan[1] = (long) PlaceConfig.number("voyage_second", 0);
            sailed = (int) PlaceConfig.number("voyage_sailed", 0);
            return;
        }

        ZonedDateTime evening = night.atStartOfDay(KST);
        long firstFrom = evening.plusHours(18).plusMinutes(30).toInstant().toEpochMilli();
        long firstTo = evening.plusHours(21).toInstant().toEpochMilli();
        long lastTo = evening.plusDays(1).plusHours(1).toInstant().toEpochMilli();

        planNight = key;
        plan[0] = randomMinute(firstFrom, firstTo);
        plan[1] = randomMinute(plan[0] + GAP_MS, lastTo);
        sailed = 0;
        savePlan();
    }

    private long randomMinute(long from, long to) {
        long minutes = Math.max(0, (to - from) / 60_000L);
        return from + random.nextLong(minutes + 1) * 60_000L;
    }

    private void savePlan() {
        PlaceConfig.setNumber("voyage_night", planNight);
        PlaceConfig.setNumber("voyage_first", plan[0]);
        PlaceConfig.setNumber("voyage_second", plan[1]);
        PlaceConfig.setNumber("voyage_sailed", sailed);
    }

    /** 오늘 밤 두 시각("19:42 · 23:15") — 관리자 정보용. */
    public String tonight() {
        planTonight();
        return CLOCK.format(Instant.ofEpochMilli(plan[0]).atZone(KST)) + " · "
                + CLOCK.format(Instant.ofEpochMilli(plan[1]).atZone(KST)) + " (떠난 배 " + sailed + " / 2)";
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
        ensureCaptains(true);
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
        ensureCaptains(false);
        ServerLevel sea = server.getLevel(SEA);
        if (sea != null) {
            kr.servermod.fishing.FishingSpots.clear(sea);
        }
        return true;
    }

    /** 배에 오른 뒤(시즌패스 점수). 선장은 패스를 몰라도 된다. */
    private Consumer<ServerPlayer> onBoarded = player -> {
    };

    public void onBoarded(Consumer<ServerPlayer> listener) {
        this.onBoarded = listener;
    }

    /** 마을 선장 창의 "승선". */
    public Result board(ServerPlayer player) {

        if (startedAt == null) {
            return Result.NO_VOYAGE;
        }
        if (!boardingOpen()) {
            return Result.CLOSED;
        }
        // 원정 · 튜토리얼 · 부지에 있는 사람은 못 탄다(11-16) — 배가 그 자리를 빠져나가는 길이 되면 안 된다
        if (kr.servermod.story.StoryMode.active(player) || kr.servermod.tutorial.TutorialRun.active(player)
                || kr.servermod.tutorial.TutorialRun.inStage(player) || kr.servermod.plot.PlotManager.busy(player)
                || kr.servermod.pvp.PvpArena.inWorld(player.level())) {
            return Result.BUSY;
        }

        ServerLevel sea = server.getLevel(SEA);
        if (sea == null) {
            return Result.NO_VOYAGE;
        }

        boarded.put(player.getUUID(), System.currentTimeMillis());
        NpcPosition at = arrival.place();
        teleport(player, sea, new Vec3(at.x(), at.y(), at.z()), at.yaw());
        onBoarded.accept(player);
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
                    : "요트에 올랐습니다. 15분 뒤부터 하선할 수 있습니다.").withStyle(ChatFormatting.AQUA);
            case NO_VOYAGE -> Component.literal("지금은 배가 없습니다.").withStyle(ChatFormatting.RED);
            case CLOSED -> Component.literal("이번 배는 이미 떠났습니다.").withStyle(ChatFormatting.RED);
            case TOO_EARLY -> Component.literal("하선은 " + clock(leaveSecondsLeft(player)) + " 뒤부터 할 수 있습니다.")
                    .withStyle(ChatFormatting.RED);
            case BUSY -> Component.literal("지금은 배에 오를 수 없습니다.").withStyle(ChatFormatting.RED);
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

    /**
     * 있어야 할 선장은 하나만, 없어야 할 선장은 지운다. {@code open} 이면(부를 때 · 자리를 옮길 때) 청크를 열어서라도 세우고,
     * 1초마다 볼 땐 청크가 열려 있을 때만 세운다 — 청크를 억지로 열면 금방 닫히며 선장이 저장돼 "없다"로 보여, 1초마다 또 세워
     * 겹쳤다(10-24 사용자 "계속 소환돼서 겹쳐 있다"). 닫힌 청크에 저장된 선장은 열릴 때 그대로 돌아오고, 겹친 건 여기서 지운다.
     */
    private void ensureCaptains(boolean open) {
        ensure(server.overworld(), captain.place(), LOBBY_TAG, expected(false), open);
        ServerLevel sea = server.getLevel(SEA);
        if (sea != null) {
            ensure(sea, yachtCaptain.place(), YACHT_TAG, expected(true), open);
        }
    }

    private void ensure(ServerLevel level, NpcPosition at, String tag, boolean wanted, boolean open) {

        List<Villager> found = captains(level, tag);

        if (!wanted) {
            found.forEach(Entity::discard);
            return;
        }
        for (int i = 1; i < found.size(); i++) {
            found.get(i).discard();
        }
        if (!found.isEmpty()) {
            return;
        }

        BlockPos pos = at.blockPos();
        if (open) {
            level.getChunkAt(pos);
            spawn(level, at, tag);
        } else if (level.isPositionEntityTicking(pos)) {
            // 청크가 돌아가고 있어야 거기 선 선장이 위 found 에 잡힌다 — 열려만 있고 안 돌아가는 가장자리 청크면 못 보고 또 세운다
            spawn(level, at, tag);
        }
    }

    /** 이 월드의 열린 청크에 서 있는 그 선장들. */
    private static List<Villager> captains(ServerLevel level, String tag) {
        return new ArrayList<>(level.getEntities(EntityTypeTest.forClass(Villager.class),
                villager -> villager.isAlive() && villager.entityTags().contains(tag)));
    }

    private void respawn() {
        if (server == null) {
            return;
        }
        captains(server.overworld(), LOBBY_TAG).forEach(Entity::discard);
        ServerLevel sea = server.getLevel(SEA);
        if (sea != null) {
            captains(sea, YACHT_TAG).forEach(Entity::discard);
        }
        ensureCaptains(true);
    }

    private void spawn(ServerLevel level, NpcPosition at, String tag) {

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
        spawned++;
    }

    /** 지금까지 세운 선장 수 — 시험용(1초마다 또 세우지 않는지). */
    public int spawnedForTest() {
        return spawned;
    }

    /** 열린 청크에 서 있는 선장들 — 시험용. */
    public List<Villager> captainsForTest() {
        List<Villager> all = new ArrayList<>(captains(server.overworld(), LOBBY_TAG));
        ServerLevel sea = server.getLevel(SEA);
        if (sea != null) {
            all.addAll(captains(sea, YACHT_TAG));
        }
        return all;
    }

    /** 시험용 — 오늘 밤 두 시각(epoch millis). */
    public long[] planForTest() {
        planTonight();
        return plan.clone();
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
        /** 예전 판의 기본 자리 — 설정에 이게 남아 있으면(원래대로 · 설치 전) 지금 기본 자리로 바꿔 쓴다. */
        private final List<NpcPosition> oldDefaults;
        private NpcPosition at;

        Spot(String key, NpcPosition fallback, boolean sea, NpcPosition... oldDefaults) {
            this.key = key;
            this.fallback = fallback;
            this.sea = sea;
            this.oldDefaults = List.of(oldDefaults);
            this.at = fallback;
        }

        void load() {
            at = PlaceConfig.get(key, fallback);
            // 0.9.19 의 도착 방향(-164)처럼 예전 기본값이 설정에 남아 있으면 지금 기본값으로(10-24 사용자 "패치로 때워")
            if (oldDefaults.stream().anyMatch(old -> same(old, at))) {
                at = fallback;
                PlaceConfig.set(key, fallback);
            }
        }

        private static boolean same(NpcPosition a, NpcPosition b) {
            return Math.abs(a.x() - b.x()) < 0.01 && Math.abs(a.y() - b.y()) < 0.01 && Math.abs(a.z() - b.z()) < 0.01
                    && Math.abs(a.yaw() - b.yaw()) < 0.01;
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
