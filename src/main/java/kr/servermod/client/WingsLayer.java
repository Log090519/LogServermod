package kr.servermod.client;

import com.mojang.blaze3d.vertex.PoseStack;
import kr.servermod.pass.WinterWings;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.EntityModelSet;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;

/**
 * 플레이어를 그릴 때 등에 날개를 얹는다. 누가 무슨 날개인지는 서버가 알려 준 것({@link WingsClient}).
 *
 * <p>렌더 상태에는 플레이어 UUID 가 없고 엔티티 번호({@code state.id})만 있어서, 월드에서 그 엔티티를 찾아
 * UUID 로 바꾼다. 그리기 직전에 한 번이라 부담은 없다.
 *
 * <p>판의 앞·뒷면이 같은 자리에 겹치므로 뒷면을 버리는 그리기({@code entityCutoutCull})를 쓴다 —
 * 안 버리면 두 면이 서로 이기려고 깜빡인다.
 */
final class WingsLayer extends RenderLayer<AvatarRenderState, PlayerModel> {

    private final WingsModel model;

    WingsLayer(RenderLayerParent<AvatarRenderState, PlayerModel> parent, EntityModelSet models) {
        super(parent);
        this.model = new WingsModel(models.bakeLayer(WingsModel.LAYER));
    }

    @Override
    public void submit(PoseStack poseStack, SubmitNodeCollector collector, int light, AvatarRenderState state,
                       float yRot, float xRot) {

        if (state.isInvisible) {
            return;
        }

        ClientLevel level = Minecraft.getInstance().level;

        if (level == null || !(level.getEntity(state.id) instanceof Player player)) {
            return;
        }

        String wings = WingsClient.of(player.getUUID());

        // 겉날개를 메고 있으면 겉날개만 — 둘이 등에서 겹치면 지저분하다
        if (wings == null || player.getItemBySlot(EquipmentSlot.CHEST).has(DataComponents.GLIDER)) {
            return;
        }

        collector.submitModel(model, state, poseStack, RenderTypes.entityCutoutCull(WinterWings.texture(wings)),
                light, OverlayTexture.NO_OVERLAY, state.outlineColor, null);
    }
}
