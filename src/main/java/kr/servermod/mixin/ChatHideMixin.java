package kr.servermod.mixin;

import kr.servermod.client.StoryDialogScreen;
import net.minecraft.client.gui.components.ChatComponent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 이야기 대사 상자가 떠 있는 동안 채팅 HUD 를 숨긴다 — 상자 위로 채팅(목표 줄 · 다른 사람 말)이 겹치지 않게(10-31). 클라이언트 전용. */
@Mixin(ChatComponent.class)
public abstract class ChatHideMixin {

    @Inject(method = "extractRenderState", at = @At("HEAD"), cancellable = true)
    private void servermod$hideDuringDialog(CallbackInfo ci) {
        if (StoryDialogScreen.isOpen()) {
            ci.cancel();
        }
    }
}
