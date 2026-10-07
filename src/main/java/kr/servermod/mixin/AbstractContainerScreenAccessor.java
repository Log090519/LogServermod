package kr.servermod.mixin;

import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** 창 화면의 패널 자리 — 레시피북을 열면 옆으로 밀려서 그릴 때마다 읽는다(내 잎 칸이 패널 위에 붙게). 클라이언트 전용. */
@Mixin(AbstractContainerScreen.class)
public interface AbstractContainerScreenAccessor {

    @Accessor("leftPos")
    int servermod$getLeftPos();

    @Accessor("topPos")
    int servermod$getTopPos();
}
