package kr.servermod.tutorial;

import kr.servermod.ServerMod;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.Vec3;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 튜토리얼 무대(11-04 사용자 "작은 전용 무대") — <b>튜토리얼만 있는 따로 된 월드</b>(아무것도 없는 하늘, 대결장 월드와 같은 짜임 —
 * 차원 파일 {@code dimension/tutorial.json})에 모드가 직접 짓는다. 서쪽(x 0)에서 동쪽으로 정거장 일곱이 길로 이어진다.
 *
 * <pre>
 *   [시작]──[상점]──[퀘스트]──[대장장이]──[단추]──[대결장]──[귀환]      x 0, 16, 32 … 96 · z 0
 *     각 정거장 11 × 11, 주민은 북쪽(z −3)에서 남쪽을 본다. 길 폭 5, 바깥은 보이지 않는 벽.
 *     대장장이 정거장: 서쪽에 마법부여대, 동쪽에 모루.
 * </pre>
 *
 * 주민은 정거장마다 하나 — 태그로 알아보고, 사람이 무대에 있는 동안 {@link #ensureNpcs} 가 빠진 것을 세우고 겹친 것을 치운다
 * (본 마을 주민과 태그가 달라 {@code npc.NpcManager} 와 섞이지 않는다).
 */
public final class TutorialStage {

    public static final ResourceKey<Level> KEY = ResourceKey.create(Registries.DIMENSION,
            Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "tutorial"));

    /** 바닥 높이. 사람은 한 칸 위에 선다. */
    public static final int FLOOR_Y = 64;

    /** 정거장 사이 간격과 정거장 반지름(가운데 빼고) — 11 × 11. */
    static final int GAP = 16;
    private static final int R = 5;
    /** 길 반폭 — 5칸. */
    private static final int PATH_R = 2;
    private static final int WALL_HEIGHT = 3;

    /** 주민이 서는 줄(정거장 가운데에서 북쪽으로). */
    private static final int NPC_DZ = -3;

    public static final String TAG = "log_servermod_tutorial_npc";

    /** 정거장 — 차례대로 동쪽으로. 주민 이름 · 직업 · 바닥 테두리 색. */
    public enum Station {
        START("튜토리얼 안내원", VillagerProfession.LIBRARIAN, Blocks.CONCRETE.pick(DyeColor.LIME)),
        SHOP("상점 주민", VillagerProfession.LIBRARIAN, Blocks.CONCRETE.pick(DyeColor.YELLOW)),
        QUEST("퀘스트 주민", VillagerProfession.LIBRARIAN, Blocks.CONCRETE.pick(DyeColor.LIGHT_BLUE)),
        SMITH("대장장이", VillagerProfession.TOOLSMITH, Blocks.CONCRETE.pick(DyeColor.ORANGE)),
        BUTTONS("시즌패스 안내원", VillagerProfession.CARTOGRAPHER, Blocks.CONCRETE.pick(DyeColor.MAGENTA)),
        PVP("대결장 관리인", VillagerProfession.WEAPONSMITH, Blocks.CONCRETE.pick(DyeColor.RED)),
        EXIT("귀환 안내원", VillagerProfession.CLERIC, Blocks.GOLD_BLOCK);

        final String npcName;
        final ResourceKey<VillagerProfession> profession;
        final Block edge;

        Station(String npcName, ResourceKey<VillagerProfession> profession, Block edge) {
            this.npcName = npcName;
            this.profession = profession;
            this.edge = edge;
        }

        public String npcName() {
            return npcName;
        }

        int cx() {
            return ordinal() * GAP;
        }

        String tag() {
            return TAG + "_" + name().toLowerCase();
        }
    }

    private static final BlockState FLOOR = Blocks.SMOOTH_STONE.defaultBlockState();
    private static final BlockState PATH = Blocks.POLISHED_ANDESITE.defaultBlockState();
    private static final BlockState PATH_EDGE = Blocks.STONE_BRICKS.defaultBlockState();
    private static final BlockState LIGHT = Blocks.SEA_LANTERN.defaultBlockState();
    private static final BlockState MARK = Blocks.CHISELED_STONE_BRICKS.defaultBlockState();
    private static final BlockState WALL = Blocks.BARRIER.defaultBlockState();

    private TutorialStage() {
    }

    public static boolean inWorld(Level level) {
        return level.dimension() == KEY;
    }

    /** 처음 서는 자리 — 시작 정거장 가운데 조금 남쪽, 안내원(북쪽)을 본다. */
    public static Vec3 startSpot() {
        return new Vec3(Station.START.cx() + 0.5, FLOOR_Y + 1, 2.5);
    }

    public static float startYaw() {
        return 180.0F;
    }

    /** 정거장 가운데(떨어졌을 때 돌려놓는 자리). */
    public static Vec3 stationSpot(Station station) {
        return new Vec3(station.cx() + 0.5, FLOOR_Y + 1, 2.5);
    }

    /** 대장장이 정거장의 마법부여대 · 모루. */
    public static BlockPos enchantingTable() {
        return new BlockPos(Station.SMITH.cx() - 3, FLOOR_Y + 1, NPC_DZ);
    }

    public static BlockPos anvil() {
        return new BlockPos(Station.SMITH.cx() + 3, FLOOR_Y + 1, NPC_DZ);
    }

    // =========================
    // 짓기
    // =========================

    /** 지었는지 — 시작 정거장 가운데 표시 블록과 마지막 정거장 테두리. 모양을 바꾸면 여기 블록도 바꿔 다시 짓게 한다. */
    public static boolean built(ServerLevel level) {
        Station last = Station.values()[Station.values().length - 1];
        return level.getBlockState(new BlockPos(0, FLOOR_Y, 0)).is(Blocks.CHISELED_STONE_BRICKS)
                && level.getBlockState(new BlockPos(last.cx() + R, FLOOR_Y, R)).is(last.edge)
                && level.getBlockState(anvil()).is(Blocks.ANVIL);
    }

    /** 무대를 짓는다 — 먼저 둘레를 비우고 덮는다(모양이 바뀌어도 옛 것이 안 남게). 서버가 뜰 때 한 번 · {@code /튜토리얼무대 다시짓기}. */
    public static void build(ServerLevel level) {

        long started = System.currentTimeMillis();
        int flags = Block.UPDATE_CLIENTS;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        Station[] stations = Station.values();
        int minX = -R - 2;
        int maxX = stations[stations.length - 1].cx() + R + 2;

        for (int x = minX; x <= maxX; x++) {
            for (int z = -R - 2; z <= R + 2; z++) {
                for (int y = FLOOR_Y; y <= FLOOR_Y + WALL_HEIGHT + 3; y++) {
                    level.setBlock(pos.set(x, y, z), Blocks.AIR.defaultBlockState(), flags);
                }
            }
        }

        Set<Long> floor = new HashSet<>();

        for (Station station : stations) {
            int cx = station.cx();
            for (int dx = -R; dx <= R; dx++) {
                for (int dz = -R; dz <= R; dz++) {
                    BlockState state = Math.abs(dx) == R || Math.abs(dz) == R ? station.edge.defaultBlockState()
                            : Math.abs(dx) == R - 1 && Math.abs(dz) == R - 1 ? LIGHT
                            : station == Station.START && dx == 0 && dz == 0 ? MARK : FLOOR;
                    level.setBlock(pos.set(cx + dx, FLOOR_Y, dz), state, flags);
                    floor.add(BlockPos.asLong(cx + dx, 0, dz));
                }
            }
            // 다음 정거장까지 길
            if (station.ordinal() < stations.length - 1) {
                for (int x = cx + R + 1; x < cx + GAP - R; x++) {
                    for (int dz = -PATH_R; dz <= PATH_R; dz++) {
                        BlockState state = Math.abs(dz) == PATH_R ? PATH_EDGE : x % 4 == 0 && dz == 0 ? LIGHT : PATH;
                        level.setBlock(pos.set(x, FLOOR_Y, dz), state, flags);
                        floor.add(BlockPos.asLong(x, 0, dz));
                    }
                }
            }
        }

        // 떨어지지 않게 — 바닥 둘레 바로 바깥에 보이지 않는 벽
        for (long each : floor) {
            int x = BlockPos.getX(each);
            int z = BlockPos.getZ(each);
            for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {1, -1}, {-1, 1}, {-1, -1}}) {
                if (!floor.contains(BlockPos.asLong(x + d[0], 0, z + d[1]))) {
                    for (int y = 0; y <= WALL_HEIGHT; y++) {
                        level.setBlock(pos.set(x + d[0], FLOOR_Y + y, z + d[1]), WALL, flags);
                    }
                }
            }
        }

        level.setBlock(enchantingTable(), Blocks.ENCHANTING_TABLE.defaultBlockState(), flags);
        level.setBlock(anvil(), Blocks.ANVIL.defaultBlockState(), flags);

        ServerMod.LOGGER.info("튜토리얼 무대를 지었습니다 — 정거장 {}개, {}ms", stations.length, System.currentTimeMillis() - started);
    }

    // =========================
    // 주민
    // =========================

    /**
     * 정거장 주민이 하나씩 제자리에 있게 — 빠졌으면 세우고, 겹치면 치운다. 사람이 무대에 있을 때 부른다.
     * 엔티티가 다 올라온 청크(엔티티가 도는 청크)에서만 센다 — 청크만 열리고 엔티티가 아직이면 "없다"고 보고 또 세워 겹쳤다(11-04 시험).
     */
    public static void ensureNpcs(ServerLevel level) {

        List<? extends Villager> all = level.getEntities(EntityTypeTest.forClass(Villager.class),
                villager -> villager.entityTags().contains(TAG));

        for (Station station : Station.values()) {
            List<? extends Villager> mine = all.stream().filter(villager -> villager.entityTags().contains(station.tag())).toList();
            BlockPos at = BlockPos.containing(npcSpot(station));
            if (!level.isPositionEntityTicking(at)) {
                continue;
            }
            if (mine.isEmpty()) {
                spawn(level, station);
            }
            for (int i = 1; i < mine.size(); i++) {
                mine.get(i).discard();
            }
        }
    }

    /** 이 주민이 어느 정거장 것인지. 튜토리얼 주민이 아니면 null. */
    public static Station stationOf(Villager villager) {
        if (!villager.entityTags().contains(TAG)) {
            return null;
        }
        for (Station station : Station.values()) {
            if (villager.entityTags().contains(station.tag())) {
                return station;
            }
        }
        return null;
    }

    private static Vec3 npcSpot(Station station) {
        return new Vec3(station.cx() + 0.5, FLOOR_Y + 1, NPC_DZ + 0.5);
    }

    private static void spawn(ServerLevel level, Station station) {

        Villager villager = EntityTypes.VILLAGER.create(level, EntitySpawnReason.COMMAND);

        if (villager == null) {
            return;
        }

        Vec3 at = npcSpot(station);
        villager.snapTo(at.x, at.y, at.z, 0.0F, 0.0F);
        villager.setYHeadRot(0.0F);
        villager.setVillagerData(villager.getVillagerData().withProfession(level.registryAccess(), station.profession));
        villager.setVillagerDataFinalized(true);
        villager.setNoAi(true);
        villager.setInvulnerable(true);
        villager.setSilent(true);
        villager.setPersistenceRequired();
        villager.setCustomName(Component.literal(station.npcName).withStyle(ChatFormatting.GOLD));
        villager.setCustomNameVisible(true);
        villager.addTag(TAG);
        villager.addTag(station.tag());
        level.addFreshEntity(villager);
    }
}
