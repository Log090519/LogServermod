package kr.servermod.pass;

import kr.servermod.cosmetic.ModParticles;
import net.minecraft.core.particles.SimpleParticleType;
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
 * <p>10-11 사용자: "돈 주고 쓰기 너무하다 싶을 정도로 퀄리티가 개판" — 먼지 알갱이 6~8개로 모양을 흉내 내던 것을
 * <b>바닥에 납작하게 붙는 발자국 그림</b>({@link ModParticles} 의 FOOTPRINT_*, 그림 {@code tools/footprint/draw.py})으로
 * 바꿨다. 한 발이 그림 한 장이고, 걷는 방향으로 돌아가고, 왼발은 좌우를 뒤집어 그린다. 5초 뒤 옅어지며 사라진다.
 *
 * <p>{@link #id} 는 DB 에 저장된다. 배포한 뒤로는 바꾸지 말 것.
 */
public enum WinterFootstep implements WinterCosmetic {

    /** 두툼한 겨울 장화 밑창 — 둥근 앞코 · 따로 찍힌 굽 · 갈매기 무늬 돌기. */
    SNOW_BOOT("snow_boot", "눈 장화 자국", Items.LEATHER_BOOTS),

    /** 분홍 젤리 — 아래가 오목한 큰 발바닥 + 발가락 넷 + 작은 발톱. */
    FOX_PAW("fox_paw", "북극여우 발바닥", Items.SWEET_BERRIES),

    /** 주황 물갈퀴 — 앞으로 벌어진 발가락 셋 사이에 막, 끝에 검은 발톱. */
    PENGUIN("penguin", "펭귄 발", Items.COD),

    /** 둘로 갈라진 굽 — 마주 보는 반달 둘 + 뒤쪽 며느리발톱. */
    REINDEER("reindeer", "순록 발굽", Items.DEAD_BUSH);

    /** 왼발·오른발이 몸 가운데서 떨어진 거리. */
    private static final double SIDE = 0.13;

    /** 바닥에서 띄우는 높이 — 바닥과 겹쳐 깜박이지 않게. */
    private static final double LIFT = 0.012;

    private final String id;
    private final String displayName;
    private final Item icon;

    WinterFootstep(String id, String displayName, Item icon) {
        this.id = id;
        this.displayName = displayName;
        this.icon = icon;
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

    /** 이 발도장의 그림(파티클 종류). */
    public SimpleParticleType particle() {
        return switch (this) {
            case SNOW_BOOT -> ModParticles.FOOTPRINT_SNOW_BOOT;
            case FOX_PAW -> ModParticles.FOOTPRINT_FOX_PAW;
            case PENGUIN -> ModParticles.FOOTPRINT_PENGUIN;
            case REINDEER -> ModParticles.FOOTPRINT_REINDEER;
        };
    }

    /**
     * 발 하나를 찍는다 — 바닥에 눕는 그림 한 장. 수를 0 으로 보내면 클라이언트에 속도 칸이 그대로 가므로 걷는 방향과
     * 왼발(y 가 -1)을 거기 싣는다({@code client/FootprintParticle}).
     *
     * @param feet      발이 닿은 바닥(사람 위치)
     * @param dirX,dirZ 걷는 방향(길이 1)
     * @param left      왼발이면 true
     */
    public void stamp(ServerLevel level, Vec3 feet, double dirX, double dirZ, boolean left) {

        // 오른쪽 = 앞을 시계 방향으로 90도. 마크 좌표에서 앞이 (0, 1) 이면 오른쪽은 (-1, 0)
        double side = left ? -SIDE : SIDE;
        level.sendParticles(particle(), feet.x - dirZ * side, feet.y + LIFT, feet.z + dirX * side,
                0, dirX, left ? -1 : 1, dirZ, 1);
    }

    /** 앞(남쪽)으로 걸어가는 네 걸음. */
    @Override
    public void preview(ServerLevel level, Vec3 feet) {
        preview(level, feet, 0, 1);
    }

    /** 바라보는 쪽으로 걸어가는 네 걸음 — 발자국 창에서 고를 때. */
    public void preview(ServerLevel level, Vec3 feet, double dirX, double dirZ) {
        for (int step = 0; step < 4; step++) {
            double ahead = 0.8 + step * 0.55;
            stamp(level, feet.add(dirX * ahead, 0, dirZ * ahead), dirX, dirZ, step % 2 == 0);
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
