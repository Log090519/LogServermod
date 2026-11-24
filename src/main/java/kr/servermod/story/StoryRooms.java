package kr.servermod.story;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 원정 멀티 방(10-29 사용자: "결투장 보면은 방을 만들잖아 — NNN의 M장 파티 - (난이도), 2인 ~ 4인"). 서버 메모리에만 있다
 * (결투장 난투 방과 같음 — 서버가 꺼지면 사라지고, 판에 들어가 있던 사람은 각자 혼자 이어 하기).
 *
 * <ul>
 *   <li>방장의 지금 장 · 방장이 고른 난이도로 만든다. 그 장이 지금 할 장인 사람만 들어온다</li>
 *   <li>방장이 「시작」(2명 이상) → 방 사람마다 모험 모드 확인 창 → {@link #CONFIRM_MS} 안에 확인한 사람들로 한 판</li>
 *   <li>방장이 나가면 다음 사람이 방장, 아무도 없으면 방이 없어진다</li>
 * </ul>
 */
public final class StoryRooms {

    public static final int MIN = 2;
    public static final int MAX = 4;
    static final long CONFIRM_MS = 30_000L;

    public static final class Room {

        final int id;
        UUID owner;
        final int chapter;
        final Difficulty difficulty;
        /** 방 이름에 난이도를 붙이는지 — 난이도 없는 장(프롤로그)이면 false. */
        final boolean labeled;
        /** 들어온 순서대로 — 이름. */
        final Map<UUID, String> members = new LinkedHashMap<>();
        /** 시작을 누른 뒤 확인한 사람(시작 전이면 null). */
        Set<UUID> confirmed;
        long deadline;

        Room(int id, ServerPlayer owner, int chapter, Difficulty difficulty, boolean labeled) {
            this.id = id;
            this.owner = owner.getUUID();
            this.chapter = chapter;
            this.difficulty = difficulty;
            this.labeled = labeled;
            members.put(owner.getUUID(), owner.getName().getString());
        }

        public String name() {
            return members.get(owner) + "의 " + StoryChapter.label(chapter) + " 파티" + (labeled ? " - " + difficulty.label : "");
        }

        public int id() {
            return id;
        }

        /** 시험용 — 들어온 사람(이름). */
        public Map<UUID, String> members() {
            return Map.copyOf(members);
        }

        public boolean starting() {
            return confirmed != null;
        }

        public int size() {
            return members.size();
        }
    }

    private final StoryManager story;
    private final Map<Integer, Room> rooms = new LinkedHashMap<>();
    private int nextId = 1;

    StoryRooms(StoryManager story) {
        this.story = story;
    }

    public List<Room> all() {
        return new ArrayList<>(rooms.values());
    }

    public Room roomOf(UUID id) {
        for (Room room : rooms.values()) {
            if (room.members.containsKey(id)) {
                return room;
            }
        }
        return null;
    }

    void clear() {
        rooms.clear();
    }

    /** 방 만들기 — 안 되면 그 까닭, 되면 null. */
    String create(ServerPlayer owner, Difficulty difficulty) {
        String why = canGo(owner);
        if (why != null) {
            return why;
        }
        StoryChapter chapter = story.chapterFor(owner);
        Room room = new Room(nextId++, owner, chapter.number(), chapter.difficulty() ? difficulty : Difficulty.NORMAL, chapter.difficulty());
        rooms.put(room.id, room);
        return null;
    }

    String join(ServerPlayer player, int id) {
        Room room = rooms.get(id);
        if (room == null) {
            return "없어진 방입니다";
        }
        String why = canGo(player);
        if (why != null) {
            return why;
        }
        if (room.starting()) {
            return "이미 시작한 방입니다";
        }
        if (room.size() >= MAX) {
            return "꽉 찬 방입니다";
        }
        if (story.chapterFor(player).number() != room.chapter) {
            return "지금 할 장이 다릅니다(" + StoryChapter.label(room.chapter) + " 방)";
        }
        room.members.put(player.getUUID(), player.getName().getString());
        return null;
    }

    /** 들어갈 수 있는 사람인지 — 할 장이 있고 · 스토리 모드가 아니고 · 다른 방이 아님. */
    private String canGo(ServerPlayer player) {
        if (StoryMode.active(player)) {
            return "이미 원정 중입니다";
        }
        if (roomOf(player.getUUID()) != null) {
            return "이미 방에 들어가 있습니다";
        }
        if (story.chapterFor(player) == null) {
            return "지금 할 이야기가 없습니다";
        }
        if (!story.unlocked(player)) {
            return StoryManager.LOCKED_TEXT;
        }
        return null;
    }

    void leave(UUID id) {
        Room room = roomOf(id);
        if (room == null) {
            return;
        }
        room.members.remove(id);
        if (room.confirmed != null) {
            room.confirmed.remove(id);
        }
        if (room.members.isEmpty()) {
            rooms.remove(room.id);
        } else if (room.owner.equals(id)) {
            room.owner = room.members.keySet().iterator().next();
        }
    }

    /** 방장이 시작 — 방 사람마다 확인을 받는다. 안 되면 그 까닭. */
    String start(ServerPlayer owner) {
        Room room = roomOf(owner.getUUID());
        if (room == null || !room.owner.equals(owner.getUUID())) {
            return "방장만 시작할 수 있습니다";
        }
        if (room.starting()) {
            return "이미 시작했습니다";
        }
        if (room.size() < MIN) {
            return MIN + "명 이상 모여야 시작합니다";
        }
        room.confirmed = new LinkedHashSet<>();
        room.deadline = System.currentTimeMillis() + CONFIRM_MS;
        return null;
    }

    /** 시작 확인 — 빠지면 방에서도 나간다. 모두 확인하면 바로 출발. */
    void confirm(ServerPlayer player, boolean yes) {
        Room room = roomOf(player.getUUID());
        if (room == null || !room.starting()) {
            return;
        }
        if (!yes) {
            leave(player.getUUID());
            player.sendSystemMessage(Component.literal("원정 파티에서 빠졌습니다.").withStyle(ChatFormatting.GRAY));
        } else {
            room.confirmed.add(player.getUUID());
        }
        if (rooms.containsKey(room.id) && room.confirmed.containsAll(room.members.keySet())) {
            launch(room);
        }
    }

    /** 확인 시간이 지난 방 — 확인한 사람들로 출발(아무도 없으면 방을 시작 전으로). */
    void tick(MinecraftServer server) {
        long now = System.currentTimeMillis();
        for (Room room : List.copyOf(rooms.values())) {
            if (room.starting() && now >= room.deadline) {
                if (room.confirmed.isEmpty()) {
                    room.confirmed = null;
                } else {
                    for (UUID id : List.copyOf(room.members.keySet())) {
                        if (!room.confirmed.contains(id)) {
                            leave(id);
                        }
                    }
                    launch(room);
                }
            }
        }
    }

    private void launch(Room room) {
        rooms.remove(room.id);
        List<ServerPlayer> going = new ArrayList<>();
        for (UUID id : room.confirmed) {
            ServerPlayer player = story.mode().find(id);
            if (player != null) {
                going.add(player);
            }
        }
        if (!going.isEmpty()) {
            story.mode().enter(going, room.chapter, room.difficulty, true);
        }
    }
}
