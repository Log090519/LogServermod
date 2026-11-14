package kr.servermod.mixin;

import kr.servermod.client.StorySceneScreen;
import net.minecraft.client.Camera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 이야기 장면의 카메라({@link StorySceneScreen}) — 장면 중에는 카메라를 장면이 정한 자리 · 방향에 둔다. 카메라 주인은 그대로 나라서
 * (떨어져 있다고만 표시) 내 캐릭터도 화면에 그려진다. 프레임마다 다시 계산하므로 틱 사이도 부드럽다.
 */
@Mixin(Camera.class)
public abstract class CameraSceneMixin {

    @Shadow
    private boolean detached;

    @Shadow
    protected abstract void setPosition(double x, double y, double z);

    @Shadow
    protected abstract void setRotation(float yRot, float xRot);

    @Inject(method = "alignWithEntity", at = @At("TAIL"))
    private void servermod$sceneCamera(float partialTick, CallbackInfo ci) {
        StorySceneScreen.Pose pose = StorySceneScreen.pose();
        if (pose != null) {
            setPosition(pose.x(), pose.y(), pose.z());
            setRotation(pose.yaw(), pose.pitch());
            detached = true;
        }
    }
}
