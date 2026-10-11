package kr.servermod.name;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import kr.servermod.gui.ChestGui;
import kr.servermod.shop.ShopWindow;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.GameProfileArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.server.players.NameAndId;

/**
 * <pre>
 * /칭호                              이름 꾸미기 창 (관리자 — 플레이어는 상점의 이름 꾸미기, 10-11 사용자)
 * /칭호 grant &lt;플레이어&gt; &lt;칭호 id&gt;   칭호 주기 (관리자)
 * /칭호 revoke &lt;플레이어&gt; &lt;칭호 id&gt;  칭호 뺏기 (관리자)
 * </pre>
 *
 * <p>처음엔 가진 것끼리 바꿔 끼려고 매번 상점 주민을 찾아가게 할 이유는 없다고 누구나 쓰게 했는데, 10-11 사용자가
 * {@code /시즌패스} 처럼 관리자 전용으로 돌렸다 — 플레이어는 상점 창의 "이름 꾸미기"에서 바꾼다.
 *
 * <p>칭호 id 가 영어인 이유: 브리가디어 낱말 인자는 영문·숫자만 받는다. 자동 완성이
 * 목록을 보여주므로 외울 필요는 없다.
 */
public final class NameStyleCommand {

    private NameStyleCommand() {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher, NameStyleManager styles) {

        dispatcher.register(
                Commands.literal("칭호")
                        .requires(NameStyleCommand::isAdmin)
                        .executes(ctx -> {
                            // 우리 모드가 있으면 전용 상점 창의 이름 꾸미기(10-09), 아니면 예전 상자 창
                            var player = ctx.getSource().getPlayerOrException();
                            if (!ShopWindow.openNames(player)) {
                                ChestGui.open(player, new NameStyleGui.Main(styles, null));
                            }
                            return 1;
                        })
                        .then(Commands.literal("grant")
                                .requires(NameStyleCommand::isAdmin)
                                .then(Commands.argument("target", GameProfileArgument.gameProfile())
                                        .then(Commands.argument("title", StringArgumentType.word())
                                                .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(
                                                        TitleCatalog.ALL.stream().map(Title::id), builder))
                                                .executes(ctx -> grant(ctx, styles, true)))))
                        .then(Commands.literal("revoke")
                                .requires(NameStyleCommand::isAdmin)
                                .then(Commands.argument("target", GameProfileArgument.gameProfile())
                                        .then(Commands.argument("title", StringArgumentType.word())
                                                .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(
                                                        TitleCatalog.ALL.stream().map(Title::id), builder))
                                                .executes(ctx -> grant(ctx, styles, false)))))
        );
    }

    private static boolean isAdmin(CommandSourceStack source) {
        return source.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER);
    }

    private static int grant(CommandContext<CommandSourceStack> ctx, NameStyleManager styles, boolean give)
            throws CommandSyntaxException {

        String id = StringArgumentType.getString(ctx, "title");
        Title title = TitleCatalog.byId(id);

        if (title == null) {
            ctx.getSource().sendFailure(Component.literal("없는 칭호입니다: " + id));
            return 0;
        }

        int changed = 0;

        for (NameAndId target : GameProfileArgument.getGameProfiles(ctx, "target")) {

            boolean done = give ? styles.grant(target.id(), id) : styles.revoke(target.id(), id);

            if (!done) {
                ctx.getSource().sendFailure(Component.literal(target.name()
                        + (give ? "님은 이미 " : "님은 ") + "[" + title.text() + "]"
                        + (give ? " 칭호를 가지고 있습니다." : " 칭호가 없습니다.")));
                continue;
            }

            changed++;

            ctx.getSource().sendSuccess(() -> Component.literal(target.name() + "님")
                    .withStyle(ChatFormatting.WHITE)
                    .append(Component.literal(give ? "에게 " : "에게서 ").withStyle(ChatFormatting.GRAY))
                    .append(title.tag())
                    .append(Component.literal(give ? " 칭호를 줬습니다." : " 칭호를 거뒀습니다.")
                            .withStyle(ChatFormatting.GRAY)), true);
        }

        return changed;
    }
}
