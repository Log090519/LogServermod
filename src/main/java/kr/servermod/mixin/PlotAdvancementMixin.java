package kr.servermod.mixin;

import kr.servermod.plot.PlotWorld;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.server.PlayerAdvancements;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 시즌패스 부지(1.5.0)에서는 발전 과제가 안 깨진다 — 창작 탭에서 다이아 갑옷을 꺼내기만 해도 깨져서, 발전 과제 순위판 · 원정 개방 ·
 * 떠돌이 상인 부탁 · 시즌패스 점수가 한꺼번에 풀리는 길이었다. 서바이벌로 바꿔도 창작 재료로 깰 수 있어 모드와 상관없이 막는다.
 */
@Mixin(PlayerAdvancements.class)
public abstract class PlotAdvancementMixin {

    @Shadow private ServerPlayer player;

    @Inject(method = "award", at = @At("HEAD"), cancellable = true)
    private void servermod$noAdvancementsInPlots(AdvancementHolder advancement, String criterion, CallbackInfoReturnable<Boolean> info) {
        if (player != null && PlotWorld.inWorld(player.level())) {
            info.setReturnValue(false);
        }
    }
}
