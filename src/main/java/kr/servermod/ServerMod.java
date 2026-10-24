package kr.servermod;

import kr.servermod.coin.CoinCommand;
import kr.servermod.coin.CoinManager;
import kr.servermod.coin.CoinsPayload;
import kr.servermod.event.ChristmasTree;
import kr.servermod.event.ChristmasTreeCommand;
import kr.servermod.event.TraderEvent;
import kr.servermod.event.TraderEventCommand;
import kr.servermod.event.VoyageCommand;
import kr.servermod.event.VoyageEvent;
import kr.servermod.event.VoyageWindow;
import kr.servermod.consumable.ReturnScrollManager;
import kr.servermod.cosmetic.CosmeticSlots;
import kr.servermod.cosmetic.FootstepManager;
import kr.servermod.cosmetic.FootstepActionPayload;
import kr.servermod.enchant.EnchantActionPayload;
import kr.servermod.enchant.EnchantWindow;
import kr.servermod.enchant.EnchantWindowPayload;
import kr.servermod.cosmetic.FootstepOwnedPayload;
import kr.servermod.cosmetic.FootstepWindow;
import kr.servermod.cosmetic.FootstepWindowPayload;
import kr.servermod.cosmetic.OpenFootstepPayload;
import kr.servermod.cosmetic.ModParticles;
import kr.servermod.cosmetic.WandManager;
import kr.servermod.database.Database;
import kr.servermod.dev.SelfTest;
import kr.servermod.enchant.EnchantManager;
import kr.servermod.enchant.ModItems;
import kr.servermod.gui.Sounds;
import kr.servermod.plot.LobbyProtection;
import kr.servermod.tutorial.WelcomeTutorial;
import kr.servermod.name.NameStyleCommand;
import kr.servermod.name.NameStyleManager;
import kr.servermod.name.TitleCatalog;
import kr.servermod.npc.NpcCommand;
import kr.servermod.npc.NpcManager;
import kr.servermod.pass.OpenPassPayload;
import kr.servermod.pass.SeasonPassCommand;
import kr.servermod.consumable.ReturnScrollWindow;
import kr.servermod.plotworld.PlotWorldWindow;
import kr.servermod.npc.NpcType;
import kr.servermod.pvp.PvpCommand;
import kr.servermod.pvp.PvpManager;
import kr.servermod.pvp.PvpWindow;
import kr.servermod.event.TraderWindow;
import kr.servermod.event.TreeWindow;
import kr.servermod.pass.SeasonPassActionPayload;
import kr.servermod.pass.SeasonPassGui;
import kr.servermod.pass.SeasonPassWindow;
import kr.servermod.pass.SeasonPassWindowPayload;
import kr.servermod.pass.SeasonPassManager;
import kr.servermod.pass.SnowmanWand;
import kr.servermod.pass.WinterCosmetics;
import kr.servermod.pass.WingsPayload;
import kr.servermod.perf.PerfReports;
import kr.servermod.plot.PlotAuctionManager;
import kr.servermod.plot.PlotCommand;
import kr.servermod.plot.PlotManager;
import kr.servermod.plot.PlotProtection;
import kr.servermod.plotworld.PlotWorldGenerator;
import kr.servermod.plotworld.PlotWorldManager;
import kr.servermod.quest.QuestCommand;
import kr.servermod.quest.QuestManager;
import kr.servermod.quest.QuestActionPayload;
import kr.servermod.quest.QuestWindow;
import kr.servermod.quest.QuestWindowPayload;
import kr.servermod.reinforce.ReinforceActionPayload;
import kr.servermod.reinforce.ReinforceWindow;
import kr.servermod.reinforce.ReinforceWindowPayload;
import kr.servermod.plot.AuctionActionPayload;
import kr.servermod.plot.AuctionWindow;
import kr.servermod.plot.AuctionWindowPayload;
import kr.servermod.plot.PlotActionPayload;
import kr.servermod.plot.PlotWindow;
import kr.servermod.plot.PlotWindowPayload;
import kr.servermod.ranking.AdvancementTally;
import kr.servermod.ranking.LeafCrown;
import kr.servermod.ranking.RankingBoard;
import kr.servermod.reinforce.ReinforceManager;
import kr.servermod.shop.SellLedger;
import kr.servermod.shop.ShopActionPayload;
import kr.servermod.shop.ShopWindow;
import kr.servermod.shop.ShopWindowPayload;
import kr.servermod.shop.ShopManager;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;

