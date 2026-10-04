package kr.servermod.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import kr.servermod.pass.WinterCosmetics;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.players.PlayerList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * 시즌패스 입장 연출을 켠 사람은 바닐라 "님이 게임에 참여했습니다"를 띄우지 않는다.
 * 대신 접속 직후 {@link WinterCosmetics} 가 전용 문구를 보낸다 — 두 줄이 연달아 뜨면 지저분하다.
 */
@Mixin(PlayerList.class)
public abstract class JoinMessageMixin {

    @WrapWithCondition(method = "placeNewPlayer", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/players/PlayerList;broadcastSystemMessage(Lnet/minecraft/network/chat/Component;Z)V"))
    private boolean servermod$skipForEntrance(PlayerList list, Component message, boolean overlay,
                                              Connection connection, ServerPlayer player, CommonListenerCookie cookie) {
        return !WinterCosmetics.replacesJoinMessage(player);
    }
}
