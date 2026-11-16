package kr.servermod.enchant;

import io.netty.buffer.ByteBuf;
import kr.servermod.ServerMod;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * 클라이언트 → 서버: 특별 마법 부여 창에서 누른 것 — 물음표 책(셋 중 무엇이든 결과는 같다), 창 닫음.
 *
 * <p>서버는 이 값을 믿지 않는다: 지금 열린 창인지·연 자리 근처인지({@code session}), 도구·레벨·강화석은 상자 창과 같은
 * {@link EnchantManager#attempt} 가 다시 본다({@link EnchantWindow}).
 *
 * @param slot {@link #SELECT} 일 때 고른 가방 칸(그 밖엔 0)
 */
public record EnchantActionPayload(int session, int action, int slot) implements CustomPacketPayload {

    public static final int ATTEMPT = 0;
    public static final int CLOSE = 1;
    /** 가방의 다른 도구를 고름(11-16). */
    public static final int SELECT = 2;
    /** 옆 탭으로 바닐라 마법부여대 창에 돌아감(11-16). */
    public static final int BACK = 3;

    public EnchantActionPayload(int session, int action) {
        this(session, action, 0);
    }

    public static final Type<EnchantActionPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "enchant_action"));

    public static final StreamCodec<ByteBuf, EnchantActionPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, EnchantActionPayload::session,
            ByteBufCodecs.VAR_INT, EnchantActionPayload::action,
            ByteBufCodecs.VAR_INT, EnchantActionPayload::slot,
            EnchantActionPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
