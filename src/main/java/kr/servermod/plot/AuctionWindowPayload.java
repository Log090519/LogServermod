package kr.servermod.plot;

import io.netty.buffer.ByteBuf;
import kr.servermod.ServerMod;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;

/**
 * 서버 → 클라이언트: 경매 창에 그릴 것(10-11 사용자: 경매장 · 경매 등록도 상자 창 대신 직접 그린 창으로).
 *
 * <p>한 창이 두 가지로 열린다 — {@link #MARKET 경매장}(진행 중인 경매 목록 · 입찰)과 {@link #LISTING 경매 등록}(내 부지 하나를
 * 유지/초기화 중 골라 신청). {@code open} 이면 창을 새로 열고, 아니면 열려 있는 창의 내용만 바꾼다(누른 뒤마다).
 *
 * @param mode     {@link #MARKET} · {@link #LISTING}
 * @param coins    내 잎(입찰할 수 있는지 · 등록비를 낼 수 있는지)
 * @param plotId   경매 등록이면 그 부지(경매장이면 0)
 * @param fee      등록비 · {@code settleMinutes} 마지막 입찰 뒤 이만큼 조용하면 낙찰
 * @param entries  경매장이면 진행 중인 경매(부지 번호 순서)
 */
public record AuctionWindowPayload(int session, boolean open, int mode, long coins, int plotId, long fee,
                                   int settleMinutes, List<Entry> entries) implements CustomPacketPayload {

    public static final int MARKET = 0;
    public static final int LISTING = 1;

    /**
     * 진행 중인 경매 하나.
     *
     * @param currentBid  지금 최고 입찰가(없으면 0) · {@code bidder} 그 사람 이름(없으면 빈 글)
     * @param nextBid     최소 입찰가(첫 입찰이면 시작가) · {@code jumpBid} 크게 올리는 입찰가(현재가 + 5,000)
     * @param mine        내가 최고 입찰자 · {@code seller} 내가 건 부지
     * @param resetOnSale 낙찰되면 초기화해서 넘기는지
     * @param secondsLeft 받을 때 기준 남은 초(입찰이 있으면 낙찰까지, 없으면 유찰까지)
     */
    public record Entry(int plotId, long startingPrice, long currentBid, String bidder, long nextBid, long jumpBid,
                        boolean mine, boolean seller, boolean resetOnSale, int secondsLeft) {
    }

    public static final Type<AuctionWindowPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "auction_window"));

    public static final StreamCodec<ByteBuf, AuctionWindowPayload> CODEC = StreamCodec.of(
            (buf, payload) -> payload.write(buf), AuctionWindowPayload::read);

    private void write(ByteBuf buf) {

        ByteBufCodecs.VAR_INT.encode(buf, session);
        ByteBufCodecs.BOOL.encode(buf, open);
        ByteBufCodecs.VAR_INT.encode(buf, mode);
        ByteBufCodecs.VAR_LONG.encode(buf, coins);
        ByteBufCodecs.VAR_INT.encode(buf, plotId);
        ByteBufCodecs.VAR_LONG.encode(buf, fee);
        ByteBufCodecs.VAR_INT.encode(buf, settleMinutes);

        ByteBufCodecs.VAR_INT.encode(buf, entries.size());
        for (Entry entry : entries) {
            ByteBufCodecs.VAR_INT.encode(buf, entry.plotId());
            ByteBufCodecs.VAR_LONG.encode(buf, entry.startingPrice());
            ByteBufCodecs.VAR_LONG.encode(buf, entry.currentBid());
            ByteBufCodecs.STRING_UTF8.encode(buf, entry.bidder());
            ByteBufCodecs.VAR_LONG.encode(buf, entry.nextBid());
            ByteBufCodecs.VAR_LONG.encode(buf, entry.jumpBid());
            ByteBufCodecs.BOOL.encode(buf, entry.mine());
            ByteBufCodecs.BOOL.encode(buf, entry.seller());
            ByteBufCodecs.BOOL.encode(buf, entry.resetOnSale());
            ByteBufCodecs.VAR_INT.encode(buf, entry.secondsLeft());
        }
    }

    private static AuctionWindowPayload read(ByteBuf buf) {

        int session = ByteBufCodecs.VAR_INT.decode(buf);
        boolean open = ByteBufCodecs.BOOL.decode(buf);
        int mode = ByteBufCodecs.VAR_INT.decode(buf);
        long coins = ByteBufCodecs.VAR_LONG.decode(buf);
        int plotId = ByteBufCodecs.VAR_INT.decode(buf);
        long fee = ByteBufCodecs.VAR_LONG.decode(buf);
        int settleMinutes = ByteBufCodecs.VAR_INT.decode(buf);

        int count = ByteBufCodecs.VAR_INT.decode(buf);
        List<Entry> entries = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            entries.add(new Entry(ByteBufCodecs.VAR_INT.decode(buf), ByteBufCodecs.VAR_LONG.decode(buf),
                    ByteBufCodecs.VAR_LONG.decode(buf), ByteBufCodecs.STRING_UTF8.decode(buf),
                    ByteBufCodecs.VAR_LONG.decode(buf), ByteBufCodecs.VAR_LONG.decode(buf), ByteBufCodecs.BOOL.decode(buf),
                    ByteBufCodecs.BOOL.decode(buf), ByteBufCodecs.BOOL.decode(buf), ByteBufCodecs.VAR_INT.decode(buf)));
        }

        return new AuctionWindowPayload(session, open, mode, coins, plotId, fee, settleMinutes, entries);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
