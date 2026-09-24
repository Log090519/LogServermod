package kr.servermod.cosmetic;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntList;
import kr.servermod.enchant.ModItems;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.FireworkExplosion;
import net.minecraft.world.item.component.Fireworks;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Random;

/**
 * 폭죽 지팡이 · 비눗방울 막대. 우클릭할 때마다 내구도가 1 줄고 100번이면 사라지는 소모품이다.
 *
 * <p>코스메틱 중 유일하게 계속 사야 하는 물건이라 코인이 꾸준히 빠진다(한 번 사면 끝인
 * 바람개비·모자와 다르다). 연달아 누르면 도배가 되므로 짧은 재사용 대기를 둔다.
 */
public class WandManager {

    /** 지팡이가 쏜 폭죽에 붙이는 표식. 이게 있으면 터져도 피해가 없다(FireworkNoDamageMixin). */
    public static final String COSMETIC_TAG = "log_servermod_cosmetic";

    /** 1초. 처음엔 1.5초였는데 게임에서 써보니 길었다(사용자). */
    private static final int FIREWORK_COOLDOWN_TICKS = 20;
    private static final int BUBBLE_COOLDOWN_TICKS = 10;
    private static final int BUBBLES_PER_USE = 8;

    /** 폭죽 색 — 밝은 것만. 어두운 색은 밤하늘에서 안 보인다. */
    private static final int[] COLORS = {
            0xFF5A5A, 0xFFB347, 0xFFE55C, 0x7CFC7C, 0x5AC8FF, 0x8A7CFF, 0xFF7CE0, 0xFFFFFF};

    private static final FireworkExplosion.Shape[] SHAPES = {
            FireworkExplosion.Shape.SMALL_BALL, FireworkExplosion.Shape.LARGE_BALL,
            FireworkExplosion.Shape.STAR, FireworkExplosion.Shape.BURST};

    private final Random random = new Random();

    public void register() {

        UseItemCallback.EVENT.register((player, level, hand) -> {

            ItemStack stack = player.getItemInHand(hand);
            boolean firework = stack.is(ModItems.FIREWORK_WAND);

            if (!firework && !stack.is(ModItems.BUBBLE_WAND)) {
                return InteractionResult.PASS;
            }

            if (player.getCooldowns().isOnCooldown(stack)) {
                return InteractionResult.FAIL;
            }

            // 클라이언트는 팔만 휘두르고, 실제 일은 서버가 한다
            if (level.isClientSide() || !(player instanceof ServerPlayer serverPlayer)) {
                return InteractionResult.SUCCESS;
            }

            ServerLevel serverLevel = serverPlayer.level();

            if (firework) {
                launchFirework(serverPlayer, serverLevel);
            } else {
                blowBubbles(serverPlayer, serverLevel);
            }

            serverPlayer.getCooldowns().addCooldown(stack,
                    firework ? FIREWORK_COOLDOWN_TICKS : BUBBLE_COOLDOWN_TICKS);
            stack.hurtAndBreak(1, serverPlayer, hand);

            return InteractionResult.SUCCESS;
        });
    }

    /**
     * 머리 위로 진짜 폭죽을 한 발 쏜다. 색·모양은 매번 무작위(가끔 크리퍼 얼굴).
     *
     * <p>파티클로 흉내 내지 않고 진짜 폭죽 엔티티를 쓰는 이유: 올라가는 궤적, 터지는 모양,
     * 반짝임·꼬리, 소리가 전부 바닐라 그대로 나온다. 피해만 믹스인으로 막는다.
     */
    private void launchFirework(ServerPlayer player, ServerLevel level) {

        IntList colors = new IntArrayList();
        int count = 1 + random.nextInt(3);

        for (int i = 0; i < count; i++) {
            colors.add(COLORS[random.nextInt(COLORS.length)]);
        }

        IntList fades = random.nextInt(3) == 0
                ? IntList.of(COLORS[random.nextInt(COLORS.length)])
                : IntList.of();

        FireworkExplosion.Shape shape = random.nextInt(20) == 0
                ? FireworkExplosion.Shape.CREEPER
                : SHAPES[random.nextInt(SHAPES.length)];

        FireworkExplosion explosion = new FireworkExplosion(
                shape, colors, fades, random.nextBoolean(), random.nextInt(3) == 0);

        ItemStack rocket = new ItemStack(Items.FIREWORK_ROCKET);
        rocket.set(DataComponents.FIREWORKS, new Fireworks(1, List.of(explosion)));

        // 머리 꼭대기보다 조금 위에서 출발한다 — 몸에 닿아 바로 터지지 않게
        FireworkRocketEntity entity = new FireworkRocketEntity(
                level, player.getX(), player.getEyeY() + 0.6, player.getZ(), rocket);

        entity.addTag(COSMETIC_TAG);
        level.addFreshEntity(entity);

        level.playSound(null, player.getX(), player.getEyeY(), player.getZ(),
                SoundEvents.FIREWORK_ROCKET_LAUNCH, SoundSource.PLAYERS, 1.0f, 1.0f);
    }

    /** 입 앞에서 바라보는 쪽으로 비눗방울 여러 개를 분다. 방울마다 방향·속도가 조금씩 다르다. */
    private void blowBubbles(ServerPlayer player, ServerLevel level) {

        Vec3 look = player.getLookAngle();
        Vec3 mouth = player.getEyePosition().add(look.scale(0.7)).add(0, -0.15, 0);

        for (int i = 0; i < BUBBLES_PER_USE; i++) {

            double speed = 0.08 + random.nextDouble() * 0.08;

            // 개수 0 으로 보내면 dx·dy·dz 가 퍼짐이 아니라 속도가 된다(× 마지막 값)
            level.sendParticles(ModParticles.SOAP_BUBBLE, mouth.x, mouth.y, mouth.z, 0,
                    look.x * speed + (random.nextDouble() - 0.5) * 0.06,
                    look.y * speed + (random.nextDouble() - 0.5) * 0.04 + 0.02,
                    look.z * speed + (random.nextDouble() - 0.5) * 0.06,
                    1.0);
        }

        level.playSound(null, mouth.x, mouth.y, mouth.z,
                SoundEvents.BUBBLE_COLUMN_BUBBLE_POP, SoundSource.PLAYERS, 0.6f, 1.4f);
    }
}
