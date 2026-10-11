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

/**
 * 시즌패스 발도장 한 걸음 — 상점 발자국(하트 · 음표 …)처럼 발목에서 발자국 그림이 하나 톡 피어올라 사라진다.
 *
 * <p>10-11 사용자: 먼지 알갱이 발도장은 "돈 주고 쓰기 너무하다 싶을 정도로 퀄리티가 개판" → 바닥에 눕혀 찍는 그림으로
 * 바꿨더니 "그렇게가 아니라 상점에서 쓸 수 있는 거처럼" — 그래서 바닐라 하트 파티클과 같은 움직임(위로 떠오르며 느려짐,
 * 1초 남짓)에 그림만 발자국(그림 {@code tools/footprint/draw.py})이다. 왼발 · 오른발 자리에 번갈아 나오고 왼발은 좌우를
 * 뒤집어 그린다 — 서버가 수를 0 으로 보내 y 속도의 부호로 알린다({@code WinterFootstep#stamp}).
 */
public class FootprintParticle extends SingleQuadParticle {

    /** 피어날 때 작게 시작해 커지는 시간(틱). */
    private static final int POP = 3;
    /** 끝에서 옅어지는 시간. */
    private static final int FADE = 6;

    /** 미리보기·진짜 접속 시험이 센다({@link DevPreview}). */
    static int spawned;
    static int spawnedLeft;

    private final boolean left;
    private final float size;

    private FootprintParticle(ClientLevel level, double x, double y, double z, double side,
                              TextureAtlasSprite sprite, float size) {

        super(level, x, y, z, sprite);

        // 바닐라 하트처럼 — 위로 톡 떠올라 점점 느려진다(HeartParticle: 위로 0.1, 마찰 0.86, 16틱)
        this.xd = (random.nextDouble() - 0.5) * 0.01;
        this.zd = (random.nextDouble() - 0.5) * 0.01;
        this.yd = 0.08 + random.nextDouble() * 0.02;
        this.friction = 0.86f;
        this.gravity = 0;
        this.hasPhysics = false;
        this.speedUpWhenYMotionIsBlocked = true;
        this.lifetime = 20 + random.nextInt(6);
        this.size = size;
        this.quadSize = size;
        this.left = side < 0;
        setAlpha(0);

        spawned++;
        if (left) {
            spawnedLeft++;
        }
    }

    @Override
    public void extract(QuadParticleRenderState state, Camera camera, float partialTick) {

        float t = age + partialTick;
        float popped = Math.min(1f, t / POP);
        alpha = Math.max(0f, Math.min(1f, Math.min(t / 2f, (lifetime - t) / FADE)));
        quadSize = size * (0.6f + 0.4f * popped);

        super.extract(state, camera, partialTick);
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
            return new FootprintParticle(level, x, y, z, yd, sprites.get(random), size);
        }
    }
}
