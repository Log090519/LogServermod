package kr.servermod.pass;

import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

/**
 * 시즌패스(겨울) 발도장 — 걷는 방향을 따라 왼발·오른발 번갈아 바닥에 <b>모양</b>이 찍힌다.
 *
 * <p>처음엔 발밑에 색 먼지가 퐁퐁 나는 발자국이었는데, 상점 발자국 부적(5만)과 종류가 같고 얼음 결정 ·
 * 모닥불 불씨는 부적의 눈송이 · 불꽃과 닮아서 겹친다는 말을 듣고 모양 있는 발도장으로 바꿨다(10-05).
 * 10-10 부터는 따로 켜지 않고 <b>발자국 부적</b>의 "시즌패스" 줄에서 고른다(사용자: "시즌패스 발도장은 발자국 부적에 합류").
 * 부적을 산 사람 중에서도 받은 사람만 찍힌다({@code FootstepManager}).
 *
 * <p>모양은 발 하나 기준 점들이다. x 는 오른쪽, z 는 앞(블록 단위). 걷는 방향으로 돌려서 찍는다.
 * 점 하나가 먼지 한 알이라 여섯~여덟 알이면 모양이 읽힌다.
 *
 * <p>{@link #id} 는 DB 에 저장된다. 배포한 뒤로는 바꾸지 말 것.
 */
public enum WinterFootstep implements WinterCosmetic {

    /** 둥근 앞창 + 굽. */
    SNOW_BOOT("snow_boot", "눈 장화 자국", Items.LEATHER_BOOTS, 0xFFFFFF, new double[][]{
            {0, 0.11}, {-0.05, 0.07}, {0.05, 0.07}, {-0.055, 0.01}, {0.055, 0.01},
            {-0.04, -0.11}, {0.04, -0.11}, {0, -0.14}}),

    /** 발바닥 패드 하나 + 발가락 넷. */
    FOX_PAW("fox_paw", "북극여우 발바닥", Items.SWEET_BERRIES, 0xFFB0C8, new double[][]{
            {0, -0.05}, {-0.045, -0.07}, {0.045, -0.07},
            {-0.085, 0.04}, {-0.03, 0.09}, {0.03, 0.09}, {0.085, 0.04}}),

    /** 앞으로 벌어진 발가락 셋. */
    PENGUIN("penguin", "펭귄 발", Items.COD, 0xFF9A2E, new double[][]{
            {0, -0.07}, {-0.035, 0.0}, {-0.075, 0.07}, {0, 0.02}, {0, 0.1}, {0.035, 0.0}, {0.075, 0.07}}),

    /** 둘로 갈라진 굽 — 마주 보는 초승달 두 개. */
    REINDEER("reindeer", "순록 발굽", Items.DEAD_BUSH, 0x8B5A2B, new double[][]{
            {-0.035, 0.07}, {-0.065, 0.0}, {-0.04, -0.07},
            {0.035, 0.07}, {0.065, 0.0}, {0.04, -0.07}});

    /** 왼발·오른발이 몸 가운데서 떨어진 거리. */
    private static final double SIDE = 0.13;

    private final String id;
    private final String displayName;
    private final Item icon;
    private final DustParticleOptions dust;
    private final double[][] shape;

    WinterFootstep(String id, String displayName, Item icon, int color, double[][] shape) {
        this.id = id;
        this.displayName = displayName;
        this.icon = icon;
        this.dust = new DustParticleOptions(color, 0.7f);
        this.shape = shape;
    }

    @Override
    public String id() {
        return id;
    }

    @Override
    public String displayName() {
        return displayName;
    }

    @Override
    public Item icon() {
        return icon;
    }

    /**
     * 발 하나를 찍는다.
     *
     * @param dirX,dirZ 걷는 방향(길이 1)
     * @param left      왼발이면 true
     */
    public void stamp(ServerLevel level, Vec3 feet, double dirX, double dirZ, boolean left) {

        // 오른쪽 = 앞을 시계 방향으로 90도. 마크 좌표에서 앞이 (0, 1) 이면 오른쪽은 (-1, 0)
        double rightX = -dirZ;
        double rightZ = dirX;
        double side = left ? -SIDE : SIDE;
        double y = feet.y + 0.03;

        for (double[] point : shape) {
            double x = (left ? -point[0] : point[0]) + side;
            double z = point[1];
            level.sendParticles(dust, feet.x + rightX * x + dirX * z, y, feet.z + rightZ * x + dirZ * z,
                    1, 0, 0, 0, 0);
        }
    }

    /** 앞으로 걸어가는 네 걸음. */
    @Override
    public void preview(ServerLevel level, Vec3 feet) {
        for (int step = 0; step < 4; step++) {
            stamp(level, feet.add(0, 0, 0.6 + step * 0.45), 0, 1, step % 2 == 0);
        }
    }

    public static WinterFootstep byId(String id) {
        for (WinterFootstep effect : values()) {
            if (effect.id.equals(id)) {
                return effect;
            }
        }
        return null;
    }
}
