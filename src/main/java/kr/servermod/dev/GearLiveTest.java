package kr.servermod.dev;

import kr.servermod.enchant.EnchantManager;
import kr.servermod.enchant.SpecialEnchant;
import kr.servermod.enchant.SpecialEnchants;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LadderBlock;

import java.util.List;
import java.util.Set;

/**
 * /selftest gearopen — 진짜 접속(게임 창)으로 방어구 특별 인챈트를 재 본다(1.7.0, 11-25 사용자 "클라이언트에서 켜서 직접 테스트").
 * 재빠른 몸놀림(사다리)은 사람 움직임을 클라이언트가 계산해서 자체 시험 봇으로는 못 본다 — 개발 클라이언트 {@code gearlive} 가 잰다.
 *
 * <p>접속한 첫 사람을 하늘 위 사다리 앞에 세우고 투구(돌머리) · 갑옷(더욱 단단하게 III) · 신발(신속한 접근 III) · 맨 바지를 입힌다.
 * {@link #SWAP_TICKS} 뒤에 바지를 재빠른 몸놀림 III 으로 바꾸고 사다리 밑으로 되돌린다 — 클라이언트는 그 앞뒤로 한 번씩 올라 본다.
 */
final class GearLiveTest {

    /** 처음 오르기(맨 바지)를 마칠 때까지 기다리는 틱. */
    static final int SWAP_TICKS = 220;

    private GearLiveTest() {
    }

    static int open(CommandSourceStack source, EnchantManager enchanting) {

        List<ServerPlayer> online = source.getServer().getPlayerList().getPlayers();
        if (online.isEmpty()) {
            source.sendFailure(Component.literal("접속한 사람이 없습니다"));
            return 0;
        }
        ServerPlayer player = online.getFirst();
        ServerLevel level = source.getServer().overworld();
        SpecialEnchants enchants = enchanting.enchants();

        // 하늘 위(땅 · 몹에 안 걸리게) — 돌 바닥 5x5, 동쪽에 돌 기둥, 그 서쪽 면에 사다리 16칸
        BlockPos base = level.getRespawnData().pos().offset(6, 0, 6).atY(200);
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                level.setBlockAndUpdate(base.offset(dx, -1, dz), Blocks.STONE.defaultBlockState());
                for (int dy = 0; dy < 18; dy++) {
                    level.setBlockAndUpdate(base.offset(dx, dy, dz), Blocks.AIR.defaultBlockState());
                }
            }
        }
        for (int dy = 0; dy < 16; dy++) {
            level.setBlockAndUpdate(base.offset(1, dy, 0), Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(base.offset(0, dy, 0), Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.WEST));
        }

        player.setGameMode(GameType.SURVIVAL);
        player.setHealth(player.getMaxHealth());
        player.setItemSlot(EquipmentSlot.HEAD, EnchantTest.tool(Items.IRON_HELMET, enchants, SpecialEnchant.STONE_HEAD, 3));
        player.setItemSlot(EquipmentSlot.CHEST, EnchantTest.tool(Items.IRON_CHESTPLATE, enchants, SpecialEnchant.STURDY, 3));
        player.setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.IRON_LEGGINGS));
        player.setItemSlot(EquipmentSlot.FEET, EnchantTest.tool(Items.IRON_BOOTS, enchants, SpecialEnchant.SWIFT_APPROACH, 3));
        toBottom(player, level, base);

        SelfTest.later(SWAP_TICKS, () -> {
            if (player.hasDisconnected()) {
                return;
            }
            player.setItemSlot(EquipmentSlot.LEGS, EnchantTest.tool(Items.IRON_LEGGINGS, enchants, SpecialEnchant.NIMBLE, 3));
            toBottom(player, level, base);
            source.sendSuccess(() -> Component.literal("[selftest] gearopen 바지를 재빠른 몸놀림 III 으로 바꿈"), false);
        });
        source.sendSuccess(() -> Component.literal("[selftest] gearopen " + player.getScoreboardName() + " 을 사다리 앞으로 " + base.toShortString()), false);
        return 1;
    }

    /** 사다리 칸 안, 기둥(동쪽)을 바라보게. */
    private static void toBottom(ServerPlayer player, ServerLevel level, BlockPos base) {
        player.teleportTo(level, base.getX() + 0.5, base.getY(), base.getZ() + 0.5, Set.of(), -90F, 0F, true);
        player.setDeltaMovement(0, 0, 0);
    }
}
