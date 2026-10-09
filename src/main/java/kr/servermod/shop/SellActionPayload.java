package kr.servermod.shop;

import io.netty.buffer.ByteBuf;
import kr.servermod.ServerMod;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * 클라이언트 → 서버: 전용 판매 창에서 누른 것 — 팔기, 상점 첫 화면으로 돌아가기, 창 닫음.
 *
 * <p>서버는 이 값을 믿지 않는다: 품목이 판매 목록에 있는지, 수량이 단추 값({@link SellScreenPayload#AMOUNTS})인지,
 * 창을 연 그 자리 근처인지({@code session})를 다시 본다 — 아무 데서나 팔 수 있게 되면 상점 주민이 필요 없어진다.
 */
public record SellActionPayload(int session, int action, Identifier item, int amount) implements CustomPacketPayload {

    public static final int SELL = 0;
    public static final int BACK = 1;
    public static final int CLOSE = 2;

    /** "전부 판매" — 서버가 가방에 있는 만큼으로 바꾼다. */
    public static final int ALL = -1;

    /** 팔기 말고는 품목이 없다 — 빈 자리. */
    private static final Identifier NONE = Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "none");

    public static SellActionPayload sell(int session, Identifier item, int amount) {
        return new SellActionPayload(session, SELL, item, amount);
    }

    public static SellActionPayload back(int session) {
        return new SellActionPayload(session, BACK, NONE, 0);
    }

    public static SellActionPayload close(int session) {
        return new SellActionPayload(session, CLOSE, NONE, 0);
    }

    public static final Type<SellActionPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "sell_action"));

    public static final StreamCodec<ByteBuf, SellActionPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, SellActionPayload::session,
            ByteBufCodecs.VAR_INT, SellActionPayload::action,
            Identifier.STREAM_CODEC, SellActionPayload::item,
            ByteBufCodecs.VAR_INT, SellActionPayload::amount,
            SellActionPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
