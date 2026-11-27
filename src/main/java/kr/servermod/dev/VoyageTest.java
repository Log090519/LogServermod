package kr.servermod.dev;

import kr.servermod.coin.CoinManager;
import kr.servermod.dev.SelfTest.Bot;
import kr.servermod.dev.SelfTest.Report;
import kr.servermod.event.VoyageEvent;
import kr.servermod.event.VoyageEvent.Result;
import kr.servermod.event.VoyageWindow;
import kr.servermod.mixin.FishingHookAccessor;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;

import java.util.List;

import static kr.servermod.dev.ShopTest.fresh;

/**
 * /selftest voyage — 선장 · 바다 낚시 여행(10-24): 부르면 마을 · 요트 선장이 서고, 승선하면 바다 월드로, 15분 전엔 하선이 막히고
 * 뒤엔 마을로, 5분이 지나면 승선 마감 · 마을 선장은 떠남, 끝나면 요트에 남은 사람도 마을로, 바다 월드 블록은 못 부숨,
 * 낚시 2배는 낚시 스팟 안에서만(1.7.0 — 스팟 자체는 /selftest fishing).
 * 시간은 기다리지 않고 {@link VoyageEvent#backdateForTest} 로 앞당긴다.
 */
final class VoyageTest {

    private VoyageTest() {
    }

