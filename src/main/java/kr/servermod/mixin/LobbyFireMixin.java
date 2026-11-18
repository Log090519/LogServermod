package kr.servermod.mixin;

import kr.servermod.lobby.LobbyProtection;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.FireBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 불이 로비({@link LobbyProtection}) 블록을 태우지 못하고, 로비 안 빈칸으로 번지지 못한다(1.6.0). 둑 안에 건축 허가 지역이 생겨
 * 마을 한가운데서 불을 피울 수 있게 돼서 — 허가 지역의 불이 옆 로비 건물을 태우던 길. 허가 지역 · 야생의 불은 바닐라 그대로.
 */
@Mixin(FireBlock.class)
public abstract class LobbyFireMixin {

    /** 옆 블록이 타서 없어지거나 불로 바뀌는 곳. */
    @Inject(method = "checkBurnOut", at = @At("HEAD"), cancellable = true)
    private void servermod$lobbyDoesNotBurn(Level level, BlockPos pos, int chance, RandomSource random, int age, CallbackInfo info) {
        if (LobbyProtection.protects(level, pos)) {
            info.cancel();
        }
    }

    /** 불이 번질 빈칸을 고르는 곳 — 로비 안이면 0(안 번짐). */
    @Inject(method = "getIgniteOdds(Lnet/minecraft/world/level/LevelReader;Lnet/minecraft/core/BlockPos;)I",
            at = @At("HEAD"), cancellable = true)
    private void servermod$noSpreadIntoLobby(LevelReader level, BlockPos pos, CallbackInfoReturnable<Integer> info) {
        if (level instanceof Level world && LobbyProtection.protects(world, pos)) {
            info.setReturnValue(0);
        }
    }
}
