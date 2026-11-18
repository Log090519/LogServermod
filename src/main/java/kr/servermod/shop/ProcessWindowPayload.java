package kr.servermod.shop;

import io.netty.buffer.ByteBuf;
import kr.servermod.ServerMod;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * 서버 → 클라이언트: 강화석 가공 창에 그릴 것({@link ProcessWindow}, 1.6.0 — 상점에서 모루 옆 탭으로 옮김).
 *
 * <p>{@code open} 이면 창을 새로 열고, 아니면 열려 있는 창의 내용만 바꾼다(가공한 뒤마다).
 *
 * @param stones    가방의 강화석 · {@code processed} 가공된 강화석
 * @param coins     가진 잎 · {@code cost} 한 번에 드는 잎
 */
public record ProcessWindowPayload(int session, boolean open, int stones, int processed, long coins, long cost)
        implements CustomPacketPayload {

    public static final Type<ProcessWindowPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "process_window"));

    public static final StreamCodec<ByteBuf, ProcessWindowPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, ProcessWindowPayload::session,
            ByteBufCodecs.BOOL, ProcessWindowPayload::open,
            ByteBufCodecs.VAR_INT, ProcessWindowPayload::stones,
            ByteBufCodecs.VAR_INT, ProcessWindowPayload::processed,
            ByteBufCodecs.VAR_LONG, ProcessWindowPayload::coins,
            ByteBufCodecs.VAR_LONG, ProcessWindowPayload::cost,
            ProcessWindowPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
