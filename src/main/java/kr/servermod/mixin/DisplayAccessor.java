package kr.servermod.mixin;

import com.mojang.math.Transformation;
import net.minecraft.util.Brightness;
import net.minecraft.world.entity.Display;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/**
 * 표시 엔티티(Display)의 설정 함수들은 전부 private 이다 — 바닐라는 /summon 의 NBT 로만 바꾼다.
 * 눈사람 지팡이({@code kr.servermod.pass.SnowmanWand})가 크기를 부드럽게 키우고 줄이려고 연다.
 */
@Mixin(Display.class)
public interface DisplayAccessor {

    @Invoker("setTransformation")
    void servermod$setTransformation(Transformation transformation);

    @Invoker("setTransformationInterpolationDuration")
    void servermod$setInterpolationDuration(int ticks);

    /** 0 이면 다음 틱부터 바뀐다. 같은 값이어도 매번 다시 보내진다(바닐라가 강제로 보냄). */
    @Invoker("setTransformationInterpolationDelay")
    void servermod$setInterpolationDelay(int ticks);

    /** 위치가 바뀌면 클라이언트가 이만큼(틱)에 걸쳐 옮긴다 — 떨어지는 눈사람이 뚝뚝 끊기지 않게. */
    @Invoker("setPosRotInterpolationDuration")
    void servermod$setPosRotInterpolationDuration(int ticks);

    @Invoker("setShadowRadius")
    void servermod$setShadowRadius(float radius);

    @Invoker("setShadowStrength")
    void servermod$setShadowStrength(float strength);

    /** 잎 순위판 — 어느 쪽에서 봐도 앞면이 보이게. */
    @Invoker("setBillboardConstraints")
    void servermod$setBillboardConstraints(Display.BillboardConstraints constraints);

    /** 1 이면 바닐라 기본 거리. 크리스마스 트리처럼 큰 것은 더 멀리서도 보이게. */
    @Invoker("setViewRange")
    void servermod$setViewRange(float range);

    /** 잎 순위판 — 밤·그늘에서도 밝게. */
    @Invoker("setBrightnessOverride")
    void servermod$setBrightnessOverride(Brightness brightness);
}
