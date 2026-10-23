package kr.servermod;

import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.portal.TeleportTransition;

/**
 * {@code /home} — 관리자가 월드 스폰으로 바로 돌아간다(10-24 사용자). 다른 월드(바다 · 부지 · 대결장)에 있어도 본 월드 스폰으로.
 * 귀환 주문서의 "스폰으로"와 같은 자리지만 기다림 · 주문서 없이 바로.
 */
public final class HomeCommand {

    private HomeCommand() {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("home")
                .requires(source -> source.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER))
                .executes(ctx -> {
                    ServerPlayer player = ctx.getSource().getPlayerOrException();
                    player.teleport(TeleportTransition.createDefault(player, TeleportTransition.DO_NOTHING));
                    player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                            SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.6f, 1.2f);
                    ctx.getSource().sendSuccess(() -> Component.literal("스폰으로 돌아왔습니다.")
                            .withStyle(ChatFormatting.GREEN), false);
                    return 1;
                }));
    }
}
