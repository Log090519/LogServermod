package kr.servermod.gui;

import io.netty.buffer.ByteBuf;
import kr.servermod.ServerMod;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * 클라이언트 → 서버: 바닐라 마법부여대 · 모루 창의 옆 탭을 눌렀다(11-16 사용자: 보조 손에 드는 대신 창의 단추로).
 *
 * <p>서버는 이 값을 믿지 않는다 — 지금 정말 그 바닐라 창이 열려 있는지 본 뒤에만 전용 창을 연다({@link StationTabs}).
 *
 * @param kind {@link #ENCHANT} 마법부여대의 특별 부여 · {@link #REINFORCE} 모루의 추가 강화 · {@link #PROCESS} 모루의 강화석 가공(1.6.0)
 */
public record StationTabPayload(int kind) implements CustomPacketPayload {

    public static final int ENCHANT = 0;
    public static final int REINFORCE = 1;
    /** 1.6.0 — 상점에서 옮겨 온 강화석 가공(모루 셋째 탭). */
    public static final int PROCESS = 2;

    public static final Type<StationTabPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "station_tab"));

    public static final StreamCodec<ByteBuf, StationTabPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, StationTabPayload::kind,
            StationTabPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