public class ServerMod implements ModInitializer {

    public static final String MOD_ID = "log_servermod";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    private final Database database = new Database();
    private final CoinManager coinManager = new CoinManager(database);
    private final SellLedger sellLedger = new SellLedger(database);
    private final NameStyleManager nameStyles = new NameStyleManager(database, coinManager);

    private ShopManager shopManager;
    private PlotManager plotManager;
    private PlotAuctionManager auctionManager;
    private QuestManager questManager;
    private SeasonPassManager seasonPass;
    private TraderEvent traderEvent;
    private VoyageEvent voyage;
    private ChristmasTree christmasTree;
    private WinterCosmetics winterCosmetics;
    private NpcManager npcManager;
    private final EnchantManager enchantManager = new EnchantManager();
    private final FootstepManager footstepManager = new FootstepManager(database);
    private final ReinforceManager reinforceManager = new ReinforceManager();
    private final WandManager wandManager = new WandManager();
    private final SnowmanWand snowmanWand = new SnowmanWand();
    private final RankingBoard leafBoard = new RankingBoard(RankingBoard.LEAF,
            () -> coinManager.getTopCoins(RankingBoard.SIZE).stream()
                    .map(entry -> new RankingBoard.Row(entry.uuid(), entry.name(), entry.coins())).toList(),
            new LeafCrown(nameStyles)::update);
    private final AdvancementTally advancementTally = new AdvancementTally(database);
    /** 시즌 랭킹 순위판 셋(10-08 사용자) — 퀘스트 · 발전 과제 · 트리 기부. 서버에서만 만든다. */
    private List<RankingBoard> seasonBoards = List.of();
    private final ReturnScrollManager returnScrolls = new ReturnScrollManager();
    private final PlotWorldManager plotWorld = new PlotWorldManager(database, coinManager);
    /** 대결장(10-14) — 난투장 · 결투장 · PVP 코인. */
    private final PvpManager pvp = new PvpManager(database, nameStyles);
    /** 처음 들어오면 한 번 뜨는 튜토리얼 창(10-22) */
    private final WelcomeTutorial welcomeTutorial = new WelcomeTutorial(database);

    /** 떠 있는 서버 — 잎이 바뀌었을 때 접속 중인 사람을 찾으려고. */
    private MinecraftServer server;

