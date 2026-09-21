package kr.servermod.shop;

import kr.servermod.ServerMod;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * 상점에 뭐가 걸리고 뭐라고 불리는지.
 *
 * 레거시에서는 품목 목록과 한글 이름이 GUI 클래스에 흩어져 있었고 가격만 config.yml 에
 * 있었는데, 여기 한 곳에 모았다. 가격 기본값도 여기 두고 {@link ShopConfig} 가 JSON 으로
 * 덮어쓴다.
 *
 * <p>작물은 Farmer's Delight 것을 쓴다. 레거시는 양배추를 횃불꽃으로, 옥수수를
 * 피처플랜트로 흉내 내는 리소스팩 재스킨이었는데, FD 에 양배추가 진짜 작물로 있어서
 * 그 장치가 통째로 필요 없어졌다. 옥수수는 FD 에도 없어 따로 만들 예정이다.
 */
public final class ShopCatalog {

    private ShopCatalog() {
    }

    // =========================
    // Farmer's Delight 품목
    // =========================

    /**
     * FD 아이템을 등록 ID 로 가져온다.
     *
     * <p>{@code Items.X} 같은 상수가 없으므로 레지스트리를 거친다. FD 를 {@code depends}
     * 로 걸어뒀으므로 우리 초기화보다 FD 등록이 먼저 끝난다 — 없으면 설정이 잘못된 것이라
     * 조용히 넘기지 않고 바로 터뜨린다.
     */
    private static Item fd(String path) {

        Identifier id = Identifier.fromNamespaceAndPath("farmersdelight", path);

        return BuiltInRegistries.ITEM.getOptional(id).orElseThrow(() ->
                new IllegalStateException("Farmer's Delight 아이템이 없습니다: " + id));
    }

    public static final Item CABBAGE = fd("cabbage");
    public static final Item CABBAGE_SEEDS = fd("cabbage_seeds");
    public static final Item TOMATO = fd("tomato");
    public static final Item TOMATO_SEEDS = fd("tomato_seeds");

    /**
     * 양파는 씨앗과 수확물이 같은 아이템이다. FD 에 양파 씨앗이 따로 없어서
     * 가를 방법이 없으므로 <b>판매만</b> 하고 사지는 못하게 뒀다. 심을 양파는
     * 야생 양파 덤불에서 구한다.
     */
    public static final Item ONION = fd("onion");

    /** 쌀은 심는 용도. 파는 것은 수확할 때 따로 나오는 이삭이다. */
    public static final Item RICE = fd("rice");
    public static final Item RICE_PANICLE = fd("rice_panicle");

    public static final Item WILD_CABBAGES = fd("wild_cabbages");
    public static final Item WILD_TOMATOES = fd("wild_tomatoes");
    public static final Item WILD_ONIONS = fd("wild_onions");
    public static final Item WILD_RICE = fd("wild_rice");
    public static final Item WILD_CARROTS = fd("wild_carrots");
    public static final Item WILD_POTATOES = fd("wild_potatoes");
    public static final Item WILD_BEETROOTS = fd("wild_beetroots");

    // =========================
    // 판매 카테고리 (레거시 sell.ores / sell.crops / sell.fish)
    // =========================

    public static final List<Item> ORES = List.of(
            Items.IRON_INGOT,
            Items.GOLD_INGOT,
            Items.EMERALD,
            Items.DIAMOND
    );

    /**
     * 심어서 거두는 작물. 한 줄에 아홉 종까지 들어간다.
     *
     * <p>호박·수박·사탕수수·대나무·다시마는 일부러 뺐다. 전부 레드스톤 농장으로
     * 무한 자동 생산이 되는 것들이라, 고정가로 사주면 가만히 서 있는 것만으로
     * 코인이 찍힌다. 여기 있는 것은 전부 손으로 심고 거둬야 하는 작물이다.
     */
    public static final List<Item> CROPS = List.of(
            Items.WHEAT,
            Items.CARROT,
            Items.POTATO,
            CABBAGE,
            TOMATO,
            ONION,
            RICE_PANICLE
    );

    /**
     * 월드에 자생하는 FD 덤불. 심어서 늘릴 수 없어 돌아다녀야만 모인다.
     *
     * <p>농사와 성격이 정반대라 카테고리를 따로 뒀다. 자동 생산이 원천적으로 불가능한
     * 대신 유한하므로, 값은 탐험 수당 정도로 평평하게 잡았다.
     */
    public static final List<Item> WILD = List.of(
            WILD_CABBAGES,
            WILD_TOMATOES,
            WILD_ONIONS,
            WILD_RICE,
            WILD_CARROTS,
            WILD_POTATOES,
            WILD_BEETROOTS
    );

