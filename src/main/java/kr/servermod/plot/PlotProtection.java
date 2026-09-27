package kr.servermod.plot;

import kr.servermod.gui.GuiItems;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;

import java.util.UUID;

/**
 * 남의 부지와 경계 블록을 보호한다. 레거시 PlotProtectionListener 대응.
 *
 * Bukkit 의 BlockBreakEvent / BlockPlaceEvent 가 Fabric 에는 없어서 다른 훅을 쓴다:
 * <ul>
 *   <li>파괴 → {@code PlayerBlockBreakEvents.BEFORE} (false 반환이 취소)
 *   <li>설치 → {@code UseBlockCallback} (FAIL 반환이 취소)
 * </ul>
 *
 * 설치 쪽에서 {@code BlockEvents.USE_ITEM_ON} 을 먼저 써봤는데 안 먹혔다.
 * 그건 "블록 자신의 우클릭 처리"({@code BlockState#useItemOn})를 감싸는 훅이라
 * 아이템으로 블록을 놓는 경로를 잡지 못한다. {@code UseBlockCallback} 이
 * 우클릭 처리 전체보다 앞에서 걸리는 올바른 지점이다.
 */
public final class PlotProtection {

    private final PlotManager plotManager;

    public PlotProtection(PlotManager plotManager) {
        this.plotManager = plotManager;
    }

    public void register() {

        // 1차 부지는 본 월드에만 있다. 네더·부지 월드의 같은 좌표까지 막으면 안 된다
        PlayerBlockBreakEvents.BEFORE.register((level, player, pos, state, blockEntity) ->
                level.dimension() != Level.OVERWORLD || allowed(player, pos,
                        "이 부지에서는 블록을 파괴할 수 없습니다.",
                        "부지의 경계는 파괴할 수 없습니다."));

        UseBlockCallback.EVENT.register((player, level, hand, hit) -> {

            if (level.isClientSide() || level.dimension() != Level.OVERWORLD) {
                return InteractionResult.PASS;
            }

            ItemStack stack = player.getItemInHand(hand);

            // 블록을 놓으려는 경우만 본다. 문 여닫기 같은 상호작용은 레거시와 동일하게 통과시킨다.
            if (!(stack.getItem() instanceof BlockItem)) {
                return InteractionResult.PASS;
            }

            BlockPos placePos = placePosition(level, hit);

            boolean ok = allowed(player, placePos,
                    "이 부지에서는 블록을 설치할 수 없습니다.",
                    "부지의 경계에는 블록을 설치할 수 없습니다.");

            if (ok) {
                return InteractionResult.PASS;
            }

            resync(player, level, hit.getBlockPos(), placePos);

            return InteractionResult.FAIL;
        });
    }

    /**
     * 블록이 실제로 놓일 자리.
     *
     * 잔디처럼 대체 가능한 블록을 클릭했으면 그 자리에 바로 놓이고, 아니면 클릭한 면의 바깥쪽에 놓인다.
     * 두 자리를 모두 검사하면 안 된다 — 내 부지에서 경계 돌의 옆면을 클릭해 내 땅에 블록을
     * 놓는 정상적인 경우까지 막힌다.
     */
    private static BlockPos placePosition(Level level, BlockHitResult hit) {

        BlockPos clicked = hit.getBlockPos();

        if (level.getBlockState(clicked).canBeReplaced()) {
            return clicked;
        }

        return clicked.relative(hit.getDirection());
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

    /**
     * 설치를 막은 뒤 클라이언트 상태를 되돌린다.
     *
     * 클라이언트는 우클릭하는 순간 "놓였다"고 미리 가정해서 손의 개수를 줄이고 블록을 그려버린다.
     * 서버가 취소만 하고 되돌려주지 않으면 그 예측이 화면에 남아, 블록이 사라진 것처럼 보이다가
     * 다음에 다른 곳을 클릭할 때 되살아나는 것처럼 보인다(실제로 아이템이 없어지진 않는다).
     */
    private static void resync(Player player, Level level, BlockPos clicked, BlockPos placePos) {

        if (!(player instanceof ServerPlayer serverPlayer)) {
            return;
        }

        // 손에 든 아이템 개수 되돌리기
        serverPlayer.containerMenu.sendAllDataToRemote();

        // 클라이언트가 미리 그려둔 유령 블록 지우기
        serverPlayer.connection.send(new ClientboundBlockUpdatePacket(level, clicked));

        if (!placePos.equals(clicked)) {
            serverPlayer.connection.send(new ClientboundBlockUpdatePacket(level, placePos));
        }
    }
}
