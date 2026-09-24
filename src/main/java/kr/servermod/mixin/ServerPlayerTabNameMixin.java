package kr.servermod.mixin;

import kr.servermod.name.NameStyles;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 탭 목록 이름을 꾸민 이름으로. 바닐라는 null(= 닉네임 그대로)을 돌려준다.
 *
 * <p>이게 탭 목록만을 위한 게 아니다. 서버는 이 값을 모든 접속자에게 보내는데, 클라이언트는
 * DB 가 없으니 이 값을 받아 머리 위 이름표에도 쓴다({@code NameStyles} 참고).
 */
@Mixin(ServerPlayer.class)
public abstract class ServerPlayerTabNameMixin {

    @Inject(method = "getTabListDisplayName", at = @At("HEAD"), cancellable = true)
    private void servermod$styledTabName(CallbackInfoReturnable<Component> cir) {

        Component styled = NameStyles.styledName((ServerPlayer) (Object) this);

        if (styled != null) {
            cir.setReturnValue(styled);
        }
    }
}
