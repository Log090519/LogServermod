package kr.servermod.story;

import com.google.gson.JsonParser;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import kr.servermod.ServerMod;
import kr.servermod.coin.CoinManager;
import kr.servermod.database.Database;
import kr.servermod.mixin.BlockDisplayAccessor;
import kr.servermod.name.NameStyleManager;
import kr.servermod.npc.PlaceCommands;
import kr.servermod.quest.QuestManager;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ClientboundGameEventPacket;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.util.Unit;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.entity.Interaction;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 원정 이야기(10-27 사용자 — 11-01 부터 주 1장 · 12장, 이야기는 사용자가 쓴다). 진행은 사람마다 따로 — 혼자 해도 여럿이 해도 똑같다.
 *
 * <ul>
 *   <li>장: {@code chapter_00.json} = 프롤로그(10-29 사용자 — 오픈 11-01 부터 첫 주는 프롤로그만, 1장은 11-08), 1~12장.
 *       {@code log_servermod/story/chapter_NN.json}(모드 안) — 서버의 {@code config/log_servermod-story/chapter_NN.json} 이 있으면 그걸
 *       먼저(모드를 다시 내지 않고 고쳐 보기, {@code /원정 다시읽기})</li>
 *   <li>열림: {@code opens} 날(한국 시간) 0시부터, 앞 장을 끝낸 사람만. 관리자 {@code /원정 열기 <장>}은 날짜를 무시(서버를 끄면 풀림)</li>
 *   <li>단계: 대사가 나오고 → 목표(talk · go · deliver · kill · inspect)를 하면 → 단계 보상 → 다음 단계 대사. 마지막 뒤엔 끝 대사 · 끝 보상</li>
 *   <li>주민: 열린 장의 주민을 그 자리에 세워 둔다(표식 {@code log_servermod_story_<id>}, 안 움직이고 안 다침). 우클릭 = 말 걸기</li>
 *   <li>잡기는 잡은 사람과 16칸 안에 있던 사람 모두 인정</li>
 *   <li>스토리 모드(10-29, {@link StoryMode}): 마을 원정대장(role gate) = 원정대장 창({@link StoryWindow}) — 싱글/멀티 · 난이도를 골라
 *       자기 판의 설산({@link Expedition})으로. 장 시작은 여기서만. 설산 원정대장(role exit) = 본 월드로 돌아가기. 장을 끝내면 본 월드로</li>
 *   <li>데려가기: 단계의 warp = 대사 뒤 그 자리로, 장의 camp = 들어올 때 · 쓰러졌을 때. 월드 "expedition" = 그 사람의 판 월드</li>
 *   <li>멀티 판은 진행이 하나 — 누가 목표를 해도 같은 단계의 판 사람 모두 다음 단계</li>
 * </ul>
 */
public final class StoryManager {

    private static final int CHAPTERS = 12;
    private static final String TAG_PREFIX = ServerMod.MOD_ID + "_story_";
    /** 창밖 사람(마네킹)의 표 — 이야기 인물이 아니다. */
    private static final String WATCHER_ID = "watcher";
    /** 대사 상자 얼굴이 사람 모양 인물일 때 — "skin:" + 스킨 이름({@code client.StoryDialogScreen}). */
    public static final String SKIN_LOOK = "skin:";
    private static final ZoneId KOREA = ZoneId.of("Asia/Seoul");
    private static final double KILL_SHARE_RADIUS = 16;

    /** 장 파일 "spawn" 으로 불러낸 몹의 표시. */
    private static final String TAG_SPAWN = ServerMod.MOD_ID + "_story_spawned";
    /** 몰래 지나가기 단계의 잠든 몹(2장) — 늘 밤인 판에서도 안 치운다. 몇 번째인지는 TAG_SLEEPER + "_" + 번호. */
    private static final String TAG_SLEEPER = ServerMod.MOD_ID + "_story_sleeper";
    /** 3장 불화살 비의 화살(12-03, {@link StoryVolley}). */
    public static final String TAG_VOLLEY = ServerMod.MOD_ID + "_story_volley";
    /** 까마귀단 옷차림(장 파일 싸움 "outfit": "crow", 12-03) — 검게 물들인 두건 · 웃옷, 이름 「까마귀단」. */
    static final int CROW_BLACK = 0x1B1B22;
    /** 장 파일 주민의 "skin" 이 이것이면 검은 두건 차림 — 창밖 사람과 같은 {@link #HOOD_TEXTURE} 스킨. */
    static final String HOOD_SKIN = "hood";
    /** 검은 두건 스킨 그림(tools/story/skin_hood.py) — 얼굴은 두건 그늘로 덮인다. */
    static final String HOOD_TEXTURE = "log_servermod:entity/story/hood";
    /** 잠든 몹이 깨는 거리(칸) — 서서 다가오면 · 웅크려 다가오면. */
    static final double WAKE_STANDING = 9;
    static final double WAKE_SNEAKING = 2.5;
    /** 깬 몹 둘레 이만큼(칸) 안의 잠든 몹도 같이 깬다. */
    static final double WAKE_CHAIN = 7;

    /** 이만큼 가까이 와야 몹을 불러낸다. */
    private static final double SPAWN_RANGE = 32;
    /** 원정을 떠나려면 이 도전 과제(「다이아몬드로 날 감싸줘」 — 다이아몬드 갑옷 아무거나)를 해야 한다(10-31 사용자). */
    public static final Identifier UNLOCK = Identifier.withDefaultNamespace("story/shiny_gear");
    public static final String LOCKED_TEXT = "도전 과제 [다이아몬드로 날 감싸줘]를 달성해야 원정을 떠날 수 있습니다";
    /** 같은 사람이 이야기 주민을 이만큼(틱) 안에 또 누르면 버린다 — 오른쪽 단추를 누르고 있거나 서버가 늦으면 한 번에 두 번 와서
     *  대사 상자를 창이 밀어내거나 같은 대사가 두 번 붙었다. */
    private static final int TALK_GUARD = 10;
    /** 할 장이 없을 때 시작하는 주민(어부)의 말. */
    public static final String NO_STORY = "지금은 들려줄 이야기가 없네. 다음 원정을 기다려 주게.";

    /** 한 사람의 한 장 진행 — step -1 = 아직 시작 안 함. */
    static final class Progress {
        int step = -1;
        int count;
        boolean done;
    }

    private final Database database;
    private final CoinManager coins;
    private final NameStyleManager styles;

    private final Map<Integer, StoryChapter> chapters = new LinkedHashMap<>();
    private static final Map<String, BlockState> propStates = new HashMap<>();
    private final Set<UUID> blizzard = new HashSet<>();
    private final Set<Integer> forcedOpen = new HashSet<>();
    private final Map<UUID, Map<Integer, Progress>> progress = new HashMap<>();

    private final StoryMode mode;
    private final StoryRooms rooms = new StoryRooms(this);
    private final StoryItems items = new StoryItems(this);
    private final StoryModels models = new StoryModels();
    /** 걸어서 오는 주민(장 파일 주민 칸 "walk", 11-26). */
    private final StoryWalk walks = new StoryWalk();

    /**
     * 떨어지는 중(단계 "fall") — 판 월드 · 묶인 자리 발판 · 끝나는 틱 · 끝난 뒤 할 일 · 대신 떨어지는 그 사람 닮은 마네킹(body, 못 세웠으면 null —
     * 그땐 예전처럼 그 사람이 떨어진다) · 떨어지기 시작한 틱 · 처음 높이 · 용암 윗면.
     */
    private static final class Burning {
        final ServerLevel level;
        final BlockPos pos;
        final int until;
        final Runnable then;
        final Mannequin body;
        final int start;
        final double startY;
        final double lavaY;
        /** 카메라 장면을 보냈나 — 보냈으면 끝난 뒤 할 일은 장면이 끝날 때(쓰러지는 모습을 다 보고). */
        boolean camera;
        boolean splashed;
        boolean died;
        boolean thenDone;

        Burning(ServerLevel level, BlockPos pos, int until, Runnable then, Mannequin body, int start, double startY, double lavaY) {
            this.level = level;
            this.pos = pos;
            this.until = until;
            this.then = then;
            this.body = body;
            this.start = start;
            this.startY = startY;
            this.lavaY = lavaY;
        }

        /** 끝난 뒤 할 일 — 한 번만. */
        void finish() {
            if (!thenDone) {
                thenDone = true;
                then.run();
            }
        }
    }

    /** 대신 떨어지는 마네킹 표시 — 남으면 치운다. */
    private static final String DOUBLE_TAG = ServerMod.MOD_ID + "_story_double";

    private final Map<UUID, Burning> burning = new HashMap<>();
    /** 떨어지기 단계 동안 피해를 안 받는 사람(불 · 용암에 빠져도) — 그 단계가 끝나 되돌아가면 뺀다. */
    private final Set<UUID> unhurt = new HashSet<>();

    /** 지도 단서 한 개 — {@code clues.json} 의 n번째 = 단서 n+1. */
    public record ClueText(String shape, String meaning) {
    }

    private final List<ClueText> clues = new ArrayList<>();

    private MinecraftServer server;
    private int ticks;
    private final Map<UUID, Integer> lastTalk = new HashMap<>();

    /** 묻는 중(talk 목표의 ask) — 대답이 이 장 · 단계일 때만 받는다. */
    private record Asking(int chapter, int step) {
    }

    private final Map<UUID, Asking> asking = new HashMap<>();

    /** 거절하고 기다리게 함(ask 의 wait) — 이 틱까지 그 단계에서 안 넘어가면 스토리 모드를 끝낸다. */
    private record Waiting(int chapter, int step, int until) {
    }

    private final Map<UUID, Waiting> waiting = new HashMap<>();

    /**
     * 서 있는 창밖 사람(장의 watcher). armed = 장면이 끝나 문 · 밖을 지켜보는 중, doorWasOpen = 그때 문이 열려 있었나(이미 열린 문은
     * 다시 닫혔다 열려야 친다), near = 문을 찾는 곳(박사 자리), until = 이 틱엔 무조건 치운다(갇힘 방지).
     */
    private static final class Watching {
        final ServerLevel level;
        final Mannequin figure;
        final BlockPos near;
        final int until;
        /** 이 틱에 망원경을 눈에 댄다(장면에서 시점이 바뀐 뒤 — 드는 모습이 보이게). */
        final int raiseAt;
        boolean raised;
        boolean armed;
        boolean doorWasOpen;

        Watching(ServerLevel level, Mannequin figure, BlockPos near, int until, int raiseAt) {
            this.level = level;
            this.figure = figure;
            this.near = near;
            this.until = until;
            this.raiseAt = raiseAt;
        }
    }

    /** 창밖 사람이 서 있는 최대 시간(틱) — 문을 안 열고 자리를 떠도 언젠가는 치운다. */
    private static final int WATCHER_MAX = 10 * 60 * 20;
    /** "밖에서 그쪽 바라보기"(look 목표) — 그쪽에서 이 각도(도) 안 · 이 거리(칸) 안. */
    private static final double LOOK_ANGLE = 30;
    private static final double LOOK_RANGE = 48;

    private final List<Watching> watching = new ArrayList<>();
    private final Set<UUID> unlockedForTest = new HashSet<>();

    public StoryManager(Database database, CoinManager coins, NameStyleManager styles) {
        this.database = database;
        this.coins = coins;
        this.styles = styles;
        this.mode = new StoryMode(database, this);
    }

    public StoryMode mode() {
        return mode;
    }

    public StoryRooms rooms() {
        return rooms;
    }

    public StoryItems items() {
        return items;
    }

    public List<ClueText> clues() {
        return List.copyOf(clues);
    }

    MinecraftServer server() {
        return server;
    }

    // =========================
    // 시작 · 읽기
    // =========================

    /** 미리보기(DevPreview story)가 혼자 하는 월드의 내장 서버에서 부른다. 서버가 안 떴으면 null. */
    private static StoryManager current;

    public static StoryManager current() {
        return current;
    }

    public void onServerStarted(MinecraftServer server) {
        this.server = server;
        current = this;
        createTable();
        Expedition.renameOldLands(server);
        reload();
        rooms.clear();
        mode.onServerStarted(server);
        StoryWindow.init(this);
    }

    /** 장 파일을 다시 읽는다. 몇 장을 읽었는지. */
    public int reload() {

        chapters.clear();
        Path dir = FabricLoader.getInstance().getConfigDir().resolve(ServerMod.MOD_ID + "-story");

        for (int n = 0; n <= CHAPTERS; n++) {
            String name = String.format("chapter_%02d.json", n);
            try {
                String text = null;
                if (Files.exists(dir.resolve(name))) {
                    text = Files.readString(dir.resolve(name));
                } else {
                    try (InputStream in = StoryManager.class.getResourceAsStream("/log_servermod/story/" + name)) {
                        if (in != null) {
                            text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
                        }
                    }
                }
                if (text != null) {
                    StoryChapter chapter = StoryChapter.parse(JsonParser.parseString(text).getAsJsonObject());
                    chapters.put(chapter.number(), chapter);
                }
            } catch (Exception e) {
                ServerMod.LOGGER.error("원정 이야기 {} 를 읽지 못했습니다", name, e);
            }
        }

        clues.clear();
        try {
            String text = Files.exists(dir.resolve("clues.json")) ? Files.readString(dir.resolve("clues.json")) : null;
            if (text == null) {
                try (InputStream in = StoryManager.class.getResourceAsStream("/log_servermod/story/clues.json")) {
                    text = in == null ? "[]" : new String(in.readAllBytes(), StandardCharsets.UTF_8);
                }
            }
            for (var each : JsonParser.parseString(text).getAsJsonArray()) {
                var o = each.getAsJsonObject();
                clues.add(new ClueText(o.get("shape").getAsString(), o.get("meaning").getAsString()));
            }
        } catch (Exception e) {
            ServerMod.LOGGER.error("지도 단서 clues.json 을 읽지 못했습니다", e);
        }

        ServerMod.LOGGER.info("원정 이야기 {}장 · 지도 단서 {}개 읽음", chapters.size(), clues.size());
        return chapters.size();
    }

    public StoryChapter chapter(int number) {
        return chapters.get(number);
    }

    public boolean isOpen(StoryChapter chapter) {
        return forcedOpen.contains(chapter.number()) || !LocalDate.now(KOREA).isBefore(chapter.opens());
    }

    public void forceOpen(int number) {
        forcedOpen.add(number);
    }

    /** 원정을 떠날 수 있는 사람인지 — 도전 과제 {@link #UNLOCK}(10-31 사용자). 도전 과제가 없는 서버면 그냥 된다. */
    public boolean unlocked(ServerPlayer player) {
        if (unlockedForTest.contains(player.getUUID()) || server == null) {
            return true;
        }
        net.minecraft.advancements.AdvancementHolder holder = server.getAdvancements().get(UNLOCK);
        return holder == null || player.getAdvancements().getOrStartProgress(holder).isDone();
    }

    /** 시험용 — 가짜 플레이어 · 개발 계정은 도전 과제 없이도 떠날 수 있게. */
    public void unlockForTest(UUID uuid) {
        unlockedForTest.add(uuid);
    }

    // =========================
    // 진행
    // =========================

    /** 지금 할 장 — 아직 안 끝낸 장 중 가장 앞(열렸고 앞 장을 끝낸 것). 없으면 null. */
    public StoryChapter active(UUID uuid) {
        for (StoryChapter chapter : chapters.values()) {
            if (progressOf(uuid, chapter.number()).done) {
                continue;
            }
            return isOpen(chapter) ? chapter : null;
        }
        return null;
    }

    Progress progressOf(UUID uuid, int chapter) {
        return progress.computeIfAbsent(uuid, this::loadProgress).computeIfAbsent(chapter, n -> new Progress());
    }

    /** 시험용 — 이 사람의 진행을 처음으로. */
    public void reset(UUID uuid) {
        progress.remove(uuid);
        try (PreparedStatement statement = database.getConnection().prepareStatement("DELETE FROM story_progress WHERE uuid = ?");
             PreparedStatement flags = database.getConnection().prepareStatement("DELETE FROM story_flags WHERE uuid = ?")) {
            statement.setString(1, uuid.toString());
            statement.executeUpdate();
            flags.setString(1, uuid.toString());
            flags.executeUpdate();
        } catch (SQLException e) {
            ServerMod.LOGGER.error("원정 진행을 지우지 못했습니다", e);
        }
    }

    /** 시험용 — 지금 단계(시작 전 -1, 끝났으면 단계 수). */
    public int step(UUID uuid, int chapter) {
        Progress p = progressOf(uuid, chapter);
        return p.done ? chapters.get(chapter).steps().size() : p.step;
    }

    public boolean done(UUID uuid, int chapter) {
        return progressOf(uuid, chapter).done;
    }

    /** 시험용 — 그 장을 끝낸 것으로(1장 시험 봇은 프롤로그를 끝낸 채로 시작해야 창 「시작」이 1장을 연다). */
    public void finishForTest(UUID uuid, int chapter) {
        Progress p = progressOf(uuid, chapter);
        p.done = true;
        save(uuid, chapter, p);
    }

    /** 풀린 지도 단서 번호 — 닿은 단계(지금 단계 포함)의 clue. 끝낸 장은 전부. */
    public Set<Integer> unlockedClues(UUID uuid) {
        Set<Integer> out = new HashSet<>();
        for (StoryChapter chapter : chapters.values()) {
            Progress p = progressOf(uuid, chapter.number());
            int reached = p.done ? chapter.steps().size() - 1 : p.step;
            for (int i = 0; i <= reached && i < chapter.steps().size(); i++) {
                if (chapter.steps().get(i).clue() > 0) {
                    out.add(chapter.steps().get(i).clue());
                }
            }
        }
        return out;
    }

    /**
     * 스토리 모드 동안 가방에 있어야 할 이야기 물건과 개수 — 지난 단계 보상 · 끝낸 장의 끝 보상 중 지도 · 일기장, 지금 하는 장에서 받은
     * 채집 가위, 그리고 지금 하는 장에서 앞 단계 보상으로 받아 아직 쓰지 않은 소모품(녹슨 열쇠 · 별지기 고리 · 등불 기름).
     */
    Map<Item, Integer> ownedStoryItems(ServerPlayer player) {
        Map<Item, Integer> out = new LinkedHashMap<>();
        StoryMode.Run run = mode.runOf(player);
        for (StoryChapter chapter : chapters.values()) {
            Progress p = progressOf(player.getUUID(), chapter.number());
            boolean here = run != null && run.chapter == chapter.number() && !p.done;
            List<StoryChapter.Reward> got = new ArrayList<>();
            int passed = p.done ? chapter.steps().size() : Math.max(0, p.step);
            for (int i = 0; i < passed; i++) {
                got.add(chapter.steps().get(i).reward());
            }
            if (p.done) {
                got.add(chapter.endReward());
            }
            Map<Item, Integer> consumable = new LinkedHashMap<>();
            for (StoryChapter.Reward reward : got) {
                for (StoryChapter.ItemReward each : reward.items()) {
                    Item it = item(each.item());
                    if (StoryItems.KEEP.contains(it) || (here && StoryItems.RUN_ONLY.contains(it))) {
                        out.merge(it, 1, Math::max);
                    } else if (here && StoryItems.CONSUMABLE.contains(it)) {
                        consumable.merge(it, each.count(), Integer::sum);
                    }
                }
            }
            // 앞 단계에서 받아 이후 단계 목표에 쓰는 소모품(녹슨 열쇠 · 별지기 고리 3개 · 등불 기름) — 이미 쓴 만큼 빼고 남은 수를 유지
            if (here && !consumable.isEmpty()) {
                for (int i = 0; i < passed; i++) {
                    StoryChapter.Objective goal = chapter.steps().get(i).objective();
                    if ((goal.type().equals("inspect") || goal.type().equals("deliver")) && goal.item() != null) {
                        Item used = item(goal.item());
                        if (consumable.containsKey(used)) {
                            consumable.put(used, Math.max(0, consumable.get(used) - goal.count()));
                        }
                    }
                }
                consumable.forEach((it, need) -> {
                    if (need > 0) {
                        out.merge(it, need, Math::max);
                    }
                });
            }
        }
        return out;
    }

    /** 스토리 모드인 사람은 그 판의 장(끝냈으면 null), 아니면 지금 할 장. */
    public StoryChapter chapterFor(ServerPlayer player) {
        StoryMode.Run run = mode.runOf(player);
        if (run != null) {
            return progressOf(player.getUUID(), run.chapter).done ? null : chapters.get(run.chapter);
        }
        return active(player.getUUID());
    }

