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
            report.check("초안 읽음 — 단계 11 · 레버 문 · 덤 상자", prologue != null && prologue.steps().size() == 11
                    && prologue.leverPairs().size() == 1 && prologue.bonuses().size() == 1);
            if (prologue == null) {
                return report.finish("프롤로그 한 바퀴");
            }
            mode.standIn(null);
            Bot outside = new Bot(source.getServer().overworld(), id, "WreckBot");
            story.reset(id);
            // 본 월드 원정 기지 앞 어부 — 처음엔 소문만(창이 채팅을 가려서), 다시 말 걸면 창
            StoryChapter.Npc rumor = prologue.npcs().get("rumor");
            boolean heard = rumor != null && story.gateDialog(outside, rumor);
            report.check("소문 많은 어부 — 처음엔 소문 3줄 · 다음부터 창 · 도착하면 썰매꾼 한마디", heard && rumor.gate()
                    && rumor.dialog().size() == 3 && !story.gateDialog(outside, rumor)
                    && prologue.steps().getFirst().dialog().getFirst().speaker().equals("썰매꾼"));
            // 대사 상자 — 봇은 채팅으로 받아서 상자 쪽 보내기는 여기서 따로: 보낸 그대로 읽혀야 한다(어긋나면 접속이 끊긴다)
            kr.servermod.story.StoryDialog.Payload sent = new kr.servermod.story.StoryDialog.Payload(rumor.dialog(),
                    List.of("minecraft:fisherman", "", "minecraft:fisherman"));
            io.netty.buffer.ByteBuf buf = io.netty.buffer.Unpooled.buffer();
            kr.servermod.story.StoryDialog.Payload.CODEC.encode(buf, sent);
            kr.servermod.story.StoryDialog.Payload back = kr.servermod.story.StoryDialog.Payload.CODEC.decode(buf);
            report.check("대사 상자 보내기 — 대사 · 얼굴 그대로 읽힘", back.equals(sent) && buf.readableBytes() == 0);
            buf.release();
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
            StoryMode.Run run = mode.enter(List.of(outside), 0, Difficulty.NORMAL, false);
            report.check("판 들어감", run != null);
            if (run == null) {
                return report.finish("프롤로그 한 바퀴");
            }
            ServerLevel land = run.level();
            Bot bot = new Bot(land, id, "WreckBot");
            mode.standIn(bot);
            report.check("얼음 위 캠프 — 발밑이 얼음 · 경계 300", land.getBlockState(BlockPos.containing(-61.5, 62, -85.5)).is(Blocks.ICE)
                    && land.getWorldBorder().getSize() == 300);
            // 싸움 없는 장 — 판 월드만 평화로움(원본 땅에 저장된 몬스터도 사라짐), 본 월드는 그대로
            report.check("몬스터 없음 — 판 월드만 평화로움", land.getDifficulty() == net.minecraft.world.Difficulty.PEACEFUL
                    && source.getServer().overworld().getDifficulty() != net.minecraft.world.Difficulty.PEACEFUL);

            // ---- 장 파일 자리마다 블록이 맞나
            StoryChapter.LeverPair pair = prologue.leverPairs().getFirst();
            // 화물칸 문 앞뒤에 압력판이 있으면 혼자서도 열린다(물에 쓸려 나가기 전까지) — 물이어야 한다
            report.check("화물칸 철문(앞뒤는 물) · 덤 상자 · 선장실 철문 · 상자 · 이름판", is(land, pair.door(), Blocks.IRON_DOOR)
                    && is(land, pair.door().north(), Blocks.WATER) && is(land, pair.door().south(), Blocks.WATER)
                    && is(land, prologue.bonuses().getFirst().pos(), Blocks.CHEST)
                    && is(land, goal(prologue, 3), Blocks.IRON_DOOR) && is(land, goal(prologue, 4), Blocks.CHEST)
                    && land.getBlockState(goal(prologue, 1)).is(Blocks.DARK_OAK_WALL_SIGN));
            report.check("마을: 지도 탁자 · 창고 항아리 · 모닥불 옆 켈프", is(land, goal(prologue, 7), Blocks.CARTOGRAPHY_TABLE)
                    && is(land, new BlockPos(-450, 64, -954), Blocks.DECORATED_POT) && is(land, new BlockPos(-443, 63, -962), Blocks.CAMPFIRE)
                    && land.getBlockState(new BlockPos(-442, 62, -962)).is(Blocks.KELP));

            // ---- 얼음 밑 난파선
            StoryChapter.Place wreck = prologue.places().get("wreck");
            bot.snapTo(wreck.x(), wreck.y(), wreck.z(), 0, 0);
            story.checkGo(bot);
            report.check("난파선까지 내려감 → 이름판 단계", story.step(id, 0) == 1);
            useBlock(bot, land, goal(prologue, 1));
            report.check("이름판 → 선원 단계", story.step(id, 0) == 2);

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
        BlockPos sailor = goal(prologue, 2);
        List<ArmorStand> stands = land.getEntitiesOfClass(ArmorStand.class, new AABB(sailor).inflate(1));
        InteractionResult used = stands.isEmpty() ? InteractionResult.PASS
                : UseEntityCallback.EVENT.invoker().interact(bot, land, InteractionHand.MAIN_HAND, stands.getFirst(), null);
        report.check("얼어붙은 선원(갑옷 거치대가 그 자리에 있음) → 녹슨 열쇠", !stands.isEmpty() && used == InteractionResult.SUCCESS
                && story.step(id, 0) == 3 && count(bot, ModItems.RUSTY_KEY) == 1);

        BlockPos cabin = goal(prologue, 3);
        useBlock(bot, land, cabin.above());
        report.check("열쇠로 선장실 철문 → 열림", story.step(id, 0) == 4 && land.getBlockState(cabin).getValue(DoorBlock.OPEN)
                && count(bot, ModItems.RUSTY_KEY) == 0);
        useBlock(bot, land, goal(prologue, 4));
        report.check("선장실 상자 → 지도 · 일기장", story.step(id, 0) == 5 && count(bot, ModItems.STORY_MAP) == 1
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
        report.check("지도 펼침 → 마을로 · 경계 옮김(-480, -930 · 400)", story.step(id, 0) == 6
                && arrived.distanceToSqr(-482.5, 63, -935.5) < 0.01 && land.getWorldBorder().getSize() == 400
                && land.getWorldBorder().getCenterX() == -480);
        report.check("마을 도착 자리 발밑이 땅", !land.getBlockState(BlockPos.containing(arrived).below()).isAir()
                && land.getBlockState(BlockPos.containing(arrived)).getCollisionShape(land, BlockPos.containing(arrived)).isEmpty());

        story.talk(bot, "scientist");
        report.check("박사에게 말 걸기 → 지도 탁자 단계", story.step(id, 0) == 7);
        useBlock(bot, land, goal(prologue, 7));
        report.check("지도 탁자 → 채집 가위", story.step(id, 0) == 8 && count(bot, ModItems.HARVEST_SHEARS) == 1);

        bot.getInventory().add(new ItemStack(Items.DRIED_KELP, 4));
        story.talk(bot, "scientist");
        report.check("말린 해초 4 → 등불 기름 단계", story.step(id, 0) == 9 && count(bot, Items.DRIED_KELP) == 0);

        BlockPos pot = new BlockPos(-450, 64, -954);
        BlockState potState = land.getBlockState(pot);
        PlayerBlockBreakEvents.BEFORE.invoker().beforeBlockBreak(land, bot, pot, potState, land.getBlockEntity(pot));
        report.check("창고 항아리 깨기 → 등불 기름", count(bot, ModItems.LAMP_OIL) == 1);
        story.talk(bot, "scientist");
        report.check("기름 → 마지막 단계 · 단서 1 풀림", story.step(id, 0) == 10 && story.unlockedClues(id).contains(1));

        story.onRead(bot, ModItems.STORY_MAP);
        report.check("지도에서 단서 확인 → 프롤로그 끝 · 망원경 · 가위 걷음 · 지도 · 일기장 남음", story.done(id, 0)
                && count(bot, Items.SPYGLASS) == 1 && count(bot, ModItems.HARVEST_SHEARS) == 0
                && count(bot, ModItems.STORY_MAP) == 1 && count(bot, ModItems.STORY_DIARY) == 1);
        if (StoryMode.active(bot)) {
            mode.exit(bot, StoryMode.Reason.DONE);
        }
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
