package kr.servermod.mixin;

import kr.servermod.client.WingsClient;
import net.minecraft.client.renderer.entity.layers.WingsLayer;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 겉날개 스킨(11-08 사용자 "날개 스킨을 겉날개 착용할 때의 스킨으로") — 바닐라가 망토 · 특별 겉날개 그림을 고르는 자리에서
 * 시즌패스 날개 그림을 대신 돌려준다. 바닐라 겉날개 장비는 {@code use_player_texture} 라 여기서 준 그림이 그대로 입혀지고, 모델 ·
 * 활공할 때 펼쳐지는 움직임은 바닐라 그대로다. 고른 날개가 없으면 바닐라 그대로(망토가 있으면 망토 그림).
 */
@Mixin(WingsLayer.class)
public class ElytraSkinMixin {

    @Inject(method = "getPlayerElytraTexture", at = @At("HEAD"), cancellable = true)
    private static void servermod$elytraSkin(HumanoidRenderState state, CallbackInfoReturnable<Identifier> cir) {
        Identifier skin = WingsClient.elytraSkin(state);
        if (skin != null) {
            cir.setReturnValue(skin);
        }
    }
}
