package kr.servermod.client;

import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.renderer.state.level.QuadParticleRenderState;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.util.RandomSource;
import org.joml.Quaternionf;

/**
 * 시즌패스 발도장 한 발 — 바닥에 납작하게 붙는 발자국 그림(10-11 사용자: "돈 주고 쓰기 너무하다 싶을 정도로 퀄리티가
 * 개판" — 먼지 알갱이 6~8개로 모양을 흉내 내던 것을 바꿨다). 그림은 {@code tools/footprint/draw.py}(앞이 위, 오른발).
 *
 * <p>서버가 수를 0 으로 보내면 속도 칸이 그대로 오므로, 거기에 걷는 방향(x · z)과 왼발(y 가 음수)을 싣는다
 * ({@code WinterFootstep#stamp}). 바닥에 눕혀 걷는 방향으로 돌리고, 왼발은 좌우를 뒤집어 그린다. 처음 몇 틱은 살짝 크게
 * 눌렸다가 자리 잡고, 마지막 1.5초 동안 옅어지며 사라진다.
 */
public class FootprintParticle extends SingleQuadParticle {

    /** 남아 있는 시간(틱) — 5초. */
    private static final int LIFETIME = 100;
    /** 끝에서 옅어지는 시간. */
    private static final int FADE = 30;
    /** 처음 찍힐 때 크게 눌렸다 자리 잡는 시간. */
    private static final int PRESS = 3;

    /** 미리보기·진짜 접속 시험이 센다({@link DevPreview}). */
    static int spawned;
    static int spawnedLeft;

    private final float yaw;
    private final boolean left;
    private final float size;

    private FootprintParticle(ClientLevel level, double x, double y, double z, double dirX, double side, double dirZ,
                              TextureAtlasSprite sprite, float size) {

        super(level, x, y, z, sprite);

        this.xd = 0;
        this.yd = 0;
        this.zd = 0;
        this.gravity = 0;
        this.hasPhysics = false;
        this.lifetime = LIFETIME;
        this.size = size;
        this.quadSize = size;
        this.left = side < 0;
        // 그림의 위(앞)가 걷는 방향을 보게
        this.yaw = (float) Math.atan2(-dirX, -dirZ);
        setAlpha(0);

        spawned++;
        if (left) {
            spawnedLeft++;
        }
    }

    @Override
    public void tick() {
        xo = x;
        yo = y;
        zo = z;
        if (age++ >= lifetime) {
            remove();
        }
    }

    @Override
    public void extract(QuadParticleRenderState state, Camera camera, float partialTick) {

        float t = age + partialTick;
        float pressed = Math.min(1f, t / PRESS);
        float fading = Math.min(1f, (lifetime - t) / FADE);
        alpha = Math.max(0f, Math.min(pressed, fading));
        quadSize = size * (1f + 0.2f * (1f - pressed));

        // 세워진 네모를 앞으로 눕힌 뒤(그림의 위가 북쪽) 걷는 방향으로 돌린다
        Quaternionf rotation = new Quaternionf().rotateY(yaw).rotateX((float) (-Math.PI / 2));
        extractRotatedQuad(state, camera, rotation, partialTick);
    }

    @Override
    protected float getU0() {
        return left ? sprite.getU1() : sprite.getU0();
    }

    @Override
    protected float getU1() {
        return left ? sprite.getU0() : sprite.getU1();
    }

    @Override
    protected Layer getLayer() {
        return Layer.TRANSLUCENT;
    }

    /** 발도장 종류마다 하나 — 그림과 크기(반 너비, 블록)만 다르다. */
    public static final class Provider implements ParticleProvider<SimpleParticleType> {

        private final SpriteSet sprites;
        private final float size;

        public Provider(SpriteSet sprites, float size) {
            this.sprites = sprites;
            this.size = size;
        }

        @Override
        public Particle createParticle(SimpleParticleType type, ClientLevel level, double x, double y, double z,
                                       double xd, double yd, double zd, RandomSource random) {
            return new FootprintParticle(level, x, y, z, xd, yd, zd, sprites.get(random), size);
        }
    }
}
