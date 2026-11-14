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
import java.util.EnumMap;
import java.util.Map;

/**
 * NPC 세 명이 설 자리. 레거시는 좌표를 소스에 박아두어서 옮기려면 다시 빌드해야 했다.
 *
 * <pre>
 * {
 *   "shop":  { "x": -136.5, "y": 70.0, "z": 151.5, "yaw": -90.0 },
 *   "quest": { ... },
 *   "plot":  { ... }
 * }
 * </pre>
 */
public final class NpcConfig {

    private static final Gson GSON = new GsonBuilder()
            .setPrettyPrinting()
            .disableHtmlEscaping()
            .create();

    /** 0.8.6 에 잠깐 썼던 대결장 관리인 처음 자리. */
    private static final NpcPosition OLD_PVP_DEFAULT = new NpcPosition(-111.5, 70.0, 165.5, -90.0F);

    /** 월드 이동 주민 처음 자리(11-11, 옛 부지 이동 주민 자리) — 11-13 사용자가 준 자리로 바꿨다. */
    private static final NpcPosition OLD_WORLD_DEFAULT = new NpcPosition(-111.5, 72.0, 158.5, -142.5F);

    private NpcConfig() {
    }

    public static Path path() {
        return FabricLoader.getInstance()
                .getConfigDir()
                .resolve(ServerMod.MOD_ID + "-npc.json");
    }

    /** 파일이 없거나 깨져 있으면 기본 좌표로 돌아간다 — NPC 가 안 서는 것보단 낫다. */
    public static Map<NpcType, NpcPosition> load() {

        Map<NpcType, NpcPosition> positions = new EnumMap<>(NpcType.class);

        for (NpcType type : NpcType.values()) {
            positions.put(type, type.defaultPosition());
        }

        Path path = path();

        if (!Files.exists(path)) {
            save(positions);
            return positions;
        }

        try {
            String json = Files.readString(path, StandardCharsets.UTF_8);
            JsonObject root = GSON.fromJson(json, JsonObject.class);

            if (root == null) {
                return positions;
            }

            for (NpcType type : NpcType.values()) {

                if (!root.has(type.id()) || !root.get(type.id()).isJsonObject()) {
                    continue;
                }

                JsonObject entry = root.getAsJsonObject(type.id());
                NpcPosition stored = new NpcPosition(
                        entry.get("x").getAsDouble(),
                        entry.get("y").getAsDouble(),
                        entry.get("z").getAsDouble(),
                        entry.get("yaw").getAsFloat());

                // 0.8.6 의 대결장 관리인 처음 자리가 적혀 있으면 사용자가 준 자리로(10-14) — 옮긴 적 없는 기본값이다
                if (type == NpcType.PVP && stored.equals(OLD_PVP_DEFAULT)) {
                    continue;
                }
                // 월드 이동 주민도 — 처음 자리가 적혀 있으면 11-13 사용자가 준 자리로
                if (type == NpcType.WORLD && stored.equals(OLD_WORLD_DEFAULT)) {
                    continue;
                }

                positions.put(type, stored);
            }

        } catch (IOException | RuntimeException e) {
            ServerMod.LOGGER.error("NPC 설정을 읽지 못했습니다. 기본 좌표를 씁니다.", e);
        }

        return positions;
    }

    public static void save(Map<NpcType, NpcPosition> positions) {

        JsonObject root = new JsonObject();

        for (NpcType type : NpcType.values()) {

            NpcPosition position = positions.get(type);

            if (position == null) {
                continue;
            }

            JsonObject entry = new JsonObject();

            entry.addProperty("x", position.x());
            entry.addProperty("y", position.y());
            entry.addProperty("z", position.z());
            entry.addProperty("yaw", position.yaw());

            root.add(type.id(), entry);
        }

        try {
            Files.createDirectories(path().getParent());
            Files.writeString(path(), GSON.toJson(root), StandardCharsets.UTF_8);

        } catch (IOException e) {
            ServerMod.LOGGER.error("NPC 설정을 저장하지 못했습니다.", e);
        }
    }
}
