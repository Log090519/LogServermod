package kr.servermod.event;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import kr.servermod.npc.NpcPosition;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;

/**
 * 떠돌이 상인 이벤트 — 관리자 전용.
 *
 * <pre>
 * /상인이벤트              지금 상태(진행 중인 부탁·남은 시간, 다음 이벤트까지, 자리)
 * /상인이벤트 위치         선 자리를 상인 자리로 — 정해야 저절로 열린다
 * /상인이벤트 시작 [부탁]  지금 연다(부탁: iron, diamond … 없으면 아무거나)
 * /상인이벤트 끝           지금 끝낸다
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
                    ok(ctx, "떠돌이 상인 자리를 " + at.describe() + " 로 정했습니다. 이제 3~5시간마다 저절로 옵니다.");
                    return 1;
                }))
                .then(Commands.literal("시작")
                        .executes(ctx -> start(ctx, event, null))
                        .then(Commands.argument("부탁", StringArgumentType.word())
                                .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(
                                        TraderRequest.POOL.stream().map(TraderRequest::key), builder))
                                .executes(ctx -> {
                                    TraderRequest request = TraderRequest.byKey(StringArgumentType.getString(ctx, "부탁"));
                                    if (request == null) {
                                        ctx.getSource().sendFailure(Component.literal("그런 부탁은 없습니다."));
                                        return 0;
                                    }
                                    return start(ctx, event, request);
                                })))
                .then(Commands.literal("끝").executes(ctx -> {
                    if (!event.end()) {
                        ctx.getSource().sendFailure(Component.literal("진행 중인 이벤트가 없습니다."));
                        return 0;
                    }
                    return 1;
                })));
    }

    private static int start(CommandContext<CommandSourceStack> ctx, TraderEvent event, TraderRequest request) {

        return switch (event.start(request)) {
            case STARTED -> 1;
            case ALREADY_RUNNING -> {
                ctx.getSource().sendFailure(Component.literal("이미 진행 중입니다. 먼저 /상인이벤트 끝"));
                yield 0;
            }
            case NO_PLACE -> {
                ctx.getSource().sendFailure(Component.literal("상인 자리를 먼저 정해 주세요: 세울 곳에 서서 /상인이벤트 위치"));
                yield 0;
            }
        };
    }

    private static int status(CommandContext<CommandSourceStack> ctx, TraderEvent event) {

        TraderEvent.Active active = event.active();

        if (active != null) {
            ok(ctx, "진행 중: " + active.request().describe() + " · 남은 " + minutes(event.msLeft())
                    + " · 들어준 사람 " + event.doneCount() + "명");
        } else if (event.msUntilNext() >= 0) {
            ok(ctx, "다음 떠돌이 상인까지 약 " + minutes(event.msUntilNext()) + " (그때 접속한 사람이 있어야 옵니다)");
        }

        NpcPosition place = event.place();
        ok(ctx, place == null
                ? "상인 자리: 아직 안 정함 — 세울 곳에 서서 /상인이벤트 위치 (정하기 전엔 저절로 오지 않습니다)"
                : "상인 자리: " + place.describe());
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
