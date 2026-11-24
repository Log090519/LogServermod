package kr.servermod.story;

import io.netty.buffer.ByteBuf;
import kr.servermod.ServerMod;
import kr.servermod.gui.Sounds;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 원정대장 창 — 서버 쪽(10-29 사용자). 모양은 클라이언트 {@code StoryScreen}.
 *
 * <ul>
 *   <li>{@link #GATE}: 마을 원정대장 — 싱글/멀티 · 난이도 4단계 · 시작(싱글은 창 안에서 모험 모드 확인을 한 번 더 받고 보낸다) /
 *       멀티는 방 목록 · 만들기 · 들어가기 · 나가기 · 방장 시작</li>
 *   <li>{@link #CONFIRM}: 방장이 시작함 — 방 사람마다 "스토리 모드로 바뀝니다" 확인(빠지면 방에서 나감)</li>
 *   <li>{@link #EXIT}: 설산 원정대장 — "본 월드로 돌아갈까요? 진행은 남아요"</li>
 * </ul>
 * 다른 새 창과 같은 규칙: 열 때마다 창 번호를 새로 주고 지난 창의 누름은 버린다. 원정대장 창 누름은 연 자리에서 {@link #REACH} 안에서만.
 * 누름이 된 때는 서버가 딸깍을 내지 않는다(클라이언트가 이미 냄).
 */
public final class StoryWindow {

    public static final int GATE = 0;
    public static final int CONFIRM = 1;
    public static final int EXIT = 2;

    static final double REACH = 8.0;

    private record Session(int id, int mode, Vec3 origin) {
    }

    private static final Map<UUID, Session> SESSIONS = new HashMap<>();
    private static int nextId = 1;

    private static StoryManager story;

    private StoryWindow() {
    }

    public static void init(StoryManager manager) {
        story = manager;
    }

    /** 마을 원정대장 우클릭. 우리 모드가 없는 클라이언트면 안내만. */
    public static boolean open(ServerPlayer player, StoryManager manager) {
        story = manager;
        return send(player, GATE, "", false, true);
    }

    /** 설산 원정대장 우클릭(이야기 목표가 아닐 때). */
    public static boolean openExit(ServerPlayer player) {
        return send(player, EXIT, "", false, true);
    }

    private static boolean send(ServerPlayer player, int mode, String note, boolean good, boolean open) {
        if (!ServerPlayNetworking.canSend(player, Payload.TYPE)) {
            player.sendSystemMessage(Component.literal("원정은 서버 모드팩으로 접속해야 할 수 있습니다.").withStyle(ChatFormatting.GRAY));
            return false;
        }
        if (open) {
            if (player.containerMenu != player.inventoryMenu) {
                player.closeContainer();
            }
            begin(player, mode);
            Sounds.click(player);
        }
        Session session = SESSIONS.get(player.getUUID());
        if (session == null) {
            return false;
        }
        ServerPlayNetworking.send(player, payload(player, session.id(), mode, open, note, good));
        return true;
    }

    /** 창을 연 것으로 적고 창 번호를 돌려준다. 시험은 신호 없이 여기부터 부른다. */
    public static int begin(ServerPlayer player, int mode) {
        int id = nextId++;
        SESSIONS.put(player.getUUID(), new Session(id, mode, player.position()));
        return id;
    }

    public static void forget(ServerPlayer player) {
        SESSIONS.remove(player.getUUID());
    }

    /** 창에 보일 것. */
    public static Payload payload(ServerPlayer player, int session, int mode, boolean open, String note, boolean good) {

        StoryChapter chapter = story.chapterFor(player);
        String line;
        if (chapter != null) {
            line = chapter.label() + " · " + chapter.title();
        } else {
            StoryChapter next = story.nextLockedFor(player.getUUID());
            line = next == null ? "지금 할 이야기가 없습니다" : "다음 이야기는 " + next.opens().getMonthValue() + "월 " + next.opens().getDayOfMonth() + "일";
        }

        StoryRooms.Room mine = story.rooms().roomOf(player.getUUID());
        List<RoomEntry> rooms = new ArrayList<>();
        for (StoryRooms.Room room : story.rooms().all()) {
            boolean joinable = mine == null && !room.starting() && room.size() < StoryRooms.MAX && chapter != null
                    && chapter.number() == room.chapter;
            rooms.add(new RoomEntry(room.id, room.name(), room.size(), StoryRooms.MAX, joinable, room == mine, room.starting()));
        }
        long msLeft = mine != null && mine.starting() ? Math.max(0, mine.deadline - System.currentTimeMillis()) : 0;
        // -1 = 이 장은 난이도 없음(프롤로그) — 창이 난이도 칸을 숨긴다
        int difficulty = chapter != null && !chapter.difficulty() ? -1
                : mine != null ? mine.difficulty.ordinal() : Difficulty.NORMAL.ordinal();
        boolean unlocked = story.unlocked(player);
        boolean canGo = chapter != null && !StoryMode.active(player) && unlocked;
        if (!unlocked && mode == GATE && (note == null || note.isEmpty())) {
            note = StoryManager.LOCKED_TEXT;
            good = false;
        }

        // 장 선택 목록(10-31 사용자 그림) — 고르는 건 창에서만, 시작은 늘 지금 장(chapter)
        List<ChapterEntry> chapters = new ArrayList<>();
        for (StoryChapter each : story.chapters()) {
            int state = story.done(player.getUUID(), each.number()) ? ChapterEntry.DONE
                    : chapter != null && each.number() == chapter.number() ? ChapterEntry.NOW
                    : !story.isOpen(each) ? ChapterEntry.LOCKED : ChapterEntry.LATER;
            chapters.add(new ChapterEntry(each.number(), each.label(), each.title(), state, each.opens().getMonthValue(),
                    each.opens().getDayOfMonth(), each.summary()));
        }
        return new Payload(session, mode, open, line, canGo, difficulty, rooms, mine == null ? -1 : mine.id,
                mine != null && mine.owner.equals(player.getUUID()), msLeft, note, good, chapters);
    }

    /** 클라이언트가 누른 것. 서버 스레드에서 돈다. */
    public static void handle(ServerPlayer player, Action action) {

        Session session = SESSIONS.get(player.getUUID());
        if (session == null || session.id() != action.session() || story == null) {
            return;
        }
        if (action.action() == Action.CLOSE) {
            SESSIONS.remove(player.getUUID());
            // 확인 창을 그냥 닫으면 빠지는 것으로
            if (session.mode() == CONFIRM) {
                story.rooms().confirm(player, false);
                refreshAll();
            }
            return;
        }
        if (session.mode() == GATE && player.position().distanceTo(session.origin()) > REACH) {
            SESSIONS.remove(player.getUUID());
            return;
        }

        String why = null;
        switch (action.action()) {
            case Action.START -> {
                if (story.rooms().roomOf(player.getUUID()) != null) {
                    why = "방에 들어가 있으면 혼자 시작할 수 없습니다";
                } else if (StoryMode.active(player)) {
                    why = "이미 원정 중입니다";
                } else if (story.chapterFor(player) == null) {
                    why = "지금 할 이야기가 없습니다";
                } else if (!story.unlocked(player)) {
                    why = StoryManager.LOCKED_TEXT;
                } else {
                    // 못 열면 StoryMode 가 채팅으로 알린다
                    SESSIONS.remove(player.getUUID());
                    story.mode().enter(List.of(player), story.chapterFor(player).number(), Difficulty.of(action.value()), false);
                    return;
                }
            }
            case Action.CREATE -> why = story.rooms().create(player, Difficulty.of(action.value()));
            case Action.JOIN -> why = story.rooms().join(player, action.value());
            case Action.LEAVE -> story.rooms().leave(player.getUUID());
            case Action.ROOM_START -> {
                why = story.rooms().start(player);
                if (why == null) {
                    StoryRooms.Room room = story.rooms().roomOf(player.getUUID());
                    for (UUID id : List.copyOf(room.members.keySet())) {
                        ServerPlayer member = story.server().getPlayerList().getPlayer(id);
                        if (member != null) {
                            send(member, CONFIRM, "", false, true);
                        }
                    }
                    return;
                }
            }
            case Action.CONFIRM -> {
                SESSIONS.remove(player.getUUID());
                story.rooms().confirm(player, action.value() == 1);
                refreshAll();
                return;
            }
            case Action.EXIT -> {
                SESSIONS.remove(player.getUUID());
                if (StoryMode.active(player)) {
                    story.mode().exit(player, StoryMode.Reason.LEFT);
                }
                return;
            }
            default -> {
                return;
            }
        }

        if (why != null) {
            Sounds.deny(player);
            send(player, session.mode(), why, false, false);
        } else {
            refreshAll();
        }
    }

    /** 방이 바뀌면 열려 있는 원정대장 창 모두 새로. */
    static void refreshAll() {
        if (story == null || story.server() == null) {
            return;
        }
        for (Map.Entry<UUID, Session> each : Map.copyOf(SESSIONS).entrySet()) {
            ServerPlayer player = story.server().getPlayerList().getPlayer(each.getKey());
            if (player != null && each.getValue().mode() == GATE) {
                ServerPlayNetworking.send(player, payload(player, each.getValue().id(), GATE, false, "", false));
            }
        }
    }

    // =========================
    // 신호
    // =========================

    /** 방 한 줄. */
    public record RoomEntry(int id, String name, int size, int capacity, boolean joinable, boolean mine, boolean starting) {
    }

    /** 장 선택 목록 한 줄 — state: 끝냄 · 지금(시작할 수 있는 장) · 앞 장을 먼저 · 아직 안 열림(month/day 에 열림). summary = 줄거리. */
    public record ChapterEntry(int number, String label, String title, int state, int month, int day, String summary) {

        public static final int DONE = 0;
        public static final int NOW = 1;
        public static final int LATER = 2;
        public static final int LOCKED = 3;
    }

    /**
     * 서버 → 클라이언트: 원정대장 창. {@code open} 이면 새로 열고 아니면 열린 창의 값만 바꾼다. {@code line} = 지금 장(없으면 다음 장 날),
     * {@code canGo} = 시작 · 방 만들기가 되는지, {@code difficulty} = 내 방의 난이도(없으면 보통), {@code msLeft} = 내 방 확인 남은 시간.
     */
    public record Payload(int session, int mode, boolean open, String line, boolean canGo, int difficulty, List<RoomEntry> rooms,
                          int myRoom, boolean owner, long msLeft, String note, boolean good, List<ChapterEntry> chapters)
            implements CustomPacketPayload {

        public static final Type<Payload> TYPE =
                new Type<>(Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "story_window"));

        public static final StreamCodec<ByteBuf, Payload> CODEC = StreamCodec.of((buf, payload) -> payload.write(buf), Payload::read);

        private void write(ByteBuf buf) {
            ByteBufCodecs.VAR_INT.encode(buf, session);
            ByteBufCodecs.VAR_INT.encode(buf, mode);
            ByteBufCodecs.BOOL.encode(buf, open);
            ByteBufCodecs.STRING_UTF8.encode(buf, line);
            ByteBufCodecs.BOOL.encode(buf, canGo);
            ByteBufCodecs.VAR_INT.encode(buf, difficulty);
            ByteBufCodecs.VAR_INT.encode(buf, rooms.size());
            for (RoomEntry room : rooms) {
                ByteBufCodecs.VAR_INT.encode(buf, room.id());
                ByteBufCodecs.STRING_UTF8.encode(buf, room.name());
                ByteBufCodecs.VAR_INT.encode(buf, room.size());
                ByteBufCodecs.VAR_INT.encode(buf, room.capacity());
                ByteBufCodecs.BOOL.encode(buf, room.joinable());
                ByteBufCodecs.BOOL.encode(buf, room.mine());
                ByteBufCodecs.BOOL.encode(buf, room.starting());
            }
            ByteBufCodecs.VAR_INT.encode(buf, myRoom);
            ByteBufCodecs.BOOL.encode(buf, owner);
            ByteBufCodecs.VAR_LONG.encode(buf, msLeft);
            ByteBufCodecs.STRING_UTF8.encode(buf, note);
            ByteBufCodecs.BOOL.encode(buf, good);
            ByteBufCodecs.VAR_INT.encode(buf, chapters.size());
            for (ChapterEntry chapter : chapters) {
                ByteBufCodecs.VAR_INT.encode(buf, chapter.number());
                ByteBufCodecs.STRING_UTF8.encode(buf, chapter.label());
                ByteBufCodecs.STRING_UTF8.encode(buf, chapter.title());
                ByteBufCodecs.VAR_INT.encode(buf, chapter.state());
                ByteBufCodecs.VAR_INT.encode(buf, chapter.month());
                ByteBufCodecs.VAR_INT.encode(buf, chapter.day());
                ByteBufCodecs.STRING_UTF8.encode(buf, chapter.summary());
            }
        }

        private static Payload read(ByteBuf buf) {
            int session = ByteBufCodecs.VAR_INT.decode(buf);
            int mode = ByteBufCodecs.VAR_INT.decode(buf);
            boolean open = ByteBufCodecs.BOOL.decode(buf);
            String line = ByteBufCodecs.STRING_UTF8.decode(buf);
            boolean canGo = ByteBufCodecs.BOOL.decode(buf);
            int difficulty = ByteBufCodecs.VAR_INT.decode(buf);
            int count = ByteBufCodecs.VAR_INT.decode(buf);
            List<RoomEntry> rooms = new ArrayList<>(Math.min(count, 64));
            for (int i = 0; i < count; i++) {
                rooms.add(new RoomEntry(ByteBufCodecs.VAR_INT.decode(buf), ByteBufCodecs.STRING_UTF8.decode(buf),
                        ByteBufCodecs.VAR_INT.decode(buf), ByteBufCodecs.VAR_INT.decode(buf), ByteBufCodecs.BOOL.decode(buf),
                        ByteBufCodecs.BOOL.decode(buf), ByteBufCodecs.BOOL.decode(buf)));
            }
            int myRoom = ByteBufCodecs.VAR_INT.decode(buf);
            boolean owner = ByteBufCodecs.BOOL.decode(buf);
            long msLeft = ByteBufCodecs.VAR_LONG.decode(buf);
            String note = ByteBufCodecs.STRING_UTF8.decode(buf);
            boolean good = ByteBufCodecs.BOOL.decode(buf);
            int chapterCount = ByteBufCodecs.VAR_INT.decode(buf);
            List<ChapterEntry> chapters = new ArrayList<>(Math.min(chapterCount, 32));
            for (int i = 0; i < chapterCount; i++) {
                chapters.add(new ChapterEntry(ByteBufCodecs.VAR_INT.decode(buf), ByteBufCodecs.STRING_UTF8.decode(buf),
                        ByteBufCodecs.STRING_UTF8.decode(buf), ByteBufCodecs.VAR_INT.decode(buf), ByteBufCodecs.VAR_INT.decode(buf),
                        ByteBufCodecs.VAR_INT.decode(buf), ByteBufCodecs.STRING_UTF8.decode(buf)));
            }
            return new Payload(session, mode, open, line, canGo, difficulty, rooms, myRoom, owner, msLeft, note, good, chapters);
        }

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /**
     * 클라이언트 → 서버: 혼자 시작(value = 난이도) · 방 만들기(value = 난이도) · 들어가기(value = 방 번호) · 나가기 · 방장 시작 ·
     * 확인(value 1 = 시작, 0 = 빠지기) · 돌아가기 · 창 닫음.
     */
    public record Action(int session, int action, int value) implements CustomPacketPayload {

        public static final int START = 0;
        public static final int CREATE = 1;
        public static final int JOIN = 2;
        public static final int LEAVE = 3;
        public static final int ROOM_START = 4;
        public static final int CONFIRM = 5;
        public static final int EXIT = 6;
        public static final int CLOSE = 7;

        public static final Type<Action> TYPE =
                new Type<>(Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "story_action"));

        public static final StreamCodec<ByteBuf, Action> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Action::session,
                ByteBufCodecs.VAR_INT, Action::action,
                ByteBufCodecs.VAR_INT, Action::value,
                Action::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }
}
