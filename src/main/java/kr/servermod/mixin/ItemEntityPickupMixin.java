package kr.servermod.mixin;

import kr.servermod.quest.QuestManager;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 아이템을 주웠을 때 퀘스트 진행도를 올린다 (레거시 {@code EntityPickupItemEvent} 대응).
 *
 * <p>Fabric API 에는 아이템 획득 이벤트가 없다 — {@code fabric-events-interaction-v0} 와
 * {@code fabric-entity-events-v1} 을 전부 뒤져도 없다. 그래서 이 모드의 유일한 믹스인이다.
 *
 * <p><b>왜 앞뒤로 두 번 끼워넣는가.</b> 처음엔 {@code ServerPlayer#take} 한 곳만 잡았는데,
 * take 가 불릴 때는 이미 {@code Inventory#add} 가 스택을 비운 뒤라서 종류가
 * {@code minecraft:air} 로 나왔다. 그래서 <b>들어가기 전에</b> 종류와 개수를 기억해 두고,
 * <b>나올 때</b> 실제로 몇 개가 빠져나갔는지 계산한다.
 *
 * <p>줍기에 성공했는지는 {@code isRemoved()} 로 가린다. 바닐라는 다 주웠으면 엔티티를
 * 지우고 나서 <i>표시용으로</i> 개수를 원래대로 되돌려놓기 때문에, 스택만 봐서는
 * "다 주웠다" 와 "하나도 못 주웠다" 가 똑같아 보인다.
 */
@Mixin(ItemEntity.class)
public class ItemEntityPickupMixin {

    @Unique
    private Item servermod$pickupItem;

    @Unique
    private int servermod$pickupCount;

    @Inject(method = "playerTouch", at = @At("HEAD"))
    private void servermod$rememberBeforePickup(Player player, CallbackInfo info) {

        ItemStack stack = ((ItemEntity) (Object) this).getItem();

        servermod$pickupItem = stack.getItem();
        servermod$pickupCount = stack.getCount();
    }

    @Inject(method = "playerTouch", at = @At("RETURN"))
    private void servermod$countQuestPickup(Player player, CallbackInfo info) {

        Item item = servermod$pickupItem;

        servermod$pickupItem = null;

        if (item == null || item == Items.AIR) {
            return;
        }

        if (!(player instanceof ServerPlayer serverPlayer)) {
            return;
        }

        ItemEntity self = (ItemEntity) (Object) this;

        // 전부 주웠으면 엔티티가 지워진다. 일부만 들어갔으면 남은 만큼이 스택에 남는다.
        int taken = self.isRemoved()
                ? servermod$pickupCount
                : servermod$pickupCount - self.getItem().getCount();

        if (taken <= 0) {
            return;
        }

        QuestManager quests = QuestManager.instance();

        if (quests == null) {
            return;
        }

        quests.onItemPickup(serverPlayer, item, taken);
    }
}
