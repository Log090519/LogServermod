package kr.servermod.mixin;

import kr.servermod.admin.AdminLog;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 운영자 기록({@link AdminLog}, 11-13) — 창작 모드 모루. 창작에선 바닐라 모루가 원래 안 붙는 마법(겉날개에 보호)도 붙인다 —
 * 11-12 버그템이 이 길로 만들어졌다. 결과를 꺼낼 때 적는다.
 */
@Mixin(AnvilMenu.class)
public abstract class AdminAnvilLogMixin {

    @Inject(method = "onTake", at = @At("HEAD"))
    private void servermod$logCreativeAnvil(Player player, ItemStack result, CallbackInfo info) {
        try {
            if (player instanceof ServerPlayer serverPlayer && player.hasInfiniteMaterials()) {
                AdminLog.creativeAnvil(serverPlayer, result.copy());
            }
        } catch (RuntimeException ignored) {
            // 기록이 게임을 막으면 안 된다
        }
    }
}
