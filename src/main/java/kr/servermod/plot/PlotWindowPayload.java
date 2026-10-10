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
 * 서버 → 클라이언트: 부지 관리 창에 그릴 것 — 본 월드 부지 32칸의 자리와 주인(10-10 사용자: 상자 창 대신 직접 그린 창).
 *
 * <p>{@code open} 이면 창을 새로 열고, 아니면 열려 있는 창의 내용만 바꾼다(누른 뒤마다). 부지 자리(좌표)를 같이 보내서
 * 클라이언트가 실제 배치대로 작은 지도를 그린다.
 *
 * @param admin    경매 승인 관리 단추를 띄울지(관리자)
 * @param owned    내가 가진 부지 수 · {@code maxPlots} 한 사람 최대
 * @param price    부지 값 · {@code refund} 반납 환급
 */
public record PlotWindowPayload(int session, boolean open, long coins, boolean admin, int owned, int maxPlots,
                                long price, long refund, List<Entry> plots) implements CustomPacketPayload {

    public static final int FREE = 0;
    public static final int MINE = 1;
    public static final int OTHER = 2;

    /**
     * 부지 한 칸.
     *
     * @param status  {@link #FREE} · {@link #MINE} · {@link #OTHER}
     * @param owner   주인 이름(주인 없으면 빈 글자)
     * @param auction 경매가 걸려 있는지(승인 대기·예정·진행 — 이때는 반납할 수 없다)
     * @param state   경매 상태 글("입찰 진행 중" 등, 없으면 빈 글자)
     */
    public record Entry(int id, int minX, int maxX, int minZ, int maxZ, int status, String owner, boolean auction,
                        String state) {
    }

    public static final Type<PlotWindowPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "plot_window"));

    public static final StreamCodec<ByteBuf, PlotWindowPayload> CODEC = StreamCodec.of(
            (buf, payload) -> payload.write(buf), PlotWindowPayload::read);

    private void write(ByteBuf buf) {

        ByteBufCodecs.VAR_INT.encode(buf, session);
        ByteBufCodecs.BOOL.encode(buf, open);
        ByteBufCodecs.VAR_LONG.encode(buf, coins);
        ByteBufCodecs.BOOL.encode(buf, admin);
        ByteBufCodecs.VAR_INT.encode(buf, owned);
        ByteBufCodecs.VAR_INT.encode(buf, maxPlots);
        ByteBufCodecs.VAR_LONG.encode(buf, price);
        ByteBufCodecs.VAR_LONG.encode(buf, refund);

        ByteBufCodecs.VAR_INT.encode(buf, plots.size());
        for (Entry entry : plots) {
            ByteBufCodecs.VAR_INT.encode(buf, entry.id());
            ByteBufCodecs.VAR_INT.encode(buf, entry.minX());
            ByteBufCodecs.VAR_INT.encode(buf, entry.maxX());
            ByteBufCodecs.VAR_INT.encode(buf, entry.minZ());
            ByteBufCodecs.VAR_INT.encode(buf, entry.maxZ());
            ByteBufCodecs.VAR_INT.encode(buf, entry.status());
            ByteBufCodecs.STRING_UTF8.encode(buf, entry.owner());
            ByteBufCodecs.BOOL.encode(buf, entry.auction());
            ByteBufCodecs.STRING_UTF8.encode(buf, entry.state());
        }
    }

    private static PlotWindowPayload read(ByteBuf buf) {

        int session = ByteBufCodecs.VAR_INT.decode(buf);
        boolean open = ByteBufCodecs.BOOL.decode(buf);
        long coins = ByteBufCodecs.VAR_LONG.decode(buf);
        boolean admin = ByteBufCodecs.BOOL.decode(buf);
        int owned = ByteBufCodecs.VAR_INT.decode(buf);
        int maxPlots = ByteBufCodecs.VAR_INT.decode(buf);
        long price = ByteBufCodecs.VAR_LONG.decode(buf);
        long refund = ByteBufCodecs.VAR_LONG.decode(buf);

        int size = ByteBufCodecs.VAR_INT.decode(buf);
        List<Entry> plots = new ArrayList<>(size);
        for (int n = 0; n < size; n++) {
            plots.add(new Entry(ByteBufCodecs.VAR_INT.decode(buf), ByteBufCodecs.VAR_INT.decode(buf),
                    ByteBufCodecs.VAR_INT.decode(buf), ByteBufCodecs.VAR_INT.decode(buf),
                    ByteBufCodecs.VAR_INT.decode(buf), ByteBufCodecs.VAR_INT.decode(buf),
                    ByteBufCodecs.STRING_UTF8.decode(buf), ByteBufCodecs.BOOL.decode(buf),
                    ByteBufCodecs.STRING_UTF8.decode(buf)));
        }

        return new PlotWindowPayload(session, open, coins, admin, owned, maxPlots, price, refund, plots);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
