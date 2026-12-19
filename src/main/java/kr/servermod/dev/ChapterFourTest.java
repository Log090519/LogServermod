package kr.servermod.dev;

import kr.servermod.ServerMod;
import kr.servermod.coin.CoinManager;
import kr.servermod.dev.SelfTest.Bot;
import kr.servermod.dev.SelfTest.Report;
import kr.servermod.name.TitleCatalog;
import kr.servermod.story.Difficulty;
import kr.servermod.story.Expedition;
import kr.servermod.story.StoryChapter;
import kr.servermod.story.StoryCollapse;
import kr.servermod.story.StoryEye;
import kr.servermod.story.StoryManager;
import kr.servermod.story.StoryMode;
import kr.servermod.story.StoryScene;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * /selftest chapter4 — 4장 「끊어진 다리」(12-03). 땅 없이 보는 것: 장 파일(단계 · 목표 · 단서 · 끝 보상 · 초승달 시계), 단비 · 한겨울이
 * 단계마다 한 명씩(한겨울은 마지막 단계에 없음 — 무너진 굴 너머에 남음), 걷는 길이 이어지는지, 판 소품이 앞 장 소품과 부딪치지 않는지,
 * 새 장치 셋을 개발 월드 하늘 위에서 직접 — 얼음 속의 눈(감김 → 숨소리 → 떠짐, 떠 있을 때 움직이면 되돌림 · 멈출 틈 · 대사 중 · 굴 밖),
 * 무너지는 굴(위층부터 메움 · 한 번만), 땅속 싸움 자리(하늘 쪽 땅 위가 아니라 그 높이 바닥). 땅이 있으면(PC) 판을 열어 땅속 무대가 파였는지.
 * 땅속 무대의 칸 배치는 {@code tools/story/fills_check.py 4} 가 본다(채우기를 칸 지도로 쌓아 길 · 자리 · 눈 · 문).
 */
final class ChapterFourTest {

    /** 시험 자리(개발 월드 하늘 위 — 다른 시험 · 3장 불화살 자리와 안 겹치게). */
    private static final int X = 4200;
    private static final int Y = 250;
    private static final int Z = 4200;

    private static final Pattern BANNED = Pattern.compile("—|\\((을|를|이|가|은|는|와|과)\\)");
    private static final String DANBI = "log_servermod:entity/story/danbi";
    private static final String HAN = "log_servermod:entity/story/han_gyeoul";

    private ChapterFourTest() {
    }

