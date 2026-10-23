package kr.servermod.mixin;

import net.minecraft.client.OptionInstance;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * 옵션 값을 지금 창 크기로 깎지 않고 넣기 — 바닐라 set 은 GUI 크기를 지금 창 크기로 깎아, 게임이 막 켜졌을 때(창 854×480)
 * 3 을 넣으면 2 가 된다. client/GuiScaleDefault. 클라이언트 전용.
 */
@Mixin(OptionInstance.class)
public interface OptionInstanceAccessor {

    @Accessor("value")
    void servermod$setValue(Object value);
}
