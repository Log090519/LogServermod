package kr.servermod.dev;

import kr.servermod.ServerMod;
import kr.servermod.coin.CoinManager;
import kr.servermod.dev.SelfTest.Bot;
import kr.servermod.dev.SelfTest.Report;
import kr.servermod.enchant.ModItems;
import kr.servermod.name.TitleCatalog;
import kr.servermod.story.Difficulty;
import kr.servermod.story.Expedition;
import kr.servermod.story.StoryBoss;
import kr.servermod.story.StoryChapter;
import kr.servermod.story.StoryGlow;
import kr.servermod.story.StoryItems;
import kr.servermod.story.StoryManager;
import kr.servermod.story.StoryMode;
import kr.servermod.story.StoryScene;
import kr.servermod.story.StoryTimer;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.monster.illager.Vindicator;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * /selftest chapter6 — 6장 「별우물」(마지막 장, 12-04). 땅 없이 보는 것: 장 파일(단계 · 고리 셋 · 등불 기름 · 단서 12 · 고르기 ·
 * 좋은 결말 끝 보상 · 나쁜 결말은 고르기로 되돌림 · 마지막 인사), 단비 · 한겨울이 단계마다 한 명씩, 걷는 길, 새 장치를 개발 월드
 * 하늘 위에서 직접 — 우두머리(이름 · 체력 · 막대 · 쓰러지면 다시 안 나옴), 시간 안에(읽는 동안 멈춤 · 다 지나면 실패 · 다시 셈),
 * 빛기둥 · 오로라(판 · 단계마다 한 번), 마지막 인사(6장을 끝낸 사람만). 땅이 있으면(PC) 판을 열어 꼭대기 무대가 지어졌는지.
 * 꼭대기의 칸 배치(서는 자리 · 걷는 길 · 문 · 받침 위 하늘)는 장 파일을 만들 때 칸 검사로 봤다.
 */
final class ChapterSixTest {

    /** 시험 자리(개발 월드 하늘 위 — 3 · 4 · 5장 시험 자리와 안 겹치게). */
    private static final int X = 4600;
    private static final int Y = 250;
    private static final int Z = 4600;

    private static final Pattern BANNED = Pattern.compile("—|\\((을|를|이|가|은|는|와|과)\\)");
    private static final String DANBI = "log_servermod:entity/story/danbi";
    private static final String HAN = "log_servermod:entity/story/han_gyeoul";

    private ChapterSixTest() {
    }

