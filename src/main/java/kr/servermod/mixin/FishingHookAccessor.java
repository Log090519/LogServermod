package kr.servermod.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.projectile.FishingHook;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

/** 바다 낚시 2배 시험(dev/VoyageTest) — 입질 기다림을 실제로 뽑아 본다. */
@Mixin(FishingHook.class)
public interface FishingHookAccessor {

    @Invoker("catchingFish")
    void servermod$catchingFish(BlockPos pos);

    @Accessor("timeUntilLured")
    int servermod$timeUntilLured();

    @Accessor("timeUntilLured")
    void servermod$setTimeUntilLured(int ticks);
}
