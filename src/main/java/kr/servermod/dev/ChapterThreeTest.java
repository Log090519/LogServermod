package kr.servermod.dev;

import kr.servermod.ServerMod;
import kr.servermod.coin.CoinManager;
import kr.servermod.dev.SelfTest.Bot;
import kr.servermod.dev.SelfTest.Report;
import kr.servermod.name.TitleCatalog;
import kr.servermod.story.Difficulty;
import kr.servermod.story.Expedition;
import kr.servermod.story.StoryChapter;
import kr.servermod.story.StoryManager;
import kr.servermod.story.StoryMode;
import kr.servermod.story.StoryScene;
import kr.servermod.story.StoryVolley;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.projectile.arrow.Arrow;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.level.levelgen.Heightmap;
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
 * /selftest chapter3 — 3장 「그믐」(12-03, 원정 이야기를 Claude 가 맡은 뒤 첫 장). 땅 없이 보는 것: 장 파일(단계 · 목표 · 단서 · 끝 보상 ·
 * 그믐 시계), 걷는 사람의 길이 이어지는지, 판 소품이 장끼리 섞이지 않는지(뒤 장이 이김 · 뒤 장 소품은 앞 장 판에 없음), 하늘 올려다보기,
 * 까마귀단 옷차림, 불화살 비(판마다 한 번 · 모닥불이 켜짐). 설산 땅이 있으면(PC) 판을 열어 소품 · 주민이 서는지도 본다.
 */
final class ChapterThreeTest {

    /** 청크를 붙잡아 둘 곳 — 3번 캠프 · 능선 · 굴 앞 · 비탈 · 산 중턱 텐트 · 산 밑 캠프. */
    private static final int[][] CHUNK_AREAS = {{-1716, 1701}, {-1676, 1688}, {-1642, 1745}, {-1635, 1764}, {-1622, 1874},
            {-1690, 1978}};

    /** 불화살 시험 자리(개발 월드 멀리 — 다른 시험과 안 겹치게). 높이는 그 자리 땅 위. */
    private static final int VOLLEY_X = 4008;
    private static final int VOLLEY_Z = 4008;

    private static final BlockPos BEACON = new BlockPos(-1719, 186, 1703);
    private static final BlockPos CANDLE = new BlockPos(-1715, 184, 1702);
    private static final BlockPos PACK = new BlockPos(-1717, 183, 1699);
    private static final BlockPos OLD_FIRE = new BlockPos(-1716, 183, 1699);

    /** 사람에게 보이는 글에 쓰지 않는 것(12-03 규칙) — 긴 줄표, 「을(를)」 꼴 토씨. */
    private static final Pattern BANNED = Pattern.compile("—|\\((을|를|이|가|은|는|와|과)\\)");

    private ChapterThreeTest() {
    }

