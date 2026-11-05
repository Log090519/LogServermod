package kr.servermod.pass;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.GameProfileArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.server.players.NameAndId;

/**
 * <pre>
 * /시즌패스 (/패스)                      패스 창 (관리자 — 플레이어는 인벤토리 단추로 연다, 10-10 사용자)
 * /시즌패스 지급 &lt;플레이어&gt;               유료 줄 열기 (관리자)
 * /시즌패스 회수 &lt;플레이어&gt;               유료 줄 닫기 (관리자)
 * /시즌패스 점수 &lt;플레이어&gt; &lt;점수&gt;        점수 더하기·빼기 (관리자, 보상·시험용)
 * </pre>
 *
 * <p>구매를 확인한 뒤 {@code 지급} 을 치면 된다(1.5.0 부터 "후원"이 아니라 "구매" — 받은 것이 있으면 구매다, 11-05). 접속하지 않은 사람에게도 된다.
 */
public final class SeasonPassCommand {

    private SeasonPassCommand() {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher, SeasonPassManager pass) {

        dispatcher.register(Commands.literal("시즌패스")
                .requires(SeasonPassCommand::isAdmin)
                .executes(ctx -> open(ctx, pass))
                .then(Commands.literal("지급")
                        .requires(SeasonPassCommand::isAdmin)
                        .then(Commands.argument("target", GameProfileArgument.gameProfile())
                                .executes(ctx -> premium(ctx, pass, true))))
                .then(Commands.literal("회수")
                        .requires(SeasonPassCommand::isAdmin)
                        .then(Commands.argument("target", GameProfileArgument.gameProfile())
                                .executes(ctx -> premium(ctx, pass, false))))
                .then(Commands.literal("점수")
                        .requires(SeasonPassCommand::isAdmin)
                        .then(Commands.argument("target", GameProfileArgument.gameProfile())
                                .then(Commands.argument("amount", IntegerArgumentType.integer(
                                                -SeasonPass.MAX_POINTS, SeasonPass.MAX_POINTS))
                                        .executes(ctx -> points(ctx, pass))))));

        dispatcher.register(Commands.literal("패스").requires(SeasonPassCommand::isAdmin).executes(ctx -> open(ctx, pass)));
    }

    private static boolean isAdmin(CommandSourceStack source) {
        return source.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER);
    }

    private static int open(CommandContext<CommandSourceStack> ctx, SeasonPassManager pass)
            throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        // 인벤토리 단추와 같은 창 — 우리 모드가 있으면 새 창
        if (!SeasonPassWindow.open(player)) {
            SeasonPassGui.open(player, pass);
        }
        return 1;
    }

    private static int premium(CommandContext<CommandSourceStack> ctx, SeasonPassManager pass, boolean on)
            throws CommandSyntaxException {

        int changed = 0;

        for (NameAndId target : GameProfileArgument.getGameProfiles(ctx, "target")) {

            if (!pass.setPremium(target.id(), on)) {
                ctx.getSource().sendFailure(Component.literal(target.name() + "님은 이미 유료 줄이 "
                        + (on ? "열려" : "닫혀") + " 있습니다."));
                continue;
            }

            changed++;
            ctx.getSource().sendSuccess(() -> Component.literal(target.name() + "님의 유료 줄을 "
                    + (on ? "열었습니다." : "닫았습니다.")).withStyle(ChatFormatting.GREEN), true);
        }

        return changed;
    }

    private static int points(CommandContext<CommandSourceStack> ctx, SeasonPassManager pass)
            throws CommandSyntaxException {

        int amount = IntegerArgumentType.getInteger(ctx, "amount");
        int changed = 0;

        for (NameAndId target : GameProfileArgument.getGameProfiles(ctx, "target")) {

            int now = pass.adjustPoints(target.id(), amount);
            changed++;

            ctx.getSource().sendSuccess(() -> Component.literal(target.name() + "님 시즌패스 점수 "
                    + (amount >= 0 ? "+" : "") + amount + " → " + now + "점 ("
                    + SeasonPass.tierOf(now) + "단계)").withStyle(ChatFormatting.GREEN), true);
        }

        return changed;
    }
}
