package kr.servermod.shop;

import kr.servermod.StartupLog;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import kr.servermod.ConfigDefaults;
import kr.servermod.ServerMod;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 상점 가격 설정. 레거시 config.yml 의 buy/sell 섹션을 대신한다.
 *
 * 파일이 없으면 {@link ShopCatalog} 기본값으로 새로 쓴다. 가격만 건드리면 되므로
 * 서버 운영 중 조정할 때 재빌드가 필요 없다.
 *
 * <p>{@code quota} 섹션은 누진 하락의 제값 구간이다({@link SellLedger} 참고) — 11-11 부터 기본값은 비어 있다(누진 없음).
 * 품목을 적어 넣으면 그 품목만 다시 내려간다.
 * 경제를 손볼 때 가격보다 이쪽을 먼저 건드리는 편이 낫다 — 가격은 "한 번에 얼마"를
 * 정하고 구간은 "하루에 얼마"를 정하는데, 문제가 생기는 쪽은 대개 후자다.
 */
public final class ShopConfig {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    /**
     * {@link ShopCatalog} 기본값 판 — 기본 가격·구간을 바꾸면 올린다. 서버가 켜질 때 파일의 판이 낮으면 옛 파일을 남기고
     * 새 기본값으로 다시 쓴다({@link ConfigDefaults}). 1 = 10-07(판매가 20~30% 인상·2의 거듭제곱 구간이 들어간 값),
     * 2 = 10-08(판매가 전부 두 배), 3 = 10-22(판매가 · 요리 또 두 배), 4 = 11-03(귀환 주문서 5천 → 2,500),
     * 5 = 11-08(판매가 · 요리 네 배), 6 = 11-11(누진 구간 비움 · 판매가 · 요리 30% 내림).
     */
    public static final int DEFAULTS_VERSION = 8; // 7 = 1.6.0 농작물 22.5% 인하 · 야생 작물 판매 뺌, 8 = 1.7.0 광물 +20% · 농작물 -10% · 새 물고기

    private final Map<Item, Long> buyPrices;
    private final Map<Item, Long> sellPrices;
    private final Map<Item, Integer> quotas;

    private ShopConfig(Map<Item, Long> buyPrices,
                       Map<Item, Long> sellPrices,
                       Map<Item, Integer> quotas) {

        this.buyPrices = buyPrices;
        this.sellPrices = sellPrices;
        this.quotas = quotas;
    }

    public long buyPrice(Item item) {
        return buyPrices.getOrDefault(item, 0L);
    }

    public long sellPrice(Item item) {
        return sellPrices.getOrDefault(item, 0L);
    }

    /** 제값 구간. 0 이면 이 품목에는 누진이 걸리지 않는다. */
    public int quota(Item item) {
        return quotas.getOrDefault(item, 0);
    }

    // =========================
    // 읽기 / 쓰기
    // =========================

