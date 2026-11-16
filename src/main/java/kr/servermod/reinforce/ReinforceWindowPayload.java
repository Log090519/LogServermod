package kr.servermod.reinforce;

import io.netty.buffer.ByteBuf;
import kr.servermod.ServerMod;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;

/**
 * 서버 → 클라이언트: 추가 강화 창에 그릴 것(10-10 사용자: 상자 창 대신 직접 그린 창).
 *
 * <p>{@code open} 이면 창을 새로 열고, 아니면 열려 있는 창의 내용만 바꾼다(누른 뒤마다). 도구는 클라이언트가 자기 주 손을
 * 그린다. 인챈트 이름은 id 만 보내고 클라이언트가 자기 언어로 찾는다.
 *
 * @param hammers 가방의 강화 망치 · {@code levels} 경험치 레벨
 * @param result  방금 누른 강화의 결과 — {@link ReinforceManager.Outcome} 순서 + 1(0 이면 결과 없음: 열 때·그 밖)
 * @param entries 주 손 도구의 허용 인챈트(붙은 순서)
 * @param allowed 강화할 수 있는 인챈트 전부와 최대 — 올릴 게 없을 때 보여 준다
 * @param slot    고른 도구가 있는 가방 칸(11-16 — 주 손 대신 가방에서 고른다) · {@code tools} 강화할 인챈트가 붙은 것이 든 칸들
 * @param station 모루 창의 옆 탭으로 열었는지 — 그러면 우리 창에도 탭을 그려 바닐라 창으로 돌아갈 수 있다
 */
public record ReinforceWindowPayload(int session, boolean open, int hammers, int levels, int result,
                                     List<Entry> entries, List<Allowed> allowed, int slot, List<Integer> tools,
                                     boolean station) implements CustomPacketPayload {

    /** 결과 없음. */
    public static final int NO_RESULT = 0;

    /**
     * 인챈트 하나.
     *
     * @param state       {@link ReinforceManager.State} 순서(바닐라 최대 전 0 · 올릴 수 있음 1 · 최대 2)
     * @param stepHammers 올릴 수 있을 때 한 단계에 드는 망치(아니면 0) · {@code stepLevels} 레벨 · {@code chance} 성공률(%)
     */
    public record Entry(Identifier enchantment, int level, int vanillaMax, int max, int state, int stepHammers,
                        int stepLevels, int chance) {
    }

    public record Allowed(Identifier enchantment, int max) {
    }

    public static final Type<ReinforceWindowPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "reinforce_window"));

    public static final StreamCodec<ByteBuf, ReinforceWindowPayload> CODEC = StreamCodec.of(
            (buf, payload) -> payload.write(buf), ReinforceWindowPayload::read);

    private void write(ByteBuf buf) {

        ByteBufCodecs.VAR_INT.encode(buf, session);
        ByteBufCodecs.BOOL.encode(buf, open);
        ByteBufCodecs.VAR_INT.encode(buf, hammers);
        ByteBufCodecs.VAR_INT.encode(buf, levels);
        ByteBufCodecs.VAR_INT.encode(buf, result);

        ByteBufCodecs.VAR_INT.encode(buf, entries.size());
        for (Entry entry : entries) {
            Identifier.STREAM_CODEC.encode(buf, entry.enchantment());
            ByteBufCodecs.VAR_INT.encode(buf, entry.level());
            ByteBufCodecs.VAR_INT.encode(buf, entry.vanillaMax());
            ByteBufCodecs.VAR_INT.encode(buf, entry.max());
            ByteBufCodecs.VAR_INT.encode(buf, entry.state());
            ByteBufCodecs.VAR_INT.encode(buf, entry.stepHammers());
            ByteBufCodecs.VAR_INT.encode(buf, entry.stepLevels());
            ByteBufCodecs.VAR_INT.encode(buf, entry.chance());
        }

        ByteBufCodecs.VAR_INT.encode(buf, allowed.size());
        for (Allowed each : allowed) {
            Identifier.STREAM_CODEC.encode(buf, each.enchantment());
            ByteBufCodecs.VAR_INT.encode(buf, each.max());
        }

        ByteBufCodecs.VAR_INT.encode(buf, slot);
        ByteBufCodecs.VAR_INT.encode(buf, tools.size());
        for (int each : tools) {
            ByteBufCodecs.VAR_INT.encode(buf, each);
        }
        ByteBufCodecs.BOOL.encode(buf, station);
    }

    private static ReinforceWindowPayload read(ByteBuf buf) {

        int session = ByteBufCodecs.VAR_INT.decode(buf);
        boolean open = ByteBufCodecs.BOOL.decode(buf);
        int hammers = ByteBufCodecs.VAR_INT.decode(buf);
        int levels = ByteBufCodecs.VAR_INT.decode(buf);
        int result = ByteBufCodecs.VAR_INT.decode(buf);

        int size = ByteBufCodecs.VAR_INT.decode(buf);
        List<Entry> entries = new ArrayList<>(size);
        for (int n = 0; n < size; n++) {
            entries.add(new Entry(Identifier.STREAM_CODEC.decode(buf), ByteBufCodecs.VAR_INT.decode(buf),
                    ByteBufCodecs.VAR_INT.decode(buf), ByteBufCodecs.VAR_INT.decode(buf),
                    ByteBufCodecs.VAR_INT.decode(buf), ByteBufCodecs.VAR_INT.decode(buf),
                    ByteBufCodecs.VAR_INT.decode(buf), ByteBufCodecs.VAR_INT.decode(buf)));
        }

        int allowedSize = ByteBufCodecs.VAR_INT.decode(buf);
        List<Allowed> allowed = new ArrayList<>(allowedSize);
        for (int n = 0; n < allowedSize; n++) {
            allowed.add(new Allowed(Identifier.STREAM_CODEC.decode(buf), ByteBufCodecs.VAR_INT.decode(buf)));
        }

        int slot = ByteBufCodecs.VAR_INT.decode(buf);
        // 가방 칸 수보다 많을 수 없다
        int toolSize = Math.min(ByteBufCodecs.VAR_INT.decode(buf), 64);
        List<Integer> tools = new ArrayList<>(toolSize);
        for (int n = 0; n < toolSize; n++) {
            tools.add(ByteBufCodecs.VAR_INT.decode(buf));
        }

        return new ReinforceWindowPayload(session, open, hammers, levels, result, entries, allowed, slot, tools,
                ByteBufCodecs.BOOL.decode(buf));
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
