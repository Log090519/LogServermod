package kr.servermod.shop;

import io.netty.buffer.ByteBuf;
import kr.servermod.ServerMod;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * 클라이언트 → 서버: 강화석 가공 창에서 누른 것({@link ProcessWindow}).
 *
 * <p>서버는 이 값을 믿지 않는다 — 지금 열린 창인지, 연 모루 근처인지 보고, 가공은 상점 때와 같은 함수가 돌과 잎을 다시 센다.
 */
public record ProcessActionPayload(int session, int action) implements CustomPacketPayload {

    /** 강화석 하나 가공. */
    public static final int PROCESS = 0;
    public static final int CLOSE = 1;
    /** 옆 탭 — 바닐라 모루 창으로. */
    public static final int BACK = 2;
    /** 옆 탭 — 추가 강화 창으로. */
    public static final int REINFORCE = 3;

    public static final Type<ProcessActionPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "process_action"));

    public static final StreamCodec<ByteBuf, ProcessActionPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, ProcessActionPayload::session,
            ByteBufCodecs.VAR_INT, ProcessActionPayload::action,
            ProcessActionPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
