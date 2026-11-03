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
 * 서버 → 클라이언트: 전용 상점 창에 그릴 것 전부 — 판매·구매·가공·이름 꾸미기(10-09 사용자: "새 창 하나로 합치기",
 * "이름 꾸미기도 새 모양으로").
 *
 * <p>{@code open} 이면 창을 새로 열고, 아니면 열려 있는 창의 내용만 바꾼다(누른 뒤마다). 값·가진 수·시세는 서버가
 * 계산해서 보낸다 — 판매 값은 잔돈 장부({@link SellLedger})까지 따져야 맞고, 가격표는 설정 파일로 바뀔 수 있다.
 * 품목 이름·설명·이름 색·칭호 모양은 안 보낸다: 모두 공용 코드에 있고, 서버는 영어 번역뿐이라 클라이언트가 자기 언어로 찾는다.
 *
 * @param shop   상점 주민에게서 열었는지. 아니면({@code /칭호}) 이름 꾸미기만 쓴다
 * @param fishing 낚시꾼에게서 열었는지 — 어류 판매와 낚시 용품 구매만({@link FishingCatalog}, 10-24)
 * @param stones 가방의 강화석(가공)
 * @param color  지금 이름 색 id(없으면 빈 글자)
 * @param title  지금 칭호 id(없으면 빈 글자)
 * @param colors 가진 이름 색 id
 * @param titles 가진 칭호 id
 * @param questDays [삼시세퀘]까지 쌓인 날 — 하루 퀘스트 셋을 다 깬 날(모두 합쳐). 칭호 줄에 n / 30일(10-10 사용자)
 * @param discord  디스코드 닉네임 연동 칸(11-04)
 */