    /** 이야기 주민에게 말 걸기(우클릭) — 말 걸기 · 납품 목표, 아니면 지금 목표를 다시 알려 준다. */
    public void talk(ServerPlayer player, String npcId) {

        StoryChapter chapter = chapterFor(player);
        StoryChapter.Npc npc = findNpc(npcId);
        String who = npc == null ? "?" : npc.name();

        if (chapter == null) {
            String farewell = farewell(player.getUUID(), npcId);
            if (farewell != null) {
                // 6장까지 끝낸 사람 — 원정 기지 사람들의 마지막 인사(12-04)
                say(player, who, farewell);
                return;
            }
            // 할 장이 없다는 말은 시작하는 주민(어부)만 — 썰매꾼 같은 다른 주민은 말없이(11-02 사용자)
            if (npc != null && npc.gate()) {
                StoryChapter next = nextLocked(player.getUUID());
                say(player, who, next == null ? NO_STORY
                        : "다음 이야기는 " + next.opens().getMonthValue() + "월 " + next.opens().getDayOfMonth() + "일에 열려.");
            }
            return;
        }

        Progress p = progressOf(player.getUUID(), chapter.number());

        if (p.step < 0 || (chapter.steps().get(p.step).home() && !StoryMode.active(player))) {
            // 본 월드 단계(어부 · 썰매꾼)는 원정 창에서 시작한 사람만 — 판 밖에서 썰매꾼에게 말 걸어 넘어가면 갈 판이 없다
            say(player, who, gateName(chapter) + "에게 먼저 가 보게.");
            return;
        }

        StoryChapter.Objective goal = chapter.steps().get(p.step).objective();

        if (goal.type().equals("talk") && npcId.equals(goal.npc())) {
            if (goal.ask() != null) {
                StoryChapter.Ask ask = goal.ask();
                asking.put(player.getUUID(), new Asking(chapter.number(), p.step));
                StoryDialog.ask(player, ask.dialog(), looks(ask.dialog()), List.of(ask.yes(), ask.no()));
                return;
            }
            complete(player, chapter, p);
            return;
        }

        if (goal.type().equals("deliver") && npcId.equals(goal.npc())) {
            Item item = item(goal.item());
            if (count(player, item) >= goal.count()) {
                take(player, item, goal.count());
                complete(player, chapter, p);
            } else {
                say(player, who, "아직 모자라네. (" + count(player, item) + "/" + goal.count() + ")");
            }
            return;
        }

        // 다른 걸 할 차례 — 지금 목표는 위쪽 막대에 있다. 스토리 모드가 아니면 막대가 없으니 시작하는 주민을 알려 준다
        if (!StoryMode.active(player)) {
            say(player, who, gateName(chapter) + "에게 먼저 가 보게.");
            return;
        }
        objective(player, chapter, p);
    }

    /** 끝낸 장의 마지막 인사(장 파일 "farewells") 가운데 이 주민 것 — 뒤 장이 먼저. 없으면 null. 시험도 본다. */
    public String farewell(UUID uuid, String npcId) {
        String out = null;
        int best = -1;
        for (StoryChapter each : chapters.values()) {
            String line = each.farewells().get(npcId);
            if (line != null && each.number() > best && progressOf(uuid, each.number()).done) {
                out = line;
                best = each.number();
            }
        }
        return out;
    }

    /**
     * 원정 창을 여는 주민(gate)의 이름 — 그 장에 없으면 다른 장의 gate(어부). 창은 어부 한 사람만 연다(1.6.0 — 11-19 사용자
     * "한겨울한테서 이야기 창이 나오는 버그": 1장 한겨울은 이야기 주민일 뿐, 창은 프롤로그 어부가 모든 장을 연다).
     */
    private String gateName(StoryChapter chapter) {
        for (StoryChapter.Npc npc : chapter.npcs().values()) {
            if (npc.gate()) {
                return npc.name();
            }
        }
        for (StoryChapter each : chapters.values()) {
            for (StoryChapter.Npc npc : each.npcs().values()) {
                if (npc.gate()) {
                    return npc.name();
                }
            }
        }
        return "마을의 원정대장";
    }

    /**
     * 대사 상자에서 고름(클라이언트 {@link StoryDialog.Answer}) — 지금 묻고 있는 장 · 단계일 때만. 0 = 수락(목표를 함 — 멀티면 같은 단계 판 사람 모두),
     * 1 = 거절(거절 대사 → 스토리 모드를 끝내고 그 장을 처음으로, 10-31 사용자 "그래, 아쉽게 됐네. 그럼 가보게나.").
     */
    public void answer(ServerPlayer player, int option) {
        Runnable[] retry = retrying.remove(player.getUUID());
        if (retry != null) {
            retry[Math.clamp(option, 0, retry.length - 1)].run();
            return;
        }
        Asking asked = asking.remove(player.getUUID());
        StoryChapter chapter = chapterFor(player);
        if (asked == null || chapter == null || chapter.number() != asked.chapter() || !StoryMode.active(player)) {
            return;
        }
        Progress p = progressOf(player.getUUID(), chapter.number());
        StoryChapter.Ask ask = p.step == asked.step() ? chapter.steps().get(p.step).objective().ask() : null;
        if (ask == null) {
            return;
        }
        if (option == 0) {
            waiting.remove(player.getUUID());
            complete(player, chapter, p);
            return;
        }
        if (ask.noGoto() >= 0 && ask.noGoto() < chapter.steps().size()) {
            // 갈림길(2장) — 끝내지 않고 그 갈래의 단계로. 멀티면 같은 단계의 판 사람 모두
            int step = p.step;
            for (ServerPlayer member : mode.party(player)) {
                Progress mine = member == player ? p : progressOf(member.getUUID(), chapter.number());
                if (!mine.done && mine.step == step) {
                    mine.step = ask.noGoto();
                    mine.count = 0;
                    save(member.getUUID(), chapter.number(), mine);
                    showStep(member, chapter, mine);
                }
            }
            return;
        }
        StoryDialog.show(player, ask.refuse(), looks(ask.refuse()));
        if (ask.waitSeconds() > 0) {
            // 기다려 줌(썰매꾼 "3분 안에는 와야 해") — 그 안에 다시 말 걸어 수락하면 그대로, 아니면 끝(진행은 남음)
            waiting.put(player.getUUID(), new Waiting(chapter.number(), p.step, ticks + ask.waitSeconds() * 20));
            return;
        }
        restart(player.getUUID(), chapter.number());
        mode.exit(player, StoryMode.Reason.DECLINED);
    }

    /** 기다리게 한 시간이 지남 — 아직 그 단계면 스토리 모드를 끝낸다. */
    private void checkWaiting() {
        for (Map.Entry<UUID, Waiting> entry : List.copyOf(waiting.entrySet())) {
            Waiting wait = entry.getValue();
            if (ticks < wait.until()) {
                continue;
            }
            waiting.remove(entry.getKey());
            ServerPlayer player = mode.find(entry.getKey());
            if (player != null && StoryMode.active(player) && !done(entry.getKey(), wait.chapter())
                    && progressOf(entry.getKey(), wait.chapter()).step == wait.step()) {
                mode.exit(player, StoryMode.Reason.EXPIRED);
            }
        }
    }

    /** 시험용 — 기다리게 한 시간이 다 된 것으로. */
    public void expireWaitForTest(UUID uuid) {
        Waiting wait = waiting.get(uuid);
        if (wait != null) {
            waiting.put(uuid, new Waiting(wait.chapter(), wait.step(), ticks));
            checkWaiting();
        }
    }

    /** 본 월드(원정 기지)에서 하는 단계인지 — 시작 전이면 첫 단계로 본다. 스토리 모드가 판 밖이라고 끝내지 않는다. */
    boolean atHome(UUID uuid, int chapterNumber) {
        StoryChapter chapter = chapters.get(chapterNumber);
        if (chapter == null) {
            return false;
        }
        Progress p = progressOf(uuid, chapterNumber);
        int step = Math.max(0, p.step);
        return !p.done && step < chapter.steps().size() && chapter.steps().get(step).home();
    }

    /** 시험용 — 그 단계로(끝내지 않은 채). */
    public void stepForTest(UUID uuid, int chapterNumber, int step) {
        Progress p = progressOf(uuid, chapterNumber);
        p.step = step;
        p.count = 0;
        p.done = false;
        save(uuid, chapterNumber, p);
        ending.remove(uuid);
    }

    /** 시험용 — 본 월드 단계를 건너뛰고 판에서 하는 첫 단계로(레버 시험처럼 판 안에서 바로 시작할 때). */
    public void skipHomeForTest(UUID uuid, int chapterNumber) {
        StoryChapter chapter = chapters.get(chapterNumber);
        Progress p = progressOf(uuid, chapterNumber);
        int step = 0;
        while (chapter != null && step < chapter.steps().size() - 1 && chapter.steps().get(step).home()) {
            step++;
        }
        p.step = step;
        p.count = 0;
        p.done = false;
        save(uuid, chapterNumber, p);
    }

    /** 지금 목표가 이 주민(말 걸기 · 납품)인지 — 설산 원정대장이 "돌아가기" 대신 이야기를 할 때. */
    boolean aimsAt(ServerPlayer player, String npcId) {
        StoryChapter chapter = chapterFor(player);
        if (chapter == null) {
            return false;
        }
        Progress p = progressOf(player.getUUID(), chapter.number());
        if (p.step < 0 || p.done) {
            return false;
        }
        StoryChapter.Objective goal = chapter.steps().get(p.step).objective();
        return (goal.type().equals("talk") || goal.type().equals("deliver")) && npcId.equals(goal.npc());
    }

    // =========================
    // 스토리 모드 — 판에 들어옴 · 쓰러짐 · 처음부터
    // =========================

