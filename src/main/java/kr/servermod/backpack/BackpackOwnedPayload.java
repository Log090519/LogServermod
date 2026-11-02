package kr.servermod.backpack;

import io.netty.buffer.ByteBuf;
import kr.servermod.ServerMod;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * 서버 → 클라이언트: "이 사람은 배낭을 샀다/안 샀다". 들어올 때와 사는 순간에 보낸다 — 단추는 산 사람에게만(발자국과 같다).
 */
public record BackpackOwnedPayload(boolean owned) implements CustomPacketPayload {

    public static final Type<BackpackOwnedPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "backpack_owned"));

    public static final StreamCodec<ByteBuf, BackpackOwnedPayload> CODEC = ByteBufCodecs.BOOL.map(
            BackpackOwnedPayload::new, BackpackOwnedPayload::owned);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
