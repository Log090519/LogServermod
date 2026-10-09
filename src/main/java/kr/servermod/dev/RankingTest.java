package kr.servermod.dev;

import kr.servermod.coin.CoinManager;
import kr.servermod.dev.SelfTest.Bot;
import kr.servermod.dev.SelfTest.Report;
import kr.servermod.event.ChristmasTree;
import kr.servermod.mixin.TextDisplayAccessor;
import kr.servermod.npc.NpcPosition;
import kr.servermod.quest.Difficulty;
import kr.servermod.quest.QuestData;
import kr.servermod.quest.QuestManager;
import kr.servermod.quest.QuestState;
import kr.servermod.ranking.AdvancementTally;
import kr.servermod.ranking.RankingBoard;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;

import java.util.List;
import java.util.UUID;

import static kr.servermod.dev.SelfTest.parses;

/**
 * /selftest ranking — 시즌 순위판 셋(퀘스트 깬 수 · 발전 과제 수 · 트리 기부, 10-08 사용자가 고름).
 *
 * <p>시험 DB 에는 지난 시험의 봇들이 쌓여 있어서, 1위가 되게 지금 1위보다 하나 많게 채운 봇을 세우고 판 첫 줄을 본다.
 * 판은 정해 둔 자리 대신 시험 자리에 한 벌을 세워 맡긴 뒤 다시 읽힌다(잎 순위판 시험과 같다).
 */
final class RankingTest {

    private RankingTest() {
    }

