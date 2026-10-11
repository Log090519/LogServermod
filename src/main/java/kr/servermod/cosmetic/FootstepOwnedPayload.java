package kr.servermod.cosmetic;

import io.netty.buffer.ByteBuf;
import kr.servermod.ServerMod;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * 서버 → 클라이언트: "이 사람은 발자국을 샀다/안 샀다". 들어올 때와 사는(옮기는) 순간에 보낸다.
 *
 * <p>안 샀으면 인벤토리 화면에 발자국 단추를 아예 띄우지 않는다(10-11 사용자: "안 사면 아이콘 자체를 안 띄우고 사면 띄우게").
 * 단추는 클라이언트가 그려서, 샀는지를 클라이언트가 알아야 한다({@code client/InventoryButtons}).
 */
public record FootstepOwnedPayload(boolean owned) implements CustomPacketPayload {

    public static final Type<FootstepOwnedPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "footstep_owned"));

    public static final StreamCodec<ByteBuf, FootstepOwnedPayload> CODEC = ByteBufCodecs.BOOL.map(
            FootstepOwnedPayload::new, FootstepOwnedPayload::owned);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
