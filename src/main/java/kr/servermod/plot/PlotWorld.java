package kr.servermod.plot;

import kr.servermod.ServerMod;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.entity.projectile.hurtingprojectile.AbstractHurtingProjectile;
import net.minecraft.world.entity.vehicle.minecart.MinecartTNT;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * 시즌패스 전용 부지 월드(1.5.0, 11-05 사용자 "시즌패스 구입자에게만 전용 부지") — 본 월드와 따로 된 평지 월드 하나(차원 파일
 * {@code dimension/plots.json}, 잔디 평지 · 생물 군계 the_void 라 몹이 저절로 안 생긴다)를 100 × 100 칸으로 나눠 준다.
 *
 * <pre>
 *   부지 번호 n → 서쪽 끝 x = (n % 32) × 200, 북쪽 끝 z = (n / 32) × 200. 한 변 100, 부지 사이 100 칸은 빈 땅(누구 것도 아님).
 *   부지 둘레 바로 바깥 땅에 돌벽돌 테두리. 북서쪽 모서리 안쪽에 「부지 나가기」 주민 — 우클릭하면 바로 원래 자리로.
 * </pre>
 *
 * 높이는 바닥(y −61 잔디) 위로 월드 끝까지. 모양 숫자와 판정만 여기, 들어가기 · 맡기기 · 막기는 {@link PlotManager}.
 */
public final class PlotWorld {