    static int run(CommandSourceStack source, StoryManager story, CoinManager coins) {

        try {
            Files.deleteIfExists(FabricLoader.getInstance().getConfigDir().resolve(ServerMod.MOD_ID + "-story").resolve("chapter_06.json"));
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
        StoryFixture.realChapterOne(story);
        Report report = new Report(source);
        StoryChapter chapter = story.chapter(6);

        report.check("진짜 6장 읽음 — 별우물 · 14단계 · 1-30 · 설산 땅 · 그믐 자정(114000)",
                chapter != null && chapter.title().equals("별우물") && chapter.steps().size() == 14
                        && chapter.opens().toString().equals("2027-01-30") && chapter.land() == Expedition.SNOW
                        && chapter.nightClock() == 114000 && "captain".equals(chapter.startNpc()));
        if (chapter == null) {
            return report.finish("6장");
        }
        data(report, story, chapter);
        people(report, chapter);
        ServerLevel overworld = source.getServer().overworld();
        force(overworld, true);
        overworld.getChunk(X >> 4, Z >> 4);
        boss(report, overworld);
        timer(report, overworld);
        glow(report, overworld);
        force(overworld, false);
        farewell(report, story, coins, source);
        pc(report, story, coins, source, chapter);
        return report.finish("6장(준비)");
    }

    // ------------------------------------------------------------------ 장 파일

    private static void data(Report report, StoryManager story, StoryChapter chapter) {

        List<StoryChapter.Step> steps = chapter.steps();
        String[] types = {"talk", "talk", "go", "talk", "go", "inspect", "kill", "talk", "inspect", "go", "talk", "inspect", "talk", "none"};
        StringBuilder got = new StringBuilder();
        boolean same = steps.size() == types.length;
        for (int i = 0; i < steps.size(); i++) {
            got.append(i).append(':').append(steps.get(i).objective().type()).append(' ');
            same &= i < types.length && steps.get(i).objective().type().equals(types[i]);
        }
        report.check("목표 차례 " + got, same);

        int rings = 0;
        int oil = 0;
        for (StoryChapter.Step step : steps) {
            for (StoryChapter.ItemReward item : step.reward().items()) {
                rings += item.item().equals("log_servermod:star_ring") ? item.count() : 0;
                oil += item.item().equals("log_servermod:lamp_oil") ? item.count() : 0;
            }
        }
        StoryChapter.Objective door = steps.get(8).objective();
        StoryChapter.Objective pour = steps.get(11).objective();
        report.check("고리 — 단비에게 둘(1) · 우두머리가 하나(6) = 셋을 문(8)에 · 등불 기름 하나(0)를 별불(11)에",
                rings == 3 && "log_servermod:star_ring".equals(door.item()) && door.count() == 3
                        && oil == 1 && "log_servermod:lamp_oil".equals(pour.item()) && pour.count() == 1
                        && !steps.get(6).reward().items().isEmpty() && !steps.get(1).reward().items().isEmpty());
        report.check("별지기 고리 — 이야기 물건(판 밖으로 안 나감) · 세 개까지 쌓임",
                StoryItems.isStory(ModItems.STAR_RING) && ModItems.STAR_RING.getDefaultMaxStackSize() == 3);

        StoryChapter.Timer timer = steps.get(5).flow().timer();
        report.check("불을 끈 사이(5) — 20초 · 실패 대사 · 숨는 바위로 되돌림 · 단비가 모닥불을 끄고(5) 다시 붙음(6)",
                timer != null && timer.seconds() == 20 && !timer.fail().isEmpty() && timer.reset() != null
                        && steps.get(5).flow().set().size() == 1 && steps.get(5).flow().set().getFirst().block().equals("campfire[lit=false]")
                        && steps.get(6).flow().set().size() == 1
                        && steps.get(6).flow().set().getFirst().pos().equals(steps.get(5).flow().set().getFirst().pos())
                        && steps.stream().filter(s -> s.flow().timer() != null).count() == 1);

        StoryChapter.Spawn fight = steps.get(6).spawn();
        report.check("우두머리 싸움(6) — 까마귀단 변명자 4 · 우두머리 「까마귀」 체력 80 · 땅 위",
                fight != null && fight.entity().equals("vindicator") && steps.get(6).objective().count() == 4 && !fight.cave()
                        && "crow".equals(fight.outfit()) && fight.boss() != null && fight.boss().name().equals("까마귀")
                        && fight.boss().health() == 80);

        List<StoryChapter.Cell> open = steps.get(9).flow().set();
        report.check("별지기 문이 열림(9) — 3 × 3 두 겹이 비고 · 단서 12 하나만",
                open.size() == 18 && open.stream().allMatch(c -> c.block().equals("air"))
                        && open.stream().anyMatch(c -> c.pos().equals(door.pos()))
                        && steps.get(9).clue() == 12 && steps.stream().filter(s -> s.clue() > 0).count() == 1);

        StoryChapter.Objective choice = steps.get(10).objective();
        report.check("고르기(10) — 단비가 묻고 [불을 다시 붙인다] / [별 조각을 가진다 → 13] · 별불 · 눈을 되돌려 놓음",
                choice.ask() != null && choice.ask().yes().equals("불을 다시 붙인다") && choice.ask().no().equals("별 조각을 가진다")
                        && choice.ask().noGoto() == 13 && steps.get(10).flow().set().size() >= 2 + 21);

        StoryChapter.Step good = steps.get(12);
        report.check("좋은 결말(12) — 받침이 신호기로(빛기둥) · 불이 다시 · 눈이 감김 · 오로라 · 장 끝",
                good.finish() && good.flow().glow() != null && good.flow().glow().ticks() >= 600
                        && good.flow().set().stream().anyMatch(c -> c.block().equals("beacon"))
                        && good.flow().set().stream().anyMatch(c -> c.block().startsWith("campfire[lit=true"))
                        && steps.stream().filter(StoryChapter.Step::finish).count() == 1);
        StoryChapter.Step bad = steps.get(13);
        report.check("나쁜 결말(13) — 불이 꺼지고 눈이 떠짐 · 「다시 시작」 물음 뒤 고르기(10)로 · 보상 없음",
                bad.flow().backTo() == 10 && bad.flow().retry() && bad.flow().backWarp() != null
                        && bad.reward().items().isEmpty() && bad.reward().leaves() == 0 && bad.reward().title() == null
                        && bad.flow().set().stream().anyMatch(c -> c.block().startsWith("soul_campfire[lit=false"))
                        && bad.flow().set().stream().filter(c -> c.block().equals("sea_lantern")).count() >= 8);

        report.check("꼭대기로 옮김(4) — 처음 한 번 · 어둡게 · 좁은 경계(구름 위 판만)",
                steps.get(4).warp() != null && steps.get(4).warp().first() && steps.get(4).warp().border() != null
                        && steps.get(4).warp().border().size() <= 80 && steps.get(4).warp().y() > 240);
        report.check("장면 — 도착 제목 「6장 / 별우물」 · 장 끝 「원정 끝」",
                "별우물".equals(steps.getFirst().scenes().getFirst().shots().getFirst().title())
                        && "6장".equals(steps.getFirst().scenes().getFirst().shots().getFirst().text())
                        && StoryScene.holds(chapter.endScenes()) && chapter.endScenes().getLast().shots().getLast().title().equals("원정 끝"));
        report.check("끝 보상 잎 7,000 · 칭호 [별지기]",
                chapter.endReward().leaves() == 7000 && "star_keeper".equals(chapter.endReward().title())
                        && TitleCatalog.STORY.stream().anyMatch(t -> t.id().equals("star_keeper") && t.text().equals("별지기")));

        // 마지막 인사 — 원정 기지 사람(어부 · 썰매꾼 · 한겨울)의 id 가 진짜 주민
        List<String> missing = new ArrayList<>();
        for (String id : chapter.farewells().keySet()) {
            boolean found = false;
            for (int n = 0; n <= 5; n++) {
                StoryChapter each = story.chapter(n);
                found |= each != null && each.npcs().containsKey(id) && each.npcs().get(id).world() == Level.OVERWORLD;
            }
            if (!found) {
                missing.add(id);
            }
        }
        report.check("마지막 인사 " + chapter.farewells().keySet() + " — 원정 기지 주민 " + missing,
                chapter.farewells().size() == 3 && missing.isEmpty());

        List<String> bad2 = new ArrayList<>();
        for (int i = 0; i < steps.size(); i++) {
            StoryChapter.Objective goal = steps.get(i).objective();
            if (goal.type().equals("talk")) {
                StoryChapter.Npc npc = chapter.npcs().get(goal.npc());
                if (npc == null || !onStage(npc, i)) {
                    bad2.add(i + ":" + goal.npc());
                }
            }
            if (goal.type().equals("go") && chapter.places().get(goal.place()) == null) {
                bad2.add(i + ":" + goal.place());
            }
        }
        report.check("목표의 주민 · 장소가 있고 그 단계에 섬 " + bad2, bad2.isEmpty());

        List<String> banned = new ArrayList<>();
        long thoughts = 0;
        List<StoryChapter.Line> lines = new ArrayList<>(chapter.endDialog());
        for (StoryChapter.Step step : steps) {
            lines.addAll(step.dialog());
            if (step.flow().timer() != null) {
                lines.addAll(step.flow().timer().fail());
            }
            if (step.objective().ask() != null) {
                lines.addAll(step.objective().ask().dialog());
            }
            if (BANNED.matcher(step.objective().text()).find()) {
                banned.add(step.objective().text());
            }
        }
        chapter.farewells().values().forEach(text -> lines.add(new StoryChapter.Line("", text, null)));
        for (StoryChapter.Line line : lines) {
            if (BANNED.matcher(line.text()).find() || BANNED.matcher(line.speaker()).find()) {
                banned.add(line.text());
            }
            if ("나".equals(line.speaker())) {
                thoughts++;
            }
        }
        report.check("글에 긴 줄표 · 「을(를)」 꼴 없음 " + banned, banned.isEmpty() && !BANNED.matcher(chapter.summary()).find());
        report.check("혼잣말(나) " + thoughts + "줄 · 「조금 더 노력하지 그랬어」를 돌려줌 · 「불 꺼뜨리지 말게」로 끝",
                thoughts >= 6 && lines.stream().anyMatch(l -> l.speaker().equals("나") && l.text().contains("조금 더 노력하지 그랬어"))
                        && chapter.endDialog().getLast().text().contains("불 꺼뜨리지 말게"));
        report.check("선장 스킨 그림이 있음",
                ChapterSixTest.class.getResource("/assets/log_servermod/textures/entity/story/captain.png") != null
                        && ChapterSixTest.class.getResource("/assets/log_servermod/textures/item/star_ring.png") != null);
    }

    private static boolean onStage(StoryChapter.Npc npc, int step) {
        return (npc.fromStep() < 0 || step >= npc.fromStep()) && (npc.toStep() < 0 || step <= npc.toStep());
    }

    private static void people(Report report, StoryChapter chapter) {

        List<String> crowd = new ArrayList<>();
        for (int i = 0; i < chapter.steps().size(); i++) {
            for (String skin : new String[]{DANBI, HAN}) {
                int here = 0;
                for (StoryChapter.Npc npc : chapter.npcs().values()) {
                    if (skin.equals(npc.skin()) && onStage(npc, i)) {
                        here++;
                    }
                }
                int want = skin.equals(HAN) && i < 4 ? 0 : 1;
                if (here != want) {
                    crowd.add(i + ":" + skin.substring(skin.lastIndexOf('/') + 1) + "=" + here);
                }
            }
        }
        report.check("단비는 단계마다 한 명 · 한겨울은 꼭대기(4)부터 한 명 " + crowd, crowd.isEmpty());

        List<String> bad = new ArrayList<>();
        for (StoryChapter.Npc npc : chapter.npcs().values()) {
            if (npc.walk() == null) {
                continue;
            }
            List<Vec3> path = npc.walk().path();
            if (path.getLast().distanceTo(new Vec3(npc.x(), npc.y(), npc.z())) > 0.01) {
                bad.add(npc.id() + " 끝");
            }
            for (int i = 1; i < path.size(); i++) {
                if (path.get(i).distanceTo(path.get(i - 1)) > 14) {
                    bad.add(npc.id() + " 띄엄 " + i);
                }
            }
        }
        report.check("걷는 사람 — 설 자리에서 끝나고 띄엄띄엄 없음 " + bad, bad.isEmpty());
        report.check("6장 주민 id 는 모두 c6_", chapter.npcs().keySet().stream().allMatch(id -> id.startsWith("c6_")));
    }

    // ------------------------------------------------------------------ 우두머리 · 시간 안에 · 빛기둥(하늘 위)

    private static void boss(Report report, ServerLevel level) {

        StoryBoss.resetForTest();
        for (BlockPos pos : BlockPos.betweenClosed(new BlockPos(X - 3, Y - 1, Z - 3), new BlockPos(X + 3, Y - 1, Z + 3))) {
            level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
        }
        Vindicator mob = EntityTypes.VINDICATOR.create(level, EntitySpawnReason.EVENT);
        if (mob == null) {
            report.check("우두머리 — 변명자를 만들지 못함", false);
            return;
        }
        mob.snapTo(X + 0.5, Y, Z + 0.5, 0, 0);
        mob.setNoAi(true);
        level.addFreshEntity(mob);
        boolean wantedBefore = StoryBoss.wanted(level);
        StoryBoss.make(mob, new StoryChapter.Boss("까마귀", 80));
        boolean wantedAlive = StoryBoss.wanted(level);
        mob.setHealth(40);
        StoryBoss.tickNowForTest();
        float half = StoryBoss.progressForTest(mob);
        report.check("우두머리 — 이름 「까마귀」 · 체력 80 · 막대 반(" + half + ") · 살아 있으면 또 안 세움",
                wantedBefore && !wantedAlive && mob.getMaxHealth() == 80 && mob.hasCustomName()
                        && mob.getCustomName().getString().equals("까마귀") && mob.entityTags().contains(StoryBoss.TAG)
                        && Math.abs(half - 0.5f) < 0.01f);
        mob.kill(level);
        StoryBoss.tickNowForTest();
        boolean down = StoryBoss.downForTest(level) && !StoryBoss.wanted(level) && StoryBoss.runningForTest() == 0;
        StoryBoss.forget(level);
        report.check("우두머리가 쓰러짐 → 그 판에서 다시 안 나옴 · 판을 닫으면 잊음", down && StoryBoss.wanted(level));
        level.getEntities(EntityTypeTest.forClass(Vindicator.class), new AABB(new BlockPos(X, Y, Z)).inflate(8), v -> true)
                .forEach(v -> v.discard());
        for (BlockPos pos : BlockPos.betweenClosed(new BlockPos(X - 3, Y - 1, Z - 3), new BlockPos(X + 3, Y - 1, Z + 3))) {
            level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
        }
    }

    private static void timer(Report report, ServerLevel level) {

        StoryTimer.resetForTest();
        Bot bot = new Bot(level, UUID.randomUUID(), "ChapterSixTimer");
        StoryChapter.Timer timer = new StoryChapter.Timer(2, List.of(new StoryChapter.Line("", "들켰다", null)), null);
        StoryTimer.Result reading = StoryTimer.see(bot, 99, 5, timer, true);
        int full = StoryTimer.leftForTest(bot.getUUID());
        StoryTimer.Result last = StoryTimer.Result.NONE;
        int ticks = 0;
        while (ticks < 100) {
            ticks++;
            last = StoryTimer.see(bot, 99, 5, timer, false);
            if (last == StoryTimer.Result.FAIL) {
                break;
            }
        }
        int again = StoryTimer.leftForTest(bot.getUUID());
        StoryTimer.see(bot, 99, 6, timer, true);
        int otherStep = StoryTimer.leftForTest(bot.getUUID());
        report.check("시간 안에 — 읽는 동안 멈춤(" + reading + ", " + full + "틱) · 40틱째 실패(" + ticks + ") · 다시 셈(" + again
                        + ") · 단계가 바뀌면 새로(" + otherStep + ")",
                reading == StoryTimer.Result.NONE && full == 40 && last == StoryTimer.Result.FAIL && ticks == 40 && again == 40
                        && otherStep == 40);
        StoryTimer.forget(bot.getUUID());
    }

    private static void glow(Report report, ServerLevel level) {

        StoryGlow.resetForTest();
        StoryChapter.Glow glow = new StoryChapter.Glow(Level.OVERWORLD, new BlockPos(X, Y, Z), 10);
        boolean first = StoryGlow.fire(level, 6, 12, glow);
        boolean again = StoryGlow.fire(level, 6, 12, glow);
        int running = StoryGlow.runningForTest();
        for (int i = 0; i < 12; i++) {
            StoryGlow.tick();
        }
        int after = StoryGlow.runningForTest();
        StoryGlow.forget(level);
        boolean refire = StoryGlow.fire(level, 6, 12, glow);
        StoryGlow.resetForTest();
        report.check("빛기둥 · 오로라 — 판 · 단계마다 한 번(" + first + "/" + again + ") · ticks 뒤 그침(" + running + "→" + after
                + ") · 판을 닫으면 다시", first && !again && running == 1 && after == 0 && refire);
    }

    private static void force(ServerLevel level, boolean on) {
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                level.setChunkForced((X >> 4) + dx, (Z >> 4) + dz, on);
            }
        }
    }

    // ------------------------------------------------------------------ 마지막 인사

    private static void farewell(Report report, StoryManager story, CoinManager coins, CommandSourceStack source) {
        UUID id = UUID.randomUUID();
        coins.createPlayer(id, "ChapterSixBot");
        StoryFixture.fresh(story, id);
        for (int n = 1; n <= 5; n++) {
            story.finishForTest(id, n);
        }
        String before = story.farewell(id, "captain");
        story.finishForTest(id, 6);
        Map<String, String> got = new HashMap<>();
        for (String npc : List.of("rumor", "sled_base", "captain", "c6_doctor")) {
            got.put(npc, story.farewell(id, npc));
        }
        report.check("마지막 인사 — 6장 끝내기 전엔 없음(" + before + ") · 끝낸 뒤 어부 · 썰매꾼 · 한겨울 · 판 안 주민은 없음",
                before == null && got.get("rumor") != null && got.get("sled_base") != null && got.get("captain") != null
                        && got.get("c6_doctor") == null);
        story.reset(id);
    }

    // ------------------------------------------------------------------ 설산 땅(PC)

    private static void pc(Report report, StoryManager story, CoinManager coins, CommandSourceStack source, StoryChapter chapter) {

        if (!Expedition.hasTemplate(source.getServer())) {
            return;
        }
        story.forceOpen(6);
        StoryMode mode = story.mode();
        mode.standIn(null);
        UUID id = UUID.randomUUID();
        Bot outside = new Bot(source.getServer().overworld(), id, "ChapterSixBot");
        coins.createPlayer(id, "ChapterSixBot");
        StoryFixture.fresh(story, id);
        for (int n = 1; n <= 5; n++) {
            story.finishForTest(id, n);
        }
        StoryMode.Run run = mode.enter(List.of(outside), 6, Difficulty.NORMAL, false);
        report.check("시작 → 판이 열리고 깃발 캠프로", run != null && run.level() != null && story.step(id, 6) == 0);
        if (run == null || run.level() == null) {
            return;
        }
        ServerLevel snow = run.level();
        int[][] areas = {{-1621, 1790}, {-1630, 1874}, {-1675, 1687}, {-1680, 1640}, {-1680, 1630}};
        for (int[] at : areas) {
            for (int dx = -2; dx <= 2; dx++) {
                for (int dz = -2; dz <= 2; dz++) {
                    snow.setChunkForced((at[0] >> 4) + dx, (at[1] >> 4) + dz, true);
                }
            }
        }
        Bot climber = new Bot(snow, id, "ChapterSixBot");
        mode.standIn(climber);
        climber.snapTo(chapter.camp().x(), chapter.camp().y(), chapter.camp().z(), chapter.camp().yaw(), 0);
        SelfTest.online(climber, true);
        // 채우기 전 원래 설산 지형이 꼭대기(y 251~265)로 솟아 있는지 점검 — 솟아 있으면 바위가 무대 안으로 튀어나온다
        int intrude = 0;
        BlockPos firstIntrude = null;
        for (int dx = -30; dx <= 30; dx++) {
            for (int dz = -30; dz <= 30; dz++) {
                if (dx * dx + dz * dz > 30 * 30) {
                    continue;
                }
                for (int y = 251; y <= 265; y++) {
                    BlockPos p = new BlockPos(-1680 + dx, y, 1640 + dz);
                    if (!snow.getBlockState(p).isAir()) {
                        intrude++;
                        if (firstIntrude == null) {
                            firstIntrude = p;
                        }
                    }
                }
            }
        }
        report.check("꼭대기(y 251~265)에 원래 설산 지형 침범 없음 (침범 " + intrude + (firstIntrude == null ? "" : " 첫 " + firstIntrude.toShortString()) + ")",
                intrude == 0);
        story.keepNpcsAndProps();
        report.check("꼭대기 무대가 지어짐 — 눈 덮인 판 · 별지기 문(별) · 받침 위 꺼져 가는 별불 · 쇠 받침 · 가장자리 벽",
                snow.getBlockState(new BlockPos(-1680, 250, 1660)).is(Blocks.SNOW_BLOCK)
                        && snow.getBlockState(new BlockPos(-1680, 252, 1645)).is(Blocks.SEA_LANTERN)
                        && snow.getBlockState(new BlockPos(-1680, 250, 1630)).is(Blocks.CHISELED_STONE_BRICKS)
                        && snow.getBlockState(new BlockPos(-1680, 251, 1630)).is(Blocks.SOUL_CAMPFIRE)
                        && snow.getBlockState(new BlockPos(-1680, 249, 1630)).is(Blocks.IRON_BLOCK)
                        && snow.getBlockState(new BlockPos(-1680, 251, 1670)).is(Blocks.BARRIER));
        long here = snow.getEntities(EntityTypeTest.forClass(net.minecraft.world.entity.LivingEntity.class),
                new AABB(BlockPos.containing(chapter.camp().x(), chapter.camp().y(), chapter.camp().z())).inflate(16),
                e -> e.entityTags().contains(StoryManager.npcTag("c6_doctor")) || e.entityTags().contains(StoryManager.npcTag("c6_danbi_flag"))).size();
        report.check("첫 단계 — 박사 · 단비가 깃발 캠프에", here == 2);
        List<String> badNpc = new ArrayList<>();
        for (StoryChapter.Npc npc : chapter.npcs().values()) {
            BlockPos feet = npc.blockPos();
            boolean floor = !snow.getBlockState(feet.below()).getCollisionShape(snow, feet.below()).isEmpty();
            boolean body = snow.getBlockState(feet).getCollisionShape(snow, feet).isEmpty();
            boolean head = snow.getBlockState(feet.above()).getCollisionShape(snow, feet.above()).isEmpty();
            if (!floor || !body || !head) {
                badNpc.add(npc.id() + "(" + feet.toShortString() + " f=" + floor + " b=" + body + " h=" + head + ")");
            }
        }
        report.check("6장 주민 " + chapter.npcs().size() + "명 모두 발밑 단단 · 몸/머리 비어 있음 " + badNpc, badNpc.isEmpty());

        // 소모품 이어 하기 복구 — 2단계(기름 1 · 고리 2), 8단계(기름 1 · 고리 3), 9단계(기름 1 · 고리 0)
        story.stepForTest(id, 6, 2);
        climber.getInventory().clearContent();
        story.items().ensure(climber);
        int oil2 = climber.getInventory().countItem(ModItems.LAMP_OIL);
        int ring2 = climber.getInventory().countItem(ModItems.STAR_RING);
        story.stepForTest(id, 6, 8);
        climber.getInventory().clearContent();
        story.items().ensure(climber);
        int oil8 = climber.getInventory().countItem(ModItems.LAMP_OIL);
        int ring8 = climber.getInventory().countItem(ModItems.STAR_RING);
        story.stepForTest(id, 6, 9);
        climber.getInventory().clearContent();
        story.items().ensure(climber);
        int oil9 = climber.getInventory().countItem(ModItems.LAMP_OIL);
        int ring9 = climber.getInventory().countItem(ModItems.STAR_RING);
        report.check("6장 소모품 복구 — 2단계(기름 " + oil2 + " · 고리 " + ring2 + "), 8단계(기름 " + oil8 + " · 고리 " + ring8
                        + "), 9단계(기름 " + oil9 + " · 고리 " + ring9 + ")",
                oil2 == 1 && ring2 == 2 && oil8 == 1 && ring8 == 3 && oil9 == 1 && ring9 == 0);

        // 나쁜 결말(13) 이어 하기 — 좋은 결말(12)의 신호기를 건너뛰어 받침이 조각된 석재 벽돌 그대로 · 불 꺼짐 · 눈 떠짐
        StoryManager.replayForTest(snow, chapter, 13, 0);
        BlockPos ped = new BlockPos(-1680, 250, 1630);
        BlockPos fire = new BlockPos(-1680, 251, 1630);
        BlockPos eyeMid = new BlockPos(-1680, 249, 1624);
        report.check("나쁜 결말(13) 이어 하기 — 받침 신호기 아님 · 별불 꺼짐 · 눈 떠짐",
                snow.getBlockState(ped).is(Blocks.CHISELED_STONE_BRICKS)
                        && snow.getBlockState(fire).is(Blocks.SOUL_CAMPFIRE)
                        && !snow.getBlockState(fire).getValue(net.minecraft.world.level.block.CampfireBlock.LIT)
                        && net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(snow.getBlockState(eyeMid).getBlock()).getPath()
                                .equals("black_concrete"));

        // 좋은 결말(12) — 받침 신호기 + 위 켜진 모닥불: 모닥불이 빛기둥을 가리지 않는지(하늘빛 통과)
        StoryManager.replayForTest(snow, chapter, 12, 0);
        boolean beaconOk = snow.getBlockState(ped).is(Blocks.BEACON)
                && snow.getBlockState(fire).is(Blocks.CAMPFIRE)
                && !snow.getBlockState(fire).isSolidRender();
        report.check("좋은 결말(12) — 받침 신호기 · 위 켜진 모닥불(빛기둥 통과)", beaconOk);

        // 고르기(10) → [별 조각을 가진다] → 나쁜 결말(13) 실제 진입 시 set 실행 후 다시 고르기(10)로 복구되는지
        story.stepForTest(id, 6, 10);
        StoryManager.replayForTest(snow, chapter, 10, 0);
        story.talk(climber, "c6_danbi_well");
        story.answer(climber, 1);
        report.check("나쁜 결말(13) 진입 → 고르기(10) 복귀 — 받침 · 불 · 눈 원래대로",
                story.step(id, 6) == 10 && snow.getBlockState(ped).is(Blocks.CHISELED_STONE_BRICKS)
                        && snow.getBlockState(fire).is(Blocks.SOUL_CAMPFIRE)
                        && snow.getBlockState(fire).getValue(net.minecraft.world.level.block.CampfireBlock.LIT));
        mode.standIn(null);
        SelfTest.online(climber, false);
        mode.exit(climber, StoryMode.Reason.LEFT);
        for (int[] at : areas) {
            for (int dx = -2; dx <= 2; dx++) {
                for (int dz = -2; dz <= 2; dz++) {
                    snow.setChunkForced((at[0] >> 4) + dx, (at[1] >> 4) + dz, false);
                }
            }
        }
        story.reset(id);
    }
}
