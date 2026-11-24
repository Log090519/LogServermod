package kr.servermod.pvp;

import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import kr.servermod.ServerMod;
import kr.servermod.database.Database;
import kr.servermod.gui.Sounds;
import kr.servermod.name.NameStyleManager;
import kr.servermod.name.Title;
import kr.servermod.name.TitleCatalog;
import kr.servermod.npc.NpcPosition;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.TagParser;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.phys.Vec3;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * 대결장 — 난투장(자유 난투)과 결투장(1대1 신청)(10-14 사용자 "PVP장 만들기 · PVP 전용 코인", 장비는 "둘 다", 방식도 "둘 다",
 * 침대는 그대로). 대결장은 {@link PvpArena} 가 따로 된 대결장 월드에 짓고, 스폰의 대결장 관리인이 창({@link PvpWindow})을 연다.
 *
 * <p><b>죽지 않는다.</b> 대결장 월드에서 쓰러질 피해를 받으면(진주로 담을 넘어 허공에 떨어져도) 죽음을 막고(Fabric
 * {@code ALLOW_DEATH}) 체력을 들어올 때로 되돌려 밖으로 보낸다 — 아이템 · 경험치를 안 떨구고, 다시 태어나는 자리(침대)도 안 건드린다.
 *
 * <p><b>사람끼리 때리는 건 대결장 안에서만.</b> 두 사람 다 난투장 안이거나, 같은 결투의 두 사람이 시작 신호 뒤일 때만
 * 피해가 들어간다. 그 밖에서는 사람끼리 피해를 막는다(서버 PVP 규칙과 상관없이 — 꺼져 있어도 대결장은 된다,
 * {@code mixin.ServerPlayerPvpMixin}).
 *
 * <p><b>결투 장비</b> — "내 장비"는 가진 것 그대로(쓴 화살 · 먹은 것은 진짜로 줄어든다), "같은 장비"는 들어갈 때 인벤토리를 DB 에
 * 맡기고 똑같은 장비를 준 뒤 끝나면 돌려준다. 맡긴 것은 서버가 꺼져도 다음 접속 때 돌려준다. 지급한 장비에는 표식이 있어
 * 밖으로 새어 나가면 접속할 때 · 끝날 때 지운다.
 *
 * <p><b>PVP 코인</b>은 잎과 따로다 — 대결장 상점의 칭호({@link TitleCatalog#PVP})에만 쓴다(잎 · 강화 재료와 바꾸면 PVP 로
 * 일반 경제를 돌아갈 수 있어서). 같은 상대를 되풀이해 잡는 걸 막으려고 난투장은 같은 사람을 {@link #KILL_COOLDOWN_MS} 에
 * 한 번, 결투는 같은 상대와 하루 {@link #PAIR_DAILY} 번까지만 코인을 준다.
 */
public final class PvpManager {

    public static final int MODE_OWN = 0;
    public static final int MODE_KIT = 1;

    public static final int DUEL_WIN = 10;
    public static final int DUEL_LOSE = 2;
    public static final int FFA_KILL = 2;
    public static final int PAIR_DAILY = 3;
    public static final long KILL_COOLDOWN_MS = 10 * 60_000L;

    public static final long CHALLENGE_MS = 60_000L;
    public static final long COUNTDOWN_MS = 3_000L;
    public static final long DUEL_LIMIT_MS = 3 * 60_000L;
    /** 맞거나 때린 뒤 이만큼은 금 블록으로 못 나간다 — 싸우다 도망치기 막기. */
    public static final long COMBAT_MS = 5_000L;
    /** 금 블록 위에 이만큼(틱) 서 있으면 나간다. */
    public static final int EXIT_TICKS = 60;

    /** 대결장 상점 — 칭호와 PVP 코인 값. */
    public record Offer(Title title, int price) {
    }

    public static final List<Offer> SHOP = List.of(
            new Offer(TitleCatalog.PVP.get(0), 30),
            new Offer(TitleCatalog.PVP.get(1), 80),
            new Offer(TitleCatalog.PVP.get(2), 200));

    private static final ZoneId KST = ZoneId.of("Asia/Seoul");
    private static final String KIT_MARK = ServerMod.MOD_ID + "_pvp_kit";

    /** 믹스인이 부른다 — 서버에서만 있다. */
    private static PvpManager active;

    private final Database database;
    private final NameStyleManager nameStyles;
    /** 상점의 무기 겉모습 · 트로피(10-24). */
    private final PvpSkins skins;
    private MinecraftServer server;

    /** 돌아갈 곳을 모를 때 — 대결장 관리인 앞. */
    private Supplier<NpcPosition> anchor = () -> null;

    /** 대결장에 들어오기 전 자리(DB 에도 — 서버가 꺼져도 다음 접속 때 보낸다). */
    private final Map<UUID, Spot> returns = new HashMap<>();
    /** 들어올 때 체력 · 배고픔 — 쓰러지면 이걸로 되돌린다. */
    private final Map<UUID, Vitals> entered = new HashMap<>();
    private final Map<UUID, Long> lastFight = new HashMap<>();
    private final Map<UUID, Integer> exitTicks = new HashMap<>();
    private final Map<String, Long> killRewards = new HashMap<>();
    private final Map<String, Integer> pairRewards = new HashMap<>();
    private final List<Challenge> challenges = new ArrayList<>();
    private final Duel[] rooms = new Duel[PvpArena.ROOMS];
    /** 난투 방 · 경기(10-14 "방을 만들어 두고 사람이 들어오면 자동으로 시작"). */
    private final FfaRooms ffa = new FfaRooms(this);
    private int ticks;

    public PvpManager(Database database, NameStyleManager nameStyles) {
        this.database = database;
        this.nameStyles = nameStyles;
        this.skins = new PvpSkins(database, this);
    }

    public PvpSkins skins() {
        return skins;
    }

    /** 결투에서 이긴 뒤 — PVP 코인을 받는 판만(시즌패스 점수). 대결장은 패스를 몰라도 된다. */
    private java.util.function.Consumer<ServerPlayer> onDuelWon = player -> {
    };

    public void onDuelWon(java.util.function.Consumer<ServerPlayer> listener) {
        this.onDuelWon = listener;
    }

    public void setAnchor(Supplier<NpcPosition> anchor) {
        this.anchor = anchor;
    }

    public FfaRooms ffa() {
        return ffa;
    }

    // =========================
    // 자료
    // =========================

    /** 돌아갈 자리. */
    public record Spot(ResourceKey<Level> level, Vec3 pos, float yaw) {
    }

    /** 체력 · 배고픔. */
    public record Vitals(float health, int food, float saturation) {

        static Vitals of(ServerPlayer player) {
            return new Vitals(player.getHealth(), player.getFoodData().getFoodLevel(),
                    player.getFoodData().getSaturationLevel());
        }

        void apply(ServerPlayer player) {
            player.setHealth(Math.max(1.0F, Math.min(health, player.getMaxHealth())));
            player.getFoodData().setFoodLevel(food);
            player.getFoodData().setSaturation(saturation);
        }
    }

    /** 결투 신청 — {@code expiresAt} 이 지나면 사라진다. */
    public record Challenge(UUID from, String fromName, UUID to, String toName, int mode, long expiresAt) {
    }

    /** 내 기록. */
    public record Stats(long coins, int kills, int deaths, int wins, int losses) {
    }

    /** 진행 중인 결투 하나 — 결투장 하나를 쓴다. */
    public static final class Duel {

        final int room;
        final UUID a;
        final UUID b;
        final String aName;
        final String bName;
        final int mode;
        long startsAt;
        long endsAt;
        final Map<UUID, Vitals> vitals = new HashMap<>();
        int shown = 4;

        Duel(int room, ServerPlayer a, ServerPlayer b, int mode, long now) {
            this.room = room;
            this.a = a.getUUID();
            this.b = b.getUUID();
            this.aName = a.getName().getString();
            this.bName = b.getName().getString();
            this.mode = mode;
            this.startsAt = now + COUNTDOWN_MS;
            this.endsAt = startsAt + DUEL_LIMIT_MS;
        }

        public boolean has(UUID id) {
            return a.equals(id) || b.equals(id);
        }

        public UUID other(UUID id) {
            return a.equals(id) ? b : a;
        }

        public boolean fighting(long now) {
            return now >= startsAt;
        }

        public int mode() {
            return mode;
        }

        public int room() {
            return room;
        }
    }

    // =========================
    // 수명주기
    // =========================

    public void onServerStarted(MinecraftServer server) {

        this.server = server;
        active = this;
        createTables();

        ServerLevel level = level();
        if (level != null && !PvpArena.built(level)) {
            PvpArena.build(level);
        }
    }

    /** 서버가 꺼질 때 — 진행 중인 결투는 무승부로 끝내 맡긴 인벤토리를 돌려준다. DB 를 닫기 전에 부를 것. */
    public void onStopping() {
        if (server != null) {
            ffa.stop(server);
        }
        for (Duel duel : rooms) {
            if (duel != null) {
                finish(duel, null, "서버가 꺼져 결투가 무승부로 끝났습니다", false);
            }
        }
        active = null;
    }

    public void register() {

        // 대결장 안에서는 죽지 않는다 — 체력을 되돌리고 밖으로(난투장) / 결투를 끝낸다(결투장)
        ServerLivingEntityEvents.ALLOW_DEATH.register((entity, source, amount) -> {
            if (!(entity instanceof ServerPlayer victim)) {
                return true;
            }
            return !rescue(victim, source);
        });

        new PvpProtection().register();
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> onJoin(handler.getPlayer()));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> onLeave(handler.getPlayer()));
    }

    public ServerLevel level() {
        return server == null ? null : server.getLevel(PvpArena.KEY);
    }

    private static long now() {
        return System.currentTimeMillis();
    }

    // =========================
    // 누가 누구를 때릴 수 있나 — 믹스인
    // =========================

    /**
     * 사람끼리 피해 — 대결장 규칙. 서버에서만 정해지고(그 밖엔 null = 바닐라) 둘 순서는 상관없다(화살은 쏜 쪽에서,
     * 맞은 쪽은 맞는 쪽에서 묻는다).
     *
     * <p><b>대결장 월드 밖은 정하지 않는다</b> — 서버 PVP 규칙({@code gamerule pvp})대로(0.9.2, 10-21 사용자 "gamerule pvp true 여도
     * 안 때려진다 · 풀어 봐"). 0.8.6~0.9.1 은 밖을 전부 막아서 본 월드 PVP 를 켤 방법이 없었다. 둘 중 하나라도 대결장 월드에
     * 있거나 결투 중이면 대결장 규칙(경기 · 결투 중에만).
     */
    public static Boolean decide(ServerPlayer self, Player other) {

        PvpManager manager = active;

        if (manager == null || !(other instanceof ServerPlayer them) || self == them) {
            return null;
        }

        if (!PvpArena.inWorld(self.level()) && !PvpArena.inWorld(them.level())
                && manager.duelOf(self.getUUID()) == null && manager.duelOf(them.getUUID()) == null) {
            return null;
        }

        return manager.canHarm(self, them);
    }

    public boolean canHarm(ServerPlayer a, ServerPlayer b) {

        long now = now();
        Duel duel = duelOf(a.getUUID());

        if (duel != null || duelOf(b.getUUID()) != null) {
            boolean ok = duel != null && duel.has(b.getUUID()) && duel.fighting(now);
            if (ok) {
                fought(a, b, now);
            }
            return ok;
        }

        // 난투장 — 같은 경기에 남아 있는 두 사람이 시작 신호 뒤일 때만
        FfaRooms.Match match = ffa.match();
        if (match != null && match.alive(a.getUUID()) && match.alive(b.getUUID()) && match.fighting(now)
                && PvpArena.inFfa(a.level(), a.position()) && PvpArena.inFfa(b.level(), b.position())) {
            fought(a, b, now);
            return true;
        }

        return false;
    }

    private void fought(ServerPlayer a, ServerPlayer b, long now) {
        lastFight.put(a.getUUID(), now);
        lastFight.put(b.getUUID(), now);
    }

    /** 이 피해를 준 사람 — 직접 · 화살 쏜 사람 · 길들인 늑대의 주인. */
    static ServerPlayer attacker(DamageSource source) {
        Entity entity = source.getEntity();
        if (entity instanceof ServerPlayer player) {
            return player;
        }
        if (entity instanceof OwnableEntity pet && pet.getOwner() instanceof ServerPlayer owner) {
            return owner;
        }
        return null;
    }

    // =========================
    // 쓰러짐
    // =========================

    /** 대결장 안에서 쓰러졌으면 죽음 대신 처리하고 true. */
    boolean rescue(ServerPlayer victim, DamageSource source) {

        Duel duel = duelOf(victim.getUUID());

        if (duel != null) {
            victim.setHealth(victim.getMaxHealth());
            finish(duel, duel.other(victim.getUUID()), null, true);
            return true;
        }

        // 난투장 밖이라도 대결장 월드면(담을 넘어 허공에 떨어짐 등) 쓰러진 것으로
        if (!PvpArena.inWorld(victim.level())) {
            return false;
        }

        ServerPlayer killer = attacker(source);
        if (killer == null && victim.getKillCredit() instanceof ServerPlayer credit) {
            killer = credit;
        }
        if (killer == victim) {
            killer = null;
        }

        Vitals before = entered.getOrDefault(victim.getUUID(), new Vitals(victim.getMaxHealth(), 20, 5.0F));
        victim.setHealth(victim.getMaxHealth());
        victim.clearFire();
        victim.removeAllEffects();
        before.apply(victim);

        // 경기 중이 아니면(관리자가 들어와 보다가 떨어짐 등) 돌려보내기만
        if (!ffa.inMatch(victim.getUUID())) {
            sendBack(victim);
            return true;
        }

        record(victim.getUUID(), victim.getName().getString(), 0, 0, 1, 0, 0);

        if (killer != null && ffa.inMatch(killer.getUUID())) {
            String key = killer.getUUID() + "|" + victim.getUUID();
            long now = now();
            Long last = killRewards.get(key);
            boolean paid = last == null || now - last >= KILL_COOLDOWN_MS;
            if (paid) {
                killRewards.put(key, now);
            }
            record(killer.getUUID(), killer.getName().getString(), paid ? FFA_KILL : 0, 1, 0, 0, 0);
            killer.sendSystemMessage(prefix("난투장").append(Component.literal(victim.getName().getString() + "님을 쓰러뜨렸습니다! ")
                    .withStyle(ChatFormatting.WHITE)).append(paid
                    ? Component.literal("PVP 코인 +" + FFA_KILL).withStyle(ChatFormatting.GOLD)
                    : Component.literal("같은 사람에게서는 10분에 한 번만 코인을 받습니다").withStyle(ChatFormatting.GRAY)));
            Sounds.ding(killer);
        }

        victim.sendSystemMessage(prefix("난투장").append(Component.literal(
                (killer == null ? "쓰러졌습니다." : killer.getName().getString() + "님에게 쓰러졌습니다.") + " 대결장 밖으로 나왔습니다")
                .withStyle(ChatFormatting.WHITE)));
        ffa.knockedOut(victim);
        return true;
    }

    // =========================
    // 난투장
    // =========================

    /** 난투 경기에 남아 있는 사람 수(경기가 없으면 0). */
    public int ffaCount() {
        return ffa.match() == null ? 0 : ffa.match().aliveCount();
    }

    /** 들어올 때 체력 · 배고픔을 적어 둔다 — 쓰러지면 이걸로 되돌린다(난투 시작 때). */
    void entered(ServerPlayer player) {
        entered.put(player.getUUID(), Vitals.of(player));
        exitTicks.remove(player.getUUID());
    }

    /** 금 블록 위에서 3초 — 싸운 지 5초가 안 지났으면 기다린다. */
    private void checkExits() {

        long now = now();

        for (ServerPlayer player : server.getPlayerList().getPlayers()) {

            UUID id = player.getUUID();

            if (!PvpArena.onExit(player.level(), player.position()) || duelOf(id) != null) {
                exitTicks.remove(id);
                continue;
            }

            Long fought = lastFight.get(id);
            if (fought != null && now - fought < COMBAT_MS) {
                exitTicks.put(id, 0);
                continue;
            }

            int stood = exitTicks.merge(id, 5, Integer::sum);
            if (stood >= EXIT_TICKS) {
                exitTicks.remove(id);
                if (ffa.inMatch(id)) {
                    ffa.forfeit(player);
                } else {
                    player.sendSystemMessage(prefix("난투장").append(Component.literal("나왔습니다").withStyle(ChatFormatting.WHITE)));
                    sendBack(player);
                }
            }
        }
    }

    // =========================
    // 결투
    // =========================

    public enum ChallengeResult { SENT, SELF, OFFLINE, BUSY, THEY_BUSY, ALREADY, NO_WORLD }

    public ChallengeResult challenge(ServerPlayer from, ServerPlayer to, int mode) {

        if (level() == null) {
            return ChallengeResult.NO_WORLD;
        }
        if (to == null || to.hasDisconnected()) {
            return ChallengeResult.OFFLINE;
        }
        if (from == to) {
            return ChallengeResult.SELF;
        }
        if (duelOf(from.getUUID()) != null || ffa.inMatch(from.getUUID()) || kr.servermod.story.StoryMode.active(from) || kr.servermod.plot.PlotManager.busy(from)) {
            return ChallengeResult.BUSY;
        }
        if (duelOf(to.getUUID()) != null || ffa.inMatch(to.getUUID()) || kr.servermod.story.StoryMode.active(to) || kr.servermod.plot.PlotManager.busy(to)) {
            return ChallengeResult.THEY_BUSY;
        }

        expire();
        for (Challenge each : challenges) {
            if (each.from().equals(from.getUUID()) && each.to().equals(to.getUUID())) {
                return ChallengeResult.ALREADY;
            }
        }

        int safeMode = mode == MODE_KIT ? MODE_KIT : MODE_OWN;
        String fromName = from.getName().getString();
        challenges.add(new Challenge(from.getUUID(), fromName, to.getUUID(), to.getName().getString(), safeMode,
                now() + CHALLENGE_MS));

        from.sendSystemMessage(prefix("결투").append(Component.literal(to.getName().getString() + "님에게 "
                + modeName(safeMode) + " 결투를 신청했습니다. 1분 안에 받으면 시작합니다").withStyle(ChatFormatting.WHITE)));
        to.sendSystemMessage(prefix("결투").append(Component.literal(fromName + "님이 " + modeName(safeMode)
                + " 결투를 신청했습니다 ").withStyle(ChatFormatting.WHITE))
                .append(button("[수락]", ChatFormatting.GREEN, "/대결 수락 " + fromName, "누르면 결투장으로 갑니다"))
                .append(Component.literal(" "))
                .append(button("[거절]", ChatFormatting.RED, "/대결 거절 " + fromName, "누르면 거절합니다")));
        Sounds.ding(to);
        return ChallengeResult.SENT;
    }

    public enum AcceptResult { STARTED, NONE, OFFLINE, BUSY, FULL, NO_WORLD, FAILED }

    /** {@code to} 가 {@code from} 의 신청을 받는다 — 빈 결투장이 있으면 바로 시작. */
    public AcceptResult accept(ServerPlayer to, UUID from) {

        expire();
        Challenge challenge = find(from, to.getUUID());

        if (challenge == null) {
            return AcceptResult.NONE;
        }

        ServerPlayer challenger = server.getPlayerList().getPlayer(from);
        ServerLevel level = level();

        if (challenger == null) {
            challenges.remove(challenge);
            return AcceptResult.OFFLINE;
        }
        if (level == null) {
            return AcceptResult.NO_WORLD;
        }
        if (duelOf(to.getUUID()) != null || duelOf(from) != null || ffa.inMatch(to.getUUID()) || ffa.inMatch(from)
                || kr.servermod.plot.PlotManager.busy(to) || kr.servermod.plot.PlotManager.busy(challenger)) {
            return AcceptResult.BUSY;
        }

        int room = freeRoom();
        if (room < 0) {
            return AcceptResult.FULL;
        }

        // 두 사람 사이의 다른 신청은 같이 치운다
        challenges.removeIf(each -> (each.from().equals(from) && each.to().equals(to.getUUID()))
                || (each.from().equals(to.getUUID()) && each.to().equals(from)));
        return start(level, room, challenger, to, challenge.mode()) ? AcceptResult.STARTED : AcceptResult.FAILED;
    }

    public boolean decline(ServerPlayer to, UUID from) {

        Challenge challenge = find(from, to.getUUID());

        if (challenge == null) {
            return false;
        }

        challenges.remove(challenge);
        ServerPlayer challenger = server.getPlayerList().getPlayer(from);
        if (challenger != null) {
            challenger.sendSystemMessage(prefix("결투").append(Component.literal(to.getName().getString()
                    + "님이 결투를 거절했습니다").withStyle(ChatFormatting.GRAY)));
        }
        return true;
    }

    /** 내가 보낸 신청을 거둔다. */
    public boolean cancel(ServerPlayer from, UUID to) {
        return challenges.removeIf(each -> each.from().equals(from.getUUID()) && each.to().equals(to));
    }

    private Challenge find(UUID from, UUID to) {
        for (Challenge each : challenges) {
            if (each.from().equals(from) && each.to().equals(to)) {
                return each;
            }
        }
        return null;
    }

    private void expire() {
        long now = now();
        challenges.removeIf(each -> each.expiresAt() <= now);
    }

    public List<Challenge> incoming(UUID to) {
        expire();
        return challenges.stream().filter(each -> each.to().equals(to)).toList();
    }

    public List<Challenge> outgoing(UUID from) {
        expire();
        return challenges.stream().filter(each -> each.from().equals(from)).toList();
    }

    public Duel duelOf(UUID id) {
        for (Duel duel : rooms) {
            if (duel != null && duel.has(id)) {
                return duel;
            }
        }
        return null;
    }

    public int freeRoom() {
        for (int i = 0; i < rooms.length; i++) {
            if (rooms[i] == null) {
                return i;
            }
        }
        return -1;
    }

    public int busyRooms() {
        int busy = 0;
        for (Duel duel : rooms) {
            if (duel != null) {
                busy++;
            }
        }
        return busy;
    }

    /** 결투를 연다 — 같은 장비인데 인벤토리를 못 맡겼으면 아무도 안 옮기고 false. */
    private boolean start(ServerLevel level, int room, ServerPlayer a, ServerPlayer b, int mode) {

        // 같은 장비 — 두 사람 다 맡긴 뒤에만 시작한다(한쪽이라도 못 맡기면 맡긴 쪽을 돌려주고 그만)
        if (mode == MODE_KIT) {
            if (!stash(a)) {
                return false;
            }
            if (!stash(b)) {
                restore(a);
                return false;
            }
        }

        long now = now();
        Duel duel = new Duel(room, a, b, mode, now);
        rooms[room] = duel;

        int index = 0;
        for (ServerPlayer player : List.of(a, b)) {

            if (!PvpArena.inWorld(player.level())) {
                remember(player);
            }
            duel.vitals.put(player.getUUID(), Vitals.of(player));
            // 기다리던 난투 방에서는 빠진다
            ffa.forget(player.getUUID());

            if (mode == MODE_KIT) {
                player.removeAllEffects();
                giveKit(player);
            }

            player.setHealth(player.getMaxHealth());
            player.getFoodData().setFoodLevel(20);
            player.getFoodData().setSaturation(5.0F);
            player.clearFire();
            exitTicks.remove(player.getUUID());

            boolean first = index++ == 0;
            teleport(player, level, PvpArena.spot(room, first), PvpArena.spotYaw(first));
            player.sendSystemMessage(prefix("결투").append(Component.literal(duel.other(player.getUUID()).equals(duel.a)
                    ? duel.aName : duel.bName).withStyle(ChatFormatting.YELLOW))
                    .append(Component.literal("님과 " + modeName(mode) + " 결투를 3초 뒤 시작합니다. 3분이 지나면 무승부입니다")
                            .withStyle(ChatFormatting.WHITE)));
        }
        ServerMod.LOGGER.info("결투 시작: {} vs {} ({}번 결투장, {})", duel.aName, duel.bName, room, modeName(mode));
        return true;
    }

    /** 시험용 — 카운트다운 없이 바로 싸우게. */
    public void skipCountdown(Duel duel) {
        duel.startsAt = now();
        duel.endsAt = duel.startsAt + DUEL_LIMIT_MS;
        duel.shown = 0;
    }

    private void tickDuels() {

        long now = now();

        for (Duel duel : rooms) {

            if (duel == null) {
                continue;
            }

            ServerPlayer a = server.getPlayerList().getPlayer(duel.a);
            ServerPlayer b = server.getPlayerList().getPlayer(duel.b);

            // 카운트다운 3 · 2 · 1 · 시작
            int left = (int) Math.ceil((duel.startsAt - now) / 1000.0);
            if (left < duel.shown && duel.shown > 0) {
                duel.shown = Math.max(0, left);
                for (ServerPlayer player : new ServerPlayer[]{a, b}) {
                    if (player != null) {
                        title(player, duel.shown > 0 ? Component.literal(String.valueOf(duel.shown)).withStyle(ChatFormatting.YELLOW)
                                : Component.literal("시작!").withStyle(ChatFormatting.RED));
                        player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                                duel.shown > 0 ? SoundEvents.NOTE_BLOCK_HAT.value() : SoundEvents.NOTE_BLOCK_BELL.value(),
                                SoundSource.PLAYERS, 1.0F, duel.shown > 0 ? 1.0F : 1.5F);
                    }
                }
            }

            // 결투장을 벗어나면(진주 등) 기권
            for (ServerPlayer player : new ServerPlayer[]{a, b}) {
                if (player != null && PvpArena.roomAt(player.level(), player.position()) != duel.room) {
                    player.sendSystemMessage(prefix("결투").append(Component.literal("결투장을 벗어나 기권했습니다")
                            .withStyle(ChatFormatting.GRAY)));
                    finish(duel, duel.other(player.getUUID()), null, false);
                    break;
                }
            }

            if (rooms[duel.room] != duel) {
                continue;
            }

            if (now >= duel.endsAt) {
                finish(duel, null, "3분이 지나 무승부입니다", false);
            }
        }
    }

    /**
     * 결투를 끝낸다 — 승자(무승부면 null) 코인 · 기록, 두 사람 인벤토리(같은 장비) · 체력을 돌려 들어오기 전 자리로.
     *
     * @param note       무승부 이유(승부가 났으면 null)
     * @param knockedOut 진 사람이 쓰러져서 끝났는지(아니면 기권 · 나감) — 기권한 쪽은 코인이 없다
     */
    private void finish(Duel duel, UUID winner, String note, boolean knockedOut) {

        if (rooms[duel.room] != duel) {
            return;
        }
        rooms[duel.room] = null;

        UUID loser = winner == null ? null : duel.other(winner);
        String winnerName = winner == null ? null : winner.equals(duel.a) ? duel.aName : duel.bName;
        String loserName = loser == null ? null : loser.equals(duel.a) ? duel.aName : duel.bName;

        boolean paid = false;
        if (winner != null) {
            paid = pairPaid(duel.a, duel.b);
            record(winner, winnerName, paid ? DUEL_WIN : 0, 0, 0, 1, 0);
            record(loser, loserName, paid && knockedOut ? DUEL_LOSE : 0, 0, 0, 0, 1);
        }

        for (UUID id : new UUID[]{duel.a, duel.b}) {

            ServerPlayer player = server == null ? null : server.getPlayerList().getPlayer(id);

            if (player == null) {
                continue;
            }

            if (duel.mode == MODE_KIT) {
                restore(player);
            }
            Vitals vitals = duel.vitals.get(id);
            player.clearFire();
            if (vitals != null) {
                vitals.apply(player);
            }

            MutableComponent line = prefix("결투");
            if (winner == null) {
                line.append(Component.literal(note).withStyle(ChatFormatting.WHITE));
            } else if (id.equals(winner)) {
                line.append(Component.literal(loserName + "님을 이겼습니다! ").withStyle(ChatFormatting.WHITE))
                        .append(paid ? Component.literal("PVP 코인 +" + DUEL_WIN).withStyle(ChatFormatting.GOLD)
                                : Component.literal("(같은 상대와는 하루 " + PAIR_DAILY + "번까지만 코인)").withStyle(ChatFormatting.GRAY));
                Sounds.achievement(player);
                if (paid) {
                    onDuelWon.accept(player);
                }
            } else {
                line.append(Component.literal(winnerName + "님에게 졌습니다").withStyle(ChatFormatting.WHITE));
                if (paid && knockedOut) {
                    line.append(Component.literal(" PVP 코인 +" + DUEL_LOSE).withStyle(ChatFormatting.GOLD));
                }
            }
            player.sendSystemMessage(line);
            sendBack(player);
        }

        clearRoom(duel);

        ServerMod.LOGGER.info("결투 끝: {} vs {} — {}", duel.aName, duel.bName, winner == null ? "무승부" : winnerName + " 승");
    }

    /**
     * 결투장 바닥에 떨군 것 — 같은 장비면 지운다(지급한 것), 내 장비면 진짜 내 물건이라 버린 사람에게 돌려준다(끝나면 못 들어가는
     * 곳이라). 버린 사람이 나갔으면 다음 결투 사람이 줍지 않게 그 자리에 둔다 — 결투장은 신청한 둘만 들어온다.
     */
    private void clearRoom(Duel duel) {

        ServerLevel level = level();

        if (level == null) {
            return;
        }

        // 쏜 화살 — 벽 · 바닥에 꽂힌 채 남아 다음 결투 사람이 주웠다(10-24 사용자 "결투 끝나고 화살 남아 있다")
        level.getEntitiesOfClass(AbstractArrow.class, PvpArena.room(duel.room).inflate(1.0)).forEach(Entity::discard);

        for (ItemEntity item : level.getEntitiesOfClass(ItemEntity.class, PvpArena.room(duel.room).inflate(1.0))) {
            if (duel.mode == MODE_KIT || isKit(item.getItem())) {
                item.discard();
            } else if (item.getOwner() instanceof ServerPlayer thrower && !thrower.hasDisconnected()) {
                ItemStack stack = item.getItem().copy();
                if (!thrower.getInventory().add(stack)) {
                    thrower.drop(stack, false);
                }
                item.discard();
            }
        }
    }

    /** 같은 두 사람이 오늘 코인을 받은 결투 수가 {@link #PAIR_DAILY} 아래면 하나 세고 true. */
    private boolean pairPaid(UUID a, UUID b) {
        String first = a.compareTo(b) < 0 ? a.toString() : b.toString();
        String second = a.compareTo(b) < 0 ? b.toString() : a.toString();
        String key = LocalDate.now(KST) + "|" + first + "|" + second;
        int done = pairRewards.getOrDefault(key, 0);
        if (done >= PAIR_DAILY) {
            return false;
        }
        pairRewards.put(key, done + 1);
        return true;
    }

    // =========================
    // 같은 장비 — 맡기기 · 돌려주기
    // =========================

    /**
     * 같은 장비 — 다이아 검 · 활 · 화살 24 · 사슬 갑옷. 방패는 10-24 에 뺐다(사용자 — 도끼 없이 방패만 있으면 끝없이 막는다). 바닐라 발전 과제가 공짜로 오르지 않게 골랐다(철 갑옷은 [차려입기],
     * 먹을 것은 [균형 잡힌 식단] — 10-14 진짜 접속 시험에서 [차려입기]가 떠서 바꿈). 3분이라 먹을 것 없이 시작 때 배를 채운다.
     */
    private void giveKit(ServerPlayer player) {

        Inventory inventory = player.getInventory();
        // 상점에서 산 무기 겉모습 중 결투에 쓰기로 고른 것을 입혀 준다(10-24)
        inventory.add(kit(skins.dressKit(player.getUUID(), new ItemStack(Items.DIAMOND_SWORD), false)));
        inventory.add(kit(skins.dressKit(player.getUUID(), new ItemStack(Items.BOW), true)));
        inventory.add(kit(new ItemStack(Items.ARROW, 24)));
        player.setItemSlot(EquipmentSlot.HEAD, kit(new ItemStack(Items.CHAINMAIL_HELMET)));
        player.setItemSlot(EquipmentSlot.CHEST, kit(new ItemStack(Items.CHAINMAIL_CHESTPLATE)));
        player.setItemSlot(EquipmentSlot.LEGS, kit(new ItemStack(Items.CHAINMAIL_LEGGINGS)));
        player.setItemSlot(EquipmentSlot.FEET, kit(new ItemStack(Items.CHAINMAIL_BOOTS)));
    }

    private static ItemStack kit(ItemStack stack) {
        CompoundTag mark = new CompoundTag();
        mark.putBoolean(KIT_MARK, true);
        CustomData.set(DataComponents.CUSTOM_DATA, stack, mark);
        return stack;
    }

    public static boolean isKit(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        return data != null && data.copyTag().getBooleanOr(KIT_MARK, false);
    }

    /** 지급한 장비가 남아 있으면 지운다(접속할 때 · 결투가 끝날 때). */
    private static void sweepKit(ServerPlayer player) {
        Inventory inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            if (isKit(inventory.getItem(i))) {
                inventory.setItem(i, ItemStack.EMPTY);
            }
        }
        if (isKit(player.containerMenu.getCarried())) {
            player.containerMenu.setCarried(ItemStack.EMPTY);
        }
        for (int i = 0; i < player.inventoryMenu.getCraftSlots().getContainerSize(); i++) {
            if (isKit(player.inventoryMenu.getCraftSlots().getItem(i))) {
                player.inventoryMenu.getCraftSlots().setItem(i, ItemStack.EMPTY);
            }
        }
    }

    /**
     * 인벤토리를 DB 에 맡기고 비운다. 못 맡겼으면 아무것도 안 비우고 false.
     *
     * <p>열린 창을 먼저 닫는다(10-15) — 손에 들고 있던 것 · 2x2 제작 칸에 둔 것은 인벤토리 밖이라 그대로 두면 안 맡겨지고,
     * 대결장으로 옮겨질 때 창이 닫히며 인벤토리로 들어왔다가 끝날 때 지급 장비와 같이 사라질 수 있었다.
     */
    public boolean stash(ServerPlayer player) {

        player.closeContainer();

        RegistryOps<Tag> ops = player.registryAccess().createSerializationContext(NbtOps.INSTANCE);
        Inventory inventory = player.getInventory();
        ListTag items = new ListTag();

        try {
            for (int i = 0; i < inventory.getContainerSize(); i++) {
                ItemStack stack = inventory.getItem(i);
                if (stack.isEmpty()) {
                    continue;
                }
                CompoundTag entry = new CompoundTag();
                entry.putInt("Slot", i);
                entry.put("Item", ItemStack.CODEC.encodeStart(ops, stack).getOrThrow());
                items.add(entry);
            }
        } catch (RuntimeException e) {
            ServerMod.LOGGER.error("결투 인벤토리를 맡길 수 없는 아이템이 있습니다: {}", player.getUUID(), e);
            return false;
        }

        CompoundTag root = new CompoundTag();
        root.put("Items", items);

        try (PreparedStatement statement = database.getConnection().prepareStatement(
                "INSERT INTO pvp_stash (uuid, items) VALUES (?, ?) ON CONFLICT (uuid) DO UPDATE SET items = excluded.items")) {
            statement.setString(1, player.getUUID().toString());
            statement.setString(2, root.toString());
            statement.executeUpdate();
        } catch (SQLException e) {
            ServerMod.LOGGER.error("결투 인벤토리를 맡기지 못했습니다: {}", player.getUUID(), e);
            return false;
        }

        inventory.clearContent();
        return true;
    }

    /**
     * 맡긴 인벤토리가 있으면 돌려준다(지급한 장비는 지운다). 돌려줬으면 true.
     *
     * <p>기록을 먼저 지우고 돌려준다 — 못 지우면 아무것도 안 돌려주고 다음 접속 때 다시(두 번 받지 않게). 지금 인벤토리에 지급 장비
     * 말고 진짜 물건이 있으면(결투장에서 주운 것 등) 지우지 않고 맡긴 것 뒤에 같이 넣는다.
     */
    public boolean restore(ServerPlayer player) {

        String saved;

        try (PreparedStatement statement = database.getConnection().prepareStatement(
                "SELECT items FROM pvp_stash WHERE uuid = ?")) {
            statement.setString(1, player.getUUID().toString());
            try (ResultSet result = statement.executeQuery()) {
                saved = result.next() ? result.getString("items") : null;
            }
        } catch (SQLException e) {
            ServerMod.LOGGER.error("맡긴 결투 인벤토리를 읽지 못했습니다: {}", player.getUUID(), e);
            return false;
        }

        sweepKit(player);

        if (saved == null) {
            return false;
        }

        CompoundTag root;
        try {
            root = TagParser.parseCompoundFully(saved);
        } catch (Exception e) {
            ServerMod.LOGGER.error("맡긴 결투 인벤토리가 깨졌습니다(그대로 둡니다): {}", player.getUUID(), e);
            return false;
        }

        try (PreparedStatement statement = database.getConnection().prepareStatement(
                "DELETE FROM pvp_stash WHERE uuid = ?")) {
            statement.setString(1, player.getUUID().toString());
            statement.executeUpdate();
        } catch (SQLException e) {
            ServerMod.LOGGER.error("맡긴 결투 인벤토리 기록을 지우지 못했습니다(다음 접속 때 다시): {}", player.getUUID(), e);
            return false;
        }

        RegistryOps<Tag> ops = player.registryAccess().createSerializationContext(NbtOps.INSTANCE);
        Inventory inventory = player.getInventory();
        List<ItemStack> leftover = new ArrayList<>();
        List<ItemStack> picked = new ArrayList<>();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            if (!inventory.getItem(i).isEmpty()) {
                picked.add(inventory.getItem(i).copy());
            }
        }
        inventory.clearContent();

        for (Tag tag : root.getListOrEmpty("Items")) {
            if (!(tag instanceof CompoundTag entry)) {
                continue;
            }
            int slot = entry.getIntOr("Slot", -1);
            ItemStack stack = ItemStack.CODEC.parse(ops, entry.get("Item")).result().orElse(ItemStack.EMPTY);
            if (stack.isEmpty()) {
                continue;
            }
            if (slot >= 0 && slot < inventory.getContainerSize() && inventory.getItem(slot).isEmpty()) {
                inventory.setItem(slot, stack);
            } else {
                leftover.add(stack);
            }
        }
        leftover.addAll(picked);
        for (ItemStack stack : leftover) {
            if (!inventory.add(stack)) {
                player.drop(stack, false);
            }
        }

        player.inventoryMenu.broadcastChanges();
        return true;
    }

    // =========================
    // 들어오기 · 나가기 · 돌아가기
    // =========================

    /** 들어오기 전 자리를 적는다(시험은 대결장 월드 안 빈 하늘을 "밖"으로 쓰려고 직접 부른다). */
    public void remember(ServerPlayer player) {
        remember(player, new Spot(player.level().dimension(), player.position(), player.getYRot()));
    }

    /** 끝나면 돌아갈 곳을 정해 적는다(난투 방 "스폰으로"). */
    void remember(ServerPlayer player, Spot spot) {

        returns.put(player.getUUID(), spot);

        try (PreparedStatement statement = database.getConnection().prepareStatement(
                "INSERT INTO pvp_returns (uuid, dim, x, y, z, yaw) VALUES (?, ?, ?, ?, ?, ?) "
                        + "ON CONFLICT (uuid) DO UPDATE SET dim = excluded.dim, x = excluded.x, y = excluded.y, "
                        + "z = excluded.z, yaw = excluded.yaw")) {
            statement.setString(1, player.getUUID().toString());
            statement.setString(2, spot.level().identifier().toString());
            statement.setDouble(3, spot.pos().x);
            statement.setDouble(4, spot.pos().y);
            statement.setDouble(5, spot.pos().z);
            statement.setFloat(6, spot.yaw());
            statement.executeUpdate();
        } catch (SQLException e) {
            ServerMod.LOGGER.error("대결장 돌아갈 자리를 적지 못했습니다: {}", player.getUUID(), e);
        }
    }

    private Spot loadReturn(UUID id) {

        Spot cached = returns.get(id);
        if (cached != null) {
            return cached;
        }

        try (PreparedStatement statement = database.getConnection().prepareStatement(
                "SELECT dim, x, y, z, yaw FROM pvp_returns WHERE uuid = ?")) {
            statement.setString(1, id.toString());
            try (ResultSet result = statement.executeQuery()) {
                if (result.next()) {
                    ResourceKey<Level> dim = ResourceKey.create(Registries.DIMENSION, Identifier.parse(result.getString("dim")));
                    return new Spot(dim, new Vec3(result.getDouble("x"), result.getDouble("y"), result.getDouble("z")),
                            result.getFloat("yaw"));
                }
            }
        } catch (SQLException | RuntimeException e) {
            ServerMod.LOGGER.error("대결장 돌아갈 자리를 읽지 못했습니다: {}", id, e);
        }
        return null;
    }

    private void forgetReturn(UUID id) {
        returns.remove(id);
        try (PreparedStatement statement = database.getConnection().prepareStatement(
                "DELETE FROM pvp_returns WHERE uuid = ?")) {
            statement.setString(1, id.toString());
            statement.executeUpdate();
        } catch (SQLException e) {
            ServerMod.LOGGER.error("대결장 돌아갈 자리를 지우지 못했습니다: {}", id, e);
        }
    }

    /** 들어오기 전 자리로 — 모르면 대결장 관리인 앞, 그것도 없으면 그 사람이 다시 태어나는 자리. */
    void sendBack(ServerPlayer player) {

        Spot spot = loadReturn(player.getUUID());
        forgetReturn(player.getUUID());
        entered.remove(player.getUUID());
        exitTicks.remove(player.getUUID());

        ServerLevel level = spot == null ? null : server.getLevel(spot.level());

        if (level != null) {
            teleport(player, level, spot.pos(), spot.yaw());
            return;
        }

        NpcPosition at = anchor.get();
        ServerLevel overworld = server.overworld();
        if (at != null) {
            double rad = Math.toRadians(at.yaw());
            teleport(player, overworld, new Vec3(at.x() - Math.sin(rad) * 2, at.y(), at.z() + Math.cos(rad) * 2),
                    at.yaw() + 180.0F);
            return;
        }

        player.teleport(TeleportTransition.createDefault(player, TeleportTransition.DO_NOTHING));
    }

    /** 접속할 때(시험도 부른다). */
    public void onJoin(ServerPlayer player) {

        // 결투 중에 서버가 꺼졌으면 — 맡긴 것 돌려주기, 대결장 안이면 밖으로
        boolean restored = restore(player);
        if (restored) {
            player.sendSystemMessage(prefix("결투").append(Component.literal("결투 때 맡긴 인벤토리를 돌려받았습니다")
                    .withStyle(ChatFormatting.WHITE)));
        }
        if (duelOf(player.getUUID()) == null && PvpArena.inWorld(player.level())) {
            sendBack(player);
        }
    }

    /** 나갈 때(시험도 부른다). */
    public void onLeave(ServerPlayer player) {

        UUID id = player.getUUID();
        challenges.removeIf(each -> each.from().equals(id) || each.to().equals(id));
        ffa.forget(id);
        Duel duel = duelOf(id);

        if (duel != null) {
            // 나간 쪽은 기권 — 남은 쪽이 이긴다. 나간 사람 인벤토리는 여기서 돌려준다(저장 전)
            if (duel.mode == MODE_KIT) {
                restore(player);
            }
            Vitals vitals = duel.vitals.get(id);
            if (vitals != null) {
                vitals.apply(player);
            }
            finishLeft(duel, id);
        }
    }

    /** 한 사람이 나가 끝난 결투 — 나간 사람은 다음 접속 때 밖으로 간다(돌아갈 자리는 DB 에 남겨 둔다). */
    private void finishLeft(Duel duel, UUID left) {

        rooms[duel.room] = null;
        UUID winner = duel.other(left);
        String winnerName = winner.equals(duel.a) ? duel.aName : duel.bName;
        String leftName = left.equals(duel.a) ? duel.aName : duel.bName;
        boolean paid = pairPaid(duel.a, duel.b);
        record(winner, winnerName, paid ? DUEL_WIN : 0, 0, 0, 1, 0);
        record(left, leftName, 0, 0, 0, 0, 1);

        ServerPlayer stay = server.getPlayerList().getPlayer(winner);
        if (stay != null) {
            if (duel.mode == MODE_KIT) {
                restore(stay);
            }
            Vitals vitals = duel.vitals.get(winner);
            stay.clearFire();
            if (vitals != null) {
                vitals.apply(stay);
            }
            stay.sendSystemMessage(prefix("결투").append(Component.literal(leftName + "님이 나가서 이겼습니다 ")
                    .withStyle(ChatFormatting.WHITE)).append(paid ? Component.literal("PVP 코인 +" + DUEL_WIN)
                    .withStyle(ChatFormatting.GOLD) : Component.empty()));
            sendBack(stay);
            if (paid) {
                onDuelWon.accept(stay);
            }
        }

        clearRoom(duel);
        ServerMod.LOGGER.info("결투 끝: {} 나감 — {} 승", leftName, winnerName);
    }

    // =========================
    // 틱
    // =========================

    public void tick() {

        if (server == null) {
            return;
        }

        ticks++;
        tickDuels();
        ffa.tick(server, now());

        if (ticks % 5 == 0) {
            checkExits();
        }
        if (ticks % 20 == 0) {
            expire();
        }
    }

    // =========================
    // PVP 코인 · 기록 · 상점
    // =========================

    public Stats stats(UUID id) {

        try (PreparedStatement statement = database.getConnection().prepareStatement(
                "SELECT coins, kills, deaths, wins, losses FROM pvp_players WHERE uuid = ?")) {
            statement.setString(1, id.toString());
            try (ResultSet result = statement.executeQuery()) {
                if (result.next()) {
                    return new Stats(result.getLong("coins"), result.getInt("kills"), result.getInt("deaths"),
                            result.getInt("wins"), result.getInt("losses"));
                }
            }
        } catch (SQLException e) {
            ServerMod.LOGGER.error("PVP 기록을 읽지 못했습니다: {}", id, e);
        }
        return new Stats(0, 0, 0, 0, 0);
    }

    public long coins(UUID id) {
        return stats(id).coins();
    }

    /** 기록에 더한다(없으면 만든다). 코인은 음수도 된다(관리자 명령 · 사기) — 0 밑으로는 안 내려간다. */
    boolean record(UUID id, String name, long coins, int kills, int deaths, int wins, int losses) {

        try (PreparedStatement statement = database.getConnection().prepareStatement(
                "INSERT INTO pvp_players (uuid, name, coins, kills, deaths, wins, losses) VALUES (?, ?, MAX(0, ?), ?, ?, ?, ?) "
                        + "ON CONFLICT (uuid) DO UPDATE SET name = COALESCE(excluded.name, name), "
                        + "coins = MAX(0, coins + ?), kills = kills + excluded.kills, deaths = deaths + excluded.deaths, "
                        + "wins = wins + excluded.wins, losses = losses + excluded.losses")) {
            statement.setString(1, id.toString());
            statement.setString(2, name);
            statement.setLong(3, coins);
            statement.setInt(4, kills);
            statement.setInt(5, deaths);
            statement.setInt(6, wins);
            statement.setInt(7, losses);
            statement.setLong(8, coins);
            statement.executeUpdate();
            return true;
        } catch (SQLException e) {
            ServerMod.LOGGER.error("PVP 기록을 적지 못했습니다: {}", id, e);
            return false;
        }
    }

    /** 관리자 명령 — PVP 코인을 더하거나 뺀다. */
    public boolean addCoins(UUID id, String name, long amount) {
        return record(id, name, amount, 0, 0, 0, 0);
    }

    public enum BuyResult { BOUGHT, OWNED, NOT_ENOUGH, UNKNOWN, FAILED }

    public BuyResult buy(ServerPlayer player, int index) {

        if (index < 0 || index >= SHOP.size()) {
            return BuyResult.UNKNOWN;
        }

        Offer offer = SHOP.get(index);
        UUID id = player.getUUID();

        if (nameStyles.owns(player, offer.title())) {
            return BuyResult.OWNED;
        }

        if (!spend(id, offer.price())) {
            return BuyResult.NOT_ENOUGH;
        }

        if (!nameStyles.grant(id, offer.title().id())) {
            refund(id, offer.price());
            return BuyResult.FAILED;
        }

        Sounds.buy(player);
        return BuyResult.BOUGHT;
    }

    /** PVP 코인을 한 번에 뺀다 — 모자라면(또는 못 적으면) 아무것도 안 바뀌고 false. */
    boolean spend(UUID id, long amount) {
        try (PreparedStatement statement = database.getConnection().prepareStatement(
                "UPDATE pvp_players SET coins = coins - ? WHERE uuid = ? AND coins >= ?")) {
            statement.setLong(1, amount);
            statement.setString(2, id.toString());
            statement.setLong(3, amount);
            return statement.executeUpdate() > 0;
        } catch (SQLException e) {
            ServerMod.LOGGER.error("PVP 코인을 빼지 못했습니다: {}", id, e);
            return false;
        }
    }

    /** 뺀 뒤에 못 준 것 — 되돌린다. */
    void refund(UUID id, long amount) {
        record(id, null, amount, 0, 0, 0, 0);
    }

    public boolean owns(ServerPlayer player, Title title) {
        return nameStyles.owns(player, title);
    }

    // =========================
    // 도움
    // =========================

    public static String modeName(int mode) {
        return mode == MODE_KIT ? "같은 장비" : "내 장비";
    }

    static MutableComponent prefix(String what) {
        return Component.literal("[" + what + "] ").withStyle(ChatFormatting.RED);
    }

    private static MutableComponent button(String label, ChatFormatting color, String command, String hover) {
        return Component.literal(label).withStyle(style -> style.withColor(color).withBold(true)
                .withClickEvent(new ClickEvent.RunCommand(command))
                .withHoverEvent(new HoverEvent.ShowText(Component.literal(hover))));
    }

    static void title(ServerPlayer player, Component text) {
        player.connection.send(new ClientboundSetTitlesAnimationPacket(0, 16, 4));
        player.connection.send(new ClientboundSetTitleTextPacket(text));
    }

    static void teleport(ServerPlayer player, ServerLevel level, Vec3 pos, float yaw) {
        player.teleport(new TeleportTransition(level, pos, Vec3.ZERO, yaw, 0.0F, TeleportTransition.DO_NOTHING));
        // 쓰러져 체력을 되돌린 바로 그 틱에 다른 월드로 옮기면 화면이 옛 체력(1 등)을 잠깐 보였다(10-15 클라이언트 둘 시험) — 다시 보낸다
        player.resetSentInfo();
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.6F, 1.2F);
    }

    private void createTables() {
        try (Statement statement = database.getConnection().createStatement()) {
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS pvp_players (
                        uuid TEXT PRIMARY KEY,
                        name TEXT,
                        coins INTEGER NOT NULL DEFAULT 0,
                        kills INTEGER NOT NULL DEFAULT 0,
                        deaths INTEGER NOT NULL DEFAULT 0,
                        wins INTEGER NOT NULL DEFAULT 0,
                        losses INTEGER NOT NULL DEFAULT 0
                    )""");
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS pvp_stash (
                        uuid TEXT PRIMARY KEY,
                        items TEXT NOT NULL
                    )""");
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS pvp_returns (
                        uuid TEXT PRIMARY KEY,
                        dim TEXT NOT NULL,
                        x REAL NOT NULL,
                        y REAL NOT NULL,
                        z REAL NOT NULL,
                        yaw REAL NOT NULL
                    )""");
            skins.createTables(statement);
        } catch (SQLException e) {
            ServerMod.LOGGER.error("대결장 표를 만들지 못했습니다.", e);
        }
    }

    /** 시험용 — 진행 중인 결투들. */
    public List<Duel> duels() {
        List<Duel> list = new ArrayList<>();
        for (Duel duel : rooms) {
            if (duel != null) {
                list.add(duel);
            }
        }
        return list;
    }

    /** 시험용 — 쌓인 쿨다운 · 하루 보상 수를 비운다. */
    public void resetLimits() {
        killRewards.clear();
        pairRewards.clear();
        lastFight.clear();
    }
}
