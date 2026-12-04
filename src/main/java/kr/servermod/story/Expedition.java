package kr.servermod.story;

import kr.servermod.ServerMod;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.storage.RegionFile;
import net.minecraft.world.level.chunk.storage.RegionStorageInfo;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.dimension.BuiltinDimensionTypes;
import net.minecraft.world.level.levelgen.FlatLevelSource;
import net.minecraft.world.level.levelgen.flat.FlatLayerInfo;
import net.minecraft.world.level.levelgen.flat.FlatLevelGeneratorSettings;
import net.minecraft.world.level.storage.LevelResource;
import xyz.nucleoid.fantasy.Fantasy;
import xyz.nucleoid.fantasy.RuntimeLevelConfig;
import xyz.nucleoid.fantasy.RuntimeLevelHandle;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * 설산 원정 월드(10-28 땅 옮겨 심기, 10-29 판마다 따로 — 사용자 "할거면 이걸 하는게 맞음").
 *
 * <p>땅의 원본은 {@code world/dimensions/log_servermod/story<장 번호>}(11-22 사용자 "장마다 구분할 수 있게 story1, story2" — 그 전엔
 * 프롤로그 {@code prologue} · 1장 {@code expedition}, 켜질 때 {@link #renameOldLands} 가 옮긴다).
 * 1장 설산 {@code story1} 은 설산 후보 01, 시드 2531820822585202914 의 다 만들어진 청크를
 * {@code tools/world/expedition_transplant.py} 로 좌표 그대로 옮긴 것 — 사용자가 고른 자리 (-1683, 286, 1939)). 이 폴더는 읽기만 한다.
 * 판(싱글 = 한 사람, 멀티 = 한 방)을 시작할 때 원본을 {@code exp_<번호>} 로 복사해 Fantasy 로 그 월드를 띄우고, 판이 끝나면 지운다.
 * 스토리 모드는 모험 모드라 땅이 안 바뀌므로 판의 월드는 남길 필요가 없다(진행은 DB) — 다시 들어오면 새로 복사한다.
 *
 * <p>생성기는 빈 하늘이라 옮겨 심은 땅(청크 x -132..-77, z 84..153) 밖은 비어 있고, 그보다 안쪽에 월드 경계를 둔다.
 * 장 파일의 월드 이름 {@code "expedition"}({@link #KEY}) = 그 사람의 판 월드.
 */
public final class Expedition {

    /** 장 파일에서 쓰는 이름 — 진짜 월드가 아니라 "그 사람의 판 월드"(11-22 까지는 1장 원본 땅 폴더 이름이기도 했다). */
    public static final ResourceKey<Level> KEY = ResourceKey.create(Registries.DIMENSION,
            Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "expedition"));

    /**
     * 판의 땅 — 원본 폴더 {@code world/dimensions/log_servermod/<template>} · 월드 경계 · 옮겨 심은 땅 밖(빈 하늘)의 생물 군계.
     * 장마다 다를 수 있다(10-29: 프롤로그는 설산이 아니라 바닷가 마을 — 장 파일 {@code "land"}).
     * monsters = 몬스터가 있나(10-31 프롤로그는 싸움 없음 → false — 그 판 월드만 난이도 평화로움, 게임 규칙은 본 월드 그대로).
     * storyOnly = 몬스터는 이야기 싸움 것만(12-04 5장 — 프롤로그 바다 마을에서 싸움이 있다). 난이도는 본 월드를 따르되 저절로 생기는
     * 몬스터 · 습격대 · 팬텀은 끄고, 원본 땅에 저장돼 있던 몬스터 기록도 뺀다.
     */
    public record Land(String template, double borderX, double borderZ, double borderSize, ResourceKey<Biome> biome, boolean monsters, boolean storyOnly) {
        public Land(String template, double borderX, double borderZ, double borderSize, ResourceKey<Biome> biome, boolean monsters) {
            this(template, borderX, borderZ, borderSize, biome, monsters, false);
        }
    }

    /**
     * 설산 — 경계 640칸 정사각형 x -1980..-1340, z 1560..2200. 큰 설산(고른 자리 바로 북쪽)과 서쪽 설산이 다 들어가고, 바깥으로도
     * 땅이 보인다(북서쪽 모서리만 땅이 끝남). 큰 설산의 북쪽 끝 40칸 정도는 밖이다.
     */
    public static final Land SNOW = new Land("story1", -1660, 1880, 640, Biomes.SNOWY_SLOPES, true);

    /** 옛 원본 땅 폴더 이름 → 새 이름(11-22). 서버에 올린 파일 이름도 이걸 따른다(story1.zip). */
    public static final Map<String, String> OLD_LANDS = Map.of("prologue", "story0", "expedition", "story1");

    private static final String PREFIX = "exp_";
    private static final String[] FOLDERS = {"region", "entities", "poi"};

    private static final Map<Integer, RuntimeLevelHandle> OPEN = new HashMap<>();

    private Expedition() {
    }

    public static ResourceKey<Level> key(int run) {
        return ResourceKey.create(Registries.DIMENSION, Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, PREFIX + run));
    }

    /** 판 월드인지. */
    public static boolean isRun(ResourceKey<Level> key) {
        return runOf(key) >= 0;
    }

    /** 판 월드의 번호, 아니면 -1. */
    public static int runOf(ResourceKey<Level> key) {
        Identifier id = key.identifier();
        if (!id.getNamespace().equals(ServerMod.MOD_ID) || !id.getPath().startsWith(PREFIX)) {
            return -1;
        }
        try {
            return Integer.parseInt(id.getPath().substring(PREFIX.length()));
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    /**
     * 장 파일의 월드(logical)가 이 월드(real)를 가리키는지 — "expedition" 은 판 월드만(원본을 손보려고 연 설산 원본 월드는 아니다 —
     * 거기에 이야기 주민 · 소품이 서면 원본에 저장돼 버린다).
     */
    public static boolean matches(ResourceKey<Level> logical, ResourceKey<Level> real) {
        return logical == KEY ? isRun(real) : logical == real;
    }

    /** 26.2 는 모든 월드가 {@code world/dimensions/<이름공간>/<이름>} 아래. */
    static Path dimensionPath(MinecraftServer server, ResourceKey<Level> key) {
        return server.getWorldPath(LevelResource.ROOT).resolve("dimensions")
                .resolve(key.identifier().getNamespace()).resolve(key.identifier().getPath());
    }

    static Path template(MinecraftServer server, Land land) {
        return lands(server).resolve(land.template());
    }

    /** 원본 땅 폴더들이 있는 곳 — {@code world/dimensions/log_servermod}. */
    public static Path lands(MinecraftServer server) {
        return server.getWorldPath(LevelResource.ROOT).resolve("dimensions").resolve(ServerMod.MOD_ID);
    }

    /**
     * 옛 이름의 원본 땅 폴더를 새 이름으로 옮긴다(서버가 켜질 때 — 11-22 prologue → story0 · expedition → story1).
     * 새 이름 폴더가 이미 있으면 건드리지 않고 알린다(옛 폴더는 지워도 된다). 옮긴 수.
     */
    public static int renameOldLands(MinecraftServer server) {
        return renameOldLands(lands(server), OLD_LANDS);
    }

    public static int renameOldLands(Path base, Map<String, String> names) {
        int moved = 0;
        for (Map.Entry<String, String> each : names.entrySet()) {
            Path old = base.resolve(each.getKey());
            Path now = base.resolve(each.getValue());
            if (!Files.isDirectory(old.resolve("region"))) {
                continue;
            }
            if (Files.exists(now)) {
                ServerMod.LOGGER.warn("원정 원본 땅 — 옛 이름 폴더 {} 와 새 이름 폴더 {} 가 둘 다 있습니다. 새 이름 것을 씁니다(옛 폴더는 지워도 됨)",
                        old, now);
                continue;
            }
            try {
                Files.move(old, now);
                ServerMod.LOGGER.info("원정 원본 땅 폴더 이름을 바꿨습니다: {} → {}", each.getKey(), each.getValue());
                moved++;
            } catch (IOException e) {
                ServerMod.LOGGER.error("원정 원본 땅 폴더 {} 를 {} 로 옮기지 못했습니다", old, now, e);
            }
        }
        return moved;
    }

    /** 설산 원본 땅이 있는지(개발 월드 · 옛 서버에는 없을 수 있다). */
    public static boolean hasTemplate(MinecraftServer server) {
        return hasTemplate(server, SNOW);
    }

    public static boolean hasTemplate(MinecraftServer server, Land land) {
        return Files.isDirectory(template(server, land).resolve("region"));
    }

    /** 판 월드를 띄운다(이미 떠 있으면 그대로). 원본이 없거나 복사가 안 되면 null. */
    public static ServerLevel open(MinecraftServer server, int run, Land land) {
        return open(server, run, land, 0);
    }

    /**
     * nightClock = 그 판은 늘 한밤(장 파일 {@code "night"}, 11-11 사용자 "밤 테마를 고정") — 본 월드 시간을 안 따르고 시계를 그 값에 멈춘다.
     * 0 이면 본 월드 시간 그대로. 자정 18000, 3장 그믐 114000(달 모양도 이 시계를 따른다, 12-03).
     */
    public static ServerLevel open(MinecraftServer server, int run, Land land, int nightClock) {

        RuntimeLevelHandle open = OPEN.get(run);
        if (open != null) {
            return open.asLevel();
        }
        if (!hasTemplate(server, land)) {
            ServerMod.LOGGER.warn("원정 원본 땅이 없습니다: {}", template(server, land));
            return null;
        }

        ResourceKey<Level> key = key(run);
        try {
            Path dir = dimensionPath(server, key);
            deleteTree(dir);
            for (String folder : FOLDERS) {
                Path from = template(server, land).resolve(folder);
                if (Files.isDirectory(from)) {
                    copyTree(from, dir.resolve(folder));
                }
            }
            if (!land.monsters() || land.storyOnly()) {
                int removed = stripMonsters(dir.resolve("entities"), key);
                if (removed > 0) {
                    ServerMod.LOGGER.info("원정 판 {}: 이야기 몬스터만 두는 판이라 복사한 땅에서 몬스터 기록 {}개를 뺌", run, removed);
                }
            }
        } catch (IOException e) {
            ServerMod.LOGGER.error("설산 판 {} 을 복사하지 못했습니다", run, e);
            return null;
        }

        RuntimeLevelConfig config = new RuntimeLevelConfig()
                .setDimensionType(BuiltinDimensionTypes.OVERWORLD)
                .setGenerator(emptySky(server, land.biome()))
                .mirrorOverworldGameState();
        if (!land.monsters()) {
            // 평화로움 — 새로 안 생기고, 원본 땅에 저장돼 있던 몬스터(손볼 때 생긴 좀비 · 드라운드 · 엘더 가디언 등)도 사라진다
            config.setMirrorOverworldDifficulty(false).setDifficulty(Difficulty.PEACEFUL);
        } else if (land.storyOnly()) {
            config.setGameRule(net.minecraft.world.level.gamerules.GameRules.SPAWN_MONSTERS, false)
                    .setGameRule(net.minecraft.world.level.gamerules.GameRules.SPAWN_PATROLS, false)
                    .setGameRule(net.minecraft.world.level.gamerules.GameRules.SPAWN_PHANTOMS, false);
        }
        if (nightClock > 0) {
            config.setMirrorOverworldClocks(false).setClockTime(net.minecraft.world.clock.WorldClocks.OVERWORLD, nightClock, true);
        }
        RuntimeLevelHandle handle = Fantasy.get(server).getOrOpenPersistentLevel(key.identifier(), config);
        OPEN.put(run, handle);

        ServerLevel level = handle.asLevel();
        WorldBorder border = level.getWorldBorder();
        border.setCenter(land.borderX(), land.borderZ());
        border.setSize(land.borderSize());
        ServerMod.LOGGER.info("원정 판 {} 열림 — 땅 {}", run, land.template());
        return level;
    }

    // =========================
    // 원본 땅 손보기(관리자 /원정 땅) — 원본 폴더를 그대로 월드로 띄워 고친다(얼린 바다 · 난파선 · 집 짓기)
    // =========================

    private static final Map<String, RuntimeLevelHandle> EDITING = new HashMap<>();

    /**
     * 원본 땅을 그대로 띄운다 — 여기서 바꾼 건 원본에 저장돼 다음 판부터 나온다. 손보는 동안 새 판이 열리면 반쯤 저장된 원본이 복사될 수
     * 있으니 사람이 없을 때 할 것. 원본 폴더가 없으면 null.
     */
    public static ServerLevel edit(MinecraftServer server, String name) {
        String template = OLD_LANDS.getOrDefault(name, name);
        Land land = template.equals(SNOW.template()) ? SNOW : new Land(template, 0, 0, 0, Biomes.PLAINS, false);
        if (!hasTemplate(server, land)) {
            return null;
        }
        RuntimeLevelHandle handle = EDITING.computeIfAbsent(template, folder -> Fantasy.get(server).getOrOpenPersistentLevel(
                Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, folder), new RuntimeLevelConfig()
                        .setDimensionType(BuiltinDimensionTypes.OVERWORLD)
                        .setGenerator(emptySky(server, land.biome()))
                        .mirrorOverworldGameState()));
        ServerMod.LOGGER.info("원정 원본 땅 {} 를 손보려고 엶", template);
        return handle.asLevel();
    }

    /** 손보던 원본 땅을 저장하고 닫는다(안에 있던 사람은 Fantasy 가 본 월드 스폰으로). 열려 있지 않았으면 false. */
    public static boolean closeEdit(String name) {
        String template = OLD_LANDS.getOrDefault(name, name);
        RuntimeLevelHandle handle = EDITING.remove(template);
        if (handle == null) {
            return false;
        }
        StoryEditMarkers.clear(handle.asLevel());
        handle.unload();
        ServerMod.LOGGER.info("원정 원본 땅 {} 저장하고 닫음", template);
        return true;
    }

    /**
     * 이야기 땅(판 월드 · 손보려고 연 원본)이면 물이 저절로 얼지 않는다(10-30 사용자 "근처 물이 자꾸 얼음으로 변한다") — 언 바다 생물 군계라
     * 하늘이 뚫린 수면이 얼어서, 프롤로그 얼음 구멍이 다시 막혔다. 막는 곳은 {@code BiomeFreezeMixin}.
     */
    public static boolean noFreeze(ResourceKey<Level> key) {
        Identifier id = key.identifier();
        return id.getNamespace().equals(ServerMod.MOD_ID) && (isRun(key) || EDITING.containsKey(id.getPath()));
    }

    public static ServerLevel level(int run) {
        RuntimeLevelHandle handle = OPEN.get(run);
        return handle == null ? null : handle.asLevel();
    }

    /** 판 월드를 닫고 폴더를 지운다(Fantasy 가 다음 틱들에 — 안에 남은 사람은 본 월드로 보낸다). */
    public static void close(int run) {
        RuntimeLevelHandle handle = OPEN.remove(run);
        if (handle != null) {
            // 3장 불화살 비 — 같은 판 번호가 다시 열리면 처음부터 쏘게(12-03)
            StoryVolley.forget(handle.asLevel());
            StoryEye.forget(handle.asLevel());
            StoryCollapse.forget(handle.asLevel());
            StoryBoss.forget(handle.asLevel());
            StoryGlow.forget(handle.asLevel());
        }
        if (handle != null) {
            handle.delete();
            ServerMod.LOGGER.info("설산 판 {} 닫음", run);
        }
    }

    /** 서버를 켤 때 — 지난번에 남은 판 폴더를 지운다(진행은 DB 에 있다). 남은 판 번호 중 가장 큰 것 + 1 을 돌려준다. */
    static int cleanUp(MinecraftServer server) {
        OPEN.clear();
        EDITING.clear();
        Path parent = dimensionPath(server, key(0)).getParent();
        int next = 1;
        if (!Files.isDirectory(parent)) {
            return next;
        }
        try (Stream<Path> dirs = Files.list(parent)) {
            for (Path dir : dirs.toList()) {
                String name = dir.getFileName().toString();
                if (name.startsWith(PREFIX)) {
                    try {
                        next = Math.max(next, Integer.parseInt(name.substring(PREFIX.length())) + 1);
                    } catch (NumberFormatException ignored) {
                    }
                    deleteTree(dir);
                }
            }
        } catch (IOException e) {
            ServerMod.LOGGER.error("남은 설산 판 폴더를 지우지 못했습니다", e);
        }
        return next;
    }

    private static FlatLevelSource emptySky(MinecraftServer server, ResourceKey<Biome> biome) {
        Holder<Biome> outside = server.registryAccess().lookupOrThrow(Registries.BIOME).getOrThrow(biome);
        FlatLevelGeneratorSettings settings = new FlatLevelGeneratorSettings(Optional.empty(), outside, List.of())
                .withBiomeAndLayers(List.of(new FlatLayerInfo(1, Blocks.AIR)), Optional.empty(), outside);
        return new FlatLevelSource(settings);
    }

    /**
     * 평화로운 판 — 복사한 땅의 엔티티 파일에서 평화로움에 있을 수 없는 몬스터(스켈레톤 · 좀비 · 드라운드 · 크리퍼 …)를 미리 뺀다.
     * 원본 땅에는 손볼 때 생긴 몬스터가 저장돼 있어서, 안 빼면 판을 열 때마다 게임이 한 마리씩 "Skipping Entity" 경고를 찍어
     * 서버 기록을 도배했다(11-01 사용자). 원본은 그대로 두고 복사본만 고친다. 갑옷 거치대 · 블록 표시 · 상호작용 상자는 남는다.
     * 뺀 수를 돌려준다.
     */
    static int stripMonsters(Path entities, ResourceKey<Level> key) throws IOException {
        if (!Files.isDirectory(entities)) {
            return 0;
        }
        List<Path> regions;
        try (Stream<Path> files = Files.list(entities)) {
            regions = files.filter(file -> file.getFileName().toString().matches("r\\.-?\\d+\\.-?\\d+\\.mca")).toList();
        }
        int removed = 0;
        for (Path file : regions) {
            String[] parts = file.getFileName().toString().split("\\.");
            int rx = Integer.parseInt(parts[1]);
            int rz = Integer.parseInt(parts[2]);
            try (RegionFile region = new RegionFile(new RegionStorageInfo(key.identifier().toString(), key, "entities"), file, entities, false)) {
                for (int dx = 0; dx < 32; dx++) {
                    for (int dz = 0; dz < 32; dz++) {
                        ChunkPos pos = new ChunkPos(rx * 32 + dx, rz * 32 + dz);
                        if (!region.hasChunk(pos)) {
                            continue;
                        }
                        CompoundTag chunk;
                        try (DataInputStream in = region.getChunkDataInputStream(pos)) {
                            if (in == null) {
                                continue;
                            }
                            chunk = NbtIo.read(in);
                        }
                        ListTag list = chunk.getListOrEmpty("Entities");
                        int before = list.size();
                        for (int i = list.size() - 1; i >= 0; i--) {
                            Identifier id = Identifier.tryParse(list.getCompoundOrEmpty(i).getStringOr("id", ""));
                            EntityType<?> type = id == null ? null : BuiltInRegistries.ENTITY_TYPE.getOptional(id).orElse(null);
                            if (type != null && !type.isAllowedInPeaceful()) {
                                list.remove(i);
                            }
                        }
                        if (list.size() != before) {
                            chunk.put("Entities", list);
                            try (DataOutputStream out = region.getChunkDataOutputStream(pos)) {
                                NbtIo.write(chunk, out);
                            }
                            removed += before - list.size();
                        }
                    }
                }
            }
        }
        return removed;
    }

    private static void copyTree(Path from, Path to) throws IOException {
        try (Stream<Path> files = Files.walk(from)) {
            for (Path file : files.toList()) {
                Path target = to.resolve(from.relativize(file).toString());
                if (Files.isDirectory(file)) {
                    Files.createDirectories(target);
                } else {
                    Files.copy(file, target);
                }
            }
        }
    }

    private static void deleteTree(Path dir) throws IOException {
        if (!Files.exists(dir)) {
            return;
        }
        try (Stream<Path> files = Files.walk(dir)) {
            for (Path file : files.sorted(Comparator.reverseOrder()).toList()) {
                Files.delete(file);
            }
        }
    }
}
