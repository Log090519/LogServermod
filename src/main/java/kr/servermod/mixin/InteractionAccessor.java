package kr.servermod.mixin;

import net.minecraft.world.entity.Interaction;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/**
 * 상호작용 엔티티(보이지 않는 클릭 상자)의 크기도 private 이다. 크리스마스 트리({@code kr.servermod.event.ChristmasTree})는
 * 표시 엔티티라 누를 수 없어서, 트리 아래쪽을 이 상자로 덮어 우클릭을 받는다.
 */
@Mixin(Interaction.class)
public interface InteractionAccessor {

    @Invoker("setWidth")
    void servermod$setWidth(float width);

    @Invoker("setHeight")
    void servermod$setHeight(float height);

    /** 누르면 손을 휘두르는 모습을 보여 줄지. */
    @Invoker("setResponse")
    void servermod$setResponse(boolean response);
}
