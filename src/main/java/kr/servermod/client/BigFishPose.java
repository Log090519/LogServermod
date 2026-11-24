package kr.servermod.client;

import kr.servermod.fishing.FishSpecies;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.ItemStack;

/**
 * 대어를 두 팔로 안는 3인칭 자세(1.7.0, 11-24 사용자 "그러면 8번도 고쳐두고" — 남이 볼 때 한 손으로 들고 다른 팔은 늘어져 있던 것).
 *
 * <p>두 가지를 한다.
 * <ul>
 *   <li>{@link #pose}: 사람 모델의 두 팔을 앞으로 모아 대어 밑을 받치게 돌린다({@code mixin/BigFishPoseMixin}, 모델 움직임 끝에).</li>
 *   <li>{@link #translateToFish}: 손에 든 대어를 그릴 때만 팔을 예전 각도(바닐라 "물건 듦" 자세의 쉬는 각도)로 잠깐 되돌려
 *       자리를 잡는다({@code mixin/BigFishCarryMixin}). 대어 3D 모델의 3인칭 값(크기 · 자리)이 그 팔에 맞춰져 있어서, 팔만 움직이고
 *       물고기는 몸 앞 그 자리에 그대로 둔다. 모델 파일은 손대지 않는다.</li>
 * </ul>
 *
 * <p>사람(플레이어 · 마네킹)만, 한 손에 대어를 들고 다른 손이 비었을 때만. 헤엄 · 겉날개 비행 · 잠잘 때는 바닐라 그대로 둔다.
 * 왼손잡이면 좌우를 뒤집는다(대어는 손에 든 쪽 팔로 센다).
 */
public final class BigFishPose {

    /** 앞으로 든 각도(0 = 차렷, -π/2 = 앞으로 나란히). 팔꿈치가 없어서 너무 들면 물고기 위로 손이 나온다. */
    static final float HUG_X = -0.9f;
    /** 안쪽으로 모으는 각도 — 두 손이 물고기 배 밑에서 만나게. */
    static final float HUG_Y = 0.42f;
    /** 팔을 몸 쪽으로 살짝 붙이는 각도. */
    static final float HUG_Z = 0.08f;

    /** 바닐라 "물건 듦"(ArmPose.ITEM) 자세에서 서 있을 때 팔 각도 — 대어 3D 의 3인칭 값이 이 팔에 맞춰져 있다. */
    private static final float ITEM_X = -(float) (Math.PI / 10);
    /** 웅크릴 때 바닐라가 팔에 더하는 각도. */
    private static final float CROUCH_X = 0.4f;

    private BigFishPose() {
    }

    /** 대어를 든 팔. 안는 자세가 아니면 null. */
    public static HumanoidArm holding(HumanoidRenderState state) {

        if (!(state instanceof AvatarRenderState)
                || state.isVisuallySwimming || state.isFallFlying || state.swimAmount > 0 || state.hasPose(Pose.SLEEPING)) {
            return null;
        }
        if (big(state.rightHandItemStack) && state.leftHandItemStack.isEmpty()) {
            return HumanoidArm.RIGHT;
        }
        if (big(state.leftHandItemStack) && state.rightHandItemStack.isEmpty()) {
            return HumanoidArm.LEFT;
        }
        return null;
    }

    private static boolean big(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        FishSpecies species = FishSpecies.of(stack.getItem());
        return species != null && species.tier.big();
    }

    /** 숨 쉬듯 살짝 오르내림 — 팔과 물고기가 같이 움직이게 둘 다 이 값을 쓴다. */
    private static float bob(HumanoidRenderState state) {
        return Mth.sin(state.ageInTicks * 0.067f) * 0.03f;
    }

    /** 두 팔을 앞으로 모은다. 휘두를 때 몸이 도는 만큼(body.yRot) 팔도 같이 돌아 어깨에서 안 떨어진다. */
    public static void pose(HumanoidModel<?> model, HumanoidRenderState state) {

        if (holding(state) == null) {
            return;
        }
        float x = HUG_X + (state.isCrouching ? CROUCH_X : 0) + bob(state);
        float turn = model.body.yRot;
        model.rightArm.xRot = x;
        model.rightArm.yRot = -HUG_Y + turn;
        model.rightArm.zRot = HUG_Z;
        model.leftArm.xRot = x;
        model.leftArm.yRot = HUG_Y + turn;
        model.leftArm.zRot = -HUG_Z;
    }

    /** 대어를 그릴 자리 — 팔을 예전 각도로 잠깐 되돌려 손 자리를 잡고 다시 돌려 놓는다. */
    public static void translateToFish(HumanoidModel<?> model, HumanoidRenderState state, HumanoidArm arm, Runnable translate) {

        ModelPart part = model.getArm(arm);
        float x = part.xRot;
        float y = part.yRot;
        float z = part.zRot;
        part.xRot = ITEM_X + (state.isCrouching ? CROUCH_X : 0) + bob(state);
        part.yRot = model.body.yRot;
        part.zRot = 0;
        try {
            translate.run();
        } finally {
            part.xRot = x;
            part.yRot = y;
            part.zRot = z;
        }
    }
}