    static int run(CommandSourceStack source, StoryManager story, CoinManager coins) {

        // config 에 고쳐 보던 3장이 있으면 모드 안 진짜 3장보다 먼저 읽힌다 — 치우고 다시 읽는다
        try {
            Files.deleteIfExists(FabricLoader.getInstance().getConfigDir().resolve(ServerMod.MOD_ID + "-story").resolve("chapter_03.json"));
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
        StoryFixture.realChapterOne(story);
        Report report = new Report(source);
        StoryChapter chapter = story.chapter(3);

        report.check("진짜 3장 읽음 — 그믐 · 12단계 · 12-19 · 설산 땅 · 그믐 자정(114000)",
                chapter != null && chapter.title().equals("그믐") && chapter.steps().size() == 12
                        && chapter.opens().toString().equals("2026-12-19") && chapter.land() == Expedition.SNOW && chapter.night()
                        && chapter.nightClock() == StoryChapter.NEW_MOON_MIDNIGHT && chapter.nightClock() == 114000
                        && "captain".equals(chapter.startNpc()));
        if (chapter == null) {
            return report.finish("3장");
        }
        data(report, chapter);
        walks(report, chapter);
        props(report, story);
        lookUp(report, source.getServer().overworld());
        crow(report, source.getServer().overworld());
        volley(report, story, coins, source, chapter);
        return report.finish("3장(준비)");
    }

    // ------------------------------------------------------------------ 장 파일

    private static void data(Report report, StoryChapter chapter) {

        List<StoryChapter.Step> steps = chapter.steps();
        String[] types = {"talk", "inspect", "look_up", "inspect_all", "go", "go", "kill", "go", "talk", "talk", "read", "talk"};
        StringBuilder got = new StringBuilder();
        boolean same = true;
        for (int i = 0; i < steps.size(); i++) {
            String type = steps.get(i).objective().type();
            got.append(i).append(':').append(type).append(' ');
            same &= type.equals(types[i]);
        }
        report.check("목표 차례 — 단비 · 짐 · 하늘 · 불 끄기 · 능선 · 굴 앞 · 싸움 · 텐트 · 썰매꾼 · 박사 · 일기장 · 한겨울 " + got, same);

        StoryChapter.Npc hidden = chapter.npcs().get("danbi_hidden");
        report.check("0단계엔 이름표 「???」(아직 이름을 모름) · 1단계부터 단비",
                hidden != null && hidden.name().equals("???") && hidden.toStep() == 0 && "danbi_hidden".equals(steps.getFirst().objective().npc())
                        && chapter.npcs().get("danbi_tent").name().equals("단비") && chapter.npcs().get("danbi_tent").fromStep() == 1);
        StoryChapter.Objective look = steps.get(2).objective();
        report.check("하늘 올려다보기(2) — 판 월드", look.world() == Expedition.KEY);
        StoryChapter.Objective fire = steps.get(3).objective();
        report.check("불 끄기(3) — 봉화 · 초 두 곳, 끄면 꺼진 블록으로",
                fire.spots().size() == 2 && fire.spots().get(0).at().getFirst().equals(BEACON)
                        && "campfire[lit=false]".equals(fire.spots().get(0).becomes())
                        && fire.spots().get(1).at().getFirst().equals(CANDLE)
                        && "candle[candles=3,lit=false]".equals(fire.spots().get(1).becomes()));
        report.check("짐 상자(1) — 텐트 앞 상자", PACK.equals(steps.get(1).objective().pos()));
        boolean propsLit = chapter.props().stream().anyMatch(p -> p.pos().equals(BEACON) && p.block().equals("campfire[lit=true]"))
                && chapter.props().stream().anyMatch(p -> p.pos().equals(CANDLE) && p.block().equals("candle[candles=3,lit=true]"))
                && chapter.props().stream().anyMatch(p -> p.pos().equals(PACK) && p.block().startsWith("chest"))
                && chapter.props().stream().anyMatch(p -> p.pos().equals(OLD_FIRE) && p.block().equals("campfire[lit=false]"));
        report.check("소품 — 켜진 봉화 · 켜진 초 · 짐 상자 · 2장부터 꺼진 모닥불", propsLit);

        StoryChapter.Volley volley = steps.get(5).flow().volley();
        report.check("불화살(5) — 3번 캠프 과녁 · 16발 · 봉화와 옛 모닥불에 불",
                volley != null && volley.world() == Expedition.KEY && volley.count() == 16 && volley.burn() > 0
                        && volley.target().distanceTo(new Vec3(-1717.5, 183, 1701.5)) < 0.01
                        && volley.ignite().contains(BEACON) && volley.ignite().contains(OLD_FIRE)
                        && steps.stream().filter(s -> s.flow().volley() != null).count() == 1);

        StoryChapter.Step fight = steps.get(6);
        report.check("싸움(6) — 까마귀단 옷차림 약탈자 4 · 비탈",
                fight.spawn() != null && fight.spawn().entity().equals("pillager") && "crow".equals(fight.spawn().outfit())
                        && fight.objective().entity().equals("pillager") && fight.objective().count() == 4);

        report.check("단서 — 불 끄기(3) 9번 하나만", steps.get(3).clue() == 9 && steps.stream().filter(s -> s.clue() > 0).count() == 1);
        report.check("산 밑 캠프로 썰매(9) — 처음 한 번 옮김 · 일기장 펼치기(10)",
                steps.get(9).warp() != null && steps.get(9).warp().first() && !steps.get(9).warp().stay()
                        && steps.get(10).objective().item().equals("log_servermod:story_diary"));
        report.check("장 끝(11)은 마지막 단계 하나만", steps.get(11).finish() && steps.stream().filter(StoryChapter.Step::finish).count() == 1);
        boolean spots = true;
        for (int i = 0; i < steps.size(); i++) {
            spots &= steps.get(i).warp() != null; // 다시 들어오거나 쓰러졌을 때 데려다줄 자리
        }
        report.check("모든 단계에 돌아올 자리(spot · warp)", spots);

        report.check("장면 — 도착 제목 「3장 / 그믐」 · 장 끝 END",
                "그믐".equals(steps.getFirst().scenes().getFirst().shots().getFirst().title())
                        && "3장".equals(steps.getFirst().scenes().getFirst().shots().getFirst().text())
                        && StoryScene.holds(chapter.endScenes()) && chapter.endScenes().getLast().shots().getLast().title().equals("END"));
        report.check("끝 보상 잎 4,500 · 칭호 [그믐달]이 원정 칭호에 있음",
                chapter.endReward().leaves() == 4500 && "new_moon".equals(chapter.endReward().title())
                        && TitleCatalog.STORY.stream().anyMatch(t -> t.id().equals("new_moon") && t.text().equals("그믐달")));

        // 목표가 가리키는 주민 · 장소가 있고, 그 단계에 서 있는지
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

        // 단비 · 한겨울은 단계마다 꼭 한 명씩
        List<String> crowd = new ArrayList<>();
        for (int i = 0; i < steps.size(); i++) {
            for (String skin : new String[]{"log_servermod:entity/story/danbi", "log_servermod:entity/story/han_gyeoul"}) {
                int here = 0;
                for (StoryChapter.Npc npc : chapter.npcs().values()) {
                    if (skin.equals(npc.skin()) && onStage(npc, i)) {
                        here++;
                    }
                }
                if (here != 1) {
                    crowd.add(i + ":" + skin.substring(skin.lastIndexOf('/') + 1) + "=" + here);
                }
            }
        }
        report.check("단비 · 한겨울이 단계마다 한 명씩 " + crowd, crowd.isEmpty());

        // 사람에게 보이는 글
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
        report.check("혼잣말(나) " + thoughts + "줄 · 단비 · 박사 대사가 있음", thoughts >= 8
                && lines.stream().anyMatch(l -> l.speaker().equals("단비")) && lines.stream().anyMatch(l -> l.speaker().equals("별지기 박사")));
    }

    /** 판 월드 주민이 그 단계에 서 있는지(from_step · to_step, 없으면 -1). */
    private static boolean onStage(StoryChapter.Npc npc, int step) {
        return (npc.fromStep() < 0 || step >= npc.fromStep()) && (npc.toStep() < 0 || step <= npc.toStep());
    }

    // ------------------------------------------------------------------ 걷는 길

    private static void walks(Report report, StoryChapter chapter) {

        List<String> bad = new ArrayList<>();
        int walkers = 0;
        for (StoryChapter.Npc npc : chapter.npcs().values()) {
            if (npc.walk() == null) {
                continue;
            }
            walkers++;
            List<Vec3> path = npc.walk().path();
            Vec3 end = path.getLast();
            if (end.distanceTo(new Vec3(npc.x(), npc.y(), npc.z())) > 0.01) {
                bad.add(npc.id() + " 끝");
            }
            // 걷기 시작하는 점 = 앞 단계의 같은 사람이 서 있던 자리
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
                if (path.get(i).distanceTo(path.get(i - 1)) > 14) {
                    bad.add(npc.id() + " 띄엄 " + i);
                }
            }
        }
        report.check("걷는 사람 " + walkers + " — 앞 자리에서 이어 걷고 설 자리에서 끝남 " + bad, walkers == 6 && bad.isEmpty());
    }

