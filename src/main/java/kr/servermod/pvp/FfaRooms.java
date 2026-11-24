package kr.servermod.pvp;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import kr.servermod.ServerMod;
import kr.servermod.gui.Sounds;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.storage.LevelData;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 난투 방(10-14 사용자: "들어가기" 대신 "방을 만들어 두고 사람이 들어오면 자동으로 시작, 만들 때 스폰으로 돌아갈지 시작 직전
 * 자리로 돌아갈지 고르는 창" → 10-15 "참여하는 사람도 정해야 함" — 돌아갈 곳은 사람마다). 방은 대결장 관리인 창에서 만들고
 * 들어간다 — 기다리는 동안은 제자리에 있고, 시작할 때 다 같이 난투장으로 간다.
 *
 * <ul>
 *   <li>인원 {@link #SIZES} 중 하나(10-15 8명 뺌). 2명 이상 모이면 {@link #WAIT_MS} 뒤 시작 — 꽉 차도 기다린다(10-15 "꽉 차면 바로" 뺌)</li>
 *   <li>난투장은 하나 — 경기 중이면 다음 방은 차례를 기다린다(먼저 만든 방부터)</li>
 *   <li>들어가면 3초 시작 신호, 쓰러지면 끝나면 돌아갈 곳으로(스폰 / 시작 직전 자리), 마지막 한 사람이 이긴다
 *       (+{@link #LAST_BONUS}). {@link #MATCH_MS} 이 지나면 무승부</li>
 *   <li>귀퉁이 금 블록 3초 = 기권하고 나가기, 나가거나 대결장 월드를 벗어나도 기권</li>
 * </ul>
 * 방과 경기는 서버 메모리에만 있다(서버가 꺼지면 사라짐 — 돌아갈 곳은 DB 에 있어 다음 접속 때 보낸다).
 */
public final class FfaRooms {

    public static final int[] SIZES = {2, 4};
    public static final long WAIT_MS = 10_000L;
    public static final long MATCH_MS = 5 * 60_000L;
    public static final int LAST_BONUS = 5;

    /** 방에 든 사람 하나 — 끝나면 돌아갈 곳은 사람마다 고른다. */
    public record Member(String name, boolean toSpawn) {
    }

    /** 기다리는 방. */
    public static final class Room {

        final int id;
        UUID owner;
        String ownerName;
        final int capacity;
        final Map<UUID, Member> members = new LinkedHashMap<>();
        /** 2명 이상이 된 시각(0 이면 아직 모이는 중). */
        long readyAt;

        Room(int id, ServerPlayer owner, int capacity, boolean toSpawn) {
            this.id = id;
            this.owner = owner.getUUID();
            this.ownerName = owner.getName().getString();
            this.capacity = capacity;
            members.put(owner.getUUID(), new Member(ownerName, toSpawn));
        }

        public int id() {
            return id;
        }

        public String ownerName() {
            return ownerName;
        }

        public int capacity() {
            return capacity;
        }

        /** 이 사람이 고른 돌아갈 곳(방에 없으면 false). */
        public boolean toSpawn(UUID id) {
            Member member = members.get(id);
            return member != null && member.toSpawn();
        }

        public int size() {
            return members.size();
        }

        public boolean has(UUID id) {
            return members.containsKey(id);
        }

        /** 시작까지 남은 시간(모이는 중이면 -1). */
        public long msLeft(long now) {
            return readyAt == 0 ? -1 : Math.max(0, readyAt + WAIT_MS - now);
        }
    }

    /** 진행 중인 경기 — 난투장 하나. */
    public static final class Match {

        final Room room;
        final Set<UUID> alive = new LinkedHashSet<>();
        final Map<UUID, String> names = new LinkedHashMap<>();
        final Map<UUID, Boolean> toSpawn = new LinkedHashMap<>();
        long startsAt;
        long endsAt;
        int shown = 4;

        Match(Room room, long now) {
            this.room = room;
            this.startsAt = now + PvpManager.COUNTDOWN_MS;
            this.endsAt = startsAt + MATCH_MS;
        }

        public boolean fighting(long now) {
            return now >= startsAt;
        }

        public boolean alive(UUID id) {
            return alive.contains(id);
        }

        public int aliveCount() {
            return alive.size();
        }

        public Room room() {
            return room;
        }
    }

    private final PvpManager pvp;
    private final List<Room> rooms = new ArrayList<>();
    private Match match;
    private int nextId = 1;
    private Runnable onChange = () -> {
    };

    FfaRooms(PvpManager pvp) {
        this.pvp = pvp;
    }

    /** 방 · 경기가 바뀌면(창을 연 사람에게 새로 보낸다). */
    public void onChange(Runnable listener) {
        this.onChange = listener;
    }

    public List<Room> rooms() {
        return List.copyOf(rooms);
    }

    public Match match() {
        return match;
    }

    public Room roomOf(UUID id) {
        for (Room room : rooms) {
            if (room.has(id)) {
                return room;
            }
        }
        return null;
    }

    public boolean inMatch(UUID id) {
        return match != null && match.alive(id);
    }

    // =========================
    // 만들기 · 들어가기 · 나가기
    // =========================

    public enum Result { OK, IN_ROOM, IN_DUEL, IN_MATCH, NO_ROOM, FULL, STARTED, BAD, NO_WORLD }

    public Result create(ServerPlayer player, int capacity, boolean toSpawn) {

        Result blocked = blocked(player);
        if (blocked != Result.OK) {
            return blocked;
        }
        if (roomOf(player.getUUID()) != null) {
            return Result.IN_ROOM;
        }
        boolean known = false;
        for (int size : SIZES) {
            known |= size == capacity;
        }
        if (!known) {
            return Result.BAD;
        }

        rooms.add(new Room(nextId++, player, capacity, toSpawn));
        ServerMod.LOGGER.info("난투 방 만듦: {} ({}명)", player.getName().getString(), capacity);
        onChange.run();
        return Result.OK;
    }

    public Result join(ServerPlayer player, int roomId, boolean toSpawn) {

        Result blocked = blocked(player);
        if (blocked != Result.OK) {
            return blocked;
        }

        Room target = null;
        for (Room room : rooms) {
            if (room.id == roomId) {
                target = room;
            }
        }
        if (target == null) {
            return Result.NO_ROOM;
        }
        if (target.has(player.getUUID())) {
            return Result.IN_ROOM;
        }
        if (target.size() >= target.capacity) {
            return Result.FULL;
        }

        // 다른 방에 있었으면 거기서 나와 옮긴다
        Room old = roomOf(player.getUUID());
        if (old != null) {
            remove(old, player.getUUID());
        }
        target.members.put(player.getUUID(), new Member(player.getName().getString(), toSpawn));
        onChange.run();
        return Result.OK;
    }

    /** 기다리던 방에서 나간다. 나갔으면 true. */
    public boolean leave(ServerPlayer player) {
        Room room = roomOf(player.getUUID());
        if (room == null) {
            return false;
        }
        remove(room, player.getUUID());
        onChange.run();
        return true;
    }

    private Result blocked(ServerPlayer player) {
        if (pvp.level() == null) {
            return Result.NO_WORLD;
        }
        if (pvp.duelOf(player.getUUID()) != null) {
            return Result.IN_DUEL;
        }
        // 시즌패스 부지(1.5.0) — 부지 물건을 든 채 대결장으로 가는 길이 된다
        if (kr.servermod.plot.PlotManager.busy(player)) {
            return Result.BAD;
        }
        if (inMatch(player.getUUID())) {
            return Result.IN_MATCH;
        }
        return Result.OK;
    }

    /** 방에서 한 사람을 뺀다 — 방장이면 다음 사람이 방장, 아무도 없으면 방이 사라진다. */
    private void remove(Room room, UUID id) {
        room.members.remove(id);
        if (room.members.isEmpty()) {
            rooms.remove(room);
            return;
        }
        if (room.owner.equals(id)) {
            Map.Entry<UUID, Member> next = room.members.entrySet().iterator().next();
            room.owner = next.getKey();
            room.ownerName = next.getValue().name();
        }
    }

    /** 결투를 시작하거나 나간 사람은 기다리던 방에서 뺀다. */
    void forget(UUID id) {
        Room room = roomOf(id);
        if (room != null) {
            remove(room, id);
            onChange.run();
        }
    }

    // =========================
    // 틱 — 시작 · 시작 신호 · 끝
    // =========================

    void tick(MinecraftServer server, long now) {

        boolean changed = false;

        // 나간 사람은 방에서 빼고, 2명 이상이 된 때를 적는다
        for (Room room : List.copyOf(rooms)) {
            for (UUID id : List.copyOf(room.members.keySet())) {
                if (server.getPlayerList().getPlayer(id) == null) {
                    remove(room, id);
                    changed = true;
                }
            }
            if (!rooms.contains(room)) {
                continue;
            }
            if (room.size() >= 2 && room.readyAt == 0) {
                room.readyAt = now;
                changed = true;
            } else if (room.size() < 2 && room.readyAt != 0) {
                room.readyAt = 0;
                changed = true;
            }
        }

        if (match == null) {
            for (Room room : rooms) {
                if (room.size() >= 2 && now >= room.readyAt + WAIT_MS) {
                    start(server, room, now);
                    changed = true;
                    break;
                }
            }
        } else {
            tickMatch(server, now);
        }

        if (changed) {
            onChange.run();
        }
    }

    private void start(MinecraftServer server, Room room, long now) {

        rooms.remove(room);
        ServerLevel arena = pvp.level();
        Match next = new Match(room, now);
        LevelData.RespawnData spawn = server.overworld().getRespawnData();
        PvpManager.Spot spawnSpot = new PvpManager.Spot(spawn.dimension(), Vec3.atBottomCenterOf(spawn.pos()), spawn.yaw());

        int index = 0;
        for (Map.Entry<UUID, Member> member : room.members.entrySet()) {

            ServerPlayer player = server.getPlayerList().getPlayer(member.getKey());

            if (player == null || pvp.duelOf(member.getKey()) != null) {
                continue;
            }

            // 끝나면 돌아갈 곳 — 그 사람이 방을 만들거나 들어갈 때 고른 대로
            boolean home = member.getValue().toSpawn();
            if (home) {
                pvp.remember(player, spawnSpot);
            } else if (!PvpArena.inWorld(player.level())) {
                pvp.remember(player);
            }
            pvp.entered(player);

            int corner = index % 4;
            Vec3 at = PvpArena.ffaSpawn(corner).add(index / 4 == 0 ? 0 : (corner & 1) == 0 ? 2 : -2, 0, 0);
            index++;
            PvpManager.teleport(player, arena, at, PvpArena.ffaSpawnYaw(corner));
            player.sendSystemMessage(PvpManager.prefix("난투장").append(Component.literal(room.size() + "명 난투가 3초 뒤 시작합니다. "
                    + "마지막까지 남으면 이깁니다. 끝나면 " + (home ? "스폰으로" : "시작 직전 자리로") + " 돌아갑니다")
                    .withStyle(ChatFormatting.WHITE)));
            next.alive.add(member.getKey());
            next.names.put(member.getKey(), member.getValue().name());
            next.toSpawn.put(member.getKey(), home);
        }

        if (next.alive.size() < 2) {
            // 결투 등으로 빠져 혼자 남았으면 시작하지 않고 돌려보낸다
            for (UUID id : next.alive) {
                ServerPlayer player = server.getPlayerList().getPlayer(id);
                if (player != null) {
                    pvp.sendBack(player);
                }
            }
            return;
        }

        match = next;
        ServerMod.LOGGER.info("난투 시작: {}명 ({}의 방)", next.alive.size(), room.ownerName);
    }

    private void tickMatch(MinecraftServer server, long now) {

        Match current = match;

        // 3 · 2 · 1 · 시작
        int left = (int) Math.ceil((current.startsAt - now) / 1000.0);
        if (left < current.shown && current.shown > 0) {
            current.shown = Math.max(0, left);
            for (UUID id : current.alive) {
                ServerPlayer player = server.getPlayerList().getPlayer(id);
                if (player != null) {
                    PvpManager.title(player, current.shown > 0
                            ? Component.literal(String.valueOf(current.shown)).withStyle(ChatFormatting.YELLOW)
                            : Component.literal("시작!").withStyle(ChatFormatting.RED));
                    player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                            current.shown > 0 ? SoundEvents.NOTE_BLOCK_HAT.value() : SoundEvents.NOTE_BLOCK_BELL.value(),
                            SoundSource.PLAYERS, 1.0F, current.shown > 0 ? 1.0F : 1.5F);
                }
            }
        }

        // 나갔거나 대결장 월드를 벗어난 사람은 기권
        for (UUID id : List.copyOf(current.alive)) {
            ServerPlayer player = server.getPlayerList().getPlayer(id);
            if (player == null || !PvpArena.inWorld(player.level())) {
                current.alive.remove(id);
            }
        }

        if (current.alive.size() <= 1) {
            end(server, current.alive.isEmpty() ? null : current.alive.iterator().next());
        } else if (now >= current.endsAt) {
            end(server, null);
        }
    }

    /** 경기에서 쓰러졌을 때(PvpManager.rescue) — 돌아갈 곳으로 보내고, 한 사람만 남으면 끝. */
    void knockedOut(ServerPlayer victim) {
        if (match == null) {
            return;
        }
        match.alive.remove(victim.getUUID());
        pvp.sendBack(victim);
        onChange.run();
    }

    /** 금 블록으로 기권하고 나감. */
    void forfeit(ServerPlayer player) {
        if (match == null || !match.alive.remove(player.getUUID())) {
            return;
        }
        player.sendSystemMessage(PvpManager.prefix("난투장").append(Component.literal("기권하고 나왔습니다")
                .withStyle(ChatFormatting.WHITE)));
        pvp.sendBack(player);
        onChange.run();
    }

    private void end(MinecraftServer server, UUID winner) {

        Match ended = match;
        match = null;

        // 쏜 화살은 난투장에 꽂힌 채 남지 않게(10-24)
        ServerLevel arena = server.getLevel(PvpArena.KEY);
        if (arena != null) {
            arena.getEntitiesOfClass(AbstractArrow.class, new AABB(PvpArena.OX - PvpArena.FFA_R - 2, PvpArena.FLOOR_Y - 2,
                    PvpArena.OZ - PvpArena.FFA_R - 2, PvpArena.OX + PvpArena.FFA_R + 3, PvpArena.FLOOR_Y + 20,
                    PvpArena.OZ + PvpArena.FFA_R + 3)).forEach(Entity::discard);
        }

        for (UUID id : List.copyOf(ended.alive)) {
            ServerPlayer player = server.getPlayerList().getPlayer(id);
            if (player == null) {
                continue;
            }
            if (id.equals(winner)) {
                pvp.record(id, player.getName().getString(), LAST_BONUS, 0, 0, 0, 0);
                player.sendSystemMessage(PvpManager.prefix("난투장").append(Component.literal("마지막까지 남아 이겼습니다! ")
                        .withStyle(ChatFormatting.WHITE)).append(Component.literal("PVP 코인 +" + LAST_BONUS)
                        .withStyle(ChatFormatting.GOLD)));
                Sounds.achievement(player);
            } else {
                player.sendSystemMessage(PvpManager.prefix("난투장").append(Component.literal("5분이 지나 무승부입니다")
                        .withStyle(ChatFormatting.WHITE)));
            }
            pvp.sendBack(player);
        }

        ServerMod.LOGGER.info("난투 끝: {}", winner == null ? "무승부" : ended.names.get(winner) + " 승");
        onChange.run();
    }

    /** 서버가 꺼질 때 — 경기 중인 사람은 돌아갈 곳으로. */
    void stop(MinecraftServer server) {
        if (match == null) {
            return;
        }
        for (UUID id : List.copyOf(match.alive)) {
            ServerPlayer player = server.getPlayerList().getPlayer(id);
            if (player != null) {
                pvp.sendBack(player);
            }
        }
        match = null;
        rooms.clear();
    }

    /** 시험용 — {@code joiner} 가 지금 방(그 사람이 방장인 방은 아니고 마지막에 만든 방)에 들어가고 바로 시작 · 시작 신호 없이. */
    public void startNowAfter(MinecraftServer server, ServerPlayer joiner) {
        Room last = rooms.getLast();
        join(joiner, last.id, false);
        startNow(server, last.id, true);
    }

    /** 시험용 — 진행 중인 경기의 시작 신호를 건너뛴다. */
    public void skipCountdown() {
        if (match != null) {
            match.startsAt = System.currentTimeMillis();
            match.shown = 0;
        }
    }

    /** 시험용 — 기다리지 않고 바로 시작({@code skipCountdown} 이면 시작 신호도 없이). */
    public void startNow(MinecraftServer server, int roomId, boolean skipCountdown) {
        for (Room room : rooms) {
            if (room.id == roomId) {
                start(server, room, System.currentTimeMillis());
                if (match != null && skipCountdown) {
                    match.startsAt = System.currentTimeMillis();
                    match.endsAt = match.startsAt + MATCH_MS;
                    match.shown = 0;
                }
                onChange.run();
                return;
            }
        }
    }
}
