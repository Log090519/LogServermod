package kr.servermod.shop;

import io.netty.buffer.ByteBuf;
import kr.servermod.ServerMod;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * 클라이언트 → 서버: 전용 상점 창에서 누른 것 — 팔기·사기·가공·이름 색/칭호 바꾸기·사기, 창 닫음.
 *
 * <p>서버는 이 값을 믿지 않는다: 품목이 목록에 있는지, 수량이 단추 값인지, 상점 주민에게서 연 창인지·그 자리 근처인지
 * ({@code session}), 이름 꾸미기는 가졌는지·살 수 있는지를 다시 본다({@link ShopWindow}).
 *
 * @param item   팔고 사는 품목(그 밖엔 빈 자리)
 * @param amount 수량 단추 값({@link #ALL} = 전부)
 * @param id     이름 색·칭호 id(빈 글자 = 기본색·칭호 없음)
 */
public record ShopActionPayload(int session, int action, Identifier item, int amount, String id)
        implements CustomPacketPayload {

    public static final int SELL = 0;
    public static final int BUY = 1;
    public static final int PROCESS = 2;
    public static final int SET_COLOR = 3;
    public static final int BUY_COLOR = 4;
    public static final int SET_TITLE = 5;
    public static final int BUY_TITLE = 6;
    public static final int CLOSE = 7;
    /** 디스코드 닉네임 연동 — 숫자 받기 · 풀기(11-04). */
    public static final int DISCORD_LINK = 8;
    public static final int DISCORD_UNLINK = 9;

    /** "전부 판매" — 서버가 가방에 있는 만큼으로 바꾼다. */
    public static final int ALL = -1;

    /** 품목이 없는 누름의 빈 자리. */
    private static final Identifier NONE = Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "none");

    public static ShopActionPayload sell(int session, Identifier item, int amount) {
        return new ShopActionPayload(session, SELL, item, amount, "");
    }

    public static ShopActionPayload buy(int session, Identifier item, int amount) {
        return new ShopActionPayload(session, BUY, item, amount, "");
    }

    /** 낚시꾼 물건 — 같은 아이템의 다른 판(마법부여 낚싯대)은 {@code id} 에 담는다({@link FishingCatalog}). */
    public static ShopActionPayload buy(int session, Identifier item, int amount, String variant) {
        return new ShopActionPayload(session, BUY, item, amount, variant);
    }

    public static ShopActionPayload process(int session) {
        return new ShopActionPayload(session, PROCESS, NONE, 0, "");
    }

    /** 이름 색·칭호 — action 은 {@link #SET_COLOR}·{@link #BUY_COLOR}·{@link #SET_TITLE}·{@link #BUY_TITLE}. */
    public static ShopActionPayload name(int session, int action, String id) {
        return new ShopActionPayload(session, action, NONE, 0, id);
    }

    public static ShopActionPayload close(int session) {
        return new ShopActionPayload(session, CLOSE, NONE, 0, "");
    }

    public static final Type<ShopActionPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "shop_action"));

    public static final StreamCodec<ByteBuf, ShopActionPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, ShopActionPayload::session,
            ByteBufCodecs.VAR_INT, ShopActionPayload::action,
            Identifier.STREAM_CODEC, ShopActionPayload::item,
            ByteBufCodecs.VAR_INT, ShopActionPayload::amount,
            ByteBufCodecs.STRING_UTF8, ShopActionPayload::id,
            ShopActionPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