public record ShopWindowPayload(int session, boolean open, boolean shop, boolean fishing, long coins, List<SellEntry> sell,
                                List<BuyEntry> buy, int stones, String color, String title, List<String> colors,
                                List<String> titles, int questDays, Discord discord) implements CustomPacketPayload {

    /**
     * 디스코드 연동 칸 — name = 연동한 디스코드 이름(안 했으면 빈 글자), code = 받아 둔 연동 숫자(없으면 빈 글자),
     * channel = 숫자를 보낼 채널 이름(연동이 꺼져 있으면 빈 글자).
     */
    public record Discord(String name, String code, String channel) {

        public static final Discord OFF = new Discord("", "", "");
    }

    public ShopWindowPayload(int session, boolean open, boolean shop, boolean fishing, long coins, List<SellEntry> sell,
                             List<BuyEntry> buy, int stones, String color, String title, List<String> colors,
                             List<String> titles, int questDays) {
        this(session, open, shop, fishing, coins, sell, buy, stones, color, title, colors, titles, questDays, Discord.OFF);
    }

    /** 판매 수량 단추. 마지막은 "전부"(가진 만큼). */
    public static final int[] SELL_AMOUNTS = {1, 16, 64, ShopActionPayload.ALL};

    /** 구매 수량 단추 — 예전 상자 창과 같다(256 은 64 네 묶음, 큰 건축용). 겹쳐지지 않는 꾸미기는 1개뿐. */
    public static final int[] BUY_AMOUNTS = {1, 16, 32, 64, 256};

    /** 판매 카테고리 — 창 왼쪽 책갈피 순서. */
    public static final List<String> SELL_CATEGORIES = List.of("광물", "농작물", "야생 작물", "요리", "음료·간식");

    /** 구매 카테고리 — 예전 건축자재 여섯 + 씨앗 + 특수 아이템(10-10 사용자: 둘 자리 바꾸기 — 특수 아이템이 맨 아래). */
    public static final List<String> BUY_CATEGORIES = List.of(
            "기본 자재", "목재", "색 블록", "구리", "조명·장식", "특수 블록", "씨앗·음식", "특수 아이템");

    /**
     * 판매 품목 한 줄.
     *
     * @param percent       지금 시세(제값의 %)
     * @param unit          지금 한 개 값(1 잎 미만이면 0)
     * @param held          가방에 있는 개수
     * @param ingredients   요리 재료(요리가 아니면 빈 글자)
     * @param group         함께 세는 묶음 이름(어류·야생 작물, 아니면 빈 글자)
     * @param quotes        수량 단추마다 받을 잎({@link #SELL_AMOUNTS} 순서, "전부"는 가진 만큼)
     * @param percentsAfter 수량 단추마다 판 뒤의 시세
     */
    public record SellEntry(Identifier item, int category, long base, int quota, int sold, int percent,
                            long unit, int held, String ingredients, String group, long[] quotes,
                            int[] percentsAfter) {
    }

    /**
     * 구매 품목 한 줄 — 개당 값과 가방에 있는 개수.
     *
     * @param left 오늘 더 살 수 있는 개수(오늘의 음식), 한도가 없으면 -1
     */
    public record BuyEntry(Identifier item, int category, long price, int held, String variant, int left) {

        public BuyEntry(Identifier item, int category, long price, int held, String variant) {
            this(item, category, price, held, variant, -1);
        }
    }

    public static final Type<ShopWindowPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "shop_window"));

    public static final StreamCodec<ByteBuf, ShopWindowPayload> CODEC = StreamCodec.of(
            (buf, payload) -> payload.write(buf), ShopWindowPayload::read);

    private void write(ByteBuf buf) {

        ByteBufCodecs.VAR_INT.encode(buf, session);
        ByteBufCodecs.BOOL.encode(buf, open);
        ByteBufCodecs.BOOL.encode(buf, shop);
        ByteBufCodecs.BOOL.encode(buf, fishing);
        ByteBufCodecs.VAR_LONG.encode(buf, coins);

        ByteBufCodecs.VAR_INT.encode(buf, sell.size());
        for (SellEntry entry : sell) {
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
            for (int i = 0; i < SELL_AMOUNTS.length; i++) {
                ByteBufCodecs.VAR_LONG.encode(buf, entry.quotes()[i]);
                ByteBufCodecs.VAR_INT.encode(buf, entry.percentsAfter()[i]);
            }
        }

        ByteBufCodecs.VAR_INT.encode(buf, buy.size());
        for (BuyEntry entry : buy) {
            Identifier.STREAM_CODEC.encode(buf, entry.item());
            ByteBufCodecs.VAR_INT.encode(buf, entry.category());
            ByteBufCodecs.VAR_LONG.encode(buf, entry.price());
            ByteBufCodecs.VAR_INT.encode(buf, entry.held());
            ByteBufCodecs.STRING_UTF8.encode(buf, entry.variant());
            ByteBufCodecs.VAR_INT.encode(buf, entry.left() + 1);
        }

        ByteBufCodecs.VAR_INT.encode(buf, stones);
        ByteBufCodecs.STRING_UTF8.encode(buf, color);
        ByteBufCodecs.STRING_UTF8.encode(buf, title);
        writeStrings(buf, colors);
        writeStrings(buf, titles);
        ByteBufCodecs.VAR_INT.encode(buf, questDays);
        ByteBufCodecs.STRING_UTF8.encode(buf, discord.name());
        ByteBufCodecs.STRING_UTF8.encode(buf, discord.code());
        ByteBufCodecs.STRING_UTF8.encode(buf, discord.channel());
    }

    private static ShopWindowPayload read(ByteBuf buf) {

        int session = ByteBufCodecs.VAR_INT.decode(buf);
        boolean open = ByteBufCodecs.BOOL.decode(buf);
        boolean shop = ByteBufCodecs.BOOL.decode(buf);
        boolean fishing = ByteBufCodecs.BOOL.decode(buf);
        long coins = ByteBufCodecs.VAR_LONG.decode(buf);

        int sellSize = ByteBufCodecs.VAR_INT.decode(buf);
        List<SellEntry> sell = new ArrayList<>(sellSize);
        for (int n = 0; n < sellSize; n++) {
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
            long[] quotes = new long[SELL_AMOUNTS.length];
            int[] percentsAfter = new int[SELL_AMOUNTS.length];
            for (int i = 0; i < SELL_AMOUNTS.length; i++) {
                quotes[i] = ByteBufCodecs.VAR_LONG.decode(buf);
                percentsAfter[i] = ByteBufCodecs.VAR_INT.decode(buf);
            }
            sell.add(new SellEntry(item, category, base, quota, sold, percent, unit, held, ingredients, group,
                    quotes, percentsAfter));
        }

        int buySize = ByteBufCodecs.VAR_INT.decode(buf);
        List<BuyEntry> buy = new ArrayList<>(buySize);
        for (int n = 0; n < buySize; n++) {
            buy.add(new BuyEntry(Identifier.STREAM_CODEC.decode(buf), ByteBufCodecs.VAR_INT.decode(buf),
                    ByteBufCodecs.VAR_LONG.decode(buf), ByteBufCodecs.VAR_INT.decode(buf),
                    ByteBufCodecs.STRING_UTF8.decode(buf), ByteBufCodecs.VAR_INT.decode(buf) - 1));
        }

        int stones = ByteBufCodecs.VAR_INT.decode(buf);
        String color = ByteBufCodecs.STRING_UTF8.decode(buf);
        String title = ByteBufCodecs.STRING_UTF8.decode(buf);
        List<String> colors = readStrings(buf);
        List<String> titles = readStrings(buf);
        int questDays = ByteBufCodecs.VAR_INT.decode(buf);
        Discord discord = new Discord(ByteBufCodecs.STRING_UTF8.decode(buf), ByteBufCodecs.STRING_UTF8.decode(buf),
                ByteBufCodecs.STRING_UTF8.decode(buf));

        return new ShopWindowPayload(session, open, shop, fishing, coins, sell, buy, stones, color, title, colors, titles,
                questDays, discord);
    }

    private static void writeStrings(ByteBuf buf, List<String> list) {
        ByteBufCodecs.VAR_INT.encode(buf, list.size());
        for (String each : list) {
            ByteBufCodecs.STRING_UTF8.encode(buf, each);
        }
    }

    private static List<String> readStrings(ByteBuf buf) {
        int size = ByteBufCodecs.VAR_INT.decode(buf);
        List<String> list = new ArrayList<>(size);
        for (int n = 0; n < size; n++) {
            list.add(ByteBufCodecs.STRING_UTF8.decode(buf));
        }
        return list;
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
