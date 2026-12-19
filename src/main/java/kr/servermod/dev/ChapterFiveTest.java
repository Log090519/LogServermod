package kr.servermod.dev;

import kr.servermod.ServerMod;
import kr.servermod.coin.CoinManager;
import kr.servermod.dev.SelfTest.Bot;
import kr.servermod.dev.SelfTest.Report;
import kr.servermod.name.TitleCatalog;
import kr.servermod.story.Difficulty;
import kr.servermod.story.Expedition;
import kr.servermod.story.StoryBook;
import kr.servermod.story.StoryChapter;
import kr.servermod.story.StoryManager;
import kr.servermod.story.StoryMode;
import kr.servermod.story.StoryScene;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.level.gamerules.GameRules;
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
 * /selftest chapter5 — 5장 「북극성호」(12-04). 땅 없이 보는 것: 장 파일(단계 · 목표 · 단서 6 · 11 · 끝 보상 · 프롤로그 땅을
 * 「이야기 몹만」으로), 단비가 단계마다 한 명, 숨은 방 채우기(뚜껑 · 별돌 · 금고), 일기장 되살린 글(단서 11 이 풀려야만),
 * 새 장치를 개발 월드 하늘 위에서 직접 — 차례 맞추기(맞으면 빛남 · 틀리면 처음부터 · 눌린 칸 그대로), 단계의 set,
 * 새 판에서 이어 할 때 지난 단계의 바뀐 칸을 다시 놓기. 땅이 있으면(PC) 판을 열어 숨은 방이 파였는지 · 저절로 생기는 몹이 꺼졌는지.
 * 숨은 방의 칸 배치는 장 파일을 만들 때 {@code tools/story/ch5_build.py} 옆의 칸 검사로 봤다(물 새는 칸 없음 · 구멍이 방으로 이어짐).
 */
final class ChapterFiveTest {

    /** 시험 자리(개발 월드 하늘 위 — 3장 · 4장 시험 자리와 안 겹치게). */
    private static final int X = 4400;
    private static final int Y = 250;
    private static final int Z = 4400;

    private static final Pattern BANNED = Pattern.compile("—|\\((을|를|이|가|은|는|와|과)\\)");
    private static final String DANBI = "log_servermod:entity/story/danbi";

    private ChapterFiveTest() {
    }

