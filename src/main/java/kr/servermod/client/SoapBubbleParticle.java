package kr.servermod.client;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.util.RandomSource;

/**
 * 공중을 떠다니는 비눗방울. 비눗방울 막대로 분다.
 *
 * <p>그림은 바닐라 bubble 을 빌리고(particles/soap_bubble.json), 방울마다 연한 분홍·하늘·연두로
 * 살짝 물들여 무지갯빛처럼 보이게 한다. 처음 밀어준 방향으로 날아가다 느려지며 천천히
 * 떠오르고, 좌우로 살랑거리다 3~6초 뒤나 무언가에 닿으면 톡 터진다(바닐라 bubble_pop).
 */
public class SoapBubbleParticle extends SingleQuadParticle {

    /** 연한 무지갯빛. 흰색에 가까워야 비눗방울답다. */
    private static final float[][] TINTS = {
            {1.00f, 0.86f, 0.94f},
            {0.86f, 0.94f, 1.00f},
            {0.90f, 1.00f, 0.90f},
            {1.00f, 0.97f, 0.84f},
            {0.93f, 0.88f, 1.00f},
    };

    private final float phase;

    private SoapBubbleParticle(ClientLevel level, double x, double y, double z,
                               double xd, double yd, double zd, TextureAtlasSprite sprite) {

        super(level, x, y, z, sprite);

        this.xd = xd;
        this.yd = yd;
        this.zd = zd;

        // 바닐라 물속 방울(0.02~0.1)보다 훨씬 크게 — 불어서 만든 방울이다
        this.quadSize = 0.10f + random.nextFloat() * 0.14f;
        this.lifetime = 60 + random.nextInt(60);
        this.gravity = -0.012f;          // 음수 = 천천히 떠오른다
        this.friction = 0.94f;
        this.phase = random.nextFloat() * 6.28f;

        float[] tint = TINTS[random.nextInt(TINTS.length)];
        setColor(tint[0], tint[1], tint[2]);
        setAlpha(0.9f);
    }

    @Override
    public void tick() {

        double beforeX = xd;
        double beforeZ = zd;

        super.tick();

        if (removed) {
            pop();
            return;
        }

        // 무언가에 부딪히면(속도가 확 줄면) 터진다
        if (onGround || (Math.abs(beforeX) > 0.01 && Math.abs(xd) < 1e-4)
                || (Math.abs(beforeZ) > 0.01 && Math.abs(zd) < 1e-4)) {
            pop();
            remove();
            return;
        }

        // 살랑살랑 — 방울마다 박자가 달라서 한꺼번에 불어도 제각각 흔들린다
        xd += Math.sin(age * 0.23 + phase) * 0.0018;
        zd += Math.cos(age * 0.19 + phase) * 0.0018;
    }

    private void pop() {
        level.addParticle(ParticleTypes.BUBBLE_POP, x, y, z, 0, 0, 0);
    }

    @Override
    protected Layer getLayer() {
        return Layer.TRANSLUCENT;
    }

    public static final class Provider implements ParticleProvider<SimpleParticleType> {

        private final SpriteSet sprites;

        public Provider(SpriteSet sprites) {
            this.sprites = sprites;
        }

        @Override
        public Particle createParticle(SimpleParticleType type, ClientLevel level,
                                       double x, double y, double z,
                                       double xd, double yd, double zd, RandomSource random) {
            return new SoapBubbleParticle(level, x, y, z, xd, yd, zd, sprites.get(random));
        }
    }
}
