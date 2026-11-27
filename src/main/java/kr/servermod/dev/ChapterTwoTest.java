package kr.servermod.dev;

import kr.servermod.ServerMod;
import kr.servermod.coin.CoinManager;
import kr.servermod.dev.SelfTest.Bot;
import kr.servermod.dev.SelfTest.Report;
import kr.servermod.enchant.ModItems;
import kr.servermod.name.TitleCatalog;
import kr.servermod.story.Difficulty;
import kr.servermod.story.Expedition;
import kr.servermod.story.StoryChapter;
import kr.servermod.story.StoryManager;
import kr.servermod.story.StoryMode;
import kr.servermod.story.StoryScene;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * /selftest chapter2 — 진짜 2장 장 파일 한 바퀴(11-24, 아직 배포 안 함). 설산 판을 열어 동굴 · 용암 무대가 파이는지(fills), 소품 · 주민이
 * 땅 위에 서는지, 단계를 처음부터 지나는지, 갈림길 [돌아간다] → 나쁜 결말 → 갈림길로 되돌아오는지, [계속 간다] → 잠든 몹이 서서 다가오면
 * 깨고 웅크리면 안 깨는지, 3번 캠프에서 장이 끝나는지(뒤의 나쁜 결말 단계는 건너뜀) 본다.
 */
final class ChapterTwoTest {

    /** 청크를 붙잡아 둘 곳 — 텐트 · 깃발 캠프 · 비탈 · 동굴 · 용암 무대 · 잠든 몹 길 · 3번 캠프 · 하산길. */
    private static final int[][] CHUNK_AREAS = {{-1622, 1874}, {-1620, 1788}, {-1636, 1764}, {-1655, 1744}, {-1657, 1730},
            {-1651, 1701}, {-1670, 1692}, {-1676, 1682}, {-1689, 1691}, {-1703, 1689}, {-1708, 1694}, {-1716, 1701}, {-1630, 1772},
            {-1623, 1858}, {-1623, 1840}, {-1623, 1822}, {-1619, 1805}}; // 뒤 넷 = 등불 말뚝(11-26)

    private ChapterTwoTest() {
    }

