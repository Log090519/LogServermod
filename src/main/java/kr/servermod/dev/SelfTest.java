package kr.servermod.dev;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.CommandDispatcher;
import kr.servermod.ServerMod;
import kr.servermod.coin.CoinManager;
import kr.servermod.plotworld.PlotWorld;
import kr.servermod.plotworld.PlotWorldManager;
import kr.servermod.quest.Difficulty;
import kr.servermod.quest.QuestData;
import kr.servermod.quest.QuestGui;
import kr.servermod.quest.QuestManager;
import kr.servermod.quest.QuestState;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.OptionalInt;
import java.util.UUID;

/**
 * 개발 서버 전용 자체 시험. 가짜 플레이어로 창 클릭·블록 놓기/캐기·부지 사고팔기를 실제 경로
 * 그대로 밟는다 — 사용자가 게임에 들어가 일일이 눌러 보지 않아도 되게(10-04).
 * 운영 서버에서는 등록조차 하지 않는다({@code isDevelopmentEnvironment}).
 *
 * <pre>
 * /selftest quest          납품(창 클릭) · 채굴에서 놓은 블록 제외
 * /selftest plot           붙은 내 부지 사이 도로에 짓기·부수기, 남의 도로는 막힘, 한 칸 반납
 * /selftest plot cleanup   남은 칸 반납
 * </pre>
 *
 * 결과는 채팅과 로그에 {@code [selftest] PASS/FAIL} 로 찍힌다. 반납한 도로가 되돌아오는 건
 * 몇 틱에 걸쳐 일어나서, {@code plot} 을 부른 뒤 몇 초 있다가 블록을 직접 확인한다.
 */
public final class SelfTest {

    private static final UUID BOT_ID = UUID.fromString("00000000-0000-0000-0000-00000005e1f7");
    private static final String BOT_NAME = "SelfTestBot";

    /** 시험용 부지 칸. 사이 도로는 x 78~81 (가운데 79·80 매끄러운 돌), z 62~77. */
    private static final PlotWorld.Cell CELL_A = new PlotWorld.Cell(3, 3);
    private static final PlotWorld.Cell CELL_B = new PlotWorld.Cell(4, 3);

    private SelfTest() {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher, QuestManager quests,
                                PlotWorldManager plotWorld, CoinManager coins) {

        dispatcher.register(Commands.literal("selftest")
                .requires(source -> source.permissions().hasPermission(
                        net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER))
                .then(Commands.literal("quest")
                        .executes(ctx -> quest(ctx.getSource(), quests, coins)))
                .then(Commands.literal("plot")
                        .executes(ctx -> plot(ctx.getSource(), plotWorld, coins))
                        .then(Commands.literal("cleanup")
                                .executes(ctx -> plotCleanup(ctx.getSource(), plotWorld)))));
    }

    // =========================
    // 퀘스트
    // =========================

