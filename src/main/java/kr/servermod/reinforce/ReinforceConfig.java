package kr.servermod.reinforce;

import kr.servermod.StartupLog;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import kr.servermod.ConfigDefaults;
import kr.servermod.ServerMod;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 추가 강화 설정 — 무엇을 몇까지 올릴 수 있는지, 한 단계에 얼마가 드는지.
 *
 * <p><b>허용 목록이다.</b> {@code max_levels} 에 없는 인챈트는 강화할 수 없다. 막을 것을 고르는
 * 대신 허용할 것을 고른 이유: 나중에 바닐라에 새 인챈트가 생겨도 저절로 풀리지 않는다.
 * 그래서 이 섹션은 <b>기본값으로 채워 넣지 않는다</b> — 운영자가 한 줄을 지웠다면 막겠다는 뜻이다.
 * 섹션이 통째로 없을 때만 기본값을 쓴다.
 *
 * <p>허용 목록과 최대 레벨은 사용자가 정했다(2026-09-24). 빠진 것과 이유는 {@link #defaultMaxLevels}.
 */
public final class ReinforceConfig {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    /**
     * 기본값 판 — 단계·허용 목록 기본값을 바꾸면 올린다. 파일의 판이 낮으면 옛 파일을 남기고 새 기본값으로 다시 쓴다
     * ({@link ConfigDefaults}). 1 = 10-07(보호 최대 V — 0.13.1 에 바꿨는데 파일을 안 지운 서버엔 VI 로 남아 있었다).
     */
    public static final int DEFAULTS_VERSION = 1;

    /**
     * 한 단계 올리는 데 드는 것. 바닐라 최대에서 +1 이 0번째 단계다.
     *
     * @param hammers 강화 망치 개수 (망치 하나가 1만 코인)
     * @param levels  경험치 레벨
     * @param chance  성공률(%)
     */
    public record Step(int hammers, int levels, int chance) {
    }

    private final List<Step> steps;
    private final Map<String, Integer> maxLevels;

    private ReinforceConfig(List<Step> steps, Map<String, Integer> maxLevels) {
        this.steps = steps;
        this.maxLevels = maxLevels;
    }

    /**
     * {@code index} 번째 단계(0 = 최대 → +1). 설정된 단계보다 높으면 마지막 단계를 계속 쓴다 —
     * 운영자가 최대 레벨만 올리고 단계를 안 늘려도 동작하게.
     */
    public Step step(int index) {
        return steps.get(Math.min(index, steps.size() - 1));
    }

    /** 이 인챈트를 어디까지 올릴 수 있는지. 0 이면 강화할 수 없다. */
    public int maxLevel(String enchantmentId) {
        return maxLevels.getOrDefault(enchantmentId, 0);
    }

    public Map<String, Integer> maxLevels() {
        return maxLevels;
    }

    // =========================
    // 기본값
    // =========================

    /**
     * 망치 1·3·8개 = 1만·3만·8만 코인. 성공률은 갈수록 낮아서 +3 까지 기대 비용이
     * 망치 약 64개(64만)다 — 하드 유저의 남는 코인을 흡수하는 게 목적이다.
     * 실패하면 망치와 경험치만 잃고 인챈트는 그대로다.
     */
    private static List<Step> defaultSteps() {
        return List.of(
                new Step(1, 30, 60),
                new Step(3, 35, 35),
                new Step(8, 40, 15));
    }

    /**
     * 사용자가 정한 허용 목록(2026-09-24). 괄호는 바닐라 최대.
     *
     * <p>뺀 것과 이유:
     * <ul>
     *   <li>수입이 늘어난다 — 행운, 바다의 행운, 미끼</li>
     *   <li>넘기면 고장 난다 — 빠른 장전(V 부터 쇠뇌가 안 당겨진다)</li>
     *   <li>상한에 걸려 효과가 없다 — 화염·폭발·발사체 보호, 가벼운 착지(보호 합산 80%), 물갈퀴</li>
     *   <li>남을 괴롭히기 좋다 — 가시, 밀치기, 밀어내기, 철퇴 인챈트</li>
     *   <li>사용자가 뺐다 — 관통</li>
     * </ul>
     *
     * <p><b>보호는 V 까지.</b> 피해 감소는 보호 점수(레벨 = 부위당 점수) × 4% 인데 20점(80%)에서
     * 잘린다({@code CombatRules.getDamageAfterMagicAbsorb}). 네 부위 V 가 정확히 20점이라 VI 는
     * 망치만 날리는 단계였다(겉날개로 한 부위가 빌 때만 의미). 처음엔 사용자가 VI 로 정했다가
     * 이걸 듣고 V 로 바꿨다(2026-09-24).
     */
    private static Map<String, Integer> defaultMaxLevels() {

        Map<String, Integer> levels = new LinkedHashMap<>();

        levels.put("minecraft:efficiency", 7);           // (5)
        levels.put("minecraft:unbreaking", 6);           // (3)
        levels.put("minecraft:sharpness", 7);            // (5)
        levels.put("minecraft:smite", 7);                // (5)
        levels.put("minecraft:bane_of_arthropods", 7);   // (5)
        levels.put("minecraft:looting", 4);              // (3)
        levels.put("minecraft:fire_aspect", 4);          // (2)
        levels.put("minecraft:power", 8);                // (5)
        levels.put("minecraft:protection", 5);           // (4) — 상한 80% 가 네 부위 V 에서 끝난다
        levels.put("minecraft:respiration", 5);          // (3)

        return levels;
    }

    // =========================
    // 읽기 / 쓰기
    // =========================

    public static ReinforceConfig load() {

        Path path = FabricLoader.getInstance()
                .getConfigDir()
                .resolve(ServerMod.MOD_ID + "-reinforce.json");

        List<Step> steps = defaultSteps();
        Map<String, Integer> maxLevels = defaultMaxLevels();

        if (!Files.exists(path)) {
            write(path, steps, maxLevels);
            ServerMod.LOGGER.info("추가 강화 설정을 새로 만들었습니다: {}", path);
            return new ReinforceConfig(steps, maxLevels);
        }

        try {
            JsonObject root = GSON.fromJson(Files.readString(path, StandardCharsets.UTF_8), JsonObject.class);

            if (ConfigDefaults.versionOf(root) < DEFAULTS_VERSION) {
                Path old = ConfigDefaults.backup(path);
                write(path, steps, maxLevels);
                ServerMod.LOGGER.warn("추가 강화 기본값이 바뀌어(판 {} → {}) 설정을 새 값으로 다시 썼습니다. 옛 파일: {}",
                        ConfigDefaults.versionOf(root), DEFAULTS_VERSION, old.getFileName());
                return new ReinforceConfig(steps, maxLevels);
            }

            boolean incomplete = root == null;

            if (root != null && root.has("steps") && root.get("steps").isJsonArray()) {
                List<Step> read = readSteps(root.getAsJsonArray("steps"));
                if (!read.isEmpty()) {
                    steps = read;
                }
            } else {
                incomplete = true;
            }

            // 허용 목록은 적힌 그대로 쓴다 — 기본값과 섞지 않는다(클래스 주석)
            if (root != null && root.has("max_levels") && root.get("max_levels").isJsonObject()) {
                maxLevels = readMaxLevels(root.getAsJsonObject("max_levels"));
            } else {
                incomplete = true;
            }

            if (incomplete) {
                write(path, steps, maxLevels);
                ServerMod.LOGGER.info("추가 강화 설정에 빠진 섹션을 채워 넣었습니다: {}", path);
            }

            StartupLog.add("추가 강화", "인챈트 " + maxLevels.size() + "종 · 단계 " + steps.size() + "개");

        } catch (IOException | RuntimeException e) {
            // 설정이 깨져 있어도 서버는 떠야 하므로 기본값으로 계속 진행한다
            ServerMod.LOGGER.error("추가 강화 설정을 읽지 못해 기본값을 사용합니다: {}", path, e);
        }

        return new ReinforceConfig(steps, maxLevels);
    }

    /** 이상한 값(0개·0레벨·0~100 밖 확률)은 그 단계만 건너뛴다. */
    private static List<Step> readSteps(JsonArray array) {

        List<Step> steps = new ArrayList<>();

        for (JsonElement element : array) {
            try {
                JsonObject object = element.getAsJsonObject();

                Step step = new Step(
                        object.get("hammers").getAsInt(),
                        object.get("levels").getAsInt(),
                        object.get("chance").getAsInt());

                if (step.hammers() < 0 || step.levels() < 0 || step.chance() < 0 || step.chance() > 100) {
                    ServerMod.LOGGER.warn("추가 강화 단계 값이 이상해서 건너뜁니다: {}", element);
                    continue;
                }

                steps.add(step);

            } catch (RuntimeException e) {
                ServerMod.LOGGER.warn("추가 강화 단계를 읽지 못해 건너뜁니다: {}", element);
            }
        }

        return steps;
    }

    private static Map<String, Integer> readMaxLevels(JsonObject object) {

        Map<String, Integer> levels = new LinkedHashMap<>();

        for (String key : object.keySet()) {
            try {
                levels.put(key, object.get(key).getAsInt());
            } catch (RuntimeException e) {
                ServerMod.LOGGER.warn("추가 강화 최대 레벨이 숫자가 아닙니다: max_levels.{}", key);
            }
        }

        return levels;
    }

    private static void write(Path path, List<Step> steps, Map<String, Integer> maxLevels) {

        JsonArray stepArray = new JsonArray();

        for (Step step : steps) {
            JsonObject object = new JsonObject();
            object.addProperty("hammers", step.hammers());
            object.addProperty("levels", step.levels());
            object.addProperty("chance", step.chance());
            stepArray.add(object);
        }

        JsonObject levelObject = new JsonObject();
        maxLevels.forEach(levelObject::addProperty);

        JsonObject root = new JsonObject();
        root.addProperty(ConfigDefaults.KEY, DEFAULTS_VERSION);
        root.add("steps", stepArray);
        root.add("max_levels", levelObject);

        try {
            Files.createDirectories(path.getParent());
            Files.writeString(path, GSON.toJson(root), StandardCharsets.UTF_8);
        } catch (IOException e) {
            ServerMod.LOGGER.error("추가 강화 설정을 저장하지 못했습니다: {}", path, e);
        }
    }
}
