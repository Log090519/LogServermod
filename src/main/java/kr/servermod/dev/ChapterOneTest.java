package kr.servermod.dev;

import kr.servermod.coin.CoinManager;
import kr.servermod.dev.SelfTest.Bot;
import kr.servermod.dev.SelfTest.Report;
import kr.servermod.story.Difficulty;
import kr.servermod.story.Expedition;
import kr.servermod.story.StoryChapter;
import kr.servermod.story.StoryManager;
import kr.servermod.story.StoryMode;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.entity.monster.skeleton.Stray;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * /selftest chapter1 — 진짜 1장 장 파일 한 바퀴(11-08, 아직 배포 안 함). 설산 판을 열어 소품 · 주민이 정말 땅 위에 서는지, 단계를
 * 처음부터 끝까지 지나는지, 낮에 스트레이가 나와서 안 타 죽고 잡히는지, 잡다 나가면 다시 채워지는지 본다.
 * /selftest chapter1trial — 접속한 사람이 직접 해 보기(tools/story/chapter1_test.bat).
 */
final class ChapterOneTest {

    private static final int[][] CHUNK_AREAS = {{-1690, 1976}, {-1661, 1941}, {-1629, 1921}, {-1624, 1844}, {-1620, 1790}, {-1588, 1790}, {-1618, 1820}};

    private ChapterOneTest() {
    }

