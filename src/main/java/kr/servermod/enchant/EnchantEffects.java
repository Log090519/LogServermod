package kr.servermod.enchant;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 특별 인챈트 효과를 한데 모아 거는 곳. 도구 종류별 구현은 각 Effects 클래스에 있다.
 *
 * <p>Fabric 이벤트로 안 되는 세 가지(피해량 증감 / 채굴 속도 / 도구 적합 판정)는 믹스인이
 * 여기 정적 메서드를 부른다. 믹스인 클래스는 모드 인스턴스를 들고 있을 수 없어서다.
 */
public final class EnchantEffects {

    private static EnchantEffects active;

    private final EnchantManager manager;

    private final SwordEffects sword = new SwordEffects();
    private final PickaxeEffects pickaxe = new PickaxeEffects();
    private final AxeEffects axe = new AxeEffects();
    private final HoeEffects hoe = new HoeEffects();

    EnchantEffects(EnchantManager manager) {
        this.manager = manager;
        active = this;
    }

    /** 서버가 뜨기 전이면 null — 인챈트 레지스트리가 아직 없다는 뜻이다. */
    private SpecialEnchants enchants() {
        return manager.enchants();
    }

    void register() {

        // 낚싯대는 낚시 판(fishing/FishingGame)이 FishingEffects 를 직접 읽는다. 방어구는 따로 건다(1.7.0)
        ArmorEffects.register();

        PlayerBlockBreakEvents.AFTER.register((level, player, pos, state, blockEntity) -> {

            if (!(player instanceof ServerPlayer serverPlayer)
                    || !(level instanceof ServerLevel serverLevel)
                    || enchants() == null) {
                return;
            }

            ItemStack tool = serverPlayer.getMainHandItem();

            pickaxe.onBlockBroken(enchants(), serverLevel, serverPlayer, tool, pos, state);
            axe.onBlockBroken(enchants(), serverLevel, serverPlayer, tool, pos, state);
            hoe.onBlockBroken(enchants(), serverLevel, serverPlayer, tool, pos, state);
        });

        // 농사기계 — 왼쪽 버튼을 누른 채 있어도 방금 심은 새싹이 안 깨지게
        PlayerBlockBreakEvents.BEFORE.register((level, player, pos, state, blockEntity) ->
                !(player instanceof ServerPlayer serverPlayer) || enchants() == null
                        || !hoe.keepsUnripe(enchants(), serverPlayer, state));

        // 도를 넘은 행운만 주기 처리가 필요하다 (1초에 한 번)
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (enchants() != null) {
                hoe.tick(enchants(), server);
            }
        });
    }

    // =========================
    // 믹스인 진입점
    // =========================

    /** {@code LivingEntity#hurtServer} 의 피해량을 고쳐준다. */
    public static float modifyDamage(LivingEntity target, DamageSource source, float amount) {

        if (active == null || active.enchants() == null) {
            return amount;
        }

        SpecialEnchants enchants = active.enchants();

        // 광폭은 누가 때렸든 유효시간이 갱신된다
        active.sword.refreshFury(target);

        if (!(source.getEntity() instanceof ServerPlayer attacker)) {
            return amount;
        }

        ItemStack weapon = attacker.getMainHandItem();

        float result = amount;

        result = active.sword.modifyDamage(enchants, attacker, target, weapon, result);
        result = active.axe.modifyDamage(enchants, attacker, target, weapon, result);

        // 돌머리 — 맞는 쪽 투구(치명타는 사람만 내므로 여기, 사람이 때린 피해 안에서)
        result = ArmorEffects.stoneHead(target, source, result);

        active.sword.afterDamage(enchants, attacker, weapon, result);
        active.axe.afterDamage(enchants, attacker, target, weapon);

        return result;
    }

    /** {@code Player#getDestroySpeed} 의 결과를 고쳐준다 (맥가이버 도끼). */
    public static float modifyDestroySpeed(Player player, BlockState state, float speed) {

        // 레지스트리를 안 쓰므로 클라이언트에서도 같은 값이 나온다
        return active == null ? speed : active.axe.modifyDestroySpeed(player, state, speed);
    }

    /** {@code ItemStack#isCorrectToolForDrops} 를 고쳐준다 (맥가이버 도끼). */
    public static boolean isMacgyverDroppable(ItemStack stack, BlockState state) {
        return active != null && active.axe.canDrop(stack, state);
    }
}
