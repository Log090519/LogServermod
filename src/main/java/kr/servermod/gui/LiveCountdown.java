package kr.servermod.gui;

import io.netty.buffer.ByteBuf;
import kr.servermod.ServerMod;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;

/**
 * 서버 → 클라이언트: 채팅에 "글 + 남은 시간" 한 줄을 넣고, 그 줄의 시간을 1초마다 줄인다(10-24 사용자 "채팅이 안 움직인다,
 * 움직이게 할 수 있으면"). 다 줄면 {@code done} 으로 바뀌고 멈춘다. 클라이언트 쪽은 {@code client/LiveChat}.
 * 시간은 서버 · 클라이언트 시계가 달라도 맞게 남은 초로 보낸다.
 *
 * @param text    시간 앞 글("승선 마감까지 ")
 * @param seconds 남은 초
 * @param done    다 줄었을 때 바꿔 쓸 글
 * @param color   글 색(RGB)
 */
public record LiveCountdown(String text, int seconds, String done, int color) implements CustomPacketPayload {

    public static final Type<LiveCountdown> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "live_countdown"));

    public static final StreamCodec<ByteBuf, LiveCountdown> CODEC = StreamCodec.composite(
            ByteBufCodecs.STRING_UTF8, LiveCountdown::text,
            ByteBufCodecs.VAR_INT, LiveCountdown::seconds,
            ByteBufCodecs.STRING_UTF8, LiveCountdown::done,
            ByteBufCodecs.INT, LiveCountdown::color,
            LiveCountdown::new);

    /** 보낸다. 우리 모드가 없는 클라이언트면 false(부르는 쪽이 멈춘 글로). */
    public static boolean send(ServerPlayer player, String text, int seconds, String done, int color) {
        if (!ServerPlayNetworking.canSend(player, TYPE)) {
            return false;
        }
        ServerPlayNetworking.send(player, new LiveCountdown(text, seconds, done, color));
        return true;
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