    static int run(CommandSourceStack source, CoinManager coins) {

        Report report = new Report(source);
        VoyageEvent voyage = VoyageWindow.event();
        ServerLevel level = source.getServer().overworld();
        ServerLevel sea = source.getServer().getLevel(VoyageEvent.SEA);

        report.check("바다 월드가 있음(물 위 y 62가 물)", sea != null
                && sea.getBlockState(new BlockPos(100, 62, 100)).is(Blocks.WATER)
                && sea.getBlockState(new BlockPos(100, 63, 100)).isAir());
        if (sea == null || voyage == null) {
            return report.finish("선장");
        }

        // 사람이 없으면 선장 자리 청크가 "보이는" 상태가 아니라 셀 수 없다 — 시험 동안만 붙잡아 둔다
        net.minecraft.world.level.ChunkPos lobbyChunk = net.minecraft.world.level.ChunkPos.containing(voyage.captain.place().blockPos());
        net.minecraft.world.level.ChunkPos yachtChunk = net.minecraft.world.level.ChunkPos.containing(voyage.yachtCaptain.place().blockPos());
        level.setChunkForced(lobbyChunk.x(), lobbyChunk.z(), true);
        sea.setChunkForced(yachtChunk.x(), yachtChunk.z(), true);

        voyage.end();
        int before = voyage.spawnedForTest();
        report.check("부르면 승선 받는 중 · 마을 선장과 요트 선장을 한 번씩 세움",
                voyage.start() && voyage.boardingOpen() && voyage.spawnedForTest() - before == 2);

        // 1초마다 다시 봐도 선장이 늘지 않는다(10-24 — 청크가 닫히면 "없다"로 보고 또 세워 겹쳤다)
        for (int i = 0; i < 100; i++) {
            voyage.tick();
        }
        report.check("5초 동안 1초마다 봐도 선장을 또 세우지 않음(세운 수 " + (voyage.spawnedForTest() - before) + ")",
                voyage.spawnedForTest() - before == 2);

        BlockPos home = voyage.captain.place().blockPos();
        Bot bot = fresh(level, coins, 0, home);
        // 가짜 플레이어는 다른 월드로 정말 가지 않는다 — 보내진 곳(teleports)을 본다
        kr.servermod.pass.SeasonPassManager pass = kr.servermod.pass.SeasonPassManager.instance();
        int passBefore = pass.points(bot);
        report.check("승선하면 바다 월드 요트로", voyage.board(bot) == Result.OK && bot.teleports.getLast().newLevel() == sea);
        report.check("승선하면 시즌패스 +" + kr.servermod.pass.SeasonPass.VOYAGE_POINTS,
                pass.points(bot) == passBefore + kr.servermod.pass.SeasonPass.VOYAGE_POINTS);
        int sent = bot.teleports.size();
        report.check("승선하고 15분 전엔 하선 못 함", voyage.leave(bot) == Result.TOO_EARLY && bot.teleports.size() == sent);

        // 선장 창은 연 자리 8칸 안에서만(11-16 — 예전엔 창을 열어 둔 채 어디서든 "승선 · 하선"을 보내면 바다 · 마을로 갔다)
        Bot far = fresh(level, coins, 0, home);
        int farSession = VoyageWindow.begin(far, false);
        far.setPos(far.getX() + 50, far.getY(), far.getZ());
        int farSent = far.teleports.size();
        VoyageWindow.handle(far, new VoyageWindow.Action(farSession, VoyageWindow.Action.GO));
        boolean farBlocked = far.teleports.size() == farSent && !voyage.isBoarded(far);
        far.setPos(home.getX() + 0.5, home.getY(), home.getZ() + 0.5);
        VoyageWindow.handle(far, new VoyageWindow.Action(farSession, VoyageWindow.Action.GO));
        boolean usedUp = far.teleports.size() == farSent; // 버린 창은 끝 — 같은 번호로 다시 못 누름
        VoyageWindow.handle(far, new VoyageWindow.Action(VoyageWindow.begin(far, false), VoyageWindow.Action.GO));
        report.check("선장 창: 연 자리에서 50칸 떨어져 보낸 승선은 버림 · 그 창은 끝 · 가까이서 새로 열면 승선",
                farBlocked && usedUp && voyage.isBoarded(far) && far.teleports.getLast().newLevel() == sea);

        Bot yachtFar = fresh(level, coins, 0, home);
        int yachtSession = VoyageWindow.begin(yachtFar, true);
        yachtFar.setPos(yachtFar.getX() + 50, yachtFar.getY(), yachtFar.getZ());
        int yachtSent = yachtFar.teleports.size();
        VoyageWindow.handle(yachtFar, new VoyageWindow.Action(yachtSession, VoyageWindow.Action.GO));
        report.check("요트 선장 창도 멀리서 보낸 하선은 버림(마을로 안 감)", yachtFar.teleports.size() == yachtSent);

        ServerLevel stage = source.getServer().getLevel(kr.servermod.tutorial.TutorialStage.KEY);
        Bot staged = stage == null ? null : fresh(stage, coins, 0, BlockPos.containing(kr.servermod.tutorial.TutorialStage.startSpot()));
        report.check("튜토리얼 무대에선 승선 못 함(배가 무대를 빠져나가는 길이 안 되게)",
                staged != null && voyage.board(staged) == Result.BUSY && !voyage.isBoarded(staged));

        boolean protectedSea = !PlayerBlockBreakEvents.BEFORE.invoker()
                .beforeBlockBreak(sea, bot, new BlockPos(100, 62, 100), sea.getBlockState(new BlockPos(100, 62, 100)), null);
        report.check("바다 월드에선 블록을 못 부숨(관리자 빼고)", protectedSea);

        voyage.backdateForTest(VoyageEvent.LEAVE_AFTER_MS);
        report.check("15분 뒤엔 하선 → 마을로", voyage.leave(bot) == Result.OK && bot.teleports.getLast().newLevel() == level);

        for (int i = 0; i < 20; i++) {
            voyage.tick();
        }
        Bot late = fresh(level, coins, 0, home);
        report.check("선장이 온 지 5분이 지나면 승선 마감 · 선장을 더 세우지 않음",
                voyage.board(late) == Result.CLOSED && voyage.spawnedForTest() - before == 2);

        voyage.end();
        voyage.start();
        Bot stay = fresh(level, coins, 0, home);
        voyage.board(stay);
        voyage.end();
        report.check("여행이 끝나면 선장은 모두 떠남 · 요트에 남은 사람은 마을로(로그인 중이면)",
                !voyage.active() && voyage.captainsForTest().isEmpty() && (stay.level().dimension() == Level.OVERWORLD
                        || source.getServer().getPlayerList().getPlayer(stay.getUUID()) == null));
        report.check("지금 없는 여행엔 승선 못 함", voyage.board(fresh(level, coins, 0, home)) == Result.NO_VOYAGE);

        // 밤마다 두 번 — 18:30 ~ 21:00 한 번, 그 3시간 뒤 ~ 새벽 1시 한 번(10-24 사용자, 서버는 저녁 6시 ~ 새벽 2시)
        long[] plan = voyage.planForTest();
        java.time.ZonedDateTime first = java.time.Instant.ofEpochMilli(plan[0]).atZone(java.time.ZoneId.of("Asia/Seoul"));
        java.time.ZonedDateTime second = java.time.Instant.ofEpochMilli(plan[1]).atZone(java.time.ZoneId.of("Asia/Seoul"));
        int firstMin = first.getHour() * 60 + first.getMinute();
        int secondMin = second.getHour() * 60 + second.getMinute() + (second.getHour() < 6 ? 1440 : 0);
        report.check("오늘 밤 " + voyage.tonight() + " — 첫 배 18:30~21:00 · 둘째 배는 3시간 뒤 ~ 새벽 1시",
                firstMin >= 18 * 60 + 30 && firstMin <= 21 * 60 && plan[1] - plan[0] >= VoyageEvent.GAP_MS
                        && secondMin <= 25 * 60);

        report.check("바다 월드 판별(바다 물고기 · 낚시 스팟이 본다)", VoyageEvent.inSea(sea) && !VoyageEvent.inSea(level));

        // 믹스인이 붙었는지만 보던 것을 효과로 — 입질 기다림(바닐라 100~600틱)을 찌에서 정말 200번 뽑아 본다.
        // 1.7.0 부터 2배는 바다 어디서나가 아니라 낚시 스팟 안에서만 — (20, 62, 20) 에 스팟을 세워 두고 잰다
        kr.servermod.fishing.FishingSpots.resetForTest(sea);
        net.minecraft.world.level.ChunkPos spotChunk = net.minecraft.world.level.ChunkPos.containing(new BlockPos(20, 62, 20));
        sea.setChunkForced(spotChunk.x(), spotChunk.z(), true);
        kr.servermod.fishing.FishingSpots.addForTest(sea, new net.minecraft.world.phys.Vec3(20.5, 63, 20.5));
        Bot fisher = fresh(level, coins, 0, home);
        int[] seaWait = lureWaits(fisher, sea, new BlockPos(20, 62, 20));
        int[] mainWait = lureWaits(fisher, level, home);
        int[] openSea = lureWaits(fisher, sea, new BlockPos(60, 62, 60));
        report.check("스팟 밖 바다는 보통(입질 기다림 " + openSea[0] + "~" + openSea[1] + "틱)", openSea[1] > 300 && openSea[0] >= 100);
        report.check("낚시 스팟 2배: 입질 기다림 200번 — 스팟 " + seaWait[0] + "~" + seaWait[1] + "틱(평균 " + seaWait[2] + ") · 본 월드 "
                        + mainWait[0] + "~" + mainWait[1] + "틱(평균 " + mainWait[2] + ")",
                seaWait[0] >= 50 && seaWait[1] <= 300 && mainWait[0] >= 100 && mainWait[1] > 300 && mainWait[1] <= 600
                        && Math.abs(seaWait[2] * 2 - mainWait[2]) < 60);
        // 미끼 III(한 단계 100틱 → 300) — 다시 뽑느라 지나간 틱까지 센다. 예전엔 바다에서 늘 0 이하라 영영 안 왔다(11-02 사용자)
        int[] seaLure = lureTicks(fisher, sea, new BlockPos(20, 62, 20), 300);
        int[] mainLure = lureTicks(fisher, level, home, 300);
        report.check("스팟 미끼 III: 입질까지 200번 — 스팟 평균 " + seaLure[0] + "틱(최대 " + seaLure[1] + ", 못 옴 " + seaLure[2] + ") · 본 월드 평균 "
                        + mainLure[0] + "틱(최대 " + mainLure[1] + ") · 미끼 없는 바다 평균 " + seaWait[2],
                seaLure[2] == 0 && seaLure[1] <= 160 && Math.abs(seaLure[0] * 2 - mainLure[0]) < 40 && seaLure[0] < seaWait[2]
                        && VoyageEvent.seaLure(600, 300) == 450 && VoyageEvent.seaLure(300, 300) == 300 && VoyageEvent.seaLure(600, 0) == 300);
        kr.servermod.fishing.FishingSpots.resetForTest(sea);
        sea.setChunkForced(spotChunk.x(), spotChunk.z(), false);
        report.check("끝난 뒤 바다 월드에 선장이 안 남음", sea.getEntities(net.minecraft.world.level.entity.EntityTypeTest.forClass(Villager.class),
                each -> each.entityTags().contains(VoyageEvent.TAG)).isEmpty());

        level.setChunkForced(lobbyChunk.x(), lobbyChunk.z(), false);
        sea.setChunkForced(yachtChunk.x(), yachtChunk.z(), false);
        return report.finish("선장");
    }