    /**
     * /selftest chapter2trial — 사람이 직접 2장 해 보기(11-25 사용자 "플레이어블로 만들어달라고 1.7.0 테스트처럼", tools/story/chapter2_play.bat).
     * 진행을 지우고 프롤로그 · 1장은 끝낸 것으로 한 뒤 2장을 열어 두고, 어부 앞에 세운다 — 진짜처럼 어부의 원정 창에서 2장을 골라 떠난다.
     * 일기장 · 지도는 끝낸 장에서 거꾸로 세어 판에 들어갈 때 가방에 들어온다.
     */
    static void trial(ServerPlayer who, StoryManager story) {

        try {
            Files.deleteIfExists(FabricLoader.getInstance().getConfigDir().resolve(ServerMod.MOD_ID + "-story").resolve("chapter_02.json"));
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
        StoryFixture.realChapterOne(story); // 시험용 1장을 치우고 다시 읽는다(2장도 같이 다시 읽힘)
        StoryChapter prologue = story.chapter(0);
        StoryChapter.Npc rumor = prologue == null ? null : prologue.npcs().get("rumor");
        if (rumor == null || story.chapter(2) == null) {
            who.sendSystemMessage(net.minecraft.network.chat.Component.literal("2장 파일이나 어부를 못 읽었습니다")
                    .withStyle(net.minecraft.ChatFormatting.RED));
            return;
        }
        StoryFixture.fresh(story, who.getUUID());
        story.finishForTest(who.getUUID(), 1);
        story.forceOpen(2);

        ServerLevel overworld = who.level().getServer().overworld();
        // 개발 월드에는 원정 기지가 없다 — 어부 발밑만 판자 한 칸(프롤로그 시험과 같다)
        BlockPos under = rumor.blockPos().below();
        if (overworld.getBlockState(under).isAir()) {
            overworld.setBlockAndUpdate(under, Blocks.SPRUCE_PLANKS.defaultBlockState());
        }
        story.keepNpcsAndProps();
        who.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        // 어부는 남쪽(+z)을 본다 — 그 앞 3칸에서 북쪽을 보고 선다
        who.teleport(new net.minecraft.world.level.portal.TeleportTransition(overworld, new Vec3(rumor.x(), rumor.y(), rumor.z() + 3),
                Vec3.ZERO, 180F, 0F, net.minecraft.world.level.portal.TeleportTransition.DO_NOTHING));
        ServerMod.LOGGER.info("[selftest] 2장 시험 준비: {} — 프롤로그 · 1장 끝 · 2장 열림 · 어부 앞", who.getName().getString());
        who.sendSystemMessage(net.minecraft.network.chat.Component.literal(
                "2장 시험: 프롤로그와 1장은 끝낸 것으로 하고 2장을 열어 두었습니다. 앞의 어부에게 말을 걸어 원정을 떠나세요.")
                .withStyle(net.minecraft.ChatFormatting.GRAY));
    }

    static int run(CommandSourceStack source, StoryManager story, CoinManager coins) {

        // config 에 고쳐 보던 2장이 있으면 모드 안 진짜 2장보다 먼저 읽힌다 — 치우고 읽는다
        try {
            Files.deleteIfExists(FabricLoader.getInstance().getConfigDir().resolve(ServerMod.MOD_ID + "-story").resolve("chapter_02.json"));
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
        StoryFixture.realChapterOne(story);
        Report report = new Report(source);

        // 직접 해 보기 준비(chapter2trial) — 사람 대신 봇으로: 프롤로그 · 1장 끝, 다음 장 = 2장, 어부 앞
        UUID trialId = UUID.randomUUID();
        Bot trialBot = new Bot(source.getServer().overworld(), trialId, "ChapterTwoTrial");
        coins.createPlayer(trialId, "ChapterTwoTrial");
        trial(trialBot, story);
        StoryChapter.Npc rumor = story.chapter(0) == null ? null : story.chapter(0).npcs().get("rumor");
        StoryChapter next = story.chapterFor(trialBot);
        // 2장은 아직 안 떠난 상태(단계 -1) — 어부의 원정 창에서 떠날 때 0단계가 된다
        report.check("직접 해 보기 준비 — 프롤로그 · 1장 끝 · 다음 장 2장(아직 안 떠남) · 어부 앞 3칸",
                story.done(trialId, 0) && story.done(trialId, 1) && !story.done(trialId, 2) && story.step(trialId, 2) < 0
                        && next != null && next.number() == 2 && rumor != null && !trialBot.teleports.isEmpty()
                        && trialBot.teleports.getLast().position().distanceTo(new Vec3(rumor.x(), rumor.y(), rumor.z() + 3)) < 0.01);

        StoryMode mode = story.mode();
        StoryChapter chapter = story.chapter(2);

        report.check("진짜 2장 읽음 — 3번 캠프 · 16단계 · 11-25 · 설산 땅 · 밤",
                chapter != null && chapter.title().equals("3번 캠프") && chapter.steps().size() == 16
                        && chapter.opens().toString().equals("2026-11-25") && chapter.land() == Expedition.SNOW && chapter.night());
        if (chapter == null) {
            return report.finish("2장 한 바퀴");
        }
        List<StoryChapter.Step> steps = chapter.steps();
        report.check("갈림길 — 10번 고르기 [계속 간다] / [돌아간다] → 13번",
                steps.get(10).objective().ask() != null && steps.get(10).objective().ask().noGoto() == 13
                        && steps.get(10).objective().ask().yes().equals("계속 간다") && steps.get(10).objective().ask().no().equals("돌아간다"));
        report.check("3번 캠프(12) 에서 장 끝 · 나쁜 결말(15)은 10번으로 되돌림 · 14 · 15는 목표 없음",
                steps.get(12).finish() && !steps.get(11).finish() && steps.get(15).flow().backTo() == 10
                        && steps.get(15).flow().backWarp() != null && steps.get(15).warp() != null && steps.get(15).warp().first()
                        && steps.get(14).objective().type().equals("none") && steps.get(15).objective().type().equals("none")
                        && steps.get(14).flow().backTo() < 0);
        report.check("몰래 지나가기(11) — 잠든 몹 6 · 3번 캠프까지", steps.get(11).objective().type().equals("sneak")
                && steps.get(11).flow().sleepers().size() == 6 && "ch2_camp3".equals(steps.get(11).objective().place()));
        boolean storm = true;
        for (int i = 0; i < steps.size(); i++) {
            storm &= steps.get(i).flow().blizzard() == (i >= 4 && i <= 10);
        }
        report.check("눈보라는 비탈(4)부터 갈림길(10)까지", storm);
        report.check("단서 — 상자(8) 7번 얼음 속의 눈 · 갈림길(10) 10번 검은 두건 · 능선(11) 5번 거꾸로 선 횃불",
                steps.get(8).clue() == 7 && steps.get(10).clue() == 10 && steps.get(11).clue() == 5
                        && steps.stream().filter(s -> s.clue() > 0).count() == 3);
        report.check("장면 — 도착 제목 「3번 캠프」 · 나쁜 결말 끝은 END 로 어두운 채 · 장 끝도 END",
                steps.get(0).scenes().getFirst().shots().getFirst().title().equals("3번 캠프")
                        && StoryScene.holds(steps.get(14).scenes()) && StoryScene.holds(steps.get(15).scenes())
                        && steps.get(15).scenes().getLast().shots().getLast().title().equals("END")
                        && StoryScene.holds(chapter.endScenes()) && chapter.endScenes().getLast().shots().getLast().title().equals("END"));
        report.check("낯선 지도 — 상자(8) 보상 · 9번에 펼쳐 보기",
                steps.get(8).reward().items().stream().anyMatch(i -> i.item().equals("log_servermod:story_attack_map"))
                        && steps.get(9).objective().type().equals("read"));
        report.check("끝 보상 잎 4,000 · 칭호 [그림자 걸음]이 원정 칭호에 있음", chapter.endReward().leaves() == 4000
                && "shadow_step".equals(chapter.endReward().title())
                && TitleCatalog.STORY.stream().anyMatch(t -> t.id().equals("shadow_step")));
        report.check("채우기 7 — 동굴(바닥 · 굴길 · 방 · 처마) · 용암 무대(방 · 용암 · 바위턱)", chapter.fills().size() == 7);
        report.check("목소리 대사 그대로 — 「거기 누구 없어요..?」 · 「조금 더 노력하지 그랬어.」",
                chapter.endDialog().stream().anyMatch(l -> l.text().equals("거기 누구 없어요..?"))
                        && steps.get(15).dialog().stream().anyMatch(l -> l.speaker().equals("검은 두건") && l.text().equals("조금 더 노력하지 그랬어.")));

        if (!Expedition.hasTemplate(source.getServer())) {
            return report.finish("2장 한 바퀴");
        }
        story.forceOpen(2);
        mode.standIn(null);

        UUID id = UUID.randomUUID();
        Bot outside = new Bot(source.getServer().overworld(), id, "ChapterTwoBot");
        coins.createPlayer(id, "ChapterTwoBot");
        StoryFixture.fresh(story, id);
        story.finishForTest(id, 1);

        StoryMode.Run run = mode.enter(List.of(outside), 2, Difficulty.NORMAL, false);
        report.check("시작 → 판이 열리고 텐트 앞 캠프로 · 첫 단계", run != null && run.level() != null && story.step(id, 2) == 0
                && !outside.teleports.isEmpty() && outside.teleports.getLast().position().distanceTo(
                new Vec3(chapter.camp().x(), chapter.camp().y(), chapter.camp().z())) < 0.01);
        if (run == null || run.level() == null) {
            return report.finish("2장 한 바퀴");
        }
        ServerLevel snow = run.level();
        force(snow, true);
        SelfTest.later(40, () -> flow(report, story, coins, chapter, run, snow, id));
        return report.finish("2장 한 바퀴(준비)");
    }

    private static void flow(Report report, StoryManager story, CoinManager coins, StoryChapter chapter, StoryMode.Run run,
                             ServerLevel snow, UUID id) {

        StoryMode mode = story.mode();
        long before = coins.getCoins(id);
        Bot climber = new Bot(snow, id, "ChapterTwoBot");
        mode.standIn(climber);
        climber.snapTo(chapter.camp().x(), chapter.camp().y(), chapter.camp().z(), chapter.camp().yaw(), 0);
        SelfTest.online(climber, true);

        // ---- 채우기 · 소품 · 주민 · 구조물
        story.keepNpcsAndProps();
        report.check("동굴이 파임 — 굴길 · 방은 비고 바닥은 돌, 입구 처마",
                snow.getBlockState(new BlockPos(-1650, 161, 1744)).isAir() && snow.getBlockState(new BlockPos(-1658, 164, 1744)).isAir()
                        && snow.getBlockState(new BlockPos(-1658, 159, 1744)).is(Blocks.STONE)
                        && snow.getBlockState(new BlockPos(-1645, 163, 1744)).is(Blocks.SNOW_BLOCK)
                        && !snow.getBlockState(new BlockPos(-1658, 166, 1744)).isAir());
        report.check("용암 무대 — 바닥은 용암 · 두건의 바위턱 · 묶인 자리 발판(안 보이는 블록)",
                snow.getBlockState(new BlockPos(-1658, 142, 1730)).is(Blocks.LAVA)
                        && snow.getBlockState(new BlockPos(-1653, 146, 1730)).is(Blocks.STONE)
                        && snow.getBlockState(new BlockPos(-1657, 146, 1730)).is(Blocks.BARRIER)
                        && snow.getBlockState(new BlockPos(-1657, 147, 1730)).isAir()
                        && snow.getBlockState(new BlockPos(-1657, 150, 1730)).is(Blocks.IRON_CHAIN));
        int props = 0;
        List<String> wrong = new ArrayList<>();
        for (StoryChapter.Prop prop : chapter.props()) {
            BlockState state = snow.getBlockState(prop.pos());
            BlockState under = snow.getBlockState(prop.pos().below());
            boolean hangs = prop.block().equals("barrier") || prop.block().equals("iron_chain");
            if (state.isAir()) {
                wrong.add("빈칸 " + prop.pos().toShortString());
            } else if (!hangs && under.isAir()) {
                wrong.add("공중 " + prop.pos().toShortString() + " " + prop.block());
            } else {
                props++;
            }
        }
        report.check("소품 " + props + "/" + chapter.props().size() + " 이 땅 위에 놓임 " + wrong, wrong.isEmpty());
        report.check("소품 — 텐트 앞 켜진 모닥불 · 동굴의 꺼진 모닥불 · 상자 · 얼음벽 · 3번 캠프의 꺼진 모닥불",
                lit(snow, new BlockPos(-1624, 162, 1869), true) && lit(snow, new BlockPos(-1659, 160, 1744), false)
                        && snow.getBlockState(new BlockPos(-1663, 160, 1747)).is(Blocks.CHEST)
                        && snow.getBlockState(new BlockPos(-1660, 161, 1739)).is(Blocks.BLUE_ICE)
                        && lit(snow, new BlockPos(-1716, 183, 1699), false));
        story.keepNpcsAndProps();
        long shown = snow.getEntities(EntityTypeTest.forClass(Display.ItemDisplay.class),
                d -> d.entityTags().contains(ServerMod.MOD_ID + "_story_model")).size();
        // 11-26 길가 · 캠프 꾸미기(tools/story/ch2_dress.py)로 44개 — 깃발 둘(깃발 캠프 · 3번 캠프)은 깃대 + 천 6조각
        long flags = chapter.models().stream().filter(m -> m.model().equals("flag")).count();
        report.check("3D 구조물 " + chapter.models().size() + "개 = 표시 엔티티 " + shown + "개(깃발 " + flags + " 은 7)",
                chapter.models().size() == 92 && flags == 2 && shown == 92 + flags * 6);
        // 혼잣말(11-27 사용자 "대사마다 혼자 생각하는 걸") — 말하는 사람 "나", 묻는 줄은 늘 마지막(단추가 거기 붙는다)
        long thoughts = chapter.steps().stream().flatMap(s -> s.dialog().stream()).filter(l -> "나".equals(l.speaker())).count()
                + chapter.endDialog().stream().filter(l -> "나".equals(l.speaker())).count()
                + steps(chapter).get(10).objective().ask().dialog().stream().filter(l -> "나".equals(l.speaker())).count();
        report.check("혼잣말 " + thoughts + "줄 · 묻는 줄은 마지막", thoughts >= 25
                && !"나".equals(steps(chapter).get(10).objective().ask().dialog().getLast().speaker()));
        for (StoryChapter.Npc npc : chapter.npcs().values()) {
            BlockPos feet = npc.blockPos();
            report.check("주민 " + npc.id() + " 발밑이 단단하고 머리 위가 비어 있음 (" + feet.toShortString() + ")",
                    snow.getBlockState(feet.below()).isSolid() && !snow.getBlockState(feet).isSolid()
                            && !snow.getBlockState(feet.above()).isSolid());
        }
        report.check("처음엔 텐트의 한겨울 · 썰매꾼만", count(snow, "hw_tent") == 1 && count(snow, "sled_tent") == 1
                && count(snow, "hw_cave") == 0 && count(snow, "hood_lava") == 0);

        // ---- 텐트 — 지도 · 일기장
        story.talk(climber, "hw_tent");
        report.check("한겨울 → 일기장 펼쳐 보기", story.step(id, 2) == 1);
        story.onRead(climber, ModItems.STORY_MAP);
        report.check("지도를 펼쳐선 안 넘어감", story.step(id, 2) == 1);
        story.onRead(climber, ModItems.STORY_DIARY);
        report.check("일기장 → 깃발 캠프로", story.step(id, 2) == 2);

        // ---- 한겨울이 걸어서 앞장섬(11-26) — 텐트 자리에서 나타나 길을 따라 걷는다, 땅 위로
        story.keepNpcsAndProps();
        Mannequin walker = figure(snow, "hw_last2");
        StoryChapter.Npc tentNpc = chapter.npcs().get("hw_tent");
        report.check("깃발 캠프로 — 텐트의 한겨울이 물러나고 같은 자리에서 걷는 한겨울이 섬",
                walker != null && story.walking(walker) && count(snow, "hw_tent") == 0
                        && walker.position().distanceTo(new Vec3(tentNpc.x(), tentNpc.y(), tentNpc.z())) < 1.5);
        if (walker != null) {
            Vec3 from = walker.position();
            climber.snapTo(from.x + 2, from.y, from.z, 0, 0);
            // 출발 전엔 가까이 온 사람을 보며 잠깐 쉰다(11-27 "일기장을 닫자마자 한겨울이 먼저 출발") — 그만큼 더
            for (int i = 0; i < 40 + kr.servermod.story.StoryWalk.START_PAUSE; i++) {
                story.walkTickForTest();
            }
            Vec3 now = walker.position();
            BlockPos under = BlockPos.containing(now.x, now.y - 0.01, now.z);
            report.check("40틱 걸음 — 4칸쯤 앞으로(" + String.format("%.1f", now.distanceTo(from)) + ") · 발밑이 땅 · 다리 사이가 빔",
                    now.distanceTo(from) > 3 && !snow.getBlockState(under).getCollisionShape(snow, under).isEmpty()
                            && snow.getBlockState(BlockPos.containing(now.x, now.y + 1.2, now.z)).getCollisionShape(snow,
                            BlockPos.containing(now.x, now.y + 1.2, now.z)).isEmpty());
            climber.snapTo(from.x + 40, from.y + 30, from.z, 0, 0);
            Vec3 stopped = walker.position();
            for (int i = 0; i < 20; i++) {
                story.walkTickForTest();
            }
            report.check("사람이 멀리 뒤처지면 서서 기다림", walker.position().distanceTo(stopped) < 0.01);
            climber.snapTo(chapter.camp().x(), chapter.camp().y(), chapter.camp().z(), chapter.camp().yaw(), 0);
        }
        // 단계가 바뀔 때 옮기지 않음(11-26 사용자 "계속 시선이 강제 변경되고, 특정 위치로 옮겨지는") — spot 은 다시 들어올 때만
        int moved = climber.teleports.size();
        report.check("3 · 5 · 7 · 11 · 13 단계 자리는 spot(옮기지 않음)", java.util.stream.IntStream.of(3, 5, 7, 11, 13)
                .allMatch(i -> steps(chapter).get(i).warp() != null && steps(chapter).get(i).warp().stay()));
        go(climber, story, chapter, "ch2_last_camp");
        report.check("깃발 캠프 → 서쪽 비탈 길 내기", story.step(id, 2) == 3);
        // 사람이 먼저 깃발에 와도 한겨울은 남은 길을 걸어 깃발에서 멈추고, 아무도 곁에 없으면 기다린다(11-27 "빨간 깃발에서도 한겨울이
        // 멈추지 않고, 먼저 출발해버리는 현상")
        story.keepNpcsAndProps();
        Mannequin trail = figure(snow, "hw_trail");
        StoryChapter.Npc flagNpc = chapter.npcs().get("hw_last2");
        Vec3 flag = new Vec3(flagNpc.x(), flagNpc.y(), flagNpc.z());
        boolean reached = false;
        for (int i = 0; trail != null && i < 900 && !reached; i++) {
            story.walkTickForTest();
            reached = trail.position().distanceTo(flag) < 0.3;
        }
        climber.snapTo(flag.x - 3, flag.y, flag.z + 40, 0, 0); // 깃발 뒤(텐트 쪽) 멀리 — 곁에도 없고 앞서지도 않음
        for (int i = 0; i < 60; i++) {
            story.walkTickForTest();
        }
        boolean waited = trail != null && trail.position().distanceTo(flag) < 0.3;
        climber.snapTo(flag.x + 2, flag.y, flag.z, 0, 0);
        for (int i = 0; i < kr.servermod.story.StoryWalk.START_PAUSE + 30; i++) {
            story.walkTickForTest();
        }
        report.check("깃발에서 멈춤(" + reached + ") · 아무도 곁에 없으면 기다림(" + waited + ") · 사람이 오면 비탈로 출발",
                reached && waited && trail.position().distanceTo(flag) > 2);
        climber.snapTo(flag.x, flag.y, flag.z, 0, 0);
        go(climber, story, chapter, "ch2_trail");
        report.check("비탈 → 눈보라 · 동굴 입구로", story.step(id, 2) == 4);
        story.keepNpcsAndProps();
        report.check("눈보라 단계엔 동굴 앞에 한겨울이 먼저 와 있음", count(snow, "hw_front") == 1 && count(snow, "hw_tent") == 0);
        go(climber, story, chapter, "ch2_cave_front");
        report.check("동굴 입구 → 발자국 살펴보기", story.step(id, 2) == 5);
        click(climber, snow, steps(chapter).get(5).objective().also().get(7));
        report.check("발자국 아무 칸이나 → 동굴 안으로", story.step(id, 2) == 6);
        go(climber, story, chapter, "ch2_cave_in");
        report.check("동굴 안 → 둘러보기(셋)", story.step(id, 2) == 7);
        List<StoryChapter.Spot> spots = steps(chapter).get(7).objective().spots();
        click(climber, snow, spots.get(2).at().get(3));
        click(climber, snow, spots.get(0).at().getFirst());
        report.check("얼음 · 모닥불만 봐선 아직", story.step(id, 2) == 7);
        click(climber, snow, spots.get(1).at().getLast());
        report.check("검은 천까지 셋 다 → 상자 · 단서 7", story.step(id, 2) == 8 && story.unlockedClues(id).contains(7));
        click(climber, snow, steps(chapter).get(8).objective().pos());
        report.check("상자 → 낯선 지도를 받고 펼쳐 보기", story.step(id, 2) == 9 && has(climber, ModItems.STORY_ATTACK_MAP));
        story.onRead(climber, ModItems.STORY_ATTACK_MAP);
        report.check("낯선 지도 → 갈림길 · 단서 10", story.step(id, 2) == 10 && story.unlockedClues(id).contains(10));

        // ---- [돌아간다] — 나쁜 결말 → 갈림길로
        story.talk(climber, "hw_cave");
        story.answer(climber, 1);
        report.check("[돌아간다] → 하산길(13)", story.step(id, 2) == 13 && !story.done(id, 2));
        report.check("깃발 캠프부터 하산길까지 한 번도 순간이동 · 시선 돌리기 없음", climber.teleports.size() == moved);
        int warps = climber.teleports.size();
        go(climber, story, chapter, "ch2_descent");
        StoryChapter.Warp back = steps(chapter).get(15).flow().backWarp();
        Vec3 lava = new Vec3(-1656.5, 147, 1730.5);
        boolean wentLava = climber.teleports.subList(warps, climber.teleports.size()).stream()
                .anyMatch(t -> t.position().distanceTo(lava) < 0.01);
        // 떨어지기(11-26) — 발판이 빠지고 피해를 안 받는 채로 타다가, 2.6초 뒤 갈림길로
        BlockPos rope = steps(chapter).get(15).flow().fall().pos();
        float health = climber.getHealth();
        climber.hurtServer(snow, snow.damageSources().lava(), 4F);
        // 11-27 "유저를 닮은 엔티티 하나를 만들어 빠져 죽는 걸 연출" — 진짜 사람은 발판 위에 투명하게, 그 사람 닮은 마네킹이 대신 떨어진다
        List<? extends Mannequin> doubles = snow.getEntities(net.minecraft.world.level.entity.EntityTypeTest.forClass(Mannequin.class),
                m -> m.entityTags().contains(ServerMod.MOD_ID + "_story_double"));
        report.check("하산길 → 용암 무대(" + wentLava + ") → 닮은 마네킹(" + doubles.size() + ")이 대신 떨어짐 · 나는 발판 위에 투명 · 용암 피해 안 받음",
                story.step(id, 2) == 15 && wentLava && doubles.size() == 1 && snow.getBlockState(rope).is(Blocks.BARRIER)
                        && climber.hasEffect(net.minecraft.world.effect.MobEffects.INVISIBILITY) && story.unhurt(climber)
                        && climber.getHealth() == health);
        for (int i = 0; i < 20; i++) {
            story.tick();
        }
        report.check("1초 뒤 마네킹은 용암에 잠김(" + (doubles.isEmpty() ? "-" : String.format("%.1f", doubles.getFirst().getY())) + ")",
                !doubles.isEmpty() && doubles.getFirst().getY() < rope.getY() - 2);
        SelfTest.later(70, () -> badEnd(report, story, coins, chapter, run, snow, id, climber, back, rope, before));
    }

    /** 나쁜 결말에서 되돌아온 뒤 — [계속 간다] 몰래 지나가기 → 3번 캠프 → 장 끝. */
    private static void badEnd(Report report, StoryManager story, CoinManager coins, StoryChapter chapter, StoryMode.Run run,
                               ServerLevel snow, UUID id, Bot climber, StoryChapter.Warp back, BlockPos rope, long before) {

        StoryMode mode = story.mode();
        report.check("2.6초 뒤 → 갈림길(10)로 되돌아와 동굴 안에 섬 · 발판 다시 놓임 · 피해 막기 풀림",
                story.step(id, 2) == 10 && !story.done(id, 2) && snow.getBlockState(rope).is(Blocks.BARRIER)
                        && climber.position().distanceTo(new Vec3(back.x(), back.y(), back.z())) < 0.01 && !story.unhurt(climber));
        report.check("나쁜 결말은 보상 없음", coins.getCoins(id) == before);
        report.check("되돌아오면 마네킹은 치워지고 나는 다시 보임",
                snow.getEntities(net.minecraft.world.level.entity.EntityTypeTest.forClass(Mannequin.class),
                        m -> m.entityTags().contains(ServerMod.MOD_ID + "_story_double")).isEmpty()
                        && !climber.hasEffect(net.minecraft.world.effect.MobEffects.INVISIBILITY));
        story.keepNpcsAndProps();
        Mannequin caveHw = figure(snow, "hw_cave");
        StoryChapter.Npc caveNpc = chapter.npcs().get("hw_cave");
        // 11-27 "배드 엔딩 이후, 한겨울의 위치가 이상한 버그" — 용암 방에서 바위를 뚫고 걸어오지 않고 동굴 제자리에
        report.check("되돌아오면 동굴의 한겨울이 제자리에 서 있음(걷지 않음) · 두건은 없음",
                count(snow, "hw_cave") == 1 && count(snow, "hood_lava") == 0 && caveHw != null && !story.walking(caveHw)
                        && caveHw.position().distanceTo(new Vec3(caveNpc.x(), caveNpc.y(), caveNpc.z())) < 0.5);

        // ---- [계속 간다] — 몰래 지나가기
        int moved = climber.teleports.size();
        story.talk(climber, "hw_cave");
        story.answer(climber, 0);
        report.check("다시 묻기 → [계속 간다] → 능선 몰래 지나가기(11) · 단서 5 · 동굴 안 그대로(순간이동 없음)",
                story.step(id, 2) == 11 && story.unlockedClues(id).contains(5) && climber.teleports.size() == moved);
        story.keepSpawns();
        List<Mob> sleepers = sleepers(snow);
        report.check("잠든 몹 6 마리가 섬(움직이지 않음)", sleepers.size() == 6 && sleepers.stream().allMatch(Mob::isNoAi));
        story.keepSpawns();
        report.check("다시 맞춰도 더 안 늘어남", sleepers(snow).size() == 6);

        Mob first = byIndex(snow, 0);
        if (first != null) {
            climber.setPose(Pose.CROUCHING);
            climber.snapTo(first.getX() + 4, first.getY(), first.getZ(), 0, 0);
            story.checkSneak(climber);
            report.check("웅크려 4칸 — 안 깸", first.isNoAi());
            climber.setPose(Pose.STANDING);
            story.checkSneak(climber);
            report.check("서서 4칸 — 깸 · 나를 노림", !first.isNoAi() && first.getTarget() == climber);
            Mob far = byIndex(snow, 5);
            report.check("멀리 있는 몹은 그대로 잠", far != null && far.isNoAi());
            first.discard();
        }

        go(climber, story, chapter, "ch2_camp3");
        report.check("3번 캠프 도착 → 텐트 들여다보기", story.step(id, 2) == 12);
        story.keepSpawns();
        report.check("몰래 지나가기가 끝나면 잠든 몹을 치움", sleepers(snow).isEmpty());
        story.keepNpcsAndProps();
        report.check("3번 캠프의 한겨울", count(snow, "hw_camp3") == 1 && count(snow, "hw_cave") == 0);
        click(climber, snow, steps(chapter).get(12).objective().also().getLast());
        report.check("텐트 → 2장 끝(나쁜 결말 단계는 건너뜀) · 잎 4,000", story.done(id, 2) && coins.getCoins(id) == before + 4000);
        click(climber, snow, steps(chapter).get(12).objective().pos());
        report.check("끝난 뒤 또 눌러도 잎을 또 주지 않음", coins.getCoins(id) == before + 4000);

        mode.standIn(null);
        force(snow, false);
        mode.exit(climber, StoryMode.Reason.LEFT);
        SelfTest.online(climber, false);
        report.finish("2장 한 바퀴");
    }

    private static List<StoryChapter.Step> steps(StoryChapter chapter) {
        return chapter.steps();
    }

    private static void force(ServerLevel level, boolean on) {
        for (int[] at : CHUNK_AREAS) {
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    level.setChunkForced((at[0] >> 4) + dx, (at[1] >> 4) + dz, on);
                }
            }
        }
    }

