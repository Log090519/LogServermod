package kr.servermod.shop;

import net.minecraft.core.registries.BuiltInRegistries;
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
 */
public final class ShopCatalog {

    private ShopCatalog() {
    }

    // =========================
    // 판매 카테고리 (레거시 sell.ores / sell.crops / sell.fish)
    // =========================

    public static final List<Item> ORES = List.of(
            Items.IRON_INGOT,
            Items.GOLD_INGOT,
            Items.EMERALD,
            Items.DIAMOND
    );

    public static final List<Item> CROPS = List.of(
            Items.WHEAT,
            Items.CARROT,
            Items.POTATO,
            Items.TORCHFLOWER,
            Items.PITCHER_POD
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
            Items.TORCHFLOWER_SEEDS,
            Items.PITCHER_POD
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
            Map.entry(Items.TORCHFLOWER, "양배추"),
            Map.entry(Items.PITCHER_POD, "옥수수"),

            Map.entry(Items.COD, "대구"),
            Map.entry(Items.SALMON, "연어"),
            Map.entry(Items.TROPICAL_FISH, "열대어"),
            Map.entry(Items.PUFFERFISH, "복어"),

            Map.entry(Items.TORCHFLOWER_SEEDS, "양배추 씨앗")
    );

    /** 구매 화면에서는 PITCHER_POD 를 "옥수수 씨앗"으로 부른다 (판매 화면에서는 "옥수수"). */
    private static final Map<Item, String> BUY_NAMES = Map.of(
            Items.PITCHER_POD, "옥수수 씨앗"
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
    // 기본 가격 (레거시 config.yml 값 그대로)
    // =========================

    public static Map<Item, Long> defaultSellPrices() {
        Map<Item, Long> prices = new LinkedHashMap<>();

        prices.put(Items.WHEAT, 6L);
        prices.put(Items.CARROT, 6L);
        prices.put(Items.POTATO, 6L);
        prices.put(Items.TORCHFLOWER, 15L);
        prices.put(Items.PITCHER_POD, 6L);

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

    public static Map<Item, Long> defaultBuyPrices() {
        Map<Item, Long> prices = new LinkedHashMap<>();

        prices.put(Items.TORCHFLOWER_SEEDS, 9L);
        prices.put(Items.PITCHER_POD, 3L);

        return prices;
    }
}
