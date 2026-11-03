package kr.servermod.mixin;

import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

/** 창 화면의 패널 자리 — 레시피북을 열면 옆으로 밀려서 그릴 때마다 읽는다(내 잎 칸이 패널 위에 붙게). 클라이언트 전용. */
@Mixin(AbstractContainerScreen.class)
public interface AbstractContainerScreenAccessor {

    @Accessor("leftPos")
    int servermod$getLeftPos();

    @Accessor("topPos")
    int servermod$getTopPos();

    /** 창 폭 — 바닐라 인벤토리에서 시즌패스 · 발자국 · 배낭 단추를 창 오른쪽 끝에 맞춘다(11-04). */
    @Accessor("imageWidth")
    int servermod$getImageWidth();

    /** 인벤토리 새 창(client/InventoryLayout)은 바닐라보다 넓다 — 26.x 에서 창 크기는 final 이라 열어 둔다. */
    @Mutable
    @Accessor("imageWidth")
    void servermod$setImageWidth(int width);

    @Mutable
    @Accessor("imageHeight")
    void servermod$setImageHeight(int height);
}