    public static final List<Item> FISH = List.of(
            Items.COD,
            Items.SALMON,
            Items.TROPICAL_FISH,
            Items.PUFFERFISH
    );

    // =========================
    // 구매 카테고리 (레거시 buy.seeds)
    // =========================

    /**
     * <b>여기 있는 것은 {@link #CROPS} 에 있으면 안 된다.</b>
     *
     * <p>사고파는 값이 같은 아이템에 동시에 매겨지면, 싼 쪽으로 사서 비싼 쪽으로 파는
     * 것만으로 코인이 불어난다. 심는 것과 파는 것을 아예 다른 아이템으로 갈라두면
     * 그 구멍이 원천적으로 막히고, 가격도 서로 눈치 볼 것 없이 매길 수 있다.
     *
     * <p>양배추·토마토는 FD 가 씨앗을 따로 주고, 쌀은 수확할 때 이삭이 따로 나온다.
     * 양파만 가를 수가 없어서 구매 목록에서 뺐다.
     */
    public static final List<Item> SEEDS = List.of(
            CABBAGE_SEEDS,
            TOMATO_SEEDS,
            RICE
    );

    /**
     * 팔 수 있는 모든 품목.
     *
     * <p>카테고리를 늘릴 때 여기에도 넣어야 한다. 겹침 검사와 설정 읽기가 이 목록을
     * 본다 — 예전에는 둘이 따로 카테고리를 나열해서, 야생 작물을 추가했을 때 설정 쪽만
     * 조용히 빠졌다.
     */
    public static final List<Item> SELLABLE =
            Stream.of(ORES, CROPS, WILD, FISH).flatMap(List::stream).toList();

    /**
     * 사는 것과 파는 것이 겹치지 않는지 확인한다. 겹치면 서버를 띄우지 않는다.
     *
     * <p>겹친 채로 굴러가면 싼 쪽으로 사서 비싼 쪽에 파는 무한 코인이 열린다. 조용히
     * 굴러가다 경제가 망가진 뒤에 발견되는 것보다 지금 멈추는 편이 낫다.
     */
    static {
        for (Item item : SEEDS) {
            if (SELLABLE.contains(item)) {

                throw new IllegalStateException(
                        "상점에서 사고팔 수 있는 품목이 겹칩니다: "
                                + BuiltInRegistries.ITEM.getKey(item));
            }
        }
    }

    // =========================
    // 제값 구간을 함께 쓰는 묶음
    // =========================

    /**
     * 한 번의 활동으로 같이 나오는 품목들. 장부에서 <b>합쳐서</b> 센다.
     *
     * <p>낚싯대를 한 번 던지면 대구·연어·복어·열대어가 안 골라도 같이 나온다. 품목마다
     * 구간을 따로 주면 낚싯대 하나가 구간 네 개를 먹어서, 가만히 서서 클릭만 하는 데
     * 한 시간에 5만이 나왔다. 밭은 다섯 종을 기르려면 밭을 다섯 개 만들어야 하는 것과
     * 대비된다 — 그쪽은 노력이 다섯 배라 구간이 다섯 개인 게 맞다.
     *
     * <p>야생 덤불도 같은 이유로 묶었다. 일곱 종을 따로 세면 제값 합계가 67,200 이 되는데,
     * 그건 돌아다니기만 하는 활동에 줄 값이 아니다.
     *
     * <p>광물은 <b>일부러 안 묶었다.</b> 철·금·다이아·에메랄드도 한 번의 채굴로 같이
     * 나오지만, 시간당 108개쯤이라 낚시(255개)의 절반도 안 된다. 계산해보면 시급이
     * 농사와 이미 같은 줄이라 손댈 이유가 없었다.
     */
    private static final Map<Item, String> QUOTA_GROUPS = buildQuotaGroups();

    /** 묶음 이름을 화면에 뭐라고 보여줄지. "(어류 합산)" 처럼 붙는다. */
    private static final Map<String, String> GROUP_NAMES = Map.of(
            "fish", "어류",
            "wild", "야생 작물"
    );

    private static Map<Item, String> buildQuotaGroups() {

        Map<Item, String> groups = new LinkedHashMap<>();

        for (Item item : FISH) {
            groups.put(item, "fish");
        }
        for (Item item : WILD) {
            groups.put(item, "wild");
        }

        return groups;
    }

    /** 장부에 셀 때 쓰는 키. 묶음에 속하면 묶음 이름, 아니면 아이템 등록 ID. */
    public static String quotaKey(Item item) {

        String group = QUOTA_GROUPS.get(item);

        return group != null ? group : BuiltInRegistries.ITEM.getKey(item).toString();
    }

    /** 이 품목이 속한 묶음의 한글 이름. 묶이지 않았으면 null. */
    public static String groupName(Item item) {

        String group = QUOTA_GROUPS.get(item);

        return group == null ? null : GROUP_NAMES.get(group);
    }

