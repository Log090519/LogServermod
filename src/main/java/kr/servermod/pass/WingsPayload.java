package kr.servermod.pass;

import io.netty.buffer.ByteBuf;
import kr.servermod.ServerMod;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.util.UUID;

/**
 * 서버 → 클라이언트: 이 플레이어가 지금 고른 겉날개 스킨. 빈 문자열이면 없음.
 *
 * <p>겉날개 그림은 클라이언트가 바꾼다(11-08, {@code mixin/ElytraSkinMixin}). 그러려면 누가 무슨 날개를
 * 골랐는지 클라이언트가 알아야 해서, 접속할 때 모두의 것을 한 번 받고 바뀔 때마다 하나씩 받는다.
 */
public record WingsPayload(UUID player, String wings) implements CustomPacketPayload {

    public static final Type<WingsPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "wings"));

    public static final StreamCodec<ByteBuf, WingsPayload> CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, WingsPayload::player,
            ByteBufCodecs.STRING_UTF8, WingsPayload::wings,
            WingsPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
