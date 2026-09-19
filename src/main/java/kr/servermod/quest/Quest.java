package kr.servermod.quest;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

/**
 * 퀘스트 한 건의 정의. 설정 파일에서 읽어 만들고, 이후로는 바뀌지 않는다.
 *
 * @param key        난이도 안에서의 키 ({@code wheat} 등)
 * @param item       COLLECT/BREAK 의 대상 아이템. KILL 이면 null
 * @param entityType KILL 의 대상 몹. 나머지면 null
 */
public record Quest(
        String key,
        Difficulty difficulty,
        String title,
        String target,
        Type type,
        Item item,
        EntityType<?> entityType,
        int amount,
        long reward
) {

    public enum Type {
        /** 땅에 떨어진 아이템을 주웠을 때 */
        COLLECT,
        /** 블록을 부쉈을 때 */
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

        if (item != null) {
            return item;
        }

        return switch (type) {
            case KILL -> Items.IRON_SWORD;
            case BREAK -> Items.DIAMOND_PICKAXE;
            case COLLECT -> Items.CHEST;
        };
    }

    /** 이 퀘스트가 방금 일어난 행동과 맞는지. */
    public boolean matches(Type eventType, Item eventItem, EntityType<?> eventEntity) {

        if (type != eventType) {
            return false;
        }

        return switch (type) {
            case COLLECT, BREAK -> item != null && item == eventItem;
            case KILL -> entityType != null && entityType == eventEntity;
        };
    }
}