    static int run(CommandSourceStack source, StoryManager story, CoinManager coins) {

        try {
            Files.deleteIfExists(FabricLoader.getInstance().getConfigDir().resolve(ServerMod.MOD_ID + "-story").resolve("chapter_05.json"));
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
        StoryFixture.realChapterOne(story);
        Report report = new Report(source);
        StoryChapter chapter = story.chapter(5);

        report.check("진짜 5장 읽음 — 북극성호 · 13단계 · 1-16 · 프롤로그 땅(story0) · 이야기 몹만 · 시계는 본 월드 그대로",
                chapter != null && chapter.title().equals("북극성호") && chapter.steps().size() == 13
                        && chapter.opens().toString().equals("2027-01-16") && chapter.land().template().equals("story0")
                        && chapter.land().monsters() && chapter.land().storyOnly() && chapter.nightClock() == 0
                        && "captain".equals(chapter.startNpc()));
        if (chapter == null) {
            return report.finish("5장");
        }
        land(report);
        data(report, chapter);
        people(report, chapter);
        ids(report, story);
        diary(report, story, coins, source, chapter);
        ServerLevel overworld = source.getServer().overworld();
        force(overworld, true);
        overworld.getChunk(X >> 4, Z >> 4);
        order(report, overworld);
        force(overworld, false);
        pc(report, story, coins, source, chapter);
        return report.finish("5장(준비)");
    }

    // ------------------------------------------------------------------ 땅 설정

    private static void land(Report report) {
        String base = """
                {"chapter": 99, "title": "시험", "opens": "2026-01-01", "start_npc": "captain",
                 "land": {"template": "story0", "border": [0, 0, 50], "monsters": %s},
                 "camp": {"world": "expedition", "pos": [0.5, 64, 0.5]},
                 "steps": [{"objective": {"type": "none", "text": ""}}]}
                """;
        StoryChapter story = StoryChapter.parseForTest(base.formatted("\"story\""));
        StoryChapter off = StoryChapter.parseForTest(base.formatted("false"));
        StoryChapter on = StoryChapter.parseForTest(base.formatted("true"));
        report.check("땅 \"monsters\": \"story\" = 몹 있음 · 이야기 것만 / false = 평화로움 / true = 그대로",
                story.land().monsters() && story.land().storyOnly() && !off.land().monsters() && !off.land().storyOnly()
                        && on.land().monsters() && !on.land().storyOnly() && !Expedition.SNOW.storyOnly());
    }

    // ------------------------------------------------------------------ 장 파일

    private static void data(Report report, StoryChapter chapter) {

        List<StoryChapter.Step> steps = chapter.steps();
        String[] types = {"talk", "inspect", "talk", "go", "inspect_all", "go", "inspect_order", "inspect", "read", "go", "kill", "talk",
                "talk"};
        StringBuilder got = new StringBuilder();
        boolean same = steps.size() == types.length;
        for (int i = 0; i < steps.size(); i++) {
            got.append(i).append(':').append(steps.get(i).objective().type()).append(' ');
            same &= i < types.length && steps.get(i).objective().type().equals(types[i]);
        }
        report.check("목표 차례 " + got, same);

        Map<BlockPos, String> fills = new HashMap<>();
        for (StoryChapter.Fill fill : chapter.fills()) {
            for (BlockPos pos : fill.cells()) {
                fills.put(pos, fill.block().split("\\[")[0]);
            }
        }
        report.check("선장실 문(-44, 50 · 51, -81)은 물 — 겨울에 떨어져 나감(열쇠 없이 들어감)",
                "water".equals(fills.get(new BlockPos(-44, 50, -81))) && "water".equals(fills.get(new BlockPos(-44, 51, -81))));

        StoryChapter.Objective hatch = steps.get(4).objective();
        StoryChapter.Spot lid = hatch.spots().size() == 1 ? hatch.spots().getFirst() : null;
        report.check("뚜껑(4) — 선장실 바닥 · 아래 두 칸과 같이 물이 됨 · 뚜껑은 다락문",
                lid != null && lid.at().size() == 3 && "water".equals(lid.becomes())
                        && lid.at().stream().allMatch(p -> p.getX() == -44 && p.getZ() == -78)
                        && lid.at().getFirst().getY() == 49 && "spruce_trapdoor".equals(fills.get(lid.at().getFirst()))
                        && "water".equals(fills.get(new BlockPos(-44, 46, -78))));

        StoryChapter.Objective stones = steps.get(6).objective();
        boolean row = stones.spots().size() == 7;
        for (int i = 0; row && i < 7; i++) {
            StoryChapter.Spot s = stones.spots().get(i);
            BlockPos at = s.at().getFirst();
            row = s.at().size() == 1 && at.getX() == -47 + i && at.getY() == 43 && at.getZ() == -81
                    && "chiseled_stone_bricks".equals(s.base()) && "sea_lantern".equals(s.becomes())
                    && s.base().equals(fills.get(at)) && "water".equals(fills.get(at.south()));
        }
        report.check("별돌(6) — 북쪽 벽 서쪽부터 일곱 · 차례 Ⅲ · Ⅶ · Ⅰ · 나침반은 답이 아닌 가운데 돌 · 틀린 대사",
                row && stones.order().equals(List.of(2, 6, 0)) && stones.pos() != null
                        && stones.pos().equals(stones.spots().get(3).at().getFirst()) && !stones.wrong().isEmpty());

        List<StoryChapter.Cell> set = steps.get(7).flow().set();
        report.check("금고(7) — 쇠판이 단계 시작에 상자로 · 그 상자를 살펴봄",
                set.size() == 1 && set.getFirst().block().startsWith("chest") && "iron_block".equals(fills.get(set.getFirst().pos()))
                        && set.getFirst().pos().equals(steps.get(7).objective().pos())
                        && "water".equals(fills.get(set.getFirst().pos().north()))
                        && steps.stream().filter(s -> !s.flow().set().isEmpty()).count() == 1);

        report.check("단서 — 별돌 방(6)에 6 · 금고 종이(8)에 11, 둘뿐",
                steps.get(6).clue() == 6 && steps.get(8).clue() == 11 && steps.stream().filter(s -> s.clue() > 0).count() == 2
                        && StoryBook.DIARY_CLUE == 11);
        report.check("일기장 읽기(8) — 되살린 글을 펼쳐 봄", "log_servermod:story_diary".equals(steps.get(8).objective().item()));

        StoryChapter.Step fight = steps.get(10);
        StoryChapter.Border ice = steps.get(3).warp() == null ? null : steps.get(3).warp().border();
        report.check("얼음 위 싸움(10) — 까마귀단 변명자 4 · 땅 위 · 얼음 경계 안 · 썰매 자리 가까이",
                fight.spawn() != null && !fight.spawn().cave() && "crow".equals(fight.spawn().outfit())
                        && fight.spawn().entity().equals("vindicator") && fight.objective().count() == 4 && ice != null
                        && Math.abs(fight.spawn().pos().getX() - ice.x()) < ice.size() / 2
                        && Math.abs(fight.spawn().pos().getZ() - ice.z()) < ice.size() / 2
                        && fight.warp() != null && new Vec3(fight.warp().x(), fight.warp().y(), fight.warp().z())
                        .distanceTo(Vec3.atBottomCenterOf(fight.spawn().pos())) < 10);

        StoryChapter.Border village = steps.get(12).warp() == null ? null : steps.get(12).warp().border();
        report.check("마을 → 얼음 바다(3, 경계 바꿈) → 마을(12, 경계 되돌림) · 장 끝은 마지막 하나",
                ice != null && village != null && village.x() == chapter.land().borderX() && village.z() == chapter.land().borderZ()
                        && Math.abs(ice.x() - village.x()) > 300 && steps.get(12).finish()
                        && steps.stream().filter(StoryChapter.Step::finish).count() == 1);
        report.check("장면 — 도착 제목 「5장 / 북극성호」 · 장 끝 END",
                "북극성호".equals(steps.getFirst().scenes().getFirst().shots().getFirst().title())
                        && "5장".equals(steps.getFirst().scenes().getFirst().shots().getFirst().text())
                        && StoryScene.holds(chapter.endScenes()) && chapter.endScenes().getLast().shots().getLast().title().equals("END"));
        report.check("끝 보상 잎 5,500 · 칭호 [북극성호 항해사]",
                chapter.endReward().leaves() == 5500 && "polaris_mate".equals(chapter.endReward().title())
                        && TitleCatalog.STORY.stream().anyMatch(t -> t.id().equals("polaris_mate") && t.text().equals("북극성호 항해사")));

        List<String> bad = new ArrayList<>();
        for (int i = 0; i < steps.size(); i++) {
            StoryChapter.Objective goal = steps.get(i).objective();
            if (goal.type().equals("talk")) {
                StoryChapter.Npc npc = chapter.npcs().get(goal.npc());
                if (npc == null || !onStage(npc, i)) {
                    bad.add(i + ":" + goal.npc());
                }
            }
            if (goal.type().equals("go") && chapter.places().get(goal.place()) == null) {
                bad.add(i + ":" + goal.place());
            }
        }
        report.check("목표의 주민 · 장소가 있고 그 단계에 섬 " + bad, bad.isEmpty());
        // 얼음 위 단계엔 나가기(썰매꾼)가 있어야 — 싸움(10)만 비움(끈이 끊김)
        List<Integer> noExit = new ArrayList<>();
        for (int i = 0; i < steps.size(); i++) {
            final int step = i;
            if (i != 10 && chapter.npcs().values().stream().noneMatch(n -> n.exit() && onStage(n, step))) {
                noExit.add(i);
            }
        }
        report.check("싸움 단계 말고는 늘 썰매꾼(나가기)이 있음 " + noExit, noExit.isEmpty());

        List<String> banned = new ArrayList<>();
        long thoughts = 0;
        List<StoryChapter.Line> lines = new ArrayList<>(chapter.endDialog());
        for (StoryChapter.Step step : steps) {
            lines.addAll(step.dialog());
            lines.addAll(step.objective().wrong());
            if (BANNED.matcher(step.objective().text()).find()) {
                banned.add(step.objective().text());
            }
            step.objective().spots().forEach(s -> lines.addAll(s.dialog()));
        }
        for (StoryChapter.Line line : lines) {
            if (BANNED.matcher(line.text()).find() || BANNED.matcher(line.speaker()).find()) {
                banned.add(line.text());
            }
            if ("나".equals(line.speaker())) {
                thoughts++;
            }
        }
        report.check("글에 긴 줄표 · 「을(를)」 꼴 없음 " + banned, banned.isEmpty() && !BANNED.matcher(chapter.summary()).find());
        report.check("혼잣말(나) " + thoughts + "줄 · 까마귀 쪽지 · 「그믐까지 열나흘」 · 「같이요」",
                thoughts >= 6 && lines.stream().anyMatch(l -> l.text().contains("대장과 바꿔 주지"))
                        && lines.stream().anyMatch(l -> l.text().contains("그믐까지 열나흘"))
                        && chapter.endDialog().stream().anyMatch(l -> l.speaker().equals("단비") && l.text().contains("같이요")));
    }

    private static boolean onStage(StoryChapter.Npc npc, int step) {
        return (npc.fromStep() < 0 || step >= npc.fromStep()) && (npc.toStep() < 0 || step <= npc.toStep());
    }

    private static void people(Report report, StoryChapter chapter) {
        List<String> crowd = new ArrayList<>();
        for (int i = 0; i < chapter.steps().size(); i++) {
            int here = 0;
            for (StoryChapter.Npc npc : chapter.npcs().values()) {
                if (DANBI.equals(npc.skin()) && onStage(npc, i)) {
                    here++;
                }
            }
            if (here != 1) {
                crowd.add(i + ":" + here);
            }
        }
        report.check("단비는 단계마다 한 명 " + crowd, crowd.isEmpty());
        report.check("5장 주민 id 는 모두 c5_", chapter.npcs().keySet().stream().allMatch(id -> id.startsWith("c5_")));
    }

    private static void ids(Report report, StoryManager story) {
        Map<String, Integer> owner = new HashMap<>();
        List<String> clash = new ArrayList<>();
        for (int n = 0; n <= 12; n++) {
            StoryChapter each = story.chapter(n);
            if (each == null) {
                continue;
            }
            for (String id : each.npcs().keySet()) {
                Integer was = owner.put(id, n);
                if (was != null) {
                    clash.add(id + "(" + was + "·" + n + ")");
                }
            }
        }
        report.check("모든 장의 주민 id 가 서로 다름 " + clash, clash.isEmpty());
    }

    // ------------------------------------------------------------------ 일기장

    private static void diary(Report report, StoryManager story, CoinManager coins, CommandSourceStack source, StoryChapter chapter) {

        boolean balanced = true;
        int first = 0;
        int second = 0;
        for (String[] line : StoryBook.RESTORED) {
            balanced &= line[1].chars().filter(c -> c == '[').count() == line[1].chars().filter(c -> c == ']').count()
                    && !BANNED.matcher(line[1]).find();
            first += line[0].equals("1") ? 1 : 0;
            second += line[0].equals("2") ? 1 : 0;
        }
        report.check("되살린 글 — 그림의 다섯 단락 · 찢긴 아래쪽 " + second + "줄 · 괄호 짝 · 3장 박사가 읽은 글과 같음",
                balanced && first == 5 && second >= 4
                        && StoryBook.RESTORED.stream().anyMatch(l -> l[1].contains("[별우물]에 닿[을]"))
                        && StoryBook.RESTORED.stream().anyMatch(l -> l[1].contains("[별지기]의 경고")));

        UUID id = UUID.randomUUID();
        Bot reader = new Bot(source.getServer().overworld(), id, "ChapterFiveBot");
        coins.createPlayer(id, "ChapterFiveBot");
        StoryFixture.fresh(story, id);
        story.stepForTest(id, 5, 7);
        int before = StoryBook.payload(reader, StoryBook.DIARY, story).clues().size();
        story.stepForTest(id, 5, 8);
        List<StoryBook.Clue> after = StoryBook.payload(reader, StoryBook.DIARY, story).clues();
        story.finishForTest(id, 5);
        int done = StoryBook.payload(reader, StoryBook.DIARY, story).clues().size();
        report.check("일기장 창 — 금고 전(" + before + ")엔 그림만 · 마지막 장을 찾으면 되살린 글(" + after.size() + ") · 장을 끝내도 그대로",
                before == 0 && after.size() == StoryBook.RESTORED.size() && done == after.size()
                        && after.getFirst().meaning().equals("1") && after.getLast().meaning().equals("2"));
        story.reset(id);
    }

    // ------------------------------------------------------------------ 차례 맞추기 · set · 이어 하기(하늘 위)

    private static void order(Report report, ServerLevel level) {

        String json = """
                {"chapter": 98, "title": "시험", "opens": "2026-01-01", "start_npc": "captain",
                 "camp": {"world": "overworld", "pos": [%1$d.5, %2$d, %3$d.5]},
                 "steps": [
                   {"objective": {"type": "inspect_all", "world": "overworld", "text": "뚜껑", "spots": [
                     {"pos": [%1$d, %4$d, %3$d], "also": [[%1$d, %5$d, %3$d]], "becomes": "water"}]}},
                   {"objective": {"type": "inspect_order", "world": "overworld", "text": "별돌", "order": [2, 6, 0], "spots": [
                     %6$s]}},
                   {"set": [{"pos": [%1$d, %2$d, %7$d], "block": "chest[facing=north]"}],
                    "objective": {"type": "inspect", "world": "overworld", "pos": [%1$d, %2$d, %7$d], "text": "금고"}}
                 ]}
                """;
        List<BlockPos> stones = new ArrayList<>();
        StringBuilder spots = new StringBuilder();
        for (int i = 0; i < 7; i++) {
            BlockPos at = new BlockPos(X - 3 + i, Y, Z + 3);
            stones.add(at);
            spots.append(i == 0 ? "" : ",").append("{\"pos\": [").append(at.getX()).append(", ").append(at.getY()).append(", ")
                    .append(at.getZ()).append("], \"base\": \"chiseled_quartz_block\", \"becomes\": \"sea_lantern\"}");
        }
        BlockPos lid = new BlockPos(X, Y + 2, Z);
        BlockPos shaft = new BlockPos(X, Y + 1, Z);
        BlockPos safe = new BlockPos(X, Y, Z - 3);
        StoryChapter mini = StoryChapter.parseForTest(json.formatted(X, Y, Z, Y + 2, Y + 1, spots, Z - 3));
        StoryChapter.Objective goal = mini.steps().get(1).objective();

        Runnable lay = () -> {
            stones.forEach(p -> level.setBlockAndUpdate(p, Blocks.CHISELED_QUARTZ_BLOCK.defaultBlockState()));
            level.setBlockAndUpdate(lid, Blocks.SPRUCE_TRAPDOOR.defaultBlockState());
            level.setBlockAndUpdate(shaft, Blocks.DARK_OAK_PLANKS.defaultBlockState());
            level.setBlockAndUpdate(safe, Blocks.IRON_BLOCK.defaultBlockState());
        };
        lay.run();

        int wrongFirst = StoryManager.press(level, goal, 0, stones.get(0));
        boolean untouched = lit(level, stones).isEmpty();
        int one = StoryManager.press(level, goal, 0, stones.get(2));
        int again = StoryManager.press(level, goal, 1, stones.get(2));
        int two = StoryManager.press(level, goal, 1, stones.get(6));
        List<Integer> litTwo = lit(level, stones);
        int wrong = StoryManager.press(level, goal, 2, stones.get(1));
        List<Integer> afterWrong = lit(level, stones);
        int elsewhere = StoryManager.press(level, goal, 0, safe);
        report.check("차례 맞추기 — 처음에 틀림(" + wrongFirst + ", 그대로) · Ⅲ(" + one + ") · 같은 돌 다시(" + again + ") · Ⅶ(" + two + ", 빛남 "
                        + litTwo + ") · 틀림(" + wrong + ", 모두 꺼짐 " + afterWrong + ") · 딴 데(" + elsewhere + ")",
                wrongFirst == 0 && untouched && one == 1 && again == StoryManager.PRESS_SAME && two == 2 && litTwo.equals(List.of(2, 6))
                        && wrong == 0 && afterWrong.isEmpty() && elsewhere == StoryManager.PRESS_NONE);
        int a = StoryManager.press(level, goal, 0, stones.get(2));
        int b = StoryManager.press(level, goal, a, stones.get(6));
        int c = StoryManager.press(level, goal, b, stones.get(0));
        int over = StoryManager.press(level, goal, c, stones.get(3));
        report.check("Ⅲ · Ⅶ · Ⅰ 끝까지 → 3 · 셋이 빛남 " + lit(level, stones) + " · 다 맞춘 뒤엔 안 받음",
                c == 3 && lit(level, stones).equals(List.of(0, 2, 6)) && over == StoryManager.PRESS_NONE);

        // 새 판에서 이어 함 — 원본 땅 모양(다 닫힘)에서 지난 단계의 바뀐 칸을 다시 놓는다
        lay.run();
        StoryManager.replayForTest(level, mini, 1, 2);
        boolean midway = level.getBlockState(lid).is(Blocks.WATER) && level.getBlockState(shaft).is(Blocks.WATER)
                && lit(level, stones).equals(List.of(2, 6)) && level.getBlockState(safe).is(Blocks.IRON_BLOCK);
        lay.run();
        StoryManager.replayForTest(level, mini, 2, 0);
        boolean after = level.getBlockState(lid).is(Blocks.WATER) && lit(level, stones).equals(List.of(0, 2, 6))
                && level.getBlockState(safe).is(Blocks.CHEST);
        lay.run();
        StoryManager.replayForTest(level, mini, 0, 0);
        boolean start = level.getBlockState(lid).is(Blocks.SPRUCE_TRAPDOOR) && lit(level, stones).isEmpty();
        report.check("이어 하기 — 별돌 둘 누른 때(뚜껑 열림 · 둘 빛남 · 금고 닫힘 " + midway + ") · 금고 단계(셋 · 상자 " + after
                + ") · 처음(그대로 " + start + ")", midway && after && start);

        stones.forEach(p -> level.setBlockAndUpdate(p, Blocks.AIR.defaultBlockState()));
        for (BlockPos p : List.of(lid, shaft, safe)) {
            level.setBlockAndUpdate(p, Blocks.AIR.defaultBlockState());
        }
    }

    /** 빛나는(바다 랜턴) 별돌 번호. */
    private static List<Integer> lit(ServerLevel level, List<BlockPos> stones) {
        List<Integer> out = new ArrayList<>();
        for (int i = 0; i < stones.size(); i++) {
            if (level.getBlockState(stones.get(i)).is(Blocks.SEA_LANTERN)) {
                out.add(i);
            }
        }
        return out;
    }

    private static void force(ServerLevel level, boolean on) {
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                level.setChunkForced((X >> 4) + dx, (Z >> 4) + dz, on);
            }
        }
    }

    // ------------------------------------------------------------------ 프롤로그 땅(PC)

    private static void pc(Report report, StoryManager story, CoinManager coins, CommandSourceStack source, StoryChapter chapter) {

        if (!Expedition.hasTemplate(source.getServer(), chapter.land())) {
            return;
        }
        story.forceOpen(5);
        StoryMode mode = story.mode();
        mode.standIn(null);
        UUID id = UUID.randomUUID();
        Bot outside = new Bot(source.getServer().overworld(), id, "ChapterFiveBot");
        coins.createPlayer(id, "ChapterFiveBot");
        StoryFixture.fresh(story, id);
        for (int n = 1; n <= 4; n++) {
            story.finishForTest(id, n);
        }
        StoryMode.Run run = mode.enter(List.of(outside), 5, Difficulty.NORMAL, false);
        report.check("시작 → 판이 열리고 바닷가 마을로", run != null && run.level() != null && story.step(id, 5) == 0);
        if (run == null || run.level() == null) {
            return;
        }
        ServerLevel sea = run.level();
        int[][] areas = {{-482, -935}, {-447, -960}, {-44, -78}, {-61, -86}};
        for (int[] at : areas) {
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    sea.setChunkForced((at[0] >> 4) + dx, (at[1] >> 4) + dz, true);
                }
            }
        }
        Bot diver = new Bot(sea, id, "ChapterFiveBot");
        mode.standIn(diver);
        diver.snapTo(chapter.camp().x(), chapter.camp().y(), chapter.camp().z(), chapter.camp().yaw(), 0);
        SelfTest.online(diver, true);
        story.keepNpcsAndProps();
        BlockState lid = sea.getBlockState(new BlockPos(-44, 49, -78));
        report.check("숨은 방이 파임 — 선장실 문 자리 물 · 바닥 뚜껑 · 방 안 물 · 별돌 · 금고 쇠판",
                sea.getBlockState(new BlockPos(-44, 50, -81)).is(Blocks.WATER) && lid.is(Blocks.SPRUCE_TRAPDOOR)
                        && sea.getBlockState(new BlockPos(-44, 44, -78)).is(Blocks.WATER)
                        && sea.getBlockState(new BlockPos(-47, 43, -81)).is(Blocks.CHISELED_STONE_BRICKS)
                        && sea.getBlockState(new BlockPos(-44, 43, -75)).is(Blocks.IRON_BLOCK));
        report.check("이야기 몹만 — 난이도는 평화로움이 아님 · 저절로 생기는 몬스터 꺼짐",
                sea.getDifficulty() != net.minecraft.world.Difficulty.PEACEFUL && !sea.getGameRules().get(GameRules.SPAWN_MONSTERS));
        long here = sea.getEntities(EntityTypeTest.forClass(net.minecraft.world.entity.LivingEntity.class),
                new AABB(new BlockPos(-447, 64, -960)).inflate(12),
                e -> e.entityTags().contains(StoryManager.npcTag("c5_doctor")) || e.entityTags().contains(StoryManager.npcTag("c5_danbi_house"))).size();
        report.check("첫 단계 — 박사 · 단비가 박사의 집에", here == 2);
        List<String> badNpc = new ArrayList<>();
        for (StoryChapter.Npc npc : chapter.npcs().values()) {
            BlockPos feet = npc.blockPos();
            boolean floor = !sea.getBlockState(feet.below()).getCollisionShape(sea, feet.below()).isEmpty();
            boolean body = sea.getBlockState(feet).getCollisionShape(sea, feet).isEmpty();
            boolean head = sea.getBlockState(feet.above()).getCollisionShape(sea, feet.above()).isEmpty();
            if (!floor || !body || !head) {
                badNpc.add(npc.id() + "(" + feet.toShortString() + " f=" + floor + " b=" + body + " h=" + head + " blk="
                        + sea.getBlockState(feet.below()).getBlock().getName().getString() + "/"
                        + sea.getBlockState(feet).getBlock().getName().getString() + "/"
                        + sea.getBlockState(feet.above()).getBlock().getName().getString() + ")");
            }
        }
        report.check("5장 주민 " + chapter.npcs().size() + "명 모두 발밑 단단 · 몸/머리 비어 있음 " + badNpc, badNpc.isEmpty());
        // 판 소품 — 5장(story0)에 설산(story1) 소품이 섞이지 않아야 한다
        report.check("5장 판 소품 — 설산(story1) 소품이 섞이지 않음",
                !story.runProps(5).containsKey(new BlockPos(-1719, 186, 1703))
                        && !story.runProps(5).containsKey(new BlockPos(-1770, 125, 1744)));
        mode.standIn(null);
        SelfTest.online(diver, false);
        mode.exit(diver, StoryMode.Reason.LEFT);
        for (int[] at : areas) {
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    sea.setChunkForced((at[0] >> 4) + dx, (at[1] >> 4) + dz, false);
                }
            }
        }
        story.reset(id);
    }
}
