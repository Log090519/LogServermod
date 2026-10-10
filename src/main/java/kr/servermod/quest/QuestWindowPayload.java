package kr.servermod.quest;

import io.netty.buffer.ByteBuf;
import kr.servermod.ServerMod;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;

/**
 * 서버 → 클라이언트: 퀘스트 창에 그릴 것 — 오늘의 세 난이도(10-10 사용자: 상자 창 대신 상점 창처럼 직접 그린 창).
 *
 * <p>{@code open} 이면 창을 새로 열고, 아니면 열려 있는 창의 내용만 바꾼다(누른 뒤마다). 퀘스트 이름·목표 글은 설정
 * 파일에서 오므로 서버가 그대로 보낸다.
 *
 * @param accepted 오늘 수락한 수 · {@code limit} 하루에 수락할 수 있는 수
 * @param cards    쉬움 · 보통 · 어려움 순서
 */
public record QuestWindowPayload(int session, boolean open, long coins, int accepted, int limit, List<Card> cards)
        implements CustomPacketPayload {

    /**
     * 난이도 하나.
     *
     * @param assigned   오늘 배정된 퀘스트가 있는지(없으면 나머지는 빈 값)
     * @param type       {@link Quest.Type} 순서(납품 0 · 채굴 1 · 처치 2)
     * @param icon       창에 띄울 아이템
     * @param progress   낸 개수 · 캔 수 · 처치 수
     * @param inBag      납품 퀘스트가 받는 물건이 가방에 몇 개(다른 종류면 0)
     * @param passPoints 끝내면 쌓이는 시즌패스 점수
     * @param state      {@link QuestState} 순서(수락 전 0 · 진행 중 1 · 보상 대기 2 · 오늘 끝 3)
     */
    public record Card(boolean assigned, String title, String target, int type, Identifier icon, int amount,
                       int progress, int inBag, long reward, int passPoints, int state) {
    }

    public static final Type<QuestWindowPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "quest_window"));

    public static final StreamCodec<ByteBuf, QuestWindowPayload> CODEC = StreamCodec.of(
            (buf, payload) -> payload.write(buf), QuestWindowPayload::read);

    private void write(ByteBuf buf) {

        ByteBufCodecs.VAR_INT.encode(buf, session);
        ByteBufCodecs.BOOL.encode(buf, open);
        ByteBufCodecs.VAR_LONG.encode(buf, coins);
        ByteBufCodecs.VAR_INT.encode(buf, accepted);
        ByteBufCodecs.VAR_INT.encode(buf, limit);

        ByteBufCodecs.VAR_INT.encode(buf, cards.size());
        for (Card card : cards) {
            ByteBufCodecs.BOOL.encode(buf, card.assigned());
            ByteBufCodecs.STRING_UTF8.encode(buf, card.title());
            ByteBufCodecs.STRING_UTF8.encode(buf, card.target());
            ByteBufCodecs.VAR_INT.encode(buf, card.type());
            Identifier.STREAM_CODEC.encode(buf, card.icon());
            ByteBufCodecs.VAR_INT.encode(buf, card.amount());
            ByteBufCodecs.VAR_INT.encode(buf, card.progress());
            ByteBufCodecs.VAR_INT.encode(buf, card.inBag());
            ByteBufCodecs.VAR_LONG.encode(buf, card.reward());
            ByteBufCodecs.VAR_INT.encode(buf, card.passPoints());
            ByteBufCodecs.VAR_INT.encode(buf, card.state());
        }
    }

    private static QuestWindowPayload read(ByteBuf buf) {

        int session = ByteBufCodecs.VAR_INT.decode(buf);
        boolean open = ByteBufCodecs.BOOL.decode(buf);
        long coins = ByteBufCodecs.VAR_LONG.decode(buf);
        int accepted = ByteBufCodecs.VAR_INT.decode(buf);
        int limit = ByteBufCodecs.VAR_INT.decode(buf);

        int size = ByteBufCodecs.VAR_INT.decode(buf);
        List<Card> cards = new ArrayList<>(size);
        for (int n = 0; n < size; n++) {
            cards.add(new Card(ByteBufCodecs.BOOL.decode(buf), ByteBufCodecs.STRING_UTF8.decode(buf),
                    ByteBufCodecs.STRING_UTF8.decode(buf), ByteBufCodecs.VAR_INT.decode(buf),
                    Identifier.STREAM_CODEC.decode(buf), ByteBufCodecs.VAR_INT.decode(buf),
                    ByteBufCodecs.VAR_INT.decode(buf), ByteBufCodecs.VAR_INT.decode(buf),
                    ByteBufCodecs.VAR_LONG.decode(buf), ByteBufCodecs.VAR_INT.decode(buf),
                    ByteBufCodecs.VAR_INT.decode(buf)));
        }

        return new QuestWindowPayload(session, open, coins, accepted, limit, cards);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
