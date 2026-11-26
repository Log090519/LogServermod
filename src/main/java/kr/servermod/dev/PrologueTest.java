package kr.servermod.dev;

import kr.servermod.ServerMod;
import kr.servermod.dev.SelfTest.Bot;
import kr.servermod.dev.SelfTest.Report;
import kr.servermod.enchant.ModItems;
import kr.servermod.mixin.BlockDisplayAccessor;
import kr.servermod.story.Difficulty;
import kr.servermod.story.StoryChapter;
import kr.servermod.story.StoryManager;
import kr.servermod.story.StoryMode;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Interaction;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

/**
 * 프롤로그 한 바퀴(10-30) — 진짜 원본 땅 prologue(난파선 · 마을)와 모드 안 장 파일 chapter_00.json 으로 봇이 처음부터 끝까지 간다.
 * 장 파일의 자리마다 정말 그 블록 · 갑옷 거치대가 있는지도 본다(땅을 고치다 어긋나면 여기서 걸린다).
 * 갑옷 거치대 같은 엔티티는 땅보다 늦게 올라와서, 배 둘레를 붙잡아 두고 2초 뒤에 나머지를 한다.
 * 끝나면 두 사람 판을 하나 더 열어 물속 레버(레버 모양 표시 + 누르는 상자)를 같이 당겨 본다.
 */
final class PrologueTest {

    private PrologueTest() {
    }

