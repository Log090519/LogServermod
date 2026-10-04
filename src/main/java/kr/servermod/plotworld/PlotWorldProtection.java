package kr.servermod.plotworld;

import kr.servermod.gui.GuiItems;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/**
 * 부지 월드 보호. 1차 부지보다 엄격하다 — <b>내 부지 밖에서는 아무것도 못 건드린다.</b>
 *
 * <ul>
 *   <li>블록 부수기·놓기 — 내 부지 안에서만</li>
 *   <li>블록 우클릭(상자·문·도구로 길 내기 등) — 내 부지 안에서만. 남의 상자를 열 수 없다</li>
 *   <li>양동이 — 내 부지 안에서만. 물·용암이 부지 밖으로 흐르는 건 {@code FluidSpreadMixin} 이 막는다</li>
 *   <li>액자·갑옷 거치대 같은 엔티티 — 내 부지 안의 것만</li>
 *   <li>TNT·엔드 수정·리스폰 정박기·TNT 광산 수레 — 아예 못 쓴다. 폭발은 폭 4 도로를 넘어 이웃 부지를 깬다</li>
 *   <li>피스톤·발사기 — 부지 밖 블록을 밀거나 끌어오거나 부지 밖으로 쏘지 못한다 ({@code PistonStayInPlotMixin}·{@code DispenserStayInPlotMixin})</li>
 * </ul>
 *
 * <p>1차 부지(본 월드)는 레거시 규칙 그대로 블록 설치·파괴만 막는다 — 거기는 건드리지 않았다.
 * 관리자(OP)는 전부 우회한다.
 */
final class PlotWorldProtection {

    private final PlotWorldManager manager;

    PlotWorldProtection(PlotWorldManager manager) {
        this.manager = manager;
    }

    void register() {

        PlayerBlockBreakEvents.BEFORE.register((level, player, pos, state, blockEntity) ->
                !PlotWorldManager.isPlotWorld(level) || allowed(player, pos, "여기서는 블록을 부술 수 없습니다."));

        UseBlockCallback.EVENT.register((player, level, hand, hit) -> {

            if (level.isClientSide() || !PlotWorldManager.isPlotWorld(level)) {
                return InteractionResult.PASS;
            }

            ItemStack stack = player.getItemInHand(hand);

            if (isForbidden(stack) && !isAdmin(player)) {
                deny(player, "부지 월드에서는 폭발하는 물건을 쓸 수 없습니다.");
                resync(player, level, hit.getBlockPos(), hit.getBlockPos().relative(hit.getDirection()));
                return InteractionResult.FAIL;
            }

            // 블록을 놓을 때는 놓이는 자리가, 그 밖의 우클릭은 누른 블록이 내 부지여야 한다
            BlockPos target = stack.getItem() instanceof BlockItem ? placePosition(level, hit) : hit.getBlockPos();

            if (allowed(player, target, "내 부지 안에서만 할 수 있습니다.")) {
                return InteractionResult.PASS;
            }

            resync(player, level, hit.getBlockPos(), target);
            return InteractionResult.FAIL;
        });

        UseItemCallback.EVENT.register((player, level, hand) -> {

            if (level.isClientSide() || !PlotWorldManager.isPlotWorld(level)) {
                return InteractionResult.PASS;
            }

            ItemStack stack = player.getItemInHand(hand);

            if (isForbidden(stack) && !isAdmin(player)) {
                deny(player, "부지 월드에서는 폭발하는 물건을 쓸 수 없습니다.");
                return InteractionResult.FAIL;
            }

            if (!(stack.getItem() instanceof BucketItem)) {
                return InteractionResult.PASS;
            }

            // 양동이는 블록 우클릭이 아니라 "쓰기"로 들어온다. 바라보는 블록과 그 앞칸을 둘 다 본다
            HitResult hit = player.pick(player.blockInteractionRange(), 0.0F, true);

            if (!(hit instanceof BlockHitResult blockHit) || hit.getType() != HitResult.Type.BLOCK) {
                return InteractionResult.PASS;
            }

            BlockPos clicked = blockHit.getBlockPos();
            BlockPos front = clicked.relative(blockHit.getDirection());

            if (allowed(player, clicked, "내 부지 안에서만 양동이를 쓸 수 있습니다.")
                    && (isInOwnPlot(player, front) || isAdmin(player))) {
                return InteractionResult.PASS;
            }

            return InteractionResult.FAIL;
        });

        UseEntityCallback.EVENT.register((player, level, hand, entity, hit) ->
                checkEntity(player, level, entity));

        AttackEntityCallback.EVENT.register((player, level, hand, entity, hit) ->
                checkEntity(player, level, entity));
    }

    /** 액자·갑옷 거치대·그림·수레 — 내 부지 안의 것만. 사람과 NPC 는 이 검사와 상관없다. */
    private InteractionResult checkEntity(Player player, Level level, Entity entity) {

        if (level.isClientSide() || !PlotWorldManager.isPlotWorld(level)
                || entity instanceof Player || entity instanceof Villager) {
            return InteractionResult.PASS;
        }

        return allowed(player, entity.blockPosition(), "내 부지 안의 것만 만질 수 있습니다.")
                ? InteractionResult.PASS
                : InteractionResult.FAIL;
    }

    private static boolean isForbidden(ItemStack stack) {
        return stack.is(Items.TNT) || stack.is(Items.END_CRYSTAL)
                || stack.is(Items.RESPAWN_ANCHOR) || stack.is(Items.TNT_MINECART);
    }

    private boolean allowed(Player player, BlockPos pos, String message) {

        if (!(player instanceof ServerPlayer serverPlayer) || isAdmin(player)) {
            return true;
        }

        if (isInOwnPlot(player, pos)) {
            return true;
        }

        deny(serverPlayer, message);
        return false;
    }

    private boolean isInOwnPlot(Player player, BlockPos pos) {
        PlotWorld.Cell cell = PlotWorld.plotAt(pos);
        return cell != null && manager.isOwner(player.getUUID(), cell);
    }

    private static boolean isAdmin(Player player) {
        return player instanceof ServerPlayer serverPlayer
                && serverPlayer.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER);
    }

    private static void deny(Player player, String message) {
        if (player instanceof ServerPlayer serverPlayer) {
            serverPlayer.sendOverlayMessage(GuiItems.text(message, ChatFormatting.RED));
        }
    }

    /** 1차 부지 보호와 같은 이유 — 잔디처럼 대체되는 블록을 누르면 그 자리에 놓인다. */
    private static BlockPos placePosition(Level level, BlockHitResult hit) {

        BlockPos clicked = hit.getBlockPos();

        if (level.getBlockState(clicked).canBeReplaced()) {
            return clicked;
        }

        return clicked.relative(hit.getDirection());
    }

    /** 막은 뒤 클라이언트가 미리 그린 블록·줄어든 손을 되돌린다(1차 보호의 resync 와 같다). */
    private static void resync(Player player, Level level, BlockPos clicked, BlockPos other) {

        if (!(player instanceof ServerPlayer serverPlayer)) {
            return;
        }

        serverPlayer.connection.send(new ClientboundBlockUpdatePacket(level, clicked));
        serverPlayer.connection.send(new ClientboundBlockUpdatePacket(level, other));
        serverPlayer.inventoryMenu.sendAllDataToRemote();
    }
}