    private static boolean lit(ServerLevel level, BlockPos pos, boolean on) {
        BlockState state = level.getBlockState(pos);
        return state.is(Blocks.CAMPFIRE) && state.getValue(CampfireBlock.LIT) == on;
    }

    private static boolean has(Bot bot, net.minecraft.world.item.Item item) {
        // 이야기 물건은 주인 표시 등이 붙어 있어 contains(ItemStack) 로는 안 맞는다 — 물건 종류만 본다
        for (int i = 0; i < bot.getInventory().getContainerSize(); i++) {
            if (bot.getInventory().getItem(i).is(item)) {
                return true;
            }
        }
        return false;
    }

    private static void go(Bot bot, StoryManager story, StoryChapter chapter, String place) {
        StoryChapter.Place to = chapter.places().get(place);
        bot.snapTo(to.x(), to.y(), to.z(), 0, 0);
        story.checkGo(bot);
    }

    private static void click(Bot bot, ServerLevel level, BlockPos pos) {
        UseBlockCallback.EVENT.invoker().interact(bot, level, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false));
    }

    private static final String SLEEPER = ServerMod.MOD_ID + "_story_sleeper";

    private static List<Mob> sleepers(ServerLevel level) {
        return new ArrayList<>(level.getEntities(EntityTypeTest.forClass(Mob.class), m -> m.isAlive() && m.entityTags().contains(SLEEPER)));
    }

    private static Mob byIndex(ServerLevel level, int index) {
        List<Mob> found = new ArrayList<>(level.getEntities(EntityTypeTest.forClass(Mob.class),
                m -> m.isAlive() && m.entityTags().contains(SLEEPER + "_" + index)));
        return found.isEmpty() ? null : found.getFirst();
    }

    private static Mannequin figure(ServerLevel level, String npc) {
        String tag = StoryManager.npcTag(npc);
        List<? extends Mannequin> found = level.getEntities(EntityTypeTest.forClass(Mannequin.class), v -> v.entityTags().contains(tag));
        return found.isEmpty() ? null : found.getFirst();
    }

    private static long count(ServerLevel level, String npc) {
        String tag = StoryManager.npcTag(npc);
        return level.getEntities(EntityTypeTest.forClass(net.minecraft.world.entity.npc.villager.Villager.class),
                v -> v.entityTags().contains(tag)).size()
                + level.getEntities(EntityTypeTest.forClass(Mannequin.class), v -> v.entityTags().contains(tag)).size();
    }

}
