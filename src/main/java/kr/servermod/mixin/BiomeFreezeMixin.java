package kr.servermod.mixin;

import kr.servermod.story.Expedition;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.biome.Biome;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 이야기 땅에서는 물이 저절로 얼지 않는다(10-30) — 프롤로그 얼음 바다(언 바다 생물 군계)의 얼음 구멍 · 난파선 둘레 물이 다시 얼었다.
 * 땅을 만들 때(월드 생성)는 Level 이 아니라서 그대로 언다. 어디서 막는지는 {@link Expedition#noFreeze}.
 */
@Mixin(Biome.class)
public abstract class BiomeFreezeMixin {

    @Inject(method = "shouldFreeze(Lnet/minecraft/world/level/LevelReader;Lnet/minecraft/core/BlockPos;Z)Z", at = @At("HEAD"), cancellable = true)
    private void servermod$noFreeze(LevelReader level, BlockPos pos, boolean mustBeAtEdge, CallbackInfoReturnable<Boolean> cir) {
        if (level instanceof Level real && Expedition.noFreeze(real.dimension())) {
            cir.setReturnValue(false);
        }
    }
}
