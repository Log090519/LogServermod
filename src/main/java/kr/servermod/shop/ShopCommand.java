package kr.servermod.shop;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;

/**
 * /shop — 상점 화면을 연다.
 *
 * 레거시처럼 상점 NPC 를 우클릭해도 열리고, 명령어로도 열린다.
 * NPC 를 이식한 뒤에도 이 명령어는 남겨두면 테스트가 편하다.
 */
public final class ShopCommand {

    private ShopCommand() {
    }

    public static void register(
            CommandDispatcher<CommandSourceStack> dispatcher,
            ShopManager shop
    ) {
        dispatcher.register(
                Commands.literal("shop")
                        .executes(ctx -> open(ctx.getSource(), shop))
        );
    }

    private static int open(CommandSourceStack source, ShopManager shop)
            throws CommandSyntaxException {

        ShopGui.open(source.getPlayerOrException(), shop);
        return 1;
    }
}
