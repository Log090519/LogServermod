package kr.servermod.pvp;

import io.netty.buffer.ByteBuf;
import kr.servermod.ServerMod;
import kr.servermod.gui.Sounds;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 대결장 창 — 서버 쪽(10-14 사용자 "PVP장 만들기"). 모양은 클라이언트 {@code PvpScreen}. 스폰의 대결장 관리인을 누르면 연다.
 *
 * <p>다른 새 창과 같은 규칙: 열 때마다 창 번호를 새로 주고 지난 창의 누름은 버린다. 누름은 연 자리에서 {@link #REACH} 안에서만
 * (창 닫기만 예외). 들어가기 · 수락으로 대결장에 가면 그 창은 끝이다. 결과는 창 아래 한 줄로 알린다(채팅 대신). 우리 모드가
 * 없는 클라이언트면 열지 않는다 — 상자 창이 없어서 안내만 한다.
 */
public final class PvpWindow {

    static final double REACH = 8.0;

    private record Session(int id, ResourceKey<Level> level, Vec3 origin) {
    }

    private static final Map<UUID, Session> SESSIONS = new HashMap<>();
    private static int nextId = 1;

    private static PvpManager manager;

    private PvpWindow() {
    }

    public static void init(PvpManager pvp) {
        manager = pvp;
    }

    /** 대결장 관리인을 눌렀을 때. 못 열면 false. */
    public static boolean open(ServerPlayer player) {

        if (manager == null || !ServerPlayNetworking.canSend(player, Payload.TYPE)) {
            return false;
        }

        if (player.containerMenu != player.inventoryMenu) {
            player.closeContainer();
        }
        int session = begin(player);
        ServerPlayNetworking.send(player, payload(player, session, true, "", true));
        return true;
    }

    /** 창을 연 것으로 적고 창 번호를 돌려준다. 시험은 신호 없이 여기부터 부른다. */
    public static int begin(ServerPlayer player) {
        Session session = new Session(nextId++, player.level().dimension(), player.position());
        SESSIONS.put(player.getUUID(), session);
        return session.id();
    }

    public static void forget(ServerPlayer player) {
        SESSIONS.remove(player.getUUID());
    }

    /** 클라이언트가 누른 것 — 서버 스레드. 창이 남아 있으면 새 값과 결과 한 줄을 보낸다. */
    public static void handle(ServerPlayer player, Action action) {

        UUID uuid = player.getUUID();
        Session session = SESSIONS.get(uuid);

        if (session == null || session.id() != action.session() || manager == null) {
            return;
        }

        if (action.action() == Action.CLOSE) {
            SESSIONS.remove(uuid);
            return;
        }

        if (!near(player, session)) {
            Sounds.deny(player);
            send(player, session.id(), "관리인에게서 너무 멀어요", false);
            return;
        }

        ServerPlayer target = action.name().isEmpty() ? null
                : player.level().getServer().getPlayerList().getPlayerByName(action.name());

        switch (action.action()) {
            case Action.ENTER -> {
                PvpManager.EnterResult result = manager.enterFfa(player);
                if (result == PvpManager.EnterResult.ENTERED) {
                    SESSIONS.remove(uuid);
                    return;
                }
                Sounds.deny(player);
                send(player, session.id(), result == PvpManager.EnterResult.IN_DUEL ? "결투 중엔 못 들어가요"
                        : "대결장을 열 수 없어요", false);
            }
            case Action.CHALLENGE -> {
                PvpManager.ChallengeResult result = manager.challenge(player, target, action.value());
                boolean ok = result == PvpManager.ChallengeResult.SENT;
                if (ok) {
                    Sounds.click(player);
                } else {
                    Sounds.deny(player);
                }
                send(player, session.id(), switch (result) {
                    case SENT -> action.name() + "님에게 신청했어요 — 1분 안에 받으면 시작해요";
                    case SELF -> "나 자신에게는 신청할 수 없어요";
                    case OFFLINE -> "그 사람은 접속해 있지 않아요";
                    case BUSY -> "결투 중엔 신청할 수 없어요";
                    case THEY_BUSY -> "그 사람은 지금 결투 중이에요";
                    case ALREADY -> "이미 신청했어요";
                    case NO_WORLD -> "대결장을 열 수 없어요";
                }, ok);
            }
            case Action.ACCEPT -> {
                if (target == null) {
                    Sounds.deny(player);
                    send(player, session.id(), "그 사람은 접속해 있지 않아요", false);
                    return;
                }
                PvpManager.AcceptResult result = manager.accept(player, target.getUUID());
                if (result == PvpManager.AcceptResult.STARTED) {
                    SESSIONS.remove(uuid);
                    return;
                }
                Sounds.deny(player);
                send(player, session.id(), acceptNote(result), false);
            }
            case Action.DECLINE -> {
                if (target != null && manager.decline(player, target.getUUID())) {
                    Sounds.click(player);
                    send(player, session.id(), action.name() + "님의 신청을 거절했어요", true);
                } else {
                    Sounds.deny(player);
                    send(player, session.id(), "신청이 없거나 시간이 지났어요", false);
                }
            }
            case Action.CANCEL -> {
                if (target != null && manager.cancel(player, target.getUUID())) {
                    Sounds.click(player);
                    send(player, session.id(), action.name() + "님에게 보낸 신청을 거뒀어요", true);
                } else {
                    Sounds.deny(player);
                    send(player, session.id(), "보낸 신청이 없어요", false);
                }
            }
            case Action.BUY -> {
                PvpManager.BuyResult result = manager.buy(player, action.value());
                if (result != PvpManager.BuyResult.BOUGHT) {
                    Sounds.deny(player);
                }
                send(player, session.id(), switch (result) {
                    case BOUGHT -> PvpManager.SHOP.get(action.value()).title().text() + " 칭호를 샀어요 — 상점 이름 꾸미기에서 바꿔 달 수 있어요";
                    case OWNED -> "이미 가진 칭호예요";
                    case NOT_ENOUGH -> "PVP 코인이 모자라요";
                    case UNKNOWN, FAILED -> "살 수 없어요";
                }, result == PvpManager.BuyResult.BOUGHT);
            }
            default -> Sounds.deny(player);
        }
    }

    static String acceptNote(PvpManager.AcceptResult result) {
        return switch (result) {
            case STARTED -> "결투를 시작해요";
            case NONE -> "신청이 없거나 시간이 지났어요";
            case OFFLINE -> "신청한 사람이 나갔어요";
            case BUSY -> "둘 중 한 사람이 결투 중이에요";
            case FULL -> "결투장이 다 차 있어요 — 잠시 뒤에 다시 받아 주세요";
            case NO_WORLD -> "대결장을 열 수 없어요";
        };
    }

    private static boolean near(ServerPlayer player, Session session) {
        return player.level().dimension() == session.level()
                && player.position().distanceToSqr(session.origin()) <= REACH * REACH;
    }

    private static void send(ServerPlayer player, int session, String note, boolean good) {
        if (ServerPlayNetworking.canSend(player, Payload.TYPE)) {
            ServerPlayNetworking.send(player, payload(player, session, false, note, good));
        }
    }

    /** 창에 그릴 것 전부. 시험도 이걸 직접 본다. */
    public static Payload payload(ServerPlayer player, int session, boolean open, String note, boolean good) {

        UUID me = player.getUUID();
        PvpManager.Stats stats = manager.stats(me);
        List<Entry> players = new ArrayList<>();

        for (ServerPlayer other : player.level().getServer().getPlayerList().getPlayers()) {

            if (other == player) {
                continue;
            }

            UUID id = other.getUUID();
            String name = other.getName().getString();
            int status = Entry.FREE;
            int mode = PvpManager.MODE_OWN;

            for (PvpManager.Challenge each : manager.incoming(me)) {
                if (each.from().equals(id)) {
                    status = Entry.INCOMING;
                    mode = each.mode();
                }
            }
            if (status == Entry.FREE) {
                for (PvpManager.Challenge each : manager.outgoing(me)) {
                    if (each.to().equals(id)) {
                        status = Entry.SENT;
                        mode = each.mode();
                    }
                }
            }
            if (status == Entry.FREE && manager.duelOf(id) != null) {
                status = Entry.BUSY;
            }
            players.add(new Entry(name, status, mode));
        }

        // 받은 신청이 맨 위, 그다음 보낸 것, 나머지는 이름 순
        players.sort(Comparator.comparingInt((Entry each) -> each.status() == Entry.INCOMING ? 0
                : each.status() == Entry.SENT ? 1 : 2).thenComparing(Entry::name, String.CASE_INSENSITIVE_ORDER));

        List<Offer> shop = new ArrayList<>();
        for (PvpManager.Offer offer : PvpManager.SHOP) {
            shop.add(new Offer(offer.title().id(), offer.price(), manager.owns(player, offer.title())));
        }

        return new Payload(session, open, stats.coins(), stats.kills(), stats.deaths(), stats.wins(), stats.losses(),
                manager.ffaCount(), PvpArena.ROOMS - manager.busyRooms(), manager.duelOf(me) != null, players, shop,
                note, good);
    }

    /** 접속한 사람 한 줄 — 결투 신청 목록. */
    public record Entry(String name, int status, int mode) {

        public static final int FREE = 0;
        public static final int BUSY = 1;
        public static final int SENT = 2;
        public static final int INCOMING = 3;
    }

    /** 대결장 상점 한 칸. */
    public record Offer(String titleId, int price, boolean owned) {
    }

    /**
     * 서버 → 클라이언트: 대결장 창. {@code open} 이면 새로 열고, 아니면 열려 있는 창의 값만 바꾼다. {@code note} 는 방금 누른
     * 것의 결과 한 줄({@code good} 이면 초록).
     */
    public record Payload(int session, boolean open, long coins, int kills, int deaths, int wins, int losses,
                          int ffaCount, int freeRooms, boolean inDuel, List<Entry> players, List<Offer> shop,
                          String note, boolean good) implements CustomPacketPayload {

        public static final Type<Payload> TYPE =
                new Type<>(Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "pvp_window"));

        public static final StreamCodec<ByteBuf, Payload> CODEC = StreamCodec.of(
                (buf, payload) -> payload.write(buf), Payload::read);

        private void write(ByteBuf buf) {
            ByteBufCodecs.VAR_INT.encode(buf, session);
            ByteBufCodecs.BOOL.encode(buf, open);
            ByteBufCodecs.VAR_LONG.encode(buf, coins);
            ByteBufCodecs.VAR_INT.encode(buf, kills);
            ByteBufCodecs.VAR_INT.encode(buf, deaths);
            ByteBufCodecs.VAR_INT.encode(buf, wins);
            ByteBufCodecs.VAR_INT.encode(buf, losses);
            ByteBufCodecs.VAR_INT.encode(buf, ffaCount);
            ByteBufCodecs.VAR_INT.encode(buf, freeRooms);
            ByteBufCodecs.BOOL.encode(buf, inDuel);
            ByteBufCodecs.VAR_INT.encode(buf, players.size());
            for (Entry entry : players) {
                ByteBufCodecs.STRING_UTF8.encode(buf, entry.name());
                ByteBufCodecs.VAR_INT.encode(buf, entry.status());
                ByteBufCodecs.VAR_INT.encode(buf, entry.mode());
            }
            ByteBufCodecs.VAR_INT.encode(buf, shop.size());
            for (Offer offer : shop) {
                ByteBufCodecs.STRING_UTF8.encode(buf, offer.titleId());
                ByteBufCodecs.VAR_INT.encode(buf, offer.price());
                ByteBufCodecs.BOOL.encode(buf, offer.owned());
            }
            ByteBufCodecs.STRING_UTF8.encode(buf, note);
            ByteBufCodecs.BOOL.encode(buf, good);
        }

        private static Payload read(ByteBuf buf) {
            int session = ByteBufCodecs.VAR_INT.decode(buf);
            boolean open = ByteBufCodecs.BOOL.decode(buf);
            long coins = ByteBufCodecs.VAR_LONG.decode(buf);
            int kills = ByteBufCodecs.VAR_INT.decode(buf);
            int deaths = ByteBufCodecs.VAR_INT.decode(buf);
            int wins = ByteBufCodecs.VAR_INT.decode(buf);
            int losses = ByteBufCodecs.VAR_INT.decode(buf);
            int ffaCount = ByteBufCodecs.VAR_INT.decode(buf);
            int freeRooms = ByteBufCodecs.VAR_INT.decode(buf);
            boolean inDuel = ByteBufCodecs.BOOL.decode(buf);
            int count = ByteBufCodecs.VAR_INT.decode(buf);
            List<Entry> players = new ArrayList<>(Math.min(count, 256));
            for (int i = 0; i < count; i++) {
                players.add(new Entry(ByteBufCodecs.STRING_UTF8.decode(buf), ByteBufCodecs.VAR_INT.decode(buf),
                        ByteBufCodecs.VAR_INT.decode(buf)));
            }
            int offers = ByteBufCodecs.VAR_INT.decode(buf);
            List<Offer> shop = new ArrayList<>(Math.min(offers, 64));
            for (int i = 0; i < offers; i++) {
                shop.add(new Offer(ByteBufCodecs.STRING_UTF8.decode(buf), ByteBufCodecs.VAR_INT.decode(buf),
                        ByteBufCodecs.BOOL.decode(buf)));
            }
            String note = ByteBufCodecs.STRING_UTF8.decode(buf);
            boolean good = ByteBufCodecs.BOOL.decode(buf);
            return new Payload(session, open, coins, kills, deaths, wins, losses, ffaCount, freeRooms, inDuel, players,
                    shop, note, good);
        }

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /**
     * 클라이언트 → 서버: 들어가기 · 결투 신청(이름 · 방식) · 수락 · 거절 · 거두기 · 칭호 사기(순서) · 창 닫음.
     * 사람 · 코인 · 자리는 서버가 다시 본다.
     */
    public record Action(int session, int action, String name, int value) implements CustomPacketPayload {

        public static final int ENTER = 0;
        public static final int CHALLENGE = 1;
        public static final int ACCEPT = 2;
        public static final int DECLINE = 3;
        public static final int CANCEL = 4;
        public static final int BUY = 5;
        public static final int CLOSE = 6;

        public static final Type<Action> TYPE =
                new Type<>(Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "pvp_action"));

        public static final StreamCodec<ByteBuf, Action> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Action::session,
                ByteBufCodecs.VAR_INT, Action::action,
                ByteBufCodecs.STRING_UTF8, Action::name,
                ByteBufCodecs.VAR_INT, Action::value,
                Action::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }
}
