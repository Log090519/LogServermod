package kr.servermod.event;

import kr.servermod.ServerMod;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.animal.golem.SnowGolem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * 눈사람 당근 코(11-12 사용자 "호박을 자른 맨얼굴 눈사람에게 당근을 우클릭하면 코에 당근을 넣는 이스터에그").
 *
 * <ul>
 *   <li>호박을 벗긴 눈 골렘을 당근으로 우클릭 → 당근 하나를 쓰고 코가 달린다. 이미 달려 있으면 아무 일 없다.</li>
 *   <li>코가 달린 눈 골렘을 가위로 우클릭 → 코가 빠져 당근으로 떨어진다. 눈 골렘이 죽어도 당근이 떨어진다.</li>
 *   <li>코는 머리 칸에 넣은 당근(모델만 {@link #MODEL} 로 바꾼 것)이다 — 장비 칸은 바닐라가 주변 사람에게 알아서 보내 주고 저장도 된다.
 *       바닐라 눈 골렘은 머리 칸을 그리지 않아서, 우리 모드의 {@code client/SnowmanNoseLayer} 가 얼굴에 그린다(모드 없는 사람에겐 안 보인다).</li>
 * </ul>
 */
public final class SnowmanNose {

    public static final Identifier MODEL = Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "snowman_nose");

    private SnowmanNose() {
    }

    public static void register() {

        UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
            if (!(entity instanceof SnowGolem golem) || player.isSpectator() || golem.hasPumpkin()) {
                return InteractionResult.PASS;
            }
            ItemStack held = player.getItemInHand(hand);
            boolean put = held.is(Items.CARROT) && !hasNose(golem);
            boolean pull = held.is(Items.SHEARS) && hasNose(golem);
            if (!put && !pull) {
                return InteractionResult.PASS;
            }
            if (!(player instanceof ServerPlayer who) || !(level instanceof ServerLevel world)) {
                // 클라이언트 — 여기서 받아 줘야 당근을 먹기 시작하지 않고 서버로 눌렀다는 것만 간다(11-12 사용자 "꽂히지 않고 먹어진다")
                return InteractionResult.SUCCESS;
            }
            if (held.is(Items.CARROT) && !golem.hasPumpkin() && !hasNose(golem)) {
                putNose(golem);
                if (!who.getAbilities().instabuild) {
                    held.shrink(1);
                }
                world.playSound(null, golem.getX(), golem.getY(), golem.getZ(), SoundEvents.SNOW_PLACE, SoundSource.NEUTRAL, 1.0F, 1.3F);
                world.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, Items.CARROT),
                        golem.getX(), golem.getEyeY(), golem.getZ(), 6, 0.15, 0.1, 0.15, 0.03);
                return InteractionResult.SUCCESS;
            }
            if (held.is(Items.SHEARS) && !golem.hasPumpkin() && hasNose(golem)) {
                golem.setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
                dropCarrot(world, golem);
                world.playSound(null, golem.getX(), golem.getY(), golem.getZ(), SoundEvents.SNOW_GOLEM_SHEAR, SoundSource.NEUTRAL, 1.0F, 1.2F);
                held.hurtAndBreak(1, who, hand == InteractionHand.MAIN_HAND ? EquipmentSlot.MAINHAND : EquipmentSlot.OFFHAND);
                return InteractionResult.SUCCESS;
            }
            return InteractionResult.PASS;
        });

        // 죽으면 코가 당근으로 — 머리 칸의 것은 모델이 바뀐 당근이라 그대로 떨어뜨리지 않는다
        ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
            if (entity instanceof SnowGolem golem && hasNose(golem) && golem.level() instanceof ServerLevel world) {
                golem.setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
                dropCarrot(world, golem);
            }
        });
    }

    private static void dropCarrot(ServerLevel world, SnowGolem golem) {
        net.minecraft.world.entity.item.ItemEntity drop = new net.minecraft.world.entity.item.ItemEntity(world,
                golem.getX(), golem.getEyeY(), golem.getZ(), new ItemStack(Items.CARROT));
        drop.setDefaultPickUpDelay();
        world.addFreshEntity(drop);
        lastDrop = drop;
    }

    /** 마지막으로 떨어뜨린 당근 — 자체 시험이 본다. */
    public static net.minecraft.world.entity.item.ItemEntity lastDrop;

    public static boolean hasNose(SnowGolem golem) {
        return MODEL.equals(golem.getItemBySlot(EquipmentSlot.HEAD).get(DataComponents.ITEM_MODEL));
    }

    /** 코를 단다(시험 · 미리보기도 쓴다). */
    public static void putNose(SnowGolem golem) {
        ItemStack nose = new ItemStack(Items.CARROT);
        nose.set(DataComponents.ITEM_MODEL, MODEL);
        golem.setItemSlot(EquipmentSlot.HEAD, nose);
        golem.setDropChance(EquipmentSlot.HEAD, 0F);
    }
}
