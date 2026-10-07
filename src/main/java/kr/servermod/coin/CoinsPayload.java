package kr.servermod.coin;

import io.netty.buffer.ByteBuf;
import kr.servermod.ServerMod;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * 서버 → 클라이언트: 내 잎. 접속할 때 한 번, 바뀔 때마다 보낸다.
 * 클라이언트는 인벤토리 화면 위에 잎 그림과 함께 띄운다(10-07 사용자: "현재 가지고 있는 코인을 표시, 반투명한 UI").
 */
public record CoinsPayload(long coins) implements CustomPacketPayload {

    public static final Type<CoinsPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "coins"));

    public static final StreamCodec<ByteBuf, CoinsPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_LONG, CoinsPayload::coins,
            CoinsPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
