package kr.servermod.shop;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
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
 */
public final class ShopConfig {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private final Map<Item, Long> buyPrices;
    private final Map<Item, Long> sellPrices;

    private ShopConfig(Map<Item, Long> buyPrices, Map<Item, Long> sellPrices) {
        this.buyPrices = buyPrices;
        this.sellPrices = sellPrices;
    }

    public long buyPrice(Item item) {
        return buyPrices.getOrDefault(item, 0L);
    }

    public long sellPrice(Item item) {
        return sellPrices.getOrDefault(item, 0L);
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

        if (!Files.exists(path)) {
            write(path, buy, sell);
            ServerMod.LOGGER.info("상점 설정을 새로 만들었습니다: {}", path);
            return new ShopConfig(buy, sell);
        }

        try {
            String json = Files.readString(path, StandardCharsets.UTF_8);
            JsonObject root = GSON.fromJson(json, JsonObject.class);

            if (root != null) {
                readSection(root, "buy", buy);
                readSection(root, "sell", sell);
            }

            ServerMod.LOGGER.info("상점 설정을 읽었습니다: {}", path);

        } catch (IOException | RuntimeException e) {
            // 설정이 깨져 있어도 서버는 떠야 하므로 기본값으로 계속 진행한다
            ServerMod.LOGGER.error("상점 설정을 읽지 못해 기본값을 사용합니다: {}", path, e);
        }

        return new ShopConfig(buy, sell);
    }

    /** 설정에 있는 항목만 덮어쓴다 — 빠진 품목은 기본값이 유지된다. */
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

            try {
                target.put(item, object.get(key).getAsLong());
            } catch (RuntimeException e) {
                ServerMod.LOGGER.warn("가격이 숫자가 아닙니다: {}.{}", section, key);
            }
        }
    }

    private static void write(Path path, Map<Item, Long> buy, Map<Item, Long> sell) {

        JsonObject root = new JsonObject();
        root.add("buy", toJson(buy));
        root.add("sell", toJson(sell));

        try {
            Files.createDirectories(path.getParent());
            Files.writeString(path, GSON.toJson(root), StandardCharsets.UTF_8);
        } catch (IOException e) {
            ServerMod.LOGGER.error("상점 설정을 저장하지 못했습니다: {}", path, e);
        }
    }

    private static JsonObject toJson(Map<Item, Long> prices) {

        JsonObject object = new JsonObject();

        for (Map.Entry<Item, Long> entry : prices.entrySet()) {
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

        for (Item item : ShopCatalog.ORES) {
            known.put(idOf(item), item);
        }
        for (Item item : ShopCatalog.CROPS) {
            known.put(idOf(item), item);
        }
        for (Item item : ShopCatalog.FISH) {
            known.put(idOf(item), item);
        }
        for (Item item : ShopCatalog.SEEDS) {
            known.put(idOf(item), item);
        }

        return known;
    }
}
