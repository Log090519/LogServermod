package kr.servermod.plot;

import io.netty.buffer.ByteBuf;
import kr.servermod.ServerMod;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * 클라이언트 → 서버: 경매 창에서 누른 것 — 입찰, 유지/초기화로 등록 신청, 부지 관리로 돌아가기, 창 닫음.
 *
 * <p>서버는 이 값을 믿지 않는다: 지금 열린 창인지·연 자리 근처인지({@code session}), 입찰액이 지금 최소/크게 올리는 값과
 * 같은지(그사이 값이 오르면 거절하고 새 값을 보낸다), 내 부지인지는 상자 창과 같은 함수가 다시 본다({@link AuctionWindow}).
 *
 * @param plotId 입찰·등록할 부지 · {@code amount} 창이 본 입찰액(그 밖엔 0)
 */
public record AuctionActionPayload(int session, int action, int plotId, long amount) implements CustomPacketPayload {

    public static final int BID = 0;
    public static final int LIST_KEEP = 1;
    public static final int LIST_RESET = 2;
    public static final int BACK = 3;
    public static final int CLOSE = 4;

    public static AuctionActionPayload bid(int session, int plotId, long amount) {
        return new AuctionActionPayload(session, BID, plotId, amount);
    }

    public static AuctionActionPayload of(int session, int action, int plotId) {
        return new AuctionActionPayload(session, action, plotId, 0);
    }

    public static AuctionActionPayload close(int session) {
        return new AuctionActionPayload(session, CLOSE, 0, 0);
    }

    public static final Type<AuctionActionPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "auction_action"));

    public static final StreamCodec<ByteBuf, AuctionActionPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, AuctionActionPayload::session,
            ByteBufCodecs.VAR_INT, AuctionActionPayload::action,
            ByteBufCodecs.VAR_INT, AuctionActionPayload::plotId,
            ByteBufCodecs.VAR_LONG, AuctionActionPayload::amount,
            AuctionActionPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