    static int run(CommandSourceStack source, StoryManager story, CoinManager coins) {

        try {
            Files.deleteIfExists(FabricLoader.getInstance().getConfigDir().resolve(ServerMod.MOD_ID + "-story").resolve("chapter_04.json"));
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
        StoryFixture.realChapterOne(story);
        Report report = new Report(source);
        StoryChapter chapter = story.chapter(4);

        report.check("진짜 4장 읽음 — 끊어진 다리 · 16단계 · 1-2 · 설산 땅 · 초승달 자정(138000)",
                chapter != null && chapter.title().equals("끊어진 다리") && chapter.steps().size() == 16
                        && chapter.opens().toString().equals("2027-01-02") && chapter.land() == Expedition.SNOW
                        && chapter.nightClock() == 138000 && "captain".equals(chapter.startNpc()));
        if (chapter == null) {
            return report.finish("4장");
        }
        data(report, chapter);
        people(report, chapter);
        // 주민 id 는 모든 장이 한 목록을 쓴다 — 같은 id 면 뒤 장 인물이 앞 장 판의 인물을 덮어써 사라진다(12-04 4장에서 실제로 겹쳤음)
        java.util.Map<String, Integer> owner = new java.util.HashMap<>();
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
        props(report, story, chapter);
        ServerLevel overworld = source.getServer().overworld();
        force(overworld, true);
        overworld.getChunk(X >> 4, Z >> 4);
        eye(report, overworld);
        collapse(report, overworld);
        caveSpawn(report, overworld);
        force(overworld, false);
        land(report, story, coins, source, chapter);
        return report.finish("4장(준비)");
    }

    // ------------------------------------------------------------------ 장 파일

    private static void data(Report report, StoryChapter chapter) {

        List<StoryChapter.Step> steps = chapter.steps();
        String[] types = {"talk", "go", "go", "inspect_all", "go", "inspect", "inspect", "go", "talk", "go", "inspect_all", "talk", "kill",
                "go", "go", "talk"};
        StringBuilder got = new StringBuilder();
        boolean same = true;
        for (int i = 0; i < steps.size(); i++) {
            got.append(i).append(':').append(steps.get(i).objective().type()).append(' ');
            same &= steps.get(i).objective().type().equals(types[i]);
        }
        report.check("목표 차례 " + got, same);

        StoryChapter.Objective door = steps.get(3).objective();
        report.check("별지기 문(3) — 3×3 판돌을 누르면 통째로 열림(air)",
                door.spots().size() == 1 && door.spots().getFirst().at().size() == 9 && "air".equals(door.spots().getFirst().becomes())
                        && door.spots().getFirst().at().stream().allMatch(p -> p.getX() == -1664));
        report.check("단서 — 끊어진 다리(6) 8번 하나만", steps.get(6).clue() == 8 && steps.stream().filter(s -> s.clue() > 0).count() == 1);

        StoryChapter.Eye eye = steps.get(7).flow().eye();
        StoryChapter.Place area = eye == null ? null : chapter.places().get(eye.area());
        report.check("얼음 속의 눈(7) — 얼음 굴 장소 · 7×3 칸 · 굴 들머리로 되돌림 · 쇠사슬 타고 옮겨 옴",
                eye != null && area != null && eye.open().size() == 21 && eye.closed().size() == 21 && eye.reset() != null
                        && inArea(area, eye.reset().x(), eye.reset().y(), eye.reset().z())
                        && eye.openTicks() > 20 && eye.closedMin() > 20 && eye.closedMax() >= eye.closedMin()
                        && steps.get(7).warp() != null && steps.get(7).warp().first()
                        && steps.stream().filter(s -> s.flow().eye() != null).count() == 1);
        StoryChapter.Place end = chapter.places().get(steps.get(7).objective().place());
        report.check("얼음 굴 끝이 눈이 보는 곳 안 · 들머리에서 40칸 넘게",
                end != null && area != null && inArea(area, end.x(), end.y(), end.z())
                        && new Vec3(end.x(), end.y(), end.z()).distanceTo(new Vec3(eye.reset().x(), eye.reset().y(), eye.reset().z())) > 40);

        StoryChapter.Step fight = steps.get(12);
        report.check("은신처 싸움(12) — 까마귀단 약탈자 6 · 땅속(cave)",
                fight.spawn() != null && fight.spawn().cave() && "crow".equals(fight.spawn().outfit()) && fight.spawn().entity().equals("pillager")
                        && fight.objective().count() == 6);

        StoryChapter.Collapse fall = steps.get(14).flow().collapse();
        StoryChapter.Place crevice = chapter.places().get(steps.get(13).objective().place());
        boolean safeOutside = fall != null && fall.safe() != null && !inside(fall, fall.safe().x(), fall.safe().y(), fall.safe().z());
        boolean placeOutside = crevice != null && fall != null && !inside(fall, crevice.x(), crevice.y(), crevice.z())
                && distanceToBox(fall, crevice.x(), crevice.z()) > crevice.radius();
        report.check("무너지는 틈(14) — 피할 자리 · 틈 장소는 무너지는 상자 밖 · 한 번만", safeOutside && placeOutside
                && steps.stream().filter(s -> s.flow().collapse() != null).count() == 1);

        report.check("밖으로 옮김(15) · 장 끝은 마지막 하나", steps.get(15).warp() != null && steps.get(15).finish()
                && steps.stream().filter(StoryChapter.Step::finish).count() == 1);
        boolean spots = steps.stream().allMatch(s -> s.warp() != null);
        report.check("모든 단계에 돌아올 자리", spots);
        report.check("장면 — 도착 제목 「4장 / 끊어진 다리」 · 장 끝 END",
                "끊어진 다리".equals(steps.getFirst().scenes().getFirst().shots().getFirst().title())
                        && "4장".equals(steps.getFirst().scenes().getFirst().shots().getFirst().text())
                        && StoryScene.holds(chapter.endScenes()) && chapter.endScenes().getLast().shots().getLast().title().equals("END"));
        report.check("끝 보상 잎 5,000 · 칭호 [돌아서지 않는 자]",
                chapter.endReward().leaves() == 5000 && "unturning".equals(chapter.endReward().title())
                        && TitleCatalog.STORY.stream().anyMatch(t -> t.id().equals("unturning") && t.text().equals("돌아서지 않는 자")));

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

        List<String> banned = new ArrayList<>();
        long thoughts = 0;
        List<StoryChapter.Line> lines = new ArrayList<>(chapter.endDialog());
        for (StoryChapter.Step step : steps) {
            lines.addAll(step.dialog());
            if (BANNED.matcher(step.objective().text()).find()) {
                banned.add(step.objective().text());
            }
            if (step.objective().spots() != null) {
                step.objective().spots().forEach(s -> lines.addAll(s.dialog()));
            }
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
        report.check("혼잣말(나) " + thoughts + "줄 · 한겨울의 고백 · 우두머리 목소리",
                thoughts >= 8 && lines.stream().anyMatch(l -> l.text().contains("그 사람이 별님이었다"))
                        && lines.stream().anyMatch(l -> l.speaker().equals("검은 두건") && l.text().contains("그믐에 꼭대기로")));
    }

    /** 장소 안(장 파일의 월드는 「판」이라 진짜 월드가 없다 — 거리만). */
    private static boolean inArea(StoryChapter.Place place, double x, double y, double z) {
        return new Vec3(x, y, z).distanceTo(new Vec3(place.x(), place.y(), place.z())) <= place.radius();
    }

    private static boolean inside(StoryChapter.Collapse c, double x, double y, double z) {
        return x >= Math.min(c.from().getX(), c.to().getX()) && x < Math.max(c.from().getX(), c.to().getX()) + 1
                && y >= Math.min(c.from().getY(), c.to().getY()) && y < Math.max(c.from().getY(), c.to().getY()) + 1
                && z >= Math.min(c.from().getZ(), c.to().getZ()) && z < Math.max(c.from().getZ(), c.to().getZ()) + 1;
    }

    private static double distanceToBox(StoryChapter.Collapse c, double x, double z) {
        double dx = Math.max(0, Math.max(Math.min(c.from().getX(), c.to().getX()) - x, x - (Math.max(c.from().getX(), c.to().getX()) + 1)));
        double dz = Math.max(0, Math.max(Math.min(c.from().getZ(), c.to().getZ()) - z, z - (Math.max(c.from().getZ(), c.to().getZ()) + 1)));
        return Math.sqrt(dx * dx + dz * dz);
    }

    private static boolean onStage(StoryChapter.Npc npc, int step) {
        return (npc.fromStep() < 0 || step >= npc.fromStep()) && (npc.toStep() < 0 || step <= npc.toStep());
    }

    // ------------------------------------------------------------------ 사람 · 길

    private static void people(Report report, StoryChapter chapter) {

        List<String> crowd = new ArrayList<>();
        int steps = chapter.steps().size();
        for (int i = 0; i < steps; i++) {
            for (String skin : new String[]{DANBI, HAN}) {
                int here = 0;
                for (StoryChapter.Npc npc : chapter.npcs().values()) {
                    if (skin.equals(npc.skin()) && onStage(npc, i)) {
                        here++;
                    }
                }
                int want = skin.equals(HAN) && i == steps - 1 ? 0 : 1;
                if (here != want) {
                    crowd.add(i + ":" + skin.substring(skin.lastIndexOf('/') + 1) + "=" + here);
                }
            }
        }
        report.check("단비는 단계마다 한 명 · 한겨울은 마지막(굴 밖)에 없음 " + crowd, crowd.isEmpty());

        List<String> bad = new ArrayList<>();
        int walkers = 0;
        for (StoryChapter.Npc npc : chapter.npcs().values()) {
            if (npc.walk() == null) {
                continue;
            }
            walkers++;
            List<Vec3> path = npc.walk().path();
            if (path.getLast().distanceTo(new Vec3(npc.x(), npc.y(), npc.z())) > 0.01) {
                bad.add(npc.id() + " 끝");
            }
            StoryChapter.Npc before = null;
            for (StoryChapter.Npc other : chapter.npcs().values()) {
                if (other != npc && npc.skin() != null && npc.skin().equals(other.skin()) && other.toStep() == npc.fromStep() - 1) {
                    before = other;
                }
            }
            if (before == null || path.getFirst().distanceTo(new Vec3(before.x(), before.y(), before.z())) > 0.01) {
                bad.add(npc.id() + " 시작");
            }
            for (int i = 1; i < path.size(); i++) {
                // 계단은 한 줄로(대각선 오르내림) 그어서 땅 위 길보다 길다 — 땅속 계단 30칸까지
                if (path.get(i).distanceTo(path.get(i - 1)) > (path.get(i).y < 158 || path.get(i - 1).y < 158 ? 45 : 14)) {
                    bad.add(npc.id() + " 띄엄 " + i);
                }
            }
        }
        report.check("걷는 사람 " + walkers + " — 앞 자리에서 이어 걷고 설 자리에서 끝남 " + bad, walkers >= 10 && bad.isEmpty());
    }

    // ------------------------------------------------------------------ 판 소품

    private static void props(Report report, StoryManager story, StoryChapter chapter) {

        for (int n = 1; n <= 4; n++) {
            story.forceOpen(n);
        }
        Map<BlockPos, BlockState> four = story.runProps(4);
        List<String> lost = new ArrayList<>();
        for (StoryChapter.Prop prop : chapter.props()) {
            BlockState got = four.get(prop.pos());
            if (got == null || got != StoryManager.propState(prop.block())) {
                lost.add(prop.pos().toShortString());
            }
        }
        report.check("4장 판 소품 " + chapter.props().size() + "개가 그대로(앞 장 소품과 안 부딪침) " + lost, lost.isEmpty());
        List<String> texts = new ArrayList<>();
        chapter.props().forEach(prop -> texts.add(prop.block()));
        chapter.fills().forEach(fill -> texts.add(fill.block()));
        for (StoryChapter.Step step : chapter.steps()) {
            if (step.flow().eye() != null) {
                step.flow().eye().open().forEach(c -> texts.add(c.block()));
                step.flow().eye().closed().forEach(c -> texts.add(c.block()));
            }
            if (step.flow().collapse() != null) {
                texts.add(step.flow().collapse().block());
            }
            if (step.objective().spots() != null) {
                step.objective().spots().stream().filter(sp -> sp.becomes() != null).forEach(sp -> texts.add(sp.becomes()));
            }
        }
        List<String> unread = new ArrayList<>();
        for (String text : texts.stream().distinct().toList()) {
            String id = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(StoryManager.propState(text).getBlock()).getPath();
            if (!id.equals(text.split("\\[")[0])) {
                unread.add(text + "→" + id);
            }
        }
        report.check("블록 글 " + texts.stream().distinct().count() + "가지가 다 읽힘 " + unread, unread.isEmpty());
        report.check("4장 판엔 앞 장 꾸밈도 이어서(2장 동굴 상자 · 3장 봉화) · 3장 판엔 4장 소품 없음",
                four.containsKey(new BlockPos(-1663, 160, 1747)) && four.containsKey(new BlockPos(-1719, 186, 1703))
                        && !story.runProps(3).containsKey(new BlockPos(-1770, 125, 1744)));
    }

    // ------------------------------------------------------------------ 얼음 속의 눈

    private static void eye(Report report, ServerLevel level) {

        List<StoryChapter.Cell> open = new ArrayList<>();
        List<StoryChapter.Cell> closed = new ArrayList<>();
        for (int dx = 0; dx < 3; dx++) {
            BlockPos at = new BlockPos(X + dx, Y + 2, Z - 3);
            open.add(new StoryChapter.Cell(at, dx == 1 ? "black_concrete" : "sea_lantern"));
            closed.add(new StoryChapter.Cell(at, "packed_ice"));
        }
        StoryChapter.Warp reset = new StoryChapter.Warp(Level.OVERWORLD, X + 0.5, Y, Z + 0.5, 90F, null, false, 0, true);
        StoryChapter.Eye eye = new StoryChapter.Eye(Level.OVERWORLD, "test", open, closed, 60, 50, 110, 20, reset);
        StoryEye.resetForTest();
        Bot bot = new Bot(level, UUID.randomUUID(), "ChapterFourEye");
        bot.snapTo(X + 0.5, Y, Z + 0.5, 0, 0);

        boolean first = !StoryEye.see(bot, level, 99, 7, eye, true, false);
        boolean closedShown = level.getBlockState(closed.getFirst().pos()).is(Blocks.PACKED_ICE);
        report.check("눈 — 처음엔 감김(얼음) · 감긴 동안 움직여도 됨", first && closedShown
                && StoryEye.phaseForTest(level, 99, 7) == StoryEye.Phase.CLOSED
                && moved(bot, level, eye, 1.0) == false);

        StoryEye.hurryForTest(level, 99, 7);
        StoryEye.see(bot, level, 99, 7, eye, true, false);
        StoryEye.tick();
        boolean warn = StoryEye.phaseForTest(level, 99, 7) == StoryEye.Phase.WARN;
        StoryEye.hurryForTest(level, 99, 7);
        StoryEye.see(bot, level, 99, 7, eye, true, false);
        StoryEye.tick();
        boolean opened = StoryEye.phaseForTest(level, 99, 7) == StoryEye.Phase.OPEN
                && level.getBlockState(open.getFirst().pos()).is(Blocks.SEA_LANTERN)
                && net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(level.getBlockState(open.get(1).pos()).getBlock()).getPath().equals("black_concrete");
        report.check("눈 — 숨소리 뒤 떠짐(바다 랜턴 · 검은 눈동자)", warn && opened);

        // 막 떠진 틈 — 움직여도 됨(그 자리가 멈춘 자리가 된다)
        boolean grace = !moved(bot, level, eye, 1.0);
        StoryEye.timerForTest(level, 99, 7, 30);
        boolean still = !StoryEye.see(bot, level, 99, 7, eye, true, false);
        boolean reading = !moved(bot, level, eye, 1.0, true, false);
        boolean outside = !moved(bot, level, eye, 1.0, false, false);
        StoryEye.see(bot, level, 99, 7, eye, true, false); // 굴로 돌아와 멈춤 — 여기가 멈춘 자리
        int before = bot.teleports.size();
        boolean caught = moved(bot, level, eye, 1.0);
        boolean back = bot.teleports.size() == before + 1 && bot.teleports.getLast().position().distanceTo(new Vec3(reset.x(), reset.y(), reset.z())) < 0.01;
        // 들켜서 돌아간 직후엔 유예 시간 동안 연쇄로 다시 들키지 않는다
        boolean postGrace = !moved(bot, level, eye, 1.0);
        report.check("눈 — 떠진 틈엔 괜찮고, 가만히 있으면 괜찮고, 대사 중 · 굴 밖은 안 봄",
                grace && still && reading && outside);
        report.check("눈 — 떠 있을 때 움직이면 들켜서 들머리로 · 직후 연쇄 들킴 방지", caught && back && postGrace);

        StoryEye.hurryForTest(level, 99, 7);
        StoryEye.see(bot, level, 99, 7, eye, true, false);
        StoryEye.tick();
        boolean shut = StoryEye.phaseForTest(level, 99, 7) == StoryEye.Phase.CLOSED && level.getBlockState(open.getFirst().pos()).is(Blocks.PACKED_ICE);
        for (int i = 0; i < 45; i++) {
            StoryEye.tick();
        }
        report.check("눈 — 다시 감김 · 아무도 안 보면 잊음", shut && StoryEye.phaseForTest(level, 99, 7) == null);
        for (StoryChapter.Cell cell : open) {
            level.setBlockAndUpdate(cell.pos(), Blocks.AIR.defaultBlockState());
        }
    }

    private static boolean moved(Bot bot, ServerLevel level, StoryChapter.Eye eye, double by) {
        return moved(bot, level, eye, by, false, true);
    }

    /** 옆으로 by 칸 옮긴 뒤 눈에게 보인다 — 들켰으면 true. */
    private static boolean moved(Bot bot, ServerLevel level, StoryChapter.Eye eye, double by, boolean reading, boolean inside) {
        bot.snapTo(bot.getX() + by, bot.getY(), bot.getZ(), bot.getYRot(), 0);
        return StoryEye.see(bot, level, 99, 7, eye, inside, reading);
    }

    // ------------------------------------------------------------------ 무너지는 굴

    private static void collapse(Report report, ServerLevel level) {

        BlockPos from = new BlockPos(X + 6, Y, Z + 6);
        BlockPos to = new BlockPos(X + 8, Y + 3, Z + 8);
        StoryChapter.Collapse c = new StoryChapter.Collapse(Level.OVERWORLD, from, to, "cobblestone", 4, null);
        StoryCollapse.resetForTest();
        boolean first = StoryCollapse.fire(level, 99, 14, c);
        boolean again = StoryCollapse.fire(level, 99, 14, c);
        StoryCollapse.tick();
        boolean topFirst = level.getBlockState(new BlockPos(X + 7, Y + 3, Z + 7)).is(Blocks.COBBLESTONE)
                && level.getBlockState(new BlockPos(X + 7, Y, Z + 7)).isAir();
        for (int i = 0; i < 5; i++) {
            StoryCollapse.tick();
        }
        boolean full = true;
        for (BlockPos pos : BlockPos.betweenClosed(from, to)) {
            full &= level.getBlockState(pos).is(Blocks.COBBLESTONE);
        }
        report.check("무너지는 굴 — 판 · 단계마다 한 번 · 위층부터 · 다 메움", first && !again && topFirst && full
                && StoryCollapse.runningForTest() == 0);
        for (BlockPos pos : BlockPos.betweenClosed(from, to)) {
            level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
        }
        StoryCollapse.resetForTest();
    }

    // ------------------------------------------------------------------ 땅속 싸움 자리

    private static void caveSpawn(Report report, ServerLevel level) {

        // 하늘 위에 작은 방: 바닥 Y-1 · 지붕 Y+4
        BlockPos a = new BlockPos(X - 12, Y - 1, Z - 12);
        BlockPos b = new BlockPos(X - 6, Y + 4, Z - 6);
        for (BlockPos pos : BlockPos.betweenClosed(a, b)) {
            boolean shell = pos.getY() == a.getY() || pos.getY() == b.getY();
            level.setBlockAndUpdate(pos, shell ? Blocks.STONE.defaultBlockState() : Blocks.AIR.defaultBlockState());
        }
        BlockPos mid = new BlockPos(X - 9, Y, Z - 9);
        StoryChapter.Spawn inCave = new StoryChapter.Spawn("pillager", mid, 2, "crow", true);
        StoryChapter.Spawn onTop = new StoryChapter.Spawn("pillager", mid, 2, "crow", false);
        BlockPos cave = StoryManager.standOnForTest(level, inCave, mid.getX(), mid.getZ());
        BlockPos sky = StoryManager.standOnForTest(level, onTop, mid.getX(), mid.getZ());
        BlockPos wall = StoryManager.standOnForTest(level, new StoryChapter.Spawn("pillager", new BlockPos(X - 30, Y, Z - 30), 2, null, true),
                X - 30, Z - 30);
        // 돌로 꽉 찬 벽 속 — 바닥은 있지만 몸이 들어갈 빈칸이 없어 안 세워야 한다
        BlockPos solidPos = new BlockPos(X - 20, Y, Z - 20);
        for (int dy = -4; dy <= 3; dy++) {
            level.setBlockAndUpdate(solidPos.offset(0, dy, 0), Blocks.STONE.defaultBlockState());
        }
        BlockPos inSolid = StoryManager.standOnForTest(level, new StoryChapter.Spawn("pillager", solidPos, 2, null, true),
                solidPos.getX(), solidPos.getZ());
        for (int dy = -4; dy <= 3; dy++) {
            level.setBlockAndUpdate(solidPos.offset(0, dy, 0), Blocks.AIR.defaultBlockState());
        }
        report.check("땅속 싸움 자리 — 그 높이 바닥(" + cave + ") · 보통은 지붕 위(" + sky + ") · 허공(" + wall + ") · 벽 속(" + inSolid + ") 안 세움",
                cave != null && cave.getY() == Y && sky != null && sky.getY() == Y + 5 && wall == null && inSolid == null);
        for (BlockPos pos : BlockPos.betweenClosed(a, b)) {
            level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
        }
    }

    private static void force(ServerLevel level, boolean on) {
        for (int dx = -2; dx <= 1; dx++) {
            for (int dz = -2; dz <= 1; dz++) {
                level.setChunkForced((X >> 4) + dx, (Z >> 4) + dz, on);
            }
        }
    }

    // ------------------------------------------------------------------ 설산 땅(PC)

    private static void land(Report report, StoryManager story, CoinManager coins, CommandSourceStack source, StoryChapter chapter) {

        if (!Expedition.hasTemplate(source.getServer())) {
            return;
        }
        StoryMode mode = story.mode();
        mode.standIn(null);
        UUID id = UUID.randomUUID();
        Bot outside = new Bot(source.getServer().overworld(), id, "ChapterFourBot");
        coins.createPlayer(id, "ChapterFourBot");
        StoryFixture.fresh(story, id);
        for (int n = 1; n <= 3; n++) {
            story.finishForTest(id, n);
        }
        StoryMode.Run run = mode.enter(List.of(outside), 4, Difficulty.NORMAL, false);
        report.check("시작 → 판이 열리고 산 중턱 텐트로", run != null && run.level() != null && story.step(id, 4) == 0);
        if (run == null || run.level() == null) {
            return;
        }
        ServerLevel snow = run.level();
        int[][] areas = {{-1622, 1874}, {-1621, 1794}, {-1660, 1744}, {-1690, 1744}, {-1720, 1744}, {-1750, 1744}, {-1765, 1735}};
        for (int[] at : areas) {
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    snow.setChunkForced((at[0] >> 4) + dx, (at[1] >> 4) + dz, true);
                }
            }
        }
        Bot climber = new Bot(snow, id, "ChapterFourBot");
        mode.standIn(climber);
        climber.snapTo(chapter.camp().x(), chapter.camp().y(), chapter.camp().z(), chapter.camp().yaw(), 0);
        SelfTest.online(climber, true);
        story.keepNpcsAndProps();
        report.check("땅속 무대가 파임 — 별지기 문 · 굴 · 골짜기 턱 · 얼음 굴 · 감긴 눈 · 은신처 · 바위 틈",
                snow.getBlockState(new BlockPos(-1664, 161, 1744)).is(Blocks.SEA_LANTERN)
                        && snow.getBlockState(new BlockPos(-1670, 161, 1744)).isAir()
                        && snow.getBlockState(new BlockPos(-1698, 139, 1744)).is(Blocks.STONE)
                        && snow.getBlockState(new BlockPos(-1720, 114, 1744)).isAir()
                        && snow.getBlockState(new BlockPos(-1723, 115, 1740)).is(Blocks.BLUE_ICE)
                        && snow.getBlockState(new BlockPos(-1765, 126, 1744)).isAir()
                        && (snow.getBlockState(new BlockPos(-1765, 135, 1729)).is(Blocks.LIGHT)
                                || snow.getBlockState(new BlockPos(-1765, 135, 1729)).isAir())
                        && snow.getBlockState(new BlockPos(-1765, 135, 1728)).isAir());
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
        report.check("4장 주민 " + chapter.npcs().size() + "명 모두 발밑 단단 · 몸/머리 비어 있음 " + badNpc, badNpc.isEmpty());
        long here = snow.getEntities(EntityTypeTest.forClass(net.minecraft.world.entity.LivingEntity.class),
                new AABB(BlockPos.containing(chapter.camp().x(), chapter.camp().y(), chapter.camp().z())).inflate(16),
                e -> e.entityTags().contains(StoryManager.npcTag("c4_danbi_tent")) || e.entityTags().contains(StoryManager.npcTag("c4_hw_tent"))).size();
        report.check("첫 단계 — 단비 · 한겨울이 텐트에", here == 2);
        mode.standIn(null);
        SelfTest.online(climber, false);
        mode.exit(climber, StoryMode.Reason.LEFT);
        for (int[] at : areas) {
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    snow.setChunkForced((at[0] >> 4) + dx, (at[1] >> 4) + dz, false);
                }
            }
        }
    }
}
