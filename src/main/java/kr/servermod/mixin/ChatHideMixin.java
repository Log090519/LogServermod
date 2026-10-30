package kr.servermod.mixin;

import kr.servermod.client.StoryDialogScreen;
import net.minecraft.client.gui.components.ChatComponent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 이야기 대사 상자가 떠 있는 동안 채팅 HUD 를 숨긴다 — 같은 대사가 채팅에도 들어가 두 번 보이지 않게(10-31). 클라이언트 전용. */
@Mixin(ChatComponent.class)
public abstract class ChatHideMixin {

    @Inject(method = "extractRenderState", at = @At("HEAD"), cancellable = true)
    private void servermod$hideDuringDialog(CallbackInfo ci) {
        if (StoryDialogScreen.isOpen()) {
            ci.cancel();
        }
    }
}
