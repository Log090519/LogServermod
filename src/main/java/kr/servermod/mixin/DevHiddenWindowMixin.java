package kr.servermod.mixin;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * 개발 미리보기를 창 없이(11-20 사용자 "창 없이 띄워서 스크린샷으로") — {@code -Dservermod.hidden=true} 면 게임 창을 보여 주지 않는다.
 * 바닐라는 창을 숨긴 채 만들고(GLFW_VISIBLE 0) Minecraft 생성자 끝에서 {@code glfwShowWindow} 로 보여 준다 — 그 한 번만 건너뛴다.
 * 그림은 원래 화면 밖 판(mainRenderTarget)에 그려지고 스크린샷도 거기서 읽으니 그대로 찍힌다. 개발 환경에서만 듣는다.
 * <p>전체 화면(options fullscreen:true)이면 모니터를 잡으니 꺼 두고 쓸 것.
 */
@Mixin(Minecraft.class)
public abstract class DevHiddenWindowMixin {

    @Redirect(method = "<init>", at = @At(value = "INVOKE", target = "Lorg/lwjgl/glfw/GLFW;glfwShowWindow(J)V", remap = false))
    private void servermod$maybeHide(long window) {
        if (Boolean.getBoolean("servermod.hidden") && FabricLoader.getInstance().isDevelopmentEnvironment()) {
            return;
        }
        GLFW.glfwShowWindow(window);
    }
}
