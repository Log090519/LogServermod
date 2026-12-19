package kr.servermod.story;

import kr.servermod.ServerMod;
import kr.servermod.database.Database;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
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
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.phys.Vec3;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 스토리 모드(10-29 사용자) — 원정대장 창에서 싱글/멀티 · 난이도를 골라 「시작」하면 <b>모험 모드</b>로 자기 판의 설산({@link Expedition})에
 * 들어가고, 퀘스트 · 상점 등은 막힌다({@link #active}). 나오는 길은 셋 — 그 장을 끝냄 · 설산 원정대장 우클릭 · 하드코어에서 죽음 —
 * 모두 <b>들어가기 전 본 월드 자리 · 원래 게임 모드</b>로.
 *
 * <ul>
 *   <li>들어가기 전 상태는 DB {@code story_mode} — 서버가 꺼졌다 켜져도 · 나갔다 들어와도 스토리 모드 그대로(판 월드가 없어졌으면 새로 띄워 지금 단계 자리로)</li>
 *   <li>접속이 끊기면(10-31 사용자) 10분 안에 다시 오면 그 판 그대로 — 판은 사람이 다 나가도 10분 동안 닫지 않는다. 10분이 넘으면
 *       스토리 모드를 끝내고 들어가기 전 자리로(진행은 남는다). 끊긴 때는 DB {@code story_left}(서버가 꺼졌다 켜져도 센다)</li>
 *   <li>들어갈 때 진행 중이던 퀘스트는 취소된다(10-31 사용자 — 같은 퀘스트를 다시 받을 수 있고 오늘 받은 횟수도 돌려준다)</li>
 *   <li>죽음은 막는다(물건을 안 떨어뜨림 — 장비 규칙은 사용자가 이야기를 쓴 뒤 정한다). 하드코어 = 그 장 처음으로 · 본 월드로, 아니면 그 장 캠프에서 다시</li>
 *   <li>난이도 = 받는 피해 × · 주는 피해 ÷ ({@link Difficulty}, 믹스인 {@code LivingEntityDamageMixin})</li>
 *   <li>판 월드에 그 판 사람이 아닌 사람(관리자 빼고)은 스폰으로, 스토리 모드인데 판 밖에 있으면(관리자 tp 등) 게임 모드만 되돌려 끝낸다</li>
 * </ul>
 */
public final class StoryMode {

    /** 들어가기 전 상태 — 나올 때 돌려놓는다. */
    record State(int chapter, Difficulty difficulty, boolean multi, ResourceKey<Level> world, double x, double y, double z,
                 float yaw, GameType gameMode) {
    }

    /** 판 하나 = 설산 월드 하나 + 사람들. 싱글은 한 사람, 멀티는 한 방. */
    public static final class Run {

        public final int id;
        public final int chapter;
        public final Difficulty difficulty;
        public final boolean multi;
        final Set<UUID> members = new LinkedHashSet<>();
        /** 사람이 다 끊겨 나간 틱(0 = 사람이 있음) — {@link #GRACE_TICKS} 가 지나면 닫는다. */
        int emptySince;

        Run(int id, int chapter, Difficulty difficulty, boolean multi) {
            this.id = id;
            this.chapter = chapter;
            this.difficulty = difficulty;
            this.multi = multi;
        }

        public ServerLevel level() {
            return Expedition.level(id);
        }

        public Set<UUID> members() {
            return Set.copyOf(members);
        }
    }

    public enum Reason {
        /** 장을 끝냄. */
        DONE,
        /** 설산 원정대장에게 돌아가겠다고 함. */
        LEFT,
        /** 하드코어에서 쓰러짐. */
        HARDCORE,
        /** 판 밖에 와 있음(관리자 tp 등) — 자리는 그대로, 게임 모드만. */
        STRAY,
        /** 접속이 10분 넘게 끊겼다 돌아옴. */
        TIMEOUT,
        /** 원정 제안을 거절함(프롤로그 어부) — 본 월드 그 자리 그대로, 게임 모드만. */
        DECLINED,
        /** 거절하고 기다리게 한 시간이 지남(프롤로그 썰매꾼 3분) — 본 월드 그 자리 그대로, 진행은 남음. */
        EXPIRED
    }

    /** 접속이 끊겨도 판을 붙잡아 두는 시간 — 10분(10-31 사용자). */
    static final long GRACE_MS = 10 * 60 * 1000L;
    static final int GRACE_TICKS = 10 * 60 * 20;

    /** 장을 끝낸 뒤 끝 대사를 읽을 시간(틱). */
    static final int DONE_DELAY = 100;

    private static StoryMode current;

    private final Database database;
    private final StoryManager story;

    private MinecraftServer server;
    private int nextRun = 1;
    private int ticks;

    private final Map<Integer, Run> runs = new HashMap<>();
    private final Map<UUID, Run> runOf = new HashMap<>();
    /** 끊겨 나간 사람의 판 — 본 월드 단계에서 끊겼다 10분 안에 오면 그 판으로(판 월드에 있지 않아 월드로는 못 찾는다). */
    private final Map<UUID, Integer> lastRun = new HashMap<>();
    private final Map<UUID, State> states = new HashMap<>();
    /** 장을 끝낸 사람 — 이 틱이 되면 내보낸다. */
    private final Map<UUID, Integer> leaving = new HashMap<>();
    /**
     * 막 접속한 사람 — 다음 틱에 판으로 보낸다. 접속 사건(JOIN) 안에서 다른 월드로 보내면 바닐라가 그 뒤에 사람을 (이미 옮겨 간) 월드에
     * 한 번 더 넣어서, 나중에 나와도 판 월드 사람 목록에 남고 판을 지울 때 Fantasy 가 스폰으로 또 보냈다(10-29 재시작 시험).
     */
    private final Set<UUID> joining = new LinkedHashSet<>();
    /** 시험용 가짜 플레이어 — 접속 목록에 없어서 판 사람을 찾을 때 대신 본다. */
    private final Map<UUID, ServerPlayer> standIns = new HashMap<>();

    StoryMode(Database database, StoryManager story) {
        this.database = database;
        this.story = story;
    }

    public static StoryMode current() {
        return current;
    }

    void onServerStarted(MinecraftServer server) {
        this.server = server;
        current = this;
        createTable();
        runs.clear();
        runOf.clear();
        lastRun.clear();
        states.clear();
        leaving.clear();
        joining.clear();
        nextRun = Expedition.cleanUp(server);
    }

    void register() {
        ServerLivingEntityEvents.ALLOW_DEATH.register((entity, source, amount) ->
                !(entity instanceof ServerPlayer player) || !rescue(player));
        // 주민 · 떠돌이 상인 거래 막기(이야기 주민은 StoryManager 가 먼저 받는다)
        UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
            if (!level.isClientSide() && player instanceof ServerPlayer serverPlayer && entity instanceof AbstractVillager
                    && active(serverPlayer)) {
                if (hand == InteractionHand.MAIN_HAND) {
                    deny(serverPlayer);
                }
                return InteractionResult.FAIL;
            }
            return InteractionResult.PASS;
        });
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> joining.add(handler.getPlayer().getUUID()));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> onLeave(handler.getPlayer()));
    }

    // =========================
    // 묻기
    // =========================

    /** 스토리 모드인지 — 퀘스트 · 상점 · 결투 · 귀환 주문서 · 주민 거래가 본다. */
    public static boolean active(ServerPlayer player) {
        return current != null && current.states.containsKey(player.getUUID());
    }

    /** 막을 때 한 줄. */
    public static void deny(ServerPlayer player) {
        player.sendOverlayMessage(Component.literal("스토리 모드에서는 쓸 수 없습니다").withStyle(ChatFormatting.RED));
    }

    public Run runOf(ServerPlayer player) {
        return runOf.get(player.getUUID());
    }

    public Difficulty difficulty(ServerPlayer player) {
        State state = states.get(player.getUUID());
        return state == null ? null : state.difficulty();
    }

    /** 같은 판에 있는 사람들(자기 포함, 접속 중인 사람만). 판이 없으면 자기 하나. */
    List<ServerPlayer> party(ServerPlayer player) {
        Run run = runOf.get(player.getUUID());
        if (run == null || !run.multi) {
            return List.of(player);
        }
        List<ServerPlayer> out = new ArrayList<>();
        for (UUID id : run.members) {
            ServerPlayer member = find(id);
            if (member != null) {
                out.add(member);
            }
        }
        return out.isEmpty() ? List.of(player) : out;
    }

    /** 접속한 사람(시험이면 가짜 플레이어). */
    public ServerPlayer find(UUID id) {
        ServerPlayer player = server.getPlayerList().getPlayer(id);
        return player != null ? player : standIns.get(id);
    }

    /** 시험용 — 이 가짜 플레이어를 그 사람으로 친다(판 사람 찾기 · 방 출발). null 이면 모두 지움. */
    public void standIn(ServerPlayer player) {
        if (player == null) {
            standIns.clear();
        } else {
            standIns.put(player.getUUID(), player);
        }
    }

    /** 시험용 — 판 하나. */
    public Run run(int id) {
        return runs.get(id);
    }

    /** 열린 판 모두. */
    public List<Run> runs() {
        return List.copyOf(runs.values());
    }

    /** 시험용 — 열린 판 수. */
    public int openRuns() {
        return runs.size();
    }

    // =========================
    // 들어가기 · 나오기
    // =========================

    /**
     * 판을 하나 열고 사람들을 스토리 모드로 들여보낸다. 이미 스토리 모드인 사람은 빠진다. 멀티면 그 장을 아직 안 끝낸 사람의 진행을
     * 그 장 처음으로 맞춘다(한 판을 같이). 못 열면 null.
     */
    public Run enter(List<ServerPlayer> players, int chapterNumber, Difficulty difficulty, boolean multi) {

        StoryChapter chapter = story.chapter(chapterNumber);
        List<ServerPlayer> going = players.stream().filter(p -> !active(p)).toList();
        if (chapter == null || going.isEmpty()) {
            return null;
        }

        if (!chapter.difficulty()) {
            difficulty = Difficulty.NORMAL;
        }
        Run run = new Run(nextRun++, chapterNumber, difficulty, multi);
        ServerLevel level = Expedition.open(server, run.id, chapter.land(), chapter.nightClock());
        if (level == null) {
            for (ServerPlayer player : going) {
                player.sendSystemMessage(Component.literal("원정 땅을 열지 못했습니다. 관리자에게 알려 주세요.").withStyle(ChatFormatting.RED));
            }
            return null;
        }
        runs.put(run.id, run);

        for (ServerPlayer player : going) {
            State state = new State(chapterNumber, difficulty, multi, player.level().dimension(), player.getX(), player.getY(),
                    player.getZ(), player.getYRot(), player.gameMode());
            states.put(player.getUUID(), state);
            save(player.getUUID(), state);
            run.members.add(player.getUUID());
            runOf.put(player.getUUID(), run);
            if (multi) {
                story.restart(player.getUUID(), chapterNumber);
            }
        }
        for (ServerPlayer player : going) {
            cancelQuest(player);
            player.setGameMode(GameType.ADVENTURE);
            story.arrive(player, chapter, level);
        }
        return run;
    }

    /** 스토리 모드를 끝낸다 — 들어가기 전 자리 · 게임 모드로(STRAY 면 자리는 그대로). */
    public void exit(ServerPlayer player, Reason reason) {

        UUID id = player.getUUID();
        StoryTimer.forget(id);
        State state = states.remove(id);
        leaving.remove(id);
        if (state == null) {
            return;
        }
        delete(id);
        deleteLeft(id);
        Run run = runOf.remove(id);
        ServerMod.LOGGER.info("스토리 모드 끝 — {} ({}) → {} {}, {}, {}", player.getName().getString(), reason,
                state.world().identifier(), (int) state.x(), (int) state.y(), (int) state.z());

        if (reason != Reason.STRAY && reason != Reason.DECLINED && reason != Reason.EXPIRED) {
            ServerLevel back = server.getLevel(state.world());
            if (back == null || Expedition.isRun(state.world())) {
                player.teleport(TeleportTransition.createDefault(player, TeleportTransition.DO_NOTHING));
            } else {
                player.teleport(new TeleportTransition(back, new Vec3(state.x(), state.y(), state.z()), Vec3.ZERO, state.yaw(), 0F,
                        TeleportTransition.DO_NOTHING));
            }
            player.level().playSound(null, player.blockPosition(), SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.6f, 1.2f);
        }
        player.setGameMode(state.gameMode());
        // 원정 물건은 본 월드로 안 나온다 — 지도 · 일기장 · 채집 가위 · 원정 땅에서 생긴 것을 걷는다(11-05 사용자)
        story.items().ensure(player);
        // 위쪽 막대를 원정 목표에서 퀘스트로 되돌린다(들어갈 때 취소돼서 보통은 숨김)
        kr.servermod.quest.QuestManager quests = kr.servermod.quest.QuestManager.instance();
        if (quests != null) {
            quests.updateHud(player);
        }

        String text = switch (reason) {
            case DONE -> "원정을 마치고 돌아왔습니다.";
            case LEFT -> "본 월드로 돌아왔습니다. 진행은 그대로 남아 있습니다.";
            case HARDCORE -> "쓰러졌습니다… 하드코어라 이 장을 처음부터 다시 해야 합니다.";
            case STRAY -> "설산 밖이라 스토리 모드를 끝냈습니다.";
            case TIMEOUT -> "접속이 10분 넘게 끊겨서 스토리 모드를 끝냈습니다. 진행은 그대로 남아 있습니다.";
            case DECLINED -> "원정을 떠나지 않기로 했습니다. 스토리 모드를 끝냈습니다.";
            case EXPIRED -> "썰매꾼이 더 기다리지 않았습니다. 스토리 모드를 끝냈습니다. 진행은 그대로 남아 있습니다.";
        };
        player.sendSystemMessage(Component.literal(text).withStyle(reason == Reason.HARDCORE ? ChatFormatting.RED : ChatFormatting.AQUA));

        if (run != null) {
            run.members.remove(id);
            if (run.members.isEmpty()) {
                closeRun(run);
            }
        }
    }

    /** 장을 끝냄 — 끝 대사를 읽을 시간을 두고 내보낸다. */
    void finishLater(ServerPlayer player) {
        leaving.put(player.getUUID(), ticks + DONE_DELAY);
        player.sendSystemMessage(Component.literal("잠시 뒤 본 월드로 돌아갑니다.").withStyle(ChatFormatting.GRAY));
    }

    /** 장 끝 장면이 어두운 채로 끝났을 때 — 화면이 어두운 동안 바로 본 월드로(11-10). */
    void finishSoon(ServerPlayer player) {
        leaving.put(player.getUUID(), ticks + 6);
    }

    private void closeRun(Run run) {
        runs.remove(run.id);
        Expedition.close(run.id);
    }

    /** 접속 다음 틱 — 스토리 모드였으면 판으로(판이 없어졌으면 새로 띄워 지금 단계 자리로). 아니면서 판 월드에 있으면 스폰으로. */
    void onJoin(ServerPlayer player) {

        State state = load(player.getUUID());
        if (state == null) {
            if (Expedition.isRun(player.level().dimension()) && !isAdmin(player)) {
                player.teleport(TeleportTransition.createDefault(player, TeleportTransition.DO_NOTHING));
            }
            return;
        }
        states.put(player.getUUID(), state);

        // 10분 넘게 끊겼다 옴 — 스토리 모드를 끝내고 들어가기 전 자리로(10-31 사용자)
        long leftAt = loadLeft(player.getUUID());
        deleteLeft(player.getUUID());
        if (leftAt > 0 && System.currentTimeMillis() - leftAt > GRACE_MS) {
            exit(player, Reason.TIMEOUT);
            return;
        }
        // 끝 대사를 읽다 끊김 — 이미 끝낸 장이면 그냥 돌려보낸다
        if (story.done(player.getUUID(), state.chapter())) {
            exit(player, Reason.DONE);
            return;
        }

        // 10분 안에 돌아옴 — 그 판이 아직 있으면 그대로(본 월드 단계면 판 월드가 아니라 끊길 때 적어 둔 판)
        int was = Expedition.runOf(player.level().dimension());
        Integer last = lastRun.remove(player.getUUID());
        boolean home = story.atHome(player.getUUID(), state.chapter()) && player.level().dimension() == Level.OVERWORLD;
        Run alive = runs.get(home && last != null ? last : was);
        if (alive != null && (home || alive.level() == player.level())) {
            alive.members.add(player.getUUID());
            alive.emptySince = 0;
            runOf.put(player.getUUID(), alive);
            story.showBar(player);
            return;
        }
        resume(player, state);
    }

    /** 새 판(혼자)을 띄워 지금 단계 자리로. */
    private void resume(ServerPlayer player, State state) {

        StoryChapter chapter = story.chapter(state.chapter());
        Run run = new Run(nextRun++, state.chapter(), state.difficulty(), false);
        ServerLevel level = chapter == null ? null : Expedition.open(server, run.id, chapter.land(), chapter.nightClock());
        if (level == null) {
            // 장이 없어졌거나 땅이 없음 — 갇히지 않게 그냥 끝낸다
            states.put(player.getUUID(), state);
            exit(player, Reason.LEFT);
            return;
        }
        runs.put(run.id, run);
        run.members.add(player.getUUID());
        runOf.put(player.getUUID(), run);
        if (state.multi()) {
            State solo = new State(state.chapter(), state.difficulty(), false, state.world(), state.x(), state.y(), state.z(),
                    state.yaw(), state.gameMode());
            states.put(player.getUUID(), solo);
            save(player.getUUID(), solo);
        }
        player.setGameMode(GameType.ADVENTURE);
        story.arrive(player, chapter, level);
    }

    /** 접속이 끊김 — 끊긴 때를 적고, 판은 사람이 다 나가도 10분 동안 붙잡아 둔다(그 안에 돌아오면 그대로). */
    void onLeave(ServerPlayer player) {
        joining.remove(player.getUUID());
        Run run = runOf.remove(player.getUUID());
        boolean wasActive = states.remove(player.getUUID()) != null;
        leaving.remove(player.getUUID());
        if (wasActive) {
            saveLeft(player.getUUID(), System.currentTimeMillis());
        }
        if (run != null) {
            lastRun.put(player.getUUID(), run.id);
            run.members.remove(player.getUUID());
            if (run.members.isEmpty()) {
                run.emptySince = Math.max(1, ticks);
            }
        }
    }

    /** 시험용 — 접속이 끊긴 것처럼 · 다시 들어온 것처럼(다음 틱이 아니라 바로) · 끊긴 때를 이만큼 앞당김. */
    public void leaveForTest(ServerPlayer player) {
        onLeave(player);
    }

    public void joinForTest(ServerPlayer player) {
        onJoin(player);
    }

    public void ageLeftForTest(UUID id, long ms) {
        long leftAt = loadLeft(id);
        if (leftAt > 0) {
            saveLeft(id, leftAt - ms);
        }
    }

    /** 들어갈 때 진행 중이던 퀘스트를 취소한다(10-31 사용자). */
    private static void cancelQuest(ServerPlayer player) {
        kr.servermod.quest.QuestManager quests = kr.servermod.quest.QuestManager.instance();
        if (quests != null && quests.cancelActive(player)) {
            player.sendSystemMessage(Component.literal("진행 중이던 퀘스트를 취소했습니다. 같은 퀘스트를 다시 받을 수 있습니다.")
                    .withStyle(ChatFormatting.GRAY));
        }
    }

    // =========================
    // 매 틱 · 죽음 · 피해
    // =========================

    void tick() {

        if (server == null) {
            return;
        }
        ticks++;

        for (UUID id : List.copyOf(joining)) {
            joining.remove(id);
            ServerPlayer player = server.getPlayerList().getPlayer(id);
            if (player != null) {
                onJoin(player);
            }
        }

        for (Iterator<Map.Entry<UUID, Integer>> it = leaving.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<UUID, Integer> each = it.next();
            if (ticks >= each.getValue()) {
                it.remove();
                ServerPlayer player = server.getPlayerList().getPlayer(each.getKey());
                if (player != null) {
                    exit(player, Reason.DONE);
                }
            }
        }

        if (ticks % 20 != 0) {
            return;
        }
        // 사람이 다 끊겨 나간 판 — 10분이 지나도 아무도 안 돌아오면 닫는다
        for (Run run : List.copyOf(runs.values())) {
            if (run.members.isEmpty() && run.emptySince > 0 && ticks - run.emptySince >= GRACE_TICKS) {
                closeRun(run);
            }
        }
        for (ServerPlayer player : List.copyOf(server.getPlayerList().getPlayers())) {
            boolean inRun = Expedition.isRun(player.level().dimension());
            Run run = runOf.get(player.getUUID());
            State state = states.get(player.getUUID());
            if (state != null) {
                // 대사를 다 읽기를 기다리는 동안(읽은 뒤 옮기기 · 장면 · 끝 대사)은 자리를 따지지 않는다. 예전엔 이때 아래
                // "스토리 모드가 아닌 사람" 쪽으로 빠져 판 밖 스폰으로 보냈고, 다 읽은 뒤엔 판 밖이라고 끝냈다(11-08 1장 전투 대사)
                if (StoryDialog.waiting(player)) {
                    continue;
                }
                // 본 월드 단계(원정 기지의 어부 · 썰매꾼)는 본 월드에 있어야, 그 뒤는 자기 판 월드에 있어야 한다
                boolean home = story.atHome(player.getUUID(), state.chapter());
                if (home ? player.level().dimension() != Level.OVERWORLD : !inRun || run == null || run.level() != player.level()) {
                    exit(player, Reason.STRAY);
                }
            } else if (inRun && !isAdmin(player)) {
                player.teleport(TeleportTransition.createDefault(player, TeleportTransition.DO_NOTHING));
            }
        }
    }

    /** 스토리 모드에서 쓰러지려 함 — 막고 하드코어면 본 월드로 · 그 장 처음으로, 아니면 그 장 캠프로. 막았으면 true. */
    boolean rescue(ServerPlayer player) {

        State state = states.get(player.getUUID());
        if (state == null) {
            return false;
        }
        player.setHealth(player.getMaxHealth());
        player.clearFire();
        player.removeAllEffects();
        player.getFoodData().setFoodLevel(20);

        if (state.difficulty() == Difficulty.HARDCORE) {
            story.restart(player.getUUID(), state.chapter());
            exit(player, Reason.HARDCORE);
        } else {
            Run run = runOf.get(player.getUUID());
            StoryChapter chapter = story.chapter(state.chapter());
            if (run != null && run.level() != null && chapter != null) {
                story.toCamp(player, chapter, run.level());
            }
            player.sendSystemMessage(Component.literal("쓰러졌습니다… 캠프에서 다시 일어났습니다.").withStyle(ChatFormatting.GRAY));
        }
        return true;
    }

    /** 피해 배수 — 스토리 모드인 사람이 받는 피해 ×, 그 사람이 주는 피해 ÷. 믹스인이 부른다. */
    public static float scale(LivingEntity target, DamageSource source, float amount) {

        if (current == null) {
            return amount;
        }
        if (target instanceof ServerPlayer player) {
            State state = current.states.get(player.getUUID());
            if (state != null && !(source.getEntity() instanceof ServerPlayer)) {
                return amount * state.difficulty().taken;
            }
            return amount;
        }
        if (source.getEntity() instanceof ServerPlayer attacker) {
            State state = current.states.get(attacker.getUUID());
            if (state != null) {
                return amount / state.difficulty().dealt;
            }
        }
        return amount;
    }

    static boolean isAdmin(ServerPlayer player) {
        return player.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER);
    }

    // =========================
    // DB
    // =========================

    private void createTable() {
        try (var statement = database.getConnection().createStatement()) {
            statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS story_mode (
                        uuid TEXT PRIMARY KEY,
                        chapter INTEGER NOT NULL,
                        difficulty INTEGER NOT NULL,
                        multi INTEGER NOT NULL,
                        world TEXT NOT NULL,
                        x REAL NOT NULL,
                        y REAL NOT NULL,
                        z REAL NOT NULL,
                        yaw REAL NOT NULL,
                        game_mode TEXT NOT NULL
                    )""");
        } catch (SQLException e) {
            ServerMod.LOGGER.error("스토리 모드 표를 만들지 못했습니다", e);
        }
        // 접속이 끊긴 때(10-31) — 새 표라 옛 DB 도 그대로 둔다
        try (var statement = database.getConnection().createStatement()) {
            statement.executeUpdate("CREATE TABLE IF NOT EXISTS story_left (uuid TEXT PRIMARY KEY, left_at INTEGER NOT NULL)");
        } catch (SQLException e) {
            ServerMod.LOGGER.error("스토리 모드 끊김 표를 만들지 못했습니다", e);
        }
    }

    private void saveLeft(UUID id, long at) {
        try (PreparedStatement statement = database.getConnection().prepareStatement(
                "INSERT OR REPLACE INTO story_left (uuid, left_at) VALUES (?, ?)")) {
            statement.setString(1, id.toString());
            statement.setLong(2, at);
            statement.executeUpdate();
        } catch (SQLException e) {
            ServerMod.LOGGER.error("스토리 모드 끊긴 때를 저장하지 못했습니다", e);
        }
    }

    /** 끊긴 때(밀리초) — 없으면 0. */
    private long loadLeft(UUID id) {
        try (PreparedStatement statement = database.getConnection().prepareStatement("SELECT left_at FROM story_left WHERE uuid = ?")) {
            statement.setString(1, id.toString());
            try (ResultSet row = statement.executeQuery()) {
                return row.next() ? row.getLong(1) : 0;
            }
        } catch (SQLException e) {
            ServerMod.LOGGER.error("스토리 모드 끊긴 때를 읽지 못했습니다", e);
            return 0;
        }
    }

    private void deleteLeft(UUID id) {
        try (PreparedStatement statement = database.getConnection().prepareStatement("DELETE FROM story_left WHERE uuid = ?")) {
            statement.setString(1, id.toString());
            statement.executeUpdate();
        } catch (SQLException e) {
            ServerMod.LOGGER.error("스토리 모드 끊긴 때를 지우지 못했습니다", e);
        }
    }

    private void save(UUID id, State state) {
        ServerMod.LOGGER.info("스토리 모드 저장 — {} · {}장 {} · 돌아갈 곳 {} {}, {}, {}", id, state.chapter(), state.difficulty().label,
                state.world().identifier(), (int) state.x(), (int) state.y(), (int) state.z());
        try (PreparedStatement statement = database.getConnection().prepareStatement(
                "INSERT OR REPLACE INTO story_mode (uuid, chapter, difficulty, multi, world, x, y, z, yaw, game_mode) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)")) {
            statement.setString(1, id.toString());
            statement.setInt(2, state.chapter());
            statement.setInt(3, state.difficulty().ordinal());
            statement.setInt(4, state.multi() ? 1 : 0);
            statement.setString(5, state.world().identifier().toString());
            statement.setDouble(6, state.x());
            statement.setDouble(7, state.y());
            statement.setDouble(8, state.z());
            statement.setFloat(9, state.yaw());
            statement.setString(10, state.gameMode().getSerializedName());
            statement.executeUpdate();
        } catch (SQLException e) {
            ServerMod.LOGGER.error("스토리 모드를 저장하지 못했습니다", e);
        }
    }

    private State load(UUID id) {
        try (PreparedStatement statement = database.getConnection().prepareStatement("SELECT * FROM story_mode WHERE uuid = ?")) {
            statement.setString(1, id.toString());
            try (ResultSet row = statement.executeQuery()) {
                if (!row.next()) {
                    return null;
                }
                GameType mode = GameType.byName(row.getString("game_mode"), GameType.SURVIVAL);
                return new State(row.getInt("chapter"), Difficulty.of(row.getInt("difficulty")), row.getInt("multi") != 0,
                        ResourceKey.create(Registries.DIMENSION, Identifier.parse(row.getString("world"))),
                        row.getDouble("x"), row.getDouble("y"), row.getDouble("z"), row.getFloat("yaw"), mode);
            }
        } catch (SQLException e) {
            ServerMod.LOGGER.error("스토리 모드를 읽지 못했습니다", e);
            return null;
        }
    }

    private void delete(UUID id) {
        try (PreparedStatement statement = database.getConnection().prepareStatement("DELETE FROM story_mode WHERE uuid = ?")) {
            statement.setString(1, id.toString());
            statement.executeUpdate();
        } catch (SQLException e) {
            ServerMod.LOGGER.error("스토리 모드를 지우지 못했습니다", e);
        }
    }
}