    @Override
    public void onInitialize() {

        // 아이템·인챈트 등록은 클라이언트에서도 해야 한다.
        // 서버와 레지스트리가 다르면 접속 자체가 거부된다(알 수 없는 레지스트리 항목).
        ModItems.init();
        // 대결장 트로피 블록(10-24) — 블록 · 아이템이라 양쪽 다
        kr.servermod.pvp.TrophyBlock.init();
        // 파티클 종류도 양쪽이 알아야 한다 — 서버가 보낸 "비눗방울"을 클라이언트가 알아듣게
        ModParticles.init();
        // 2차 부지 월드(평지 + 도로)의 생성기. 차원 파일이 이름으로 부르므로 데이터팩보다 먼저
        PlotWorldGenerator.register();
        // 서버 → 클라 "이 사람 날개" 알림. 양쪽이 같은 이름표를 알아야 해서 여기서 등록한다
        PayloadTypeRegistry.clientboundPlay().register(WingsPayload.TYPE, WingsPayload.CODEC);
        // 서버 → 클라 "내 잎" — 인벤토리 화면 위에 띄운다(클라이언트 CoinsHud)
        PayloadTypeRegistry.clientboundPlay().register(CoinsPayload.TYPE, CoinsPayload.CODEC);
        // 클라 → 서버 "시즌패스 창 열어 줘"(인벤토리 단추). 받는 쪽은 아래 서버 전용 부분에서 건다
        PayloadTypeRegistry.serverboundPlay().register(OpenPassPayload.TYPE, OpenPassPayload.CODEC);
        // 클라 → 서버 "발자국 부적 창 열어 줘"(그 옆 단추, 10-11)
        PayloadTypeRegistry.serverboundPlay().register(OpenFootstepPayload.TYPE, OpenFootstepPayload.CODEC);
        // 서버 → 클라 "발자국을 샀는지" — 안 샀으면 그 단추를 안 띄운다(10-11)
        PayloadTypeRegistry.clientboundPlay().register(FootstepOwnedPayload.TYPE, FootstepOwnedPayload.CODEC);
        // 발자국 창(10-11) — 다른 새 창과 같은 틀
        PayloadTypeRegistry.clientboundPlay().register(FootstepWindowPayload.TYPE, FootstepWindowPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(FootstepActionPayload.TYPE, FootstepActionPayload.CODEC);
        // 전용 상점 창 — 서버 → 클라 "창에 그릴 것", 클라 → 서버 "누른 것"(10-09)
        PayloadTypeRegistry.clientboundPlay().register(ShopWindowPayload.TYPE, ShopWindowPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(ShopActionPayload.TYPE, ShopActionPayload.CODEC);
        // 퀘스트 · 추가 강화 창 — 상점 창과 같은 틀(10-10)
        PayloadTypeRegistry.clientboundPlay().register(QuestWindowPayload.TYPE, QuestWindowPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(QuestActionPayload.TYPE, QuestActionPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(ReinforceWindowPayload.TYPE, ReinforceWindowPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(ReinforceActionPayload.TYPE, ReinforceActionPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(PlotWindowPayload.TYPE, PlotWindowPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(PlotActionPayload.TYPE, PlotActionPayload.CODEC);
        // 부지 관리인 창(10-12)
        PayloadTypeRegistry.clientboundPlay().register(PlotWorldWindow.Payload.TYPE, PlotWorldWindow.Payload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(PlotWorldWindow.Action.TYPE, PlotWorldWindow.Action.CODEC);
        // 귀환 주문서 · 떠돌이 상인 · 크리스마스 트리 창(10-12)
        PayloadTypeRegistry.clientboundPlay().register(ReturnScrollWindow.Payload.TYPE, ReturnScrollWindow.Payload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(ReturnScrollWindow.Action.TYPE, ReturnScrollWindow.Action.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(TraderWindow.Payload.TYPE, TraderWindow.Payload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(TreeWindow.Payload.TYPE, TreeWindow.Payload.CODEC);
        // 선장 창(10-24)
        PayloadTypeRegistry.clientboundPlay().register(VoyageWindow.Payload.TYPE, VoyageWindow.Payload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(VoyageWindow.Action.TYPE, VoyageWindow.Action.CODEC);
        // 채팅의 움직이는 시간 줄(10-24)
        PayloadTypeRegistry.clientboundPlay().register(kr.servermod.gui.LiveCountdown.TYPE, kr.servermod.gui.LiveCountdown.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(TreeWindow.Action.TYPE, TreeWindow.Action.CODEC);
        // 시즌패스 창(10-11) — 겨울 꾸미기도 같은 창
        PayloadTypeRegistry.clientboundPlay().register(SeasonPassWindowPayload.TYPE, SeasonPassWindowPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(SeasonPassActionPayload.TYPE, SeasonPassActionPayload.CODEC);
        // 특별 마법 부여 창(10-11)
        PayloadTypeRegistry.clientboundPlay().register(EnchantWindowPayload.TYPE, EnchantWindowPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(EnchantActionPayload.TYPE, EnchantActionPayload.CODEC);
        // 경매 창(경매장 · 경매 등록, 10-11)
        PayloadTypeRegistry.clientboundPlay().register(AuctionWindowPayload.TYPE, AuctionWindowPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(AuctionActionPayload.TYPE, AuctionActionPayload.CODEC);
        // 대결장 창(10-14)
        PayloadTypeRegistry.clientboundPlay().register(PvpWindow.Payload.TYPE, PvpWindow.Payload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(PvpWindow.Action.TYPE, PvpWindow.Action.CODEC);
        // 처음 들어오면 뜨는 튜토리얼 창(10-22)
        PayloadTypeRegistry.clientboundPlay().register(WelcomeTutorial.Open.TYPE, WelcomeTutorial.Open.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(WelcomeTutorial.Done.TYPE, WelcomeTutorial.Done.CODEC);
        // 갑옷 칸 옆 장식품 칸(10-23) — 첨부 등록 · 눈 단추 신호. 혼자 하는 월드에서도 돌게 전용 서버 검사보다 앞에서
        PayloadTypeRegistry.serverboundPlay().register(CosmeticSlots.TogglePayload.TYPE, CosmeticSlots.TogglePayload.CODEC);
        CosmeticSlots.init();
        CosmeticSlots.registerReceiver();

        // 나머지는 전용 서버에서만 켠다.
        //
        // 클라이언트에도 같은 jar 을 넣어야 하는데, 여기서 멈추지 않으면 플레이어가
        // 자기 싱글플레이 월드를 열 때 내장 서버가 뜨면서 부지 경계 블록을 깔아버린다
        // (-80~-44, 118~190 / y=69). 남의 월드를 망가뜨리는 짓이라 반드시 막아야 한다.
        if (FabricLoader.getInstance().getEnvironmentType() != EnvType.SERVER) {
            StartupLog.add("환경", "클라이언트 — 아이템 · 인챈트만 등록, 서버 기능은 끔");
            StartupLog.flush("모드 준비", false);
            return;
        }

        shopManager = new ShopManager(coinManager, sellLedger, nameStyles);
        plotManager = new PlotManager(database, coinManager);
        auctionManager = new PlotAuctionManager(database, coinManager, plotManager);
        questManager = new QuestManager(database, coinManager, shopManager::buyPrice);
        winterCosmetics = new WinterCosmetics(database);
        seasonPass = new SeasonPassManager(database, coinManager, nameStyles, winterCosmetics);
        traderEvent = new TraderEvent(database, coinManager, seasonPass);
        voyage = new VoyageEvent();
        christmasTree = new ChristmasTree(database, coinManager, nameStyles);
        npcManager = new NpcManager(shopManager, plotManager, auctionManager, questManager, plotWorld);
        seasonBoards = List.of(
                new RankingBoard(RankingBoard.QUESTS, () -> questManager.topCompleted(RankingBoard.SIZE).stream()
                        .map(count -> new RankingBoard.Row(count.uuid(), coinManager.getName(count.uuid()), count.completed()))
                        .toList(), rows -> {
                }),
                new RankingBoard(RankingBoard.ADVANCEMENTS, () -> advancementTally.top(RankingBoard.SIZE), rows -> {
                }),
                new RankingBoard(RankingBoard.DONATIONS, () -> christmasTree.topDonors(RankingBoard.SIZE).stream()
                        .map(donor -> new RankingBoard.Row(donor.uuid(), donor.name(), donor.amount())).toList(), rows -> {
                }));

        ServerLifecycleEvents.SERVER_STARTING.register(server -> {
            // 가격표는 FD 아이템을 찾으므로 모든 모드가 초기화된 뒤에 읽는다 (이유는 loadConfig 주석)
            shopManager.loadConfig();

            if (!database.connect()) {
                LOGGER.error("데이터베이스를 열 수 없어 코인·부지 기능이 동작하지 않습니다.");
            }
        });

        // 부지는 월드가 준비된 뒤에야 경계 블록을 놓을 수 있다
        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            this.server = server;
            plotManager.onServerStarted(server);
            plotWorld.onServerStarted(server);
            auctionManager.onServerStarted(server);
            questManager.onServerStarted(server);
            seasonPass.onServerStarted(server);
            traderEvent.onServerStarted(server);
            voyage.onServerStarted(server);
            christmasTree.onServerStarted(server);
            leafBoard.onServerStarted(server);
            seasonBoards.forEach(board -> board.onServerStarted(server));
            advancementTally.onServerStarted(server);
            winterCosmetics.onServerStarted(server);
            sellLedger.onServerStarted();
            // 인챈트는 데이터팩 레지스트리라 서버가 뜬 뒤에야 조회할 수 있다
            enchantManager.onServerStarted(server);
            // 안내 주민은 월드가 열린 뒤에 세운다
            npcManager.onServerStarted(server);
            footstepManager.onServerStarted(server);
            reinforceManager.onServerStarted(server);
            nameStyles.onServerStarted(server);
            returnScrolls.onServerStarted(server);
            // 대결장 — 부지 월드가 열린 뒤에 짓는다. 돌아갈 곳을 모를 땐 대결장 관리인 앞
            pvp.setAnchor(() -> npcManager.position(NpcType.PVP));
            pvp.onServerStarted(server);
            welcomeTutorial.onServerStarted();
            StartupLog.flush("서버 준비 완료", false);
        });

        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            // 나가기 처리(DISCONNECT)는 DB 를 닫은 뒤에 와서 여기서 먼저 쓴다
            seasonPass.saveAll();
            // 진행 중인 결투는 무승부로 — 맡긴 인벤토리를 DB 를 닫기 전에 돌려준다
            pvp.onStopping();
            database.disconnect();
        });

        // 부지 반납 시 영역 초기화(틱당 조금씩) + 경매 상태 검사(1초 주기)
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            plotManager.tick();
            auctionManager.tick();
            npcManager.tick();
            questManager.tick();
            seasonPass.tick();
            winterCosmetics.tick();
            snowmanWand.tick();
            leafBoard.tick();
            seasonBoards.forEach(RankingBoard::tick);
            advancementTally.tick();
            traderEvent.tick();
            voyage.tick();
            christmasTree.tick();
            footstepManager.tick();
            returnScrolls.tick();
            plotWorld.tick();
            pvp.tick();
        });

        new PlotProtection(plotManager).register();
        // Log Perf(클라 최적화 모드)의 프레임 측정 결과 받기 — 알파 테스트용
        new PerfReports().register();
        questManager.register();
        seasonPass.register();
        winterCosmetics.register();
        enchantManager.register();
        npcManager.register();
        footstepManager.register();
        reinforceManager.register();
        wandManager.register();
        snowmanWand.register();
        leafBoard.register();
        seasonBoards.forEach(RankingBoard::register);
        advancementTally.register();
        traderEvent.register();
        // 선장 · 바다 낚시 여행(10-24) — 바다 월드 보호도 여기
        voyage.register();
        // 로비(본 월드 마을) 보호 — 잔디 둑 끝까지(10-21). 다른 기능의 블록 우클릭(모루 · 마법부여대)보다 뒤에 건다
        LobbyProtection.init(plotManager);
        LobbyProtection.register();
        christmasTree.register();
        nameStyles.register();
        returnScrolls.register();
        plotWorld.register();
        pvp.register();
        welcomeTutorial.register();

        // 시즌패스 점수 — 퀘스트 보상을 받을 때마다(패스 창은 인벤토리 단추로만 연다, 10-11 사용자)
        questManager.onCompleted(seasonPass::onQuestCompleted);
        // 인벤토리 화면의 시즌패스 단추(클라이언트 InventoryButtons)가 보낸 신호 — 받는 것만으로 클라이언트가
        // "이 서버엔 단추를 띄워도 된다"를 안다. 처리는 서버 스레드에서 돈다
        ServerPlayNetworking.registerGlobalReceiver(OpenPassPayload.TYPE, (payload, context) -> {
            // 우리 모드가 있으면 직접 그린 새 창(10-11), 아니면 예전 상자 창
            if (!SeasonPassWindow.open(context.player())) {
                SeasonPassGui.open(context.player(), seasonPass);
            }
        });
        SeasonPassWindow.init(seasonPass);
        // 귀환 주문서 · 크리스마스 트리 창(10-12) — 떠돌이 상인 창은 누를 것이 없어 받는 신호가 없다
        ReturnScrollWindow.init(returnScrolls);
        // 창 단추 신호는 전부 Sounds.duringAction 안에서 — 그동안 서버 딸깍을 안 낸다(클라이언트가 이미 냄, 10-22 두 번 들림)
        ServerPlayNetworking.registerGlobalReceiver(ReturnScrollWindow.Action.TYPE,
                (payload, context) -> Sounds.duringAction(() -> ReturnScrollWindow.handle(context.player(), payload)));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> ReturnScrollWindow.forget(handler.getPlayer()));
        VoyageWindow.init(voyage);
        ServerPlayNetworking.registerGlobalReceiver(VoyageWindow.Action.TYPE,
                (payload, context) -> Sounds.duringAction(() -> VoyageWindow.handle(context.player(), payload)));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> VoyageWindow.forget(handler.getPlayer()));
        PlotWorldWindow.init(plotWorld);
        ServerPlayNetworking.registerGlobalReceiver(PlotWorldWindow.Action.TYPE,
                (payload, context) -> Sounds.duringAction(() -> PlotWorldWindow.handle(context.player(), payload)));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> PlotWorldWindow.forget(handler.getPlayer()));
        TreeWindow.init(christmasTree);
        ServerPlayNetworking.registerGlobalReceiver(TreeWindow.Action.TYPE,
                (payload, context) -> Sounds.duringAction(() -> TreeWindow.handle(context.player(), payload)));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> TreeWindow.forget(handler.getPlayer()));
        ServerPlayNetworking.registerGlobalReceiver(SeasonPassActionPayload.TYPE,
                (payload, context) -> Sounds.duringAction(() -> SeasonPassWindow.handle(context.player(), payload)));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> SeasonPassWindow.forget(handler.getPlayer()));
        // 그 옆 발자국 단추(10-11) — 부적이 아이템이 아니라 사람에게 붙으면서 생겼다
        ServerPlayNetworking.registerGlobalReceiver(OpenFootstepPayload.TYPE,
                (payload, context) -> footstepManager.open(context.player()));
        FootstepWindow.init(footstepManager, () -> shopManager.buyPrice(ModItems.FOOTSTEP_CHARM));
        ServerPlayNetworking.registerGlobalReceiver(FootstepActionPayload.TYPE,
                (payload, context) -> Sounds.duringAction(() -> FootstepWindow.handle(context.player(), payload)));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> FootstepWindow.forget(handler.getPlayer()));
        // 전용 상점 창에서 누른 것. 이 신호를 받는 서버여야 클라이언트가 창 신호를 알아듣는다(ShopWindow.open)
        ShopWindow.init(shopManager, questManager::fullDays);
        ServerPlayNetworking.registerGlobalReceiver(ShopActionPayload.TYPE,
                (payload, context) -> Sounds.duringAction(() -> ShopWindow.handle(context.player(), payload)));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> ShopWindow.forget(handler.getPlayer()));
        // 퀘스트 창(10-10) — 상점 창과 같은 틀
        QuestWindow.init(questManager);
        ServerPlayNetworking.registerGlobalReceiver(QuestActionPayload.TYPE,
                (payload, context) -> Sounds.duringAction(() -> QuestWindow.handle(context.player(), payload)));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> QuestWindow.forget(handler.getPlayer()));
        // 추가 강화 창(10-10)
        ReinforceWindow.init(reinforceManager);
        ServerPlayNetworking.registerGlobalReceiver(ReinforceActionPayload.TYPE,
                (payload, context) -> Sounds.duringAction(() -> ReinforceWindow.handle(context.player(), payload)));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> ReinforceWindow.forget(handler.getPlayer()));
        // 부지 관리 창(10-10)
        PlotWindow.init(plotManager, auctionManager, coinManager);
        ServerPlayNetworking.registerGlobalReceiver(PlotActionPayload.TYPE,
                (payload, context) -> Sounds.duringAction(() -> PlotWindow.handle(context.player(), payload)));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> PlotWindow.forget(handler.getPlayer()));
        // 특별 마법 부여 창(10-11) — 보조 손 강화석으로 마법부여대를 누르면 연다
        EnchantWindow.init(enchantManager);
        ServerPlayNetworking.registerGlobalReceiver(EnchantActionPayload.TYPE,
                (payload, context) -> Sounds.duringAction(() -> EnchantWindow.handle(context.player(), payload)));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> EnchantWindow.forget(handler.getPlayer()));
        // 경매 창(10-11) — 부지 관리 창의 "경매장"·"경매 등록"이 연다
        AuctionWindow.init(plotManager, auctionManager, coinManager);
        ServerPlayNetworking.registerGlobalReceiver(AuctionActionPayload.TYPE,
                (payload, context) -> Sounds.duringAction(() -> AuctionWindow.handle(context.player(), payload)));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> AuctionWindow.forget(handler.getPlayer()));

        // 대결장 창(10-14)
        PvpWindow.init(pvp);
        // 무기 겉모습 효과 — 때리면 터지고 화살엔 꼬리(10-24)
        kr.servermod.cosmetic.WeaponSkin.register();
        ServerPlayNetworking.registerGlobalReceiver(PvpWindow.Action.TYPE,
                (payload, context) -> Sounds.duringAction(() -> PvpWindow.handle(context.player(), payload)));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> PvpWindow.forget(handler.getPlayer()));

