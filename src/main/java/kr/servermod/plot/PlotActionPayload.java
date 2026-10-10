package kr.servermod.plot;

import io.netty.buffer.ByteBuf;
import kr.servermod.ServerMod;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * 클라이언트 → 서버: 부지 관리 창에서 누른 것 — 사기 · 반납 · 경매 등록 · 경매장 · 경매 승인 관리, 창 닫음.
 *
 * <p>서버는 이 값을 믿지 않는다: 지금 열린 창인지·연 자리 근처인지({@code session}), 그 부지가 비었는지·내 것인지·경매에
 * 걸렸는지, 관리자인지를 다시 본다({@link PlotWindow}). 사기·반납은 상자 창과 같은 함수.
 *
 * @param plot 부지 번호(부지가 없는 누름은 0)
 */
public record PlotActionPayload(int session, int action, int plot) implements CustomPacketPayload {

    public static final int BUY = 0;
    public static final int RELEASE = 1;
    public static final int LIST = 2;
    public static final int MARKET = 3;
    public static final int ADMIN = 4;
    public static final int CLOSE = 5;

    public static PlotActionPayload of(int session, int action, int plot) {
        return new PlotActionPayload(session, action, plot);
    }

    public static PlotActionPayload close(int session) {
        return new PlotActionPayload(session, CLOSE, 0);
    }

    public static final Type<PlotActionPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "plot_action"));

    public static final StreamCodec<ByteBuf, PlotActionPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, PlotActionPayload::session,
            ByteBufCodecs.VAR_INT, PlotActionPayload::action,
            ByteBufCodecs.VAR_INT, PlotActionPayload::plot,
            PlotActionPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