    /**
     * 묶인 품목끼리 구간 값을 같게 맞춘다.
     *
     * <p>설정 파일은 품목마다 한 줄이라, 운영자가 대구만 고치고 연어는 그냥 둘 수 있다.
     * 그런데 둘은 같은 칸을 세므로 값이 다르면 어느 쪽이 맞는지 알 수 없게 된다.
     * 먼저 나온 값으로 맞추고 로그를 남긴다.
     */
    public static void normalizeQuotas(Map<Item, Integer> quotas) {

        Map<String, Integer> byGroup = new LinkedHashMap<>();

        for (Map.Entry<Item, String> entry : QUOTA_GROUPS.entrySet()) {

            Integer value = quotas.get(entry.getKey());

            if (value == null) {
                continue;
            }

            Integer first = byGroup.putIfAbsent(entry.getValue(), value);

            if (first != null && !first.equals(value)) {
                ServerMod.LOGGER.warn(
                        "{} 묶음은 제값 구간을 함께 쓰는데 값이 다릅니다 ({} / {}). {} 으로 맞춥니다.",
                        entry.getValue(), first, value, first);
            }
        }

        for (Map.Entry<Item, String> entry : QUOTA_GROUPS.entrySet()) {

            Integer value = byGroup.get(entry.getValue());

            if (value != null) {
                quotas.put(entry.getKey(), value);
            }
        }
    }

    // =========================
    // 한글 이름
    // =========================

    private static final Map<Item, String> NAMES = Map.ofEntries(
            Map.entry(Items.IRON_INGOT, "철 주괴"),
            Map.entry(Items.GOLD_INGOT, "금 주괴"),
            Map.entry(Items.EMERALD, "에메랄드"),
            Map.entry(Items.DIAMOND, "다이아몬드"),

            Map.entry(Items.WHEAT, "밀"),
            Map.entry(Items.CARROT, "당근"),
            Map.entry(Items.POTATO, "감자"),
            Map.entry(CABBAGE, "양배추"),
            Map.entry(TOMATO, "토마토"),
            Map.entry(ONION, "양파"),
            Map.entry(RICE, "쌀"),
            // FD 한글 번역이 rice=쌀, rice_panicle=벼 다. 인벤토리와 이름이
            // 어긋나면 같은 물건인 줄 모른다.
            Map.entry(RICE_PANICLE, "벼"),

            Map.entry(CABBAGE_SEEDS, "양배추 씨앗"),
            Map.entry(TOMATO_SEEDS, "토마토 씨앗"),

            Map.entry(WILD_CABBAGES, "야생 양배추"),
            Map.entry(WILD_TOMATOES, "야생 토마토"),
            Map.entry(WILD_ONIONS, "야생 양파"),
            Map.entry(WILD_RICE, "야생 쌀"),
            Map.entry(WILD_CARROTS, "야생 당근"),
            Map.entry(WILD_POTATOES, "야생 감자"),
            Map.entry(WILD_BEETROOTS, "야생 비트"),

            Map.entry(Items.COD, "대구"),
            Map.entry(Items.SALMON, "연어"),
            Map.entry(Items.TROPICAL_FISH, "열대어"),
            Map.entry(Items.PUFFERFISH, "복어")
    );

    /** 쌀은 그대로 심는 작물이라 구매 화면에서만 심는 용도임을 밝혀준다. */
    private static final Map<Item, String> BUY_NAMES = Map.of(
            RICE, "쌀 (심는 용)"
    );

    public static String name(Item item) {
        String name = NAMES.get(item);
        // 이름을 안 정해둔 품목은 등록 ID 로 대신한다 (상점에 걸린 건 전부 위에 있으므로 예외 상황용)
        return name != null ? name : BuiltInRegistries.ITEM.getKey(item).getPath();
    }

    public static String buyName(Item item) {
        String name = BUY_NAMES.get(item);
        return name != null ? name : name(item);
    }

    // =========================
    // 기본 가격
    // =========================

