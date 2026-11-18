package kr.servermod.reinforce;

import io.netty.buffer.ByteBuf;
import kr.servermod.ServerMod;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * 클라이언트 → 서버: 추가 강화 창에서 누른 것 — 강화 한 번, 창 닫음.
 *
 * <p>서버는 이 값을 믿지 않는다: 지금 열린 창인지·연 자리 근처인지({@code session}), 그 인챈트가 허용 목록에 있고 주 손
 * 도구에 지금 그 레벨로 붙어 있는지는 상자 창과 같은 {@link ReinforceManager#attempt} 가 다시 본다({@link ReinforceWindow}).
 *
 * @param enchantment 올릴 인챈트 · {@code level} 창이 본 지금 레벨(다르면 도구가 바뀐 것 — 멈춘다)
 */
public record ReinforceActionPayload(int session, int action, Identifier enchantment, int level)
        implements CustomPacketPayload {

    public static final int ATTEMPT = 0;
    public static final int CLOSE = 1;
    /** 가방의 다른 도구를 고름(11-16) — 칸 번호는 {@code level} 자리에 싣는다. */
    public static final int SELECT = 2;
    /** 옆 탭으로 바닐라 모루 창에 돌아감(11-16). */
    public static final int BACK = 3;
    /** 옆 탭으로 강화석 가공 창에 감(1.6.0 — 모루 셋째 탭). */
    public static final int PROCESS_TAB = 4;

    private static final Identifier NONE = Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "none");

    public static ReinforceActionPayload attempt(int session, Identifier enchantment, int level) {
        return new ReinforceActionPayload(session, ATTEMPT, enchantment, level);
    }

    public static ReinforceActionPayload select(int session, int slot) {
        return new ReinforceActionPayload(session, SELECT, NONE, slot);
    }

    public static ReinforceActionPayload back(int session) {
        return new ReinforceActionPayload(session, BACK, NONE, 0);
    }

    public static ReinforceActionPayload processTab(int session) {
        return new ReinforceActionPayload(session, PROCESS_TAB, NONE, 0);
    }

    public static ReinforceActionPayload close(int session) {
        return new ReinforceActionPayload(session, CLOSE, NONE, 0);
    }

    public static final Type<ReinforceActionPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "reinforce_action"));

    public static final StreamCodec<ByteBuf, ReinforceActionPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, ReinforceActionPayload::session,
            ByteBufCodecs.VAR_INT, ReinforceActionPayload::action,
            Identifier.STREAM_CODEC, ReinforceActionPayload::enchantment,
            ByteBufCodecs.VAR_INT, ReinforceActionPayload::level,
            ReinforceActionPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
