package kr.servermod.cosmetic;

import io.netty.buffer.ByteBuf;
import kr.servermod.ServerMod;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * 서버 → 클라이언트: 발자국 창에 그릴 것(10-11 사용자: 상자 창 대신 직접 그린 창).
 *
 * <p>{@code open} 이면 창을 새로 열고, 아니면 열려 있는 창의 내용만 바꾼다(누른 뒤마다). 모양 목록(상점 모양 9 ·
 * 시즌패스 발도장 4)은 공용 코드라 클라이언트가 {@link FootstepEffect}·{@code WinterFootstep} 에서 직접 읽고,
 * 여기엔 사람마다 다른 것만 담는다.
 *
 * @param owned       발자국을 샀는지 · {@code on} 켜졌는지
 * @param selected    고른 모양 id(상점 모양 또는 시즌패스 발도장). 안 샀으면 빈 글
 * @param seasonOwned 받은 시즌패스 발도장 — {@code WinterFootstep} 순서대로 비트
 * @param price       상점 값(안 샀을 때 안내)
 */
public record FootstepWindowPayload(int session, boolean open, boolean owned, boolean on, String selected,
                                    int seasonOwned, long price) implements CustomPacketPayload {

    public static final Type<FootstepWindowPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "footstep_window"));

    public static final StreamCodec<ByteBuf, FootstepWindowPayload> CODEC = StreamCodec.of(
            (buf, payload) -> payload.write(buf), FootstepWindowPayload::read);

    private void write(ByteBuf buf) {
        ByteBufCodecs.VAR_INT.encode(buf, session);
        ByteBufCodecs.BOOL.encode(buf, open);
        ByteBufCodecs.BOOL.encode(buf, owned);
        ByteBufCodecs.BOOL.encode(buf, on);
        ByteBufCodecs.STRING_UTF8.encode(buf, selected);
        ByteBufCodecs.VAR_INT.encode(buf, seasonOwned);
        ByteBufCodecs.VAR_LONG.encode(buf, price);
    }

    private static FootstepWindowPayload read(ByteBuf buf) {
        return new FootstepWindowPayload(ByteBufCodecs.VAR_INT.decode(buf), ByteBufCodecs.BOOL.decode(buf),
                ByteBufCodecs.BOOL.decode(buf), ByteBufCodecs.BOOL.decode(buf), ByteBufCodecs.STRING_UTF8.decode(buf),
                ByteBufCodecs.VAR_INT.decode(buf), ByteBufCodecs.VAR_LONG.decode(buf));
    }

    /** 이 시즌패스 발도장(순서 i)을 받았는지. */
    public boolean ownsSeason(int index) {
        return (seasonOwned & (1 << index)) != 0;
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
