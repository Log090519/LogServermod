package kr.servermod.dev;

import kr.servermod.coin.CoinManager;
import kr.servermod.dev.SelfTest.Bot;
import kr.servermod.dev.SelfTest.Report;
import kr.servermod.story.Difficulty;
import kr.servermod.story.Expedition;
import kr.servermod.story.StoryChapter;
import kr.servermod.story.StoryManager;
import kr.servermod.story.StoryDialog;
import kr.servermod.story.StoryMode;
import kr.servermod.story.StoryWindow;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.nio.file.Files;
import java.util.List;
import java.util.UUID;

/**
 * 원정 이야기 · 스토리 모드(10-29) — 가짜 플레이어로:
 * <ol>
 *   <li>싱글 보통: 원정대장 창 「시작」 → 자기 판의 설산(복사한 땅 · 경계 640) · 모험 모드 · 1장 시작 → 기슭 가기 → 깃발 조사 →
 *       좀비 2(돼지 안 셈) → 썩은 살점 납품 → 끝 · 잎 · 망원경 → 본 월드 자리 · 원래 모드 · 판 닫힘(폴더도 지워짐)</li>
 *   <li>중간에 돌아가기(설산 원정대장) → 진행 남음 → 다시 들어오면 새 판 · 이어서</li>
 *   <li>하드코어: 받는 피해 ×3 · 주는 피해 ÷4, 쓰러짐 → 막고 본 월드로 · 그 장 처음으로</li>
 *   <li>멀티 방: 만들기 · 참가 · 시작 · 둘 다 확인 → 한 판 · 같은 월드, 한 명이 목표 → 둘 다 다음 단계</li>
 * </ol>
 * 가짜 플레이어는 다른 월드로 정말 가지 않는다(보낸 곳만 남김) — 판 월드 쪽은 같은 UUID 의 가짜 플레이어를 그 월드에 만들어 이어 본다.
 */
final class StoryTest {

    private StoryTest() {
    }

    /**
     * 원본 땅 폴더 이름(11-22 사용자 "장마다 story1, story2") — 서버가 켜질 때 옛 이름(prologue · expedition)을 옮겼는지, 그리고 옮기기 자체를
     * 빈 폴더로 한 번 더: 새 이름이 없으면 옮기고, 둘 다 있으면 건드리지 않는다.
     */
    private static void landNames(Report report, MinecraftServer server) {
        java.nio.file.Path lands = Expedition.lands(server);
        report.check("원본 땅 새 이름 story0 · story1 (옛 이름 폴더 없음)", Files.isDirectory(lands.resolve("story0").resolve("region"))
                && Files.isDirectory(lands.resolve("story1").resolve("region"))
                && !Files.exists(lands.resolve("prologue")) && !Files.exists(lands.resolve("expedition")));
        java.nio.file.Path base = lands.resolve("zz_rename_test");
        try {
            Files.createDirectories(base.resolve("old_a").resolve("region"));
            Files.createDirectories(base.resolve("old_b").resolve("region"));
            Files.createDirectories(base.resolve("new_b"));
            int moved = Expedition.renameOldLands(base, java.util.Map.of("old_a", "new_a", "old_b", "new_b", "old_c", "new_c"));
            report.check("옛 이름만 있으면 옮김 · 둘 다 있으면 그대로 · 없는 건 건너뜀", moved == 1
                    && Files.isDirectory(base.resolve("new_a").resolve("region")) && !Files.exists(base.resolve("old_a"))
                    && Files.isDirectory(base.resolve("old_b").resolve("region")) && !Files.exists(base.resolve("new_b").resolve("region"))
                    && !Files.exists(base.resolve("new_c")));
        } catch (java.io.IOException e) {
            report.check("이름 옮기기 시험 폴더 만들기", false);
        } finally {
            try (var walk = Files.walk(base)) {
                walk.sorted(java.util.Comparator.reverseOrder()).forEach(path -> path.toFile().delete());
            } catch (java.io.IOException ignored) {
                // 지우기 실패는 시험 결과와 상관없다
            }
        }
    }

