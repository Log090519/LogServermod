package kr.servermod.npc;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import kr.servermod.ServerMod;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * NPC 말고 따로 서는 것들의 자리 — 떠돌이 상인, 잎 순위판. 설정 파일이라 오픈 날 DB 를 새로 만들어도 남는다.
 *
 * <pre>
 * {
 *   "trader":     { "x": -100.5, "y": 70.0, "z": 115.5, "yaw": 85.0 },
 *   "leaf_board": { ... }
 * }
 * </pre>
 *
 * 파일에 없으면 코드에 적힌 기본 자리(사용자가 정해 준 좌표)를 쓴다. 관리자 명령으로 옮기면 여기 적힌다.
 */
public final class PlaceConfig {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private PlaceConfig() {
    }

    private static Path path() {
        return FabricLoader.getInstance().getConfigDir().resolve(ServerMod.MOD_ID + "-places.json");
    }

    public static NpcPosition get(String key, NpcPosition fallback) {

        JsonObject root = read();

        if (root == null || !root.has(key) || !root.get(key).isJsonObject()) {
            return fallback;
        }

        try {
            JsonObject at = root.getAsJsonObject(key);
            return new NpcPosition(at.get("x").getAsDouble(), at.get("y").getAsDouble(),
                    at.get("z").getAsDouble(), at.get("yaw").getAsFloat());
        } catch (RuntimeException e) {
            ServerMod.LOGGER.error("{} 자리를 읽지 못했습니다. 기본 자리를 씁니다.", key, e);
            return fallback;
        }
    }

    public static void set(String key, NpcPosition at) {

        JsonObject entry = new JsonObject();
        entry.addProperty("x", at.x());
        entry.addProperty("y", at.y());
        entry.addProperty("z", at.z());
        entry.addProperty("yaw", at.yaw());

        JsonObject root = read();

        if (root == null) {
            root = new JsonObject();
        }

        root.add(key, entry);
        write(root, key);
    }

    /** 자리 말고 숫자 하나(순위판 크기 등). 없거나 깨졌으면 기본값. */
    public static double number(String key, double fallback) {

        JsonObject root = read();

        try {
            return root != null && root.has(key) ? root.get(key).getAsDouble() : fallback;
        } catch (RuntimeException e) {
            return fallback;
        }
    }

    public static void setNumber(String key, double value) {

        JsonObject root = read();

        if (root == null) {
            root = new JsonObject();
        }

        root.addProperty(key, value);
        write(root, key);
    }

    private static void write(JsonObject root, String key) {
        try {
            Files.writeString(path(), GSON.toJson(root), StandardCharsets.UTF_8);
        } catch (IOException e) {
            ServerMod.LOGGER.error("{} 을(를) 저장하지 못했습니다.", key, e);
        }
    }

    private static JsonObject read() {

        Path path = path();

        if (!Files.exists(path)) {
            return null;
        }

        try {
            return GSON.fromJson(Files.readString(path, StandardCharsets.UTF_8), JsonObject.class);
        } catch (IOException | RuntimeException e) {
            ServerMod.LOGGER.error("자리 설정 파일을 읽지 못했습니다.", e);
            return null;
        }
    }
}
