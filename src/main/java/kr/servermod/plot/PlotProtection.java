package kr.servermod.plot;

import kr.servermod.gui.GuiItems;
import net.fabricmc.fabric.api.event.player.BlockEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;

import java.util.UUID;

/**
 * 남의 부지와 경계 블록을 보호한다. 레거시 PlotProtectionListener 대응.
 *
 * Bukkit 의 BlockBreakEvent / BlockPlaceEvent 가 Fabric 에는 없어서 다른 훅을 쓴다:
 * 파괴는 {@code PlayerBlockBreakEvents.BEFORE}, 설치는 {@code BlockEvents.USE_ITEM_ON}
 * (블록 아이템을 들고 우클릭한 경우만 걸러낸다).
 */
public final class PlotProtection {

    private final PlotManager plotManager;

    public PlotProtection(PlotManager plotManager) {
        this.plotManager = plotManager;
    }

    public void register() {

        PlayerBlockBreakEvents.BEFORE.register((level, player, pos, state, blockEntity) ->
                allowed(player, pos, "이 부지에서는 블록을 파괴할 수 없습니다.", "부지의 경계는 파괴할 수 없습니다."));

        BlockEvents.USE_ITEM_ON.register((stack, state, level, pos, player, hand, hit) -> {

            // 블록을 놓으려는 경우만 본다. 문 여닫기 같은 상호작용은 레거시와 동일하게 통과시킨다.
            if (!(stack.getItem() instanceof BlockItem)) {
                return InteractionResult.PASS;
            }

            // 실제로 블록이 놓일 자리는 클릭한 면의 바깥쪽이다
            BlockPos placePos = hit.getBlockPos().relative(hit.getDirection());

            boolean ok = allowed(player, placePos,
                    "이 부지에서는 블록을 설치할 수 없습니다.",
                    "부지의 경계에는 블록을 설치할 수 없습니다.");

            return ok ? InteractionResult.PASS : InteractionResult.FAIL;
        });
    }

    /**
     * @return 허용하면 true, 막으면 false (막을 때 안내 메시지도 보낸다)
     */
    private boolean allowed(Player player, BlockPos pos, String insideMessage, String boundaryMessage) {

        if (!(player instanceof ServerPlayer serverPlayer)) {
            return true;
        }

        // 관리자는 보호를 우회한다 (레거시의 isOp 대응)
        if (serverPlayer.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER)) {
            return true;
        }

        int x = pos.getX();
        int z = pos.getZ();

        if (!plotManager.isPlotArea(x, z)) {
            return true;
        }

        UUID uuid = serverPlayer.getUUID();

        // 같은 사람이 양쪽을 다 가진 내부 경계는 터도 된다
        if (plotManager.canModifyBoundary(x, z, uuid)) {
            return true;
        }

        Plot plot = plotManager.getPlotAt(x, z);

        if (plot != null) {

            if (plot.isOwner(uuid)) {
                return true;
            }

            deny(serverPlayer, insideMessage);
            return false;
        }

        // 부지 구역 안이지만 구획에 속하지 않음 = 경계 또는 외곽
        deny(serverPlayer, boundaryMessage);
        return false;
    }

    private static void deny(ServerPlayer player, String message) {
        player.sendSystemMessage(GuiItems.text(message, ChatFormatting.RED));
    }
}
