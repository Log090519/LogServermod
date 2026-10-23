package kr.servermod.pvp;

import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BoatItem;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.SpawnEggItem;

/**
 * 대결장 월드 보호 — 크리에이티브 관리자(OP)가 아니면 블록을 부수거나 놓거나 블록에 대고 쓰지 못한다(양동이 · 배 · 스폰 알도). 칼 · 활 ·
 * 먹기 · 진주처럼 허공에 쓰는 건 그대로. 막아도 안내는 띄우지 않는다(누가 봐도 안 되는 곳이라).
 */
public final class PvpProtection {

    public void register() {

        PlayerBlockBreakEvents.BEFORE.register((level, player, pos, state, blockEntity) ->
                !PvpArena.inWorld(level) || canBuild(player));

        UseBlockCallback.EVENT.register((player, level, hand, hit) -> {

            if (level.isClientSide() || !PvpArena.inWorld(level) || canBuild(player)) {
                return InteractionResult.PASS;
            }

            // 클라이언트가 미리 그린 블록 · 줄어든 손을 되돌린다
            if (player instanceof ServerPlayer serverPlayer) {
                serverPlayer.connection.send(new ClientboundBlockUpdatePacket(level, hit.getBlockPos()));
                serverPlayer.connection.send(new ClientboundBlockUpdatePacket(level,
                        hit.getBlockPos().relative(hit.getDirection())));
                serverPlayer.inventoryMenu.sendAllDataToRemote();
            }
            return InteractionResult.FAIL;
        });

        UseItemCallback.EVENT.register((player, level, hand) -> {

            if (level.isClientSide() || !PvpArena.inWorld(level) || canBuild(player)) {
                return InteractionResult.PASS;
            }

            Item item = player.getItemInHand(hand).getItem();
            return item instanceof BucketItem || item instanceof BoatItem || item instanceof SpawnEggItem
                    ? InteractionResult.FAIL : InteractionResult.PASS;
        });
    }

    /** 짓고 고칠 수 있는 사람 — 크리에이티브인 관리자만(10-24: 관리자도 서바이벌로 결투하다 벽을 부쉈다). */
    static boolean canBuild(Player player) {
        return isAdmin(player) && player.isCreative();
    }

    static boolean isAdmin(Player player) {
        return player instanceof ServerPlayer serverPlayer
                && serverPlayer.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER);
    }
}