    /** 판에 들어옴 — 지금 단계 자리(처음이면 장의 캠프)로 보내고, 처음이면 장을 시작한다. */
    void arrive(ServerPlayer player, StoryChapter chapter, ServerLevel level) {

        Progress p = progressOf(player.getUUID(), chapter.number());
        if (!p.done && p.step > 0) {
            keepFills(level, chapter); // 채우기가 먼저 — 다음 틱에 채우면 다시 놓은 칸을 덮는다
            replay(level, chapter, p);
        }
        place(player, level, chapter, p.done ? -1 : Math.max(0, p.step));

        if (p.step < 0) {
            p.step = 0;
            p.count = 0;
            save(player.getUUID(), chapter.number(), p);
            player.sendSystemMessage(Component.literal("━━ " + chapter.label() + " · " + chapter.title() + " ━━")
                    .withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD));
            showStep(player, chapter, p);
        } else {
            player.sendSystemMessage(Component.literal("━━ " + chapter.label() + " · " + chapter.title() + " · 이어서 ━━")
                    .withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD));
            if (!p.done && p.step < chapter.steps().size() && chapter.steps().get(p.step).objective().type().equals("none")) {
                showStep(player, chapter, p); // 나쁜 결말 장면 중에 끊겼으면 그 장면부터 다시
            } else {
                objective(player, chapter, p);
            }
        }
        items.ensure(player);
    }

    /**
     * 새 판에서 이어 할 때(12-04 5장) — 판 월드는 원본 땅을 새로 복사해서 지난 단계에서 바꾼 칸이 처음 모양으로 돌아와 있다.
     * 지난 단계들의 set · 살펴보기 becomes(지금 단계는 이미 본 곳만)를 다시 놓는다. 그래야 숨은 방 뚜껑이 닫혀 갇히지 않는다.
     */
    static void replay(ServerLevel level, StoryChapter chapter, Progress p) {
        int last = Math.min(p.step, chapter.steps().size() - 1);
        // 갈림길(no_goto)로 건너뛴 다른 갈래(예: 6장 좋은 결말 11 · 12 → 나쁜 결말 13)는 다시 놓지 않는다
        int skipFrom = -1;
        for (int i = 0; i < last; i++) {
            StoryChapter.Ask ask = chapter.steps().get(i).objective().ask();
            if (ask != null && ask.noGoto() == last) {
                skipFrom = i + 1;
                break;
            }
        }
        for (int i = 0; i <= last; i++) {
            if (skipFrom >= 0 && i >= skipFrom && i < last) {
                continue;
            }
            StoryChapter.Step step = chapter.steps().get(i);
            setCells(level, step.flow().set());
            StoryChapter.Objective goal = step.objective();
            if (!Expedition.matches(goal.world(), level.dimension())) {
                continue;
            }
            boolean done = i < p.step;
            if (goal.type().equals("inspect_all")) {
                for (int k = 0; k < goal.spots().size(); k++) {
                    if (done || (p.count & (1 << k)) != 0) {
                        becomes(level, goal.spots().get(k));
                    }
                }
            } else if (goal.type().equals("inspect_order")) {
                int pressed = done ? goal.order().size() : Math.clamp(p.count, 0, goal.order().size());
                for (int k = 0; k < pressed; k++) {
                    becomes(level, goal.spots().get(goal.order().get(k)));
                }
            }
        }
    }

    /** 시험용 — 이어 하기 때 다시 놓는 것. */
    public static void replayForTest(ServerLevel level, StoryChapter chapter, int step, int count) {
        Progress p = new Progress();
        p.step = step;
        p.count = count;
        replay(level, chapter, p);
    }

    private static void becomes(Level level, StoryChapter.Spot spot) {
        if (spot.becomes() != null) {
            BlockState after = propState(spot.becomes());
            for (BlockPos cell : spot.at()) {
                level.setBlockAndUpdate(cell, after);
            }
        }
    }

    private static void setCells(Level level, List<StoryChapter.Cell> cells) {
        for (StoryChapter.Cell cell : cells) {
            level.setBlockAndUpdate(cell.pos(), propState(cell.block()));
        }
    }

    /** 쓰러짐(하드코어 아님) — 지금 이야기가 벌어지는 자리(마지막 데려가기, 없으면 장의 캠프)에서 다시. */
    void toCamp(ServerPlayer player, StoryChapter chapter, ServerLevel level) {
        StoryTimer.forget(player.getUUID());
        Progress p = progressOf(player.getUUID(), chapter.number());
        place(player, level, chapter, p.done ? -1 : p.step);
    }

    /** 이 단계의 자리(앞 단계들의 마지막 warp, 없으면 캠프)로 보내고 판 월드 경계도 그곳에 맞춘다. step -1 = 캠프. */
    private void place(ServerPlayer player, ServerLevel level, StoryChapter chapter, int step) {
        if (step >= 0 && step < chapter.steps().size() && chapter.steps().get(step).home()) {
            return; // 본 월드(원정 기지) 단계 — 그 자리 그대로. 판으로는 다음 단계 warp 가 데려간다
        }
        StoryChapter.Warp at = step >= 0 ? warpOf(chapter, step) : null;
        StoryChapter.Border border = chapter.camp().border();
        for (int i = Math.min(step, chapter.steps().size() - 1); i >= 0; i--) {
            StoryChapter.Warp each = chapter.steps().get(i).warp();
            if (each != null && each.border() != null) {
                border = each.border();
                break;
            }
        }
        border(level, border == null ? new StoryChapter.Border(chapter.land().borderX(), chapter.land().borderZ(),
                chapter.land().borderSize()) : border);
        teleport(player, level, at == null ? chapter.camp() : at);
    }

    private static void border(ServerLevel level, StoryChapter.Border border) {
        if (Expedition.isRun(level.dimension())) {
            level.getWorldBorder().setCenter(border.x(), border.z());
            level.getWorldBorder().setSize(border.size());
        }
    }

    /** 그 장 진행을 처음으로(아직 안 끝낸 장만) — 하드코어 쓰러짐 · 멀티 판 시작. */
    void restart(UUID uuid, int chapter) {
        Progress p = progressOf(uuid, chapter);
        if (p.done) {
            return;
        }
        p.step = -1;
        p.count = 0;
        save(uuid, chapter, p);
    }

    /** 단계가 시작될 때 옮길 자리 — "spot"(stay)은 옮기지 않는다(다시 들어오거나 쓰러졌을 때만, {@link #warpOf}). */
    private static StoryChapter.Warp moving(StoryChapter.Step step) {
        return step.warp() == null || step.warp().stay() ? null : step.warp();
    }

    /** 이 단계까지 중 가장 마지막 단계 warp(spot 도) — 지금 이야기가 벌어지는 자리. 없으면 null. */
    private static StoryChapter.Warp warpOf(StoryChapter chapter, int step) {
        for (int i = step; i >= 0; i--) {
            if (chapter.steps().get(i).warp() != null) {
                return chapter.steps().get(i).warp();
            }
        }
        return null;
    }

    /** warp 의 월드 — "expedition" 이면 그 사람의 판 월드. */
    private ServerLevel levelFor(ServerPlayer player, ResourceKey<Level> world) {
        if (world == Expedition.KEY) {
            StoryMode.Run run = mode.runOf(player);
            return run == null ? null : run.level();
        }
        return server.getLevel(world);
    }

    private void warp(ServerPlayer player, StoryChapter.Warp warp) {
        ServerLevel level = levelFor(player, warp.world());
        if (level == null) {
            ServerMod.LOGGER.warn("원정 이야기: {} 님이 갈 월드 {} 가 없음", player.getName().getString(), warp.world().identifier());
            return;
        }
        if (warp.border() != null) {
            border(level, warp.border());
        }
        teleport(player, level, warp);
    }

    private static void teleport(ServerPlayer player, ServerLevel level, StoryChapter.Warp warp) {
        player.teleport(new TeleportTransition(level, new Vec3(warp.x(), warp.y(), warp.z()), Vec3.ZERO, warp.yaw(), 0F,
                TeleportTransition.DO_NOTHING));
        kr.servermod.gui.Sounds.toPlayer(player, SoundEvents.ENDERMAN_TELEPORT, 0.6f, 1.2f);
    }

    /** 목표를 함 — 멀티 판이면 같은 단계에 있는 판 사람 모두 같이 다음 단계로. */
    private void complete(ServerPlayer player, StoryChapter chapter, Progress p) {
        int step = p.step;
        for (ServerPlayer member : mode.party(player)) {
            Progress mine = member == player ? p : progressOf(member.getUUID(), chapter.number());
            if (!mine.done && mine.step == step) {
                advance(member, chapter, mine);
            }
        }
    }

    /** 한 장을 끝낸 뒤(시즌패스 점수) — 장 이름과 함께. 원정은 패스를 몰라도 된다. */
    private java.util.function.BiConsumer<ServerPlayer, String> onChapterDone = (player, chapter) -> {
    };

    public void onChapterDone(java.util.function.BiConsumer<ServerPlayer, String> listener) {
        this.onChapterDone = listener;
    }

    /** 끝 대사를 읽는 중인 사람 — 그동안 마지막 목표를 또 해도 다시 끝내지 않는다. */
    private final java.util.Set<UUID> ending = new HashSet<>();

    private void advance(ServerPlayer player, StoryChapter chapter, Progress p) {
        StoryTimer.forget(player.getUUID());

        if (p.step + 1 >= chapter.steps().size() || chapter.steps().get(p.step).finish()) {
            // 마지막 단계(또는 "finish" — 2장 좋은 결말, 뒤는 나쁜 결말 갈래) — 끝 대사(장면)를 다 읽은 뒤에야 장을 끝낸다(11-10 사용자 "모닥불을 누르자마자 1장이 끝나지 말고 대화가 끝나야").
            // 그동안은 마지막 단계 그대로라 끊겨 나가면 다시 와서 한 번 더 누르면 된다. 읽는 동안 또 눌러도 한 번만(ending)
            if (!ending.add(player.getUUID())) {
                return;
            }
            give(player, chapter.steps().get(p.step).reward());
            // 끝 장면이 어두운 채로 끝나면(hold) 그 어둠 속에서 바로 본 월드로 — 아니면 예전처럼 잠시 뒤에
            boolean dark = StoryScene.holds(chapter.endScenes()) && StoryDialog.canScene(player);
            Runnable finish = () -> {
                ending.remove(player.getUUID());
                if (player.hasDisconnected() || p.done) {
                    return;
                }
                p.step = chapter.steps().size();
                p.count = 0;
                p.done = true;
                save(player.getUUID(), chapter.number(), p);
                give(player, chapter.endReward());
                onChapterDone.accept(player, chapter.label());
                items.ensure(player);
                bar(player, chapter, p);
                player.sendSystemMessage(Component.literal("━━ " + chapter.label() + " 끝 ━━").withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD));
                kr.servermod.gui.Sounds.toPlayer(player, SoundEvents.PLAYER_LEVELUP, 0.7f, 1.0f);
                if (StoryMode.active(player)) {
                    if (dark) {
                        mode.finishSoon(player);
                    } else {
                        mode.finishLater(player);
                    }
                }
            };
            List<StoryChapter.Line> end = said(player, chapter, chapter.endDialog());
            if (!play(player, end, chapter.endScenes(), finish)) {
                finish.run();
            }
            return;
        }

        give(player, chapter.steps().get(p.step).reward());
        p.step++;
        p.count = 0;
        save(player.getUUID(), chapter.number(), p);
        kr.servermod.gui.Sounds.toPlayer(player, SoundEvents.EXPERIENCE_ORB_PICKUP, 0.6f, 1.2f);
        showStep(player, chapter, p);
    }

    private void showStep(ServerPlayer player, StoryChapter chapter, Progress p) {
        StoryChapter.Step original = chapter.steps().get(p.step);
        StoryChapter.Step step = new StoryChapter.Step(said(player, chapter, original.dialog()), original.objective(), original.reward(),
                original.warp(), original.clue(), original.home(), original.spawn(), original.scenes(), original.flow());
        if (step.objective().type().equals("none")) {
            showOnly(player, chapter, p, step);
            return;
        }
        StoryChapter.Warp to = moving(step);
        if (to != null && to.first()) {
            // 먼저 옮기고 그곳 대사(썰매꾼이 얼음 바다에 내려 줌) — 대사는 불러오기 화면이 끝나면 뜬다.
            // fade 가 있으면 화면이 어두워진 뒤에 옮긴다(도착해서는 그 단계 장면이 밝히며 시작)
            int stepIndex = p.step;
            Runnable arrive = () -> {
                if (!player.hasDisconnected()) {
                    warp(player, to);
                    applyFlow(player, chapter, stepIndex, step);
                    play(player, step.dialog(), step.scenes(), null);
                }
            };
            if (to.fade() <= 0 || !StoryDialog.sceneThen(player, StoryScene.fadeOut(to.fade()), arrive)) {
                arrive.run();
            }
        } else if (to != null) {
            // 대사를 다 읽은 뒤에 옮긴다(10-31 밤 사용자 "지도를 펼치면 바로 순간이동 — 대화가 끝난 뒤에")
            if (!play(player, step.dialog(), step.scenes(), () -> {
                if (!player.hasDisconnected()) {
                    warp(player, to);
                }
            })) {
                warp(player, to);
            }
            applyFlow(player, chapter, p.step, step);
        } else if (step.spawn() != null) {
            // 다 읽을 때까지 기다린다(keepSpawns 가 StoryDialog.waiting 을 본다) — 대사를 읽는 동안 화살을 맞지 않게
            play(player, step.dialog(), step.scenes(), () -> {
            });
            applyFlow(player, chapter, p.step, step);
        } else {
            if (!showWatched(player, chapter, step.dialog())) {
                play(player, step.dialog(), step.scenes(), null);
            }
            applyFlow(player, chapter, p.step, step);
        }
        if (step.clue() > 0) {
            // 지도에 단서가 풀림 — 글로 따로 알리지 않고(대사가 알린다) 종이 넘기는 소리만
            kr.servermod.gui.Sounds.toPlayer(player, SoundEvents.BOOK_PAGE_TURN, 1.0f, 0.9f);
        }
        objective(player, chapter, p);
    }

    /** 단계가 시작될 때 판 월드에서 일어나는 일 — 불화살 비 · 무너지는 굴 · 빛기둥 · 칸 바꾸기(set). */
    private void applyFlow(ServerPlayer player, StoryChapter chapter, int stepIndex, StoryChapter.Step step) {
        if (step.flow().volley() != null && player.level() instanceof ServerLevel here
                && Expedition.matches(step.flow().volley().world(), here.dimension())) {
            // 3장 — 막 떠난 3번 캠프에 불화살이 쏟아진다(대사 첫 줄과 같이, 판마다 한 번)
            StoryVolley.fire(here, chapter.number(), stepIndex, step.flow().volley());
        }
        if (step.flow().collapse() != null && player.level() instanceof ServerLevel here
                && Expedition.matches(step.flow().collapse().world(), here.dimension())) {
            // 4장 끝 — 막 빠져나온 바위 틈이 무너진다(판마다 한 번)
            StoryCollapse.fire(here, chapter.number(), stepIndex, step.flow().collapse());
        }
        if (step.flow().glow() != null && player.level() instanceof ServerLevel here
                && Expedition.matches(step.flow().glow().world(), here.dimension())) {
            // 6장 좋은 결말 — 별불이 다시 붙으며 빛기둥 · 오로라(판마다 한 번)
            StoryGlow.fire(here, chapter.number(), stepIndex, step.flow().glow());
        }
        if (!step.flow().set().isEmpty() && player.level() instanceof ServerLevel here && Expedition.isRun(here.dimension())) {
            // 5장 금고 · 6장 모닥불 · 별지기 문 · 결말 등 — 단계가 시작되면 바뀌는 칸
            setCells(here, step.flow().set());
            here.playSound(null, step.flow().set().getFirst().pos(), SoundEvents.IRON_DOOR_OPEN, SoundSource.BLOCKS, 1.0f, 0.7f);
        }
    }

    private static final Runnable NOTHING = () -> {
    };

    /** 장면이 시작될 때 그 사람에게 들려줄 소리(장 파일 장면 "sounds", 11-27). 모르는 이름은 건너뛴다. */
    private static void sceneSounds(ServerPlayer player, StoryScene.Scene scene) {
        for (StoryScene.Sound sound : scene.sounds()) {
            Identifier id = Identifier.tryParse(sound.id().contains(":") ? sound.id() : "minecraft:" + sound.id());
            if (id == null) {
                continue;
            }
            BuiltInRegistries.SOUND_EVENT.getOptional(id)
                    .ifPresent(event -> kr.servermod.gui.Sounds.toPlayer(player, event, sound.volume(), sound.pitch()));
        }
    }

    /**
     * 대사와 장면({@link StoryScene})을 차례로 — 장면은 그 at 번째 줄 앞에서. done(없으면 null)은 전부 끝난 뒤에 한 번.
     * 장면이 없거나 못 보여 주는 클라이언트(모드 없음 · 시험 봇)면 예전 그대로 대사만 — done 을 기다릴 수 없었으면 false(부른 쪽이 바로 한다).
     */
    private boolean play(ServerPlayer player, List<StoryChapter.Line> lines, List<StoryScene.Scene> scenes, Runnable done) {
        if (scenes.isEmpty() || !StoryDialog.canScene(player)) {
            if (done == null) {
                // 할 일이 없어도 다 읽기를 기다리는 대사로 — 그동안 걷는 한겨울이 떠나지 않는다(StoryDialog.waiting, 11-27 사용자
                // "일기장을 닫자마자 한겨울이 먼저 출발해버리는 현상")
                StoryDialog.showThen(player, lines, looks(lines), NOTHING);
                return true;
            }
            return StoryDialog.showThen(player, lines, looks(lines), done);
        }
        playFrom(player, lines, scenes, 0, 0, done);
        return true;
    }

    /** from 번째 줄 · index 번째 장면부터 이어서. 중간에 끊겨 나가면 그만둔다(다시 들어오면 지금 단계 자리로 보내 준다). */
    private void playFrom(ServerPlayer player, List<StoryChapter.Line> lines, List<StoryScene.Scene> scenes, int from, int index, Runnable done) {
        if (player.hasDisconnected()) {
            return;
        }
        if (index >= scenes.size()) {
            List<StoryChapter.Line> rest = List.copyOf(lines.subList(from, lines.size()));
            if (done == null) {
                StoryDialog.showThen(player, rest, looks(rest), NOTHING);
            } else if (!StoryDialog.showThen(player, rest, looks(rest), done)) {
                done.run();
            }
            return;
        }
        StoryScene.Scene scene = scenes.get(index);
        int at = Math.max(from, Math.min(scene.at(), lines.size()));
        List<StoryChapter.Line> before = List.copyOf(lines.subList(from, at));
        Runnable next = () -> playFrom(player, lines, scenes, at, index + 1, done);
        Runnable shot = () -> {
            if (player.hasDisconnected()) {
                return;
            }
            sceneSounds(player, scene);
            if (!StoryDialog.sceneThen(player, scene, next)) {
                next.run();
            }
        };
        if (before.isEmpty() || !StoryDialog.showThen(player, before, looks(before), shot)) {
            shot.run();
        }
    }

    /** 그 단계(단계 수와 같으면 장 끝)의 대사 + 장면만 다시 보여 준다(withDialog 가 아니면 장면만 이어서) — 진행은 안 바뀐다. 장면 수(없는 장 · 단계면 -1). */
    public int previewScene(ServerPlayer player, int chapterNumber, int step, boolean withDialog) {
        StoryChapter chapter = chapters.get(chapterNumber);
        if (chapter == null || step < 0 || step > chapter.steps().size()) {
            return -1;
        }
        boolean end = step == chapter.steps().size();
        List<StoryScene.Scene> scenes = end ? chapter.endScenes() : chapter.steps().get(step).scenes();
        play(player, !withDialog ? List.of() : end ? chapter.endDialog() : chapter.steps().get(step).dialog(), scenes, null);
        return scenes.size();
    }

    /** 지금 목표를 알림 — 위쪽 막대로만(11-01 사용자 "채팅도 빼둬"). 채팅 줄은 {@code /원정}으로 물었을 때만({@link #goalLine}). */
    private void objective(ServerPlayer player, StoryChapter chapter, Progress p) {
        bar(player, chapter, p);
    }

    private static Component goalLine(StoryChapter chapter, Progress p) {
        StoryChapter.Objective goal = chapter.steps().get(p.step).objective();
        String counted = goal.type().equals("kill") ? " (" + p.count + "/" + goal.count() + ")"
                : goal.type().equals("inspect_all") ? " (" + Integer.bitCount(p.count) + "/" + goal.spots().size() + ")"
                : goal.type().equals("inspect_order") ? " (" + p.count + "/" + goal.order().size() + ")" : "";
        return Component.literal("▶ 목표: " + goal.text() + counted).withStyle(ChatFormatting.AQUA);
    }

    /** 다시 접속해 그 판에 그대로 돌아옴 — 대사 · 목표 줄 없이 위쪽 막대만 다시(끊길 때 막대가 버려진다). */
    void showBar(ServerPlayer player) {
        StoryMode.Run run = mode.runOf(player);
        StoryChapter chapter = run == null ? null : chapters.get(run.chapter);
        if (chapter != null) {
            bar(player, chapter, progressOf(player.getUUID(), chapter.number()));
        }
    }

    /**
     * 위쪽 막대(퀘스트 막대를 같이 씀, {@link QuestManager#showStoryGoal}) — "프롤로그 · 썰매꾼과 대화하기", 잡기면 센 수.
     * 막대는 장을 얼마나 왔는지(단계). 스토리 모드인 사람만 — 판 밖에서 주민에게 말 걸어 목표를 다시 들어도 퀘스트 막대를 덮지 않는다.
     */
    private void bar(ServerPlayer player, StoryChapter chapter, Progress p) {
        QuestManager quests = QuestManager.instance();
        if (quests == null || !StoryMode.active(player)) {
            return;
        }
        int steps = chapter.steps().size();
        MutableComponent name = Component.literal(chapter.label() + " · ").withStyle(ChatFormatting.AQUA);
        if (p.done) {
            quests.showStoryGoal(player, name.append(Component.literal("✔ 끝").withStyle(ChatFormatting.GREEN)), 1.0F);
            return;
        }
        if (p.step < 0 || p.step >= steps) {
            quests.showStoryGoal(player, null, 0F);
            return;
        }
        StoryChapter.Objective goal = chapter.steps().get(p.step).objective();
        name.append(Component.literal(goal.text()).withStyle(ChatFormatting.WHITE));
        if (goal.type().equals("kill")) {
            name.append(Component.literal(" " + p.count + " / " + goal.count()).withStyle(ChatFormatting.YELLOW));
        } else if (goal.type().equals("inspect_all")) {
            name.append(Component.literal(" " + Integer.bitCount(p.count) + " / " + goal.spots().size()).withStyle(ChatFormatting.YELLOW));
        } else if (goal.type().equals("inspect_order")) {
            name.append(Component.literal(" " + p.count + " / " + goal.order().size()).withStyle(ChatFormatting.YELLOW));
        }
        quests.showStoryGoal(player, name, (float) p.step / steps);
    }

    // =========================
    // 목표 — 가기 · 잡기 · 조사하기
    // =========================

    public void tick() {

        if (server == null) {
            return;
        }
        mode.tick();
        items.tick(server);
        models.tick(ticks);
        turnNpcs();
        walkNpcs();
        burnTick();
        StoryVolley.tick();
        StoryCollapse.tick();
        StoryGlow.tick();
        StoryBoss.tick();
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            watchEye(player);
            watchTimer(player);
        }
        StoryEye.tick();
        StoryDialog.tick();
        if (++ticks % 10 != 0) {
            return;
        }
        if (ticks % 20 == 0) {
            rooms.tick(server);
        }
        releaseLevers();
        checkWaiting();
        checkWatchers();

        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            checkGo(player);
            checkSneak(player);
            keepTarget(player, ticks % 40 == 0);
        }

        if (ticks % 40 == 0) {
            keepNpcsAndProps();
            soloLevers();
            keepSpawns();
        }
    }

    // =========================
    // 2장 — 목표 없는 단계 · 몰래 지나가기 · 채우기(11-24)
    // =========================

    /**
     * 목표 없는 단계(2장 나쁜 결말) — 옮기기(warp) · 대사 · 장면만 보이고, 다 끝나면 back_to 단계로 되돌리거나(그 단계의 back_warp 자리로)
     * 다음 단계로. 끊겨 나가면 그만둔다 — 다시 들어오면 {@link #arrive} 가 이 단계를 처음부터 다시 보인다.
     */
    /** 나쁜 결말 뒤 「다시 시작하시겠습니까?」에 대답을 기다리는 사람 → [다시 시작, 그만두기] 할 일. */
    private final Map<UUID, Runnable[]> retrying = new HashMap<>();

    /**
     * 나쁜 결말 END 뒤, 어두운 채로 「다시 시작하시겠습니까?」(11-27 사용자 "배드 엔딩 이후, 페이드 아웃된 상태에서 다시 시작하겠냐는 걸 묻는 게
     * 좋아보임"). [다시 시작] = again(갈림길로 되돌아와 밝아짐), [그만두기] = 갈림길로 되돌려 둔 채 원정에서 나간다(다음에 오면 갈림길부터).
     * 고르지 않고 닫으면 다시 시작. 상자를 못 띄우는 사람(시험 봇)이면 false — 부른 쪽이 바로 again.
     */
    private boolean askRetry(ServerPlayer player, StoryChapter chapter, Progress p, int at, int back, StoryChapter.Fall fall, Runnable again) {
        UUID id = player.getUUID();
        Runnable quit = () -> {
            if (player.hasDisconnected() || p.done || p.step != at) {
                return;
            }
            if (fall != null) {
                landed(player, fall);
            }
            p.step = back;
            p.count = 0;
            save(id, chapter.number(), p);
            mode.exit(player, StoryMode.Reason.LEFT);
        };
        retrying.put(id, new Runnable[]{again, quit});
        boolean asked = StoryDialog.askThen(player, List.of(new StoryChapter.Line("", "다시 시작하시겠습니까?")), List.of(""),
                List.of("다시 시작", "그만두기"), () -> {
                    Runnable[] left = retrying.remove(id);
                    if (left != null) {
                        left[0].run();
                    }
                });
        if (!asked) {
            retrying.remove(id);
        }
        return asked;
    }

    /** 시험용 — 「다시 시작하시겠습니까?」를 기다리는 중인지. */
    public boolean askingRetry(ServerPlayer player) {
        return retrying.containsKey(player.getUUID());
    }

    private void showOnly(ServerPlayer player, StoryChapter chapter, Progress p, StoryChapter.Step step) {
        int at = p.step;
        StoryChapter.Warp to = moving(step);
        StoryChapter.Fall fall = step.flow().fall();
        Runnable after = () -> {
            if (player.hasDisconnected() || p.done || p.step != at) {
                return;
            }
            if (to != null && !to.first()) {
                warp(player, to);
            }
            int back = step.flow().backTo();
            if (back < 0 || back >= chapter.steps().size()) {
                if (fall != null) {
                    landed(player, fall);
                }
                complete(player, chapter, p);
                return;
            }
            Runnable again = () -> {
                if (player.hasDisconnected() || p.done || p.step != at) {
                    return;
                }
                if (fall != null) {
                    landed(player, fall);
                }
                if (step.flow().backWarp() != null) {
                    warp(player, step.flow().backWarp());
                }
                if (player.level() instanceof ServerLevel here && Expedition.isRun(here.dimension())) {
                    // 되돌린 단계가 바꾸는 칸을 다시 — 6장 나쁜 결말(불 꺼짐 · 눈 떠짐) 뒤 고르기 앞 모습으로
                    setCells(here, chapter.steps().get(back).flow().set());
                }
                p.step = back;
                p.count = 0;
                save(player.getUUID(), chapter.number(), p);
                objective(player, chapter, p);
                if (step.flow().retry()) {
                    // 어둠에서 묻고 되돌아온 자리 — 천천히 밝아진다
                    StoryDialog.sceneThen(player, StoryScene.fadeIn(1500), NOTHING);
                }
            };
            if (!step.flow().retry() || !askRetry(player, chapter, p, at, back, fall, again)) {
                again.run();
            }
        };
        objective(player, chapter, p);
        // 떨어지기가 있으면 대사(와 그 앞 장면)를 다 읽은 뒤 정말로 떨어지고, 그다음에 "end" 장면(어두워지며 END) — 카메라를 옮기지 않는다
        List<StoryScene.Scene> early = fall == null ? step.scenes()
                : step.scenes().stream().filter(s -> s.at() != Integer.MAX_VALUE).toList();
        List<StoryScene.Scene> late = fall == null ? List.of()
                : step.scenes().stream().filter(s -> s.at() == Integer.MAX_VALUE).toList();
        Runnable done = fall == null ? after : () -> fall(player, fall, () -> {
            if (!play(player, List.of(), late, after)) {
                after.run();
            }
        });
        if (to != null && to.first()) {
            Runnable arrive = () -> {
                if (!player.hasDisconnected()) {
                    warp(player, to);
                    applyFlow(player, chapter, at, step);
                    if (fall != null) {
                        resetFall(player, fall);
                    }
                    if (!play(player, step.dialog(), early, done)) {
                        done.run();
                    }
                }
            };
            if (to.fade() <= 0 || !StoryDialog.sceneThen(player, StoryScene.fadeOut(to.fade()), arrive)) {
                arrive.run();
            }
        } else {
            applyFlow(player, chapter, at, step);
            if (fall != null) {
                resetFall(player, fall);
            }
            if (!play(player, step.dialog(), early, done)) {
                done.run();
            }
        }
    }

    // =========================
    // 2장 나쁜 결말 — 정말로 떨어지기(11-26)
    // =========================

    /** 떨어지기 단계에 들어설 때 — 발판이 빠져 있으면 다시 놓고(앞서 한 번 떨어졌던 판), 피해 막기를 켠다. */
    private void resetFall(ServerPlayer player, StoryChapter.Fall fall) {
        if (player.level() instanceof ServerLevel level && level.isLoaded(fall.pos())
                && !level.getBlockState(fall.pos()).is(Blocks.BARRIER)) {
            level.setBlockAndUpdate(fall.pos(), Blocks.BARRIER.defaultBlockState());
        }
        unhurt.add(player.getUUID());
    }

    /**
     * 칼날이 밧줄을 긋는 소리(11-27 사용자 "칼날이 밧줄을 그을 때도, 칼을 긋는 소리가 나면 좋을 것 같음") 뒤, 그 사람 스킨을 입힌 마네킹이
     * 대신 떨어진다(11-27 사용자 "3인칭 시점으로 빠지는 걸 유지하되 유저를 닮은 엔티티 하나를 만들어 빠져 죽는 걸 연출"). 진짜 사람은 발판 위에
     * 투명하게 남고, 장 파일 "fall" 의 카메라 장면이 옆에서 비춘다. fall.ticks() 동안 타는 소리 · 맞는 흔들림 뒤 쓰러지고(죽는 모습 · 연기),
     * 카메라 장면이 끝나면 then. 마네킹을 못 세우면 예전처럼 그 사람이 정말로 떨어진다 — 피해는 {@link #unhurt} 가 막는다.
     */
    private void fall(ServerPlayer player, StoryChapter.Fall fall, Runnable then) {
        if (player.hasDisconnected() || !(player.level() instanceof ServerLevel level)) {
            return;
        }
        unhurt.add(player.getUUID());
        kr.servermod.gui.Sounds.toPlayer(player, SoundEvents.PLAYER_ATTACK_SWEEP, 1.0F, 0.75F);
        kr.servermod.gui.Sounds.toPlayer(player, SoundEvents.SHEEP_SHEAR, 1.0F, 0.6F);
        kr.servermod.gui.Sounds.toPlayer(player, SoundEvents.LEAD_BREAK, 1.0F, 0.8F);
        Mannequin body = lookAlike(level, player);
        if (body == null) {
            level.setBlockAndUpdate(fall.pos(), Blocks.AIR.defaultBlockState());
        } else {
            hide(player, fall.ticks() + 20 * 20);
        }
        Burning b = new Burning(level, fall.pos(), ticks + fall.ticks(), then, body, ticks, body == null ? player.getY() : body.getY(),
                lavaTop(level, fall.pos()));
        burning.put(player.getUUID(), b);
        if (body != null && !fall.scenes().isEmpty()) {
            // 장면이 끝나면(쓰러지는 모습까지 보고 어두워진 뒤) 다음으로 — 못 보여 주는 사람(시험 봇)은 시간이 되면 바로
            b.camera = play(player, List.of(), fall.scenes(), () -> {
                if (!b.died) {
                    die(b, player);
                }
                b.finish();
            });
        }
    }

    /** 그 사람을 닮은 마네킹(그 사람 스킨 · 자리 · 방향) — 중력 없이 burnTick 이 떨어뜨린다. */
    private static Mannequin lookAlike(ServerLevel level, ServerPlayer player) {
        Mannequin body = EntityTypes.MANNEQUIN.create(level, EntitySpawnReason.COMMAND);
        if (body == null) {
            return null;
        }
        kr.servermod.mixin.MannequinAccessor access = (kr.servermod.mixin.MannequinAccessor) body;
        access.servermod$setProfile(net.minecraft.world.item.component.ResolvableProfile.createResolved(player.getGameProfile()));
        access.servermod$setHideDescription(true);
        access.servermod$setImmovable(true);
        body.setNoGravity(true);
        body.setInvulnerable(true); // 용암이 제멋대로 죽이지 않게 — 쓰러지는 때는 burnTick 이 정한다
        body.snapTo(player.getX(), player.getY(), player.getZ(), player.getYRot(), 0F);
        body.setYBodyRot(player.getYRot());
        body.setYHeadRot(player.getYHeadRot());
        body.addTag(DOUBLE_TAG);
        level.addFreshEntity(body);
        return body;
    }

    /** 진짜 사람을 잠깐 투명하게(카메라에 안 잡히게) — 손에 든 것도 떠 보이지 않게 빈 칸을 쥐여 준다. */
    private static void hide(ServerPlayer player, int ticks) {
        player.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.INVISIBILITY, ticks, 0,
                false, false, false));
        if (!player.getMainHandItem().isEmpty()) {
            for (int slot = 0; slot < 9; slot++) {
                if (player.getInventory().getItem(slot).isEmpty()) {
                    player.getInventory().setSelectedSlot(slot);
                    player.connection.send(new net.minecraft.network.protocol.game.ClientboundSetHeldSlotPacket(slot));
                    break;
                }
            }
        }
    }

    /** 발판 아래 용암 윗면 높이(못 찾으면 발판 3칸 아래). */
    private static double lavaTop(ServerLevel level, BlockPos pos) {
        for (int y = pos.getY() - 1; y >= pos.getY() - 12; y--) {
            BlockPos at = new BlockPos(pos.getX(), y, pos.getZ());
            if (level.getFluidState(at).is(net.minecraft.tags.FluidTags.LAVA)) {
                return y + 0.9;
            }
        }
        return pos.getY() - 3;
    }

    /** 쓰러짐 — 죽는 소리 · 쓰러지는 모습 · 연기. */
    private void die(Burning b, ServerPlayer player) {
        b.died = true;
        double x = b.body != null ? b.body.getX() : player.getX();
        double y = b.body != null ? b.body.getY() : player.getY();
        double z = b.body != null ? b.body.getZ() : player.getZ();
        b.level.playSound(null, x, y, z, SoundEvents.PLAYER_DEATH, SoundSource.PLAYERS, 1.0F, 1.0F);
        b.level.sendParticles(net.minecraft.core.particles.ParticleTypes.LARGE_SMOKE, x, y + 1.0, z, 12, 0.3, 0.6, 0.3, 0.02);
        if (b.body != null && !b.body.isRemoved()) {
            b.body.setInvulnerable(false);
            b.body.setHealth(0F);
            b.body.die(b.level.damageSources().lava());
        } else {
            b.level.sendParticles(net.minecraft.core.particles.ParticleTypes.POOF, x, y + 0.8, z, 24, 0.35, 0.5, 0.35, 0.03);
        }
    }

    /** 매 틱 — 떨어지는 마네킹을 옮기고 타는 소리 · 흔들림, 시간이 되면 쓰러지고(카메라 장면이 없으면 바로) 다음으로. */
    private void burnTick() {
        if (burning.isEmpty()) {
            return;
        }
        for (Iterator<Map.Entry<UUID, Burning>> it = burning.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<UUID, Burning> entry = it.next();
            Burning b = entry.getValue();
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            if (player == null || player.level() != b.level) {
                it.remove();
                unhurt.remove(entry.getKey());
                if (b.level.isLoaded(b.pos)) {
                    b.level.setBlockAndUpdate(b.pos, Blocks.BARRIER.defaultBlockState());
                }
                if (b.body != null) {
                    b.body.discard();
                }
                continue;
            }
            if (b.died) {
                continue; // 쓰러졌다 — 카메라 장면이 끝나기를 기다린다
            }
            LivingEntity burner = b.body != null ? b.body : player;
            if (b.body != null) {
                // 떨어진다(바닐라 중력처럼 점점 빨리) — 용암에 무릎까지 잠기면 멈추고 불이 붙는다
                int t = ticks - b.start;
                double floor = b.lavaY - 0.75;
                double y = Math.max(floor, b.startY - 0.04 * t * t);
                b.body.setPos(b.body.getX(), y, b.body.getZ());
                if (y <= floor && !b.splashed) {
                    b.splashed = true;
                    b.body.igniteForSeconds(30);
                    b.level.playSound(null, b.body.getX(), y, b.body.getZ(), SoundEvents.LAVA_POP, SoundSource.PLAYERS, 1.0F, 0.8F);
                    b.level.sendParticles(net.minecraft.core.particles.ParticleTypes.LAVA, b.body.getX(), b.lavaY, b.body.getZ(),
                            14, 0.4, 0.1, 0.4, 0.1);
                }
            }
            boolean burningNow = b.body != null ? b.splashed : player.isInLava() || player.isOnFire();
            if (burningNow && ticks % 8 == 0) {
                b.level.playSound(null, burner.getX(), burner.getY(), burner.getZ(), SoundEvents.PLAYER_HURT_ON_FIRE, SoundSource.PLAYERS,
                        1.0F, 0.9F + player.getRandom().nextFloat() * 0.2F);
                var hurt = new net.minecraft.network.protocol.game.ClientboundHurtAnimationPacket(burner);
                if (b.body != null) {
                    b.level.getChunkSource().sendToTrackingPlayers(b.body, hurt);
                } else {
                    player.connection.send(hurt);
                }
            }
            if (burningNow && ticks % 13 == 0) {
                b.level.playSound(null, burner.getX(), burner.getY(), burner.getZ(), SoundEvents.GENERIC_BURN, SoundSource.PLAYERS, 0.6F, 1.0F);
            }
            if (ticks >= b.until) {
                die(b, player);
                if (!b.camera) {
                    it.remove();
                    b.finish();
                }
            }
        }
    }

    /** 떨어지기가 끝남(어두운 채로 되돌아가기 직전) — 발판을 다시 놓고 불을 끄고 피해 막기 · 투명을 풀고 마네킹을 치운다. */
    private void landed(ServerPlayer player, StoryChapter.Fall fall) {
        Burning b = burning.remove(player.getUUID());
        if (b != null && b.body != null) {
            b.body.discard();
        }
        if (player.level() instanceof ServerLevel level) {
            if (level.isLoaded(fall.pos())) {
                level.setBlockAndUpdate(fall.pos(), Blocks.BARRIER.defaultBlockState());
            }
            for (Mannequin left : level.getEntities(EntityTypeTest.forClass(Mannequin.class), m -> m.entityTags().contains(DOUBLE_TAG))) {
                left.discard();
            }
        }
        player.removeEffect(net.minecraft.world.effect.MobEffects.INVISIBILITY);
        player.clearFire();
        server.execute(() -> {
            player.clearFire();
            unhurt.remove(player.getUUID());
        });
    }

    /**
     * 떨어지기 동안 피해를 안 받는 사람인지 — 표시가 있고, 지금도 스토리 모드로 떨어지기 단계에 있을 때만(끊겨 나갔다가 다른 곳에서 다치지 않는
     * 몸이 되지 않게). 시험도 본다.
     */
    public boolean unhurt(ServerPlayer player) {
        if (!unhurt.contains(player.getUUID())) {
            return false;
        }
        StoryChapter chapter = StoryMode.active(player) ? chapterFor(player) : null;
        Progress p = chapter == null ? null : progressOf(player.getUUID(), chapter.number());
        if (p == null || p.step < 0 || p.step >= chapter.steps().size() || chapter.steps().get(p.step).flow().fall() == null) {
            unhurt.remove(player.getUUID());
            return false;
        }
        return true;
    }

    /** 잠든 몹을 세운 판(판 월드가 닫히면 같이 잊는다). */
    private final Set<ServerLevel> sleepersPlaced = java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());

    /**
     * 몰래 지나가기 단계(2장)의 잠든 몹 — 판 사람 중 그 단계인 사람이 있으면 한 번 세우고(잡은 몹은 다시 안 채움), 아무도 그 단계가
     * 아니면 깬 것까지 모두 치운다. 쓰러졌다 오면 깬 몹이 그대로 남아 있다(살아남는 수밖에).
     */
    private void keepSleepers(StoryMode.Run run, StoryChapter chapter, ServerLevel level) {
        StoryChapter.Step at = null;
        for (UUID id : run.members()) {
            Progress p = progressOf(id, chapter.number());
            if (!p.done && p.step >= 0 && p.step < chapter.steps().size() && !chapter.steps().get(p.step).flow().sleepers().isEmpty()) {
                at = chapter.steps().get(p.step);
            }
        }
        if (at == null) {
            if (sleepersPlaced.remove(level)) {
                level.getEntities(EntityTypeTest.forClass(Mob.class), m -> m.entityTags().contains(TAG_SLEEPER)).forEach(Mob::discard);
            }
            return;
        }
        if (sleepersPlaced.contains(level)) {
            return;
        }
        List<StoryChapter.Sleeper> wanted = at.flow().sleepers();
        StoryChapter.Sleeper first = wanted.getFirst();
        if (!level.isLoaded(BlockPos.containing(first.x(), first.y(), first.z()))) {
            return; // 그 자리 청크가 아직 안 열림 — 가까이 오면 세운다
        }
        level.getEntities(EntityTypeTest.forClass(Mob.class), m -> m.entityTags().contains(TAG_SLEEPER)).forEach(Mob::discard);
        for (int i = 0; i < wanted.size(); i++) {
            spawnSleeper(level, wanted.get(i), i);
        }
        sleepersPlaced.add(level);
    }

    private static void spawnSleeper(ServerLevel level, StoryChapter.Sleeper sleeper, int index) {
        EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.getValue(Identifier.parse(full(sleeper.entity())));
        if (!(type.spawn(level, BlockPos.containing(sleeper.x(), sleeper.y(), sleeper.z()), EntitySpawnReason.EVENT) instanceof Mob mob)) {
            return;
        }
        mob.snapTo(sleeper.x(), sleeper.y(), sleeper.z(), sleeper.yaw(), 0F);
        mob.setYHeadRot(sleeper.yaw());
        mob.setYBodyRot(sleeper.yaw());
        mob.setNoAi(true);
        mob.setPersistenceRequired();
        mob.addTag(TAG_SLEEPER);
        mob.addTag(TAG_SLEEPER + "_" + index);
    }

    /**
     * 몰래 지나가기 — 웅크리지 않고 가까이 오거나(서서 {@link #WAKE_STANDING} · 웅크려 {@link #WAKE_SNEAKING} 칸) 잠든 몹을 때리면 깨어나
     * 덤빈다. 깬 몹 둘레의 잠든 몹도 같이 깬다. 대사를 읽는 동안은 안 깬다. 시험이 바로 부른다.
     */
    public void checkSneak(ServerPlayer player) {
        StoryChapter chapter = chapterFor(player);
        if (chapter == null || !StoryMode.active(player) || StoryDialog.waiting(player) || !(player.level() instanceof ServerLevel level)) {
            return;
        }
        Progress p = progressOf(player.getUUID(), chapter.number());
        if (p.done || p.step < 0 || p.step >= chapter.steps().size() || chapter.steps().get(p.step).flow().sleepers().isEmpty()) {
            return;
        }
        double reach = player.isCrouching() ? WAKE_SNEAKING : WAKE_STANDING;
        List<Mob> asleep = new ArrayList<>(level.getEntities(EntityTypeTest.forClass(Mob.class),
                m -> m.isAlive() && m.isNoAi() && m.entityTags().contains(TAG_SLEEPER)));
        List<Mob> woke = new ArrayList<>();
        for (Mob mob : asleep) {
            if (mob.distanceToSqr(player) <= reach * reach || mob.getLastHurtByMob() != null) {
                woke.add(mob);
            }
        }
        if (woke.isEmpty()) {
            return;
        }
        for (Mob mob : asleep) {
            if (!woke.contains(mob) && woke.stream().anyMatch(w -> w.distanceToSqr(mob) <= WAKE_CHAIN * WAKE_CHAIN)) {
                woke.add(mob);
            }
        }
        for (Mob mob : woke) {
            mob.setNoAi(false);
            mob.setTarget(player);
            mob.setHomeTo(mob.blockPosition(), 16);
        }
        level.playSound(null, player.blockPosition(), SoundEvents.NOTE_BLOCK_BASS.value(), SoundSource.HOSTILE, 1.0f, 0.5f);
    }

    /** 채우기(장 파일 "fills")를 마친 판 월드 — 판 월드가 닫히면 같이 잊는다. */
    private final Set<ServerLevel> filled = java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());

    /** 판 월드를 열면 한 번 — 장의 채우기 상자를 차례대로 채운다(동굴 파기 · 용암 무대, 2장). 청크는 불러서. */
    private void keepFills(ServerLevel level, StoryChapter chapter) {
        if (chapter.fills().isEmpty() || !filled.add(level)) {
            return;
        }
        int count = 0;
        for (StoryChapter.Fill fill : chapter.fills()) {
            if (!Expedition.matches(fill.world(), level.dimension())) {
                continue;
            }
            BlockState state = propState(fill.block());
            BlockPos a = fill.from();
            BlockPos b = fill.to();
            for (int x = Math.min(a.getX(), b.getX()); x <= Math.max(a.getX(), b.getX()); x++) {
                for (int y = Math.min(a.getY(), b.getY()); y <= Math.max(a.getY(), b.getY()); y++) {
                    for (int z = Math.min(a.getZ(), b.getZ()); z <= Math.max(a.getZ(), b.getZ()); z++) {
                        if (!fill.covers(x, z)) {
                            continue; // 둥근 채우기(6장 꼭대기)의 상자 모서리
                        }
                        level.setBlock(new BlockPos(x, y, z), state, net.minecraft.world.level.block.Block.UPDATE_CLIENTS);
                        count++;
                    }
                }
            }
        }
        ServerMod.LOGGER.info("원정 이야기: {} 판에 채우기 {} 칸", chapter.label(), count);
    }

    /** 시험용 — 이 판 월드를 다시 채우게(채우기를 바꿔 본 뒤). */
    public void refillForTest(ServerLevel level) {
        filled.remove(level);
        sleepersPlaced.remove(level);
    }

    /**
     * 잡기 단계의 몹(장 파일 "spawn") — 그 자리 가까이 온 사람이 대사를 다 읽었으면 남은 수만큼 채워 둔다. 쓰러졌다 돌아와도, 끊겼다 와도
     * 모자라면 다시 채운다. 그 단계가 아무에게도 안 남았으면 지운다. 시험이 바로 부른다.
     */
    public void keepSpawns() {
        for (StoryMode.Run run : mode.runs()) {
            StoryChapter chapter = chapters.get(run.chapter);
            ServerLevel level = run.level();
            if (chapter == null || level == null) {
                continue;
            }
            StoryChapter.Spawn spawn = null;
            int left = 0;
            boolean ready = false;
            for (UUID id : run.members()) {
                Progress p = progressOf(id, chapter.number());
                if (p.done || p.step < 0 || p.step >= chapter.steps().size()) {
                    continue;
                }
                StoryChapter.Step step = chapter.steps().get(p.step);
                if (step.spawn() == null) {
                    continue;
                }
                spawn = step.spawn();
                left = Math.max(left, step.objective().count() - p.count);
                ServerPlayer player = server.getPlayerList().getPlayer(id);
                ready |= player != null && player.level() == level && !StoryDialog.waiting(player)
                        && player.position().distanceToSqr(Vec3.atCenterOf(spawn.pos())) <= SPAWN_RANGE * SPAWN_RANGE;
            }
            keepBlizzard(run, chapter, level);
            if (chapter.night()) {
                // 늘 밤인 판 — 어두워서 저절로 생기는 몬스터는 이야기에 없는 것이라 치운다(불러낸 것만 남긴다)
                level.getEntities(EntityTypeTest.forClass(Mob.class),
                        m -> m instanceof net.minecraft.world.entity.monster.Enemy && !m.entityTags().contains(TAG_SPAWN)
                                && !m.entityTags().contains(TAG_SLEEPER)).forEach(Mob::discard);
            }
            keepSleepers(run, chapter, level);
            List<Mob> alive = new ArrayList<>(level.getEntities(EntityTypeTest.forClass(Mob.class), m -> m.isAlive() && m.entityTags().contains(TAG_SPAWN)));
            if (spawn != null) {
                // 싸움터 밖으로 나간 몹(활 쏘며 뒷걸음치다 비탈 아래로 · 멀리 떠돎, 11-12 사용자 "일부 몬스터가 밖으로 이탈")은 안으로 데려온다
                for (Mob mob : alive) {
                    double dx = mob.getX() - (spawn.pos().getX() + 0.5);
                    double dz = mob.getZ() - (spawn.pos().getZ() + 0.5);
                    double out = spawn.radius() + LEASH_EXTRA;
                    if (dx * dx + dz * dz > out * out || Math.abs(mob.getY() - spawn.pos().getY()) > LEASH_HEIGHT
                            || !level.getWorldBorder().isWithinBounds(mob.blockPosition())) {
                        BlockPos back = spotNear(level, spawn);
                        if (back != null) {
                            mob.getNavigation().stop();
                            mob.snapTo(back.getX() + 0.5, back.getY(), back.getZ() + 0.5, mob.getYRot(), 0F);
                        }
                    }
                }
            }
            if (spawn == null) {
                alive.forEach(Mob::discard);
            } else if (ready) {
                for (int i = alive.size(); i < left; i++) {
                    spawnMob(level, spawn);
                }
            }
        }
    }

    /**
     * 몹을 부르는 단계 동안 그 사람 화면에만 눈이 내린다 — 판 월드는 본 월드 날씨를 따라서 날씨를 바꿀 수 없다. 다른 월드로 가면
     * 클라이언트 월드가 새로 생겨 저절로 그친다.
     */
    private void keepBlizzard(StoryMode.Run run, StoryChapter chapter, ServerLevel level) {
        for (UUID id : run.members()) {
            ServerPlayer player = server.getPlayerList().getPlayer(id);
            if (player == null) {
                blizzard.remove(id);
                continue;
            }
            Progress p = progressOf(id, chapter.number());
            boolean now = player.level() == level && !p.done && p.step >= 0 && p.step < chapter.steps().size()
                    && (chapter.steps().get(p.step).spawn() != null || chapter.steps().get(p.step).flow().blizzard());
            if (now && blizzard.add(id)) {
                player.connection.send(new ClientboundGameEventPacket(ClientboundGameEventPacket.START_RAINING, 0F));
                player.connection.send(new ClientboundGameEventPacket(ClientboundGameEventPacket.RAIN_LEVEL_CHANGE, 1F));
                player.connection.send(new ClientboundGameEventPacket(ClientboundGameEventPacket.THUNDER_LEVEL_CHANGE, 1F));
            } else if (!now && blizzard.remove(id)) {
                player.connection.send(new ClientboundGameEventPacket(ClientboundGameEventPacket.STOP_RAINING, 0F));
                player.connection.send(new ClientboundGameEventPacket(ClientboundGameEventPacket.RAIN_LEVEL_CHANGE, 0F));
                player.connection.send(new ClientboundGameEventPacket(ClientboundGameEventPacket.THUNDER_LEVEL_CHANGE, 0F));
            }
        }
    }

    private final Map<UUID, StoryTarget.Payload> targets = new HashMap<>();

    /** 목표 화살표 — 바뀌었을 때(또는 again 이면 다시) 그 사람에게 지금 목표 자리를 보낸다. */
    private void keepTarget(ServerPlayer player, boolean again) {
        StoryTarget.Payload now = targetOf(player);
        StoryTarget.Payload before = targets.put(player.getUUID(), now);
        if ((again || !now.equals(before))
                && net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.canSend(player, StoryTarget.Payload.TYPE)) {
            net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.send(player, now);
        }
    }

    /** 지금 목표가 있는 자리 — 스토리 모드가 아니거나 그 자리가 다른 월드면 없음. 시험이 바로 부른다. */
    public StoryTarget.Payload targetOf(ServerPlayer player) {
        StoryMode.Run run = mode.runOf(player);
        StoryChapter chapter = run == null ? null : chapters.get(run.chapter);
        if (chapter == null || !StoryMode.active(player)) {
            return StoryTarget.Payload.NONE;
        }
        Progress p = progressOf(player.getUUID(), chapter.number());
        if (p.done || p.step < 0 || p.step >= chapter.steps().size()) {
            return StoryTarget.Payload.NONE;
        }
        StoryChapter.Step step = chapter.steps().get(p.step);
        StoryChapter.Objective goal = step.objective();
        ResourceKey<Level> here = player.level().dimension();
        switch (goal.type()) {
            case "go", "sneak" -> {
                StoryChapter.Place place = chapter.places().get(goal.place());
                if (place != null && Expedition.matches(place.world(), here)) {
                    return new StoryTarget.Payload(true, place.x(), place.y(), place.z());
                }
            }
            case "inspect" -> {
                if (goal.pos() != null && (goal.world() == null || Expedition.matches(goal.world(), here))) {
                    return new StoryTarget.Payload(true, goal.pos().getX() + 0.5, goal.pos().getY(), goal.pos().getZ() + 0.5);
                }
            }
            case "inspect_all" -> {
                // 아직 안 본 곳 가운데 첫째
                for (int i = 0; i < goal.spots().size(); i++) {
                    if ((p.count & (1 << i)) == 0 && Expedition.matches(goal.world(), here)) {
                        BlockPos at = goal.spots().get(i).at().getFirst();
                        return new StoryTarget.Payload(true, at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
                    }
                }
            }
            case "inspect_order" -> {
                // 정답 칸이 아니라 목표의 pos(없으면 가운데 칸) — 나침반이 답을 알려 주면 안 된다
                BlockPos at = goal.pos() != null ? goal.pos() : goal.spots().isEmpty() ? null : goal.spots().get(goal.spots().size() / 2).at().getFirst();
                if (at != null && Expedition.matches(goal.world(), here)) {
                    return new StoryTarget.Payload(true, at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
                }
            }
            case "kill" -> {
                if (step.spawn() != null) {
                    return new StoryTarget.Payload(true, step.spawn().pos().getX() + 0.5, step.spawn().pos().getY(), step.spawn().pos().getZ() + 0.5);
                }
            }
            default -> {
                StoryChapter.Npc npc = goal.npc() == null ? null : chapter.npcs().get(goal.npc());
                if (npc != null && Expedition.matches(npc.world(), here)) {
                    return new StoryTarget.Payload(true, npc.x(), npc.y(), npc.z());
                }
            }
        }
        return StoryTarget.Payload.NONE;
    }

    /** 주민 표시 태그 — 시험이 본다. */
    public static String npcTag(String id) {
        return TAG_PREFIX + id;
    }

    /** 불러낸 몹이 불러낸 자리에서 이만큼(칸, 반지름에 더해) 넘게 벗어나거나 위아래로 이만큼 넘게 벗어나면 안으로 데려온다. */
    private static final int LEASH_EXTRA = 8;
    private static final int LEASH_HEIGHT = 14;

    /**
     * (x, z) 에서 몹이 설 칸 — 보통은 하늘 쪽 땅 위, 땅속 싸움(spawn "cave")이면 pos 높이 둘레(위 2칸 ~ 아래 4칸)의 바닥 위.
     * 땅속인데 설 바닥이 없으면(벽 속) null.
     */
    /** 시험용 — {@link #standOn}. */
    public static BlockPos standOnForTest(ServerLevel level, StoryChapter.Spawn spawn, int x, int z) {
        return standOn(level, spawn, x, z);
    }

    private static BlockPos standOn(ServerLevel level, StoryChapter.Spawn spawn, int x, int z) {
        if (!spawn.cave()) {
            return new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
        }
        int base = spawn.pos().getY();
        double floor = StoryWalk.groundY(level, x + 0.5, z + 0.5, base);
        BlockPos feet = BlockPos.containing(x, floor, z);
        BlockPos below = feet.below();
        if (level.getBlockState(below).getCollisionShape(level, below).isEmpty() || !StoryWalk.clear(level, x, floor, z)) {
            return null;
        }
        return feet;
    }

    /** 불러낼 자리 둘레의 설 수 있는 한 칸 — 못 찾으면 null. */
    private static BlockPos spotNear(ServerLevel level, StoryChapter.Spawn spawn) {
        for (int tries = 0; tries < 8; tries++) {
            double angle = level.getRandom().nextDouble() * Math.PI * 2;
            double reach = spawn.radius() * (0.5 + level.getRandom().nextDouble() * 0.5);
            int x = spawn.pos().getX() + (int) Math.round(Math.cos(angle) * reach);
            int z = spawn.pos().getZ() + (int) Math.round(Math.sin(angle) * reach);
            if (!level.hasChunk(x >> 4, z >> 4)) {
                continue;
            }
            BlockPos at = standOn(level, spawn, x, z);
            if (at == null || level.getBlockState(at.below()).is(Blocks.POWDER_SNOW) || !level.getFluidState(at.below()).isEmpty()) {
                continue;
            }
            return at;
        }
        return null;
    }

    private static void spawnMob(ServerLevel level, StoryChapter.Spawn spawn) {
        EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.getValue(Identifier.parse(full(spawn.entity())));
        for (int tries = 0; tries < 8; tries++) {
            double angle = level.getRandom().nextDouble() * Math.PI * 2;
            double reach = spawn.radius() * (0.5 + level.getRandom().nextDouble() * 0.5);
            int x = spawn.pos().getX() + (int) Math.round(Math.cos(angle) * reach);
            int z = spawn.pos().getZ() + (int) Math.round(Math.sin(angle) * reach);
            if (!level.hasChunk(x >> 4, z >> 4)) {
                continue;
            }
            BlockPos at = standOn(level, spawn, x, z);
            if (at == null || level.getBlockState(at.below()).is(Blocks.POWDER_SNOW) || !level.getFluidState(at.below()).isEmpty()) {
                continue;
            }
            if (type.spawn(level, at, EntitySpawnReason.EVENT) instanceof Mob mob) {
                mob.setPersistenceRequired();
                mob.addTag(TAG_SPAWN);
                // 떠돌아다닐 때 이 둘레를 안 벗어난다(쫓거나 뒷걸음칠 땐 벗어날 수 있어 keepSpawns 가 다시 데려온다)
                mob.setHomeTo(spawn.pos(), spawn.radius() + LEASH_EXTRA);
                if ("crow".equals(spawn.outfit())) {
                    crow(mob);
                } else if (mob.typeHolder().is(EntityTypeTags.BURN_IN_DAYLIGHT)) {
                    // 낮에 불러낸 언데드는 플레이어가 잡기 전에 타 죽는다 — 머리에 뭔가 쓰면 안 탄다(안 닳게, 안 떨어뜨리게)
                    ItemStack hood = new ItemStack(Items.LEATHER_HELMET);
                    hood.set(DataComponents.UNBREAKABLE, Unit.INSTANCE);
                    hood.set(DataComponents.DYED_COLOR, new DyedItemColor(0xE3EEF4));
                    mob.setItemSlot(EquipmentSlot.HEAD, hood);
                    mob.setDropChance(EquipmentSlot.HEAD, 0F);
                }
                if (spawn.boss() != null && StoryBoss.wanted(level)) {
                    StoryBoss.make(mob, spawn.boss()); // 6장 「까마귀」 — 처음 불러낸 하나가 우두머리
                }
                return;
            }
        }
    }

    /** 까마귀단 옷차림 — 검은 두건 · 웃옷(안 닳고 안 떨어짐), 이름 「까마귀단」(가까이서 볼 때만). */
    public static void crow(Mob mob) {
        for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST}) {
            ItemStack cloth = new ItemStack(slot == EquipmentSlot.HEAD ? Items.LEATHER_HELMET : Items.LEATHER_CHESTPLATE);
            cloth.set(DataComponents.UNBREAKABLE, Unit.INSTANCE);
            cloth.set(DataComponents.DYED_COLOR, new DyedItemColor(CROW_BLACK));
            mob.setItemSlot(slot, cloth);
            mob.setDropChance(slot, 0F);
        }
        mob.setCustomName(Component.literal("까마귀단"));
        mob.setCustomNameVisible(false);
        mob.addTag(TAG_CROW);
    }

    /** 까마귀단 표시(시험이 센다). */
    public static final String TAG_CROW = ServerMod.MOD_ID + "_story_crow";

    /** 가기 목표 — 그 장소 안에 들어왔는지(시험이 바로 부른다). */
    public void checkGo(ServerPlayer player) {
        StoryChapter chapter = chapterFor(player);
        if (chapter == null) {
            return;
        }
        Progress p = progressOf(player.getUUID(), chapter.number());
        if (p.step < 0) {
            return;
        }
        StoryChapter.Objective goal = chapter.steps().get(p.step).objective();
        StoryChapter.Place place = goal.type().equals("go") || goal.type().equals("sneak") ? chapter.places().get(goal.place()) : null;
        if (place != null && place.contains(player.level().dimension(), player.position())) {
            complete(player, chapter, p);
        } else if (goal.type().equals("look") && goal.pos() != null && StoryMode.active(player)
                && player.level() == levelFor(player, goal.world()) && looksAt(player, goal.pos())) {
            complete(player, chapter, p);
        } else if (goal.type().equals("look_up") && StoryMode.active(player)
                && player.level() == levelFor(player, goal.world()) && looksUp(player)) {
            complete(player, chapter, p);
        }
    }

    /**
     * 4장 얼음 속의 눈 — 눈이 있는 단계의 사람이면 매 틱 눈에게 보인다(떠 있을 때 움직이면 굴 들머리로). 들켰으면 true.
     * 시험이 바로 부른다(가짜 플레이어는 사람 목록에 없어 매 틱 돌지 않는다).
     */
    public boolean watchEye(ServerPlayer player) {
        StoryMode.Run run = mode.runOf(player);
        if (run == null || !(player.level() instanceof ServerLevel level) || run.level() != level) {
            return false;
        }
        StoryChapter chapter = chapters.get(run.chapter);
        if (chapter == null) {
            return false;
        }
        Progress p = progressOf(player.getUUID(), chapter.number());
        if (p.done || p.step < 0 || p.step >= chapter.steps().size()) {
            return false;
        }
        StoryChapter.Eye eye = chapter.steps().get(p.step).flow().eye();
        if (eye == null || !Expedition.matches(eye.world(), level.dimension())) {
            return false;
        }
        StoryChapter.Place area = chapter.places().get(eye.area());
        boolean inside = area != null && area.contains(level.dimension(), player.position());
        return StoryEye.see(player, level, chapter.number(), p.step, eye, inside, StoryDialog.waiting(player));
    }

    /**
     * 시간 안에(6장 불을 끈 사이) — 판 안에서 그 단계에 timer 가 있으면 센다. 다 지나면 fail 대사 · reset 자리로. 시험이 바로 부른다.
     * 다 지나서 되돌렸으면 true.
     */
    public boolean watchTimer(ServerPlayer player) {
        StoryMode.Run run = mode.runOf(player);
        if (run == null || !(player.level() instanceof ServerLevel level) || run.level() != level) {
            return false;
        }
        StoryChapter chapter = chapters.get(run.chapter);
        if (chapter == null) {
            return false;
        }
        Progress p = progressOf(player.getUUID(), chapter.number());
        if (p.done || p.step < 0 || p.step >= chapter.steps().size()) {
            return false;
        }
        StoryChapter.Timer timer = chapter.steps().get(p.step).flow().timer();
        if (timer == null) {
            return false;
        }
        if (StoryTimer.see(player, chapter.number(), p.step, timer, StoryDialog.waiting(player)) != StoryTimer.Result.FAIL) {
            return false;
        }
        if (timer.reset() != null) {
            warp(player, timer.reset());
        }
        if (!timer.fail().isEmpty()) {
            // 실패 대사를 읽는 동안은 타이머가 멈춰야 한다(StoryDialog.waiting)
            StoryDialog.showThen(player, timer.fail(), looks(timer.fail()), NOTHING);
        }
        return true;
    }

    /** 하늘을 올려다보는 각(아래로 −90 이 꼭대기) — 3장 「하늘 올려다보기」(달이 없다). */
    public static final float LOOK_UP_PITCH = -40f;

    /** "하늘 올려다보기"(look_up 목표, 12-03) — 하늘이 보이는 곳에서 고개를 {@link #LOOK_UP_PITCH}도보다 더 들었다. */
    public static boolean looksUp(net.minecraft.world.entity.player.Player player) {
        return outside(player) && player.getXRot() <= LOOK_UP_PITCH;
    }

    private void onKill(net.minecraft.world.entity.LivingEntity dead, net.minecraft.world.damagesource.DamageSource source) {

        if (dead instanceof Mob mob) {
            StoryBoss.died(mob); // 6장 우두머리 — 누가 잡았든 그 판에선 다시 안 나온다
        }

        if (!(dead.level() instanceof ServerLevel level) || !(source.getEntity() instanceof ServerPlayer killer)) {
            return;
        }

        Set<ServerPlayer> credited = new HashSet<>(level.getEntitiesOfClass(ServerPlayer.class,
                dead.getBoundingBox().inflate(KILL_SHARE_RADIUS)));
        credited.add(killer);
        String type = BuiltInRegistries.ENTITY_TYPE.getKey(dead.getType()).toString();

        for (ServerPlayer player : credited) {
            StoryChapter chapter = chapterFor(player);
            if (chapter == null) {
                continue;
            }
            Progress p = progressOf(player.getUUID(), chapter.number());
            if (p.step < 0) {
                continue;
            }
            StoryChapter.Objective goal = chapter.steps().get(p.step).objective();
            if (!goal.type().equals("kill") || !type.equals(full(goal.entity()))) {
                continue;
            }
            StoryChapter.Place place = goal.place() == null ? null : chapter.places().get(goal.place());
            if (place != null && !place.contains(level.dimension(), dead.position())) {
                continue;
            }
            p.count++;
            if (p.count >= goal.count()) {
                complete(player, chapter, p);
            } else {
                save(player.getUUID(), chapter.number(), p);
                player.sendOverlayMessage(Component.literal(goal.text() + " " + p.count + "/" + goal.count()).withStyle(ChatFormatting.AQUA));
                bar(player, chapter, p);
            }
        }
    }

    /** 조사하기 목표 — 그 자리의 블록을 우클릭. 맞으면 true(다른 일은 막는다). */
    public boolean inspect(ServerPlayer player, BlockPos pos) {
        StoryChapter chapter = chapterFor(player);
        if (chapter == null) {
            return false;
        }
        Progress p = progressOf(player.getUUID(), chapter.number());
        if (p.step < 0) {
            return false;
        }
        StoryChapter.Objective goal = chapter.steps().get(p.step).objective();
        var clicked = player.level().getBlockState(pos);
        if (clicked.getBlock() instanceof net.minecraft.world.level.block.DoorBlock
                && clicked.getValue(net.minecraft.world.level.block.DoorBlock.HALF)
                == net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER) {
            pos = pos.below(); // 문은 아래쪽 칸으로 적는다 — 위쪽을 눌러도 같다
        }
        if (goal.type().equals("inspect_all") && Expedition.matches(goal.world(), player.level().dimension())) {
            for (int i = 0; i < goal.spots().size(); i++) {
                StoryChapter.Spot spot = goal.spots().get(i);
                if (!spot.at().contains(pos)) {
                    continue;
                }
                if ((p.count & (1 << i)) != 0) {
                    return true; // 이미 본 곳
                }
                int step = p.step;
                p.count |= 1 << i;
                kr.servermod.gui.Sounds.toPlayer(player, SoundEvents.ENDERMAN_TELEPORT, 0.6f, 1.2f);
                if (spot.becomes() != null) {
                    // 본 곳이 바뀐다 — 3장 「불 끄기」: 모닥불 · 초가 꺼진다(소품은 블록 종류만 지키니 상태는 그대로 남는다).
                    // 누르는 칸이 여럿이면 모두(4장 별지기 문 — 채우기로 지은 문이 통째로 열린다)
                    // 비거나 물이 되면 원래 블록이 부서지는 소리(4장 돌문 · 5장 썩은 뚜껑)
                    BlockState after = propState(spot.becomes());
                    BlockState before = player.level().getBlockState(spot.at().getFirst());
                    boolean gone = after.isAir() || (!after.getFluidState().isEmpty() && after.getBlock() instanceof net.minecraft.world.level.block.LiquidBlock);
                    for (BlockPos cell : spot.at()) {
                        player.level().setBlockAndUpdate(cell, after);
                    }
                    player.level().playSound(null, spot.at().getFirst(), gone ? before.getSoundType().getBreakSound() : SoundEvents.FIRE_EXTINGUISH,
                            SoundSource.BLOCKS, gone ? 1.0f : 0.6f, gone ? 0.6f : 1.0f);
                }
                if (!spot.dialog().isEmpty()) {
                    StoryDialog.show(player, spot.dialog(), looks(spot.dialog()));
                }
                if (Integer.bitCount(p.count) >= goal.spots().size()) {
                    complete(player, chapter, p);
                } else {
                    for (ServerPlayer member : mode.party(player)) {
                        Progress mine = member == player ? p : progressOf(member.getUUID(), chapter.number());
                        if (!mine.done && mine.step == step) {
                            mine.count |= 1 << i;
                            save(member.getUUID(), chapter.number(), mine);
                            bar(member, chapter, mine);
                        }
                    }
                }
                return true;
            }
            return false;
        }
        if (goal.type().equals("inspect_order") && Expedition.matches(goal.world(), player.level().dimension())) {
            return pressInOrder(player, chapter, p, goal, pos);
        }
        if (!goal.type().equals("inspect") || !(pos.equals(goal.pos()) || goal.also().contains(pos))
                || !Expedition.matches(goal.world(), player.level().dimension())) {
            return false;
        }
        if (goal.item() != null) {
            Item needed = item(goal.item());
            if (count(player, needed) < goal.count()) {
                player.sendOverlayMessage(Component.literal("잠겨 있다. " + new ItemStack(needed).getHoverName().getString() + kr.servermod.Josa.iGa(new ItemStack(needed).getHoverName().getString()) + " 필요할 것 같다.")
                        .withStyle(ChatFormatting.GRAY));
                return true;
            }
            take(player, needed, goal.count());
        }
        openDoor(player.level(), pos);
        complete(player, chapter, p);
        return true;
    }

    /**
     * 차례 맞추기(12-04 5장 숨은 방 별돌 Ⅲ · Ⅶ · Ⅰ) — order 의 다음 칸을 누르면 becomes 로 바뀌고 한 칸 나아간다. 이미 눌린 칸은 그대로.
     * 다른 칸을 누르면 눌린 칸이 모두 base 로 돌아가고 처음부터(wrong 대사 · 가라앉는 소리). 자리 밖이면 false.
     */
    private boolean pressInOrder(ServerPlayer player, StoryChapter chapter, Progress p, StoryChapter.Objective goal, BlockPos pos) {
        int step = p.step;
        int done = Math.clamp(p.count, 0, goal.order().size());
        int next = press(player.level(), goal, done, pos);
        if (next == PRESS_NONE) {
            return false;
        }
        if (next == PRESS_SAME) {
            return true; // 이미 맞게 누른 칸
        }
        p.count = next;
        if (next == 0) {
            kr.servermod.gui.Sounds.toPlayer(player, SoundEvents.NOTE_BLOCK_BASS.value(), 0.8f, 0.6f);
            for (ServerPlayer member : mode.party(player)) {
                Progress mine = member == player ? p : progressOf(member.getUUID(), chapter.number());
                if (!mine.done && mine.step == step) {
                    mine.count = 0;
                    save(member.getUUID(), chapter.number(), mine);
                    bar(member, chapter, mine);
                }
            }
            if (!goal.wrong().isEmpty()) {
                StoryDialog.show(player, goal.wrong(), looks(goal.wrong()));
            } else {
                player.sendOverlayMessage(Component.literal("별돌이 모두 가라앉았습니다. 처음부터 다시 누릅니다.").withStyle(ChatFormatting.GRAY));
            }
            return true;
        }
        StoryChapter.Spot spot = goal.spots().get(goal.order().get(done));
        kr.servermod.gui.Sounds.toPlayer(player, SoundEvents.NOTE_BLOCK_CHIME.value(), 0.7f, 0.9f + 0.3f * done);
        if (!spot.dialog().isEmpty()) {
            StoryDialog.show(player, spot.dialog(), looks(spot.dialog()));
        }
        if (p.count >= goal.order().size()) {
            complete(player, chapter, p);
        } else {
            for (ServerPlayer member : mode.party(player)) {
                Progress mine = member == player ? p : progressOf(member.getUUID(), chapter.number());
                if (!mine.done && mine.step == step) {
                    mine.count = next;
                    save(member.getUUID(), chapter.number(), mine);
                    bar(member, chapter, mine);
                }
            }
        }
        return true;
    }

    /** {@link #press} 의 답 — 차례 맞추기 자리가 아님 · 이미 맞게 누른 칸(그대로). */
    public static final int PRESS_NONE = -1;
    public static final int PRESS_SAME = -2;

    /**
     * 차례 맞추기 한 번 — done 칸까지 맞게 누른 상태에서 pos 를 누름. 블록을 바꾸고 새 수를 돌려준다(틀리면 0 · 눌린 칸은 base 로).
     * 시험이 바로 부른다.
     */
    public static int press(Level level, StoryChapter.Objective goal, int done, BlockPos pos) {
        int pressed = -1;
        for (int i = 0; i < goal.spots().size(); i++) {
            if (goal.spots().get(i).at().contains(pos)) {
                pressed = i;
                break;
            }
        }
        if (pressed < 0 || goal.order().isEmpty() || done >= goal.order().size()) {
            return PRESS_NONE;
        }
        if (goal.order().subList(0, done).contains(pressed)) {
            return PRESS_SAME;
        }
        if (goal.order().get(done) != pressed) {
            for (int k = 0; k < done; k++) {
                StoryChapter.Spot back = goal.spots().get(goal.order().get(k));
                if (back.base() != null) {
                    BlockState base = propState(back.base());
                    for (BlockPos cell : back.at()) {
                        level.setBlockAndUpdate(cell, base);
                    }
                }
            }
            level.playSound(null, pos, SoundEvents.BASALT_BREAK, SoundSource.BLOCKS, 1.0f, 0.5f);
            return 0;
        }
        becomes(level, goal.spots().get(pressed));
        // 한 칸 맞을 때마다 한 음씩 올라간다
        level.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 1.2f, 0.8f + 0.25f * done);
        return done + 1;
    }

    /** 조사한 블록이 문(철문 포함) · 다락문 · 울타리 문이면 연다. */
    private static void openDoor(Level level, BlockPos pos) {
        var state = level.getBlockState(pos);
        if (state.getBlock() instanceof net.minecraft.world.level.block.DoorBlock door) {
            door.setOpen(null, level, state, pos, true); // 소리도 문이 낸다
        } else if (state.hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.OPEN)) {
            level.setBlockAndUpdate(pos, state.setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.OPEN, true));
            level.playSound(null, pos, SoundEvents.IRON_TRAPDOOR_OPEN, SoundSource.BLOCKS, 1.0f, 0.8f);
        }
    }

    /** 지도 · 일기장 창을 엶 — read 목표. */
    public void onRead(ServerPlayer player, Item book) {
        StoryChapter chapter = chapterFor(player);
        if (chapter == null) {
            return;
        }
        Progress p = progressOf(player.getUUID(), chapter.number());
        if (p.step < 0 || p.done) {
            return;
        }
        StoryChapter.Objective goal = chapter.steps().get(p.step).objective();
        if (goal.type().equals("read") && goal.item() != null && item(goal.item()) == book) {
            complete(player, chapter, p);
        }
    }

    // =========================
    // 덤 — 레버 두 개 문 · 한 번 받는 상자(프롤로그 화물칸)
    // =========================

    private record Pull(UUID who, int tick) {
    }

    /** 판 번호:쌍:레버 → 마지막으로 당긴 사람 · 때. */
    private final Map<String, Pull> pulls = new HashMap<>();

    private record Spring(ResourceKey<Level> world, BlockPos pos) {
    }

    /** 혼자 당겨 놓은 물속 레버 → 되돌아갈 때(틱). 짝이 안 맞으면 window 뒤에 제자리로 — "같이 당겨야 한다"가 보이게. */
    private final Map<Spring, Integer> springs = new HashMap<>();

    /**
     * 레버를 당김. 맞는 레버면 true. 진짜 레버 블록은 바닐라가 그대로 젖히고, 물속 레버(레버 모양 블록 표시 + 상호작용 상자 —
     * 진짜 레버는 물에 쓸려 나간다, 10-30)는 여기서 표시를 젖힌다.
     */
    public boolean pullLever(ServerPlayer player, BlockPos pos) {
        StoryMode.Run run = mode.runOf(player);
        StoryChapter chapter = run == null ? null : chapters.get(run.chapter);
        if (chapter == null) {
            return false;
        }
        for (int i = 0; i < chapter.leverPairs().size(); i++) {
            StoryChapter.LeverPair pair = chapter.leverPairs().get(i);
            int lever = pair.levers().indexOf(pos);
            if (lever < 0) {
                continue;
            }
            Level level = player.level();
            if (pair.multi() && !run.multi) {
                // 혼자 판은 레버가 하나(10-31 사용자) — 나머지는 soloLevers 가 치운다. 남은 첫 레버만 당기면 열린다
                if (lever == 0) {
                    if (leverLook(level, pos, true)) {
                        level.playSound(null, pos, SoundEvents.LEVER_CLICK, SoundSource.BLOCKS, 0.3f, 0.6f);
                    }
                    var door = level.getBlockState(pair.door());
                    if (!door.hasProperty(BlockStateProperties.OPEN) || !door.getValue(BlockStateProperties.OPEN)) {
                        openDoor(level, pair.door());
                        player.sendSystemMessage(Component.literal("철컥, 화물칸 문이 열렸다.").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
                    }
                }
                return true;
            }
            var door = level.getBlockState(pair.door());
            boolean open = door.hasProperty(BlockStateProperties.OPEN) && door.getValue(BlockStateProperties.OPEN);
            if (leverLook(level, pos, true)) {
                level.playSound(null, pos, SoundEvents.LEVER_CLICK, SoundSource.BLOCKS, 0.3f, 0.6f);
                if (!open) {
                    springs.put(new Spring(level.dimension(), pos), ticks + pair.window());
                }
            }
            pulls.put(run.id + ":" + i + ":" + lever, new Pull(player.getUUID(), ticks));
            Pull other = pulls.get(run.id + ":" + i + ":" + (1 - lever));
            if (other != null && !other.who().equals(player.getUUID()) && ticks - other.tick() <= pair.window()) {
                openDoor(level, pair.door());
                for (BlockPos each : pair.levers()) {
                    springs.remove(new Spring(level.dimension(), each)); // 열린 뒤엔 둘 다 젖힌 채로
                    leverLook(level, each, true);
                }
                for (ServerPlayer member : mode.party(player)) {
                    member.sendSystemMessage(Component.literal("철컥, 화물칸 문이 열렸다.").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
                }
            }
            return true;
        }
        return false;
    }

    /**
     * 혼자 판에서는 짝 레버를 둘째부터 치운다(10-31 사용자 "싱글은 레버가 하나만") — 레버 모양 표시 · 상호작용 상자를 지운다.
     * 새 판 월드는 엔티티가 늦게 붙어서 판을 열 때가 아니라 2초마다 붙은 걸 본다. 멀티 판이 혼자 판으로 이어진 것(다시 접속)도 같다.
     */
    public void soloLevers() {
        for (StoryMode.Run run : mode.runs()) {
            StoryChapter chapter = chapters.get(run.chapter);
            ServerLevel level = run.level();
            if (run.multi || chapter == null || level == null) {
                continue;
            }
            for (StoryChapter.LeverPair pair : chapter.leverPairs()) {
                for (int i = 1; pair.multi() && i < pair.levers().size(); i++) {
                    BlockPos pos = pair.levers().get(i);
                    if (!level.isLoaded(pos)) {
                        continue;
                    }
                    AABB around = new AABB(pos).inflate(0.5);
                    for (Display.BlockDisplay look : level.getEntitiesOfClass(Display.BlockDisplay.class, around)) {
                        if (look.blockPosition().equals(pos)
                                && ((BlockDisplayAccessor) look).servermod$getBlockState().hasProperty(BlockStateProperties.POWERED)) {
                            look.discard();
                        }
                    }
                    for (Interaction box : level.getEntitiesOfClass(Interaction.class, around)) {
                        if (box.blockPosition().equals(pos)) {
                            box.discard();
                        }
                    }
                }
            }
        }
    }

    /** 짝 없이 젖혀 둔 물속 레버를 제자리로(10틱마다). 판이 닫혀 월드가 없으면 그냥 지운다. */
    private void releaseLevers() {
        springs.entrySet().removeIf(entry -> {
            if (entry.getValue() > ticks) {
                return false;
            }
            ServerLevel level = server.getLevel(entry.getKey().world());
            if (level != null && leverLook(level, entry.getKey().pos(), false)) {
                level.playSound(null, entry.getKey().pos(), SoundEvents.LEVER_CLICK, SoundSource.BLOCKS, 0.3f, 0.5f);
            }
            return true;
        });
    }

    /**
     * 그 칸의 물속 레버(레버 모양 블록 표시)를 젖히거나 되돌림. 표시가 있었으면 true.
     * 표시 엔티티는 크기가 0 이라 칸 상자와 안 겹친다 — 반 칸 넓혀 찾고 선 칸으로 거른다.
     */
    public static boolean leverLook(Level level, BlockPos pos, boolean powered) {
        boolean found = false;
        for (Display.BlockDisplay look : level.getEntitiesOfClass(Display.BlockDisplay.class, new AABB(pos).inflate(0.5))) {
            var state = ((BlockDisplayAccessor) look).servermod$getBlockState();
            if (look.blockPosition().equals(pos) && state.hasProperty(BlockStateProperties.POWERED)) {
                ((BlockDisplayAccessor) look).servermod$setBlockState(state.setValue(BlockStateProperties.POWERED, powered));
                found = true;
            }
        }
        return found;
    }

    /** 덤 상자 — 한 사람에 한 번. 맞는 자리면 true(상자는 안 열린다). */
    public boolean bonus(ServerPlayer player, BlockPos pos) {
        StoryMode.Run run = mode.runOf(player);
        StoryChapter chapter = run == null ? null : chapters.get(run.chapter);
        if (chapter == null) {
            return false;
        }
        for (StoryChapter.Bonus bonus : chapter.bonuses()) {
            if (!bonus.pos().equals(pos)) {
                continue;
            }
            String flag = "bonus:" + chapter.number() + ":" + bonus.id();
            if (hasFlag(player.getUUID(), flag)) {
                player.sendOverlayMessage(Component.literal("이미 챙겼다.").withStyle(ChatFormatting.GRAY));
            } else {
                setFlag(player.getUUID(), flag);
                if (bonus.text() != null) {
                    player.sendSystemMessage(Component.literal(bonus.text()).withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
                }
                give(player, bonus.reward());
            }
            return true;
        }
        return false;
    }

    // =========================
    // 주민 · 소품
    // =========================

    public void register() {

        // 2장 나쁜 결말 — 용암에 떨어져도 피해 없음(소리 · 흔들림만, burnTick)
        ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) ->
                !(entity instanceof ServerPlayer player && unhurt(player)));
        ServerLivingEntityEvents.ALLOW_DEATH.register((entity, source, amount) ->
                !(entity instanceof ServerPlayer player && unhurt(player)));

        UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
            // 얼어붙은 선원 같은 갑옷 거치대도 조사 목표가 된다 — 자리는 거치대가 선 블록
            if (!level.isClientSide() && player instanceof ServerPlayer serverPlayer
                    && entity instanceof net.minecraft.world.entity.decoration.ArmorStand stand) {
                return hand == InteractionHand.MAIN_HAND && inspect(serverPlayer, stand.blockPosition()) ? InteractionResult.SUCCESS
                        : StoryMode.active(serverPlayer) ? InteractionResult.FAIL : InteractionResult.PASS;
            }
            // 물속 레버 — 레버 모양 표시 위에 보이지 않는 상호작용 상자. 자리는 상자가 선 블록
            if (!level.isClientSide() && player instanceof ServerPlayer serverPlayer && entity instanceof Interaction box
                    && hand == InteractionHand.MAIN_HAND && pullLever(serverPlayer, box.blockPosition())) {
                return InteractionResult.SUCCESS;
            }
            if (level.isClientSide() || !(player instanceof ServerPlayer serverPlayer) || !isBody(entity)) {
                return InteractionResult.PASS;
            }
            LivingEntity villager = (LivingEntity) entity;
            String id = npcIdOf(villager);
            if (id == null || (entity instanceof Mannequin && findNpc(id) == null)) {
                return InteractionResult.PASS; // 창밖 사람(watcher) 같은 마네킹은 이야기 인물이 아니다
            }
            Integer last = lastTalk.get(serverPlayer.getUUID());
            if (hand == InteractionHand.MAIN_HAND && last != null && ticks - last >= 0 && ticks - last < TALK_GUARD) {
                return InteractionResult.SUCCESS;
            }
            if (hand == InteractionHand.MAIN_HAND) {
                lastTalk.put(serverPlayer.getUUID(), ticks);
                StoryChapter.Npc npc = findNpc(id);
                if (npc != null && npc.lookAtPlayer()) {
                    lookAt(villager, serverPlayer);
                }
                if (npc != null && npc.gate()) {
                    // 스토리 모드인데 이 주민이 목표면 이야기(프롤로그 첫 단계 "어부와 대화하기"), 아니면 돌아가기 창 — 본 월드 단계엔 다른 나가는 길이 없다
                    if (StoryMode.active(serverPlayer)) {
                        if (aimsAt(serverPlayer, id)) {
                            talk(serverPlayer, id);
                        } else {
                            StoryWindow.openExit(serverPlayer);
                        }
                    } else if (chapterFor(serverPlayer) == null) {
                        // 할 장이 없음(다 끝냄 · 다음 장은 아직) — 창 대신 시작하는 주민이 말로(11-02 사용자: 이 말이 썰매꾼에게서 나왔다)
                        talk(serverPlayer, id);
                    } else {
                        StoryWindow.open(serverPlayer, this);
                    }
                } else if (npc != null && npc.exit() && StoryMode.active(serverPlayer) && !aimsAt(serverPlayer, id)) {
                    StoryWindow.openExit(serverPlayer);
                } else {
                    talk(serverPlayer, id);
                }
            }
            return InteractionResult.SUCCESS;
        });

        UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
            if (level.isClientSide() || hand != InteractionHand.MAIN_HAND || !(player instanceof ServerPlayer serverPlayer)) {
                return InteractionResult.PASS;
            }
            BlockPos pos = hit.getBlockPos();
            if (inspect(serverPlayer, pos) || bonus(serverPlayer, pos)) {
                return InteractionResult.SUCCESS;
            }
            if (refusePot(serverPlayer, level, pos, hand)) {
                return InteractionResult.FAIL;
            }
            pullLever(serverPlayer, pos); // 레버는 바닐라도 그대로 젖힌다
            return InteractionResult.PASS;
        });

        ServerLivingEntityEvents.AFTER_DEATH.register(this::onKill);
        PlayerBlockBreakEvents.BEFORE.register((level, player, pos, state, blockEntity) ->
                !(player instanceof ServerPlayer serverPlayer) || !breakRule(serverPlayer, pos, state));
        mode.register();
        items.register();
    }

    /**
     * 스토리 모드에서는 항아리에 아이템을 넣지 못한다(11-01 1일차 버그 — 채집 가위를 든 채 항아리를 우클릭하면 바닐라대로 가위가 항아리
     * 안에 들어갔고, 항아리는 {@link #breakRule} 이 드롭 없이 깨서 가위가 사라졌다). 빈손으로 누르면 흔들리기만 하는 건 그대로.
     * 바닐라 클라이언트는 넣기를 미리 그리지 않아서(손이 줄지 않음) 되돌릴 것은 없다. 막으면 true.
     */
    boolean refusePot(ServerPlayer player, Level level, BlockPos pos, InteractionHand hand) {
        if (!StoryMode.active(player) || player.getItemInHand(hand).isEmpty()
                || !(level.getBlockState(pos).getBlock() instanceof net.minecraft.world.level.block.DecoratedPotBlock)) {
            return false;
        }
        player.sendOverlayMessage(Component.literal("스토리 모드에서는 항아리에 물건을 넣을 수 없습니다").withStyle(ChatFormatting.RED));
        return true;
    }

    /** 스토리 모드에서 장의 breaks 에 있는 블록을 캠 — 바닐라 드롭 대신 정한 아이템. 맞으면 true(바닐라 부수기는 막는다). */
    public boolean breakRule(ServerPlayer player, BlockPos pos, net.minecraft.world.level.block.state.BlockState state) {
        if (!StoryMode.active(player)) {
            return false;
        }
        StoryChapter chapter = chapterFor(player);
        if (chapter == null) {
            return false;
        }
        String id = BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
        boolean empty = false;
        for (StoryChapter.BreakRule rule : chapter.breaks()) {
            if (full(rule.block()).equals(id) && rule.pos() != null && !rule.pos().equals(pos)) {
                empty = true; // 같은 블록이지만 아이템이 든 자리가 아님
                continue;
            }
            if (full(rule.block()).equals(id)) {
                player.level().destroyBlock(pos, false, player);
                Item it = item(rule.item());
                ItemStack stack = StoryItems.isStory(it) ? StoryItems.stack(it, rule.count(), player) : new ItemStack(it, rule.count());
                if (!player.getInventory().add(stack)) {
                    player.drop(stack, false);
                }
                return true;
            }
        }
        if (empty) {
            player.level().destroyBlock(pos, false, player); // 빈 항아리 — 아무것도 안 나온다
            return true;
        }
        return false;
    }

    private static String npcIdOf(Entity villager) {
        for (String tag : villager.entityTags()) {
            if (tag.startsWith(TAG_PREFIX)) {
                return tag.substring(TAG_PREFIX.length());
            }
        }
        return null;
    }

    /** 장 파일의 월드가 가리키는 진짜 월드들 — "expedition" 이면 열린 판 월드 모두. */
    private List<ServerLevel> levelsOf(ResourceKey<Level> world) {
        List<ServerLevel> out = new ArrayList<>();
        for (ServerLevel level : server.getAllLevels()) {
            if (Expedition.matches(world, level.dimension())) {
                out.add(level);
            }
        }
        return out;
    }

    /**
     * 주민을 그 자리에 세우고(없으면) 열린 장의 소품 블록을 맞춘다. 없는 주민은 치운다. 청크가 열린 곳만.
     * 본 월드 주민(원정 기지의 어부 · 썰매꾼 등)은 장이 열리기 전에도 늘 세워 둔다(11-01 사용자 "상점 · 퀘스트 주민처럼" — 말 걸면 열리는
     * 날을 알려 준다). 판 월드 주민은 열린 장만, 그 장의 판에만.
     */
    public void keepNpcsAndProps() {

        // 직접 만든 3D 구조물 — 그 장의 판에만. 채우기(동굴 파기 · 무대)는 판마다 한 번
        for (StoryMode.Run run : mode.runs()) {
            StoryChapter chapter = chapters.get(run.chapter);
            if (chapter != null && run.level() != null) {
                keepFills(run.level(), chapter);
            }
            if (chapter != null && run.level() != null && !chapter.models().isEmpty()) {
                models.keep(run.level(), chapter);
            }
        }

        Map<String, StoryChapter.Npc> wanted = new LinkedHashMap<>();
        Map<String, Integer> chapterOf = new HashMap<>();
        for (StoryChapter chapter : chapters.values()) {
            for (StoryChapter.Npc npc : chapter.npcs().values()) {
                if (npc.world() != Expedition.KEY || isOpen(chapter)) {
                    wanted.put(npc.id(), npc);
                    chapterOf.put(npc.id(), chapter.number());
                }
            }
            if (!isOpen(chapter)) {
                continue;
            }
            for (StoryChapter.Prop prop : chapter.props()) {
                if (prop.world() == Expedition.KEY) {
                    continue; // 판 월드 소품은 아래에서 판마다
                }
                BlockState state = propState(prop.block());
                for (ServerLevel level : levelsOf(prop.world())) {
                    if (level.isLoaded(prop.pos()) && !level.getBlockState(prop.pos()).is(state.getBlock())) {
                        level.setBlockAndUpdate(prop.pos(), state);
                    }
                }
            }
        }
        for (StoryMode.Run run : mode.runs()) {
            ServerLevel level = run.level();
            if (level == null) {
                continue;
            }
            for (Map.Entry<BlockPos, BlockState> prop : runProps(run.chapter).entrySet()) {
                if (level.isLoaded(prop.getKey()) && !level.getBlockState(prop.getKey()).is(prop.getValue().getBlock())) {
                    level.setBlockAndUpdate(prop.getKey(), prop.getValue());
                }
            }
        }

        // 단계가 바뀌어 물러나는 사람 모양 인물의 마지막 자리(월드 · 스킨마다) — 걸어서 오는 다음 주민이 그 자리에서 이어 걷는다
        Map<String, LivingEntity> leaving = new HashMap<>();
        for (ServerLevel level : server.getAllLevels()) {
            for (LivingEntity villager : bodies(level, v -> npcIdOf(v) != null && !WATCHER_ID.equals(npcIdOf(v)))) {
                StoryChapter.Npc npc = wanted.get(npcIdOf(villager));
                if (npc == null || !rightBody(npc, villager) || !Expedition.matches(npc.world(), level.dimension())
                        || (npc.world() == Expedition.KEY && (runChapter(level) != chapterOf.get(npc.id()) || !onStage(level, npc)))) {
                    StoryChapter.Npc was = findNpc(npcIdOf(villager));
                    if (was != null && was.skin() != null) {
                        leaving.put(level.dimension().identifier() + "|" + was.skin(), villager);
                    }
                    villager.discard();
                }
            }
        }

        for (StoryChapter.Npc npc : wanted.values()) {
            for (ServerLevel level : levelsOf(npc.world())) {
                if (npc.world() == Expedition.KEY && (runChapter(level) != chapterOf.get(npc.id()) || !onStage(level, npc))) {
                    continue;
                }
                List<LivingEntity> found = bodies(level, v -> v.entityTags().contains(TAG_PREFIX + npc.id()) && rightBody(npc, v));
                if (found.isEmpty() && npc.walk() != null) {
                    walkIn(level, npc, leaving.get(level.dimension().identifier() + "|" + npc.skin()));
                    continue;
                }
                if (!level.isLoaded(npc.blockPos())) {
                    continue;
                }
                for (int i = 1; i < found.size(); i++) {
                    found.get(i).discard();
                }
                if (found.isEmpty()) {
                    spawn(level, npc);
                    continue;
                }
                LivingEntity standing = found.getFirst();
                if (walks.walking(standing)) {
                    continue; // 걷는 중 — 자리는 StoryWalk 가 옮긴다
                }
                boolean looking = facing.containsKey(standing.getUUID());
                if (standing.distanceToSqr(npc.x(), npc.y(), npc.z()) > 1
                        || (!looking && (standing.getYHeadRot() != npc.yaw() || standing.getXRot() != npc.pitch()))) {
                    standing.snapTo(npc.x(), npc.y(), npc.z(), npc.yaw(), npc.pitch());
                    standing.setYBodyRot(npc.yaw());
                    standing.setYHeadRot(npc.yaw());
                }
            }
        }
    }

    /** "campfire[lit=false]" 같은 소품 글 → 블록 상태. 못 읽으면 기본 상태. */
    public static BlockState propState(String text) {
        return propStates.computeIfAbsent(text, key -> {
            try {
                return BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK, full(key), false).blockState();
            } catch (CommandSyntaxException e) {
                ServerMod.LOGGER.error("장 소품 블록을 읽지 못했습니다: {}", key);
                return BuiltInRegistries.BLOCK.getValue(Identifier.parse(full(key.split("\\[")[0]))).defaultBlockState();
            }
        });
    }

    /** 이 판에서 지금 이 주민이 나올 단계인지(from_step · to_step, 끝낸 사람은 마지막 단계로 친다). */
    private boolean onStage(ServerLevel level, StoryChapter.Npc npc) {
        if (npc.fromStep() < 0 && npc.toStep() < 0) {
            return true;
        }
        StoryMode.Run run = mode.run(Expedition.runOf(level.dimension()));
        StoryChapter chapter = run == null ? null : chapters.get(run.chapter);
        if (chapter == null) {
            return false;
        }
        for (UUID id : run.members()) {
            Progress p = progressOf(id, chapter.number());
            int step = p.done ? chapter.steps().size() - 1 : p.step;
            if (step >= npc.fromStep() && (npc.toStep() < 0 || step <= npc.toStep())) {
                return true;
            }
        }
        return false;
    }

    /**
     * 이 장 판에 놓을 소품(12-03) — 열린 장 가운데 이 장까지의 판 월드 소품. 같은 땅을 이어 쓰니 앞 장이 꾸민 자리는 그대로 두고,
     * 같은 자리는 뒤 장이 이긴다(2장 쇠사슬 자리에 3장 봉화). 뒤 장의 소품은 앞 장 판에 놓지 않는다(3장 초 · 봉화가 2장 3번 캠프에
     * 생기지 않게). 전에는 열린 장의 소품을 모든 판에 놓아, 같은 자리를 두 장이 매 틱 번갈아 바꿨다.
     */
    public Map<BlockPos, BlockState> runProps(int chapterNumber) {
        Map<BlockPos, BlockState> out = new LinkedHashMap<>();
        StoryChapter target = chapters.get(chapterNumber);
        String land = target == null ? null : target.land().template();
        for (int n = 0; n <= chapterNumber; n++) {
            StoryChapter chapter = chapters.get(n);
            if (chapter == null || !isOpen(chapter) || (land != null && !land.equals(chapter.land().template()))) {
                continue;
            }
            for (StoryChapter.Prop prop : chapter.props()) {
                if (prop.world() == Expedition.KEY) {
                    out.put(prop.pos(), propState(prop.block()));
                }
            }
        }
        return out;
    }

    /**
     * 미리보기용(12-03, 클라우드엔 설산 땅이 없어서) — 이 월드에 장의 채우기 · 소품 · 3D 구조물을 그대로 짓는다(판 월드가 아니어도).
     * 4장 땅속 무대처럼 땅 모양과 상관없는 무대를 사진으로 본다. 채운 칸 수.
     */
    public static int buildStageForPreview(ServerLevel level, StoryChapter chapter) {
        int count = 0;
        for (StoryChapter.Fill fill : chapter.fills()) {
            BlockState state = propState(fill.block());
            for (BlockPos pos : fill.cells()) {
                level.setBlock(pos, state, net.minecraft.world.level.block.Block.UPDATE_CLIENTS);
                count++;
            }
        }
        for (StoryChapter.Prop prop : chapter.props()) {
            level.setBlockAndUpdate(prop.pos(), propState(prop.block()));
        }
        new StoryModels().keep(level, chapter, true);
        return count;
    }

    /** 판 월드의 장 번호 — 판이 아니면 -1. */
    private int runChapter(ServerLevel level) {
        StoryMode.Run run = mode.run(Expedition.runOf(level.dimension()));
        return run == null ? -1 : run.chapter;
    }

    /** 이야기 인물의 몸 — 주민, 또는 장 파일에 skin 이 있으면 사람 모양({@link StoryFigure}). */
    private static boolean isBody(Entity entity) {
        return entity instanceof Villager || entity instanceof Mannequin;
    }

    /** 장 파일대로의 몸인지 — skin 이 생기거나 빠지면 옛 몸은 치우고 새로 세운다(한겨울: 주민 → 사람 모양, 1.6.0). */
    private static boolean rightBody(StoryChapter.Npc npc, Entity body) {
        return npc.skin() == null ? body instanceof Villager : body instanceof Mannequin;
    }

    /** 이 월드의 이야기 인물 후보(주민 · 마네킹) 중 조건에 맞는 것. */
    private static List<LivingEntity> bodies(ServerLevel level, java.util.function.Predicate<LivingEntity> test) {
        List<LivingEntity> out = new ArrayList<>(level.getEntities(EntityTypeTest.forClass(Villager.class), test::test));
        out.addAll(level.getEntities(EntityTypeTest.forClass(Mannequin.class), test::test));
        return out;
    }

    /**
     * 걸어서 오는 주민을 세우고 걷기 시작. 물러나는 같은 사람(previous, 앞 단계의 한겨울)에 따라:
     * <ul>
     *   <li>앞 단계 길을 아직 걷는 중이었으면 그 남은 길을 앞에 붙여 이음점(앞 단계 자리)까지 마저 걸어가 멈춘다
     *       (11-27 사용자 "빨간 깃발에서도 한겨울이 멈추지 않고, 먼저 출발해버리는 현상")</li>
     *   <li>이음점에 서 있었으면 그 자리에서</li>
     *   <li>멀리 딴 자리(나쁜 결말 용암 방 → 갈림길로 되돌아옴)에 있었으면 걷지 않고 제자리에 선다 — 예전엔 그 자리에서 곧게 이어 걸어
     *       바위 속을 지나왔다(11-27 사용자 "배드 엔딩 이후, 한겨울의 위치가 이상한 버그")</li>
     *   <li>없으면(다시 들어옴) 길 첫 점에서</li>
     * </ul>
     * 출발은 이음점에서 대사를 다 읽고 누가 가까이 온 뒤({@link StoryWalk}). 그 자리 청크가 안 열려 있으면 다음에.
     */
    private void walkIn(ServerLevel level, StoryChapter.Npc npc, LivingEntity previous) {
        List<Vec3> path = new ArrayList<>(npc.walk().path());
        Vec3 start = path.getFirst();
        int hold = 0;
        if (previous != null) {
            List<Vec3> rest = walks.rest(previous);
            Vec3 was = previous.position();
            if (rest != null && rest.getLast().distanceTo(start) < 2.5) {
                rest.removeLast();
                path.addAll(0, rest);
                hold = rest.size();
            } else if (was.distanceTo(start) < 3) {
                if (was.distanceToSqr(start) > 0.25) {
                    path.addFirst(was);
                    hold = 1;
                }
            } else {
                if (level.isLoaded(npc.blockPos())) {
                    spawn(level, npc);
                }
                return;
            }
            start = path.getFirst();
        }
        if (!level.isLoaded(BlockPos.containing(start))) {
            return;
        }
        Vec3 second = path.size() > 1 ? path.get(1) : start;
        float yaw = previous != null ? previous.getYRot()
                : (float) Math.toDegrees(Math.atan2(second.z - start.z, second.x - start.x)) - 90F;
        LivingEntity body = spawn(level, npc, start.x, start.y, start.z, yaw);
        if (body != null) {
            walks.start(body, npc, path, hold);
        }
    }

    /** 매 틱 — 걷는 주민을 옮긴다. 다 온 주민은 제자리 방향으로. */
    private void walkNpcs() {
        if (walks.count() == 0) {
            return;
        }
        walks.tick(level -> {
            StoryMode.Run run = mode.run(Expedition.runOf(level.dimension()));
            List<ServerPlayer> out = new ArrayList<>();
            if (run != null) {
                for (UUID id : run.members()) {
                    ServerPlayer each = server.getPlayerList().getPlayer(id);
                    if (each != null && each.level() == level && !each.isSpectator()) {
                        out.add(each);
                    }
                }
            }
            return out;
        }, StoryDialog::waiting);
    }

    /** 걷는 중인 주민인지(시험이 본다). */
    public boolean walking(LivingEntity body) {
        return walks.walking(body);
    }

    /** 시험용 — 걷기 한 틱. */
    public void walkTickForTest() {
        walkNpcs();
    }

    private static LivingEntity spawn(ServerLevel level, StoryChapter.Npc npc) {
        return spawn(level, npc, npc.x(), npc.y(), npc.z(), npc.yaw());
    }

    private static LivingEntity spawn(ServerLevel level, StoryChapter.Npc npc, double x, double y, double z, float yaw) {
        if (npc.skin() != null) {
            return spawnFigure(level, npc, x, y, z, yaw);
        }
        Villager villager = EntityTypes.VILLAGER.create(level, EntitySpawnReason.COMMAND);
        if (villager == null) {
            return null;
        }
        villager.snapTo(x, y, z, yaw, npc.pitch());
        villager.setYHeadRot(npc.yaw());
        villager.setYBodyRot(npc.yaw());
        ResourceKey<VillagerProfession> profession = ResourceKey.create(Registries.VILLAGER_PROFESSION, Identifier.parse(full(npc.profession())));
        villager.setVillagerData(villager.getVillagerData().withProfession(level.registryAccess(), profession));
        villager.setVillagerDataFinalized(true);
        villager.setNoAi(true);
        villager.setInvulnerable(true);
        villager.setSilent(true);
        villager.setPersistenceRequired();
        villager.setCustomName(Component.literal(npc.name()).withStyle(ChatFormatting.GOLD));
        villager.setCustomNameVisible(true);
        villager.addTag(TAG_PREFIX + npc.id());
        level.addFreshEntity(villager);
        return villager;
    }

    private static LivingEntity spawnFigure(ServerLevel level, StoryChapter.Npc npc, double x, double y, double z, float yaw) {
        // "hood" = 검은 두건(프롤로그 창밖 사람과 같은 검은 두건 스킨, 2장 나쁜 결말)
        Mannequin figure = HOOD_SKIN.equals(npc.skin())
                ? makeWatcher(level, new StoryChapter.Watcher(npc.world(), x, y, z, yaw, npc.pitch(), 0))
                : StoryFigure.make(level, npc.skin(), EntitySpawnReason.COMMAND);
        if (figure == null) {
            return null;
        }
        if (HOOD_SKIN.equals(npc.skin())) {
            figure.removeTag(TAG_PREFIX + "watcher");
            figure.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
        }
        figure.snapTo(x, y, z, yaw, npc.pitch());
        figure.setYHeadRot(yaw);
        figure.setYBodyRot(yaw);
        figure.setInvulnerable(true);
        figure.setSilent(true);
        if (!npc.name().isEmpty()) {
            figure.setCustomName(Component.literal(npc.name()).withStyle(ChatFormatting.GOLD));
            figure.setCustomNameVisible(true);
        }
        figure.addTag(TAG_PREFIX + npc.id());
        level.addFreshEntity(figure);
        return figure;
    }

    /** 조건이 붙은 줄(when)을 지금 맞는 것만 남긴다("watcher" 는 조건이 아니라 표시라 늘 남는다). */
    private List<StoryChapter.Line> said(ServerPlayer player, StoryChapter chapter, List<StoryChapter.Line> lines) {
        List<StoryChapter.Line> out = new ArrayList<>(lines.size());
        for (StoryChapter.Line line : lines) {
            if (line.when() == null || "watcher".equals(line.when())
                    || ("door_open".equals(line.when()) && doorOpenNear(player, chapter, line.speaker()))) {
                out.add(line);
            }
        }
        return out;
    }

    /**
     * 대사에 "watcher" 표시 줄이 있으면 그 앞까지 보여 주고, 다 읽으면 창밖 사람(장의 watcher)을 세운 뒤 그 줄부터 보여 준다
     * (11-01 사용자 — 초안 「창문 너머」: 박사와 이야기하는 사이 창밖에 검은 두건이 몇 초 서 있다 사라짐). 표시 줄이 없으면 false.
     */
    private boolean showWatched(ServerPlayer player, StoryChapter chapter, List<StoryChapter.Line> lines) {
        int at = -1;
        for (int i = 0; i < lines.size() && at < 0; i++) {
            if ("watcher".equals(lines.get(i).when())) {
                at = i;
            }
        }
        if (at < 0 || chapter.watcher() == null) {
            return false;
        }
        List<StoryChapter.Line> before = List.copyOf(lines.subList(0, at));
        List<StoryChapter.Line> after = List.copyOf(lines.subList(at, lines.size()));
        Runnable rest = () -> {
            if (player.hasDisconnected()) {
                return;
            }
            Watching figure = watcher(player, chapter);
            Runnable then = () -> {
                if (figure != null) {
                    figure.armed = true;
                    figure.doorWasOpen = doorOpen(figure.level, figure.near);
                }
                if (!player.hasDisconnected()) {
                    StoryDialog.show(player, after, looks(after));
                }
            };
            if (figure == null || !StoryDialog.cutsceneThen(player, figure.figure.getId(), chapter.watcher().seconds(), then)) {
                then.run();
            }
        };
        if (before.isEmpty() || !StoryDialog.showThen(player, before, looks(before), rest)) {
            rest.run();
        }
        return true;
    }

    /**
     * 창밖 사람 — 검은 가죽 차림에 망원경을 든 마네킹(이름 · 설명 없음, 안 밀리고 안 다침). 판에 이미 서 있으면(멀티) 그 사람.
     * 못 세우면 null.
     */
    private Watching watcher(ServerPlayer player, StoryChapter chapter) {
        StoryChapter.Watcher at = chapter.watcher();
        ServerLevel level = levelFor(player, at.world());
        if (level == null) {
            return null;
        }
        for (Watching each : watching) {
            if (each.level == level) {
                return each;
            }
        }
        Mannequin figure = makeWatcher(level, at);
        if (figure == null) {
            return null;
        }
        level.addFreshEntity(figure);
        StoryChapter.Npc scientist = speakerNpc(chapter, player);
        Watching made = new Watching(level, figure, scientist == null ? player.blockPosition() : scientist.blockPos(),
                ticks + WATCHER_MAX, ticks + 20);
        watching.add(made);
        return made;
    }

    /** 창밖 사람 하나를 만든다(세우지는 않음) — 미리보기도 쓴다. */
    public static Mannequin makeWatcher(ServerLevel level, StoryChapter.Watcher at) {
        Mannequin figure = EntityTypes.MANNEQUIN.create(level, EntitySpawnReason.COMMAND);
        if (figure == null) {
            return null;
        }
        figure.snapTo(at.x(), at.y(), at.z(), at.yaw(), at.pitch());
        figure.setYHeadRot(at.yaw());
        figure.setYBodyRot(at.yaw());
        // 검은 두건 스킨(tools/story/skin_hood.py) — 11-26 사용자 "얼굴이 제대로 가려지지 않았고": 전엔 기본 몸에 검은 가죽 모자라 얼굴이 보였다
        ((kr.servermod.mixin.MannequinAccessor) figure).servermod$setProfile(StoryFigure.profile(HOOD_TEXTURE));
        figure.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.SPYGLASS));
        ((kr.servermod.mixin.MannequinAccessor) figure).servermod$setHideDescription(true);
        ((kr.servermod.mixin.MannequinAccessor) figure).servermod$setImmovable(true);
        figure.setInvulnerable(true);
        figure.setSilent(true);
        figure.addTag(TAG_PREFIX + "watcher");
        return figure;
    }

    /** 말하는 쪽 주민 — 지금 단계 대사의 첫 이름 있는 줄의 주민(박사), 없으면 null. */
    private static StoryChapter.Npc speakerNpc(StoryChapter chapter, ServerPlayer player) {
        for (StoryChapter.Npc npc : chapter.npcs().values()) {
            if (npc.world() == Expedition.KEY && npc.role() == null) {
                return npc;
            }
        }
        return null;
    }



    /**
     * 창밖 사람을 치울 때 — 장면이 끝난 뒤 문을 열었거나(이미 열려 있던 문은 닫혔다 다시 열면) 판 사람이 밖에 나왔을 때(11-01 사용자
     * "문을 열면 창밖 인물이 사라지게"), 또는 너무 오래됨.
     */
    private void checkWatchers() {
        watching.removeIf(each -> {
            if (!each.raised && ticks >= each.raiseAt) {
                // 망원경을 눈에 댄다 — 바닐라처럼 팔을 들어 올린 모습(1분 동안)
                each.figure.startUsingItem(net.minecraft.world.InteractionHand.MAIN_HAND);
                each.raised = true;
            }
            boolean gone = ticks >= each.until;
            if (!gone && each.armed) {
                boolean open = doorOpen(each.level, each.near);
                gone = (open && !each.doorWasOpen) || each.level.players().stream().anyMatch(StoryManager::outside);
                if (!open) {
                    each.doorWasOpen = false;
                }
            }
            if (gone) {
                each.figure.discard();
            }
            return gone;
        });
    }

    /** 밖인가 — 머리 위로 하늘이 보인다(집 지붕 아래가 아니다). */
    static boolean outside(net.minecraft.world.entity.player.Player player) {
        return player.level().canSeeSky(BlockPos.containing(player.getEyePosition()));
    }

    /**
     * "밖에서 그쪽 바라보기"(look 목표, 11-01 사용자 — 문을 열고 나와 창밖 사람이 있던 쪽을 보면) — 밖이고, 그 자리에서 {@link #LOOK_RANGE}
     * 칸 안이고, 보는 방향이 그쪽에서 {@link #LOOK_ANGLE}도 안.
     */
    public static boolean looksAt(net.minecraft.world.entity.player.Player player, BlockPos target) {
        if (!outside(player)) {
            return false;
        }
        Vec3 eye = player.getEyePosition();
        Vec3 to = Vec3.atCenterOf(target).subtract(eye);
        double flat = Math.sqrt(to.x * to.x + to.z * to.z);
        if (flat > LOOK_RANGE || flat < 1) {
            return flat < 1;
        }
        // 보는 방향은 몸 회전으로(머리 회전은 서버에서 늦게 따라온다)
        Vec3 view = Vec3.directionFromRotation(player.getXRot(), player.getYRot());
        double cos = (view.x * to.x + view.z * to.z) / (Math.sqrt(view.x * view.x + view.z * view.z) * flat);
        return cos >= Math.cos(Math.toRadians(LOOK_ANGLE));
    }

    /** 시험용 — 지금 서 있는 창밖 사람(문 · 밖 확인을 한 번 돌린 뒤). */
    public List<Mannequin> watchersForTest() {
        checkWatchers();
        return watching.stream().map(each -> each.figure).toList();
    }

    /** 말하는 주민(이름으로 찾음, 없으면 플레이어) 둘레 8칸 · 위아래 3칸에 열린 문이 있나. */
    private boolean doorOpenNear(ServerPlayer player, StoryChapter chapter, String speaker) {
        BlockPos center = player.blockPosition();
        ServerLevel level = (ServerLevel) player.level();
        for (StoryChapter.Npc npc : chapter.npcs().values()) {
            if (npc.name().equals(speaker)) {
                ServerLevel at = levelFor(player, npc.world());
                if (at == level) {
                    center = npc.blockPos();
                }
            }
        }
        return doorOpen(level, center);
    }

    /** center 둘레 8칸 · 위아래 3칸에 열린 문이 있나. */
    private static boolean doorOpen(ServerLevel level, BlockPos center) {
        for (BlockPos pos : BlockPos.betweenClosed(center.offset(-8, -3, -8), center.offset(8, 3, 8))) {
            var state = level.getBlockState(pos);
            if (state.getBlock() instanceof net.minecraft.world.level.block.DoorBlock
                    && state.getValue(net.minecraft.world.level.block.DoorBlock.OPEN)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 주민이 이 사람을 보게(말 걸 때 — look_at_player). 한 번에 휙 돌지 않고 매 틱 조금씩 돌아본다(11-12 사용자 "자연스럽게 유저 쪽을
     * 바라보면서 대화"). 대사를 읽는 동안은 계속 그 사람을 따라 보고, 다 읽고 {@link #FACE_TICKS} 뒤에 제자리 방향으로 천천히 돌아간다.
     */
    private record Face(LivingEntity villager, UUID player, int[] until) {
    }

    private final Map<UUID, Face> facing = new HashMap<>();
    private static final int FACE_TICKS = 60;
    /** 한 틱에 도는 각도(도) — 고개 좌우 · 위아래. 반 바퀴에 0.6초쯤. */
    private static final float TURN_YAW = 15F;
    private static final float TURN_PITCH = 6F;

    private void lookAt(LivingEntity villager, ServerPlayer player) {
        if (walks.walking(villager)) {
            return; // 걷는 중에는 가는 쪽을 본다
        }
        facing.put(villager.getUUID(), new Face(villager, player.getUUID(), new int[]{ticks + FACE_TICKS}));
    }

    /** 지금 이 주민이 누군가를 돌아보는 중인지(시험이 본다). */
    public boolean facingSomeone(LivingEntity villager) {
        return facing.containsKey(villager.getUUID());
    }

    /** 매 틱 — 돌아보는 주민의 고개를 목표 방향으로 조금씩. 시험이 바로 부른다. */
    public void turnNpcs() {
        for (java.util.Iterator<Face> it = facing.values().iterator(); it.hasNext(); ) {
            Face face = it.next();
            LivingEntity villager = face.villager();
            if (villager.isRemoved() || walks.walking(villager)) {
                it.remove();
                continue;
            }
            ServerPlayer player = server.getPlayerList().getPlayer(face.player());
            boolean near = player != null && player.level() == villager.level() && player.distanceToSqr(villager) < 10 * 10;
            if (near && StoryDialog.waiting(player)) {
                face.until()[0] = ticks + FACE_TICKS;
            }
            float yaw;
            float pitch;
            boolean back = !near || ticks >= face.until()[0];
            if (back) {
                StoryChapter.Npc npc = findNpc(npcIdOf(villager));
                if (npc == null) {
                    it.remove();
                    continue;
                }
                yaw = npc.yaw();
                pitch = npc.pitch();
            } else {
                double dx = player.getX() - villager.getX();
                double dz = player.getZ() - villager.getZ();
                double dy = player.getEyeY() - villager.getEyeY();
                yaw = (float) Math.toDegrees(Math.atan2(dz, dx)) - 90F;
                pitch = (float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)));
            }
            float turn = net.minecraft.util.Mth.wrapDegrees(yaw - villager.getYHeadRot());
            float nod = pitch - villager.getXRot();
            boolean there = Math.abs(turn) <= TURN_YAW && Math.abs(nod) <= TURN_PITCH;
            float nextYaw = there ? yaw : villager.getYHeadRot() + Math.copySign(TURN_YAW, turn);
            float nextPitch = there ? pitch : villager.getXRot() + Math.max(-TURN_PITCH, Math.min(TURN_PITCH, nod));
            if (!there && Math.abs(turn) <= TURN_YAW) {
                nextYaw = yaw;
            }
            villager.setYRot(nextYaw);
            villager.setYBodyRot(nextYaw);
            villager.setYHeadRot(nextYaw);
            villager.setXRot(nextPitch);
            if (back && there) {
                it.remove();
            }
        }
    }

    /** 줄마다 말하는 주민의 직업 id — 이름이 같은 장 주민을 찾는다(대사 상자 얼굴). 해설 · 모르는 이름은 "". */
    private List<String> looks(List<StoryChapter.Line> lines) {
        List<String> out = new ArrayList<>(lines.size());
        for (StoryChapter.Line line : lines) {
            String look = "";
            for (StoryChapter chapter : chapters.values()) {
                for (StoryChapter.Npc npc : chapter.npcs().values()) {
                    if (npc.name().equals(line.speaker())) {
                        String skin = HOOD_SKIN.equals(npc.skin()) ? HOOD_TEXTURE : npc.skin();
                        look = skin != null ? SKIN_LOOK + skin : full(npc.profession());
                    }
                }
            }
            out.add(look);
        }
        return out;
    }

    private StoryChapter.Npc findNpc(String id) {
        StoryChapter.Npc found = null;
        for (StoryChapter chapter : chapters.values()) {
            if (chapter.npcs().containsKey(id)) {
                found = chapter.npcs().get(id);
            }
        }
        return found;
    }

    /** 다음에 열릴 장(앞 장을 다 끝냈는데 아직 안 열린 것). 없으면 null. */
    public StoryChapter nextLockedFor(UUID uuid) {
        return nextLocked(uuid);
    }

    /** 나감 — 방에서 빼고 창을 잊는다(스토리 모드는 {@link StoryMode} 가 따로). */
    public void leave(ServerPlayer player) {
        lastTalk.remove(player.getUUID());
        asking.remove(player.getUUID());
        retrying.remove(player.getUUID());
        waiting.remove(player.getUUID());
        ending.remove(player.getUUID());
        StoryTimer.forget(player.getUUID());
        StoryDialog.forget(player);
        rooms.leave(player.getUUID());
        StoryWindow.forget(player);
        forget(player.getUUID());
        StoryWindow.refreshAll();
    }

    private StoryChapter nextLocked(UUID uuid) {
        for (StoryChapter chapter : chapters.values()) {
            if (!progressOf(uuid, chapter.number()).done) {
                return isOpen(chapter) ? null : chapter;
            }
        }
        return null;
    }

    // =========================
    // 보상 · 아이템
    // =========================

    private void give(ServerPlayer player, StoryChapter.Reward reward) {

        if (reward == null || reward.isEmpty()) {
            return;
        }
        if (reward.leaves() > 0) {
            coins.addCoins(player.getUUID(), reward.leaves());
            player.sendSystemMessage(Component.literal("+ " + String.format("%,d", reward.leaves()) + " 잎").withStyle(ChatFormatting.GREEN));
        }
        for (StoryChapter.ItemReward each : reward.items()) {
            Item it = item(each.item());
            ItemStack stack = StoryItems.isStory(it) ? StoryItems.stack(it, each.count(), player) : new ItemStack(it, each.count());
            player.sendSystemMessage(Component.literal("+ ").append(stack.getHoverName()).append(" ×" + each.count()).withStyle(ChatFormatting.GREEN));
            if (!player.getInventory().add(stack)) {
                player.drop(stack, true); // 던진 사람을 남긴다 — 보상이 원정 땅에서 생긴 물건으로 걷히지 않게
            }
        }
        if (reward.title() != null && styles.grant(player.getUUID(), reward.title())) {
            player.sendSystemMessage(Component.literal("+ 칭호 " + reward.title()).withStyle(ChatFormatting.GREEN));
        }
    }

    static Item item(String id) {
        return BuiltInRegistries.ITEM.getValue(Identifier.parse(full(id)));
    }

    private static int count(ServerPlayer player, Item item) {
        int total = 0;
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack stack = player.getInventory().getItem(i);
            if (stack.is(item)) {
                total += stack.getCount();
            }
        }
        return total;
    }

    private static void take(ServerPlayer player, Item item, int amount) {
        for (int i = 0; i < player.getInventory().getContainerSize() && amount > 0; i++) {
            ItemStack stack = player.getInventory().getItem(i);
            if (stack.is(item)) {
                int used = Math.min(amount, stack.getCount());
                stack.shrink(used);
                amount -= used;
            }
        }
    }

    private static String full(String id) {
        return id.contains(":") ? id : "minecraft:" + id;
    }

    // =========================
    // 말
    // =========================

    /** 짧은 대답 — 상자로 띄우지 않고 채팅에(대사 묶음은 {@link StoryDialog}). */
    private static void say(ServerPlayer player, String speaker, String text) {
        player.sendSystemMessage(StoryDialog.chat(new StoryChapter.Line(speaker, text)));
    }

    // =========================
    // 명령
    // =========================

    public void registerCommand(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("원정")
                .executes(ctx -> {
                    ServerPlayer player = ctx.getSource().getPlayerOrException();
                    StoryChapter chapter = chapterFor(player);
                    if (chapter == null) {
                        StoryChapter next = nextLocked(player.getUUID());
                        player.sendSystemMessage(Component.literal(next == null ? "지금 할 수 있는 원정 이야기가 없습니다."
                                : "다음 이야기(" + next.label() + ")는 " + next.opens() + " 에 열립니다.").withStyle(ChatFormatting.GRAY));
                        return 1;
                    }
                    Progress p = progressOf(player.getUUID(), chapter.number());
                    player.sendSystemMessage(Component.literal(chapter.label() + " · " + chapter.title()
                            + (p.step < 0 ? " · 아직 시작 안 함" : " · " + (p.step + 1) + "/" + chapter.steps().size() + "단계"))
                            .withStyle(ChatFormatting.AQUA));
                    if (p.step < 0) {
                        player.sendSystemMessage(Component.literal("▶ 마을의 " + gateName(chapter) + "에게 가서 시작하세요.")
                                .withStyle(ChatFormatting.AQUA));
                    } else {
                        player.sendSystemMessage(goalLine(chapter, p));
                    }
                    return 1;
                })
                .then(PlaceCommands.admin("다시읽기").executes(ctx -> {
                    int n = reload();
                    ctx.getSource().sendSystemMessage(Component.literal("[원정] " + n + "장 읽음"));
                    return 1;
                }))
                .then(PlaceCommands.admin("장면").then(Commands.argument("장", IntegerArgumentType.integer(0, CHAPTERS))
                        .then(Commands.argument("단계", IntegerArgumentType.integer(0, 99)).executes(ctx -> {
                            // 그 단계의 대사 + 장면만 다시 본다(진행은 안 바뀜) — 단계 번호는 0부터, 단계 수와 같으면 장 끝.
                            // 카메라 자리가 판 월드 좌표라 그 판 안에서 쳐야 한다
                            ServerPlayer player = ctx.getSource().getPlayerOrException();
                            int count = previewScene(player, IntegerArgumentType.getInteger(ctx, "장"), IntegerArgumentType.getInteger(ctx, "단계"), true);
                            if (count < 0) {
                                ctx.getSource().sendSystemMessage(Component.literal("[원정] 그런 장 · 단계가 없습니다"));
                                return 0;
                            }
                            ctx.getSource().sendSystemMessage(Component.literal("[원정] 장면 " + count + "개"));
                            return 1;
                        }))))
                .then(PlaceCommands.admin("열기").then(Commands.argument("장", IntegerArgumentType.integer(0, CHAPTERS))
                        .executes(ctx -> {
                            forceOpen(IntegerArgumentType.getInteger(ctx, "장"));
                            ctx.getSource().sendSystemMessage(Component.literal("[원정] " + IntegerArgumentType.getInteger(ctx, "장")
                                    + "장(0 = 프롤로그)을 날짜와 상관없이 열었습니다(서버를 끄면 풀림)"));
                            return 1;
                        })))
                .then(PlaceCommands.admin("초기화").then(Commands.argument("이름", StringArgumentType.word())
                        .executes(ctx -> {
                            ServerPlayer target = ctx.getSource().getServer().getPlayerList().getPlayerByName(StringArgumentType.getString(ctx, "이름"));
                            if (target == null) {
                                ctx.getSource().sendSystemMessage(Component.literal("[원정] 접속해 있지 않습니다"));
                                return 0;
                            }
                            reset(target.getUUID());
                            ctx.getSource().sendSystemMessage(Component.literal("[원정] " + target.getName().getString() + " 님 진행을 처음으로"));
                            return 1;
                        })))
                // 원본 땅 손보기(10-29) — 고친 건 다음 판부터. 사람이 원정 중이 아닐 때 할 것
                .then(PlaceCommands.admin("땅").then(Commands.argument("이름", StringArgumentType.word())
                        // 좌표 없이 = 띄우기만(콘솔에서 execute in log_servermod:<이름> 으로 고칠 때)
                        .executes(ctx -> {
                            String name = StringArgumentType.getString(ctx, "이름");
                            boolean opened = Expedition.edit(ctx.getSource().getServer(), name) != null;
                            ctx.getSource().sendSystemMessage(Component.literal(opened ? "[원정] 원본 땅 " + name + " 을 띄웠습니다 — log_servermod:" + name
                                    : "[원정] 원본 땅 " + name + " 이 없습니다"));
                            return opened ? 1 : 0;
                        })
                        .then(Commands.argument("x", IntegerArgumentType.integer()).then(Commands.argument("z", IntegerArgumentType.integer())
                                .executes(ctx -> {
                                    ServerPlayer player = ctx.getSource().getPlayerOrException();
                                    String name = StringArgumentType.getString(ctx, "이름");
                                    ServerLevel land = Expedition.edit(ctx.getSource().getServer(), name);
                                    if (land == null) {
                                        ctx.getSource().sendSystemMessage(Component.literal("[원정] 원본 땅 " + name + " 이 없습니다"));
                                        return 0;
                                    }
                                    int x = IntegerArgumentType.getInteger(ctx, "x");
                                    int z = IntegerArgumentType.getInteger(ctx, "z");
                                    int y = land.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, x, z) + 1;
                                    player.teleport(new TeleportTransition(land, new Vec3(x + 0.5, y, z + 0.5), Vec3.ZERO, player.getYRot(),
                                            player.getXRot(), TeleportTransition.DO_NOTHING));
                                    ctx.getSource().sendSystemMessage(Component.literal("[원정] 원본 땅 " + name
                                            + " — 여기서 바꾼 건 다음 판부터 나옵니다. 다 하면 /원정 땅닫기 " + name));
                                    return 1;
                                })))))
                .then(PlaceCommands.admin("땅닫기").then(Commands.argument("이름", StringArgumentType.word())
                        .executes(ctx -> {
                            String name = StringArgumentType.getString(ctx, "이름");
                            boolean closed = Expedition.closeEdit(name);
                            ctx.getSource().sendSystemMessage(Component.literal(closed ? "[원정] " + name + " 저장하고 닫았습니다"
                                    : "[원정] " + name + " 은 열려 있지 않습니다"));
                            return closed ? 1 : 0;
                        }))));
    }

    // =========================
    // DB
    // =========================

    private void createTable() {
        try (var statement = database.getConnection().createStatement()) {
            statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS story_progress (
                        uuid TEXT NOT NULL,
                        chapter INTEGER NOT NULL,
                        step INTEGER NOT NULL,
                        count INTEGER NOT NULL,
                        done INTEGER NOT NULL,
                        PRIMARY KEY (uuid, chapter)
                    )""");
            statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS story_flags (
                        uuid TEXT NOT NULL,
                        flag TEXT NOT NULL,
                        PRIMARY KEY (uuid, flag)
                    )""");
            // 10-31 밤 프롤로그 앞에 본 월드 두 단계(어부 · 썰매꾼)를 넣음 — 그 전에 시작한 사람의 단계 번호를 두 칸 민다(한 번만)
            if (statement.executeUpdate("INSERT OR IGNORE INTO story_flags (uuid, flag) VALUES ('_meta', 'prologue_home_steps')") > 0) {
                int moved = statement.executeUpdate("UPDATE story_progress SET step = step + 2 WHERE chapter = 0 AND done = 0 AND step >= 0");
                ServerMod.LOGGER.info("원정 프롤로그: 앞에 두 단계가 생겨 진행 {}개의 단계 번호를 옮김", moved);
            }
        } catch (SQLException e) {
            ServerMod.LOGGER.error("원정 진행 표를 만들지 못했습니다", e);
        }
    }

    /** 한 번만 받는 것(덤 상자 등)을 받았나. */
    boolean hasFlag(UUID uuid, String flag) {
        try (PreparedStatement statement = database.getConnection().prepareStatement(
                "SELECT 1 FROM story_flags WHERE uuid = ? AND flag = ?")) {
            statement.setString(1, uuid.toString());
            statement.setString(2, flag);
            try (ResultSet rows = statement.executeQuery()) {
                return rows.next();
            }
        } catch (SQLException e) {
            ServerMod.LOGGER.error("원정 표시를 읽지 못했습니다", e);
            return true; // 못 읽으면 두 번 주지 않는 쪽으로
        }
    }

    void setFlag(UUID uuid, String flag) {
        try (PreparedStatement statement = database.getConnection().prepareStatement(
                "INSERT OR IGNORE INTO story_flags (uuid, flag) VALUES (?, ?)")) {
            statement.setString(1, uuid.toString());
            statement.setString(2, flag);
            statement.executeUpdate();
        } catch (SQLException e) {
            ServerMod.LOGGER.error("원정 표시를 저장하지 못했습니다", e);
        }
    }

    private Map<Integer, Progress> loadProgress(UUID uuid) {
        Map<Integer, Progress> out = new HashMap<>();
        try (PreparedStatement statement = database.getConnection().prepareStatement(
                "SELECT chapter, step, count, done FROM story_progress WHERE uuid = ?")) {
            statement.setString(1, uuid.toString());
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) {
                    Progress p = new Progress();
                    p.step = rows.getInt("step");
                    p.count = rows.getInt("count");
                    p.done = rows.getInt("done") != 0;
                    out.put(rows.getInt("chapter"), p);
                }
            }
        } catch (SQLException e) {
            ServerMod.LOGGER.error("원정 진행을 읽지 못했습니다", e);
        }
        return out;
    }

    private void save(UUID uuid, int chapter, Progress p) {
        try (PreparedStatement statement = database.getConnection().prepareStatement(
                "INSERT OR REPLACE INTO story_progress (uuid, chapter, step, count, done) VALUES (?, ?, ?, ?, ?)")) {
            statement.setString(1, uuid.toString());
            statement.setInt(2, chapter);
            statement.setInt(3, p.step);
            statement.setInt(4, p.count);
            statement.setInt(5, p.done ? 1 : 0);
            statement.executeUpdate();
        } catch (SQLException e) {
            ServerMod.LOGGER.error("원정 진행을 저장하지 못했습니다", e);
        }
    }

    /** 나가면 기억에서 뺀다(DB 에 다 있다). */
    public void forget(UUID uuid) {
        progress.remove(uuid);
    }

    static EntityType<?> entityType(String id) {
        return BuiltInRegistries.ENTITY_TYPE.getValue(Identifier.parse(full(id)));
    }

    /** 읽은 장 전부 — 번호 순(창의 장 선택 목록도 쓴다). */
    public List<StoryChapter> chapters() {
        return new ArrayList<>(chapters.values());
    }
}
