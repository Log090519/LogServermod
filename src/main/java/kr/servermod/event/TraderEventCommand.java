package kr.servermod.event;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.context.CommandContext;
import kr.servermod.npc.NpcPosition;
import net.minecraft.ChatFormatting;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.IdentifierArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;

/**
 * 떠돌이 상인 이벤트 — 관리자 전용.
 *
 * <pre>
 * /상인이벤트                    지금 상태(오늘의 도전 과제·자정까지 남은 시간, 오늘 왔는지, 자리)
 * /상인이벤트 위치               선 자리·보는 방향으로 상인 자리를 옮긴다(기본은 사용자가 정한 마을 좌표)
 * /상인이벤트 시작 [도전 과제]   지금 연다(minecraft:nether/return_to_sender … 없으면 아무거나). 그날의 한 번으로 친다
 * /상인이벤트 끝                 지금 끝낸다
 * </pre>
 */
public final class TraderEventCommand {

    private TraderEventCommand() {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher, TraderEvent event) {

        dispatcher.register(Commands.literal("상인이벤트")
                .requires(source -> source.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER))
                .executes(ctx -> status(ctx, event))
                .then(Commands.literal("위치").executes(ctx -> {
                    ServerPlayer player = ctx.getSource().getPlayerOrException();
                    NpcPosition at = new NpcPosition(player.getX(), player.getY(), player.getZ(), player.getYRot());
                    event.setPlace(at);
                    ok(ctx, "떠돌이 상인 자리를 " + at.describe() + " 로 옮겼습니다.");
                    return 1;
                }))
                .then(Commands.literal("시작")
                        .executes(ctx -> start(ctx, event, null))
                        .then(Commands.argument("도전과제", IdentifierArgument.id())
                                .suggests((ctx, builder) -> SharedSuggestionProvider.suggestResource(
                                        event.challenges().stream().map(AdvancementHolder::id), builder))
                                .executes(ctx -> {
                                    AdvancementHolder challenge = event.challenges().stream()
                                            .filter(holder -> holder.id().equals(IdentifierArgument.getId(ctx, "도전과제")))
                                            .findFirst().orElse(null);
                                    if (challenge == null) {
                                        ctx.getSource().sendFailure(Component.literal("그런 도전 과제는 없습니다(보라색 도전만)."));
                                        return 0;
                                    }
                                    return start(ctx, event, challenge);
                                })))
                .then(Commands.literal("끝").executes(ctx -> {
                    if (!event.end()) {
                        ctx.getSource().sendFailure(Component.literal("진행 중인 이벤트가 없습니다."));
                        return 0;
                    }
                    ok(ctx, "떠돌이 상인을 보냈습니다.");
                    return 1;
                })));
    }

    private static int start(CommandContext<CommandSourceStack> ctx, TraderEvent event, AdvancementHolder challenge) {

        return switch (event.start(challenge)) {
            case STARTED -> 1;
            case ALREADY_RUNNING -> {
                ctx.getSource().sendFailure(Component.literal("이미 와 있습니다. 먼저 /상인이벤트 끝"));
                yield 0;
            }
            case NO_CHALLENGE -> {
                ctx.getSource().sendFailure(Component.literal("서버에 도전 과제가 하나도 없습니다."));
                yield 0;
            }
        };
    }

    private static int status(CommandContext<CommandSourceStack> ctx, TraderEvent event) {

        AdvancementHolder challenge = event.challenge();

        if (challenge != null) {
            ctx.getSource().sendSuccess(() -> Component.literal("진행 중: ").withStyle(ChatFormatting.GREEN)
                    .append(TraderEvent.tag(challenge))
                    .append(Component.literal(" · 자정까지 " + minutes(event.msLeft()) + " · 해낸 사람 "
                            + event.doneCount() + "명").withStyle(ChatFormatting.GREEN)), false);
        } else if (event.openedToday()) {
            ok(ctx, "오늘은 이미 다녀갔습니다. 내일 다시 매시 정각에 " + (int) (TraderEvent.CHANCE * 100) + "% 확률로 옵니다.");
        } else {
            ok(ctx, "아직 안 왔습니다. 매시 정각에 " + (int) (TraderEvent.CHANCE * 100) + "% 확률로 옵니다(하루 한 번).");
        }

        ok(ctx, "부탁 후보: 도전 과제 " + event.challenges().size() + "개 · 상인 자리: " + event.place().describe()
                + " · 방향 " + event.place().yaw());
        return 1;
    }

    private static String minutes(long ms) {
        long total = Math.max(1, (ms + 59_999) / 60_000);
        return total >= 60 ? total / 60 + "시간 " + total % 60 + "분" : total + "분";
    }

    private static void ok(CommandContext<CommandSourceStack> ctx, String text) {
        ctx.getSource().sendSuccess(() -> Component.literal(text).withStyle(ChatFormatting.GREEN), false);
    }
}
