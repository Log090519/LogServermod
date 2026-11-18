package kr.servermod.gui;

import kr.servermod.enchant.EnchantWindow;
import kr.servermod.reinforce.ReinforceWindow;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.inventory.EnchantmentMenu;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 마법부여대 · 모루 창의 옆 탭(11-16 사용자: "보조 손에 드는 방식이 아닌 GUI에 버튼을 추가해 전용 GUI를 띄우는 방식").
 *
 * <p>바닐라 창 오른쪽 바깥에 탭 — 위는 바닐라 창, 아래는 우리 창(특별 부여 / 추가 강화, 모루엔 셋째로 강화석 가공 — 1.6.0). 아래 탭을 누르면
 * {@link StationTabPayload} 가 오고, 우리 창의 위 탭을 누르면 창이 {@link #back} 을 불러 바닐라 창으로 돌아간다.
 *
 * <p>어느 블록 앞인지는 마지막에 누른 마법부여대 · 모루를 적어 둔 것으로 안다({@link #note}). 적어 둔 것만으론 열지 않는다 —
 * 그 바닐라 창이 정말 열려 있어야(로비처럼 막힌 곳은 창이 안 열린다) 하고, 돌아갈 땐 그 블록이 그대로 있고 가까워야 한다.
 */
public final class StationTabs {

    /** 돌아갈 때 블록까지 이만큼(블록) 안이어야 한다 — 다른 창의 거리와 같다. */
    private static final double REACH = 8.0;

    private record Spot(ResourceKey<Level> level, BlockPos pos, boolean anvil) {
    }

    private static final Map<UUID, Spot> SPOTS = new HashMap<>();

    private StationTabs() {
    }

    /** 마법부여대 · 모루를 눌렀다 — 창이 열릴지는 아직 모른다. */
    public static void note(ServerPlayer player, BlockPos pos, boolean anvil) {
        SPOTS.put(player.getUUID(), new Spot(player.level().dimension(), pos.immutable(), anvil));
    }

    public static void forget(ServerPlayer player) {
        SPOTS.remove(player.getUUID());
    }

    /** 바닐라 창의 아래 탭. 서버 스레드에서 돈다. */
    public static void handle(ServerPlayer player, StationTabPayload payload) {

        boolean anvil = payload.kind() == StationTabPayload.REINFORCE || payload.kind() == StationTabPayload.PROCESS;
        Spot spot = SPOTS.get(player.getUUID());

        // 그 바닐라 창이 지금 열려 있을 때만 — 신호만 보내 아무 데서나 여는 걸 막는다
        boolean menu = anvil ? player.containerMenu instanceof AnvilMenu
                : payload.kind() == StationTabPayload.ENCHANT && player.containerMenu instanceof EnchantmentMenu;

        if (!menu || spot == null || spot.anvil() != anvil || !stands(player, spot)) {
            Sounds.deny(player);
            return;
        }

        // 닫기 신호 없이 서버 쪽만 닫는다(칸에 둔 것은 가방으로 돌아온다) — 신호를 보내면 클라이언트가 창을 한 번 닫으며
        // 마우스가 가운데로 튄다. 클라이언트는 우리 창 신호를 받을 때 자기 쪽 바닐라 창을 정리한다
        player.doCloseContainer();

        boolean opened = payload.kind() == StationTabPayload.PROCESS ? kr.servermod.shop.ProcessWindow.open(player)
                : anvil ? ReinforceWindow.open(player, true) : EnchantWindow.open(player, true);

        if (!opened) {
            // 우리 창을 못 여는 클라이언트면 바닐라 창이 떠 있는 채로 남지 않게 닫기 신호를 보낸다
            player.closeContainer();
        }
    }

    /** 우리 창의 위 탭 — 적어 둔 블록의 바닐라 창을 다시 연다. 못 열면 false. */
    public static boolean back(ServerPlayer player) {

        Spot spot = SPOTS.get(player.getUUID());

        if (spot == null || !stands(player, spot)) {
            return false;
        }

        BlockState state = player.level().getBlockState(spot.pos());
        var provider = state.getMenuProvider(player.level(), spot.pos());

        return provider != null && player.openMenu(provider).isPresent();
    }

    /** 적어 둔 블록이 그대로 있고, 같은 월드에서 가까운지. */
    private static boolean stands(ServerPlayer player, Spot spot) {

        if (player.level().dimension() != spot.level()
                || player.position().distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(spot.pos())) > REACH * REACH) {
            return false;
        }

        BlockState state = player.level().getBlockState(spot.pos());

        return spot.anvil() ? state.is(BlockTags.ANVIL) : state.is(Blocks.ENCHANTING_TABLE);
    }
}