    /**
     * 판매가.
     *
     * <p>여기 적힌 값은 <b>제값</b>이다. 실제 지급액은 {@link SellLedger} 가 오늘 판 양을
     * 보고 깎는다 — 제값 구간을 넘기면 70%, 40%, 20% 로 떨어진다.
     *
     * <p>2026-09-21 에 시즌제 경제(하루 수입 10만)에 맞춰 다시 잡았다. 농작물은 레거시
     * 비율을 그대로 열 배 한 것이고(밀 6 : 양배추 15 → 60 : 150), 광물·어류·야생은 거기서
     * 더 올렸다. 레거시 비율대로면 다이아 한 개가 밀 세 개 값이었는데, 밀은 밭만 넓히면
     * 얼마든지 나오고 다이아는 그렇지 않다. 자동화가 어려운 쪽을 후하게 쳐준 것이다.
     *
     * <p>이렇게 후하게 줘도 되는 이유가 누진 하락이다. 무한 생산은 구간을 금방 넘겨
     * 20% 까지 떨어지므로, 단가를 올려도 이득을 보는 쪽은 여러 가지를 조금씩 하는
     * 사람이다.
     */
    public static Map<Item, Long> defaultSellPrices() {
        Map<Item, Long> prices = new LinkedHashMap<>();

        prices.put(Items.WHEAT, 60L);
        prices.put(Items.CARROT, 60L);
        prices.put(Items.POTATO, 60L);
        prices.put(CABBAGE, 150L);
        prices.put(TOMATO, 120L);
        prices.put(ONION, 100L);
        prices.put(RICE_PANICLE, 120L);

        // 야생 덤불은 탐험해야만 나오고 심어서 불릴 수 없다. 대신 유한하다.
        for (Item wild : WILD) {
            prices.put(wild, 400L);
        }

        prices.put(Items.COD, 250L);
        prices.put(Items.SALMON, 250L);
        prices.put(Items.TROPICAL_FISH, 250L);
        prices.put(Items.PUFFERFISH, 500L);

        prices.put(Items.IRON_INGOT, 150L);
        prices.put(Items.GOLD_INGOT, 200L);
        prices.put(Items.EMERALD, 300L);
        prices.put(Items.DIAMOND, 500L);

        return prices;
    }

    /**
     * 제값 구간 — 오늘 이만큼까지는 제값을 다 받는다.
     *
     * <p>품목마다 <b>구간 하나가 7,000~10,000 코인</b>이 되도록 맞췄다. 그래서 무엇을
     * 하든 한 시간쯤이면 구간을 채우고, 하루 목표 10만을 채우려면 여러 가지를 해야 한다.
     * 한 우물만 파면 구간을 넘겨 20% 를 받게 되므로 자연히 갈아타게 된다.
     *
     * <p>비싼 품목일수록 구간이 좁다 — 다이아 20개와 밀 120개가 같은 무게라는 뜻이다.
     * 값이 비싼 이유가 구하기 어려워서이므로, 개수를 같게 두면 광물만 파는 게 답이 된다.
     *
     * <p>어류와 야생 작물은 {@link #QUOTA_GROUPS} 로 묶여 있어서, 여기 적은 값이
     * <b>묶음 전체의 구간</b>이다. 네 줄에 40 이 적혀 있어도 세는 칸은 하나다.
     *
     * <p>여기 없는 품목은 누진이 걸리지 않고 언제나 제값이다. 새 품목을 판매 목록에
     * 넣을 때 여기에도 넣어야 한다.
     */
    public static Map<Item, Integer> defaultQuotas() {
        Map<Item, Integer> quotas = new LinkedHashMap<>();

        quotas.put(Items.WHEAT, 120);
        quotas.put(Items.CARROT, 120);
        quotas.put(Items.POTATO, 120);
        quotas.put(CABBAGE, 60);
        quotas.put(TOMATO, 70);
        quotas.put(ONION, 80);
        quotas.put(RICE_PANICLE, 70);

        // 아래 둘은 묶음이라 값이 일곱 줄·네 줄이어도 세는 칸은 하나다.
        // 40 은 "대구 40마리"가 아니라 "어종을 다 합쳐 40마리"라는 뜻이다.
        for (Item wild : WILD) {
            quotas.put(wild, 32);
        }

        for (Item fish : FISH) {
            quotas.put(fish, 40);
        }

        quotas.put(Items.IRON_INGOT, 48);
        quotas.put(Items.GOLD_INGOT, 40);
        quotas.put(Items.EMERALD, 28);
        quotas.put(Items.DIAMOND, 20);

        return quotas;
    }

    /**
     * 구매가.
     *
     * <p>여기 있는 아이템은 판매 목록에 없으므로, 값을 판매가와 견줄 필요가 없다.
     * 씨앗 값은 농사를 시작하는 비용일 뿐이고 한 번만 든다.
     *
     * <p>쌀은 수확량이 1 개뿐이라 팔 것이 남지 않을 것 같지만, 수확할 때 이삭이 따로
     * 하나 더 나온다. 이삭은 쌀로 바뀔 뿐 되돌릴 수 없어서 값을 자유롭게 매길 수 있다.
     */
    public static Map<Item, Long> defaultBuyPrices() {
        Map<Item, Long> prices = new LinkedHashMap<>();

        prices.put(CABBAGE_SEEDS, 90L);
        prices.put(TOMATO_SEEDS, 80L);
        prices.put(RICE, 120L);

        return prices;
    }
}
