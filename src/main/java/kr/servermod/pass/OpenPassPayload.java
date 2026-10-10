package kr.servermod.pass;

import io.netty.buffer.ByteBuf;
import kr.servermod.ServerMod;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * 클라이언트 → 서버: "시즌패스 창 열어 줘". 인벤토리 화면의 시즌패스 단추({@code client/InventoryButtons})가 보낸다.
 * 담을 것이 없어 빈 신호다.
 *
 * <p>명령어(/시즌패스)를 대신 보내도 되지만, 이 신호를 받는 서버인지 클라이언트가 알 수 있어서
 * ({@code ClientPlayNetworking.canSend}) 우리 서버가 아닌 곳에선 단추를 아예 안 띄울 수 있다.
 */
public record OpenPassPayload() implements CustomPacketPayload {

    public static final OpenPassPayload INSTANCE = new OpenPassPayload();

    public static final Type<OpenPassPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "open_pass"));

    public static final StreamCodec<ByteBuf, OpenPassPayload> CODEC = StreamCodec.unit(INSTANCE);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
