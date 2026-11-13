package kr.servermod.dev;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import kr.servermod.coin.CoinManager;
import kr.servermod.dev.SelfTest.Bot;
import kr.servermod.dev.SelfTest.Report;
import kr.servermod.quest.Difficulty;
import kr.servermod.quest.Quest;
import kr.servermod.quest.QuestActionPayload;
import kr.servermod.quest.QuestData;
import kr.servermod.quest.QuestManager;
import kr.servermod.quest.QuestState;
import kr.servermod.quest.QuestWindow;
import kr.servermod.quest.QuestWindowPayload;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.UUID;

import static kr.servermod.dev.SelfTest.count;
import static kr.servermod.dev.ShopTest.fresh;

/**
 * /selftest questwindow — 퀘스트 창의 서버 쪽(10-10). 창 그리기는 클라이언트라 미리보기({@code client/DevPreview} quest)와
 * 진짜 접속 시험({@code questlive} + {@code /selftest questopen})으로 본다.
 *
 * <p>가짜 플레이어에겐 새 창을 안 여는지, 창 내용(오늘 퀘스트 이름·목표·보상·가방 수·패스 점수)이 맞는지, 신호를 쓰고 읽어도
 * 같은지, 수락·납품(일부 → 다 채우면 보상까지)·보상 받기 · 모두 수락(11-13)이 되는지, 그리고 받지 말아야 할 것 — 상태가 안 맞는
 * 누름·멀리서·지난 창·닫은 뒤 — 을 거절하는지 본다. 퀘스트는 정해 둔다(쉬움 밀 납품 · 보통 좀비 처치 · 어려움 다이아몬드).
 */
final class QuestWindowTest {

    private QuestWindowTest() {
    }