    static int run(CommandSourceStack source, StoryManager story, CoinManager coins) {

        StoryFixture.realChapterOne(story);
        Report report = new Report(source);
        StoryMode mode = story.mode();
        StoryChapter chapter = story.chapter(1);
        report.check("진짜 1장 읽음 — 빨간 깃발 · 17단계 · 11-09 · 설산 땅",
                chapter != null && chapter.title().equals("빨간 깃발") && chapter.steps().size() == 17
                        && chapter.opens().toString().equals("2026-11-09") && chapter.land() == Expedition.SNOW);
        // 장면(11-10) — 시험 봇은 모드가 없어 장면을 못 받는다. 그래도 아래 한 바퀴가 예전 그대로 지나가야 한다
        report.check("장면 읽음 — 캠프 도착 · 능선 · 눈보라(하얗게) · 깃발, 끝 둘(마지막은 어두운 채로), 떠날 때 어두워짐",
                chapter != null && chapter.steps().get(1).scenes().size() == 1 && chapter.steps().get(1).warp().fade() > 0
                        && chapter.steps().get(1).scenes().getFirst().shots().getFirst().title().equals("빨간 깃발")
                        && chapter.steps().get(7).scenes().size() == 1 && chapter.steps().get(7).scenes().getFirst().at() == Integer.MAX_VALUE
                        && chapter.steps().get(8).scenes().getFirst().shots().getFirst().color() == 0xFFFFFF
                        && !chapter.steps().get(8).scenes().getFirst().shots().getFirst().camera()
                        && chapter.steps().get(10).scenes().getFirst().shots().getLast().camera()
                        && chapter.steps().get(15).scenes().getFirst().shots().getLast().camera()
                        && chapter.endScenes().size() == 2 && chapter.endScenes().getFirst().at() == 5
                        && kr.servermod.story.StoryScene.holds(chapter.endScenes()));
        if (chapter == null || !Expedition.hasTemplate(source.getServer())) {
            return report.finish("1장 한 바퀴");
        }
        story.forceOpen(1);
        mode.standIn(null);
        source.getServer().getCommands().performPrefixedCommand(source.getServer().createCommandSourceStack(), "time set noon"); // 낮 — 스트레이가 햇빛에 타는지 봐야 한다

        UUID id = UUID.randomUUID();
        Bot outside = new Bot(source.getServer().overworld(), id, "ChapterBot");
        coins.createPlayer(id, "ChapterBot");
        StoryFixture.fresh(story, id);
        outside.setGameMode(GameType.SURVIVAL);
        StoryChapter.Npc captain = chapter.npcs().get("captain");
        outside.snapTo(captain.x(), captain.y(), captain.z() + 2, 0, 0);

        // 1.6.0 — 한겨울은 원정 창을 열지 않는다(11-19 사용자 "한겨울한테서 이야기 창이 나오는 버그"). 창은 어부만, 판 밖의 한겨울은 어부에게 보낸다
        report.check("한겨울은 원정 창을 안 엶 · 창은 어부가 엶", !captain.gate()
                && story.chapter(0).npcs().values().stream().anyMatch(StoryChapter.Npc::gate));
        int heard = outside.chat.size();
        story.talk(outside, "captain");
        report.check("판 밖에서 한겨울에게 말 걸면 어부에게 가 보라고 함", outside.chat.size() > heard
                && outside.chat.getLast().contains("소문 많은 어부에게 먼저 가 보게"));

        StoryMode.Run run = mode.enter(List.of(outside), 1, Difficulty.NORMAL, false);
        report.check("시작 → 판이 열리고 본 월드 단계부터", run != null && run.level() != null && story.step(id, 1) == 0);
        if (run == null || run.level() == null) {
            return report.finish("1장 한 바퀴");
        }
        ServerLevel snow = run.level();
        for (int[] at : CHUNK_AREAS) {
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    snow.setChunkForced((at[0] >> 4) + dx, (at[1] >> 4) + dz, true);
                }
            }
        }
        SelfTest.later(40, () -> flow(report, source, story, coins, chapter, run, snow, outside, id));
        return report.finish("1장 한 바퀴(준비)");
    }

    private static void flow(Report report, CommandSourceStack source, StoryManager story, CoinManager coins, StoryChapter chapter,
                             StoryMode.Run run, ServerLevel snow, Bot outside, UUID id) {

        StoryMode mode = story.mode();
        long before = coins.getCoins(id);

        // ---- 본 월드 — 말 걸기 · 묻기
        story.talk(outside, "captain");
        report.check("한겨울에게 말 걸고 묻기가 뜸(아직 1단계)", story.step(id, 1) == 0);
        story.answer(outside, 0);
        report.check("「간다」 → 설산 캠프로 · 장작 단계", story.step(id, 1) == 1 && !outside.teleports.isEmpty()
                && outside.teleports.getLast().newLevel() == snow);

        Bot climber = new Bot(snow, id, "ChapterBot");
        mode.standIn(climber);
        climber.snapTo(-1690.5, 93, 1978.5, 180, 0);

        // ---- 소품 · 주민 · 땅
        story.keepNpcsAndProps();
        int props = 0;
        List<String> wrong = new ArrayList<>();
        for (StoryChapter.Prop prop : chapter.props()) {
            BlockState state = snow.getBlockState(prop.pos());
            BlockState under = snow.getBlockState(prop.pos().below());
            if (state.isAir()) {
                wrong.add("빈칸 " + prop.pos().toShortString());
            } else if (!under.isSolid() && under.isAir()) {
                wrong.add("공중 " + prop.pos().toShortString() + " " + prop.block());
            } else {
                props++;
            }
        }
        report.check("소품 " + props + "/" + chapter.props().size() + " 이 땅 위에 놓임 " + wrong, wrong.isEmpty());
        report.check("소품 상태가 그대로 — 꺼진 모닥불",
                snow.getBlockState(new BlockPos(-1619, 164, 1791)).is(Blocks.CAMPFIRE)
                        && !snow.getBlockState(new BlockPos(-1619, 164, 1791)).getValue(net.minecraft.world.level.block.CampfireBlock.LIT));
        report.check("새 소품 — 캠프의 켜진 모닥불 · 눈 담긴 솥 · 쇠말뚝 · 돌무더기 · 부서진 썰매",
                snow.getBlockState(new BlockPos(-1689, 94, 1974)).is(Blocks.CAMPFIRE)
                        && snow.getBlockState(new BlockPos(-1689, 94, 1974)).getValue(net.minecraft.world.level.block.CampfireBlock.LIT)
                        && snow.getBlockState(new BlockPos(-1618, 163, 1792)).is(Blocks.POWDER_SNOW_CAULDRON)
                        && snow.getBlockState(new BlockPos(-1618, 158, 1820)).is(Blocks.BARRIER)
                        && snow.getBlockState(new BlockPos(-1632, 139, 1921)).is(Blocks.BARRIER)
                        && snow.getBlockState(new BlockPos(-1642, 128, 1935)).is(Blocks.BARRIER));
        // 3D 구조물 — 여섯(썰매 둘 · 돌무더기 · 쇠말뚝 · 텐트 · 깃발), 깃발은 깃대 하나 + 천 여섯 조각. 두 번 맞춰도 수가 그대로
        story.keepNpcsAndProps();
        long shown = snow.getEntities(EntityTypeTest.forClass(net.minecraft.world.entity.Display.ItemDisplay.class),
                d -> d.entityTags().contains(kr.servermod.ServerMod.MOD_ID + "_story_model")).size();
        report.check("3D 구조물 6개 = 표시 엔티티 12개(" + shown + ") · 밤 고정", chapter.models().size() == 6 && shown == 12 && chapter.night()
                && snow.isDarkOutside());
        for (StoryChapter.Npc npc : chapter.npcs().values()) {
            if (npc.world() != Expedition.KEY) {
                continue;
            }
            BlockPos feet = npc.blockPos();
            report.check("주민 " + npc.id() + " 발밑이 단단하고 머리 위가 비어 있음 (" + feet.toShortString() + ")",
                    snow.getBlockState(feet.below()).isSolid() && !snow.getBlockState(feet).isSolid()
                            && !snow.getBlockState(feet.above()).isSolid());
        }
        report.check("처음엔 캠프의 한겨울만 서 있음", count(snow, "hw_camp") == 1 && count(snow, "hw_ridge") == 0 && count(snow, "hw_last") == 0);
        // 1.6.0 — 한겨울은 주민이 아니라 스킨을 입은 사람 모양(11-19 사용자 "주민이 아닌 유저의 옷차림같이")
        report.check("캠프의 한겨울은 사람 모양 · 한겨울 스킨", figure(snow, "hw_camp"));
        ServerLevel overworld = source.getServer().overworld();
        if (overworld.isLoaded(chapter.npcs().get("captain").blockPos())) {
            report.check("본 월드 한겨울도 사람 모양 · 한겨울 스킨", figure(overworld, "captain"));
        }

        // ---- 설산 캠프 — 짐 확인(셋을 아무 순서로)
        List<StoryChapter.Spot> packs = chapter.steps().get(1).objective().spots();
        click(climber, snow, packs.get(1).at().getFirst());
        report.check("밧줄부터 봐도 됨 — 아직 짐 확인 단계, 화살표는 안 본 장작으로", story.step(id, 1) == 1
                && story.targetOf(climber).x() == packs.get(0).at().getFirst().getX() + 0.5);
        click(climber, snow, packs.get(1).at().getFirst());
        click(climber, snow, packs.get(2).at().getFirst());
        report.check("본 곳을 또 눌러도 · 둘만 봐선 안 넘어감", story.step(id, 1) == 1);
        click(climber, snow, packs.get(0).at().getLast());
        report.check("셋 다 봄(장작은 아무 칸이나) → 한겨울에게 말 걸기", story.step(id, 1) == 2);
        story.talk(climber, "hw_camp");
        report.check("한겨울 → 길가의 낡은 통", story.step(id, 1) == 3);
        story.keepNpcsAndProps();
        report.check("통 단계엔 두 한겨울이 다 있음(캠프 · 먼저 올라간 능선)", count(snow, "hw_camp") == 1 && count(snow, "hw_ridge") == 1);
        inspect(climber, snow, chapter, 3);
        report.check("통 → 부서진 썰매", story.step(id, 1) == 4);
        inspectAlso(climber, snow, chapter, 4);
        report.check("썰매 아무 칸이나 눌러도 → 능선까지 가기", story.step(id, 1) == 5);

        // ---- 능선 · 돌무더기 · 전투
        StoryChapter.Place ridge = chapter.places().get("ridge_mid");
        climber.snapTo(ridge.x(), ridge.y(), ridge.z() + 6, 0, 0);
        story.checkGo(climber);
        report.check("한겨울에게서 6칸 떨어진 데선 아직 아님", story.step(id, 1) == 5);
        go(climber, story, chapter, "ridge_mid");
        report.check("능선 중턱 → 돌무더기(아직 단서 3 전)", story.step(id, 1) == 6);
        story.keepNpcsAndProps();
        report.check("능선에 오면 캠프의 한겨울은 사라지고 능선의 한겨울이 섬", count(snow, "hw_camp") == 0 && count(snow, "hw_ridge") == 1);
        inspect(climber, snow, chapter, 6);
        report.check("돌무더기 → 눈 덮인 능선 · 단서 3", story.step(id, 1) == 7 && chapter.steps().get(7).clue() == 3
                && chapter.steps().get(6).clue() == 0);

        go(climber, story, chapter, "storm");
        report.check("눈보라 능선 → 잡기 단계", story.step(id, 1) == 8);
        climber.snapTo(-1622, 167, 1848, 0, 0);
        story.keepSpawns();
        report.check("멀리 있으면(접속 목록에 없으면) 아직 안 나옴", strays(snow).isEmpty());
        SelfTest.online(climber, true);
        story.keepSpawns();
        List<Stray> strays = strays(snow);
        // 싸움터 밖으로 나간 몹은 다시 안으로(11-12 사용자 "일부 몬스터가 밖으로 이탈")
        Stray runaway = strays.getFirst();
        runaway.snapTo(-1624 + 40.5, 167, 1844.5, 0, 0);
        story.keepSpawns();
        double away = Math.sqrt(runaway.distanceToSqr(-1623.5, runaway.getY(), 1844.5));
        report.check("40칸 밖으로 나간 스트레이를 싸움터 안으로 데려옴(" + Math.round(away) + "칸) · 더 불러내지 않음",
                away <= 9.5 && strays(snow).size() == 5 && runaway.hasHome());
        report.check("스트레이 5 마리가 땅 위에 나옴(낮)", strays.size() == 5 && strays.stream().allMatch(mob -> mob.onGround() || !snow.getBlockState(mob.blockPosition().below()).isAir()));

        SelfTest.later(100, () -> {
            List<Stray> alive = strays(snow);
            report.check("낮에 5초 지나도 안 타 죽음(남은 " + alive.size() + " · 불 붙은 수 "
                    + alive.stream().filter(Mob::isOnFire).count() + ")", alive.size() == 5 && alive.stream().noneMatch(Mob::isOnFire));
            for (int i = 0; i < 2 && i < alive.size(); i++) {
                alive.get(i).hurtServer(snow, climber.damageSources().playerAttack(climber), 1000F);
            }
            report.check("2 마리 잡음 — 아직 잡기 단계", story.step(id, 1) == 8);
            story.keepSpawns();
            report.check("남은 수만큼만 있음(3 마리, 더 안 불러냄)", strays(snow).size() == 3);
            strays(snow).getFirst().discard();
            story.keepSpawns();
            report.check("도중에 사라지면 다시 채움(3 마리)", strays(snow).size() == 3);

            List<Stray> rest = strays(snow);
            for (Stray each : rest) {
                each.hurtServer(snow, climber.damageSources().playerAttack(climber), 1000F);
            }
            report.check("5 마리 다 잡음 → 골짜기의 쇠말뚝", story.step(id, 1) == 9);
            story.keepSpawns();
            report.check("단계가 지나면 더 안 나옴", strays(snow).isEmpty());
            story.keepNpcsAndProps();
            report.check("쇠말뚝 단계부터 마지막 캠프의 한겨울이 먼저 와 있음", count(snow, "hw_last") == 1);
            go(climber, story, chapter, "last_camp");
            report.check("쇠말뚝을 안 보고 깃발로 가면 아직 안 넘어감", story.step(id, 1) == 9);
            inspect(climber, snow, chapter, 9);
            report.check("쇠말뚝 → 빨간 깃발까지 가기", story.step(id, 1) == 10);

            // ---- 마지막 캠프
            go(climber, story, chapter, "last_camp");
            story.keepNpcsAndProps();
            report.check("마지막 캠프 → 깃발 살펴보기 · 능선의 한겨울은 사라짐", story.step(id, 1) == 11
                    && count(snow, "hw_last") == 1 && count(snow, "hw_ridge") == 0);
            inspect(climber, snow, chapter, 11);
            report.check("깃발 → 텐트 · 단서 4", story.step(id, 1) == 12);
            inspect(climber, snow, chapter, 13);
            report.check("텐트를 보기 전에 기둥을 눌러도 안 넘어감", story.step(id, 1) == 12);
            inspectAlso(climber, snow, chapter, 12);
            report.check("텐트 천 아무 데나 눌러도 → 텐트 기둥", story.step(id, 1) == 13);
            inspectAlso(climber, snow, chapter, 12);
            report.check("기둥 단계에 천을 또 눌러도 안 넘어감", story.step(id, 1) == 13);
            inspect(climber, snow, chapter, 13);
            report.check("기둥 → 캠프 동쪽 끝으로", story.step(id, 1) == 14);
            go(climber, story, chapter, "lookout");
            report.check("동쪽 끝 → 올라오는 스트레이 잡기", story.step(id, 1) == 15);
            story.keepSpawns();
            List<Stray> second = strays(snow);
            report.check("비탈 아래에 스트레이 3 마리(" + second.size() + ")", second.size() == 3);
            for (Stray each : second) {
                each.hurtServer(snow, climber.damageSources().playerAttack(climber), 1000F);
            }
            report.check("3 마리 잡음 → 모닥불", story.step(id, 1) == 16);
            report.check("아래쪽 모닥불은 켜져 있음", snow.getBlockState(new BlockPos(-1582, 152, 1790)).is(Blocks.CAMPFIRE)
                    && snow.getBlockState(new BlockPos(-1582, 152, 1790)).getValue(net.minecraft.world.level.block.CampfireBlock.LIT));
            inspect(climber, snow, chapter, 16);
            report.check("모닥불 → 1장 끝 · 잎 3,000", story.done(id, 1) && coins.getCoins(id) == before + 3000);
            inspect(climber, snow, chapter, 16);
            report.check("끝난 뒤 또 눌러도 잎을 또 주지 않음", coins.getCoins(id) == before + 3000);

            mode.standIn(null);
            for (int[] at : CHUNK_AREAS) {
                for (int dx = -1; dx <= 1; dx++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        snow.setChunkForced((at[0] >> 4) + dx, (at[1] >> 4) + dz, false);
                    }
                }
            }
            mode.exit(climber, StoryMode.Reason.LEFT);
            SelfTest.online(climber, false);
            report.finish("1장 한 바퀴(5초 뒤 확인)");
        });
    }

    private static void go(Bot bot, StoryManager story, StoryChapter chapter, String place) {
        StoryChapter.Place to = chapter.places().get(place);
        bot.snapTo(to.x(), to.y(), to.z(), 0, 0);
        story.checkGo(bot);
    }

    private static void inspect(Bot bot, ServerLevel level, StoryChapter chapter, int step) {
        click(bot, level, chapter.steps().get(step).objective().pos());
    }

    private static void inspectAlso(Bot bot, ServerLevel level, StoryChapter chapter, int step) {
        click(bot, level, chapter.steps().get(step).objective().also().getFirst());
    }

    private static void click(Bot bot, ServerLevel level, BlockPos pos) {
        UseBlockCallback.EVENT.invoker().interact(bot, level, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false));
    }

    private static List<Stray> strays(ServerLevel level) {
        return new ArrayList<>(level.getEntities(EntityTypeTest.forClass(Stray.class), Mob::isAlive));
    }

    private static long count(ServerLevel level, String npc) {
        String tag = StoryManager.npcTag(npc);
        return level.getEntities(EntityTypeTest.forClass(net.minecraft.world.entity.npc.villager.Villager.class),
                v -> v.entityTags().contains(tag)).size()
                + level.getEntities(EntityTypeTest.forClass(Mannequin.class), v -> v.entityTags().contains(tag)).size();
    }

    /** 그 인물이 하나뿐이고 주민이 아니라 한겨울 스킨을 입은 마네킹인지. */
    private static boolean figure(ServerLevel level, String npc) {
        String tag = StoryManager.npcTag(npc);
        List<? extends Mannequin> found = level.getEntities(EntityTypeTest.forClass(Mannequin.class), v -> v.entityTags().contains(tag));
        return count(level, npc) == 1 && found.size() == 1
                && found.getFirst().getProfile().skinPatch().body().map(t -> t.id().toString()).orElse("")
                .equals("log_servermod:entity/story/han_gyeoul");
    }

    /**
     * /selftest chapter1scene <단계> — 접속한 사람에게 그 단계의 장면만 보여 준다(11-10 연출 확인용). 판에 없으면 1장 판을 열어 캠프로
     * (그때 도착 장면이 저절로 나온다), 있으면 그 단계 자리로 옮기고 대사 + 장면을 다시 튼다. 단계 17 = 장 끝.
     */
    static void scene(ServerPlayer who, StoryManager story, int step) {
        StoryMode mode = story.mode();
        StoryMode.Run run = mode.runOf(who);
        if (run == null) {
            trial(who, story);
            story.skipHomeForTest(who.getUUID(), 1);
            mode.enter(List.of(who), 1, Difficulty.NORMAL, false);
            return;
        }
        // 자리 x · y · z · 바라보는 방향
        double[] at = switch (step) {
            case 2 -> new double[]{-1686.5, 94, 1978.5, 90};
            case 3 -> new double[]{-1664.5, 121, 1944.5, -135};
            case 4 -> new double[]{-1644.5, 128, 1936.5, -110};
            case 6, 7 -> new double[]{-1628.5, 138, 1921.5, 180};
            case 8 -> new double[]{-1621.5, 168, 1848.5, 180};
            case 9, 10 -> new double[]{-1618.5, 159, 1822.5, 180};
            case 13, 14 -> new double[]{-1617.5, 163, 1790.5, 180};
            case 15 -> new double[]{-1607.5, 162, 1790.5, -90};
            case 17 -> new double[]{-1619.5, 165, 1793.5, 180};
            default -> new double[]{-1690.5, 93, 1978.5, 180};
        };
        who.teleport(new TeleportTransition(run.level(), new Vec3(at[0], at[1], at[2]), Vec3.ZERO, (float) at[3], 0F, TeleportTransition.DO_NOTHING));
        story.previewScene(who, 1, step, false);
    }

    /**
     * /selftest chapter1end — 접속한 사람(판 안)을 마지막 단계(모닥불)로 두고 모닥불을 대신 눌러 준다. 끝 대사를 읽는 동안엔 아직 안 끝나야 하고
     * 다 읽은 뒤에 끝나야 한다(11-10 사용자) — 진짜 게임 창에서만 볼 수 있다(시험 봇은 대사 상자를 못 받아 바로 끝난다).
     */
    static void end(ServerPlayer who, StoryManager story) {
        StoryMode.Run run = story.mode().runOf(who);
        if (run == null) {
            who.sendSystemMessage(Component.literal("판 안에서만"));
            return;
        }
        StoryChapter chapter = story.chapter(1);
        int last = chapter.steps().size() - 1;
        story.stepForTest(who.getUUID(), 1, last);
        who.teleport(new TeleportTransition(run.level(), new Vec3(-1619.5, 165, 1793.5), Vec3.ZERO, 180F, 30F, TeleportTransition.DO_NOTHING));
        BlockPos fire = chapter.steps().get(last).objective().pos();
        UseBlockCallback.EVENT.invoker().interact(who, run.level(), InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(fire), Direction.UP, fire, false));
        UseBlockCallback.EVENT.invoker().interact(who, run.level(), InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(fire), Direction.UP, fire, false));
        SelfTest.later(40, () -> state(who, story, "모닥불 누르고 2초 — 대사 읽는 중"));
    }

    /**
     * /selftest chapter1land — 소품 놓을 자리의 땅 높이 재기(개발용). {@code run/chapter1_land.txt} 의 줄마다 "x0 z0 x1 z1" 네모를 읽어
     * 판 월드에서 칸마다 맨 위 블록(눈 한 겹은 따로 표시)을 {@code run/chapter1_land_out.txt} 에 적는다.
     */
    static int land(CommandSourceStack source, StoryManager story, CoinManager coins) {
        StoryFixture.realChapterOne(story);
        story.forceOpen(1);
        UUID id = UUID.randomUUID();
        Bot bot = new Bot(source.getServer().overworld(), id, "LandBot");
        coins.createPlayer(id, "LandBot");
        StoryFixture.fresh(story, id);
        StoryMode.Run run = story.mode().enter(List.of(bot), 1, Difficulty.NORMAL, false);
        if (run == null || run.level() == null) {
            return 0;
        }
        ServerLevel snow = run.level();
        java.nio.file.Path in = java.nio.file.Path.of("chapter1_land.txt");
        List<int[]> rects = new ArrayList<>();
        try {
            for (String line : java.nio.file.Files.readAllLines(in)) {
                String[] t = line.trim().split("\s+");
                if (t.length == 4) {
                    rects.add(new int[]{Integer.parseInt(t[0]), Integer.parseInt(t[1]), Integer.parseInt(t[2]), Integer.parseInt(t[3])});
                }
            }
        } catch (java.io.IOException e) {
            kr.servermod.ServerMod.LOGGER.warn("[selftest] chapter1_land.txt 못 읽음", e);
            return 0;
        }
        for (int[] r : rects) {
            for (int cx = r[0] >> 4; cx <= r[2] >> 4; cx++) {
                for (int cz = r[1] >> 4; cz <= r[3] >> 4; cz++) {
                    snow.setChunkForced(cx, cz, true);
                }
            }
        }
        SelfTest.later(60, () -> {
            StringBuilder out = new StringBuilder();
            for (int[] r : rects) {
                out.append("# ").append(r[0]).append(' ').append(r[1]).append(' ').append(r[2]).append(' ').append(r[3]).append('\n');
                out.append("      ");
                for (int x = r[0]; x <= r[2]; x++) {
                    out.append(String.format("%6d", x));
                }
                out.append('\n');
                java.util.Map<String, Integer> kinds = new java.util.TreeMap<>();
                for (int z = r[1]; z <= r[3]; z++) {
                    out.append(String.format("%6d", z));
                    for (int x = r[0]; x <= r[2]; x++) {
                        int y = 260;
                        while (y > 0 && snow.getBlockState(new BlockPos(x, y, z)).isAir()) {
                            y--;
                        }
                        BlockState top = snow.getBlockState(new BlockPos(x, y, z));
                        String mark = "";
                        if (top.is(Blocks.SNOW)) {
                            mark = "s";
                            y--;
                            top = snow.getBlockState(new BlockPos(x, y, z));
                        }
                        String name = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(top.getBlock()).getPath();
                        kinds.merge(name, 1, Integer::sum);
                        if (!top.is(Blocks.SNOW_BLOCK) && !top.is(Blocks.STONE) && !top.is(Blocks.POWDER_SNOW) && !top.is(Blocks.PACKED_ICE)
                                && !top.is(Blocks.ICE) && !top.is(Blocks.GRASS_BLOCK) && !top.is(Blocks.DIRT)) {
                            mark += "*";
                        }
                        if (top.is(Blocks.POWDER_SNOW)) {
                            mark += "p";
                        }
                        out.append(String.format("%6s", y + mark));
                    }
                    out.append('\n');
                }
                out.append("  ").append(kinds).append('\n');
            }
            try {
                java.nio.file.Files.writeString(java.nio.file.Path.of("chapter1_land_out.txt"), out.toString());
            } catch (java.io.IOException e) {
                kr.servermod.ServerMod.LOGGER.warn("[selftest] chapter1_land_out.txt 못 씀", e);
            }
            kr.servermod.ServerMod.LOGGER.info("[selftest] 끝: 땅 높이 {} 곳 적음", rects.size());
            story.mode().exit(bot, StoryMode.Reason.LEFT);
        });
        return 1;
    }

    /** /selftest chapter1state — 접속한 사람의 1장 진행을 기록에 남긴다. */
    static void state(ServerPlayer who, StoryManager story, String when) {
        kr.servermod.ServerMod.LOGGER.info("[selftest] 1장 상태({}): 단계 {} · 끝 {} · 스토리 모드 {} · 월드 {}", when, story.step(who.getUUID(), 1),
                story.done(who.getUUID(), 1), StoryMode.active(who), who.level().dimension().identifier());
    }

    /** 사람이 직접 해 보기 — 진행을 지우고(프롤로그는 끝낸 것으로) 1장을 열어 한겨울 앞으로 보낸다. */
    static void trial(ServerPlayer who, StoryManager story) {

        StoryFixture.realChapterOne(story);
        StoryChapter chapter = story.chapter(1);
        StoryChapter.Npc captain = chapter == null ? null : chapter.npcs().get("captain");
        if (captain == null) {
            who.sendSystemMessage(Component.literal("1장 파일을 못 읽었어요").withStyle(ChatFormatting.RED));
            return;
        }
        StoryFixture.fresh(story, who.getUUID());
        story.forceOpen(1);

        ServerLevel overworld = who.level().getServer().overworld();
        // 개발 월드에는 원정 기지가 없다 — 한겨울과 서 있을 자리만 판자로 깐다
        BlockPos under = captain.blockPos().below();
        for (BlockPos each : BlockPos.betweenClosed(under.offset(-2, 0, -4), under.offset(2, 0, 1))) {
            if (overworld.getBlockState(each).isAir()) {
                overworld.setBlockAndUpdate(each, Blocks.SPRUCE_PLANKS.defaultBlockState());
            }
        }
        story.keepNpcsAndProps();
        who.setGameMode(GameType.SURVIVAL);
        who.teleport(new TeleportTransition(overworld, new Vec3(captain.x(), captain.y(), captain.z() - 3), Vec3.ZERO, 0F, 0F,
                TeleportTransition.DO_NOTHING));
        who.sendSystemMessage(Component.literal("1장 시험: 진행을 지우고 1장을 열어 뒀어요. 앞의 원정대장 한겨울을 우클릭하세요.")
                .withStyle(ChatFormatting.GRAY));
    }
}
