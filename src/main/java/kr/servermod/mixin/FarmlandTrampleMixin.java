package kr.servermod.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import kr.servermod.enchant.ArmorEffects;
import kr.servermod.lobby.LobbyProtection;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.FarmlandBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * 밭 밟기 막기(10-24 사용자 "퀘스트 집 작물이 보호는 되는데 밟으면 부서진다") — 부수기는 막혀도 밭에 떨어지면 바닐라가 흙으로
 * 바꿔 위 작물이 떨어졌다. 로비에서는 흙으로 안 바뀐다(떨어진 피해는 그대로). 부지 · 부지 월드는 10-27 에 없앴다.
 * 어디서 막는지는 {@link LobbyProtection#noTrample}. 신발에 「농사꾼의 감각」(1.7.0)이 있으면 어디서든 안 바뀐다.
 */
@Mixin(FarmlandBlock.class)
public abstract class FarmlandTrampleMixin {

    @WrapOperation(method = "fallOn", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/FarmlandBlock;turnToDirt(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;)V"))
    private void servermod$noTrample(Entity entity, BlockState state, Level level, BlockPos pos, Operation<Void> original) {
        if (!LobbyProtection.noTrample(level, pos) && !ArmorEffects.farmerSense(entity)) {
            original.call(entity, state, level, pos);
        }
    }
}