    // ------------------------------------------------------------------ 판 소품

    private static void props(Report report, StoryManager story) {

        for (int n = 1; n <= 3; n++) {
            story.forceOpen(n);
        }
        Map<BlockPos, BlockState> two = story.runProps(2);
        Map<BlockPos, BlockState> three = story.runProps(3);
        Map<BlockPos, BlockState> one = story.runProps(1);
        report.check("판 소품 — 같은 자리는 뒤 장(2장 쇠사슬 자리에 3장 봉화)",
                two.get(BEACON) != null && two.get(BEACON).is(Blocks.IRON_CHAIN)
                        && three.get(BEACON) != null && three.get(BEACON).is(Blocks.CAMPFIRE) && three.get(BEACON).getValue(CampfireBlock.LIT));
        report.check("판 소품 — 뒤 장 소품은 앞 장 판에 없음(2장 판에 3장 초 · 짐 상자 없음, 1장 판에 2장 동굴 상자 없음)",
                !two.containsKey(CANDLE) && !two.containsKey(PACK) && three.containsKey(CANDLE) && three.containsKey(PACK)
                        && !one.containsKey(new BlockPos(-1663, 160, 1747)) && two.containsKey(new BlockPos(-1663, 160, 1747)));
        report.check("판 소품 — 앞 장이 꾸민 자리는 이어서(3장 판에 2장 동굴 상자 · 1장 깃발 캠프)",
                three.containsKey(new BlockPos(-1663, 160, 1747)) && three.containsKey(new BlockPos(-1622, 163, 1789)));
    }

