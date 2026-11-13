package kr.servermod.pass;

import io.netty.buffer.ByteBuf;
import kr.servermod.ServerMod;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * 클라이언트 → 서버: 시즌패스 창에서 누른 것 — 한 칸 받기, 모두 받기, 겨울 꾸미기 칸 누르기·끄기, 창 닫음.
 *
 * <p>서버는 이 값을 믿지 않는다: 지금 열린 창인지({@code session}), 그 단계에 닿았는지·유료 줄이 열렸는지·그 꾸미기를
 * 가졌는지는 상자 창과 같은 함수({@link SeasonPassGui} · {@link WinterCosmeticsGui})가 다시 본다({@link SeasonPassWindow}).
 *
 * @param a 받기는 단계, 꾸미기는 종류({@link WinterCosmetics.Kind} 순서)
 * @param b 받기는 줄(0 무료 · 1 유료), 꾸미기 누르기는 그 종류 목록의 순서
 */
public record SeasonPassActionPayload(int session, int action, int a, int b) implements CustomPacketPayload {

    public static final int CLAIM = 0;
    public static final int CLAIM_ALL = 1;
    /** 꾸미기 칸 — 상자 창처럼 손에 드는 것·머리 장식은 꺼내고, 나머지는 켠다. */
    public static final int PRESS = 2;
    public static final int OFF = 3;
    public static final int CLOSE = 4;
    /** 내 부지로(11-13 사용자 "부지 들어가는걸 시즌패스 창에 두자") — a · b 는 보지 않는다. */
    public static final int PLOT = 5;

    public static SeasonPassActionPayload of(int session, int action, int a, int b) {
        return new SeasonPassActionPayload(session, action, a, b);
    }

    public static SeasonPassActionPayload close(int session) {
        return new SeasonPassActionPayload(session, CLOSE, 0, 0);
    }

    public static final Type<SeasonPassActionPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "season_pass_action"));

    public static final StreamCodec<ByteBuf, SeasonPassActionPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, SeasonPassActionPayload::session,
            ByteBufCodecs.VAR_INT, SeasonPassActionPayload::action,
            ByteBufCodecs.VAR_INT, SeasonPassActionPayload::a,
            ByteBufCodecs.VAR_INT, SeasonPassActionPayload::b,
            SeasonPassActionPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
