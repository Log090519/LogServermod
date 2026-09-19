package kr.servermod;

import kr.servermod.coin.CoinCommand;
import kr.servermod.coin.CoinManager;
import kr.servermod.database.Database;
import kr.servermod.enchant.EnchantManager;
import kr.servermod.enchant.ModItems;
import kr.servermod.plot.PlotAuctionManager;
import kr.servermod.plot.PlotCommand;
import kr.servermod.plot.PlotManager;
import kr.servermod.plot.PlotProtection;
import kr.servermod.quest.QuestCommand;
import kr.servermod.quest.QuestManager;
import kr.servermod.shop.ShopCommand;
import kr.servermod.shop.ShopConfig;
import kr.servermod.shop.ShopManager;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class ServerMod implements ModInitializer {

    public static final String MOD_ID = "servermod";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    private final Database database = new Database();
    private final CoinManager coinManager = new CoinManager(database);

    private ShopManager shopManager;
    private PlotManager plotManager;
    private PlotAuctionManager auctionManager;
    private QuestManager questManager;
    private final EnchantManager enchantManager = new EnchantManager();

    @Override
    public void onInitialize() {
        LOGGER.info("ServerMod 초기화 시작");

        // 아이템은 레지스트리가 얼기 전(모드 초기화 시점)에 등록해야 한다
        ModItems.init();

        shopManager = new ShopManager(coinManager, ShopConfig.load());
        plotManager = new PlotManager(database, coinManager);
        auctionManager = new PlotAuctionManager(database, coinManager, plotManager);
        questManager = new QuestManager(database, coinManager);

        ServerLifecycleEvents.SERVER_STARTING.register(server -> {
            if (!database.connect()) {
                LOGGER.error("데이터베이스를 열 수 없어 코인·부지 기능이 동작하지 않습니다.");
            }
        });

        // 부지는 월드가 준비된 뒤에야 경계 블록을 놓을 수 있다
        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            plotManager.onServerStarted(server);
            auctionManager.onServerStarted(server);
            questManager.onServerStarted(server);
            // 인챈트는 데이터팩 레지스트리라 서버가 뜬 뒤에야 조회할 수 있다
            enchantManager.onServerStarted(server);
        });

        ServerLifecycleEvents.SERVER_STOPPING.register(server -> database.disconnect());

        // 부지 반납 시 영역 초기화(틱당 조금씩) + 경매 상태 검사(1초 주기)
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            plotManager.tick();
            auctionManager.tick();
        });

        new PlotProtection(plotManager).register();
        questManager.register();
        enchantManager.register();

        // 접속 시 플레이어 레코드 확보 + 이름 갱신 (레거시 PlayerListener 와 동일한 역할)
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            var nameAndId = handler.getPlayer().nameAndId();
            coinManager.createPlayer(nameAndId.id(), nameAndId.name());
        });

        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> {
            CoinCommand.register(dispatcher, coinManager);
            ShopCommand.register(dispatcher, shopManager);
            PlotCommand.register(dispatcher, plotManager, auctionManager);
            QuestCommand.register(dispatcher, questManager);
        });

        LOGGER.info("ServerMod 초기화 완료");
    }
}