    // ------------------------------------------------------------------ 하늘 올려다보기

    private static void lookUp(Report report, ServerLevel overworld) {

        Bot bot = new Bot(overworld, UUID.randomUUID(), "ChapterThreeSky");
        bot.snapTo(VOLLEY_X + 0.5, 300, VOLLEY_Z + 0.5, 0, 0);
        bot.setXRot(-60);
        boolean up = StoryManager.looksUp(bot);
        bot.setXRot(-20);
        boolean level = StoryManager.looksUp(bot);
        bot.setXRot(StoryManager.LOOK_UP_PITCH);
        boolean edge = StoryManager.looksUp(bot);
        report.check("하늘 올려다보기 — 60도 위는 됨 · 20도는 안 됨 · 40도부터", up && !level && edge);
        bot.discard();
    }

    // ------------------------------------------------------------------ 까마귀단

    private static void crow(Report report, ServerLevel overworld) {

        Mob mob = EntityTypes.PILLAGER.create(overworld, EntitySpawnReason.COMMAND);
        if (mob == null) {
            report.check("까마귀단 — 약탈자를 만들지 못함", false);
            return;
        }
        StoryManager.crow(mob);
        var head = mob.getItemBySlot(EquipmentSlot.HEAD);
        var chest = mob.getItemBySlot(EquipmentSlot.CHEST);
        DyedItemColor dye = head.get(DataComponents.DYED_COLOR);
        report.check("까마귀단 — 검은 가죽 두건 · 웃옷(안 닳음) · 이름은 가까이서만 · 표시",
                head.is(Items.LEATHER_HELMET) && chest.is(Items.LEATHER_CHESTPLATE) && dye != null && dye.rgb() == 0x1B1B22
                        && head.has(DataComponents.UNBREAKABLE) && chest.has(DataComponents.DYED_COLOR)
                        && mob.getCustomName() != null && mob.getCustomName().getString().equals("까마귀단") && !mob.isCustomNameVisible()
                        && mob.entityTags().contains(StoryManager.TAG_CROW));
        mob.discard();
    }

    // ------------------------------------------------------------------ 불화살 비

    private static void volley(Report report, StoryManager story, CoinManager coins, CommandSourceStack source, StoryChapter chapter) {

        ServerLevel overworld = source.getServer().overworld();
        force(overworld, VOLLEY_X, VOLLEY_Z, true);
        overworld.getChunk(VOLLEY_X >> 4, VOLLEY_Z >> 4);
        // 땅 위 모닥불 — 화살이 그 둘레 땅에 꽂힌다
        BlockPos fireAt = new BlockPos(VOLLEY_X, overworld.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, VOLLEY_X, VOLLEY_Z), VOLLEY_Z);
        overworld.setBlockAndUpdate(fireAt, Blocks.CAMPFIRE.defaultBlockState().setValue(CampfireBlock.LIT, false));
        Vec3 target = Vec3.atBottomCenterOf(fireAt);
        StoryChapter.Volley test = new StoryChapter.Volley(Level.OVERWORLD, target, 4, 4, 1, List.of(fireAt));
        StoryVolley.resetForTest();
        boolean first = StoryVolley.fire(overworld, 3, 5, test);
        boolean again = StoryVolley.fire(overworld, 3, 5, test);
        boolean other = StoryVolley.fire(overworld, 3, 6, test);
        report.check("불화살 — 판 · 단계마다 한 번만(같은 단계 다시 들어와도 안 쏨)", first && !again && other && StoryVolley.runningForTest() == 2);
        StoryVolley.forget(overworld);
        report.check("불화살 — 판을 닫으면 잊음", StoryVolley.runningForTest() == 0);