    public static ShopConfig load() {

        Path path = FabricLoader.getInstance()
                .getConfigDir()
                .resolve(ServerMod.MOD_ID + "-shop.json");

        Map<Item, Long> buy = ShopCatalog.defaultBuyPrices();
        Map<Item, Long> sell = ShopCatalog.defaultSellPrices();
        Map<Item, Integer> quota = ShopCatalog.defaultQuotas();

        if (!Files.exists(path)) {
            write(path, buy, sell, quota);
            ServerMod.LOGGER.info("상점 설정을 새로 만들었습니다: {}", path);
            return new ShopConfig(buy, sell, quota);
        }

        try {
            String json = Files.readString(path, StandardCharsets.UTF_8);
            JsonObject root = GSON.fromJson(json, JsonObject.class);

            if (ConfigDefaults.versionOf(root) < DEFAULTS_VERSION) {
                Path old = ConfigDefaults.backup(path);
                write(path, buy, sell, quota);
                ServerMod.LOGGER.warn("상점 기본값이 바뀌어(판 {} → {}) 설정을 새 값으로 다시 썼습니다. 옛 파일: {}",
                        ConfigDefaults.versionOf(root), DEFAULTS_VERSION, old.getFileName());
                return new ShopConfig(buy, sell, quota);
            }

            if (root != null) {
                readSection(root, "buy", buy);
                readSection(root, "sell", sell);
                readQuotas(root, quota);
            }

            // 묶인 품목은 설정에서 따로 적혀 있어도 한 칸으로 센다
            ShopCatalog.normalizeQuotas(quota);

            StartupLog.add("상점 설정", String.valueOf(path));

            // 예전 버전이 만든 파일에는 새로 생긴 칸이 없다. 그대로 두면 운영자가
            // 그런 설정이 있는 줄도 모르므로, 빠진 섹션이 있으면 채워서 다시 쓴다.
            // 이미 적어둔 값은 위에서 읽어 반영한 뒤라 덮어써도 잃지 않는다.
            if (root == null || incomplete(root, buy, sell, quota)) {
                write(path, buy, sell, quota);
                ServerMod.LOGGER.info("상점 설정에 빠진 항목을 채워 넣었습니다: {}", path);
            } else if (hasRemovedItems(root, buy, sell)) {
                // 상점에서 뺀 품목(예: 0.16.1 의 깃발·우산)이 파일에 남아 있으면 켤 때마다
                // "알 수 없는 상점 아이템" 경고가 뜬다. 지금 있는 품목만 다시 써서 치운다.
                write(path, buy, sell, quota);
                ServerMod.LOGGER.info("상점 설정에서 더는 팔지 않는 품목을 지웠습니다: {}", path);
            }

        } catch (IOException | RuntimeException e) {
            // 설정이 깨져 있어도 서버는 떠야 하므로 기본값으로 계속 진행한다
            ServerMod.LOGGER.error("상점 설정을 읽지 못해 기본값을 사용합니다: {}", path, e);
        }

        return new ShopConfig(buy, sell, quota);
    }

    /**
     * 설정에 있는 항목만 덮어쓴다 — 빠진 품목은 기본값이 유지된다.
     *
     * <p>기본값 표({@link ShopCatalog})에 없는 품목은 파일에 적혀 있어도 안 읽는다. 예전엔 아이템이기만 하면 읽어서, 상점에서 뺀
     * 품목(11-04 양파 구매)의 값이 파일에 남아 있으면 그 값이 살아 있었다. 그런 줄은 {@link #hasRemovedItems} 가 파일에서도 치운다.
     */
    private static void readSection(JsonObject root, String section, Map<Item, Long> target) {

        if (!root.has(section) || !root.get(section).isJsonObject()) {
            return;
        }

        JsonObject object = root.getAsJsonObject(section);

        for (String key : object.keySet()) {

            Item item = itemById(key);

            if (item == null) {
                ServerMod.LOGGER.warn("알 수 없는 상점 아이템: {} ({} 섹션)", key, section);
                continue;
            }

            if (!target.containsKey(item)) {
                continue;
            }

            try {
                target.put(item, object.get(key).getAsLong());
            } catch (RuntimeException e) {
                ServerMod.LOGGER.warn("가격이 숫자가 아닙니다: {}.{}", section, key);
            }
        }
    }

    /**
     * 제값 구간을 읽는다. 음수는 0 으로 친다 — 누진을 끄겠다는 뜻으로 받아들인다.
     *
     * <p>가격과 따로 읽는 이유는 타입이 달라서일 뿐이다. 구간은 개수라서 long 일 이유가
     * 없고, {@link SellLedger} 의 경계 계산이 int 로 맞춰져 있다.
     */
    private static void readQuotas(JsonObject root, Map<Item, Integer> target) {

        if (!root.has("quota") || !root.get("quota").isJsonObject()) {
            return;
        }

        JsonObject object = root.getAsJsonObject("quota");

        for (String key : object.keySet()) {

            Item item = itemById(key);

            if (item == null) {
                ServerMod.LOGGER.warn("알 수 없는 상점 아이템: {} (quota 섹션)", key);
                continue;
            }

            try {
                target.put(item, Math.max(0, object.get(key).getAsInt()));
            } catch (RuntimeException e) {
                ServerMod.LOGGER.warn("제값 구간이 숫자가 아닙니다: quota.{}", key);
            }
        }
    }

