package kr.servermod.backpack;

import io.netty.buffer.ByteBuf;
import kr.servermod.ServerMod;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * 클라이언트 → 서버: "배낭 열어 줘". 인벤토리 화면의 배낭 단추({@code client/InventoryButtons})가 보낸다. 발자국 단추와 같은 빈 신호.
 */
public record OpenBackpackPayload() implements CustomPacketPayload {

    public static final OpenBackpackPayload INSTANCE = new OpenBackpackPayload();

    public static final Type<OpenBackpackPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "open_backpack"));

    public static final StreamCodec<ByteBuf, OpenBackpackPayload> CODEC = StreamCodec.unit(INSTANCE);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