        // 새로 만든 청크는 엔티티 영역을 따로(비동기로) 불러온다 — 그 전에 쏜 화살은 멈춘 채 안 보인다(게임에선 사람 둘레라 늘 살아 있음).
        // 붙잡아 둔 3×3 청크(과녁 · 화살이 출발하는 동쪽 · 앞 시험 화살이 남았을 곳)가 다 살아날 때까지 기다렸다가 쏜다.
        List<BlockPos> chunks = new ArrayList<>();
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                chunks.add(fireAt.offset(dx * 16, 0, dz * 16));
            }
        }
        whenTicking(overworld, chunks, 200, () -> {
            // 개발 월드는 시험마다 이어 쓴다 — 앞 시험이 남긴 화살부터 치운다
            overworld.getEntities(EntityTypeTest.forClass(Arrow.class), new AABB(fireAt).inflate(32, 64, 32),
                    a -> a.entityTags().contains(StoryManager.TAG_VOLLEY)).forEach(Arrow::discard);
            StoryVolley.fire(overworld, 3, 5, test);
            AABB around = new AABB(fireAt).inflate(24, 40, 24);
            // 날아가는 중(쏜 뒤 6틱, 26칸 위에서 아직 안 닿음) — 불붙어 있다. 닿은 뒤엔 물 · 비에서 꺼질 수 있어(이 자리는 바다) 여기서 본다
            SelfTest.later(6, () -> {
                List<Arrow> flying = overworld.getEntities(EntityTypeTest.forClass(Arrow.class), around,
                        a -> a.entityTags().contains(StoryManager.TAG_VOLLEY));
                long burning = flying.stream().filter(Arrow::isOnFire).count();
                report.check("불화살 날아가는 중 " + flying.size() + "발 · 불붙음 " + burning, flying.size() == 4 && burning == 4);
            });
            SelfTest.later(40, () -> {
                List<Arrow> arrows = overworld.getEntities(EntityTypeTest.forClass(Arrow.class), around,
                        a -> a.entityTags().contains(StoryManager.TAG_VOLLEY));
                BlockState fire = overworld.getBlockState(fireAt);
                long kept = arrows.stream().filter(a -> a.pickup == net.minecraft.world.entity.projectile.arrow.AbstractArrow.Pickup.DISALLOWED).count();
                boolean lit = fire.is(Blocks.CAMPFIRE) && fire.getValue(CampfireBlock.LIT);
                report.check("불화살 " + arrows.size() + "발 떨어짐(못 주움 " + kept + ") · 모닥불이 켜짐 " + lit,
                        arrows.size() == 4 && kept == 4 && lit);
                arrows.forEach(Arrow::discard);
                StoryVolley.forget(overworld);
                overworld.setBlockAndUpdate(fireAt, Blocks.AIR.defaultBlockState());
                force(overworld, fireAt.getX(), fireAt.getZ(), false);
                land(report, story, coins, source, chapter);
            });
        });
    }

    /** 그 자리들의 엔티티가 다 살아 있으면(움직이고 보이면) 한다. 5틱마다 보고 tries 번 넘으면 그냥 한다(시험이 실패로 알린다). */
    private static void whenTicking(ServerLevel level, List<BlockPos> at, int tries, Runnable then) {
        if (tries <= 0 || at.stream().allMatch(level::isPositionEntityTicking)) {
            then.run();
            return;
        }
        SelfTest.later(5, () -> whenTicking(level, at, tries - 1, then));
    }

    private static void force(ServerLevel level, int x, int z, boolean on) {
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                level.setChunkForced((x >> 4) + dx, (z >> 4) + dz, on);
            }
        }
    }

    // ------------------------------------------------------------------ 설산 땅(PC)

    private static void land(Report report, StoryManager story, CoinManager coins, CommandSourceStack source, StoryChapter chapter) {

        if (!Expedition.hasTemplate(source.getServer())) {
            report.finish("3장");
            return;
        }
        StoryMode mode = story.mode();
        mode.standIn(null);
        UUID id = UUID.randomUUID();
        Bot outside = new Bot(source.getServer().overworld(), id, "ChapterThreeBot");
        coins.createPlayer(id, "ChapterThreeBot");
        StoryFixture.fresh(story, id);
        story.finishForTest(id, 1);
        story.finishForTest(id, 2);
        StoryMode.Run run = mode.enter(List.of(outside), 3, Difficulty.NORMAL, false);
        report.check("시작 → 판이 열리고 3번 캠프로 · 첫 단계", run != null && run.level() != null && story.step(id, 3) == 0
                && !outside.teleports.isEmpty() && outside.teleports.getLast().position().distanceTo(
                new Vec3(chapter.camp().x(), chapter.camp().y(), chapter.camp().z())) < 0.01);
        if (run == null || run.level() == null) {
            report.finish("3장");
            return;
        }
        ServerLevel snow = run.level();
        for (int[] at : CHUNK_AREAS) {
            force(snow, at[0], at[1], true);
        }
        SelfTest.later(40, () -> {
            Bot climber = new Bot(snow, id, "ChapterThreeBot");
            mode.standIn(climber);
            climber.snapTo(chapter.camp().x(), chapter.camp().y(), chapter.camp().z(), chapter.camp().yaw(), 0);
            SelfTest.online(climber, true);
            story.keepNpcsAndProps();
            BlockState beacon = snow.getBlockState(BEACON);
            report.check("3번 캠프 — 켜진 봉화(2장 쇠사슬 아님) · 켜진 초 · 짐 상자",
                    beacon.is(Blocks.CAMPFIRE) && beacon.getValue(CampfireBlock.LIT)
                            && snow.getBlockState(CANDLE).is(Blocks.CANDLE) && snow.getBlockState(PACK).is(Blocks.CHEST));
            List<String> wrong = new ArrayList<>();
            for (StoryChapter.Prop prop : chapter.props()) {
                BlockState state = snow.getBlockState(prop.pos());
                boolean hangs = prop.block().equals("barrier") || prop.block().startsWith("candle") || prop.block().startsWith("campfire");
                if (state.isAir()) {
                    wrong.add("빈칸 " + prop.pos().toShortString());
                } else if (!hangs && snow.getBlockState(prop.pos().below()).isAir()) {
                    wrong.add("공중 " + prop.pos().toShortString() + " " + prop.block());
                }
            }
            report.check("소품 " + chapter.props().size() + "개가 땅 위에 " + wrong, wrong.isEmpty());
            story.keepNpcsAndProps();
            List<String> missing = new ArrayList<>();
            for (String npc : List.of("danbi_hidden", "hw_c3")) {
                if (snow.getEntities(EntityTypeTest.forClass(net.minecraft.world.entity.LivingEntity.class),
                        new AABB(BlockPos.containing(chapter.camp().x(), chapter.camp().y(), chapter.camp().z())).inflate(16),
                        e -> e.entityTags().contains(StoryManager.npcTag(npc))).size() != 1) {
                    missing.add(npc);
                }
            }
            report.check("첫 단계 — 단비(???) · 한겨울이 3번 캠프에 " + missing, missing.isEmpty());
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
            report.check("3장 주민 " + chapter.npcs().size() + "명 모두 발밑 단단 · 몸/머리 비어 있음 " + badNpc, badNpc.isEmpty());
            climber.setXRot(-60F);
            report.check("3번 캠프에서 하늘 올려다보기(look_up) 가능", StoryManager.looksUp(climber));
            mode.standIn(null);
            SelfTest.online(climber, false);
            mode.exit(climber, StoryMode.Reason.LEFT);
            for (int[] at : CHUNK_AREAS) {
                force(snow, at[0], at[1], false);
            }
            report.finish("3장");
        });
    }
}
