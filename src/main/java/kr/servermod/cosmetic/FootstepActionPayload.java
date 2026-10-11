package kr.servermod.cosmetic;

import io.netty.buffer.ByteBuf;
import kr.servermod.ServerMod;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * 클라이언트 → 서버: 발자국 창에서 누른 것 — 켜고 끄기, 상점 모양 고르기, 시즌패스 발도장 고르기, 창 닫음.
 *
 * <p>서버는 이 값을 믿지 않는다: 지금 열린 창인지({@code session}), 발자국을 샀는지·그 발도장을 받았는지는 상자 창과
 * 같은 함수({@link FootstepGui})가 다시 본다({@link FootstepWindow}).
 *
 * @param index 고른 모양의 순서({@link FootstepEffect} · {@code WinterFootstep}). 켜고 끄기·닫기는 0
 */
public record FootstepActionPayload(int session, int action, int index) implements CustomPacketPayload {

    public static final int TOGGLE = 0;
    public static final int EFFECT = 1;
    public static final int SEASON = 2;
    public static final int CLOSE = 3;

    public static FootstepActionPayload of(int session, int action, int index) {
        return new FootstepActionPayload(session, action, index);
    }

    public static FootstepActionPayload close(int session) {
        return new FootstepActionPayload(session, CLOSE, 0);
    }

    public static final Type<FootstepActionPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "footstep_action"));

    public static final StreamCodec<ByteBuf, FootstepActionPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, FootstepActionPayload::session,
            ByteBufCodecs.VAR_INT, FootstepActionPayload::action,
            ByteBufCodecs.VAR_INT, FootstepActionPayload::index,
            FootstepActionPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
