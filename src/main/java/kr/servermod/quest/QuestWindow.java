package kr.servermod.quest;

import kr.servermod.gui.Sounds;
import kr.servermod.pass.SeasonPass;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 퀘스트 창 — 서버 쪽. 상자 창({@link QuestGui}) 대신 직접 그린 창으로(10-10 사용자: "우리가 바꾼 듯이 직접 만들어서").
 * 모양은 클라이언트 {@code QuestScreen}, 오가는 신호는 {@link QuestWindowPayload}·{@link QuestActionPayload}.
 *
 * <p>상점 창({@code ShopWindow})과 같은 규칙: 열 때마다 창 번호를 새로 주고 지난 창의 누름은 버린다. 누름은 퀘스트 주민
 * 근처({@link #REACH})에서만 — 창을 띄워 둔 채 멀리 가서 납품하면 안 된다. 수락·납품·보상은 상자 창과 같은 함수라
 * 안내·소리·HUD 가 같다. 우리 모드가 없는 클라이언트(가짜 플레이어 포함)면 열지 않고 부르는 쪽이 상자 창을 연다.
 */
public final class QuestWindow {

    /** 연 자리에서 이만큼(블록) 안에서만 누름을 받는다 — 상점 창과 같다. */
    static final double REACH = 8.0;

    private record Session(int id, ResourceKey<Level> level, Vec3 origin) {
    }

    private static final Map<UUID, Session> SESSIONS = new HashMap<>();
    private static int nextId = 1;

    private static QuestManager quests;

    private QuestWindow() {
    }

    public static void init(QuestManager manager) {
        quests = manager;
    }

    /** 퀘스트 주민 — 새 창을 연다. 못 열면 false(부르는 쪽이 상자 창으로). */
    public static boolean open(ServerPlayer player) {

        if (kr.servermod.story.StoryMode.active(player)) {
            kr.servermod.story.StoryMode.deny(player);
            return false;
        }
        if (quests == null || !ServerPlayNetworking.canSend(player, QuestWindowPayload.TYPE)) {
            return false;
        }

        // 진짜 상자 창이 열려 있을 때만 닫는다 — 우리 창(직접 그린 창)이나 인벤토리에서 넘어올 때 닫기를 보내면 클라이언트가
        // 지금 창을 한 번 닫으며 마우스를 잡았다 놓아 가운데로 튄다(10-11 사용자: "마우스가 가운데로 온다")
        if (player.containerMenu != player.inventoryMenu) {
            player.closeContainer();
        }
        int session = begin(player);
        Sounds.click(player);
        ServerPlayNetworking.send(player, payload(player, session, true));

        return true;
    }

    /** 창을 연 것으로 적고 창 번호를 돌려준다. 시험({@code dev/QuestWindowTest})은 신호 없이 여기부터 부른다. */
    public static int begin(ServerPlayer player) {

        Session session = new Session(nextId++, player.level().dimension(), player.position());
        SESSIONS.put(player.getUUID(), session);

        return session.id();
    }

    /** 나갈 때 — 남겨 두면 다시 들어와 옛 창 번호로 누를 수 있다. */
    public static void forget(ServerPlayer player) {
        SESSIONS.remove(player.getUUID());
    }

    /** 클라이언트가 누른 것. 서버 스레드에서 돈다. 무엇을 누르든 끝나면 새 값을 보낸다. */
    public static void handle(ServerPlayer player, QuestActionPayload action) {

        UUID uuid = player.getUUID();
        Session session = SESSIONS.get(uuid);

        // 닫힌 창이나 지난 창의 신호
        if (session == null || session.id() != action.session() || quests == null) {
            return;
        }

        if (action.action() == QuestActionPayload.CLOSE) {
            SESSIONS.remove(uuid);
            return;
        }

        // 튜토리얼 무대에선 창 구경만 — 연습 물건으로 진짜 퀘스트를 내면 안 된다
        if (kr.servermod.tutorial.TutorialRun.inStage(player)) {
            player.sendOverlayMessage(net.minecraft.network.chat.Component.literal("튜토리얼에서는 구경만 할 수 있습니다")
                    .withStyle(net.minecraft.ChatFormatting.RED));
            Sounds.deny(player);
            return;
        }

        // 모두 수락(11-13 사용자 "퀘스트 한 번에 받을 수 있게") — 안 받은 것이 하나라도 있을 때만
        if (action.action() == QuestActionPayload.ACCEPT_ALL) {
            QuestData data = quests.getData(uuid);
            boolean any = false;
            for (Difficulty difficulty : Difficulty.values()) {
                any |= data.state(difficulty) == QuestState.NONE && quests.getQuest(data, difficulty) != null;
            }
            if (!near(player, session) || !any || !QuestGui.acceptAll(player, quests)) {
                Sounds.deny(player);
            }
            ServerPlayNetworking.send(player, payload(player, session.id(), false));
            return;
        }

        Difficulty[] difficulties = Difficulty.values();
        boolean valid = near(player, session) && action.difficulty() >= 0 && action.difficulty() < difficulties.length;

        if (valid) {
            Difficulty difficulty = difficulties[action.difficulty()];
            QuestState state = quests.getData(uuid).state(difficulty);

            // 상태가 맞는 누름만 — 옛 창이 본 상태로 누른 것은 막힌 소리만
            valid = switch (action.action()) {
                case QuestActionPayload.ACCEPT -> state == QuestState.NONE;
                case QuestActionPayload.DELIVER -> state == QuestState.ACTIVE;
                case QuestActionPayload.CLAIM -> state == QuestState.COMPLETABLE;
                default -> false;
            };

            if (valid) {
                switch (action.action()) {
                    case QuestActionPayload.ACCEPT -> QuestGui.accept(player, quests, difficulty);
                    case QuestActionPayload.DELIVER -> QuestGui.deliver(player, quests, difficulty);
                    case QuestActionPayload.CLAIM -> QuestGui.claim(player, quests, difficulty);
                    default -> {
                    }
                }
            }
        }

        // 맞는 요청은 상자 창과 같은 함수가 소리·안내를 낸다. 틀린 요청(옛 창이 본 값, 멀리서, 조작)만 여기서 막힌 소리
        if (!valid) {
            Sounds.deny(player);
        }

        ServerPlayNetworking.send(player, payload(player, session.id(), false));
    }

    private static boolean near(ServerPlayer player, Session session) {
        return player.level().dimension() == session.level()
                && player.position().distanceToSqr(session.origin()) <= REACH * REACH;
    }

    /** 창에 그릴 것 전부. 시험도 이걸 직접 본다. */
    public static QuestWindowPayload payload(ServerPlayer player, int session, boolean open) {

        QuestData data = quests.getData(player.getUUID());
        List<QuestWindowPayload.Card> cards = new ArrayList<>();

        for (Difficulty difficulty : Difficulty.values()) {

            Quest quest = quests.getQuest(data, difficulty);
            int state = data.state(difficulty).ordinal();

            if (quest == null) {
                cards.add(new QuestWindowPayload.Card(false, "", "", 0, BuiltInRegistries.ITEM.getKey(Items.BARRIER), 0, 0, 0, 0,
                        SeasonPass.questPoints(difficulty), state));
                continue;
            }

            int inBag = quest.type() == Quest.Type.DELIVER ? quests.countInBag(player, quest) : 0;
            cards.add(new QuestWindowPayload.Card(true, quest.title(), quest.target(), quest.type().ordinal(),
                    BuiltInRegistries.ITEM.getKey(quest.icon()), quest.amount(), data.progress(difficulty), inBag,
                    quest.reward(), SeasonPass.questPoints(difficulty), state));
        }

        return new QuestWindowPayload(session, open, quests.coins(player), data.acceptedCount(),
                QuestManager.DAILY_ACCEPT_LIMIT, cards);
    }
}
