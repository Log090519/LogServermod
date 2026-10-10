package kr.servermod.cosmetic;

import io.netty.buffer.ByteBuf;
import kr.servermod.ServerMod;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * 클라이언트 → 서버: "발자국 부적 창 열어 줘". 인벤토리 화면의 발자국 단추({@code client/InventoryButtons})가 보낸다.
 * 담을 것이 없어 빈 신호다 — 시즌패스 단추의 {@code OpenPassPayload} 와 같은 짜임(10-11).
 */
public record OpenFootstepPayload() implements CustomPacketPayload {

    public static final OpenFootstepPayload INSTANCE = new OpenFootstepPayload();

    public static final Type<OpenFootstepPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "open_footstep"));

    public static final StreamCodec<ByteBuf, OpenFootstepPayload> CODEC = StreamCodec.unit(INSTANCE);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
