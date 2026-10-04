package kr.servermod.quest;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.List;

/**
 * 퀘스트 한 건의 정의. 설정 파일에서 읽어 만들고, 이후로는 바뀌지 않는다.
 *
 * @param key        난이도 안에서의 키 ({@code wheat} 등)
 * @param items      DELIVER/BREAK 의 대상 아이템. 여럿이면 그중 아무거나 인정한다(원목 아홉 종 등).
 *                   KILL 이면 비어 있다. 첫 번째가 창의 아이콘이 된다
 * @param entityType KILL 의 대상 몹. 나머지면 null
 */
public record Quest(
        String key,
        Difficulty difficulty,
        String title,
        String target,
        Type type,
        List<Item> items,
        EntityType<?> entityType,
        int amount,
        long reward
) {

    public enum Type {
        /**
         * 모아 와서 퀘스트 창에서 낸다. 낸 만큼 가방에서 빠지고 진행도가 오른다.
         *
         * <p>예전 "수집"(땅에 떨어진 것을 주울 때 셈)을 바꿨다(10-04 사용자 결정). 줍기로 세면
         * 버렸다 다시 줍기, 당근 심고 바로 부숴 줍기, 원목 놓고 부숴 줍기로 한 개만 가지고 채울 수
         * 있었고, 거꾸로 화로에서 꺼낸 철·금 주괴는 줍기가 아니라 아예 안 셌다.
         */
        DELIVER,
        /** 블록을 부쉈을 때. 플레이어가 놓은 블록은 세지 않는다({@link PlacedBlocks}). */
        BREAK,
        /** 몹을 처치했을 때 */
        KILL
    }

    /** {@code easy.wheat} 형태의 전체 ID. DB 에 이 문자열이 저장된다. */
    public String id() {
        return difficulty.key() + "." + key;
    }

    /** GUI 에 띄울 아이콘. 대상 아이템이 있으면 그걸 쓰고, 없으면 유형별 기본값. */
    public Item icon() {

        if (!items.isEmpty()) {
            return items.getFirst();
        }

        return switch (type) {
            case KILL -> Items.IRON_SWORD;
            case BREAK -> Items.DIAMOND_PICKAXE;
            case DELIVER -> Items.CHEST;
        };
    }

    /** 납품 퀘스트가 이 아이템을 받는지. */
    public boolean accepts(ItemStack stack) {
        return type == Type.DELIVER && !stack.isEmpty() && items.contains(stack.getItem());
    }

    /** 이 퀘스트가 방금 일어난 행동(부수기·처치)과 맞는지. 납품은 창에서 따로 한다. */
    public boolean matches(Type eventType, Item eventItem, EntityType<?> eventEntity) {

        if (type != eventType) {
            return false;
        }

        return switch (type) {
            case BREAK -> eventItem != null && items.contains(eventItem);
            case KILL -> entityType != null && entityType == eventEntity;
            case DELIVER -> false;
        };
    }
}
