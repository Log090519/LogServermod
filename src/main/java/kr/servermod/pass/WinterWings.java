package kr.servermod.pass;

import net.minecraft.core.particles.DustColorTransitionOptions;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

/**
 * 시즌패스(겨울) 등 날개 — 먼지 알갱이로 그린 날개가 등 뒤에 펼쳐져 천천히 퍼덕인다. 상점에 없는
 * 종류다(10-05 사용자 요청). 등 뒤라 1인칭 시야를 가리지 않는다.
 *
 * <p>날개 하나는 {@link #OUTLINE} 점들이다. u 는 등뼈에서 바깥쪽, v 는 어깨에서 위(블록 단위).
 * 몸이 향한 쪽(yBodyRot)으로 돌리고, 등 뒤로 살짝 젖힌 각도에 퍼덕임을 더한다.
 *
 * <p>{@link #id} 는 DB 에 저장된다. 배포한 뒤로는 바꾸지 말 것.
 */
public enum WinterWings implements WinterCosmetic {

    /** 하얀 날개, 끝이 연하늘. "눈꽃"이 오라·바람개비·왕관에 이미 있어 이름만 서리로. */
    FROST("frost", "서리 날개", Items.POWDER_SNOW_BUCKET) {
        @Override
        ParticleOptions dust(int index, boolean edge) {
            return new DustParticleOptions(edge ? 0xBFE6FF : 0xFFFFFF, 0.9f);
        }
    },

    /** 흰 깃털에 군데군데 짙은 얼룩. */
    OWL("owl", "흰올빼미 날개", Items.FEATHER) {
        @Override
        ParticleOptions dust(int index, boolean edge) {
            return new DustParticleOptions(index % 3 == 1 ? 0x4A4A4A : 0xF5F5F0, 0.9f);
        }
    },

    /** 맑은 하늘색에서 짙은 파랑으로 녹아드는 얼음. */
    ICE("ice", "얼음 날개", Items.BLUE_ICE) {
        @Override
        ParticleOptions dust(int index, boolean edge) {
            return new DustColorTransitionOptions(0xA8F0FF, 0x3F8CFF, 0.9f);
        }
    },

    /** 짙은 남색 바탕에 노란 별이 박혔다. */
    NIGHT_SKY("night_sky", "밤하늘 날개", Items.LAPIS_LAZULI) {
        @Override
        ParticleOptions dust(int index, boolean edge) {
            return index % 4 == 2 ? new DustParticleOptions(0xFFF2A0, 0.7f) : new DustParticleOptions(0x24306A, 1.0f);
        }
    };

    /** 날개 하나의 테두리(바깥 → 안) 와 안쪽 깃 몇 점. 앞의 {@link #EDGE_POINTS} 개가 테두리다. */
    private static final double[][] OUTLINE = {
            {0.15, 0.15}, {0.32, 0.38}, {0.52, 0.55}, {0.74, 0.62}, {0.92, 0.52}, {0.98, 0.32},
            {0.88, 0.12}, {0.76, -0.08}, {0.6, -0.26}, {0.42, -0.38}, {0.26, -0.3},
            {0.35, 0.12}, {0.55, 0.28}, {0.72, 0.3}, {0.5, 0.0}, {0.66, 0.08}, {0.4, -0.15}};

    private static final int EDGE_POINTS = 11;

    /** 등 뒤로 젖힌 기본 각도와 퍼덕이는 폭(라디안). */
    private static final float BASE_ANGLE = 0.45f;
    private static final float FLAP = 0.18f;

    private final String id;
    private final String displayName;
    private final Item icon;

    WinterWings(String id, String displayName, Item icon) {
        this.id = id;
        this.displayName = displayName;
        this.icon = icon;
    }

    abstract ParticleOptions dust(int index, boolean edge);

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
     * 날개 한 번 그리기.
     *
     * @param bodyYaw  몸이 향한 각도(도) — 머리가 아니라 몸을 따라야 고개를 돌려도 날개가 등에 붙어 있다
     * @param shoulder 발에서 어깨까지 높이 — 웅크리면 낮아진다
     * @param age      퍼덕임 박자
     */
    void draw(ServerLevel level, Vec3 feet, float bodyYaw, double shoulder, int age) {

        float yaw = bodyYaw * Mth.DEG_TO_RAD;
        double forwardX = -Mth.sin(yaw);
        double forwardZ = Mth.cos(yaw);
        double rightX = -forwardZ;
        double rightZ = forwardX;

        // 등뼈 자리 — 몸 가운데에서 등 뒤로 0.25
        double baseX = feet.x - forwardX * 0.25;
        double baseY = feet.y + shoulder;
        double baseZ = feet.z - forwardZ * 0.25;

        float angle = BASE_ANGLE + Mth.sin(age * 0.35f) * FLAP;
        double out = Mth.cos(angle);
        double back = Mth.sin(angle);

        for (int side = -1; side <= 1; side += 2) {
            for (int i = 0; i < OUTLINE.length; i++) {

                double u = OUTLINE[i][0];
                double v = OUTLINE[i][1];

                // 바깥쪽으로 u·cos, 등 뒤로 u·sin — 날개가 뒤로 젖혀진 채 펼쳐진다
                double x = baseX + rightX * side * u * out - forwardX * u * back;
                double z = baseZ + rightZ * side * u * out - forwardZ * u * back;

                level.sendParticles(dust(i, i < EDGE_POINTS), x, baseY + v, z, 1, 0, 0, 0, 0);
            }
        }
    }

    /** 남쪽을 보고 선 모습으로 한 번. 설정 창에서는 {@link WinterCosmetics#preview} 가 몸 방향을 넘긴다. */
    @Override
    public void preview(ServerLevel level, Vec3 feet) {
        draw(level, feet, 0, 1.35, 0);
    }

    public static WinterWings byId(String id) {
        for (WinterWings wings : values()) {
            if (wings.id.equals(id)) {
                return wings;
            }
        }
        return null;
    }
}
