package kr.servermod.mixin;

import kr.servermod.quest.QuestManager;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 아이템을 주웠을 때 퀘스트 진행도를 올린다 (레거시 {@code EntityPickupItemEvent} 대응).
 *
 * <p>Fabric API 에는 아이템 획득 이벤트가 없다 — {@code fabric-events-interaction-v0} 와
 * {@code fabric-entity-events-v1} 을 전부 뒤져도 없다. 그래서 이 모드의 유일한 믹스인이다.
 *
 * <p>{@code ItemEntity#playerTouch} 가 아니라 {@code ServerPlayer#take} 를 잡는 이유:
 * playerTouch 는 줍기에 실패해도(픽업 딜레이, 인벤토리 가득 참) 그냥 지나가고, 성공한
 * 개수는 지역 변수에만 있다. take 는 인벤토리에 실제로 들어간 뒤에만 개수와 함께 불린다.
 * 화살·경험치 구슬도 같은 메서드를 거치므로 {@link ItemEntity} 인지 확인한다.
 */
@Mixin(ServerPlayer.class)
public class ServerPlayerPickupMixin {

    @Inject(method = "take", at = @At("HEAD"))
    private void servermod$countQuestPickup(Entity entity, int amount, CallbackInfo info) {

        if (!(entity instanceof ItemEntity itemEntity)) {
            return;
        }

        QuestManager quests = QuestManager.instance();

        if (quests == null) {
            return;
        }

        // take 시점엔 스택이 이미 비워졌을 수 있지만 getItem() 은 종류를 그대로 돌려준다
        quests.onItemPickup((ServerPlayer) (Object) this, itemEntity.getItem().getItem(), amount);
    }
}