    static int run(CommandSourceStack source, StoryManager story) throws Exception {

        Report report = new Report(source);
        // 모드 안 프롤로그(log_servermod/story/chapter_00.json)를 그대로 — config 에 0장이 있으면 그게 먼저 읽혀서 건너뛴다
        Path file = FabricLoader.getInstance().getConfigDir().resolve(ServerMod.MOD_ID + "-story").resolve("chapter_00.json");
        if (Files.exists(file)) {
            report.check("config 에 0장이 없음", false);
            return report.finish("프롤로그 한 바퀴");
        }
        story.reload();

        StoryMode mode = story.mode();
        UUID id = UUID.randomUUID();
        boolean later = false;
        try {
            StoryChapter prologue = story.chapter(0);
            report.check("초안 읽음 — 단계 14(본 월드 2 + 얼음 바다 · 마을 12) · 레버 문 · 덤 상자", prologue != null && prologue.steps().size() == 14
                    && prologue.leverPairs().size() == 1 && prologue.bonuses().size() == 1);
            if (prologue == null) {
                return report.finish("프롤로그 한 바퀴");
            }
            mode.standIn(null);
            Bot outside = new Bot(source.getServer().overworld(), id, "WreckBot");
            story.reset(id);
            // 본 월드 원정 기지(10-31 밤 사용자): 어부 우클릭 = 바로 창(첫 말 없음). 시작하면 본 월드에서 어부(묻기 수락/거절) → 기지 썰매꾼 → 얼음 바다
            StoryChapter.Npc rumor = prologue.npcs().get("rumor");
            StoryChapter.Npc sled = prologue.npcs().get("sled_base");
            StoryChapter.Ask ask = prologue.steps().getFirst().objective().ask();
            report.check("어부 = 바로 창(첫 말 없음) · 첫 단계 「어부와 대화하기」 묻기 4줄 [수락 / 거절] · 둘째 「썰매꾼과 대화하기」 · 셋째에 얼음 바다로",
                    rumor != null && rumor.gate() && ask != null
                    && ask.dialog().size() == 4 && ask.yes().equals("수락") && ask.no().equals("거절") && ask.refuse().size() == 1
                    && prologue.steps().get(0).home() && prologue.steps().get(1).home() && !prologue.steps().get(2).home()
                    && prologue.steps().get(0).objective().text().equals("어부와 대화하기")
                    && prologue.steps().get(1).objective().npc().equals("sled_base")
                    && prologue.steps().get(1).objective().text().equals("썰매꾼과 대화하기")
                    && prologue.steps().get(2).warp() != null && prologue.steps().get(2).dialog().getFirst().speaker().equals("썰매꾼"));
            StoryChapter.Ask go = prologue.steps().get(1).objective().ask();
            report.check("기지 썰매꾼 — 사용자가 준 자리 (-52.5, 71.0, 132.5) yaw -7.5 · \"지금 바로 얼음바다로 이동할까?\" · 거절하면 3분 기다림",
                    sled != null && sled.x() == -52.5 && sled.y() == 71.0 && sled.z() == 132.5 && sled.yaw() == -7.5F && go != null
                    && go.waitSeconds() == 180 && go.refuse().getFirst().text().equals("알겠어, 기다릴게. 3분 안에는 와야 해.")
                    && prologue.steps().get(2).warp().first() && !prologue.steps().get(8).warp().first());
            // 경계(11-01 사용자 — 침몰 배 (-44, -85) 반지름 27, 별지기 (-467, -960) 반지름 40) 안에 그 구간의 자리가 다 들어가나
            StoryChapter.Border ship = prologue.steps().get(2).warp().border();
            StoryChapter.Border village = prologue.steps().get(8).warp().border();
            List<double[]> shipSpots = new java.util.ArrayList<>(List.of(new double[]{prologue.camp().x(), prologue.camp().z()},
                    new double[]{prologue.npcs().get("sled_ice").x(), prologue.npcs().get("sled_ice").z()},
                    new double[]{prologue.places().get("wreck").x(), prologue.places().get("wreck").z()}));
            for (int i = 3; i <= 6; i++) {
                shipSpots.add(new double[]{goal(prologue, i).getX() + 0.5, goal(prologue, i).getZ() + 0.5});
            }
            for (BlockPos each : prologue.leverPairs().getFirst().levers()) {
                shipSpots.add(new double[]{each.getX() + 0.5, each.getZ() + 0.5});
            }
            shipSpots.add(new double[]{prologue.leverPairs().getFirst().door().getX() + 0.5, prologue.leverPairs().getFirst().door().getZ() + 0.5});
            shipSpots.add(new double[]{prologue.bonuses().getFirst().pos().getX() + 0.5, prologue.bonuses().getFirst().pos().getZ() + 0.5});
            List<double[]> villageSpots = List.of(new double[]{prologue.steps().get(8).warp().x(), prologue.steps().get(8).warp().z()},
                    new double[]{prologue.npcs().get("scientist").x(), prologue.npcs().get("scientist").z()},
                    new double[]{goal(prologue, 9).getX() + 0.5, goal(prologue, 9).getZ() + 0.5},
                    new double[]{prologue.breaks().getFirst().pos().getX() + 0.5, prologue.breaks().getFirst().pos().getZ() + 0.5});
            report.check("경계: 침몰 배 (-44, -85) 한 변 54 · 별지기 (-467, -960) 한 변 80 — 그 구간 자리(도착 · 주민 · 조사 · 레버 · 문 · 상자 · 항아리)가 다 안",
                    ship.x() == -44 && ship.z() == -85 && ship.size() == 54 && village.x() == -467 && village.z() == -960 && village.size() == 80
                    && prologue.land().borderX() == -44 && prologue.land().borderZ() == -85 && prologue.land().borderSize() == 54
                    && shipSpots.stream().allMatch(p -> inside(ship, p)) && villageSpots.stream().allMatch(p -> inside(village, p)));
            // 대사 상자 — 봇은 채팅으로 받아서 상자 쪽 보내기는 여기서 따로: 보낸 그대로 읽혀야 한다(어긋나면 접속이 끊긴다)
            kr.servermod.story.StoryDialog.Payload sent = new kr.servermod.story.StoryDialog.Payload(ask.dialog(),
                    List.of("minecraft:fisherman", "", "minecraft:fisherman", "minecraft:fisherman"), List.of("수락", "거절"), 7);
            io.netty.buffer.ByteBuf buf = io.netty.buffer.Unpooled.buffer();
            kr.servermod.story.StoryDialog.Payload.CODEC.encode(buf, sent);
            kr.servermod.story.StoryDialog.Payload back = kr.servermod.story.StoryDialog.Payload.CODEC.decode(buf);
            kr.servermod.story.StoryDialog.Answer answer = new kr.servermod.story.StoryDialog.Answer(1);
            io.netty.buffer.ByteBuf answerBuf = io.netty.buffer.Unpooled.buffer();
            kr.servermod.story.StoryDialog.Answer.CODEC.encode(answerBuf, answer);
            report.check("대사 상자 보내기 — 대사 · 얼굴 · 고르는 단추 그대로 읽힘 · 고른 것도", back.equals(sent) && buf.readableBytes() == 0
                    && kr.servermod.story.StoryDialog.Answer.CODEC.decode(answerBuf).equals(answer));
            buf.release();
            answerBuf.release();
            // 원정 창 — 장 선택 목록이 붙은 뒤에도 보낸 그대로 읽혀야 한다(진짜 이 사람 창 내용으로)
            kr.servermod.story.StoryWindow.Payload window = kr.servermod.story.StoryWindow.payload(outside, 1,
                    kr.servermod.story.StoryWindow.GATE, true, "", false);
            io.netty.buffer.ByteBuf windowBuf = io.netty.buffer.Unpooled.buffer();
            kr.servermod.story.StoryWindow.Payload.CODEC.encode(windowBuf, window);
            kr.servermod.story.StoryWindow.Payload windowBack = kr.servermod.story.StoryWindow.Payload.CODEC.decode(windowBuf);
            // 프롤로그는 열린 날(11-01)부터 지금 할 장, 그 전엔 안 열림
            int expected = story.isOpen(prologue) ? kr.servermod.story.StoryWindow.ChapterEntry.NOW
                    : kr.servermod.story.StoryWindow.ChapterEntry.LOCKED;
            report.check("원정 창 보내기 — 장 선택 목록(프롤로그 = 지금 할 장 · 열리기 전엔 잠김)까지 그대로 읽힘 — "
                    + window.chapters(), windowBack.equals(window) && windowBuf.readableBytes() == 0 && !window.chapters().isEmpty()
                    && window.chapters().getFirst().state() == expected);
            windowBuf.release();
            outside.setGameMode(GameType.SURVIVAL);
            mode.standIn(outside);
            story.unlockForTest(id);
            // 시작 전엔 기지 썰매꾼이 말만 — 판 없이 넘어가면 갈 곳이 없다
            story.talk(outside, "sled_base");
            boolean idle = story.step(id, 0) == -1;

            // ---- 거절: 거절 대사 · 스토리 모드 끝(본 월드 그 자리 · 원래 게임 모드) · 처음부터
            StoryMode.Run refused = mode.enter(List.of(outside), 0, Difficulty.NORMAL, false);
            int teleportsBefore = outside.teleports.size();
            report.check("시작 — 판 월드로 안 가고 본 월드에서 「어부와 대화하기」 · 모험 모드 (" + story.step(id, 0) + ")", idle && refused != null
                    && StoryMode.active(outside) && story.step(id, 0) == 0 && outside.gameMode() == GameType.ADVENTURE);
            String startBar = hud(id);
            story.talk(outside, "sled_base");
            boolean early = story.step(id, 0) == 0;
            story.answer(outside, 0); // 묻지도 않았는데 온 대답은 버린다
            boolean stray = story.step(id, 0) == 0;
            story.talk(outside, "rumor");
            story.answer(outside, 1);
            report.check("어부 묻기 → 거절: 스토리 모드 끝 · 그 자리 그대로 · 서바이벌 · 진행 처음으로", early && stray && !StoryMode.active(outside)
                    && outside.gameMode() == GameType.SURVIVAL && outside.teleports.size() == teleportsBefore && story.step(id, 0) == -1);
            // 위쪽 막대 하나를 퀘스트와 같이 씀(11-01 사용자) — 스토리 모드 동안 원정 목표, 끝나면 퀘스트로(없으면 숨김)
            report.check("위쪽 막대: 시작하면 「프롤로그 · 어부와 대화하기」 → 끝나면 숨김 (" + startBar + " → " + hud(id) + ")",
                    startBar != null && startBar.startsWith(prologue.label() + " · ") && startBar.contains("어부") && hud(id) == null);

            // ---- 수락: 어부 → 기지 썰매꾼 → 얼음 바다 캠프
            StoryMode.Run run = mode.enter(List.of(outside), 0, Difficulty.NORMAL, false);
            report.check("판 들어감", run != null);
            if (run == null) {
                return report.finish("프롤로그 한 바퀴");
            }
            story.talk(outside, "rumor");
            story.answer(outside, 0);
            boolean accepted = story.step(id, 0) == 1 && StoryMode.active(outside);
            // 썰매꾼 거절 → 3분 기다림(스토리 모드 그대로) → 지나면 끝(진행은 남음) → 다시 시작하면 썰매꾼부터
            int beforeSled = outside.teleports.size();
            story.talk(outside, "sled_base");
            story.answer(outside, 1);
            boolean waits = StoryMode.active(outside) && story.step(id, 0) == 1 && outside.teleports.size() == beforeSled;
            story.expireWaitForTest(id);
            report.check("썰매꾼 거절 → 기다림(그대로) → 3분 지나면 스토리 모드 끝 · 진행 남음", waits && !StoryMode.active(outside)
                    && story.step(id, 0) == 1 && outside.gameMode() == GameType.SURVIVAL);
            run = mode.enter(List.of(outside), 0, Difficulty.NORMAL, false);
            story.talk(outside, "sled_base");
            story.answer(outside, 0);
            Vec3 camp = outside.teleports.isEmpty() ? Vec3.ZERO : outside.teleports.getLast().position();
            report.check("수락 → 「썰매꾼과 대화하기」 → 썰매꾼 수락하면 얼음 바다 캠프로", accepted && run != null && story.step(id, 0) == 2
                    && camp.distanceToSqr(-61.5, 63, -85.5) < 0.01 && outside.teleports.getLast().newLevel() == run.level());
            String campBar = hud(id);
            report.check("위쪽 막대: 단계가 바뀌면 그 목표로 (" + campBar + ")", campBar != null
                    && campBar.endsWith(prologue.steps().get(2).objective().text()));
            ServerLevel land = run.level();
            Bot bot = new Bot(land, id, "WreckBot");
            mode.standIn(bot);
            report.check("얼음 위 캠프 — 발밑이 얼음 · 경계 침몰 배 (-44, -85) 반지름 27", land.getBlockState(BlockPos.containing(-61.5, 62, -85.5)).is(Blocks.ICE)
                    && land.getWorldBorder().getSize() == 54 && land.getWorldBorder().getCenterX() == -44
                    && land.getWorldBorder().getCenterZ() == -85);
            // 싸움 없는 장 — 판 월드만 평화로움(원본 땅에 저장된 몬스터도 사라짐), 본 월드는 그대로
            report.check("몬스터 없음 — 판 월드만 평화로움", land.getDifficulty() == net.minecraft.world.Difficulty.PEACEFUL
                    && source.getServer().overworld().getDifficulty() != net.minecraft.world.Difficulty.PEACEFUL);

            // ---- 장 파일 자리마다 블록이 맞나
            StoryChapter.LeverPair pair = prologue.leverPairs().getFirst();
            // 화물칸 문 앞뒤에 압력판이 있으면 혼자서도 열린다(물에 쓸려 나가기 전까지) — 물이어야 한다
            report.check("화물칸 철문(앞뒤는 물) · 덤 상자 · 선장실 철문 · 상자 · 이름판", is(land, pair.door(), Blocks.IRON_DOOR)
                    && is(land, pair.door().north(), Blocks.WATER) && is(land, pair.door().south(), Blocks.WATER)
                    && is(land, prologue.bonuses().getFirst().pos(), Blocks.CHEST)
                    && is(land, goal(prologue, 5), Blocks.IRON_DOOR) && is(land, goal(prologue, 6), Blocks.CHEST)
                    && land.getBlockState(goal(prologue, 3)).is(Blocks.DARK_OAK_WALL_SIGN));
            report.check("마을: 지도 탁자 · 창고 항아리 · 모닥불 옆 켈프", is(land, goal(prologue, 9), Blocks.CARTOGRAPHY_TABLE)
                    && is(land, new BlockPos(-450, 64, -954), Blocks.DECORATED_POT) && is(land, new BlockPos(-443, 63, -962), Blocks.CAMPFIRE)
                    && land.getBlockState(new BlockPos(-442, 62, -962)).is(Blocks.KELP));

            // ---- 얼음 밑 난파선
            StoryChapter.Place wreck = prologue.places().get("wreck");
            bot.snapTo(wreck.x(), wreck.y(), wreck.z(), 0, 0);
            story.checkGo(bot);
            report.check("난파선까지 내려감 → 이름판 단계", story.step(id, 0) == 3);
            useBlock(bot, land, goal(prologue, 3));
            report.check("이름판 → 선원 단계", story.step(id, 0) == 4);

            forceShip(land, true);
            SelfTest.later(40, () -> {
                boolean next = false;
                try {
                    rest(report, story, prologue, land, bot, id);
                    next = multi(report, story, prologue, source, file, id);
                } catch (RuntimeException e) {
                    ServerMod.LOGGER.error("[selftest] 프롤로그 한 바퀴 뒷부분이 멈췄습니다", e);
                    report.check("뒷부분이 도중에 멈춤 — " + e, false);
                } finally {
                    forceShip(land, false);
                    if (!next) {
                        cleanUp(story, file, id);
                        report.finish("프롤로그 한 바퀴");
                    }
                }
            });
            later = true;
            return 1;
        } finally {
            if (!later) {
                cleanUp(story, file, id);
            }
        }
    }

