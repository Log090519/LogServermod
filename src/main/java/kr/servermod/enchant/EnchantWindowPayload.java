package kr.servermod.enchant;

import io.netty.buffer.ByteBuf;
import kr.servermod.ServerMod;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * 서버 → 클라이언트: 특별 마법 부여 창에 그릴 것(10-11 사용자: "인챈트 GUI 변경" — 상자 창 대신 직접 그린 창).
 *
 * <p>{@code open} 이면 창을 새로 열고, 아니면 열려 있는 창의 내용만 바꾼다(누른 뒤마다). 도구 그림은 클라이언트가 자기 주 손을
 * 그린다. 특별 인챈트 목록(이름·설명)은 공용 코드라 클라이언트가 {@link SpecialEnchant} 에서 직접 읽는다.
 *
 * @param levels    경험치 레벨 · {@code cost} 한 번에 드는 레벨
 * @param raw       가방의 강화석 · {@code processed} 가공된 강화석
 * @param nextStone 다음에 쓸 것(0 없음 · 1 강화석 · 2 가공된 강화석) — 보조 손 먼저, 없으면 가공된 것부터
 * @param category  주 손 도구 종류({@link ToolCategory} 순서, -1 이면 못 붙이는 것)
 * @param current   주 손 도구에 지금 붙은 특별 인챈트 id(없으면 빈 글) · {@code currentLevel} 그 레벨
 * @param result    방금 누른 부여의 결과 — {@link EnchantManager.EnchantResult} 순서 + 1(0 이면 결과 없음)
 * @param slot      고른 도구가 있는 가방 칸(11-16 — 주 손 대신 가방에서 고른다) · {@code tools} 부여할 수 있는 도구가 든 칸들
 * @param station   마법부여대 창의 옆 탭으로 열었는지 — 그러면 우리 창에도 탭을 그려 바닐라 창으로 돌아갈 수 있다
 */
public record EnchantWindowPayload(int session, boolean open, int levels, int cost, int raw, int processed,
                                   int nextStone, int category, String current, int currentLevel, int result,
                                   int slot, java.util.List<Integer> tools, boolean station)
        implements CustomPacketPayload {

    public static final int NO_RESULT = 0;

    public static final Type<EnchantWindowPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "enchant_window"));

    public static final StreamCodec<ByteBuf, EnchantWindowPayload> CODEC = StreamCodec.of(
            (buf, payload) -> payload.write(buf), EnchantWindowPayload::read);

    private void write(ByteBuf buf) {
        ByteBufCodecs.VAR_INT.encode(buf, session);
        ByteBufCodecs.BOOL.encode(buf, open);
        ByteBufCodecs.VAR_INT.encode(buf, levels);
        ByteBufCodecs.VAR_INT.encode(buf, cost);
        ByteBufCodecs.VAR_INT.encode(buf, raw);
        ByteBufCodecs.VAR_INT.encode(buf, processed);
        ByteBufCodecs.VAR_INT.encode(buf, nextStone);
        ByteBufCodecs.VAR_INT.encode(buf, category);
        ByteBufCodecs.STRING_UTF8.encode(buf, current);
        ByteBufCodecs.VAR_INT.encode(buf, currentLevel);
        ByteBufCodecs.VAR_INT.encode(buf, result);
        ByteBufCodecs.VAR_INT.encode(buf, slot);
        ByteBufCodecs.VAR_INT.encode(buf, tools.size());
        for (int each : tools) {
            ByteBufCodecs.VAR_INT.encode(buf, each);
        }
        ByteBufCodecs.BOOL.encode(buf, station);
    }

    private static EnchantWindowPayload read(ByteBuf buf) {
        int session = ByteBufCodecs.VAR_INT.decode(buf);
        boolean open = ByteBufCodecs.BOOL.decode(buf);
        int levels = ByteBufCodecs.VAR_INT.decode(buf);
        int cost = ByteBufCodecs.VAR_INT.decode(buf);
        int raw = ByteBufCodecs.VAR_INT.decode(buf);
        int processed = ByteBufCodecs.VAR_INT.decode(buf);
        int nextStone = ByteBufCodecs.VAR_INT.decode(buf);
        int category = ByteBufCodecs.VAR_INT.decode(buf);
        String current = ByteBufCodecs.STRING_UTF8.decode(buf);
        int currentLevel = ByteBufCodecs.VAR_INT.decode(buf);
        int result = ByteBufCodecs.VAR_INT.decode(buf);
        int slot = ByteBufCodecs.VAR_INT.decode(buf);
        // 가방 칸 수보다 많을 수 없다 — 이상한 값으로 큰 목록을 만들지 않게
        int size = Math.min(ByteBufCodecs.VAR_INT.decode(buf), 64);
        java.util.List<Integer> tools = new java.util.ArrayList<>(size);
        for (int n = 0; n < size; n++) {
            tools.add(ByteBufCodecs.VAR_INT.decode(buf));
        }
        return new EnchantWindowPayload(session, open, levels, cost, raw, processed, nextStone, category, current,
                currentLevel, result, slot, tools, ByteBufCodecs.BOOL.decode(buf));
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
