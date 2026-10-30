package kr.servermod.mixin;

import net.minecraft.world.entity.Display;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/**
 * 블록 표시 엔티티의 블록도 private 이다. 물속 레버({@code kr.servermod.story.StoryManager#pullLever})는 진짜 레버 블록이
 * 물에 쓸려 나가서 레버 모양 표시 + 상호작용 상자로 두고, 당기면 표시의 블록을 젖힌 레버로 바꾼다.
 */
@Mixin(Display.BlockDisplay.class)
public interface BlockDisplayAccessor {

    @Invoker("getBlockState")
    BlockState servermod$getBlockState();

    @Invoker("setBlockState")
    void servermod$setBlockState(BlockState state);
}
