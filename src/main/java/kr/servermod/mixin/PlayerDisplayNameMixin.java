package kr.servermod.mixin;

import kr.servermod.name.NameStyles;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/**
 * 이름 색 · 칭호를 입힌다. 바닐라는 {@code getDisplayName} 에서 팀 서식을 입힌 뒤 클릭·마우스
 * 올림 정보를 붙이는데, 그 사이의 "이름" 만 바꿔치기한다 — 팀 서식과 /tell 클릭은 그대로 산다.
 *
 * <p>서버에서는 채팅·입장·죽음 메시지가, 클라이언트에서는 머리 위 이름표가 이걸 거친다.
 * 어디서 이름을 가져오는지는 {@link NameStyles}. 꾸민 게 없으면 원래 이름 그대로다.
 *
 * <p>{@code getName} 은 건드리지 않는다. 명령어 대상·귓속말·스코어보드가 그걸 쓴다.
 */
@Mixin(Player.class)
public abstract class PlayerDisplayNameMixin {

    @ModifyArg(
            method = "getDisplayName",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/scores/PlayerTeam;formatNameForTeam(Lnet/minecraft/world/scores/Team;Lnet/minecraft/network/chat/Component;)Lnet/minecraft/network/chat/MutableComponent;"),
            index = 1
    )
    private Component servermod$styledName(Component name) {

        Component styled = NameStyles.styledName((Player) (Object) this);

        return styled == null ? name : styled;
    }
}
