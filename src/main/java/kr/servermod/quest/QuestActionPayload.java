package kr.servermod.quest;

import io.netty.buffer.ByteBuf;
import kr.servermod.ServerMod;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * 클라이언트 → 서버: 퀘스트 창에서 누른 것 — 수락·납품·보상 받기·시즌패스 열기, 창 닫음.
 *
 * <p>서버는 이 값을 믿지 않는다: 지금 열린 창인지·연 자리 근처인지({@code session}), 그 난이도가 그 상태인지는
 * 상자 창과 같은 {@link QuestManager} 가 다시 본다({@link QuestWindow}).
 *
 * @param difficulty {@link Difficulty} 순서(쉬움 0 · 보통 1 · 어려움 2). 난이도가 없는 누름은 0
 */
public record QuestActionPayload(int session, int action, int difficulty) implements CustomPacketPayload {

    public static final int ACCEPT = 0;
    public static final int DELIVER = 1;
    public static final int CLAIM = 2;
    public static final int PASS = 3;
    public static final int CLOSE = 4;

    public static QuestActionPayload of(int session, int action, Difficulty difficulty) {
        return new QuestActionPayload(session, action, difficulty.ordinal());
    }

    public static QuestActionPayload pass(int session) {
        return new QuestActionPayload(session, PASS, 0);
    }

    public static QuestActionPayload close(int session) {
        return new QuestActionPayload(session, CLOSE, 0);
    }

    public static final Type<QuestActionPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "quest_action"));

    public static final StreamCodec<ByteBuf, QuestActionPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, QuestActionPayload::session,
            ByteBufCodecs.VAR_INT, QuestActionPayload::action,
            ByteBufCodecs.VAR_INT, QuestActionPayload::difficulty,
            QuestActionPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
