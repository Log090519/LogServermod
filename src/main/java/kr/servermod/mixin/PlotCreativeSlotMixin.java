package kr.servermod.mixin;

import kr.servermod.ServerMod;
import kr.servermod.plot.PlotWorld;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ServerboundSetCreativeModeSlotPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 시즌패스 부지(1.5.0)의 창작 모드에서는 우리 모드 아이템(왕관 · 날개 · 바람개비 같은 유료 꾸미기, 귀환 주문서 · 강화 망치 …)을 창작 탭에서
 * 꺼내지 못한다 — 꾸미기를 공짜로 쓰는 길이 되지 않게. 바닐라 아이템은 그대로.
 */
@Mixin(ServerGamePacketListenerImpl.class)
public abstract class PlotCreativeSlotMixin {

    @Shadow public ServerPlayer player;

    @Inject(method = "handleSetCreativeModeSlot", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/server/level/ServerLevel;)V",
            shift = At.Shift.AFTER), cancellable = true)
    private void servermod$noModItemsInPlots(ServerboundSetCreativeModeSlotPacket packet, CallbackInfo info) {
        if (PlotWorld.inWorld(player.level()) && !packet.itemStack().isEmpty()
                && BuiltInRegistries.ITEM.getKey(packet.itemStack().getItem()).getNamespace().equals(ServerMod.MOD_ID)) {
            player.inventoryMenu.sendAllDataToRemote();
            info.cancel();
        }
    }
}
