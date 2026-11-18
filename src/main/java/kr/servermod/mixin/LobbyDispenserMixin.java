package kr.servermod.mixin;

import kr.servermod.lobby.LobbyProtection;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 로비({@link LobbyProtection}) 밖의 디스펜서가 바로 앞 로비 칸에 무언가 하지 못한다(1.6.0) — 건축 허가 지역 가장자리에서 로비를 향해
 * 용암 · 물 붓기, 불 붙이기, 블록 놓기 · 캐기 등. 디스펜서 앞이 로비가 아니면(허가 지역 · 야생) 그대로. 로비 안의 디스펜서도 그대로.
 * 공급기(DropperBlock)는 따로 덮어써서 여기 안 걸린다 — 아이템을 떨구거나 상자에 넣을 뿐이라 상관없다.
 */
@Mixin(DispenserBlock.class)
public abstract class LobbyDispenserMixin {

    @Inject(method = "dispenseFrom", at = @At("HEAD"), cancellable = true)
    private void servermod$notIntoLobby(ServerLevel level, BlockState state, BlockPos pos, CallbackInfo info) {
        BlockPos front = pos.relative(state.getValue(DispenserBlock.FACING));
        if (LobbyProtection.protects(level, front) && !LobbyProtection.protects(level, pos)) {
            info.cancel();
        }
    }
}
