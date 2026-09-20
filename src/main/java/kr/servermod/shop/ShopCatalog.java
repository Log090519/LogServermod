package kr.servermod.shop;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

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

    /** 양파와 쌀은 씨앗과 수확물이 같은 아이템이다. 가격을 잡을 때 주의할 것. */
    public static final Item ONION = fd("onion");
    public static final Item RICE = fd("rice");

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
            RICE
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

    public static final List<Item> SEEDS = List.of(
            CABBAGE_SEEDS,
            TOMATO_SEEDS,
            ONION,
            RICE
    );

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

    /** 양파·쌀은 그대로 심는 작물이라 구매 화면에서만 심는 용도임을 밝혀준다. */
    private static final Map<Item, String> BUY_NAMES = Map.of(
            ONION, "양파 (심는 용)",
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
     * <p>밀·당근·감자와 광물·어류는 레거시 값 그대로다. 양배추 15 도 레거시가 잡아둔 값이다.
     * 나머지 FD 작물은 그 아래에 끼워 넣었다.
     */
    public static Map<Item, Long> defaultSellPrices() {
        Map<Item, Long> prices = new LinkedHashMap<>();

        prices.put(Items.WHEAT, 6L);
        prices.put(Items.CARROT, 6L);
        prices.put(Items.POTATO, 6L);
        prices.put(CABBAGE, 15L);
        prices.put(TOMATO, 12L);
        prices.put(ONION, 10L);
        prices.put(RICE, 8L);

        // 야생 덤불은 탐험해야만 나오고 심어서 불릴 수 없다. 대신 유한하다.
        for (Item wild : WILD) {
            prices.put(wild, 20L);
        }

        prices.put(Items.COD, 10L);
        prices.put(Items.SALMON, 10L);
        prices.put(Items.TROPICAL_FISH, 10L);
        prices.put(Items.PUFFERFISH, 20L);

        prices.put(Items.IRON_INGOT, 6L);
        prices.put(Items.GOLD_INGOT, 8L);
        prices.put(Items.EMERALD, 12L);
        prices.put(Items.DIAMOND, 16L);

        return prices;
    }

    /**
     * 구매가.
     *
     * <p><b>양파와 쌀은 판매가보다 반드시 비싸야 한다.</b> 씨앗과 수확물이 같은 아이템이라
     * 구매가가 더 싸면 사서 바로 되파는 것만으로 코인이 불어난다. 레거시 옥수수 가격
     * (구매 3 / 판매 6) 이 정확히 그 구멍이었다. 이익은 심어서 불리는 데서만 나와야 한다.
     */
    public static Map<Item, Long> defaultBuyPrices() {
        Map<Item, Long> prices = new LinkedHashMap<>();

        prices.put(CABBAGE_SEEDS, 9L);
        prices.put(TOMATO_SEEDS, 8L);
        prices.put(ONION, 14L);
        prices.put(RICE, 12L);

        return prices;
    }
}
