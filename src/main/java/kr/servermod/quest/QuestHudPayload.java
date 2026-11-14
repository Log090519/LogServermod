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
 * 서버 → 클라이언트: 화면 구석의 퀘스트 도우미 창에 그릴 오늘의 퀘스트(11-11 사용자 "엔더 드래곤 잡을 때 뜨는 바처럼 나오는 게 아니라,
 * 메이플스토리처럼 퀘스트 창이 작게 따로 나오듯이, 접었다가 펼 수도 있게끔").
 *
 * <p>진행 · 수락 · 보상 · 자정 · 접속 때 {@link QuestManager#updateHud} 가 보낸다(같은 내용이면 다시 안 보냄).
 * {@code show} 가 false 면 숨긴다 — 원정 · 튜토리얼 중엔 원정 목표가 위쪽 막대를 쓴다. 접기는 클라이언트가 정한다.
 *
 * @param lines 쉬움 · 보통 · 어려움 순서, 오늘 배정된 것만
 */
public record QuestHudPayload(boolean show, List<Line> lines) implements CustomPacketPayload {

    /**
     * 퀘스트 하나.
     *
     * @param difficulty {@link Difficulty} 순서
     * @param inBag      납품 퀘스트를 진행 중일 때 가방에 든 수(아니면 -1)
     * @param state      {@link QuestState} 순서(수락 전 0 · 진행 중 1 · 보상 대기 2 · 오늘 끝 3)
     */
    public record Line(int difficulty, String title, int progress, int amount, int inBag, int state) {
    }

    public static final QuestHudPayload HIDDEN = new QuestHudPayload(false, List.of());

    public static final Type<QuestHudPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "quest_hud"));

    public static final StreamCodec<ByteBuf, QuestHudPayload> CODEC = StreamCodec.of(
            (buf, payload) -> payload.write(buf), QuestHudPayload::read);

    private void write(ByteBuf buf) {

        ByteBufCodecs.BOOL.encode(buf, show);
        ByteBufCodecs.VAR_INT.encode(buf, lines.size());

        for (Line line : lines) {
            ByteBufCodecs.VAR_INT.encode(buf, line.difficulty());
            ByteBufCodecs.STRING_UTF8.encode(buf, line.title());
            ByteBufCodecs.VAR_INT.encode(buf, line.progress());
            ByteBufCodecs.VAR_INT.encode(buf, line.amount());
            ByteBufCodecs.VAR_INT.encode(buf, line.inBag() + 1);
            ByteBufCodecs.VAR_INT.encode(buf, line.state());
        }
    }

    private static QuestHudPayload read(ByteBuf buf) {

        boolean show = ByteBufCodecs.BOOL.decode(buf);
        int size = ByteBufCodecs.VAR_INT.decode(buf);
        List<Line> lines = new ArrayList<>(size);

        for (int n = 0; n < size; n++) {
            lines.add(new Line(ByteBufCodecs.VAR_INT.decode(buf), ByteBufCodecs.STRING_UTF8.decode(buf),
                    ByteBufCodecs.VAR_INT.decode(buf), ByteBufCodecs.VAR_INT.decode(buf),
                    ByteBufCodecs.VAR_INT.decode(buf) - 1, ByteBufCodecs.VAR_INT.decode(buf)));
        }

        return new QuestHudPayload(show, lines);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