        // 업적 칭호 — 해낸 순간 저절로 들어온다. 새 퀘스트가 생기면 여기에 더 건다.
        reinforceManager.onMaxed(player -> nameStyles.grant(player.getUUID(), TitleCatalog.BLACKSMITH));
        questManager.onFullDay((player, days) -> {
            if (days >= QuestManager.TITLE_DAYS) {
                nameStyles.grant(player.getUUID(), TitleCatalog.THREE_QUESTS);
            }
        });
        plotManager.onAcquired(owner -> {
            if (plotManager.ownedCount(owner) >= PlotManager.MAX_PLOTS_PER_PLAYER) {
                nameStyles.grant(owner, TitleCatalog.LANDLORD);
            }
        });

        // 접속 시 플레이어 레코드 확보 + 이름 갱신 (레거시 PlayerListener 와 동일한 역할). 내 잎도 한 번 보낸다
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            var nameAndId = handler.getPlayer().nameAndId();
            coinManager.createPlayer(nameAndId.id(), nameAndId.name());
            sendCoins(handler.getPlayer());
        });

        // 잎이 바뀔 때마다(판매·구매·퀘스트·기부·관리자 명령 — 전부 CoinManager 를 지난다) 접속 중이면 새 잎을 보낸다
        coinManager.onChange(uuid -> {
            ServerPlayer player = server == null ? null : server.getPlayerList().getPlayer(uuid);
            if (player != null) {
                sendCoins(player);
            }
        });

        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> {
            CoinCommand.register(dispatcher, coinManager);
            PlotCommand.register(dispatcher, plotManager, auctionManager);
            QuestCommand.register(dispatcher, questManager);
            NpcCommand.register(dispatcher, npcManager);
            NameStyleCommand.register(dispatcher, nameStyles);
            SeasonPassCommand.register(dispatcher, seasonPass);
            RankingBoard.register(dispatcher, leafBoard, seasonBoards);
            TraderEventCommand.register(dispatcher, traderEvent);
            VoyageCommand.register(dispatcher, voyage);
            // 관리자 /home — 월드 스폰으로 바로(10-24)
            HomeCommand.register(dispatcher);
            ChristmasTreeCommand.register(dispatcher, christmasTree);
            PvpCommand.register(dispatcher, pvp);
            LobbyProtection.registerCommand(dispatcher);
            welcomeTutorial.registerCommand(dispatcher);

            // 개발 서버 전용 — 가짜 플레이어로 창·블록·부지 경로를 시험한다
            if (FabricLoader.getInstance().isDevelopmentEnvironment()) {
                SelfTest.register(dispatcher, new SelfTest.Managers(questManager, plotWorld, coinManager, seasonPass,
                        nameStyles, snowmanWand, leafBoard, traderEvent, christmasTree, shopManager, enchantManager,
                        reinforceManager, plotManager, auctionManager, npcManager, seasonBoards, advancementTally, pvp));
            }
        });

        StartupLog.flush("모드 준비", true);
    }

    /** 이 사람 클라이언트에 지금 잎을 보낸다. 우리 모드가 없는 클라이언트(받을 수 없음)면 건너뛴다. */
    private void sendCoins(ServerPlayer player) {
        if (ServerPlayNetworking.canSend(player, CoinsPayload.TYPE)) {
            ServerPlayNetworking.send(player, new CoinsPayload(coinManager.getCoins(player.getUUID())));
        }
    }
}