    static int run(CommandSourceStack source, QuestManager quests, CoinManager coins) {

        Report report = new Report(source);
        ServerLevel level = source.getServer().overworld();
        BlockPos spot = new BlockPos(5000, 101, 5120);
        level.getChunk(spot);

        Bot plain = fresh(level, coins, 0, spot);
        report.check("우리 모드 신호를 못 받는 플레이어에겐 새 창을 안 연다(퀘스트 주민은 예전 상자 창으로)",
                !QuestWindow.open(plain));

        Bot bot = fresh(level, coins, 0, spot);
        UUID uuid = bot.getUUID();
        Quest wheat = quests.getQuest("easy.wheat");
        Quest zombie = quests.getQuest("normal.zombie");
        Quest diamond = quests.getQuest("hard.diamond");
        if (wheat == null || zombie == null || diamond == null) {
            report.check("시험에 쓸 퀘스트(쉬움 밀 · 보통 좀비 · 어려움 다이아몬드)가 설정에 있음", false);
            return report.finish("퀘스트 창");
        }
        assign(quests, uuid);
        bot.getInventory().add(new ItemStack(Items.WHEAT, 20));

        // ---- 창 내용 ----
        int session = QuestWindow.begin(bot);
        QuestWindowPayload payload = QuestWindow.payload(bot, session, true);
        QuestWindowPayload.Card easy = payload.cards().getFirst();
        QuestWindowPayload.Card normal = payload.cards().get(1);
        report.check("창 내용: 세 난이도 · 이름·목표·보상·가방의 밀 20·패스 +10 · 오늘 수락 0 / 3",
                payload.cards().size() == 3 && easy.assigned() && easy.title().equals(wheat.title())
                        && easy.target().equals(wheat.target()) && easy.amount() == wheat.amount()
                        && easy.reward() == wheat.reward() && easy.inBag() == 20 && easy.passPoints() == 10
                        && easy.state() == QuestState.NONE.ordinal() && normal.type() == Quest.Type.KILL.ordinal()
                        && normal.inBag() == 0 && payload.accepted() == 0 && payload.limit() == 3);

        ByteBuf buf = Unpooled.buffer();
        QuestWindowPayload.CODEC.encode(buf, payload);
        report.check("신호를 쓰고 읽어도 같음", QuestWindowPayload.CODEC.decode(buf).equals(payload));

        // ---- 수락 · 상태가 안 맞는 누름 ----
        QuestWindow.handle(bot, QuestActionPayload.of(session, QuestActionPayload.ACCEPT, Difficulty.EASY));
        report.check("수락 → 쉬움 진행 중 · 창에도 오늘 수락 1", state(quests, uuid, Difficulty.EASY) == QuestState.ACTIVE
                && QuestWindow.payload(bot, session, false).accepted() == 1);

        QuestWindow.handle(bot, QuestActionPayload.of(session, QuestActionPayload.CLAIM, Difficulty.EASY));
        QuestWindow.handle(bot, QuestActionPayload.of(session, QuestActionPayload.DELIVER, Difficulty.HARD));
        report.check("거절: 진행 중에 보상 받기 · 수락 전 납품",
                state(quests, uuid, Difficulty.EASY) == QuestState.ACTIVE
                        && state(quests, uuid, Difficulty.HARD) == QuestState.NONE && coins.getCoins(uuid) == 0);

        // ---- 모두 수락(11-13 사용자 "퀘스트 한 번에 받을 수 있게") — 쉬움이 진행 중이어도 나머지 둘을 함께 ----
        QuestWindow.handle(bot, new QuestActionPayload(session, QuestActionPayload.ACCEPT_ALL, -1));
        QuestWindowPayload all = QuestWindow.payload(bot, session, false);
        boolean three = state(quests, uuid, Difficulty.NORMAL) == QuestState.ACTIVE
                && state(quests, uuid, Difficulty.HARD) == QuestState.ACTIVE
                && state(quests, uuid, Difficulty.EASY) == QuestState.ACTIVE && all.accepted() == 3;
        QuestWindow.handle(bot, new QuestActionPayload(session, QuestActionPayload.ACCEPT_ALL, -1));
        report.check("모두 수락 → 보통 · 어려움도 진행 중(셋 함께) · 오늘 수락 3 · 또 눌러도 그대로",
                three && QuestWindow.payload(bot, session, false).accepted() == 3);
        // 아래 처치 시험은 보통을 다시 받는 데서 시작한다 — 보통 · 어려움은 받기 전으로 되돌린다
        QuestData reset = quests.getData(uuid);
        reset.setState(Difficulty.NORMAL, QuestState.NONE);
        reset.setState(Difficulty.HARD, QuestState.NONE);
        reset.setAcceptedCount(1);
        quests.saveData(uuid, reset);

        // ---- 납품: 일부 → 멀리서 막힘 → 나머지를 내면 보상까지 ----
        QuestWindow.handle(bot, QuestActionPayload.of(session, QuestActionPayload.DELIVER, Difficulty.EASY));
        report.check("납품 — 가방의 밀 20개를 냄(20 / " + wheat.amount() + ")",
                progress(quests, uuid, Difficulty.EASY) == 20 && count(bot, Items.WHEAT) == 0
                        && state(quests, uuid, Difficulty.EASY) == QuestState.ACTIVE);

        bot.getInventory().add(new ItemStack(Items.WHEAT, 20));
        bot.setPos(spot.getX() + 12.5, spot.getY(), spot.getZ() + 0.5);
        QuestWindow.handle(bot, QuestActionPayload.of(session, QuestActionPayload.DELIVER, Difficulty.EASY));
        boolean far = progress(quests, uuid, Difficulty.EASY) == 20 && count(bot, Items.WHEAT) == 20;
        bot.setPos(spot.getX() + 3.5, spot.getY(), spot.getZ() + 0.5);
        QuestWindow.handle(bot, QuestActionPayload.of(session, QuestActionPayload.DELIVER, Difficulty.EASY));
        report.check("연 자리에서 12블록이면 납품이 막히고, 3블록이면 나머지를 내고 보상까지(+" + wheat.reward() + " 잎)",
                far && state(quests, uuid, Difficulty.EASY) == QuestState.COMPLETED
                        && coins.getCoins(uuid) == wheat.reward()
                        && count(bot, Items.WHEAT) == 40 - wheat.amount());

        // ---- 처치 퀘스트: 다 잡으면(보상 대기) 보상 받기 ----
        QuestWindow.handle(bot, QuestActionPayload.of(session, QuestActionPayload.ACCEPT, Difficulty.NORMAL));
        boolean accepted = state(quests, uuid, Difficulty.NORMAL) == QuestState.ACTIVE;
        QuestWindow.handle(bot, QuestActionPayload.of(session, QuestActionPayload.DELIVER, Difficulty.NORMAL));
        QuestData data = quests.getData(uuid);
        data.setProgress(Difficulty.NORMAL, zombie.amount());
        data.setState(Difficulty.NORMAL, QuestState.COMPLETABLE);
        quests.saveData(uuid, data);
        long before = coins.getCoins(uuid);
        QuestWindow.handle(bot, QuestActionPayload.of(session, QuestActionPayload.CLAIM, Difficulty.NORMAL));
        report.check("처치 퀘스트: 수락 · 납품 단추는 안 먹음 · 다 잡은 뒤 보상 받기 → 오늘 끝(+" + zombie.reward() + " 잎)",
                accepted && state(quests, uuid, Difficulty.NORMAL) == QuestState.COMPLETED
                        && coins.getCoins(uuid) == before + zombie.reward());

        // ---- 지난 창 · 닫은 뒤 ----
        int again = QuestWindow.begin(bot);
        QuestWindow.handle(bot, QuestActionPayload.of(session, QuestActionPayload.ACCEPT, Difficulty.HARD));
        QuestWindow.handle(bot, QuestActionPayload.close(again));
        QuestWindow.handle(bot, QuestActionPayload.of(again, QuestActionPayload.ACCEPT, Difficulty.HARD));
        report.check("지난 창 번호·닫은 뒤의 신호는 무시", state(quests, uuid, Difficulty.HARD) == QuestState.NONE);

        // ---- 자정 넘김 — 셋을 함께 진행하게 되면서(11-13) 어제 것 여럿을 함께 넘겨받는다 ----
        QuestData code = new QuestData();
        code.setCarriedCode(1); // 1.5.0 전 DB 값 = "진행 중인 칸" 하나(보통)
        boolean old = code.carried().equals(java.util.EnumSet.of(Difficulty.NORMAL));
        code.carried().add(Difficulty.HARD);
        QuestData back = new QuestData();
        back.setCarriedCode(code.carriedCode());
        QuestData none = new QuestData();
        none.setCarriedCode(none.carriedCode());
        boolean roundTrip = back.carried().equals(java.util.EnumSet.of(Difficulty.NORMAL, Difficulty.HARD))
                && none.carried().isEmpty() && none.carriedCode() == -1;

        assign(quests, uuid);
        QuestData grace = quests.getData(uuid);
        grace.setState(Difficulty.EASY, QuestState.COMPLETABLE);
        grace.setProgress(Difficulty.EASY, wheat.amount());
        grace.setState(Difficulty.NORMAL, QuestState.ACTIVE);
        grace.setProgress(Difficulty.NORMAL, 3);
        grace.carried().add(Difficulty.EASY);
        grace.carried().add(Difficulty.NORMAL);
        grace.setGraceUntil(System.currentTimeMillis() + 3_600_000L);
        quests.saveData(uuid, grace);
        quests.claimQuest(bot, Difficulty.EASY);
        QuestData after = quests.getData(uuid);
        boolean claimed = after.state(Difficulty.EASY) == QuestState.NONE && after.state(Difficulty.NORMAL) == QuestState.ACTIVE
                && after.carried().equals(java.util.EnumSet.of(Difficulty.NORMAL)) && after.graceUntil() > 0;
        QuestManager.GraceResult dropped = quests.answerGrace(bot, false);
        QuestData end = quests.getData(uuid);
        report.check("자정 넘김: 옛 DB 값은 그 칸 하나 · 여럿 저장했다 읽어도 같음 · 넘어온 쉬움 보상 → 오늘 것으로, 보통은 계속 · 포기하면 보통도 정리",
                old && roundTrip && claimed && dropped == QuestManager.GraceResult.ABANDONED
                        && end.state(Difficulty.NORMAL) == QuestState.NONE && end.carried().isEmpty() && end.graceUntil() == 0);

        return report.finish("퀘스트 창");
    }

