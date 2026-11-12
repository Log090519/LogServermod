package kr.servermod.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.minecraft.client.model.animal.golem.SnowGolemModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.SnowGolemRenderer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.SnowGolemRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;

/**
 * 눈사람 당근 코 그리기({@link kr.servermod.event.SnowmanNose}) — 눈 골렘의 머리 칸에 든 것을 얼굴 한가운데에 그린다. 바닐라 눈 골렘은
 * 머리 칸을 안 그린다. 머리 칸 아이템은 바닐라가 이미 그리기 상태({@code headItem})에 넣어 준다. 호박을 쓰고 있으면 안 그린다.
 *
 * <p>모델({@code models/item/snowman_nose.json})은 가운데(8, 8, 8)에서 +z 로 뻗는다. 엔티티 모델은 y 가 아래, 얼굴이 -z 라서
 * y · z 를 뒤집어 그린다 — 그러면 모델의 +z 가 얼굴 앞쪽이다.
 */
public final class SnowmanNoseLayer extends RenderLayer<SnowGolemRenderState, SnowGolemModel> {

    /** 머리 상자는 8px 에서 0.5px 줄인 것 — 얼굴 면은 머리 이음매에서 앞으로 3.5px, 얼굴 가운데는 위로 4px. 코는 가운데보다 조금 아래. */
    private static final float FACE_Y = -3.4F / 16F;
    private static final float FACE_Z = -3.5F / 16F;

    private SnowmanNoseLayer(RenderLayerParent<SnowGolemRenderState, SnowGolemModel> parent) {
        super(parent);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    static void register() {
        LivingEntityRenderLayerRegistrationCallback.EVENT.register((type, renderer, helper, context) -> {
            if (renderer instanceof SnowGolemRenderer golems) {
                helper.register((RenderLayer) new SnowmanNoseLayer(golems));
            }
        });
    }

    @Override
    public void submit(PoseStack pose, SubmitNodeCollector collector, int light, SnowGolemRenderState state, float yRot, float xRot) {
        if (state.headItem.isEmpty() || !state.headBlock.isEmpty() || state.isInvisible) {
            return;
        }
        pose.pushPose();
        getParentModel().getHead().translateAndRotate(pose);
        pose.translate(0F, FACE_Y, FACE_Z);
        pose.scale(1F, -1F, -1F);
        state.headItem.submit(pose, collector, light, OverlayTexture.NO_OVERLAY, state.outlineColor);
        pose.popPose();
    }
}