    /** 배 둘레 청크를 붙잡거나 놓음 — 갑옷 거치대 · 물속 레버 같은 엔티티는 붙잡힌 청크라야 찾아진다. */
    private static void forceShip(ServerLevel land, boolean forced) {
        for (int cz = -7; cz <= -5; cz++) {
            land.setChunkForced(-3, cz, forced);
        }
    }

    private static void cleanUp(StoryManager story, Path file, UUID... ids) {
        story.mode().standIn(null);
        for (UUID id : ids) {
            story.reset(id);
        }
        try {
            Files.deleteIfExists(file);
        } catch (java.io.IOException e) {
            ServerMod.LOGGER.error("[selftest] 시험 0장을 못 지웠습니다", e);
        }
        story.reload();
    }

    private static void rest(Report report, StoryManager story, StoryChapter prologue, ServerLevel land, Bot bot, UUID id) {

        StoryMode mode = story.mode();
        StoryChapter.LeverPair pair = prologue.leverPairs().getFirst();
        BlockPos sailor = goal(prologue, 4);
        List<ArmorStand> stands = land.getEntitiesOfClass(ArmorStand.class, new AABB(sailor).inflate(1));
        InteractionResult used = stands.isEmpty() ? InteractionResult.PASS
                : UseEntityCallback.EVENT.invoker().interact(bot, land, InteractionHand.MAIN_HAND, stands.getFirst(), null);
        report.check("얼어붙은 선원(갑옷 거치대가 그 자리에 있음) → 녹슨 열쇠", !stands.isEmpty() && used == InteractionResult.SUCCESS
                && story.step(id, 0) == 5 && count(bot, ModItems.RUSTY_KEY) == 1);

        BlockPos cabin = goal(prologue, 5);
        useBlock(bot, land, cabin.above());
        report.check("열쇠로 선장실 철문 → 열림", story.step(id, 0) == 6 && land.getBlockState(cabin).getValue(DoorBlock.OPEN)
                && count(bot, ModItems.RUSTY_KEY) == 0);
        useBlock(bot, land, goal(prologue, 6));
        report.check("선장실 상자 → 지도 · 일기장", story.step(id, 0) == 7 && count(bot, ModItems.STORY_MAP) == 1
                && count(bot, ModItems.STORY_DIARY) == 1);

        // 물속 레버 — 진짜 레버 블록은 물에 쓸려 나가서 레버 모양 표시 + 상호작용 상자. 혼자 판은 하나만(10-31 사용자) — 둘째는 치운다
        story.soloLevers();
        List<Interaction> boxes = boxes(land, pair);
        BlockPos second = pair.levers().get(1);
        report.check("혼자 판: 물속 레버 하나만 남음 — 레버 모양 표시(칸에 딱 맞게) · 누르는 상자, 둘째 자리는 비움 (" + boxes.size() + ")",
                boxes.size() == 1 && boxes.getFirst().blockPosition().equals(pair.levers().getFirst())
                && StoryManager.leverLook(land, pair.levers().getFirst(), false) && cornered(land, pair.levers().getFirst())
                && !StoryManager.leverLook(land, second, false));
        InteractionResult pulled = boxes.isEmpty() ? InteractionResult.PASS : press(bot, land, boxes.getFirst());
        report.check("혼자 판: 남은 레버 하나 당기면 화물칸 문이 열림", pulled == InteractionResult.SUCCESS
                && land.getBlockState(pair.door()).getValue(DoorBlock.OPEN) && lit(land, pair.levers().getFirst()));

        // ---- 지도 펼침 → 마을로
        story.onRead(bot, ModItems.STORY_MAP);
        Vec3 arrived = bot.teleports.getLast().position();
        report.check("지도 펼침 → 마을로 · 경계 옮김(별지기 (-467, -960) 반지름 40)", story.step(id, 0) == 8
                && arrived.distanceToSqr(-482.5, 63, -935.5) < 0.01 && land.getWorldBorder().getSize() == 80 && land.getWorldBorder().getCenterX() == -467
                && land.getWorldBorder().getCenterZ() == -960);
        report.check("마을 도착 자리 발밑이 땅", !land.getBlockState(BlockPos.containing(arrived).below()).isAir()
                && land.getBlockState(BlockPos.containing(arrived)).getCollisionShape(land, BlockPos.containing(arrived)).isEmpty());

        story.talk(bot, "scientist");
        report.check("박사에게 말 걸기 → 지도 탁자 단계", story.step(id, 0) == 9);
        useBlock(bot, land, goal(prologue, 9));
        report.check("지도 탁자 → 채집 가위", story.step(id, 0) == 10 && count(bot, ModItems.HARVEST_SHEARS) == 1);

        bot.getInventory().add(new ItemStack(Items.DRIED_KELP, 4));
        story.talk(bot, "scientist");
        report.check("말린 해초 4 → 등불 기름 단계", story.step(id, 0) == 11 && count(bot, Items.DRIED_KELP) == 0);

        // 등불 기름은 그 항아리 하나에만(10-31 밤 사용자) — 다른 자리 항아리는 빈 채로 깨진다
        BlockPos other = new BlockPos(-450, 67, -954);
        land.setBlockAndUpdate(other, Blocks.DECORATED_POT.defaultBlockState());
        // 채집 가위를 든 채 항아리를 누르면 바닐라대로 가위가 항아리에 들어가고, 항아리는 드롭 없이 깨져 가위가 사라졌다(11-01 1일차)
        ItemStack held = bot.getMainHandItem();
        bot.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.HARVEST_SHEARS));
        InteractionResult potted = UseBlockCallback.EVENT.invoker().interact(bot, land, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(other), Direction.UP, other, false));
        bot.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        InteractionResult emptyHand = UseBlockCallback.EVENT.invoker().interact(bot, land, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(other), Direction.UP, other, false));
        bot.setItemInHand(InteractionHand.MAIN_HAND, held);
        report.check("채집 가위를 든 채 항아리 누르기 — 막힘(" + potted + ", 넣지 못함) · 빈손은 그대로(" + emptyHand + ", 흔들리기)",
                potted == InteractionResult.FAIL && emptyHand == InteractionResult.PASS);
        PlayerBlockBreakEvents.BEFORE.invoker().beforeBlockBreak(land, bot, other, land.getBlockState(other), land.getBlockEntity(other));
        report.check("다른 항아리 깨기 → 빈 항아리(기름 없음 · 깨짐)", count(bot, ModItems.LAMP_OIL) == 0 && land.getBlockState(other).isAir());
        BlockPos pot = new BlockPos(-450, 64, -954);
        BlockState potState = land.getBlockState(pot);
        PlayerBlockBreakEvents.BEFORE.invoker().beforeBlockBreak(land, bot, pot, potState, land.getBlockEntity(pot));
        report.check("창고 항아리 깨기 → 등불 기름", count(bot, ModItems.LAMP_OIL) == 1);
        bot.snapTo(-446.5, 64, -960.5, 0, 0); // 박사 집 안(박사 옆)
        // 시험 봇은 청크를 안 불러온다 — 창밖 자리 청크를 붙잡아 둔다(진짜 사람은 32칸 앞이라 늘 불려 있다)
        land.setChunkForced(Math.floorDiv(-456, 16), Math.floorDiv(-993, 16), true);
        story.talk(bot, "scientist");
        report.check("기름 → 원정 권함 단계 · 단서 1 풀림", story.step(id, 0) == 12 && story.unlockedClues(id).contains(1));

        // ---- 창문 너머(11-01 사용자): 창밖에 망원경 든 검은 두건 → 문을 열면 사라짐 → 밖에서 그쪽을 보면 박사 대사
        StoryChapter.Watcher spot = prologue.watcher();
        List<net.minecraft.world.entity.decoration.Mannequin> figures = story.watchersForTest();
        boolean indoors = !land.canSeeSky(BlockPos.containing(bot.getEyePosition()));
        int standing = figures.size();
        report.check("창밖 (-455.5, 63, -992.5)에 망원경 든 검은 두건(스킨)이 섬 · 집 안이라 그대로 (집 안 " + indoors + ", 서 있음 " + standing
                        + (figures.isEmpty() ? "" : ", 자리 " + figures.getFirst().position() + ", 손 " + figures.getFirst().getMainHandItem() + ", 방향 "
                        + figures.getFirst().getYRot()) + ", 청크 " + land.isLoaded(BlockPos.containing(spot.x(), spot.y(), spot.z())) + ")",
                standing == 1 && figures.getFirst().position().distanceToSqr(spot.x(), spot.y(), spot.z()) < 0.01
                && figures.getFirst().getMainHandItem().is(Items.SPYGLASS)
                && figures.getFirst().getProfile().skinPatch().body().map(t -> t.id().toString()).orElse("")
                        .equals("log_servermod:entity/story/hood")
                && Math.abs(figures.getFirst().getYRot() - spot.yaw()) < 0.01 && spot.seconds() == 3 && indoors);
        BlockPos door = null;
        for (BlockPos each : BlockPos.betweenClosed(new BlockPos(-454, 61, -968), new BlockPos(-438, 67, -952))) {
            if (land.getBlockState(each).getBlock() instanceof DoorBlock && !land.getBlockState(each).getValue(DoorBlock.OPEN)) {
                door = each.immutable();
                break;
            }
        }
        if (door != null) {
            land.setBlock(door, land.getBlockState(door).setValue(DoorBlock.OPEN, true), 10);
        }
        report.check("박사 집 문을 열면 창밖 사람이 사라짐 (문 " + door + ")", door != null && story.watchersForTest().isEmpty()
                && !figures.isEmpty() && figures.getFirst().isRemoved());
        // 집과 창밖 자리 사이에서 하늘이 보이는 곳(나무 밑 아님)
        double ox = spot.x();
        double oz = spot.z() + 6;
        int oy = 0;
        for (int dz = 6; dz <= 24; dz++) {
            int x = (int) Math.floor(spot.x());
            int z = (int) Math.floor(spot.z()) + dz;
            int y = land.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, x, z);
            if (land.canSeeSky(new BlockPos(x, y + 1, z))) {
                oz = z + 0.5;
                oy = y;
                break;
            }
        }
        float toward = (float) Math.toDegrees(Math.atan2(-(spot.x() - ox), spot.z() - oz));
        bot.snapTo(ox, oy, oz, toward + 180, 0);
        story.checkGo(bot);
        boolean away = story.step(id, 0) == 12;
        bot.snapTo(ox, oy, oz, toward, 0);
        boolean looking = kr.servermod.story.StoryManager.looksAt(bot, prologue.steps().get(12).objective().pos());
        story.checkGo(bot);
        report.check("밖에서 다른 쪽을 보면 그대로 · 그쪽을 보면 → 박사 대사 단계(「지도에서 풀린 단서 확인하기」) (밖 "
                        + land.canSeeSky(BlockPos.containing(bot.getEyePosition())) + ", 바라봄 " + looking + ", 방향 " + bot.getYRot() + " / "
                        + bot.getViewVector(1F) + ", 자리 " + ox + " " + oy + " " + oz + ", " + story.step(id, 0) + ")",
                away && story.step(id, 0) == 13 && prologue.steps().get(13).dialog().getFirst().text().startsWith("왜 그러나, 자네?"));

        story.onRead(bot, ModItems.STORY_MAP);
        report.check("지도에서 단서 확인 → 프롤로그 끝 · 망원경 · 가위 걷음 · 지도 · 일기장 남음", story.done(id, 0)
                && count(bot, Items.SPYGLASS) == 1 && count(bot, ModItems.HARVEST_SHEARS) == 0
                && count(bot, ModItems.STORY_MAP) == 1 && count(bot, ModItems.STORY_DIARY) == 1);
        String doneBar = hud(id);
        if (StoryMode.active(bot)) {
            mode.exit(bot, StoryMode.Reason.DONE);
        }
        report.check("위쪽 막대: 장을 끝내면 「✔ 끝」 → 본 월드로 나오면 숨김 (" + doneBar + ")", doneBar != null && doneBar.endsWith("✔ 끝")
                && hud(id) == null);
    }

    private static boolean inside(StoryChapter.Border border, double[] at) {
        double half = border.size() / 2;
        return Math.abs(at[0] - border.x()) < half && Math.abs(at[1] - border.z()) < half;
    }

    private static String hud(UUID id) {
        kr.servermod.quest.QuestManager quests = kr.servermod.quest.QuestManager.instance();
        return quests == null ? "퀘스트 없음" : quests.hudForTest(id);
    }

    /**
     * 두 사람 판 — 물속 레버 상자를 한 사람이 둘 다 누르면 안 열리고 젖힌 레버는 window 뒤에 제자리로, 서로 다른 두 사람이 같이
     * 누르면 화물칸이 열리고 둘 다 젖힌 채로 남는다. 뒤(청크 붙잡고 기다리기)를 맡았으면 true — 그때는 끝나고 직접 정리한다.
     */
    private static boolean multi(Report report, StoryManager story, StoryChapter prologue, CommandSourceStack source, Path file, UUID solo) {

        StoryMode mode = story.mode();
        StoryChapter.LeverPair pair = prologue.leverPairs().getFirst();
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        mode.standIn(null);
        Bot outA = new Bot(source.getServer().overworld(), a, "WreckPal");
        Bot outB = new Bot(source.getServer().overworld(), b, "WreckTri");
        mode.standIn(outA);
        mode.standIn(outB);
        StoryMode.Run run = mode.enter(List.of(outA, outB), 0, Difficulty.NORMAL, true);
        report.check("두 사람 멀티 판", run != null && run.multi);
        if (run == null) {
            cleanUp(story, file, solo, a, b);
            report.finish("프롤로그 한 바퀴");
            return true;
        }
        story.talk(outA, "rumor");
        story.answer(outA, 0);
        boolean both = story.step(a, 0) == 1 && story.step(b, 0) == 1;
        story.talk(outB, "sled_base");
        story.answer(outB, 0);
        report.check("멀티: 한 사람이 어부 수락 · 다른 사람이 썰매꾼 → 둘 다 얼음 바다 단계", both && story.step(a, 0) == 2 && story.step(b, 0) == 2);
        ServerLevel land = run.level();
        Bot pa = new Bot(land, a, "WreckPal");
        Bot pb = new Bot(land, b, "WreckTri");
        mode.standIn(pa);
        mode.standIn(pb);
        forceShip(land, true);
        Runnable done = () -> {
            for (Bot each : List.of(pa, pb)) {
                if (StoryMode.active(each)) {
                    mode.exit(each, StoryMode.Reason.LEFT);
                }
            }
            forceShip(land, false);
            cleanUp(story, file, solo, a, b);
            report.finish("프롤로그 한 바퀴");
        };
        SelfTest.later(40, () -> {
            boolean next = false;
            try {
                List<Interaction> boxes = boxes(land, pair);
                BlockPos leverA = pair.levers().getFirst();
                BlockPos leverB = pair.levers().get(1);
                report.check("멀티 판에도 물속 레버 상자 둘", boxes.size() == 2);
                if (boxes.size() == 2) {
                    press(pa, land, boxes.get(1));
                    boolean flipped = lit(land, leverB);
                    press(pa, land, boxes.getFirst());
                    report.check("멀티: 상자 누르면 레버가 젖혀짐 · 한 사람이 둘 다 당기면 안 열림", flipped && lit(land, leverA)
                            && !land.getBlockState(pair.door()).getValue(DoorBlock.OPEN));
                    SelfTest.later(pair.window() + 20, () -> {
                        try {
                            report.check("혼자 젖힌 레버는 잠시 뒤 제자리로", !lit(land, leverA) && !lit(land, leverB));
                            press(pa, land, boxes.getFirst());
                            press(pb, land, boxes.get(1));
                            report.check("서로 다른 두 사람이 같이 당기면 화물칸 열림 · 둘 다 젖힌 채로",
                                    land.getBlockState(pair.door()).getValue(DoorBlock.OPEN) && lit(land, leverA) && lit(land, leverB));
                        } finally {
                            done.run();
                        }
                    });
                    next = true;
                }
            } finally {
                if (!next) {
                    done.run();
                }
            }
        });
        return true;
    }

    /** 장 파일의 레버 자리마다 선 상호작용 상자(레버 차례대로). */
    private static List<Interaction> boxes(ServerLevel land, StoryChapter.LeverPair pair) {
        return pair.levers().stream()
                .flatMap(p -> land.getEntitiesOfClass(Interaction.class, new AABB(p)).stream().filter(e -> e.blockPosition().equals(p)))
                .toList();
    }

    private static InteractionResult press(Bot bot, ServerLevel land, Interaction box) {
        return UseEntityCallback.EVENT.invoker().interact(bot, land, InteractionHand.MAIN_HAND, box, null);
    }

    /**
     * 그 칸의 레버 모양 표시가 칸 모서리에 정확히 섰나 — 정수 좌표로 summon 하면 x · z 가 반 칸 밀려 레버가 벽에 박혀 보였다(10-30).
     */
    private static boolean cornered(ServerLevel land, BlockPos pos) {
        return land.getEntitiesOfClass(Display.BlockDisplay.class, new AABB(pos).inflate(0.5)).stream()
                .filter(look -> look.blockPosition().equals(pos))
                .allMatch(look -> look.getX() == pos.getX() && look.getY() == pos.getY() && look.getZ() == pos.getZ());
    }

    /** 그 칸의 레버 모양 표시가 젖혀져 있나. */
    private static boolean lit(ServerLevel land, BlockPos pos) {
        return land.getEntitiesOfClass(Display.BlockDisplay.class, new AABB(pos).inflate(0.5)).stream()
                .filter(look -> look.blockPosition().equals(pos))
                .map(look -> ((BlockDisplayAccessor) look).servermod$getBlockState())
                .anyMatch(state -> state.hasProperty(BlockStateProperties.POWERED) && state.getValue(BlockStateProperties.POWERED));
    }

    private static BlockPos goal(StoryChapter chapter, int step) {
        return chapter.steps().get(step).objective().pos();
    }

    private static boolean is(ServerLevel level, BlockPos pos, net.minecraft.world.level.block.Block block) {
        return level.getBlockState(pos).is(block);
    }

    private static void useBlock(Bot bot, ServerLevel level, BlockPos pos) {
        UseBlockCallback.EVENT.invoker().interact(bot, level, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false));
    }

    private static int count(Bot bot, Item item) {
        int total = 0;
        for (int i = 0; i < bot.getInventory().getContainerSize(); i++) {
            if (bot.getInventory().getItem(i).is(item)) {
                total += bot.getInventory().getItem(i).getCount();
            }
        }
        return total;
    }
}
