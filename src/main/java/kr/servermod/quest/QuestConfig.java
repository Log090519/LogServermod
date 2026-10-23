package kr.servermod.quest;

import kr.servermod.StartupLog;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import kr.servermod.ConfigDefaults;
import kr.servermod.ServerMod;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 퀘스트 정의 설정. 레거시 config.yml 의 {@code quests} 섹션을 대신한다.
 *
 * 파일이 없으면 {@link QuestCatalog} 기본값으로 새로 쓴다. 퀘스트를 추가·수정하는 데
 * 재빌드가 필요 없다.
 *
 * <pre>
 * {
 *   "easy": {
 *     "wheat": { "title": "밀 수확", "target": "...", "type": "DELIVER",
 *                "item": "minecraft:wheat", "amount": 32, "reward": 540 },
 *     "wood":  { ..., "items": ["minecraft:oak_log", "minecraft:spruce_log"], ... }
 *   }
 * }
 * </pre>
 *
 * <p>대상이 여럿이면 {@code items} 배열에 적는다 — 그중 아무거나 인정한다. 예전 유형 이름
 * {@code COLLECT} 는 {@code DELIVER} 로 읽는다(옛 설정 파일을 지우지 않았을 때를 위해).
 */
public final class QuestConfig {

    private static final Gson GSON = new GsonBuilder()
            .setPrettyPrinting()
            .disableHtmlEscaping()
            .create();

    /**
     * {@link QuestCatalog} 기본값 판 — 퀘스트 목록·보상을 바꾸면 올린다. 파일의 판이 낮으면 옛 파일을 남기고
     * 새 기본값으로 다시 쓴다({@link ConfigDefaults}). 1 = 10-07(50개 납품 퀘스트), 2 = 10-08(보상 두 배·원목 개수 두 배),
     * 3 = 10-15(보상 1.5배·쉬움 원목 128).
     */
    public static final int DEFAULTS_VERSION = 3;

    private QuestConfig() {
    }

    public static Path path() {
        return FabricLoader.getInstance()
                .getConfigDir()
                .resolve(ServerMod.MOD_ID + "-quests.json");
    }

    // =========================
    // 읽기
    // =========================

    /** 항상 읽을 수 있는 목록을 돌려준다 — 파일이 깨져 있으면 기본값으로 넘어간다. */
    public static List<Quest> load() {

        Path path = path();

        if (!Files.exists(path)) {

            List<Quest> defaults = QuestCatalog.defaults();
            write(path, defaults);

            ServerMod.LOGGER.info("퀘스트 설정을 새로 만들었습니다: {}", path);
            return defaults;
        }

        try {
            String json = Files.readString(path, StandardCharsets.UTF_8);
            JsonObject root = GSON.fromJson(json, JsonObject.class);

            if (root == null) {
                throw new IllegalStateException("설정이 비어 있습니다.");
            }

            if (ConfigDefaults.versionOf(root) < DEFAULTS_VERSION) {
                List<Quest> defaults = QuestCatalog.defaults();
                Path old = ConfigDefaults.backup(path);
                write(path, defaults);
                ServerMod.LOGGER.warn("퀘스트 기본값이 바뀌어(판 {} → {}) 설정을 새 값으로 다시 썼습니다. 옛 파일: {}",
                        ConfigDefaults.versionOf(root), DEFAULTS_VERSION, old.getFileName());
                return defaults;
            }

            List<Quest> quests = read(root);

            if (quests.isEmpty()) {
                ServerMod.LOGGER.warn("설정에서 읽은 퀘스트가 하나도 없어 기본값을 사용합니다: {}", path);
                return QuestCatalog.defaults();
            }

            StartupLog.add("퀘스트", quests.size() + "개 (" + path + ")");
            return quests;

        } catch (IOException | RuntimeException e) {
            // 설정이 깨져 있어도 서버는 떠야 한다
            ServerMod.LOGGER.error("퀘스트 설정을 읽지 못해 기본값을 사용합니다: {}", path, e);
            return QuestCatalog.defaults();
        }
    }

    private static List<Quest> read(JsonObject root) {

        List<Quest> quests = new ArrayList<>();

        for (Difficulty difficulty : Difficulty.values()) {

            if (!root.has(difficulty.key()) || !root.get(difficulty.key()).isJsonObject()) {
                ServerMod.LOGGER.warn("퀘스트 난이도 설정이 없습니다: {}", difficulty.key());
                continue;
            }

            JsonObject section = root.getAsJsonObject(difficulty.key());

            for (String key : section.keySet()) {

                if (!section.get(key).isJsonObject()) {
                    ServerMod.LOGGER.warn("퀘스트 형식이 잘못됐습니다: {}.{}", difficulty.key(), key);
                    continue;
                }

                Quest quest = readQuest(difficulty, key, section.getAsJsonObject(key));

                if (quest != null) {
                    quests.add(quest);
                }
            }
        }

        return quests;
    }

