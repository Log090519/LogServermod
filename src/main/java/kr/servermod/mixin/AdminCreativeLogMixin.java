package kr.servermod.mixin;

import kr.servermod.admin.AdminLog;
import net.minecraft.network.protocol.game.ServerboundSetCreativeModeSlotPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 운영자 기록({@link AdminLog}, 11-13) — 창작 가방에서 꺼낸 물건. 바닐라가 받아들인 뒤(창작 모드일 때만 칸이 바뀐다)에 적으려고
 * 끝에서 본다 — 그때 그 칸에 실제로 들어간 것을 적는다.
 */
@Mixin(ServerGamePacketListenerImpl.class)
public abstract class AdminCreativeLogMixin {

    @Shadow public ServerPlayer player;

    @Inject(method = "handleSetCreativeModeSlot", at = @At("TAIL"))
    private void servermod$logCreativeSlot(ServerboundSetCreativeModeSlotPacket packet, CallbackInfo info) {
        try {
            int slot = packet.slotNum();
            if (player.hasInfiniteMaterials() && slot >= 1 && slot <= 45
                    && net.minecraft.world.item.ItemStack.matches(player.inventoryMenu.getSlot(slot).getItem(), packet.itemStack())) {
                AdminLog.creativeSlot(player, slot, packet.itemStack());
            }
        } catch (RuntimeException ignored) {
            // 기록이 게임을 막으면 안 된다
        }
    }
}