    static int run(CommandSourceStack source, StoryManager story, CoinManager coins) {

        StoryFixture.chapterOne(story);
        Report report = new Report(source);
        MinecraftServer server = source.getServer();
        ServerLevel level = server.overworld();
        StoryMode mode = story.mode();
        StoryChapter chapter = story.chapter(1);

        report.check("1장 읽음(단계 4 · 마을 원정대장 gate · 설산 원정대장 exit · 캠프)", chapter != null && chapter.steps().size() == 4
                && chapter.npcs().get("captain").gate() && chapter.npcs().get("snow_captain").exit()
                && chapter.camp().world() == Expedition.KEY);
        report.check("설산 원본 땅이 있음", Expedition.hasTemplate(server));
        landNames(report, server);
        if (chapter == null || !Expedition.hasTemplate(server)) {
            return report.finish("원정 이야기");
        }
        story.forceOpen(1);
        mode.standIn(null);

        // ---- 1. 싱글 보통 — 창 「시작」
        UUID id = UUID.randomUUID();
        Bot bot = new Bot(level, id, "StoryBot");
        coins.createPlayer(id, "StoryBot");
        long before = coins.getCoins(id);
        int passBefore = kr.servermod.pass.SeasonPassManager.instance().points(bot);
        StoryFixture.fresh(story, id);
        bot.setGameMode(GameType.SURVIVAL);
        bot.snapTo(-60.5, 70, 150.5, 0, 0);

        int session = StoryWindow.begin(bot, StoryWindow.GATE);
        StoryWindow.handle(bot, new StoryWindow.Action(session + 1000, StoryWindow.Action.START, Difficulty.NORMAL.ordinal()));
        report.check("옛 창 번호로 누르면 무시", !StoryMode.active(bot));
        int runsBefore = mode.openRuns();
        StoryWindow.handle(bot, new StoryWindow.Action(session, StoryWindow.Action.START, Difficulty.NORMAL.ordinal()));
        StoryMode.Run run = mode.runOf(bot);
        report.check("시작 → 스토리 모드 · 판 하나 · 모험 모드", StoryMode.active(bot) && run != null && mode.openRuns() == runsBefore + 1
                && bot.gameMode() == GameType.ADVENTURE);
        if (run == null || run.level() == null) {
            return report.finish("원정 이야기");
        }
        ServerLevel snow = run.level();
        report.check("판 월드 = 복사한 설산 땅((-1691, 92, 1979) 눈 블록) · 경계 640 · 중심 (-1660, 1880)",
                snow.getBlockState(new BlockPos(-1691, 92, 1979)).is(Blocks.SNOW_BLOCK) && snow.getWorldBorder().getSize() == 640
                        && snow.getWorldBorder().getCenterX() == -1660 && snow.getWorldBorder().getCenterZ() == 1880);
        report.check("캠프로 보냄 · 1장 1단계", !bot.teleports.isEmpty() && bot.teleports.getLast().newLevel() == snow
                && bot.teleports.getLast().position().distanceToSqr(-1690.5, 93, 1978.5) < 0.01 && story.step(id, 1) == 0);
        int again = StoryWindow.begin(bot, StoryWindow.GATE);
        StoryWindow.handle(bot, new StoryWindow.Action(again, StoryWindow.Action.START, Difficulty.HARD.ordinal()));
        report.check("이미 원정 중이면 또 시작 안 됨(판 그대로)", mode.runOf(bot) == run && mode.openRuns() == runsBefore + 1);

        Bot climber = new Bot(snow, id, "StoryBot");
        mode.standIn(climber);
        StoryChapter.Place foot = chapter.places().get("snow_foot");
        climber.snapTo(foot.x(), foot.y(), foot.z(), 0, 0);
        story.checkGo(climber);
        report.check("설산 기슭 → 2단계 · 잎 +500", story.step(id, 1) == 1 && coins.getCoins(id) == before + 500);

        // 대사를 다 읽기를 기다리는 동안 판 안에 있어도 내보내지 않는다(11-08 사용자 "첫 전투 때 집으로 돌아가 버린다" —
        // 기다리는 동안은 스토리 모드가 아닌 사람처럼 판 밖 스폰으로 보냈고, 다 읽은 뒤엔 판 밖이라고 스토리 모드를 끝냈다)
        int moved = climber.teleports.size();
        SelfTest.online(climber, true);
        StoryDialog.holdForTest(climber);
        for (int i = 0; i < 40; i++) {
            story.tick();
        }
        boolean held = StoryMode.active(climber) && climber.teleports.size() == moved;
        StoryDialog.forget(climber);
        for (int i = 0; i < 40; i++) {
            story.tick();
        }
        SelfTest.online(climber, false);
        report.check("대사를 기다리는 동안 판 밖으로 안 내보냄 · 다 읽은 뒤에도 판 그대로",
                held && StoryMode.active(climber) && climber.teleports.size() == moved);

        BlockPos flag = new BlockPos(-1687, 94, 1977);
        InteractionResult inspected = UseBlockCallback.EVENT.invoker().interact(climber, snow, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(flag), Direction.UP, flag, false));
        report.check("캠프 옆 깃발 우클릭 → 3단계 · 잎 +500", inspected.consumesAction() && story.step(id, 1) == 2
                && coins.getCoins(id) == before + 1000);