    private static int quest(CommandSourceStack source, QuestManager quests, CoinManager coins) {

        ServerLevel level = source.getServer().overworld();
        Bot bot = new Bot(level);
        coins.createPlayer(BOT_ID, BOT_NAME);

        // 오늘치를 시험용으로 다시 깐다 — 쉬움 밀(납품 32), 보통 돌(채굴 128)
        QuestData data = quests.getData(BOT_ID);

        for (Difficulty difficulty : Difficulty.values()) {
            data.setState(difficulty, QuestState.NONE);
            data.setProgress(difficulty, 0);
        }

        data.setActiveDifficulty(null);
        data.setAcceptedCount(0);
        data.setGraceUntil(0);
        data.setQuestId(Difficulty.EASY, "easy.wheat");
        data.setQuestId(Difficulty.NORMAL, "normal.stone");
        data.setQuestId(Difficulty.HARD, "hard.diamond");
        quests.saveData(BOT_ID, data);

        long before = coins.getCoins(BOT_ID);
        Report report = new Report(source);

        // ---- 납품: 창을 열고 쉬움 → 수락 ----
        QuestGui.open(bot, quests);
        click(bot, 10);
        click(bot, 13);
        report.check("수락하면 진행 중", state(quests, Difficulty.EASY) == QuestState.ACTIVE);

        click(bot, 13);
        report.check("빈 가방으로 누르면 아무것도 안 됨", progress(quests, Difficulty.EASY) == 0);

        bot.getInventory().add(new ItemStack(Items.WHEAT, 20));
        click(bot, 13);
        report.check("밀 20개 내면 20/32, 가방 0", progress(quests, Difficulty.EASY) == 20
                && count(bot, Items.WHEAT) == 0);

        bot.getInventory().add(new ItemStack(Items.WHEAT, 40));
        click(bot, 13);
        report.check("40개 중 12개만 가져감", count(bot, Items.WHEAT) == 28);
        report.check("다 채우면 바로 완료", state(quests, Difficulty.EASY) == QuestState.COMPLETED);
        report.check("보상 540 들어옴", coins.getCoins(BOT_ID) == before + 540);

        // ---- 채굴: 보통 → 수락, 놓은 돌은 안 세고 원래 있던 돌은 센다 ----
        click(bot, 13);
        click(bot, 13);
        report.check("보통 수락", state(quests, Difficulty.NORMAL) == QuestState.ACTIVE);

        BlockPos base = new BlockPos(5000, 100, 5000);
        BlockPos top = base.above();
        level.getChunk(base);
        level.setBlockAndUpdate(base, Blocks.BEDROCK.defaultBlockState());
        level.setBlockAndUpdate(top, Blocks.AIR.defaultBlockState());

        bot.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.STONE, 4));
        bot.gameMode.useItemOn(bot, level, bot.getMainHandItem(), InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(top), Direction.UP, base, false));
        report.check("돌 놓기", level.getBlockState(top).is(Blocks.STONE));

        bot.gameMode.destroyBlock(top);
        report.check("놓은 돌을 캐면 안 셈", level.getBlockState(top).isAir()
                && progress(quests, Difficulty.NORMAL) == 0);

        level.setBlockAndUpdate(top, Blocks.STONE.defaultBlockState());
        bot.gameMode.destroyBlock(top);
        report.check("원래 있던 돌을 캐면 셈", progress(quests, Difficulty.NORMAL) == 1);

        bot.closeContainer();
        return report.finish("퀘스트");
    }

    // =========================
    // 부지 월드
    // =========================

    private static int plot(CommandSourceStack source, PlotWorldManager plotWorld, CoinManager coins) {

        ServerLevel level = plotWorld.level();
        Report report = new Report(source);

        if (level == null) {
            report.check("부지 월드 있음", false);
            return report.finish("부지");
        }

        Bot bot = new Bot(level);
        coins.createPlayer(BOT_ID, BOT_NAME);
        coins.addCoins(BOT_ID, 2 * PlotWorldManager.PRICE);

        for (int x = CELL_A.minX() - 8; x <= CELL_B.maxX() + 8; x += 16) {
            level.getChunk(new BlockPos(x, PlotWorld.SURFACE_Y, CELL_A.minZ()));
            level.getChunk(new BlockPos(x, PlotWorld.SURFACE_Y, CELL_A.maxZ()));
        }

        report.check("A 칸 구매", plotWorld.buy(bot, CELL_A) == PlotWorldManager.BuyResult.SUCCESS);
        report.check("B 칸 구매", plotWorld.buy(bot, CELL_B) == PlotWorldManager.BuyResult.SUCCESS);

        // 사이 도로(내 땅)에 돌 놓기 → 된다
        BlockPos mergedRoad = new BlockPos(79, PlotWorld.SURFACE_Y, 70);
        place(bot, level, mergedRoad);
        report.check("붙은 내 칸 사이 도로에 놓기", level.getBlockState(mergedRoad.above()).is(Blocks.STONE));

        // 사이 도로 바닥 부수기 → 된다 (반납하면 되돌아와야 한다)
        BlockPos mergedFloor = new BlockPos(80, PlotWorld.SURFACE_Y, 70);
        bot.gameMode.destroyBlock(mergedFloor);
        report.check("사이 도로 바닥 부수기", level.getBlockState(mergedFloor).isAir());

        // A 의 서쪽 도로는 이웃 칸이 빈 땅이라 합쳐지지 않았다 → 막힌다
        BlockPos otherRoad = new BlockPos(59, PlotWorld.SURFACE_Y, 70);
        place(bot, level, otherRoad);
        report.check("안 합쳐진 도로에는 못 놓음", level.getBlockState(otherRoad.above()).isAir());

        bot.gameMode.destroyBlock(otherRoad);
        report.check("안 합쳐진 도로는 못 부숨", !level.getBlockState(otherRoad).isAir());

        report.check("B 반납", plotWorld.sell(bot, CELL_B));
        report.note("몇 초 뒤 확인: 79 65 70 공기, 80 64 70 매끄러운 돌, 78 64 70 석재 벽돌");

        return report.finish("부지");
    }

    private static int plotCleanup(CommandSourceStack source, PlotWorldManager plotWorld) {

        ServerLevel level = plotWorld.level();
        Report report = new Report(source);

        if (level != null) {
            Bot bot = new Bot(level);

            if (plotWorld.isOwner(BOT_ID, CELL_A)) {
                report.check("A 반납", plotWorld.sell(bot, CELL_A));
            }

            if (plotWorld.isOwner(BOT_ID, CELL_B)) {
                report.check("B 반납", plotWorld.sell(bot, CELL_B));
            }
        }

        return report.finish("부지 정리");
    }

    // =========================
    // 도우미
    // =========================

    /** 클라이언트가 칸을 좌클릭했을 때 서버가 받는 것과 같은 호출. */
    private static void click(Bot bot, int slot) {
        bot.containerMenu.clicked(slot, 0, ContainerInput.PICKUP, bot);
    }

    /** 돌 한 개를 들고 이 블록 윗면을 우클릭한다. */
    private static void place(Bot bot, ServerLevel level, BlockPos against) {
        bot.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.STONE, 1));
        bot.gameMode.useItemOn(bot, level, bot.getMainHandItem(), InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(against.above()), Direction.UP, against, false));
    }

    private static QuestState state(QuestManager quests, Difficulty difficulty) {
        return quests.getData(BOT_ID).state(difficulty);
    }

    private static int progress(QuestManager quests, Difficulty difficulty) {
        return quests.getData(BOT_ID).progress(difficulty);
    }

    private static int count(Bot bot, Item item) {
        return bot.getInventory().countItem(item);
    }

    /**
     * 창이 열리는 가짜 플레이어. Fabric 의 FakePlayer 는 창 열기를 무시해서 그대로는 클릭을 시험할
     * 수 없다. 바닐라 openMenu 와 같은 순서로 창을 붙인다(동기화 연결은 빼도 된다 — 받을 클라이언트가 없다).
     */
    private static final class Bot extends FakePlayer {

        private int menuCounter;

        private Bot(ServerLevel level) {
            super(level, new GameProfile(BOT_ID, BOT_NAME));
        }

        @Override
        public OptionalInt openMenu(MenuProvider provider) {

            if (provider == null) {
                return OptionalInt.empty();
            }

            if (containerMenu != inventoryMenu) {
                closeContainer();
            }

            menuCounter = menuCounter % 100 + 1;
            AbstractContainerMenu menu = provider.createMenu(menuCounter, getInventory(), this);

            if (menu == null) {
                return OptionalInt.empty();
            }

            containerMenu = menu;
            return OptionalInt.of(menuCounter);
        }
    }

    private static final class Report {

        private final CommandSourceStack source;
        private int passed;
        private int failed;

        private Report(CommandSourceStack source) {
            this.source = source;
        }

        void check(String name, boolean ok) {

            if (ok) {
                passed++;
            } else {
                failed++;
            }

            ServerMod.LOGGER.info("[selftest] {} {}", ok ? "PASS" : "FAIL", name);
            source.sendSuccess(() -> Component.literal((ok ? "PASS " : "FAIL ") + name)
                    .withStyle(ok ? ChatFormatting.GREEN : ChatFormatting.RED), false);
        }

        void note(String text) {
            ServerMod.LOGGER.info("[selftest] {}", text);
        }

        int finish(String what) {
            ServerMod.LOGGER.info("[selftest] {} 끝: 통과 {} · 실패 {}", what, passed, failed);
            return failed == 0 ? 1 : 0;
        }
    }
}
