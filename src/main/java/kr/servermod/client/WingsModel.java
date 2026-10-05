package kr.servermod.client;

import kr.servermod.ServerMod;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;

/**
 * 등 날개 모델. 바닐라 망토(PlayerCapeModel)와 같은 수법 — 플레이어 모델의 뼈대만 남기고 몸통(body)에
 * 날개 두 장을 붙인다. 그래서 웅크리거나 몸을 돌리면 날개도 몸통을 따라간다.
 *
 * <p>날개 한 장은 두께 없는 판(16 × 20 픽셀)이다. 등뼈 쪽 끝을 경첩으로 바깥·뒤로 젖히고, 천천히 퍼덕인다.
 * 모델 좌표에서 +x 가 플레이어 왼쪽, +z 가 등 쪽, y 는 아래로 자란다.
 *
 * <p>그림(64 × 32): (0,0) 에 앞면 16 × 20 — 왼쪽이 등뼈, 오른쪽이 날개 끝. (16,0) 에 같은 그림을 좌우로
 * 뒤집어 둔 뒷면. 오른쪽 날개는 같은 그림을 거울로 쓴다({@code mirror}). 그림은 {@code tools/wings/draw.py}.
 */
final class WingsModel extends PlayerModel {

    static final ModelLayerLocation LAYER =
            new ModelLayerLocation(Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "wings"), "main");

    /** 뒤로 젖힌 기본 각도와 퍼덕이는 폭(라디안). */
    private static final float SPREAD = 0.55f;
    private static final float FLAP = 0.12f;

    /** 날개 끝을 살짝 들어 올리는 각도. */
    private static final float LIFT = 0.12f;

    private final ModelPart leftWing;
    private final ModelPart rightWing;

    WingsModel(ModelPart root) {
        super(root, false);
        this.leftWing = body.getChild("left_wing");
        this.rightWing = body.getChild("right_wing");
    }

    static LayerDefinition createLayer() {

        MeshDefinition mesh = PlayerModel.createMesh(CubeDeformation.NONE, false);
        PartDefinition root = mesh.getRoot().clearRecursively();
        PartDefinition body = root.getChild("body");

        // 경첩은 어깨뼈 높이(목에서 2 아래), 등 표면(z = 2) 바로 뒤. 판은 경첩에서 위로 10, 아래로 10 —
        // 머리 높이에서 솟아 허리에서 끝난다. 처음엔 위로 4 만 올려서 날개 끝이 다리까지 내려왔다(10-05 스크린샷).
        body.addOrReplaceChild("left_wing", CubeListBuilder.create().texOffs(0, 0)
                .addBox(0, -10, 0, 16, 20, 0), PartPose.offset(1, 2, 2.2f));
        body.addOrReplaceChild("right_wing", CubeListBuilder.create().texOffs(0, 0).mirror()
                .addBox(-16, -10, 0, 16, 20, 0), PartPose.offset(-1, 2, 2.2f));

        return LayerDefinition.create(mesh, 64, 32);
    }

    @Override
    public void setupAnim(AvatarRenderState state) {

        super.setupAnim(state);

        float flap = Mth.sin(state.ageInTicks * 0.1f) * FLAP;

        // 왼쪽 날개(+x 로 뻗음)는 y 축으로 음의 각도를 돌려야 끝이 등 쪽(+z)으로 간다. 오른쪽은 반대
        leftWing.yRot = -(SPREAD + flap);
        rightWing.yRot = SPREAD + flap;
        leftWing.zRot = -LIFT;
        rightWing.zRot = LIFT;
    }
}