    /**
     * /selftest voyagefar — 서버에서처럼 선장 자리에 아무도 없을 때 부르고(청크를 붙잡지 않음), 그 청크가 닫혔다가
     * 사람이 다가가 다시 열리면 마을 선장이 하나 서 있는지(11-27 사용자 "선장이 안 나타난다는 버그"). 틱이 정말 흘러야 해서 나눠서 본다.
     */
    static int far(CommandSourceStack source) {

        Report report = new Report(source);
        VoyageEvent voyage = VoyageWindow.event();
        ServerLevel level = source.getServer().overworld();
        BlockPos home = voyage.captain.place().blockPos();
        net.minecraft.world.level.ChunkPos chunk = net.minecraft.world.level.ChunkPos.containing(home);

        voyage.end();
        report.note("부르기 전 — 선장 자리 " + home.toShortString() + " 청크 열림 " + level.hasChunk(chunk.x(), chunk.z())
                + " · 엔티티 돌아감 " + level.isPositionEntityTicking(home));
        int before = voyage.spawnedForTest();
        report.check("아무도 없을 때 불러도 마을 선장을 세움", voyage.start() && voyage.spawnedForTest() - before >= 1);

        // 10초 — 그동안 서버 틱이 선장을 1초마다 본다(실제와 같게). 억지로 연 청크는 닫혀야 한다
        SelfTest.later(200, () -> {
            report.note("10초 뒤 — 청크 열림 " + level.hasChunk(chunk.x(), chunk.z()) + " · 보이는 마을 선장 " + lobby(voyage, level).size()
                    + " · 세운 수 " + (voyage.spawnedForTest() - before));
            // 사람이 다가간 것처럼 청크를 연다
            level.setChunkForced(chunk.x(), chunk.z(), true);
            SelfTest.later(100, () -> {
                List<Villager> found = lobby(voyage, level);
                report.check("사람이 다가가 청크가 열리면 마을 선장이 하나 서 있음(보임 " + found.size() + " · 세운 수 "
                                + (voyage.spawnedForTest() - before) + ")",
                        voyage.boardingOpen() && found.size() == 1 && found.getFirst().blockPosition().closerThan(home, 1.5));
                level.setChunkForced(chunk.x(), chunk.z(), false);
                voyage.end();
                report.finish("선장 · 아무도 없을 때");
            });
        });
        return 1;
    }