    /**
     * 파일에 빠진 섹션이나 품목이 있는지.
     *
     * <p>예전에는 섹션이 통째로 없을 때만 다시 썼다. 그러면 새 품목(바람개비 등)을 넣어도
     * 파일에 안 나타나서, 운영자가 그 가격을 바꿀 수 있다는 걸 모른다.
     */
    private static boolean incomplete(JsonObject root,
                                      Map<Item, Long> buy,
                                      Map<Item, Long> sell,
                                      Map<Item, Integer> quota) {

        return missing(root, "buy", buy.keySet())
                || missing(root, "sell", sell.keySet())
                || missing(root, "quota", quota.keySet());
    }

    /** 파일에 지금 상점에 없는 품목이 적혀 있는지 — 없는 아이템이거나, 사고팔기 칸에선 기본값 표에 없는 품목. */
    private static boolean hasRemovedItems(JsonObject root, Map<Item, Long> buy, Map<Item, Long> sell) {

        for (String section : new String[]{"buy", "sell", "quota"}) {

            if (!root.has(section) || !root.get(section).isJsonObject()) {
                continue;
            }

            Map<Item, Long> known = section.equals("buy") ? buy : section.equals("sell") ? sell : null;

            for (String key : root.getAsJsonObject(section).keySet()) {
                Item item = itemById(key);
                if (item == null || known != null && !known.containsKey(item)) {
                    return true;
                }
            }
        }

        return false;
    }

    private static boolean missing(JsonObject root, String section, Iterable<Item> items) {

        if (!root.has(section) || !root.get(section).isJsonObject()) {
            return true;
        }

        JsonObject object = root.getAsJsonObject(section);

        for (Item item : items) {
            if (!object.has(idOf(item))) {
                return true;
            }
        }

        return false;
    }

    private static void write(Path path,
                              Map<Item, Long> buy,
                              Map<Item, Long> sell,
                              Map<Item, Integer> quota) {

        JsonObject root = new JsonObject();
        root.addProperty(ConfigDefaults.KEY, DEFAULTS_VERSION);
        root.add("buy", toJson(buy));
        root.add("sell", toJson(sell));
        root.add("quota", toJson(quota));

        try {
            Files.createDirectories(path.getParent());
            Files.writeString(path, GSON.toJson(root), StandardCharsets.UTF_8);
        } catch (IOException e) {
            ServerMod.LOGGER.error("상점 설정을 저장하지 못했습니다: {}", path, e);
        }
    }

    private static JsonObject toJson(Map<Item, ? extends Number> prices) {

        JsonObject object = new JsonObject();

        for (Map.Entry<Item, ? extends Number> entry : prices.entrySet()) {
            object.addProperty(idOf(entry.getKey()), entry.getValue());
        }

        return object;
    }

    // =========================
    // 아이템 ID 변환
    // =========================

    private static String idOf(Item item) {
        return BuiltInRegistries.ITEM.getKey(item).toString();
    }

    /**
     * 설정 파일의 ID 문자열을 아이템으로 되돌린다.
     *
     * 레지스트리 조회 API 가 버전마다 자주 바뀌어서, 상점에 걸린 품목들의 ID 를
     * 직접 비교하는 방식을 썼다. 상점 품목은 수십 개 수준이라 비용도 문제 없다.
     */
    private static Item itemById(String id) {

        Map<String, Item> known = knownItems();

        return known.get(id);
    }

    private static Map<String, Item> knownItems() {

        Map<String, Item> known = new LinkedHashMap<>();

        for (Item item : ShopCatalog.SELLABLE) {
            known.put(idOf(item), item);
        }
        for (Item item : ShopCatalog.BUYABLE) {
            known.put(idOf(item), item);
        }

        return known;
    }
}
