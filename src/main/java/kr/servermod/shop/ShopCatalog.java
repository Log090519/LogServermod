package kr.servermod.shop;

import kr.servermod.ServerMod;
import kr.servermod.enchant.ModItems;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.ColorCollection;
import net.minecraft.world.level.block.WeatheringCopperCollection;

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
     * <p>{@code Items.X} 같은 상수가 없으므로 레지스트리를 거친다. 그래서 <b>이 클래스는 서버
     * 시작 뒤에만 건드려야 한다</b> — {@code depends} 에 FD 를 적어도 Fabric 은 초기화 순서를
     * 보장하지 않아서, 모드 초기화 중에 건드리면 FD 등록 전일 수 있다
     * ({@link ShopManager#loadConfig} 참고). 서버 시작 뒤에도 없으면 설정이 잘못된 것이라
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
     *
     * <p>FD 는 원래 뼛가루로 옆에 퍼뜨릴 수 있어서 "유한"이 거짓이었다 — 10-15 경제 점검에서 찾아
     * {@code WildCropNoBonemealMixin} 으로 막았다. 이 값을 유지하려면 그 장치가 있어야 한다.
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
    // 요리 — FD 요리솥 (0.20.0)
    // =========================

    /**
     * 파는 요리 하나. 값은 <b>가장 싼 재료로 만들 때의 재료값 × 1.8</b>(잔치 요리만 ×2.2) —
     * 사용자가 승인한 초안(2026-09-27). 재료값은 상점 판매가를 쓰고, 상점에 없는 재료는
     * 추정했다(날고기 12 · 달걀 5 · 우유병 3 · 설탕 3 · 버섯 5 · 비트 8 · 빵 24 · 토마토 소스 30).
     * 10-08 에 판매가를 전부 두 배로 올리면서 요리도 두 배 — 재료만 올리면 요리해서 남는 게 거의 없어진다
     * (양배추말이는 양배추를 그냥 파는 쪽이 나아졌다). 10-22 에 판매가를 또 두 배로 올리며 요리도 같이 — 지금 값은 위 식 × 4 다.
     *
     * <p>가장 싼 재료가 기준인 이유: 양배추 롤은 고기를 넣든 버섯을 넣든 같은 요리다. 비싼 재료로
     * 값을 매기면 싼 재료로 만들어 차익을 남기는 길이 생긴다.
     *
     * <p>팔지 않는 요리솥 레시피 여섯: 밥·토마토 소스(다른 요리의 재료), 비트 수프·버섯 스튜·
     * 토끼 스튜(바닐라 음식이라 요리솥 없이도 만든다), 개 사료.
     *
     * @param ingredients 판매 창에 보여줄 재료 안내. 레시피북에도 나오지만 팔러 온 사람이 바로 보게
     */
    private record Dish(Item item, long price, String ingredients) {
    }

    /** 스튜·수프·파스타·밥 — 비싼 순. 열여섯이라 판매 창에서 두 줄(9 + 7)이다. */
    private static final List<Dish> MEAL_DISHES = List.of(
            new Dish(fd("stuffed_pumpkin_block"), 600, "쌀 · 양파 2 · 버섯 · 감자 · 달콤한 열매 · 호박"),
            new Dish(fd("fish_stew"), 400, "생선 · 토마토 소스 · 양파"),
            new Dish(fd("onion_soup"), 360, "양파 2 · 빵 · 우유병"),
            new Dish(fd("ratatouille"), 340, "토마토 · 양파 · 비트 · 양파나 토마토"),
            new Dish(fd("squid_ink_pasta"), 340, "생선 · 파스타 · 토마토 · 먹물"),
            new Dish(fd("pasta_with_meatballs"), 320, "다진 소고기 · 파스타 · 토마토 소스"),
            new Dish(fd("pasta_with_mutton_chop"), 320, "양고기 · 파스타 · 토마토 소스"),
            new Dish(fd("baked_cod_stew"), 300, "대구 · 감자 · 달걀 · 토마토"),
            new Dish(fd("mushroom_rice"), 300, "갈색 버섯 · 빨간 버섯 · 쌀 · 당근 · 감자"),
            new Dish(fd("vegetable_noodles"), 300, "당근 · 버섯 · 파스타 · 양배추 · 양파나 토마토"),
            new Dish(fd("fried_rice"), 280, "쌀 · 달걀 · 당근 · 양파"),
            new Dish(fd("chicken_soup"), 260, "닭고기 · 당근 · 양배추 · 양파나 토마토"),
            new Dish(fd("vegetable_soup"), 240, "당근 · 감자 · 비트 · 양배추"),
            new Dish(fd("beef_stew"), 160, "소고기 · 당근 · 감자"),
            new Dish(fd("noodle_soup"), 160, "파스타 · 달걀 · 말린 켈프 · 돼지고기"),
            new Dish(fd("pumpkin_soup"), 160, "호박 조각 · 양배추 · 돼지고기 · 우유병")
    );

    /** 음료·디저트·가벼운 것 — 비싼 순. 한 줄. */
    private static final List<Dish> TREAT_DISHES = List.of(
            new Dish(fd("dumplings"), 120, "반죽 · 양배추 · 양파 · 고기나 갈색 버섯 (한 번에 2개)"),
            new Dish(fd("glow_berry_custard"), 120, "발광 열매 · 우유병 · 달걀 · 설탕"),
            new Dish(fd("apple_cider"), 100, "사과 2 · 설탕"),
            new Dish(fd("cabbage_rolls"), 100, "양배추 · 고기·생선·채소·버섯 중 하나"),
            new Dish(fd("hot_cocoa"), 100, "우유병 · 설탕 · 코코아 콩 2"),
            new Dish(fd("bone_broth"), 60, "뼈 · 버섯이나 발광 열매")
    );

    public static final List<Item> MEALS = MEAL_DISHES.stream().map(Dish::item).toList();
    public static final List<Item> TREATS = TREAT_DISHES.stream().map(Dish::item).toList();

    /** 판매 카테고리 아이콘. */
    public static final Item MEALS_ICON = fd("beef_stew");
    public static final Item TREATS_ICON = fd("hot_cocoa");

    /** 판매 창에 보여줄 재료 안내. 요리가 아니면 null. */
    public static String ingredients(Item item) {
        return Stream.concat(MEAL_DISHES.stream(), TREAT_DISHES.stream())
                .filter(dish -> dish.item() == item)
                .map(Dish::ingredients)
                .findFirst()
                .orElse(null);
    }

    /**
     * 요리의 제값 구간 — 다른 품목처럼 구간 하나가 3,200~5,200 잎쯤 되게(10-22 두 배 뒤). 요리마다 따로 센다
     * (사용자 승인). 22종을 전부 구간까지 팔면 하루 최대 약 8.8만이다. 10-08 · 10-22 에 값을 두 배씩 올리면서 문턱도 두 배씩 —
     * 구간 개수(8·16·32)는 그대로다.
     */
    private static int dishQuota(long price) {
        return price <= 160 ? 32 : price <= 320 ? 16 : 8;
    }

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
     * 양파만 가를 수가 없어서 예전엔 구매 목록에서 뺐다 — 11-03 에 테스터 요청("상점에 양파 팔기")으로 넣었다.
     * 대신 판매가보다 비싸게만 판다({@link #BOTH_WAYS}). 사서 바로 되팔면 손해라 심는 용도로만 남는다.
     */
    public static final List<Item> SEEDS = List.of(
            CABBAGE_SEEDS,
            TOMATO_SEEDS,
            RICE,
            ONION
    );

    /**
     * 사고팔기가 둘 다 되는 품목 — 양파 하나. 아래 겹침 검사에서 빼는 대신 구매가가 판매가(제값)보다 커야 한다
     * ({@link ShopConfig} 가 설정을 읽을 때 지킨다). 누진 하락은 값을 내리기만 해서 제값보다 비싸게 사면 되팔아 남을 길이 없다.
     */
    public static final List<Item> BOTH_WAYS = List.of(ONION);

    /**
     * 오늘의 음식 — 날마다 하나씩 돌아가며, 한 사람이 하루 {@link #DAILY_FOOD_LIMIT} 개까지(11-03 사용자: "스테이크나 돼지고기
     * 이런 기본 품목 돌려가면서 하루에 32개만"). <b>익힌 것만</b>(사용자 "안 구운 거 팔면 안 된다") — 날고기는 파는 요리
     * (만두 · 양배추 말이 · 소고기 스튜 …)의 재료라, 사서 요리해 팔면 남는다. 여기 것은 파는 요리 22종 어디에도 안 들어간다
     * (11-03 FD 레시피에서 확인 — 빵만 양파 수프에 들어가는데 하루 32개라 남는 게 몇백 잎이다).
     */
    public static final List<Item> DAILY_FOODS = List.of(
            Items.COOKED_BEEF,
            Items.COOKED_PORKCHOP,
            Items.COOKED_CHICKEN,
            Items.COOKED_MUTTON,
            Items.BAKED_POTATO,
            Items.BREAD
    );

    /** 오늘의 음식 하루 한도(한 사람). */
    public static final int DAILY_FOOD_LIMIT = 32;

    /** 그날의 음식 — 날짜(한국 시간)로 차례대로 돈다. 서버를 다시 켜도 같은 날이면 같다. */
    public static Item dailyFood(java.time.LocalDate day) {
        return DAILY_FOODS.get((int) Math.floorMod(day.toEpochDay(), DAILY_FOODS.size()));
    }

    /**
     * 팔 수 있는 모든 품목.
     *
     * <p>카테고리를 늘릴 때 여기에도 넣어야 한다. 겹침 검사와 설정 읽기가 이 목록을
     * 본다 — 예전에는 둘이 따로 카테고리를 나열해서, 야생 작물을 추가했을 때 설정 쪽만
     * 조용히 빠졌다.
     */
    public static final List<Item> SELLABLE =
            Stream.of(ORES, CROPS, WILD, FISH, MEALS, TREATS).flatMap(List::stream).toList();

    /**
     * 색·종류가 여럿인 특수 아이템 묶음. 구매 화면에서 한 칸으로 접혀 있다가 누르면 펼쳐진다
     * — 건축자재를 카테고리로 나눈 것과 같다(2026-09-24 사용자 요청).
     */
    public record SpecialGroup(String name, Item icon, List<Item> items) {
    }

    /**
     * 특수 아이템 — 코인으로만 살 수 있는 모드 전용 물건.
     *
     * <p>화면 가운데 줄에 묶음 먼저, 낱개가 뒤에 한 칸씩 놓인다. 한 줄이 아홉 칸이라 묶음과
     * 낱개를 합쳐 아홉 개까지다. 바람개비처럼 색만 다른 것이 늘어나면 묶음으로 넣을 것.
     *
     * <p>코스메틱이라 한 번 사면 끝이다. 소모처로는 약한 대신 비싸게 받는다.
     */
    public static final List<SpecialGroup> SPECIAL_GROUPS = List.of(
            new SpecialGroup("바람개비", ModItems.PINWHEEL_RAINBOW, ModItems.PINWHEELS),
            new SpecialGroup("동물 귀 머리띠", ModItems.CAT_EARS, ModItems.ANIMAL_EARS));

    /** 낱개로 놓는 코스메틱. 윗줄에 묶음 뒤로 이어진다. 한 번 사면 끝이라 구매 확인을 거친다. */
    public static final List<Item> SPECIAL_SINGLES = List.of(
            ModItems.PROPELLER_HAT,
            ModItems.HALO,
            ModItems.CROWN,
            ModItems.FOOTSTEP_CHARM,
            ModItems.BACKPACK);

    /**
     * 쓰면 없어지는 것 — 아랫줄. 계속 사야 해서 코인이 꾸준히 빠진다.
     *
     * <p>겹쳐지는 것(강화 망치)은 건축자재처럼 좌클릭 1개 / 우클릭 수량, 안 겹쳐지는 것(지팡이,
     * 내구도가 있다)은 구매 확인을 거친다. 판단은 화면 쪽({@code BuyGui})이 최대 개수로 한다.
     */
    public static final List<Item> SPECIAL_CONSUMABLES = List.of(
            ModItems.REINFORCE_HAMMER,
            ModItems.FIREWORK_WAND,
            ModItems.BUBBLE_WAND,
            ModItems.RETURN_SCROLL,
            ModItems.EXP_BOTTLE);

    public static final List<Item> SPECIAL = Stream.of(
                    SPECIAL_GROUPS.stream().flatMap(group -> group.items().stream()),
                    SPECIAL_SINGLES.stream(),
                    SPECIAL_CONSUMABLES.stream())
            .flatMap(stream -> stream)
            .toList();

    // =========================
    // 건축자재 (구매 전용)
    //
    // 경제 설계상 시즌 소모처의 절반을 여기서 맡는다. 되팔기 구멍은 없다 — 이 중 어느
    // 것도 판매 목록(광물·작물·어류)으로 되돌아가지 않는다. 품목을 늘릴 때 이것만 지키면 된다.
    // =========================

    public static final List<Item> BASIC_MATERIALS = List.of(
            Items.GLASS_PANE,
            Items.COBBLESTONE,
            Items.GLASS,
            Items.SMOOTH_STONE,
            Items.SANDSTONE,
            Items.RED_SANDSTONE,
            Items.BRICKS,
            Items.NETHER_BRICKS
    );

    /**
     * 원목만 판다. 판자는 원목 하나에서 네 개 나오고, 껍질 벗긴 원목은 도끼로 우클릭하면
     * 공짜로 된다 — 따로 팔 이유가 없다(2026-09-24 사용자 결정).
     *
     * <p>열두 종이라 한 줄(아홉 칸)에 안 들어간다. 윗줄 지상 나무 아홉, 아랫줄 대나무·네더 줄기.
     */
    public static final List<List<Item>> WOOD_ROWS = List.of(
            List.of(Items.OAK_LOG, Items.SPRUCE_LOG, Items.BIRCH_LOG,
                    Items.JUNGLE_LOG, Items.ACACIA_LOG, Items.DARK_OAK_LOG,
                    Items.MANGROVE_LOG, Items.CHERRY_LOG, Items.PALE_OAK_LOG),
            List.of(Items.BAMBOO_BLOCK, Items.CRIMSON_STEM, Items.WARPED_STEM));

    /** 색 블록. 종류마다 16색이라 화면에서는 종류를 먼저 고르고 색은 따로 고른다. */
    /**
     * 16색을 늘어놓는 순서. 바닐라 창작 인벤토리 순서라 무채색 → 갈색 → 무지개로 이어진다.
     * {@link DyeColor} 선언 순서(하양·주황·자홍…)는 색이 뒤죽박죽이다. 상자 창과 전용 창의 색 고르기가 같이 쓴다.
     */
    public static final List<DyeColor> COLOR_ORDER = List.of(
            DyeColor.WHITE, DyeColor.LIGHT_GRAY, DyeColor.GRAY, DyeColor.BLACK,
            DyeColor.BROWN, DyeColor.RED, DyeColor.ORANGE, DyeColor.YELLOW,
            DyeColor.LIME, DyeColor.GREEN, DyeColor.CYAN, DyeColor.LIGHT_BLUE,
            DyeColor.BLUE, DyeColor.PURPLE, DyeColor.MAGENTA, DyeColor.PINK
    );

    public static final List<ColorCollection<Item>> COLOR_BLOCKS = List.of(
            Items.WOOL,
            Items.DYED_TERRACOTTA,
            Items.STAINED_GLASS,
            Items.CONCRETE,
            Items.GLAZED_TERRACOTTA
    );

    /**
     * 구리. <b>다 산화된 것만</b> 판다(2026-09-24 사용자 결정).
     *
     * <p>도끼로 긁으면 한 단계씩 되돌아가서 나머지 세 단계를 전부 만들 수 있고, 벌집으로
     * 왁스칠하면 그 단계에서 멈춘다. 새 구리는 캐서 만들면 되지만 산화는 오래 기다려야
     * 한다 — 코인으로 사는 게 그 기다림이다.
     */
    public static final List<Item> COPPER = List.of(
            oxidized(Items.COPPER_BLOCK),
            oxidized(Items.CUT_COPPER),
            oxidized(Items.COPPER_BARS),
            oxidized(Items.COPPER_GRATE),
            oxidized(Items.CHISELED_COPPER)
    );

    /** 26.x 부터 구리는 산화 네 단계 × 왁스 여부가 한 묶음이다. 여기서 쓰는 건 왁스 안 한 쪽. */
    private static Item oxidized(WeatheringCopperCollection<Item> copper) {
        return copper.weathering().oxidized();
    }

    /**
     * 조명·장식. 여기 구리는 산화 안 된 새것이다 — 구리 전구는 산화될수록 어두워진다.
     */
    public static final List<Item> LIGHTING = List.of(
            Items.FLOWER_POT,
            Items.CANDLE,
            Items.LANTERN,
            Items.GLOWSTONE,
            Items.COPPER_LANTERN.weathering().unaffected(),
            Items.COPPER_BULB.weathering().unaffected(),
            Items.SEA_LANTERN
    );

    /** 특수 블록 — 캐거나 모으기 번거로운 것들. 특수 <b>아이템</b>(코스메틱)과는 다른 칸이다. */
    public static final List<Item> SPECIAL_BLOCKS = List.of(
            Items.SNOW_BLOCK,
            Items.CLAY,
            Items.QUARTZ_BLOCK,
            Items.QUARTZ_PILLAR,
            Items.PRISMARINE,
            Items.PRISMARINE_BRICKS,
            Items.AMETHYST_BLOCK,
            Items.DARK_PRISMARINE,
            Items.BLUE_ICE
    );

    public static final List<Item> BUILDING = Stream.of(
                    BASIC_MATERIALS,
                    WOOD_ROWS.stream().flatMap(List::stream).toList(),
                    COLOR_BLOCKS.stream().flatMap(colors -> colors.asList().stream()).toList(),
                    COPPER,
                    LIGHTING,
                    SPECIAL_BLOCKS)
            .flatMap(List::stream)
            .toList();

    /** 살 수 있는 모든 품목. 겹침 검사와 설정 읽기가 이 목록을 본다. 오늘의 음식은 그날 것만 창에 나오지만 값은 다 적어 둔다. */
    public static final List<Item> BUYABLE =
            Stream.of(SEEDS, DAILY_FOODS, SPECIAL, BUILDING).flatMap(List::stream).toList();

    /**
     * 사는 것과 파는 것이 겹치지 않는지 확인한다. 겹치면 서버를 띄우지 않는다.
     *
     * <p>겹친 채로 굴러가면 싼 쪽으로 사서 비싼 쪽에 파는 무한 코인이 열린다. 조용히
     * 굴러가다 경제가 망가진 뒤에 발견되는 것보다 지금 멈추는 편이 낫다.
     */
    static {
        for (Item item : BUYABLE) {
            if (SELLABLE.contains(item) && !BOTH_WAYS.contains(item)) {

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
     * <p>야생 덤불은 돌아다니면 일곱 종이 안 골라도 같이 나온다. 일곱 종을 따로 세면 제값 합계가 6,720 이 되는데,
     * 그건 돌아다니기만 하는 활동에 줄 값이 아니다. 밭은 다섯 종을 기르려면 밭을 다섯 개 만들어야 하는 것과
     * 대비된다 — 그쪽은 노력이 다섯 배라 구간이 다섯 개인 게 맞다.
     *
     * <p>어류(대구 · 연어 · 열대어 · 복어)도 낚싯대 하나로 같이 나와서 묶어 뒀다가, 11-01 에 <b>종류마다 따로</b> 세게
     * 바꿨다(1일차 공지 "어류 제값 판매 계산을 전체 비중이 아닌 개별 비중으로" — 사람들 요청). 종류마다 제값 32개.
     *
     * <p>광물은 <b>일부러 안 묶었다.</b> 철·금·다이아·에메랄드도 한 번의 채굴로 같이
     * 나오지만, 시간당 108개쯤이라 낚시(255개)의 절반도 안 된다. 계산해보면 시급이
     * 농사와 이미 같은 줄이라 손댈 이유가 없었다.
     */
    private static final Map<Item, String> QUOTA_GROUPS = buildQuotaGroups();

    /** 묶음 이름을 화면에 뭐라고 보여줄지. "(야생 작물 합산)" 처럼 붙는다. */
    private static final Map<String, String> GROUP_NAMES = Map.of(
            "wild", "야생 작물"
    );

    private static Map<Item, String> buildQuotaGroups() {

        Map<Item, String> groups = new LinkedHashMap<>();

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
    // 이름
    // =========================

    /**
     * 화면에 보여줄 이름.
     *
     * <p>한글을 직접 적어두지 않고 아이템 자신의 이름을 가져온다. 예전에는 품목마다
     * 한글을 손으로 적었는데, 그러면 오타가 나도 아무도 모른다 — 실제로 야생 벼를
     * "야생 쌀"로 적어두고 있었다. 인벤토리와 상점의 이름이 다르면 같은 물건인 줄
     * 모른다는 게 문제의 본질이라, 아예 같은 값을 쓰는 쪽으로 바꿨다.
     *
     * <p>덤으로 번역도 따라온다. 영어 클라이언트로 들어온 사람에게는 영어로 보인다.
     *
     * <p>{@code ItemStack} 을 하나 만드는 비용이 있지만, 화면을 열 때만 부르므로
     * 신경 쓸 일이 아니다. {@code getDescriptionId()} 를 쓰지 않은 이유는 그게
     * {@code final} 이라 블록 아이템이 못 덮어쓰기 때문이다 — 돌이
     * {@code item.minecraft.stone} 으로 나올 수 있다.
     */
    public static Component name(Item item) {
        return new ItemStack(item).getItemName();
    }

    /**
     * 심는 용도임을 밝혀야 하는 품목의 꼬리표.
     *
     * <p>쌀은 그대로 심는 작물이라 인벤토리 이름만으로는 판매용 이삭과 헷갈린다.
     */
    private static final Map<Item, String> BUY_NOTES = Map.of();  // 쌀의 "(심는 용)" 은 10-10 사용자 요청으로 뺐다

    /** 구매 화면용 이름. 꼬리표가 필요한 품목에만 붙는다. */
    public static Component buyName(Item item) {

        String note = BUY_NOTES.get(item);

        if (note == null) {
            return name(item);
        }

        return name(item).copy().append(Component.literal(" " + note));
    }

    // =========================
    // 기본 가격
    // =========================

    /**
     * 판매가.
     *
     * <p>여기 적힌 값은 <b>제값</b>이다. 실제 지급액은 {@link SellLedger} 가 오늘 판 양을
     * 보고 깎는다 — 제값 구간을 넘기면 80%, 50%, 20%, 10%, 5% 로 떨어진다(10-15 전엔 70 · 40).
     *
     * <p>농작물은 레거시 값 그대로다(밀 6, 양배추 15). 광물·어류·야생은 레거시보다 올렸다.
     * 레거시 비율대로면 다이아 한 개가 밀 세 개 값이었는데, 밀은 밭만 넓히면 얼마든지
     * 나오고 다이아는 그렇지 않다. 자동화가 어려운 쪽을 후하게 쳐준 것이다.
     *
     * <p>이렇게 후하게 줘도 되는 이유가 누진 하락이다. 무한 생산은 구간을 금방 넘겨
     * 5% 까지 떨어지므로, 단가를 올려도 이득을 보는 쪽은 여러 가지를 조금씩 하는
     * 사람이다.
     *
     * <p><b>단위 이력:</b> 2026-09-21 에 하루 수입 10만에 맞춘다고 전부 열 배 했다가,
     * 09-23 에 다시 1/10 로 되돌렸다. 경제는 비율로 돌아가서 단위는 균형에 영향이 없는데,
     * 하루 10만·강화 수백만 같은 숫자가 "돈 뿌리는 서버"처럼 가벼워 보였기 때문이다.
     * <b>1/10 이 한계다</b> — 모든 가격의 최대공약수가 10이라 더 나누면 소수가 나온다.
     */
    public static Map<Item, Long> defaultSellPrices() {
        Map<Item, Long> prices = new LinkedHashMap<>();

        // 0.18.2 에서 전부 20~30% 올렸다(사용자: 코스메틱·소모처 가격에 비해 수입이 모자람).
        // 10-08 에 다시 전부 두 배(사용자: 보통 하루 1만~1.5만이라 모자람 — 퀘스트 보상도 두 배, 소모처 값은 그대로).
        // 10-22 에 또 전부 두 배(베타 중 사용자: "내가 봐도 짜다, 건축 블록 같은 걸로 결국 계속 쓰게 된다" — 퀘스트 · 구간은 그대로).
        // 양파는 씨앗과 수확물이 같지만 구매 목록에 없어서(SEEDS 주석) 되파는 구멍 걱정은 없다.
        prices.put(Items.WHEAT, 32L);
        prices.put(Items.CARROT, 32L);
        prices.put(Items.POTATO, 32L);
        prices.put(CABBAGE, 72L);
        prices.put(TOMATO, 60L);
        prices.put(ONION, 48L);
        prices.put(RICE_PANICLE, 60L);

        // 야생 덤불은 탐험해야만 나오고 심어서 불릴 수 없다. 대신 유한하다.
        for (Item wild : WILD) {
            prices.put(wild, 200L);
        }

        prices.put(Items.COD, 120L);
        prices.put(Items.SALMON, 120L);
        prices.put(Items.TROPICAL_FISH, 120L);
        prices.put(Items.PUFFERFISH, 240L);

        prices.put(Items.IRON_INGOT, 72L);
        prices.put(Items.GOLD_INGOT, 100L);
        prices.put(Items.EMERALD, 140L);
        prices.put(Items.DIAMOND, 240L);

        // 요리 — 값은 Dish 주석(가장 싼 재료값 × 1.8)
        Stream.concat(MEAL_DISHES.stream(), TREAT_DISHES.stream())
                .forEach(dish -> prices.put(dish.item(), dish.price()));

        return prices;
    }

    /**
     * 제값 구간 — 오늘 이만큼까지는 제값을 다 받는다.
     *
     * <p>품목마다 <b>구간 하나가 700~1,000 코인</b>이 되도록 맞췄다(0.18.2 판매가 인상 뒤로는 800~1,200,
     * 10-08 두 배 뒤로는 1,600~2,400, 10-22 또 두 배 뒤로는 3,200~4,800 — 구간 개수는 그대로 두고 값만 올렸다). 그래서 무엇을
     * 하든 한 시간쯤이면 구간을 채우고, 하루 목표 1만을 채우려면 여러 가지를 해야 한다.
     * 한 우물만 파면 구간을 넘겨 20% 를 받게 되므로 자연히 갈아타게 된다.
     *
     * <p>비싼 품목일수록 구간이 좁다 — 다이아 20개와 밀 120개가 같은 무게라는 뜻이다.
     * 값이 비싼 이유가 구하기 어려워서이므로, 개수를 같게 두면 광물만 파는 게 답이 된다.
     *
     * <p>어류와 야생 작물은 {@link #QUOTA_GROUPS} 로 묶여 있어서, 여기 적은 값이
     * <b>묶음 전체의 구간</b>이다. 네 줄에 32 가 적혀 있어도 세는 칸은 하나다.
     *
     * <p><b>전부 2의 거듭제곱(16·32·64·128)이다</b>(0.18.1, 사용자 요청). 120·70·48 처럼 적혀 있으면
     * "몇 묶음 팔면 되나"를 매번 셈해야 해서 불편했다. 구간 경계가 구간의 1·2·4·8·16배라
     * 이렇게 두면 모든 경계가 한 묶음(64)의 배수나 약수로 떨어진다. 값은 위의 700~1,000 원칙에
     * 가장 가까운 쪽으로 골랐고, 금·어류는 농장으로 무한히 나오는 품목이라 낮은 쪽을 택했다.
     *
     * <p>여기 없는 품목은 누진이 걸리지 않고 언제나 제값이다. 새 품목을 판매 목록에
     * 넣을 때 여기에도 넣어야 한다.
     */
    public static Map<Item, Integer> defaultQuotas() {
        Map<Item, Integer> quotas = new LinkedHashMap<>();

        quotas.put(Items.WHEAT, 128);
        quotas.put(Items.CARROT, 128);
        quotas.put(Items.POTATO, 128);
        quotas.put(CABBAGE, 64);
        quotas.put(TOMATO, 64);
        quotas.put(ONION, 64);
        quotas.put(RICE_PANICLE, 64);

        // 아래 둘은 묶음이라 값이 일곱 줄·네 줄이어도 세는 칸은 하나다.
        // 32 는 "대구 32마리"가 아니라 "어종을 다 합쳐 32마리"라는 뜻이다.
        for (Item wild : WILD) {
            quotas.put(wild, 32);
        }

        for (Item fish : FISH) {
            quotas.put(fish, 32);
        }

        quotas.put(Items.IRON_INGOT, 64);
        quotas.put(Items.GOLD_INGOT, 32);
        quotas.put(Items.EMERALD, 32);
        quotas.put(Items.DIAMOND, 16);

        // 요리는 요리마다 따로 센다 — 8 · 16 · 32 (값이 쌀수록 넓게)
        Stream.concat(MEAL_DISHES.stream(), TREAT_DISHES.stream())
                .forEach(dish -> quotas.put(dish.item(), dishQuota(dish.price())));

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

        prices.put(CABBAGE_SEEDS, 9L);
        prices.put(TOMATO_SEEDS, 8L);
        prices.put(RICE, 12L);
        // 양파는 씨앗이 곧 작물이라 판매가(48)의 두 배 남짓 — 밭을 여는 몇 개만 사게(11-03)
        prices.put(ONION, 100L);

        // 오늘의 음식 — 배고픔 한 칸에 10 잎쯤. 하루 한도 32개 = 많아야 2,560 잎(쉬움 퀘스트 하나쯤)
        prices.put(Items.COOKED_BEEF, 80L);
        prices.put(Items.COOKED_PORKCHOP, 80L);
        prices.put(Items.COOKED_CHICKEN, 60L);
        prices.put(Items.COOKED_MUTTON, 60L);
        prices.put(Items.BAKED_POTATO, 50L);
        prices.put(Items.BREAD, 50L);

        // 바람개비 — 한 색 5만, 무지개 15만 (사용자 지정). 하루 수입이 1만 남짓이라
        // 한 색이 닷새치다. 여덟 종을 다 모으면 50만으로, 하드 유저 시즌 수입의 절반쯤 된다.
        for (Item pinwheel : ModItems.PINWHEELS) {
            prices.put(pinwheel, pinwheel == ModItems.PINWHEEL_RAINBOW ? 150_000L : 50_000L);
        }

        // 프로펠러 모자 10만 — 머리 위라 멀리서도 보이는, 가장 눈에 띄는 코스메틱이다.
        // 발자국 부적 5만 — 파티클 아홉 종을 하나로 다 쓸 수 있다.
        prices.put(ModItems.PROPELLER_HAT, 100_000L);
        prices.put(ModItems.FOOTSTEP_CHARM, 50_000L);
        // 배낭 3만(11-03) — 27칸 보관함. 꾸미기가 아니라 다들 일찍 사고 싶어 할 물건이라 발자국보다 싸게
        prices.put(ModItems.BACKPACK, 30_000L);

        // 천사 고리 10만 — 프로펠러 모자와 같은 급. 동물 귀는 셋 다 5만(모으는 재미).
        // 왕관 50만 — 하드 유저의 시즌 수입 절반. 쓰고 다니는 것 자체가 "부자 인증"이라
        // 남는 코인을 한 번에 크게 빼는 게 목적이다.
        prices.put(ModItems.HALO, 100_000L);
        prices.put(ModItems.CROWN, 500_000L);
        for (Item ears : ModItems.ANIMAL_EARS) {
            prices.put(ears, 50_000L);
        }

        // 지팡이는 100번 쓰면 사라진다. 폭죽 한 발 200, 비눗방울 한 번 100 코인 꼴.
        prices.put(ModItems.FIREWORK_WAND, 20_000L);
        prices.put(ModItems.BUBBLE_WAND, 10_000L);

        // 강화 망치 1만 — 추가 강화의 코인 비용이 전부 여기 들어 있다(단계마다 1·3·8개).
        // 강화 자체는 코인을 안 쓴다. 망치로 사두게 해서 코인이 빠지는 곳을 상점 하나로 모았다.
        prices.put(ModItems.REINFORCE_HAMMER, 10_000L);

        // 귀환 주문서 2,500 — 처음엔 5천(사용자 지정), 11-03 사용자가 "절반 낮추기"(테스터: 스폰 가는 게 힘들다). 걸어가면 공짜라 편의값이다.
        prices.put(ModItems.RETURN_SCROLL, 2_500L);

        // 경험치 병 한 병 5레벨에 3천 — 강화 1단계(30레벨)면 6병 1.8만, 망치 값(1만)보다 조금 비싸다.
        // 몹 사냥으로 모으면 공짜라, 시간을 코인으로 사는 값이다.
        prices.put(ModItems.EXP_BOTTLE, 3_000L);

        // 건축자재 — 주당 3만(시즌 30만)을 여기서 쓰도록 잡았다. 유리 3,000개, 콘크리트
        // 1,200개, 푸른 얼음 300개가 각각 한 주치다. 5,000블록짜리 건축 하나가 2~3주치.
        prices.put(Items.GLASS_PANE, 4L);
        prices.put(Items.COBBLESTONE, 6L);
        prices.put(Items.GLASS, 10L);
        prices.put(Items.SMOOTH_STONE, 10L);
        prices.put(Items.SANDSTONE, 10L);
        prices.put(Items.RED_SANDSTONE, 12L);
        prices.put(Items.BRICKS, 20L);
        prices.put(Items.NETHER_BRICKS, 25L);

        // 네더 줄기는 네더까지 가야 해서 조금 더 받는다
        for (List<Item> row : WOOD_ROWS) {
            for (Item log : row) {
                prices.put(log, 20L);
            }
        }
        prices.put(Items.CRIMSON_STEM, 25L);
        prices.put(Items.WARPED_STEM, 25L);

        // 색 블록은 종류마다 16색이 같은 값이다
        colorPrices(prices, Items.WOOL, 15L);
        colorPrices(prices, Items.DYED_TERRACOTTA, 20L);
        colorPrices(prices, Items.STAINED_GLASS, 20L);
        colorPrices(prices, Items.CONCRETE, 25L);
        colorPrices(prices, Items.GLAZED_TERRACOTTA, 40L);

        prices.put(oxidized(Items.COPPER_BLOCK), 30L);
        prices.put(oxidized(Items.CUT_COPPER), 35L);
        prices.put(oxidized(Items.COPPER_BARS), 35L);
        prices.put(oxidized(Items.COPPER_GRATE), 40L);
        prices.put(oxidized(Items.CHISELED_COPPER), 40L);

        prices.put(Items.FLOWER_POT, 15L);
        prices.put(Items.CANDLE, 20L);
        prices.put(Items.LANTERN, 30L);
        prices.put(Items.GLOWSTONE, 40L);
        prices.put(Items.COPPER_LANTERN.weathering().unaffected(), 50L);
        prices.put(Items.COPPER_BULB.weathering().unaffected(), 50L);
        prices.put(Items.SEA_LANTERN, 60L);

        prices.put(Items.SNOW_BLOCK, 15L);
        prices.put(Items.CLAY, 25L);
        prices.put(Items.QUARTZ_BLOCK, 35L);
        prices.put(Items.QUARTZ_PILLAR, 40L);
        prices.put(Items.PRISMARINE, 50L);
        prices.put(Items.PRISMARINE_BRICKS, 60L);
        prices.put(Items.AMETHYST_BLOCK, 70L);
        prices.put(Items.DARK_PRISMARINE, 70L);
        prices.put(Items.BLUE_ICE, 100L);

        return prices;
    }

    private static void colorPrices(Map<Item, Long> prices, ColorCollection<Item> colors, long price) {
        for (Item item : colors.asList()) {
            prices.put(item, price);
        }
    }
}
