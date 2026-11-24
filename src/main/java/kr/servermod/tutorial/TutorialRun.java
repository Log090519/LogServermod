package kr.servermod.tutorial;

import kr.servermod.ServerMod;
import kr.servermod.coin.CoinManager;
import kr.servermod.database.Database;
import kr.servermod.enchant.ModItems;
import kr.servermod.gui.Sounds;
import kr.servermod.quest.QuestManager;
import kr.servermod.quest.QuestWindow;
import kr.servermod.shop.ShopWindow;
import kr.servermod.story.StoryChapter;
import kr.servermod.story.StoryDialog;
import kr.servermod.tutorial.TutorialStage.Station;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.TagParser;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.phys.Vec3;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 튜토리얼 한 판(11-04 사용자 "튜토리얼을 플레이하겠다고 하면 지금 아이템 상황을 잠깐 저장 후 다른 월드로 이동, 우리 서버만의 설명이
 * 필요한 특별한 시스템을 먼저 설명 후 유저가 직접 하게끔").
 *
 * <p><b>맡기기</b> — 시작할 때 가방(갑옷 · 왼손 포함) · 잎 · 경험치 · 게임 모드 · 있던 자리를 DB {@code tutorial_stash} 에 맡기고,
 * 연습 물건(당근 · 날카로움 V 철 검 · 강화석 · 강화 망치 · 귀환 주문서)과 40레벨을 준 뒤 모험 모드로 무대에 보낸다. 끝나면 전부 맡긴
 * 그대로 되돌린다 — 여기서 번 잎 · 쓴 잎 · 받은 물건은 없던 일이 된다. 중간에 나가거나 서버가 꺼지면 다음 접속 때 돌려준다(기록을 먼저
 * 지우고 돌려준다 — 두 번 받지 않게).
 *
 * <p><b>단계</b> — {@link #STEPS}. 정거장 주민에게 말을 걸면 대사로 설명하고(원정 대사 창), 손으로 해 볼 것은 그 시스템이 실제로 된
 * 순간({@link #reached})에 넘어간다. 할 일은 위쪽 막대(퀘스트 막대를 같이 씀). 귀환 주문서를 쓰면 언제든 끝난다(마지막 단계가 그것).
 *
 * <p><b>없던 일이라 막는 것</b> — 잎을 되돌리니 공짜가 되면 안 되는 것: 해금 구매(배낭 · 발자국 · 이름 꾸미기), 시즌패스 보상 받기,
 * 퀘스트 납품, 강화 끝까지 칭호 · 전체 알림, 발전 과제 시즌패스 점수, 오늘 판매량 · 오늘의 음식 한도 기록(각 시스템에서 {@link #inStage} 로 본다).
 */
public final class TutorialRun {

    public enum Goal { TALK, SELL, BUY, ENCHANT, REINFORCE, PASS, BACKPACK, SCROLL }

    /** 연습 물건에 주는 경험치 — 특별 마법 부여 10 + 추가 강화 1단계 30. */
    static final int KIT_LEVELS = 40;
    static final int KIT_CARROTS = 16;

    /**
     * 단계 하나.
     *
     * @param at    TALK 면 말 걸 주민, 아니면 그 일을 하는 정거장(떨어졌을 때 돌려놓는 자리)
     * @param bar   위쪽 막대
     * @param talk  TALK 면 그 주민이 하는 말
     * @param hint  이 단계가 시작될 때 채팅으로 한 번(앞 단계가 창 안에서 끝나 대사 창을 띄우기 어색할 때)
     */
    record Step(Goal goal, Station at, String bar, List<String> talk, List<String> hint) {
    }

    private static final List<String> INTRO = List.of(
            "어서 오세요, %s님! 여기는 튜토리얼 무대입니다.",
            "Log Server 에만 있는 기능을 하나씩 직접 해 보겠습니다. 5분쯤 걸립니다.",
            "가지고 있던 물건 · 잎 · 경험치는 잘 맡아 뒀다가 끝나면 그대로 돌려드립니다. 여기서 벌거나 쓴 잎도 없던 일이 됩니다.",
            "위쪽 막대에 지금 할 일이 나옵니다. 가방의 귀환 주문서를 쓰면 언제든 끝내고 돌아갈 수 있습니다.",
            "먼저 앞쪽에 있는 상점 주민에게 가서 말을 걸어 보세요.");

    static final List<Step> STEPS = List.of(
            new Step(Goal.TALK, Station.SHOP, "상점 주민에게 말 걸기", List.of(
                    "이 서버의 돈은 \"잎\"입니다. 인벤토리(E)를 열면 위쪽에 내 잎이 보입니다.",
                    "농작물 · 광물 · 요리를 저에게 팔아 잎을 법니다. 물고기는 낚시터의 낚시꾼에게 팝니다.",
                    "가방에 당근을 넣어 드렸습니다. 창이 열리면 \"판매\"에서 당근을 팔아 보세요."), List.of()),
            new Step(Goal.SELL, Station.SHOP, "상점에서 당근 팔기", List.of(), List.of()),
            new Step(Goal.BUY, Station.SHOP, "상점에서 아무거나 하나 사기", List.of(), List.of(
                    "잘했습니다! 이번엔 \"구매\"에서 아무거나 하나 사 보세요.",
                    "건축 자재 · 씨앗 · 오늘의 음식에, 배낭 · 귀환 주문서 · 강화 망치 같은 특수 아이템도 팝니다.")),
            new Step(Goal.TALK, Station.QUEST, "퀘스트 주민에게 말 걸기", List.of(
                    "하루에 쉬움 · 보통 · 어려움 퀘스트를 하나씩 받을 수 있습니다. 매일 밤 12시에 새로 바뀝니다.",
                    "모아 오기 퀘스트는 창에서 \"납품\"을 누르면 가방에서 빠지고 잎을 받습니다.",
                    "세 개를 다 끝내면 시즌패스 점수를 더 받고, 그런 날이 모두 합쳐 30일이면 [삼시세퀘] 칭호도 받습니다.",
                    "여기서는 창만 구경할 수 있습니다. 진짜 퀘스트는 마을의 퀘스트 주민에게서 받으세요."), List.of(
                    "좋습니다! 다음은 옆의 퀘스트 주민에게 가 보세요.")),
            new Step(Goal.TALK, Station.SMITH, "대장장이에게 말 걸기", List.of(
                    "여기서는 도구를 더 세게 만드는 두 가지를 해 보겠습니다.",
                    "첫째는 특별 마법 부여입니다. 마법부여대를 열고 창 오른쪽의 강화석 탭을 누르면 됩니다. 강화석 하나와 10레벨이 듭니다.",
                    "강화석은 이미 가방에 넣어 드렸습니다. 왼쪽에 있는 마법부여대를 열어 강화석 탭을 누르고, 철 검에 부여해 보세요.",
                    "강화석은 여러 광물로 만든 강화석 파편으로 제작대에서 만듭니다. 레시피북에 조합법이 있습니다."), List.of(
                    "다음은 대장장이에게 가 보세요.")),
            new Step(Goal.ENCHANT, Station.SMITH, "강화석으로 특별 마법 부여하기", List.of(), List.of()),
            new Step(Goal.REINFORCE, Station.SMITH, "강화 망치로 추가 강화하기", List.of(), List.of(
                    "검에 특별한 힘이 붙었습니다! 둘째는 추가 강화입니다. 마법을 원래 최대 레벨보다 높게 올립니다.",
                    "오른쪽에 있는 모루를 열고 창 오른쪽의 망치 탭을 눌러 보세요. 가방의 검을 골라 강화합니다.",
                    "성공 확률이 있어서 실패해도 괜찮습니다. 망치와 경험치는 그대로 들어갑니다.")),
            new Step(Goal.TALK, Station.BUTTONS, "시즌패스 안내원에게 말 걸기", List.of(
                    "인벤토리(E)를 열면 위쪽 오른쪽에 단추가 있습니다.",
                    "선물 상자 단추는 시즌패스입니다. 출석 · 퀘스트 · 플레이 시간 · 발전 과제 등으로 점수를 모으면 단계마다 보상을 받습니다.",
                    "상점에서 배낭을 사면 배낭 단추, 발자국을 사면 발자국 단추가 생깁니다. 배낭은 27칸 보관함이고 죽어도 안의 물건이 남습니다.",
                    "인벤토리를 열어 시즌패스 단추를 눌러 보세요."), List.of(
                    "강화 망치는 상점에서 삽니다. 마법 하나를 끝까지 올리면 [대장장이] 칭호를 받습니다.",
                    "다음은 시즌패스 안내원에게 가 보세요.")),
            new Step(Goal.PASS, Station.BUTTONS, "인벤토리(E)에서 시즌패스 단추 누르기", List.of(), List.of()),
            new Step(Goal.BACKPACK, Station.BUTTONS, "인벤토리(E)에서 배낭 단추 누르기", List.of(), List.of(
                    "여기서는 시즌패스를 구경만 할 수 있습니다. 보상은 본 월드에서 받습니다.",
                    "이번엔 배낭 단추를 눌러 보세요. 튜토리얼 동안만 연습용 배낭을 빌려 드렸습니다.")),
            new Step(Goal.TALK, Station.PVP, "대결장 관리인에게 말 걸기", List.of(
                    "마을의 대결장 관리인에게 말을 걸면 대결장으로 갈 수 있습니다.",
                    "난투장은 여럿이 마지막 한 명이 남을 때까지, 1대1 결투는 신청한 상대와 싸웁니다. 대결장에서는 쓰러져도 물건을 잃지 않습니다.",
                    "이기면 PVP 코인을 받습니다. 잎과는 따로이고, 대결장 상점에서 칭호 · 무기 겉모습 · 트로피를 삽니다.",
                    "대결장 안에서는 귀환 주문서 · 배낭을 쓸 수 없습니다. 마지막으로 귀환 안내원에게 가 보세요."), List.of(
                    "좋습니다! 다음은 대결장 관리인에게 가 보세요.")),
            new Step(Goal.TALK, Station.EXIT, "귀환 안내원에게 말 걸기", List.of(
                    "귀환 주문서를 우클릭하면 스폰이나 내 침대로 돌아갑니다. 3초 동안 움직이거나 맞으면 취소됩니다. 상점에서 팝니다.",
                    "스폰 마을은 보호 구역이라 블록을 부수거나 놓을 수 없습니다. 내 집은 마을 밖에 짓습니다.",
                    "마을 서쪽 낚시터에는 물고기를 사 주는 낚시꾼과 밤에 바다로 가는 배의 선장이 있습니다.",
                    "원정 기지의 소문 많은 어부에게 가면 설산 원정 이야기가 시작됩니다.",
                    "이제 가방의 귀환 주문서를 우클릭해 보세요. 튜토리얼이 끝나고 원래 자리로 돌아갑니다."), List.of()),
            new Step(Goal.SCROLL, Station.EXIT, "귀환 주문서를 우클릭해서 쓰기", List.of(), List.of()));

    private static TutorialRun instance;

    private final Database database;
    private final CoinManager coins;

    /** 지금 무대에 있는 사람 → 몇 번째 단계. 서버 메모리에만 — 끊기면 지우고, 다시 들어오면 맡긴 것을 돌려준다. */
    private final Map<UUID, Integer> active = new HashMap<>();

    private MinecraftServer server;

    public TutorialRun(Database database, CoinManager coins) {
        this.database = database;
        this.coins = coins;
        instance = this;
    }

    public static TutorialRun instance() {
        return instance;
    }

    /** 튜토리얼 중인지. */
    public static boolean active(ServerPlayer player) {
        return instance != null && instance.active.containsKey(player.getUUID());
    }

    /**
     * 무대 상점에서 잎이 오간 것을 적어 둔다 — 산 값(+) · 판 값(−). 나올 때 이만큼만 되돌린다({@link #settle}).
     *
     * <p>11-16 전에는 나올 때 잎을 "들어가기 전 값"으로 통째로 덮어썼다. 그래서 무대 안에서 잎을 쓰는 다른 길(칭호 구매 · {@code /트리 기부})이
     * 전부 공짜가 됐고, 무대에 있는 동안 받은 잎(운영자 지급 등)은 사라졌다. 이제 상점에서 사고판 것만 되돌려서, 다른 데 쓴 잎은 진짜로 쓴 것이다.
     */
    public static void traded(ServerPlayer player, long refund) {
        // 무대 월드 안에서 오간 것만 — "튜토리얼 중"으로 보면, 무대를 빠져나간 채 진짜 상점에서 산 값까지 나올 때 돌려받는다
        if (instance != null && refund != 0 && inStage(player)) {
            instance.addRefund(player.getUUID(), refund);
        }
    }

    /** 무대 월드 안인지 — 각 시스템이 "없던 일"로 할 것을 막을 때 본다. */
    public static boolean inStage(ServerPlayer player) {
        return TutorialStage.inWorld(player.level());
    }

    /** 각 시스템이 "됐다"고 알린다 — 지금 단계가 그 일이면 넘어간다. 튜토리얼 중이 아니면 아무 일도 없다. */
    public static void reached(ServerPlayer player, Goal goal) {
        if (instance != null) {
            instance.reach(player, goal);
        }
    }

    /** 접속이 끊긴 것처럼 — 서버 메모리에서만 지운다(시험용, 맡긴 것은 그대로). */
    public void forget(UUID uuid) {
        active.remove(uuid);
    }

    /** 지금 단계(시험용). 튜토리얼 중이 아니면 -1. */
    public int step(ServerPlayer player) {
        return active.getOrDefault(player.getUUID(), -1);
    }

    // =========================
    // 켜기
    // =========================

    public void onServerStarted(MinecraftServer server) {

        this.server = server;
        createTable();

        ServerLevel stage = server.getLevel(TutorialStage.KEY);
        if (stage == null) {
            ServerMod.LOGGER.error("튜토리얼 무대 월드({})가 없습니다 — 튜토리얼을 시작할 수 없어요.", TutorialStage.KEY.identifier());
            return;
        }
        if (!TutorialStage.built(stage)) {
            TutorialStage.build(stage);
        }
    }

    public void register() {

        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> onJoin(handler.getPlayer()));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> active.remove(handler.getPlayer().getUUID()));

        // 정거장 주민 — 말 걸기
        UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
            if (level.isClientSide() || !(player instanceof ServerPlayer serverPlayer) || !(entity instanceof Villager villager)) {
                return InteractionResult.PASS;
            }
            Station station = TutorialStage.stationOf(villager);
            if (station == null) {
                return InteractionResult.PASS;
            }
            if (hand == InteractionHand.MAIN_HAND) {
                talk(serverPlayer, station);
            }
            return InteractionResult.SUCCESS;
        });

        // 무대에선 쓰러지지 않는다 — 체력을 채우고 지금 정거장으로
        ServerLivingEntityEvents.ALLOW_DEATH.register((entity, source, amount) -> {
            if (entity instanceof ServerPlayer player && TutorialStage.inWorld(player.level())) {
                player.setHealth(player.getMaxHealth());
                backToStation(player);
                return false;
            }
            return true;
        });
    }

    /** 서버가 꺼질 때 — 무대에 있는 사람에게 맡긴 것을 돌려주고 원래 자리로(꺼진 채로 저장되지 않게). */
    public void onServerStopping() {
        for (UUID uuid : List.copyOf(active.keySet())) {
            ServerPlayer player = server == null ? null : server.getPlayerList().getPlayer(uuid);
            if (player != null) {
                finish(player, false);
            }
        }
    }

    /** 매 틱 — 무대 아래로 떨어지면 돌려놓고, 2초마다 정거장 주민 · 모루를 챙긴다. */
    public void tick(MinecraftServer server) {

        ServerLevel stage = server.getLevel(TutorialStage.KEY);
        if (stage == null || stage.players().isEmpty()) {
            return;
        }

        for (ServerPlayer player : stage.players()) {
            if (player.getY() < TutorialStage.FLOOR_Y - 8) {
                backToStation(player);
            }
        }

        if (server.getTickCount() % 40 == 0) {
            TutorialStage.ensureNpcs(stage);
            // 모루는 바닐라로 쓰면 닳다가 부서진다(모험 모드라도 모루 창은 열린다) — 늘 새것으로
            if (!stage.getBlockState(TutorialStage.anvil()).is(Blocks.ANVIL)) {
                stage.setBlockAndUpdate(TutorialStage.anvil(), Blocks.ANVIL.defaultBlockState());
            }
        }
    }

    private void backToStation(ServerPlayer player) {
        ServerLevel stage = (ServerLevel) player.level();
        int step = active.getOrDefault(player.getUUID(), 0);
        Vec3 at = TutorialStage.stationSpot(STEPS.get(Math.min(step, STEPS.size() - 1)).at());
        player.teleport(new TeleportTransition(stage, at, Vec3.ZERO, -90.0F, 0.0F, TeleportTransition.DO_NOTHING));
        player.fallDistance = 0;
    }

    // =========================
    // 시작 · 끝
    // =========================

    /** 튜토리얼을 시작한다. 못 하면 까닭을 알리고 false. */
    public boolean start(ServerPlayer player) {

        String denied = active.containsKey(player.getUUID()) ? "이미 튜토리얼 중입니다."
                : kr.servermod.story.StoryMode.active(player) ? "설산 원정 중에는 튜토리얼을 시작할 수 없습니다."
                : kr.servermod.pvp.PvpArena.inWorld(player.level()) ? "대결장에서는 튜토리얼을 시작할 수 없습니다."
                : kr.servermod.plot.PlotManager.busy(player) ? "부지에서는 튜토리얼을 시작할 수 없습니다. 「부지 나가기」 주민으로 나간 뒤에 해 주세요."
                : TutorialStage.inWorld(player.level()) ? "이미 튜토리얼 무대에 있습니다."
                : server == null || server.getLevel(TutorialStage.KEY) == null ? "튜토리얼 무대를 찾지 못했습니다." : null;

        if (denied != null) {
            player.sendSystemMessage(Component.literal(denied).withStyle(ChatFormatting.RED));
            Sounds.deny(player);
            return false;
        }

        player.closeContainer();

        if (!stash(player)) {
            player.sendSystemMessage(Component.literal("물건을 맡기지 못해 튜토리얼을 시작하지 못했습니다.").withStyle(ChatFormatting.RED));
            Sounds.deny(player);
            return false;
        }

        giveKit(player);
        player.setGameMode(GameType.ADVENTURE);
        player.setHealth(player.getMaxHealth());
        player.getFoodData().setFoodLevel(20);
        active.put(player.getUUID(), 0);
        kr.servermod.backpack.Backpack.sync(player);

        ServerLevel stage = server.getLevel(TutorialStage.KEY);
        player.teleport(new TeleportTransition(stage, TutorialStage.startSpot(), Vec3.ZERO, TutorialStage.startYaw(), 0.0F,
                TeleportTransition.DO_NOTHING));

        StoryDialog.show(player, lines(Station.START, INTRO.stream()
                .map(line -> line.contains("%s") ? String.format(line, player.getName().getString()) : line).toList()), List.of());
        bar(player);
        ServerMod.LOGGER.info("{} 님이 튜토리얼을 시작했습니다.", player.getName().getString());
        return true;
    }

    /**
     * 끝 — 맡긴 것을 돌려주고 원래 자리로. completed = 마지막 단계(귀환 주문서)까지 왔는지.
     * 맡긴 기록이 없으면(이미 돌려줌) 무대에 있을 때만 스폰으로 보낸다.
     */
    public void finish(ServerPlayer player, boolean completed) {

        active.remove(player.getUUID());
        player.closeContainer();

        CompoundTag saved = takeStash(player.getUUID());

        if (saved == null) {
            if (TutorialStage.inWorld(player.level())) {
                player.teleport(TeleportTransition.createDefault(player, TeleportTransition.DO_NOTHING));
            }
            refreshHud(player);
            return;
        }

        restore(player, saved);
        refreshHud(player);
        kr.servermod.backpack.Backpack.sync(player);

        player.sendSystemMessage(Component.literal(completed
                ? "튜토리얼을 마쳤습니다! 맡겨 둔 물건 · 잎 · 경험치를 그대로 돌려드렸습니다."
                : "튜토리얼을 끝냈습니다. 맡겨 둔 물건 · 잎 · 경험치를 그대로 돌려드렸습니다.").withStyle(ChatFormatting.GREEN));
        ServerMod.LOGGER.info("{} 님이 튜토리얼을 {}.", player.getName().getString(), completed ? "마쳤습니다" : "중간에 끝냈습니다");
    }

    /** 들어올 때 — 맡긴 것이 남아 있으면(도중에 나갔거나 서버가 꺼짐) 돌려준다. 맡긴 것 없이 무대에 있으면 스폰으로. */
    public void onJoin(ServerPlayer player) {
        if (hasStash(player.getUUID())) {
            finish(player, false);
        } else if (TutorialStage.inWorld(player.level())) {
            player.teleport(TeleportTransition.createDefault(player, TeleportTransition.DO_NOTHING));
        }
    }

    private void giveKit(ServerPlayer player) {

        Inventory inventory = player.getInventory();
        inventory.clearContent();

        ItemStack sword = new ItemStack(Items.IRON_SWORD);
        sword.enchant(player.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.SHARPNESS), 5);
        inventory.setItem(0, sword);
        inventory.setItem(1, new ItemStack(Items.CARROT, KIT_CARROTS));
        inventory.setItem(2, new ItemStack(ModItems.REINFORCE_HAMMER));
        inventory.setItem(8, new ItemStack(ModItems.RETURN_SCROLL));
        // 강화석은 가방에 — 마법부여대 창의 탭으로 쓰니 보조 손에 쥘 필요가 없다(11-16)
        inventory.setItem(3, new ItemStack(ModItems.ENCHANT_STONE));
        inventory.setSelectedSlot(0);

        player.experienceProgress = 0;
        player.totalExperience = 0;
        player.setExperienceLevels(KIT_LEVELS);
    }

    // =========================
    // 단계
    // =========================

    private void talk(ServerPlayer player, Station station) {

        Integer step = active.get(player.getUUID());

        if (step == null) {
            // 튜토리얼 중이 아닌 사람(관리자 구경) — 창만
            openWindow(player, station);
            return;
        }

        Step current = STEPS.get(step);
        Sounds.greet(player);

        if (current.goal() == Goal.TALK && current.at() == station) {
            List<StoryChapter.Line> lines = lines(station, current.talk());
            advance(player);
            if (!StoryDialog.showThen(player, lines, List.of(), () -> openWindow(player, station))) {
                openWindow(player, station);
            }
            return;
        }

        // 지금 할 일이 아닌 주민 — 상점 · 퀘스트는 창을 열고(다시 열고 싶을 때), 나머지는 지금 할 일을 알려 준다
        if (station == Station.SHOP || station == Station.QUEST) {
            openWindow(player, station);
        } else {
            StoryDialog.show(player, lines(station, List.of("지금 할 일은 \"" + current.bar() + "\"입니다.")), List.of());
        }
    }

    private static void openWindow(ServerPlayer player, Station station) {
        if (station == Station.SHOP) {
            ShopWindow.open(player);
        } else if (station == Station.QUEST) {
            QuestWindow.open(player);
        }
    }

    private void reach(ServerPlayer player, Goal goal) {
        Integer step = active.get(player.getUUID());
        if (step != null && step < STEPS.size() && STEPS.get(step).goal() == goal && goal != Goal.TALK) {
            advance(player);
        }
    }

    /**
     * 다음 단계로 — 그 단계의 안내 줄(채팅)과 막대. 소리는 내지 않는다 — 단계마다 도전 과제 팡파르를 냈더니 판매 · 마법 부여 · 강화가
     * 내는 제 소리와 겹쳐 한 판에 열두 번 울렸다(11-04 사용자 "효과음이 너무 남용"). 넘어간 건 막대 · 채팅으로 안다.
     */
    private void advance(ServerPlayer player) {

        int next = active.getOrDefault(player.getUUID(), 0) + 1;

        if (next >= STEPS.size()) {
            return;
        }

        active.put(player.getUUID(), next);

        for (String line : STEPS.get(next).hint()) {
            player.sendSystemMessage(Component.literal("[튜토리얼] ").withStyle(ChatFormatting.GOLD)
                    .append(Component.literal(line).withStyle(ChatFormatting.WHITE)));
        }

        bar(player);
    }

    /** 귀환 주문서가 무대에서 도착했을 때({@code consumable.ReturnScrollManager}) — 끝. 마지막 단계면 마친 것. */
    public void scrollUsed(ServerPlayer player) {
        int step = active.getOrDefault(player.getUUID(), -1);
        finish(player, step >= 0 && STEPS.get(step).goal() == Goal.SCROLL);
    }

    private void bar(ServerPlayer player) {
        QuestManager quests = QuestManager.instance();
        Integer step = active.get(player.getUUID());
        if (quests == null || step == null) {
            return;
        }
        quests.showStoryGoal(player, Component.literal("튜토리얼 · ").withStyle(ChatFormatting.GOLD)
                        .append(Component.literal(STEPS.get(step).bar()).withStyle(ChatFormatting.WHITE)),
                (float) step / (STEPS.size() - 1));
    }

    private static void refreshHud(ServerPlayer player) {
        QuestManager quests = QuestManager.instance();
        if (quests != null) {
            quests.updateHud(player);
        }
    }

    private static List<StoryChapter.Line> lines(Station speaker, List<String> texts) {
        List<StoryChapter.Line> lines = new ArrayList<>();
        for (String text : texts) {
            lines.add(new StoryChapter.Line(speaker.npcName(), text));
        }
        return lines;
    }

    // =========================
    // 맡기기 (DB)
    // =========================

    /** 가방 · 잎 · 경험치 · 게임 모드 · 자리를 맡긴다. 못 맡겼으면 false(아무것도 안 비움). */
    private boolean stash(ServerPlayer player) {

        RegistryOps<Tag> ops = player.registryAccess().createSerializationContext(NbtOps.INSTANCE);
        Inventory inventory = player.getInventory();
        ListTag items = new ListTag();

        try {
            for (int i = 0; i < inventory.getContainerSize(); i++) {
                ItemStack stack = inventory.getItem(i);
                if (!stack.isEmpty()) {
                    CompoundTag entry = new CompoundTag();
                    entry.putInt("Slot", i);
                    entry.put("Item", ItemStack.CODEC.encodeStart(ops, stack).getOrThrow());
                    items.add(entry);
                }
            }
        } catch (RuntimeException e) {
            ServerMod.LOGGER.error("튜토리얼: 맡길 수 없는 아이템이 있습니다: {}", player.getUUID(), e);
            return false;
        }

        CompoundTag root = new CompoundTag();
        root.put("Items", items);
        root.putLong("Coins", coins.getCoins(player.getUUID()));
        root.putInt("XpLevel", player.experienceLevel);
        root.putFloat("XpProgress", player.experienceProgress);
        root.putInt("XpTotal", player.totalExperience);
        root.putString("GameMode", player.gameMode().getName());
        // 들어가면 체력 · 배고픔을 가득 채운다 — 나올 때 원래대로(11-12, /튜토리얼 로 아무 때나 열리게 되면서 공짜 회복이 되지 않게)
        root.putFloat("Health", player.getHealth());
        root.putInt("Food", player.getFoodData().getFoodLevel());
        root.putFloat("Saturation", player.getFoodData().getSaturationLevel());
        root.putString("World", player.level().dimension().identifier().toString());
        root.putDouble("X", player.getX());
        root.putDouble("Y", player.getY());
        root.putDouble("Z", player.getZ());
        root.putFloat("Yaw", player.getYRot());
        root.putFloat("Pitch", player.getXRot());

        try (PreparedStatement statement = database.getConnection().prepareStatement(
                "INSERT INTO tutorial_stash (uuid, data) VALUES (?, ?) ON CONFLICT (uuid) DO UPDATE SET data = excluded.data")) {
            statement.setString(1, player.getUUID().toString());
            statement.setString(2, root.toString());
            statement.executeUpdate();
        } catch (SQLException e) {
            ServerMod.LOGGER.error("튜토리얼: 물건을 맡기지 못했습니다: {}", player.getUUID(), e);
            return false;
        }

        return true;
    }

    public boolean hasStash(UUID uuid) {
        try (PreparedStatement statement = database.getConnection().prepareStatement(
                "SELECT 1 FROM tutorial_stash WHERE uuid = ?")) {
            statement.setString(1, uuid.toString());
            try (ResultSet result = statement.executeQuery()) {
                return result.next();
            }
        } catch (SQLException e) {
            ServerMod.LOGGER.error("튜토리얼: 맡긴 기록을 읽지 못했습니다: {}", uuid, e);
            return false;
        }
    }

    /** 맡긴 것을 꺼낸다 — 기록을 먼저 지운다(못 지우면 null: 돌려주지 않고 다음 접속 때 다시, 두 번 받지 않게). */
    private CompoundTag takeStash(UUID uuid) {

        String saved;

        try (PreparedStatement statement = database.getConnection().prepareStatement(
                "SELECT data FROM tutorial_stash WHERE uuid = ?")) {
            statement.setString(1, uuid.toString());
            try (ResultSet result = statement.executeQuery()) {
                saved = result.next() ? result.getString("data") : null;
            }
        } catch (SQLException e) {
            ServerMod.LOGGER.error("튜토리얼: 맡긴 기록을 읽지 못했습니다: {}", uuid, e);
            return null;
        }

        if (saved == null) {
            return null;
        }

        CompoundTag root;
        try {
            root = TagParser.parseCompoundFully(saved);
        } catch (Exception e) {
            ServerMod.LOGGER.error("튜토리얼: 맡긴 기록이 깨졌습니다(그대로 둡니다): {}", uuid, e);
            return null;
        }

        try (PreparedStatement statement = database.getConnection().prepareStatement(
                "DELETE FROM tutorial_stash WHERE uuid = ?")) {
            statement.setString(1, uuid.toString());
            statement.executeUpdate();
        } catch (SQLException e) {
            ServerMod.LOGGER.error("튜토리얼: 맡긴 기록을 지우지 못했습니다(다음 접속 때 다시): {}", uuid, e);
            return null;
        }

        return root;
    }

    private void restore(ServerPlayer player, CompoundTag root) {

        RegistryOps<Tag> ops = player.registryAccess().createSerializationContext(NbtOps.INSTANCE);
        Inventory inventory = player.getInventory();
        inventory.clearContent();

        for (Tag tag : root.getListOrEmpty("Items")) {
            if (!(tag instanceof CompoundTag entry)) {
                continue;
            }
            int slot = entry.getIntOr("Slot", -1);
            ItemStack stack = entry.get("Item") == null ? ItemStack.EMPTY
                    : ItemStack.CODEC.parse(ops, entry.get("Item")).resultOrPartial(error ->
                    ServerMod.LOGGER.error("튜토리얼: 돌려줄 아이템을 읽지 못했습니다: {}", error)).orElse(ItemStack.EMPTY);
            if (stack.isEmpty()) {
                continue;
            }
            if (slot >= 0 && slot < inventory.getContainerSize() && inventory.getItem(slot).isEmpty()) {
                inventory.setItem(slot, stack);
            } else if (!inventory.add(stack)) {
                player.drop(stack, false);
            }
        }

        settle(player.getUUID());

        player.experienceProgress = root.getFloatOr("XpProgress", 0F);
        player.totalExperience = root.getIntOr("XpTotal", 0);
        player.setExperienceLevels(root.getIntOr("XpLevel", 0));

        GameType mode = GameType.byName(root.getStringOr("GameMode", "survival"), GameType.SURVIVAL);
        player.setGameMode(mode);
        // 옛 기록(11-12 전에 맡긴 것)엔 없다 — 그땐 지금 값 그대로
        player.setHealth(Math.max(1.0F, Math.min(player.getMaxHealth(), root.getFloatOr("Health", player.getHealth()))));
        player.getFoodData().setFoodLevel(root.getIntOr("Food", player.getFoodData().getFoodLevel()));
        player.getFoodData().setSaturation(root.getFloatOr("Saturation", player.getFoodData().getSaturationLevel()));

        ResourceKey<Level> world = ResourceKey.create(Registries.DIMENSION,
                Identifier.parse(root.getStringOr("World", "minecraft:overworld")));
        ServerLevel back = server == null ? null : server.getLevel(world);

        if (back == null || TutorialStage.inWorld(back)) {
            player.teleport(TeleportTransition.createDefault(player, TeleportTransition.DO_NOTHING));
        } else {
            player.teleport(new TeleportTransition(back, new Vec3(root.getDoubleOr("X", 0), root.getDoubleOr("Y", 0),
                    root.getDoubleOr("Z", 0)), Vec3.ZERO, root.getFloatOr("Yaw", 0F), root.getFloatOr("Pitch", 0F),
                    TeleportTransition.DO_NOTHING));
        }
        player.fallDistance = 0;
    }

    private void createTable() {
        try (PreparedStatement statement = database.getConnection().prepareStatement("""
                CREATE TABLE IF NOT EXISTS tutorial_stash (
                    uuid TEXT PRIMARY KEY,
                    data TEXT NOT NULL
                )
                """)) {
            statement.executeUpdate();
        } catch (SQLException e) {
            ServerMod.LOGGER.error("튜토리얼 맡기기 표를 만들지 못했습니다.", e);
        }
        try (PreparedStatement statement = database.getConnection().prepareStatement("""
                CREATE TABLE IF NOT EXISTS tutorial_refund (
                    uuid TEXT PRIMARY KEY,
                    amount INTEGER NOT NULL
                )
                """)) {
            statement.executeUpdate();
        } catch (SQLException e) {
            ServerMod.LOGGER.error("튜토리얼 되돌릴 잎 표를 만들지 못했습니다.", e);
        }
    }

    // =========================
    // 무대 상점에서 오간 잎
    // =========================

    private void addRefund(UUID uuid, long refund) {
        try (PreparedStatement statement = database.getConnection().prepareStatement(
                "INSERT INTO tutorial_refund (uuid, amount) VALUES (?, ?) ON CONFLICT (uuid) DO UPDATE SET amount = amount + excluded.amount")) {
            statement.setString(1, uuid.toString());
            statement.setLong(2, refund);
            statement.executeUpdate();
        } catch (SQLException e) {
            ServerMod.LOGGER.error("튜토리얼: 되돌릴 잎을 적지 못했습니다: {} ({})", uuid, refund, e);
        }
    }

    /** 시험용 — 지금까지 적힌 되돌릴 잎. */
    public long refundForTest(UUID uuid) {
        return readRefund(uuid);
    }

    private long readRefund(UUID uuid) {
        try (PreparedStatement statement = database.getConnection().prepareStatement(
                "SELECT amount FROM tutorial_refund WHERE uuid = ?")) {
            statement.setString(1, uuid.toString());
            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? result.getLong("amount") : 0;
            }
        } catch (SQLException e) {
            ServerMod.LOGGER.error("튜토리얼: 되돌릴 잎을 읽지 못했습니다: {}", uuid, e);
            return 0;
        }
    }

    /**
     * 나올 때 — 무대 상점에서 쓴 잎은 돌려주고 번 잎은 거둔다. 기록을 먼저 지운다(두 번 돌려주지 않게).
     * 거둘 잎이 모자라면(무대에서 번 잎을 다른 데 썼다) 있는 만큼만 거둔다.
     */
    private void settle(UUID uuid) {

        long refund = readRefund(uuid);

        if (refund == 0) {
            return;
        }

        try (PreparedStatement statement = database.getConnection().prepareStatement("DELETE FROM tutorial_refund WHERE uuid = ?")) {
            statement.setString(1, uuid.toString());
            statement.executeUpdate();
        } catch (SQLException e) {
            ServerMod.LOGGER.error("튜토리얼: 되돌릴 잎 기록을 지우지 못했습니다(이번엔 안 되돌림): {}", uuid, e);
            return;
        }

        if (refund > 0) {
            coins.addCoins(uuid, refund);
        } else if (!coins.removeCoins(uuid, -refund)) {
            coins.setCoins(uuid, 0);
        }
    }
}
