package kr.servermod.dev;

import kr.servermod.dev.SelfTest.Bot;
import kr.servermod.dev.SelfTest.Report;
import kr.servermod.quest.QuestManager;
import kr.servermod.story.Difficulty;
import kr.servermod.story.StoryManager;
import kr.servermod.story.StoryMode;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.GameType;

import java.util.List;
import java.util.UUID;

/**
 * 스토리 도중 접속 끊김(10-31 사용자) — 10분 안에 돌아오면 그 판 그대로, 넘으면 스토리 모드를 끝내고 들어가기 전 자리 · 게임 모드로.
 * 그리고 들어갈 때 진행 중이던 퀘스트가 취소되는지(같은 퀘스트 · 오늘 받은 횟수는 돌려받음).
 */
final class StoryLeaveTest {

    private StoryLeaveTest() {
    }

    static int run(CommandSourceStack source, StoryManager story) {

        Report report = new Report(source);
        StoryFixture.chapterOne(story);
        story.forceOpen(1);
        StoryMode mode = story.mode();
        MinecraftServer server = source.getServer();
        UUID id = UUID.randomUUID();
        try {
            Bot outside = new Bot(server.overworld(), id, "LeaveBot");
            StoryFixture.fresh(story, id);
            outside.setGameMode(GameType.SURVIVAL);
            outside.snapTo(-60.5, 70, 150.5, 0, 0);
            mode.standIn(outside);

            // ---- 퀘스트 하나 받아 둔 채로 들어간다
            QuestManager quests = QuestManager.instance();
            QuestManager.AcceptResult taken = quests.acceptQuest(outside, kr.servermod.quest.Difficulty.EASY);
            int acceptedBefore = quests.getData(id).acceptedCount();
            StoryMode.Run run = mode.enter(List.of(outside), 1, Difficulty.NORMAL, false);
            report.check("판 들어감", run != null && StoryMode.active(outside));
            if (run == null) {
                return report.finish("원정 접속 끊김");
            }
            report.check("들어가며 진행 중이던 퀘스트 취소 — 오늘 받은 횟수 돌려받음 (" + taken + ", " + acceptedBefore + " → "
                    + quests.getData(id).acceptedCount() + ")", taken == QuestManager.AcceptResult.SUCCESS
                    && quests.getData(id).activeDifficulty() == null && quests.getData(id).acceptedCount() == acceptedBefore - 1);

            Bot bot = new Bot(run.level(), id, "LeaveBot");
            mode.standIn(bot);
            int open = mode.openRuns();

            // ---- 끊김 → 바로 돌아옴
            mode.leaveForTest(bot);
            quests.dropHud(id); // 진짜로 끊기면 퀘스트 쪽이 막대를 버린다
            report.check("끊김 — 판은 닫지 않고 붙잡아 둠", !StoryMode.active(bot) && mode.openRuns() == open && mode.run(run.id) != null);
            mode.joinForTest(bot);
            // 가짜 플레이어는 새로 만든 것이라 게임 모드는 보지 않는다(진짜 사람은 접속해도 모험 모드가 남는다)
            report.check("10분 안에 돌아옴 — 같은 판 그대로 · 스토리 모드 (" + StoryMode.active(bot) + ", " + (mode.runOf(bot) == run) + ")",
                    StoryMode.active(bot) && mode.runOf(bot) == run);
            String back = quests.hudForTest(id);
            report.check("돌아오면 위쪽 막대에 원정 목표가 다시 뜸 (" + back + ")", back != null
                    && back.startsWith(story.chapter(1).label() + " · "));

            // ---- 끊김 → 11분 뒤에 돌아옴
            mode.leaveForTest(bot);
            mode.ageLeftForTest(id, 11 * 60 * 1000L);
            mode.joinForTest(bot);
            // 가짜 플레이어는 다른 월드로 실제로 옮겨지지 않는다 — 돌려보낸 자리는 서버 기록 "스토리 모드 끝 — … (TIMEOUT) → overworld"
            report.check("10분 넘게 끊김 — 스토리 모드 끝 · 원래 게임 모드 (" + StoryMode.active(bot) + ", " + bot.gameMode() + ")",
                    !StoryMode.active(bot) && bot.gameMode() == GameType.SURVIVAL);
        } finally {
            mode.standIn(null);
            story.reset(id);
        }
        return report.finish("원정 접속 끊김");
    }
}
