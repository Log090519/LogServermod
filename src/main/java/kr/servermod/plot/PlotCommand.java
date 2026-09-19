package kr.servermod.plot;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import kr.servermod.gui.GuiItems;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.players.NameAndId;

import java.util.Map;

/**
 * /plot        — 부지 관리 화면을 연다 (레거시는 NPC 우클릭, NPC 이식 전이라 명령어로)
 * /plot status — 32개 구획 소유 현황 (전체 공개, 레거시와 동일)
 *
 * 경매 서브커맨드(auction …)는 경매 이식 때 붙인다.
 */
public final class PlotCommand {

    private PlotCommand() {
    }

    public static void register(
            CommandDispatcher<CommandSourceStack> dispatcher,
            PlotManager plots
    ) {
        dispatcher.register(
                Commands.literal("plot")
                        .executes(ctx -> open(ctx.getSource(), plots))
                        .then(Commands.literal("status")
                                .executes(ctx -> status(ctx.getSource(), plots)))
        );
    }

    private static int open(CommandSourceStack source, PlotManager plots)
            throws CommandSyntaxException {

        PlotGui.open(source.getPlayerOrException(), plots);
        return 1;
    }

    private static int status(CommandSourceStack source, PlotManager plots) {

        int owned = 0;

        source.sendSuccess(() -> Component.literal("===== 부지 현황 =====")
                .withStyle(ChatFormatting.GOLD), false);

        for (Map.Entry<Integer, Plot> entry : plots.getPlots().entrySet()) {

            Plot plot = entry.getValue();

            if (!plot.isOwned()) {
                continue;
            }

            owned++;

            String name = source.getServer().getPlayerList().getPlayers().stream()
                    .filter(p -> p.getUUID().equals(plot.getOwner()))
                    .map(p -> p.nameAndId().name())
                    .findFirst()
                    .orElseGet(() -> plot.getOwner().toString());

            source.sendSuccess(() -> Component.literal("- ")
                    .withStyle(ChatFormatting.DARK_GRAY)
                    .append(Component.literal(plot.getId() + "번")
                            .withStyle(ChatFormatting.WHITE))
                    .append(GuiItems.gray(" : "))
                    .append(Component.literal(name).withStyle(ChatFormatting.YELLOW)), false);
        }

        int total = plots.getPlots().size();
        int free = total - owned;

        source.sendSuccess(() -> GuiItems.gray(
                "소유 " + (total - free) + "개 / 빈 부지 " + free + "개 (전체 " + total + "개)"), false);

        return owned;
    }
}