    public static final ResourceKey<Level> KEY = ResourceKey.create(Registries.DIMENSION,
            Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "plots"));

    /** 한 변. */
    public static final int SIZE = 100;
    /** 부지 하나가 차지하는 간격(부지 100 + 빈 땅 100). */
    static final int STEP = 200;
    static final int COLUMNS = 32;

    /** 잔디 높이 — 평지 층(기반암 1 · 흙 2 · 잔디 1)이 y −64 부터라. 사람은 한 칸 위에 선다. */
    public static final int GROUND_Y = -61;

    public static final String NPC_TAG = "log_servermod_plot_exit";
    public static final String NPC_NAME = "부지 나가기";

    private PlotWorld() {
    }

    public static boolean inWorld(Level level) {
        return level != null && level.dimension() == KEY;
    }

    public static int minX(int index) {
        return (index % COLUMNS) * STEP;
    }

    public static int minZ(int index) {
        return (index / COLUMNS) * STEP;
    }

    /** 그 부지 안인지(높이는 보지 않는다). */
    public static boolean inside(int index, double x, double z) {
        int x0 = minX(index);
        int z0 = minZ(index);
        return x >= x0 && x < x0 + SIZE && z >= z0 && z < z0 + SIZE;
    }

    /** 이 칸이 몇 번 부지인지 — 부지 사이 빈 땅이나 밖이면 −1. */
    public static int indexAt(int x, int z) {
        if (x < 0 || z < 0) {
            return -1;
        }
        int column = x / STEP;
        int row = z / STEP;
        if (column >= COLUMNS || x - column * STEP >= SIZE || z - row * STEP >= SIZE) {
            return -1;
        }
        return row * COLUMNS + column;
    }

    /** 처음 들어오는 자리 · 손님이 서는 자리 — 부지 가운데. */
    public static Vec3 spawn(int index) {
        return new Vec3(minX(index) + SIZE / 2.0 + 0.5, GROUND_Y + 1, minZ(index) + SIZE / 2.0 + 0.5);
    }

    /**
     * 손님 · 쓰러진 사람이 서는 자리 — 부지 가운데, 주인이 지은 것이 있으면 그 위. 가운데 바닥에 그대로 세우면 바닥을 깐 부지에선
     * 블록 속에 낀다(손님은 못 부순다).
     */
    public static Vec3 safeSpawn(ServerLevel level, int index) {
        Vec3 center = spawn(index);
        BlockPos at = BlockPos.containing(center);
        level.getChunk(at);
        return new Vec3(center.x, Math.max(GROUND_Y + 1, level.getHeight(Heightmap.Types.MOTION_BLOCKING, at.getX(), at.getZ())), center.z);
    }

    /** 부지 안쪽으로 당긴 자리(경계를 넘었을 때) — 높이는 그대로, 월드 바닥 아래면 땅 위로. */
    static Vec3 clampInside(int index, Vec3 at) {
        double x = Math.max(minX(index) + 0.5, Math.min(minX(index) + SIZE - 0.5, at.x));
        double z = Math.max(minZ(index) + 0.5, Math.min(minZ(index) + SIZE - 0.5, at.z));
        double y = at.y < GROUND_Y - 2 ? GROUND_Y + 1 : at.y;
        return new Vec3(x, y, z);
    }

    static Vec3 npcSpot(int index) {
        return new Vec3(minX(index) + 1.5, GROUND_Y + 1, minZ(index) + 1.5);
    }

    /**
     * 부지에 있으면 안 되는 것 — 몹(우리 「부지 나가기」 주민 빼고: 스폰 알 · 골렘 · 위더 · 번식 · 발사기) · 불붙은 TNT · TNT 광산 수레 ·
     * 엔드 수정 · 번개 · 화염구류(위더 해골 · 화염구). 건축 전용이라 서버를 무겁게 하거나 터뜨리는 것을 안 들인다({@code mixin/PlotEntityMixin}).
     */
    public static boolean denied(Entity entity) {
        if (entity instanceof Mob) {
            return !entity.entityTags().contains(NPC_TAG);
        }
        return entity instanceof PrimedTnt || entity instanceof MinecartTNT || entity instanceof EndCrystal
                || entity instanceof LightningBolt || entity instanceof AbstractHurtingProjectile;
    }

    // =========================
    // 짓기
    // =========================

    /** 처음 쓰는 부지면 둘레 테두리를 깐다(이미 있으면 그대로). */
    static void prepare(ServerLevel level, int index) {

        int x0 = minX(index);
        int z0 = minZ(index);

        if (level.getBlockState(new BlockPos(x0 - 1, GROUND_Y, z0 - 1)).is(Blocks.STONE_BRICKS)) {
            return;
        }

        for (int i = -1; i <= SIZE; i++) {
            level.setBlock(new BlockPos(x0 + i, GROUND_Y, z0 - 1), Blocks.STONE_BRICKS.defaultBlockState(), 2);
            level.setBlock(new BlockPos(x0 + i, GROUND_Y, z0 + SIZE), Blocks.STONE_BRICKS.defaultBlockState(), 2);
            level.setBlock(new BlockPos(x0 - 1, GROUND_Y, z0 + i), Blocks.STONE_BRICKS.defaultBlockState(), 2);
            level.setBlock(new BlockPos(x0 + SIZE, GROUND_Y, z0 + i), Blocks.STONE_BRICKS.defaultBlockState(), 2);
        }
    }

    /** 「부지 나가기」 주민 — 없으면 세우고, 겹쳤으면 하나만 남긴다. 청크가 안 열려 있으면 그대로. */
    static void ensureNpc(ServerLevel level, int index) {

        Vec3 at = npcSpot(index);
        if (!level.isPositionEntityTicking(BlockPos.containing(at))) {
            return;
        }

        String mine = NPC_TAG + "_" + index;
        List<? extends Villager> found = level.getEntities(EntityTypeTest.forClass(Villager.class),
                villager -> villager.entityTags().contains(mine));

        for (int i = 1; i < found.size(); i++) {
            found.get(i).discard();
        }
        if (!found.isEmpty()) {
            return;
        }

        Villager villager = EntityTypes.VILLAGER.create(level, EntitySpawnReason.COMMAND);
        if (villager == null) {
            return;
        }
        villager.snapTo(at.x, at.y, at.z, -45.0F, 0.0F);
        villager.setYHeadRot(-45.0F);
        villager.setVillagerData(villager.getVillagerData().withProfession(level.registryAccess(), VillagerProfession.CLERIC));
        villager.setVillagerDataFinalized(true);
        villager.setNoAi(true);
        villager.setInvulnerable(true);
        villager.setSilent(true);
        villager.setPersistenceRequired();
        villager.setCustomName(Component.literal(NPC_NAME).withStyle(ChatFormatting.GOLD));
        villager.setCustomNameVisible(true);
        villager.addTag(NPC_TAG);
        villager.addTag(mine);
        level.addFreshEntity(villager);
    }

    /** 「부지 나가기」 주민인지. */
    public static boolean isExitNpc(Entity entity) {
        return entity instanceof Villager && entity.entityTags().contains(NPC_TAG);
    }
}
