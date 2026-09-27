package kr.servermod.npc;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;

/**
 * <pre>
 * /npc list              세 NPC 의 좌표와 생사 확인
 * /npc create &lt;종류&gt;      서 있는 자리에 다시 세운다 (좌표도 저장)
 * /npc remove &lt;종류|all&gt;  치운다 (좌표 설정은 남는다)
 * /npc reload            설정 파일을 다시 읽는다
 * </pre>
 *
 * 전부 관리자 전용이다. 레거시의 {@code /npcremove} 를 대신한다.
 */
public final class NpcCommand {

    private NpcCommand() {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher,
                                NpcManager npcs) {

        var root = Commands.literal("npc")
                .requires(NpcCommand::isAdmin)
                .executes(ctx -> list(ctx.getSource(), npcs))
                .then(Commands.literal("list")
                        .executes(ctx -> list(ctx.getSource(), npcs)))
                .then(Commands.literal("reload")
                        .executes(ctx -> reload(ctx.getSource(), npcs)));

        var create = Commands.literal("create");
        var remove = Commands.literal("remove");

        for (NpcType type : NpcType.values()) {

            create.then(Commands.literal(type.id())
                    .executes(ctx -> create(ctx.getSource(), npcs, type)));

            remove.then(Commands.literal(type.id())
                    .executes(ctx -> remove(ctx.getSource(), npcs, type)));
        }

        remove.then(Commands.literal("all")
                .executes(ctx -> removeAll(ctx.getSource(), npcs)));

        dispatcher.register(root.then(create).then(remove));
    }

    private static boolean isAdmin(CommandSourceStack source) {
        return source.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER);
    }

    // =========================
    // 하위 명령
    // =========================

    private static int list(CommandSourceStack source, NpcManager npcs) {

        for (NpcType type : NpcType.values()) {

            NpcPosition position = npcs.positionOf(type);
            boolean present = npcs.isPresent(type);

            Component line = Component.empty()
                    .append(type.colored())
                    .append(Component.literal(" [" + type.worldName() + "]").withStyle(ChatFormatting.DARK_GRAY))
                    .append(Component.literal(" " + (position == null
                                    ? "좌표 없음"
                                    : position.describe()))
                            .withStyle(ChatFormatting.GRAY))
                    .append(Component.literal(present ? "  서 있음" : "  없음")
                            .withStyle(present ? ChatFormatting.GREEN : ChatFormatting.RED));

            source.sendSuccess(() -> line, false);
        }

        return NpcType.values().length;
    }

    private static int create(CommandSourceStack source, NpcManager npcs, NpcType type)
            throws CommandSyntaxException {

        ServerPlayer player = source.getPlayerOrException();

        if (!npcs.placeAt(player, type)) {
            source.sendFailure(Component.literal(type.displayName() + " NPC 는 "
                    + type.worldName() + "에서만 세울 수 있습니다."));
            return 0;
        }

        source.sendSuccess(() -> Component.empty()
                .append(type.colored())
                .append(Component.literal(" NPC 를 이 자리에 세웠습니다.")
                        .withStyle(ChatFormatting.GREEN)), true);

        return 1;
    }

    private static int remove(CommandSourceStack source, NpcManager npcs, NpcType type) {

        int removed = npcs.remove(type);

        source.sendSuccess(() -> Component.empty()
                .append(type.colored())
                .append(Component.literal(" NPC 를 " + removed + "명 치웠습니다.")
                        .withStyle(ChatFormatting.YELLOW)), true);

        return removed;
    }

    private static int removeAll(CommandSourceStack source, NpcManager npcs) {

        int removed = 0;

        for (NpcType type : NpcType.values()) {
            removed += npcs.remove(type);
        }

        int total = removed;

        source.sendSuccess(() -> Component
                .literal("NPC 를 모두 치웠습니다. (" + total + "명)")
                .withStyle(ChatFormatting.YELLOW), true);

        return total;
    }

    private static int reload(CommandSourceStack source, NpcManager npcs) {

        npcs.reload();

        source.sendSuccess(() -> Component
                .literal("NPC 설정을 다시 읽고 자리를 맞췄습니다.")
                .withStyle(ChatFormatting.GREEN), true);

        return 1;
    }
}
