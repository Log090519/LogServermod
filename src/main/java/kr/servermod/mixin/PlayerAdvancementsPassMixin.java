package kr.servermod.mixin;

import kr.servermod.pass.SeasonPassManager;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.server.PlayerAdvancements;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 발전 과제를 깨면 시즌패스 점수(11-03). Fabric API 에는 발전 과제 이벤트가 없다.
 *
 * <p>{@code award} 안에서 과제 보상({@code AdvancementRewards.grant})을 주는 줄은 안 깬 과제가 방금 깬 것으로 바뀔 때만 지나간다
 * — 거기에 건다. 조건 하나를 채울 때마다 불리는 {@code award} 앞뒤에 걸면 "방금 다 깼나"를 따로 따져야 한다.
 */
@Mixin(PlayerAdvancements.class)
public abstract class PlayerAdvancementsPassMixin {

    @Shadow
    private ServerPlayer player;

    @Inject(method = "award", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/advancements/AdvancementRewards;grant(Lnet/minecraft/server/level/ServerPlayer;)V"))
    private void servermod$passPoints(AdvancementHolder holder, String criterion, CallbackInfoReturnable<Boolean> info) {

        SeasonPassManager pass = SeasonPassManager.instance();

        if (pass != null) {
            pass.onAdvancement(player, holder);
        }
    }
}
