package kr.servermod.quest;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import kr.servermod.gui.GuiItems;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.permissions.Permissions;

/**
 * <pre>
 * /quest          퀘스트 화면
 * /quest reload   설정 파일 다시 읽기 (관리자)
 * </pre>
 *
 * NPC 이식 전이라 명령으로 연다.
 */
public final class QuestCommand {

    private QuestCommand() {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher,
                                QuestManager quests) {

        dispatcher.register(
                Commands.literal("quest")
                        .executes(ctx -> open(ctx.getSource(), quests))
                        .then(Commands.literal("reload")
                                .requires(source -> source.permissions()
                                        .hasPermission(Permissions.COMMANDS_GAMEMASTER))
                                .executes(ctx -> reload(ctx.getSource(), quests)))
        );
    }

    private static int open(CommandSourceStack source, QuestManager quests)
            throws CommandSyntaxException {

        QuestGui.open(source.getPlayerOrException(), quests);

        return 1;
    }

    private static int reload(CommandSourceStack source, QuestManager quests) {

        quests.reload();

        source.sendSuccess(() -> Component
                .literal("퀘스트 설정을 다시 읽었습니다. (" + quests.questCount() + "개)")
                .withStyle(ChatFormatting.GREEN), true);

        source.sendSuccess(() -> GuiItems.gray(
                "이미 배정된 퀘스트는 내일 초기화될 때 반영됩니다."), false);

        return quests.questCount();
    }
}