        kill(snow, climber, EntityTypes.PIG);
        kill(snow, climber, EntityTypes.ZOMBIE);
        report.check("돼지는 안 셈 · 좀비 1 — 아직 3단계", story.step(id, 1) == 2);
        kill(snow, climber, EntityTypes.ZOMBIE);
        report.check("좀비 2 → 4단계 · 잎 +500", story.step(id, 1) == 3 && coins.getCoins(id) == before + 1500);

        // ---- 2. 중간에 나가기 · 이어서(4단계에서)
        mode.exit(climber, StoryMode.Reason.LEFT);
        report.check("돌아가기 → 스토리 모드 끝 · 판 닫힘 · 원래 모드(서바이벌) · 진행 남음", !StoryMode.active(climber)
                && mode.openRuns() == runsBefore && climber.gameMode() == GameType.SURVIVAL && story.step(id, 1) == 3);
        int closedRun = run.id;
        SelfTest.later(60, () -> {
            Report later = new Report(source);
            later.check("닫은 판 폴더가 지워짐", !Files.exists(server.getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT)
                    .resolve("dimensions/log_servermod/exp_" + closedRun)));
            later.finish("원정 이야기 — 판 폴더");
        });

        bot.setGameMode(GameType.SURVIVAL); // 나올 때 돌려놓은 건 판 쪽 가짜 플레이어 — 같은 사람이니 맞춰 둔다
        StoryMode.Run second = mode.enter(List.of(bot), 1, Difficulty.NORMAL, false);
        report.check("다시 들어오면 새 판 · 4단계 그대로(캠프로)", second != null && second.id != run.id && story.step(id, 1) == 3
                && bot.teleports.getLast().newLevel() == second.level());
        if (second == null) {
            return report.finish("원정 이야기");
        }
        Bot back = new Bot(second.level(), id, "StoryBot");
        mode.standIn(back);
        back.getInventory().add(new ItemStack(Items.ROTTEN_FLESH, 1));
        story.talk(back, "snow_captain");
        report.check("썩은 살점 납품 → 1장 끝 · 잎 +3,000 · 망원경", story.done(id, 1) && coins.getCoins(id) == before + 4500
                && back.getInventory().countItem(Items.SPYGLASS) == 1 && back.getInventory().countItem(Items.ROTTEN_FLESH) == 0);
        report.check("한 장 끝 → 시즌패스 +" + kr.servermod.pass.SeasonPass.CHAPTER_POINTS,
                kr.servermod.pass.SeasonPassManager.instance().points(back) == passBefore + kr.servermod.pass.SeasonPass.CHAPTER_POINTS);
        mode.exit(back, StoryMode.Reason.DONE);
        report.check("끝 → 본 월드 시작 자리로 · 원래 모드", !StoryMode.active(back) && back.gameMode() == GameType.SURVIVAL
                && !back.teleports.isEmpty() && back.teleports.getLast().newLevel() == level
                && back.teleports.getLast().position().distanceToSqr(-60.5, 70, 150.5) < 0.01);
        report.check("끝낸 장은 창에서 또 시작 안 됨", story.chapterFor(bot) == null || story.chapterFor(bot).number() != 1);
        // 2장부터는 열린 날이 지나면 다음 장이 된다(11-25 2장) — "할 장이 없을 때"를 보려면 뒤의 장도 끝낸 사람으로
        for (int n = 2; n <= 12; n++) {
            if (story.chapter(n) != null) {
                story.finishForTest(id, n);
            }
        }
        report.check("뒤의 장까지 끝내면 할 장이 없음", story.chapterFor(bot) == null);
        // 할 장이 없을 때 "들려줄 이야기가 없네"는 시작하는 주민만(11-02 사용자 — 썰매꾼에게서 나왔다).
        // 6장까지 끝낸 사람에겐 6장의 마지막 인사(farewells)가 나온다(12-04) — farewell 이 있으면 그 인사를, 없으면 말없음을 본다
        StoryChapter.Npc gateNpc = null;
        StoryChapter.Npc otherNpc = null;
        for (StoryChapter.Npc each : story.chapter(0).npcs().values()) {
            if (each.gate() && gateNpc == null) {
                gateNpc = each;
            } else if (!each.gate() && !each.exit() && each.world() != kr.servermod.story.Expedition.KEY && otherNpc == null) {
                otherNpc = each;
            }
        }
        int heardBefore = bot.chat.size();
        if (otherNpc != null) {
            story.talk(bot, otherNpc.id());
        }
        String otherFarewell = otherNpc == null ? null : story.farewell(id, otherNpc.id());
        boolean otherOk = otherFarewell != null
                ? bot.chat.size() > heardBefore && bot.chat.getLast().contains(otherFarewell)
                : bot.chat.size() == heardBefore;
        int gateBefore = bot.chat.size();
        if (gateNpc != null) {
            story.talk(bot, gateNpc.id());
        }
        boolean gateSays = bot.chat.size() > gateBefore && bot.chat.getLast().contains(gateNpc.name());
        report.check("할 장이 없으면 썰매꾼은 말없이(6장 끝냈으면 마지막 인사) · 어부가 말함 (" + (otherNpc == null ? "?" : otherNpc.name()) + " → "
                        + (gateNpc == null ? "?" : gateNpc.name()) + ")", otherNpc != null && gateNpc != null && otherOk && gateSays);

        // ---- 3. 하드코어
        UUID hardId = UUID.randomUUID();
        Bot hard = new Bot(level, hardId, "StoryHard");
        story.reset(hardId);
        hard.setGameMode(GameType.SURVIVAL);
        StoryMode.Run hardRun = mode.enter(List.of(hard), 1, Difficulty.HARDCORE, false);
        Bot hardIn = hardRun == null ? null : new Bot(hardRun.level(), hardId, "StoryHard");
        if (hardIn != null) {
            mode.standIn(hardIn);
            Mob zombie = EntityTypes.ZOMBIE.create(hardRun.level(), EntitySpawnReason.COMMAND);
            float taken = StoryMode.scale(hardIn, hardRun.level().damageSources().mobAttack(zombie), 2F);
            float dealt = StoryMode.scale(zombie, hardRun.level().damageSources().playerAttack(hardIn), 8F);
            report.check("하드코어: 받는 피해 ×3(2→6) · 주는 피해 ÷4(8→2)", Math.abs(taken - 6F) < 0.01 && Math.abs(dealt - 2F) < 0.01);
            StoryChapter.Place place = chapter.places().get("snow_foot");
            hardIn.snapTo(place.x(), place.y(), place.z(), 0, 0);
            story.checkGo(hardIn);
            boolean rescued = !net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents.ALLOW_DEATH.invoker()
                    .allowDeath(hardIn, hardRun.level().damageSources().mobAttack(zombie), 100F);
            report.check("하드코어 쓰러짐 → 죽음 막음 · 본 월드로 · 1장 처음으로 · 스토리 모드 끝", rescued && !StoryMode.active(hardIn)
                    && story.step(hardId, 1) == -1 && hardIn.gameMode() == GameType.SURVIVAL);
        } else {
            report.check("하드코어 판 열림", false);
        }

        // ---- 4. 멀티 방
        UUID aId = UUID.randomUUID();
        UUID bId = UUID.randomUUID();
        Bot a = new Bot(level, aId, "PartyA");
        Bot b = new Bot(level, bId, "PartyB");
        StoryFixture.fresh(story, aId);
        StoryFixture.fresh(story, bId);
        mode.standIn(a);
        mode.standIn(b);
        int aSession = StoryWindow.begin(a, StoryWindow.GATE);
        StoryWindow.handle(a, new StoryWindow.Action(aSession, StoryWindow.Action.CREATE, Difficulty.HARD.ordinal()));
        var room = story.rooms().roomOf(aId);
        report.check("방 만들기 — 「PartyA의 1장 파티 - 어려움」", room != null && room.name().equals("PartyA의 1장 파티 - 어려움"));
        aSession = StoryWindow.begin(a, StoryWindow.GATE);
        StoryWindow.handle(a, new StoryWindow.Action(aSession, StoryWindow.Action.ROOM_START, 0));
        report.check("혼자면 방 시작 안 됨", room != null && !room.starting());
        int bSession = StoryWindow.begin(b, StoryWindow.GATE);
        StoryWindow.handle(b, new StoryWindow.Action(bSession, StoryWindow.Action.JOIN, room == null ? -1 : roomId(story, aId)));
        report.check("참가 → 2/4", room != null && room.size() == 2);
        aSession = StoryWindow.begin(a, StoryWindow.GATE);
        StoryWindow.handle(a, new StoryWindow.Action(aSession, StoryWindow.Action.ROOM_START, 0));
        report.check("방장 시작 → 확인 기다림", room != null && room.starting());
        StoryWindow.handle(a, new StoryWindow.Action(StoryWindow.begin(a, StoryWindow.CONFIRM), StoryWindow.Action.CONFIRM, 1));
        report.check("한 명만 확인 — 아직 출발 안 함", !StoryMode.active(a));
        StoryWindow.handle(b, new StoryWindow.Action(StoryWindow.begin(b, StoryWindow.CONFIRM), StoryWindow.Action.CONFIRM, 1));
        StoryMode.Run party = mode.runOf(a);
        report.check("둘 다 확인 → 한 판 · 같은 설산 · 멀티 · 어려움", party != null && party == mode.runOf(b) && party.multi
                && party.difficulty == Difficulty.HARD && story.rooms().roomOf(aId) == null);
        if (party != null) {
            Bot aIn = new Bot(party.level(), aId, "PartyA");
            Bot bIn = new Bot(party.level(), bId, "PartyB");
            mode.standIn(aIn);
            mode.standIn(bIn);
            aIn.snapTo(foot.x(), foot.y(), foot.z(), 0, 0);
            story.checkGo(aIn);
            report.check("한 명이 기슭에 가면 둘 다 2단계", story.step(aId, 1) == 1 && story.step(bId, 1) == 1);
            mode.exit(aIn, StoryMode.Reason.LEFT);
            report.check("한 명이 나가도 판은 남음", mode.runOf(bIn) == party && party.level() != null);
            mode.exit(bIn, StoryMode.Reason.LEFT);
            report.check("마지막 사람이 나가면 판 닫힘", mode.run(party.id) == null);
        }

        for (UUID each : List.of(id, hardId, aId, bId)) {
            story.reset(each);
        }
        coins.setCoins(id, 0);
        mode.standIn(null);
        return report.finish("원정 이야기");
    }

    private static int roomId(StoryManager story, UUID owner) {
        for (var room : story.rooms().all()) {
            if (room.members().containsKey(owner)) {
                return room.id();
            }
        }
        return -1;
    }

    /**
     * 진짜 접속 시험(storylive)용 — 접속한 사람에게 원정대장 창을 열고(싱글 · 확인 장면 · 하드코어 확인 장면 · 멀티 장면을 찍고)
     * 서버 쪽에서 「시작」을 눌러 자기 설산으로 → 목표 몇 개 → 설산 원정대장 돌아가기 창 → 돌아가기 → 본 월드 자리 · 서바이벌.
     */
    static int showForPlayers(CommandSourceStack source, StoryManager story) {

        StoryFixture.chapterOne(story);
        MinecraftServer server = source.getServer();
        story.forceOpen(1);

        for (net.minecraft.server.level.ServerPlayer player : server.getPlayerList().getPlayers()) {
            String name = player.getName().getString();
            StoryFixture.fresh(story, player.getUUID());
            if (StoryMode.active(player)) {
                story.mode().exit(player, StoryMode.Reason.LEFT);
            }
            command(server, "time set noon");
            command(server, "weather clear");
            command(server, "gamemode survival " + name);
            command(server, "tp " + name + " -66.5 70 154.5 -90 5");
            SelfTest.later(60, story::keepNpcsAndProps);
            SelfTest.later(100, () -> {
                StoryWindow.open(player, story);
                note(server, name, "원정대장 창 — 싱글");
            });
            SelfTest.later(160, () -> note(server, name, "확인 장면"));
            SelfTest.later(220, () -> note(server, name, "하드코어 확인 장면"));
            SelfTest.later(280, () -> {
                player.closeContainer();
                StoryWindow.open(player, story);
            });
            SelfTest.later(300, () -> note(server, name, "멀티 장면"));
            SelfTest.later(380, () -> {
                player.closeContainer();
                int session = StoryWindow.begin(player, StoryWindow.GATE);
                StoryWindow.handle(player, new StoryWindow.Action(session, StoryWindow.Action.START, Difficulty.NORMAL.ordinal()));
            });
            SelfTest.later(500, () -> note(server, name, "자기만의 설산 캠프"));
            SelfTest.later(560, () -> {
                StoryMode.Run run = story.mode().runOf(player);
                if (run != null) {
                    command(server, "execute in " + run.level().dimension().identifier() + " run tp " + name + " -1683 119 1939 180 -5");
                }
            });
            SelfTest.later(640, () -> {
                StoryMode.Run run = story.mode().runOf(player);
                if (run != null) {
                    command(server, "execute in " + run.level().dimension().identifier() + " run tp " + name + " -1690.5 93 1978.5 180 10");
                }
            });
            SelfTest.later(700, () -> StoryWindow.openExit(player));
            SelfTest.later(720, () -> note(server, name, "설산 원정대장 — 돌아가기 창"));
            SelfTest.later(800, () -> {
                player.closeContainer();
                int session = StoryWindow.begin(player, StoryWindow.EXIT);
                StoryWindow.handle(player, new StoryWindow.Action(session, StoryWindow.Action.EXIT, 0));
            });
            SelfTest.later(880, () -> note(server, name, "본 월드 원래 자리 · 서바이벌"));
            SelfTest.later(940, () -> server.getCommands().performPrefixedCommand(player.createCommandSourceStack(), "원정"));
        }
        return 1;
    }

    /** 미리보기 클라이언트는 채팅이 올 때마다 찍는다 — 장면을 찍을 때 보내는 한 줄. */
    private static void note(MinecraftServer server, String name, String text) {
        command(server, "tellraw " + name + " {\"text\":\"[시험] " + text + "\",\"color\":\"gray\"}");
    }

    private static void command(MinecraftServer server, String command) {
        server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(), command);
    }

    private static void kill(ServerLevel level, Bot bot, EntityType<? extends Mob> type) {
        Mob mob = type.create(level, EntitySpawnReason.COMMAND);
        if (mob == null) {
            return;
        }
        mob.snapTo(bot.getX() + 1, bot.getY(), bot.getZ(), 0, 0);
        level.addFreshEntity(mob);
        mob.hurtServer(level, bot.damageSources().playerAttack(bot), 1000F);
    }
}
