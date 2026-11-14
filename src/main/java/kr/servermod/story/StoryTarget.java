package kr.servermod.story;

import io.netty.buffer.ByteBuf;
import kr.servermod.ServerMod;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * 지금 목표가 있는 자리(11-11 사용자 "구조물을 향해 가는 미션일 때 퀘스트 위치를 화살표로") — 서버가 스토리 모드인 사람에게 보내면
 * 클라이언트가 화면 위 가운데에 그쪽을 가리키는 화살표와 남은 거리를 그린다({@code client/StoryTargetHud}). shown = false 면 지운다.
 */
public final class StoryTarget {

    private StoryTarget() {
    }

    public record Payload(boolean shown, double x, double y, double z) implements CustomPacketPayload {

        public static final Payload NONE = new Payload(false, 0, 0, 0);

        public static final Type<Payload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "story_target"));

        public static final StreamCodec<ByteBuf, Payload> CODEC = StreamCodec.composite(
                ByteBufCodecs.BOOL, Payload::shown, ByteBufCodecs.DOUBLE, Payload::x, ByteBufCodecs.DOUBLE, Payload::y,
                ByteBufCodecs.DOUBLE, Payload::z, Payload::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }
}