    private static List<Villager> lobby(VoyageEvent voyage, ServerLevel level) {
        return voyage.captainsForTest().stream().filter(each -> each.level() == level).toList();
    }

    /**
     * 미끼 몫(lure 틱)이 있는 찌로 입질이 올 때까지 걸리는 틱을 200번 — 0 이하로 뽑히면 다음 틱에 다시 뽑는 것까지 센다.
     * {평균, 최대, 2,000틱 안에 못 온 수}.
     */
    private static int[] lureTicks(Bot bot, ServerLevel where, BlockPos pos, int lure) {
        FishingHook hook = new FishingHook(bot, where, 0, lure);
        hook.setPos(pos.getX() + 0.5, pos.getY() + 0.6, pos.getZ() + 0.5);
        FishingHookAccessor access = (FishingHookAccessor) hook;
        int max = 0;
        int never = 0;
        long sum = 0;
        for (int i = 0; i < 200; i++) {
            int spent = 0;
            access.servermod$setTimeUntilLured(0);
            access.servermod$catchingFish(pos);
            while (access.servermod$timeUntilLured() <= 0 && spent < 2000) {
                spent++;
                access.servermod$catchingFish(pos);
            }
            if (access.servermod$timeUntilLured() <= 0) {
                never++;
                continue;
            }
            int total = spent + access.servermod$timeUntilLured();
            max = Math.max(max, total);
            sum += total;
        }
        bot.fishing = null;
        return new int[]{(int) (sum / Math.max(1, 200 - never)), max, never};
    }

    /** 찌를 그 월드에 만들어 입질 기다림을 200번 뽑는다 — {최소, 최대, 평균} 틱. 찌는 월드에 넣지 않는다. */
    private static int[] lureWaits(Bot bot, ServerLevel where, BlockPos pos) {
        FishingHook hook = new FishingHook(bot, where, 0, 0);
        hook.setPos(pos.getX() + 0.5, pos.getY() + 0.6, pos.getZ() + 0.5);
        FishingHookAccessor access = (FishingHookAccessor) hook;
        int min = Integer.MAX_VALUE;
        int max = 0;
        long sum = 0;
        for (int i = 0; i < 200; i++) {
            access.servermod$setTimeUntilLured(0);
            access.servermod$catchingFish(pos);
            int wait = access.servermod$timeUntilLured();
            min = Math.min(min, wait);
            max = Math.max(max, wait);
            sum += wait;
        }
        bot.fishing = null;
        return new int[]{min, max, (int) (sum / 200)};
    }
}
