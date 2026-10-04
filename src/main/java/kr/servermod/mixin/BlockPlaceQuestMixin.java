package kr.servermod.mixin;

import kr.servermod.quest.QuestManager;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 플레이어가 놓은 블록 자리를 퀘스트에 알린다 — 채굴 퀘스트가 "놓고 다시 부수기"를 세지 않게.
 *
 * <p>Fabric API 에는 블록 놓기 이벤트가 없다. {@code placeBlock} 은 자리를 조정한 뒤의 문맥을
 * 받으므로 {@code getClickedPos()} 가 실제로 놓인 자리다.
 */
@Mixin(BlockItem.class)
public abstract class BlockPlaceQuestMixin {

    @Inject(method = "placeBlock", at = @At("RETURN"))
    private void servermod$rememberPlaced(BlockPlaceContext context, BlockState state,
                                          CallbackInfoReturnable<Boolean> info) {

        if (!info.getReturnValueZ() || context.getPlayer() == null || context.getLevel().isClientSide()) {
            return;
        }

        QuestManager quests = QuestManager.instance();

        if (quests != null) {
            quests.onBlockPlaced(context.getLevel(), context.getClickedPos(), state);
        }
    }
}
