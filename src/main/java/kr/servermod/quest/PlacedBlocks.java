package kr.servermod.quest;

import it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/**
 * 플레이어가 놓은 블록 자리. 채굴 퀘스트가 "놓고 다시 부수기"를 세지 않게 한다
 * (흑요석 하나를 놓고 부수기를 서른두 번 하면 끝나던 것, 10-04).
 *
 * <p>채굴 퀘스트 대상(돌·흑요석 등)만 기억한다 — 건축 블록 전부를 들고 있을 이유가 없다.
 * 메모리에만 두고 재시작하면 잊는다. 재시작 전에 잔뜩 놓아 뒀다가 캐는 건 막지 못하지만,
 * 그만큼 손이 많이 가서 득이 거의 없다(사용자도 같은 판단). 너무 많아지면 오래된 것부터 버린다.
 *
 * <p>피스톤으로 밀린 블록은 자리가 바뀌어 다시 세진다. 그것까지 쫓지는 않는다.
 */
final class PlacedBlocks {

    private static final int MAX_PER_LEVEL = 200_000;

    private final Map<ResourceKey<Level>, LongLinkedOpenHashSet> placed = new HashMap<>();

    private Set<Item> tracked = Set.of();

    /** 채굴 퀘스트 목록이 바뀌면 부른다. 대상이 아닌 블록은 기억하지 않는다. */
    void track(Set<Item> items) {
        tracked = Set.copyOf(items);
    }

    void onPlaced(Level level, BlockPos pos, BlockState state) {

        if (!tracked.contains(state.getBlock().asItem())) {
            return;
        }

        LongLinkedOpenHashSet positions = placed.computeIfAbsent(level.dimension(),
                key -> new LongLinkedOpenHashSet());

        positions.add(pos.asLong());

        if (positions.size() > MAX_PER_LEVEL) {
            positions.removeFirstLong();
        }
    }

    /** 부순 자리가 놓은 블록이었는지. 맞으면 기록을 지운다 — 그 자리는 다시 자연 블록이 될 수 있다. */
    boolean consume(Level level, BlockPos pos) {
        LongLinkedOpenHashSet positions = placed.get(level.dimension());
        return positions != null && positions.remove(pos.asLong());
    }
}