    /** 한 건이라도 잘못돼 있으면 그것만 건너뛴다(레거시와 같은 방침). */
    private static Quest readQuest(Difficulty difficulty, String key, JsonObject object) {

        String where = difficulty.key() + "." + key;

        String title = string(object, "title");
        String target = string(object, "target");
        String typeName = string(object, "type");

        if (title == null || target == null || typeName == null) {
            ServerMod.LOGGER.warn("필수 설정이 없는 퀘스트를 건너뜁니다: {}", where);
            return null;
        }

        Quest.Type type;

        try {
            String normalized = typeName.toUpperCase();
            type = Quest.Type.valueOf(normalized.equals("COLLECT") ? "DELIVER" : normalized);
        } catch (IllegalArgumentException e) {
            ServerMod.LOGGER.warn("알 수 없는 퀘스트 유형: {} / {}", where, typeName);
            return null;
        }

        int amount = integer(object, "amount", 0);
        long reward = longValue(object, "reward", -1);

        if (amount <= 0) {
            ServerMod.LOGGER.warn("퀘스트 수량이 잘못됐습니다: {}", where);
            return null;
        }

        if (reward < 0) {
            ServerMod.LOGGER.warn("퀘스트 보상이 잘못됐습니다: {}", where);
            return null;
        }

        List<Item> items = new ArrayList<>();
        EntityType<?> entityType = null;

        if (type == Quest.Type.DELIVER || type == Quest.Type.BREAK) {

            List<String> itemIds = itemIds(object);

            if (itemIds.isEmpty()) {
                ServerMod.LOGGER.warn("item 이 없습니다: {}", where);
                return null;
            }

            for (String itemId : itemIds) {

                Item item = itemById(itemId);

                if (item == null) {
                    ServerMod.LOGGER.warn("알 수 없는 아이템: {} / {}", where, itemId);
                    return null;
                }

                items.add(item);
            }
        }

        if (type == Quest.Type.KILL) {

            String entityId = string(object, "entity");

            if (entityId == null) {
                ServerMod.LOGGER.warn("entity 가 없습니다: {}", where);
                return null;
            }

            entityType = entityById(entityId);

            if (entityType == null) {
                ServerMod.LOGGER.warn("알 수 없는 몹: {} / {}", where, entityId);
                return null;
            }
        }

        return new Quest(key, difficulty, title, target, type, List.copyOf(items), entityType, amount, reward);
    }

    /** {@code "item": "..."} 하나, 또는 {@code "items": [...]} 여럿. */
    private static List<String> itemIds(JsonObject object) {

        List<String> ids = new ArrayList<>();
        String single = string(object, "item");

        if (single != null) {
            ids.add(single);
        }

        if (object.has("items") && object.get("items").isJsonArray()) {
            for (JsonElement element : object.getAsJsonArray("items")) {
                if (element.isJsonPrimitive()) {
                    ids.add(element.getAsString());
                }
            }
        }

        return ids;
    }

    // =========================
    // 쓰기
    // =========================

    private static void write(Path path, List<Quest> quests) {

        Map<Difficulty, JsonObject> sections = new LinkedHashMap<>();

        for (Difficulty difficulty : Difficulty.values()) {
            sections.put(difficulty, new JsonObject());
        }

        for (Quest quest : quests) {

            JsonObject object = new JsonObject();

            object.addProperty("title", quest.title());
            object.addProperty("target", quest.target());
            object.addProperty("type", quest.type().name());

            if (quest.items().size() == 1) {
                object.addProperty("item", BuiltInRegistries.ITEM.getKey(quest.items().getFirst()).toString());
            } else if (!quest.items().isEmpty()) {

                JsonArray array = new JsonArray();
                quest.items().forEach(item -> array.add(BuiltInRegistries.ITEM.getKey(item).toString()));
                object.add("items", array);
            }

            if (quest.entityType() != null) {
                object.addProperty("entity", EntityType.getKey(quest.entityType()).toString());
            }

            object.addProperty("amount", quest.amount());
            object.addProperty("reward", quest.reward());

            sections.get(quest.difficulty()).add(quest.key(), object);
        }

        JsonObject root = new JsonObject();
        root.addProperty(ConfigDefaults.KEY, DEFAULTS_VERSION);

        for (Map.Entry<Difficulty, JsonObject> entry : sections.entrySet()) {
            root.add(entry.getKey().key(), entry.getValue());
        }

        try {
            Files.createDirectories(path.getParent());
            Files.writeString(path, GSON.toJson(root), StandardCharsets.UTF_8);
        } catch (IOException e) {
            ServerMod.LOGGER.error("퀘스트 설정을 저장하지 못했습니다: {}", path, e);
        }
    }

    // =========================
    // 유틸
    // =========================

    private static String string(JsonObject object, String key) {

        JsonElement element = object.get(key);

        if (element == null || !element.isJsonPrimitive()) {
            return null;
        }

        return element.getAsString();
    }

    private static int integer(JsonObject object, String key, int fallback) {

        try {
            JsonElement element = object.get(key);
            return element == null ? fallback : element.getAsInt();
        } catch (RuntimeException e) {
            return fallback;
        }
    }

    private static long longValue(JsonObject object, String key, long fallback) {

        try {
            JsonElement element = object.get(key);
            return element == null ? fallback : element.getAsLong();
        } catch (RuntimeException e) {
            return fallback;
        }
    }

    /**
     * ITEM/ENTITY_TYPE 은 {@code DefaultedRegistry} 라서 없는 ID 를 넣으면 null 이 아니라
     * 기본값(공기 / 돼지)이 나온다. 오타를 조용히 삼키지 않도록 {@code getOptional} 을 쓴다.
     */
    private static Item itemById(String id) {

        Identifier identifier = Identifier.tryParse(id);

        if (identifier == null) {
            return null;
        }

        return BuiltInRegistries.ITEM.getOptional(identifier).orElse(null);
    }

    private static EntityType<?> entityById(String id) {

        Identifier identifier = Identifier.tryParse(id);

        if (identifier == null) {
            return null;
        }

        return BuiltInRegistries.ENTITY_TYPE.getOptional(identifier).orElse(null);
    }
}