    /**
     * /selftest questopen — 접속한 진짜 플레이어(개발 클라이언트)에게 오늘 퀘스트를 정해 주고(쉬움 밀 납품 …) 밀 40개를 준 뒤
     * 퀘스트 창을 연다. 클라이언트 미리보기 {@code questlive} 가 이어서 수락·납품을 눌러 보고 결과를 클라이언트 로그에 적는다.
     */
    static int openForPlayers(CommandSourceStack source, QuestManager quests, CoinManager coins) {

        Report report = new Report(source);

        for (ServerPlayer player : source.getServer().getPlayerList().getPlayers()) {

            if (player instanceof FakePlayer) {
                continue;
            }

            assign(quests, player.getUUID());
            player.getInventory().add(new ItemStack(Items.WHEAT, 40));
            coins.setCoins(player.getUUID(), 0);

            report.check(player.getName().getString() + " 에게 퀘스트 창 열기(우리 모드 신호를 받음)", QuestWindow.open(player));
        }

        return report.finish("퀘스트 창 열기");
    }

    /** 오늘 퀘스트를 정해 둔다 — 쉬움 밀 납품 · 보통 좀비 처치 · 어려움 다이아몬드 납품, 모두 수락 전. */
    private static void assign(QuestManager quests, UUID uuid) {
        QuestData data = quests.getData(uuid);
        data.setQuestId(Difficulty.EASY, "easy.wheat");
        data.setQuestId(Difficulty.NORMAL, "normal.zombie");
        data.setQuestId(Difficulty.HARD, "hard.diamond");
        for (Difficulty difficulty : Difficulty.values()) {
            data.setState(difficulty, QuestState.NONE);
            data.setProgress(difficulty, 0);
        }
        data.setAcceptedCount(0);
        data.carried().clear();
        data.setGraceUntil(0);
        quests.saveData(uuid, data);
    }

    private static QuestState state(QuestManager quests, UUID uuid, Difficulty difficulty) {
        return quests.getData(uuid).state(difficulty);
    }

    private static int progress(QuestManager quests, UUID uuid, Difficulty difficulty) {
        return quests.getData(uuid).progress(difficulty);
    }
}
