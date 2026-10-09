package kr.servermod.shop;

import io.netty.buffer.ByteBuf;
import kr.servermod.ServerMod;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;

/**
 * 서버 → 클라이언트: 전용 판매 창에 그릴 것 전부(10-09 사용자: "전용 GUI — 판매 창부터, 판매 단추는 수량 고르기").
 *
 * <p>{@code open} 이면 창을 새로 열고, 아니면 열려 있는 창의 내용만 바꾼다(판 뒤). 값은 전부 서버가 계산해서 보낸다 —
 * 시세·받을 잎은 잔돈 장부({@link SellLedger})까지 따져야 맞아서, 클라이언트가 셈하면 보여 준 값과 받는 값이 어긋날 수 있다.
 * 창은 상점 주민에게서 열었을 때만 뜬다({@code session} — 클라이언트가 팔 때 그대로 돌려보낸다).
 */
public record SellScreenPayload(int session, boolean open, long coins, List<Entry> entries) implements CustomPacketPayload {

    /** 수량 단추. 마지막 칸은 "전부"(가진 만큼). 클라이언트 단추 순서와 {@link SellActionPayload#amount} 가 이 값을 쓴다. */
    public static final int[] AMOUNTS = {1, 16, 64, SellActionPayload.ALL};

    /** 판매 카테고리 — 창 왼쪽 책갈피 순서. */
    public static final List<String> CATEGORIES = List.of("광물", "농작물", "야생 작물", "어류", "요리", "음료·간식");

    /**
     * 품목 한 줄. 이름은 안 보낸다 — 서버는 영어 번역만 있어서, 클라이언트가 자기 언어로 찾는다.
     *
     * @param percent       지금 시세(제값의 %)
     * @param unit          지금 한 개 값(1 잎 미만이면 0)
     * @param held          가방에 있는 개수
     * @param ingredients   요리 재료(요리가 아니면 빈 글자)
     * @param group         함께 세는 묶음 이름(어류·야생 작물, 아니면 빈 글자)
     * @param quotes        수량 단추마다 받을 잎({@link #AMOUNTS} 순서, "전부"는 가진 만큼)
     * @param percentsAfter 수량 단추마다 판 뒤의 시세
     */
    public record Entry(Identifier item, int category, long base, int quota, int sold, int percent,
                        long unit, int held, String ingredients, String group, long[] quotes, int[] percentsAfter) {
    }

    public static final Type<SellScreenPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "sell_screen"));

    public static final StreamCodec<ByteBuf, SellScreenPayload> CODEC = StreamCodec.of(
            (buf, payload) -> payload.write(buf), SellScreenPayload::read);

    private void write(ByteBuf buf) {

        ByteBufCodecs.VAR_INT.encode(buf, session);
        ByteBufCodecs.BOOL.encode(buf, open);
        ByteBufCodecs.VAR_LONG.encode(buf, coins);
        ByteBufCodecs.VAR_INT.encode(buf, entries.size());

        for (Entry entry : entries) {

            Identifier.STREAM_CODEC.encode(buf, entry.item());
            ByteBufCodecs.VAR_INT.encode(buf, entry.category());
            ByteBufCodecs.VAR_LONG.encode(buf, entry.base());
            ByteBufCodecs.VAR_INT.encode(buf, entry.quota());
            ByteBufCodecs.VAR_INT.encode(buf, entry.sold());
            ByteBufCodecs.VAR_INT.encode(buf, entry.percent());
            ByteBufCodecs.VAR_LONG.encode(buf, entry.unit());
            ByteBufCodecs.VAR_INT.encode(buf, entry.held());
            ByteBufCodecs.STRING_UTF8.encode(buf, entry.ingredients());
            ByteBufCodecs.STRING_UTF8.encode(buf, entry.group());

            for (int i = 0; i < AMOUNTS.length; i++) {
                ByteBufCodecs.VAR_LONG.encode(buf, entry.quotes()[i]);
                ByteBufCodecs.VAR_INT.encode(buf, entry.percentsAfter()[i]);
            }
        }
    }

    private static SellScreenPayload read(ByteBuf buf) {

        int session = ByteBufCodecs.VAR_INT.decode(buf);
        boolean open = ByteBufCodecs.BOOL.decode(buf);
        long coins = ByteBufCodecs.VAR_LONG.decode(buf);
        int size = ByteBufCodecs.VAR_INT.decode(buf);

        List<Entry> entries = new ArrayList<>(size);

        for (int n = 0; n < size; n++) {

            Identifier item = Identifier.STREAM_CODEC.decode(buf);
            int category = ByteBufCodecs.VAR_INT.decode(buf);
            long base = ByteBufCodecs.VAR_LONG.decode(buf);
            int quota = ByteBufCodecs.VAR_INT.decode(buf);
            int sold = ByteBufCodecs.VAR_INT.decode(buf);
            int percent = ByteBufCodecs.VAR_INT.decode(buf);
            long unit = ByteBufCodecs.VAR_LONG.decode(buf);
            int held = ByteBufCodecs.VAR_INT.decode(buf);
            String ingredients = ByteBufCodecs.STRING_UTF8.decode(buf);
            String group = ByteBufCodecs.STRING_UTF8.decode(buf);

            long[] quotes = new long[AMOUNTS.length];
            int[] percentsAfter = new int[AMOUNTS.length];

            for (int i = 0; i < AMOUNTS.length; i++) {
                quotes[i] = ByteBufCodecs.VAR_LONG.decode(buf);
                percentsAfter[i] = ByteBufCodecs.VAR_INT.decode(buf);
            }

            entries.add(new Entry(item, category, base, quota, sold, percent, unit, held, ingredients, group,
                    quotes, percentsAfter));
        }

        return new SellScreenPayload(session, open, coins, entries);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