    static int run(CommandSourceStack source, SelfTest.Managers m) {

        Report report = new Report(source);
        ServerLevel level = source.getServer().overworld();
        RankingBoard questBoard = board(m, RankingBoard.QUESTS);
        RankingBoard advancementBoard = board(m, RankingBoard.ADVANCEMENTS);
        RankingBoard donationBoard = board(m, RankingBoard.DONATIONS);

        // 10-10 사용자가 자리를 줘서 시즌 순위판도 처음부터 선다 — 4칸 간격 한 줄, 같은 방향
        report.check("순위판 넷 다 처음부터 섬, 시즌 셋은 한 줄로 4칸 간격",
                !RankingBoard.QUESTS.startOff() && !RankingBoard.ADVANCEMENTS.startOff() && !RankingBoard.DONATIONS.startOff()
                        && !RankingBoard.LEAF.startOff()
                        && RankingBoard.QUESTS.place().x() - RankingBoard.ADVANCEMENTS.place().x() == 4
                        && RankingBoard.ADVANCEMENTS.place().x() - RankingBoard.DONATIONS.place().x() == 4
                        && RankingBoard.QUESTS.place().z() == RankingBoard.DONATIONS.place().z()
                        && RankingBoard.QUESTS.place().yaw() == 180F && RankingBoard.DONATIONS.place().yaw() == 180F);
        report.check("판마다 표식이 다름(서로의 판을 지우지 않게)", !RankingBoard.QUESTS.tag().equals(RankingBoard.LEAF.tag())
                && !RankingBoard.QUESTS.standTag().equals(RankingBoard.DONATIONS.standTag())
                && RankingBoard.LEAF.tag().equals("log_servermod_leaf_board"));

        // ---- 퀘스트 깬 수 ----
        QuestManager quests = m.quests();
        Bot questTop = named(level, m.coins(), "QuestTop");
        List<QuestManager.Count> before = quests.topCompleted(1);
        long questMax = before.isEmpty() ? 0 : before.getFirst().completed();
        int claims = (int) questMax + 1;
        for (int i = 0; i < claims; i++) {
            QuestData data = quests.getData(questTop.getUUID());
            data.setState(Difficulty.EASY, QuestState.COMPLETABLE);
            quests.saveData(questTop.getUUID(), data);
            quests.claimQuest(questTop, Difficulty.EASY);
        }
        report.check("퀘스트를 깰 때마다 하나씩 셈(" + claims + "번)", quests.completedCount(questTop.getUUID()) == claims);
        String questText = render(level, questBoard, new NpcPosition(5000.5, 101, 5070.5, 0));
        report.check("퀘스트 순위판 첫 줄 \"1위 QuestTop  " + claims + "개\"",
                questText.startsWith("퀘스트 순위\n1위 QuestTop  " + String.format("%,d", claims) + "개"));

        // ---- 발전 과제 수 ----
        AdvancementTally tally = m.advancements();
        int counted = tally.count(questTop);
        List<RankingBoard.Row> topAdvancements = tally.top(1);
        long advancementMax = topAdvancements.isEmpty() ? 0 : topAdvancements.getFirst().value();
        UUID explorer = UUID.randomUUID();
        tally.record(explorer, "Explorer", (int) advancementMax + 1);
        String advancementText = render(level, advancementBoard, new NpcPosition(5004.5, 101, 5070.5, 0));
        report.check("발전 과제 수를 셈(가짜 플레이어 " + counted + "개) · 순위판 첫 줄 \"1위 Explorer  "
                        + (advancementMax + 1) + "개\"",
                counted >= 0 && advancementText.startsWith("발전 과제 순위\n1위 Explorer  "
                        + String.format("%,d", advancementMax + 1) + "개"));
        tally.record(explorer, "Explorer", 0);

        // ---- 트리 기부 ----
        ChristmasTree tree = m.christmasTree();
        List<ChristmasTree.Donor> topDonors = tree.topDonors(1);
        long donationMax = topDonors.isEmpty() ? 0 : topDonors.getFirst().amount();
        // 기부 기록의 이름은 낼 때의 게임 닉네임이다(가짜 플레이어는 SelfTestBot)
        Bot donor = named(level, m.coins(), "TreeTop");
        String nick = donor.getName().getString();
        long gift = donationMax + 1_000;
        m.coins().setCoins(donor.getUUID(), gift);
        boolean donated = tree.donate(donor, gift) == ChristmasTree.DonateResult.DONATED;
        String donationText = render(level, donationBoard, new NpcPosition(5008.5, 101, 5070.5, 0));
        report.check("트리 기부 순위판 첫 줄 \"1위 " + nick + "  " + String.format("%,d", gift) + " 잎\"", donated
                && donationText.startsWith("트리 기부 순위\n1위 " + nick + "  " + String.format("%,d", gift) + " 잎"));
        tree.clearDonations();
        report.check("기부를 지우면 순위판도 \"아직 기록이 없습니다\"",
                render(level, donationBoard, new NpcPosition(5012.5, 101, 5070.5, 0))
                        .equals("트리 기부 순위\n아직 기록이 없습니다"));

        // ---- 명령 한 벌 ----
        List<String> lines = List.of("순위판", "순위판 설치", "순위판 잎 원래대로", "순위판 퀘스트", "순위판 퀘스트 설치",
                "순위판 퀘스트 정보", "순위판 과제 방향 북쪽", "순위판 과제 원래대로", "순위판 기부 크기 0.5", "순위판 기부 제거");
        List<String> broken = lines.stream().filter(line -> !parses(source, line)).toList();
        report.check("명령: /순위판(잎) 그대로 + /순위판 <잎|퀘스트|과제|기부> 아래 같은 한 벌"
                + (broken.isEmpty() ? "" : " — 안 먹는 것: " + broken), broken.isEmpty());

        m.coins().setCoins(questTop.getUUID(), 0);
        return report.finish("시즌 순위판");
    }

    private static RankingBoard board(SelfTest.Managers m, RankingBoard.Kind kind) {
        return m.seasonBoards().stream().filter(board -> board.kind() == kind).findFirst().orElseThrow();
    }

    /** 순위판에 이름이 이렇게 나오는 새 사람. */
    private static Bot named(ServerLevel level, CoinManager coins, String name) {
        Bot bot = new Bot(level, UUID.randomUUID());
        coins.createPlayer(bot.getUUID(), name);
        return bot;
    }

    /** 시험 자리에 판 한 벌을 세워 맡기고 순위를 다시 읽힌 뒤 글자를 돌려준다(세운 것은 치운다). */
    private static String render(ServerLevel level, RankingBoard board, NpcPosition at) {
        level.getChunk(at.blockPos());
        RankingBoard.Board shown = RankingBoard.spawnAt(level, board.kind(), at, RankingBoard.DEFAULT_SCALE,
                Component.literal(board.kind().title()));
        board.watch(shown.text());
        board.refresh();
        String text = ((TextDisplayAccessor) shown.text()).servermod$getText().getString();
        shown.text().discard();
        shown.stand().discard();
        return text;
    }
}
