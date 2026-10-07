package kr.servermod.event;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.context.CommandContext;
import kr.servermod.npc.PlaceCommands;
import net.minecraft.ChatFormatting;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.IdentifierArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.permissions.Permissions;

import java.util.ArrayList;
import java.util.List;

/**
 * 떠돌이 상인 이벤트 — 관리자 전용. 자리 명령 한 벌({@link PlaceCommands} — 순위판·트리와 같다)과 이벤트만의 시작·끝.
 *
 * <pre>
 * /상인이벤트 (정보)                      지금 상태(오늘의 도전 과제·자정까지 남은 시간, 오늘 왔는지, 자리)
 * /상인이벤트 설치 · 방향 · 원래대로      상인이 설 자리(기본은 사용자가 정한 마을 좌표)
 * /상인이벤트 시작 [도전 과제]            지금 부른다(minecraft:nether/return_to_sender … 없으면 아무거나). 그날의 한 번으로 친다
 * /상인이벤트 끝                          지금 보낸다
 * </pre>
 */
public final class TraderEventCommand {

    private TraderEventCommand() {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher, TraderEvent event) {

        PlaceCommands commands = new PlaceCommands("떠돌이 상인", "상인이벤트", event, () -> status(event), "시작", "끝");

        dispatcher.register(commands.attach(Commands.literal("상인이벤트")
                .requires(source -> source.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER))
                .executes(ctx -> commands.info(ctx.getSource()))
                .then(Commands.literal("시작")
                        .executes(ctx -> start(ctx, commands, event, null))
                        .then(Commands.argument("도전과제", IdentifierArgument.id())
                                .suggests((ctx, builder) -> SharedSuggestionProvider.suggestResource(
                                        event.challenges().stream().map(AdvancementHolder::id), builder))
                                .executes(ctx -> {
                                    AdvancementHolder challenge = event.challenges().stream()
                                            .filter(holder -> holder.id().equals(IdentifierArgument.getId(ctx, "도전과제")))
                                            .findFirst().orElse(null);
                                    if (challenge == null) {
                                        return commands.fail(ctx.getSource(), "그런 도전 과제는 없습니다(보라색 도전만)");
                                    }
                                    return start(ctx, commands, event, challenge);
                                })))
                .then(Commands.literal("끝").executes(ctx -> {
                    if (!event.end()) {
                        return commands.fail(ctx.getSource(), "와 있지 않습니다");
                    }
                    commands.tell(ctx.getSource(), "보냈습니다", status(event));
                    return 1;
                }))));
    }

    private static int start(CommandContext<CommandSourceStack> ctx, PlaceCommands commands, TraderEvent event,
                             AdvancementHolder challenge) {

        return switch (event.start(challenge)) {
            case STARTED -> {
                commands.tell(ctx.getSource(), "불렀습니다", status(event));
                yield 1;
            }
            case ALREADY_RUNNING -> commands.fail(ctx.getSource(), "이미 와 있습니다 — 먼저 /상인이벤트 끝");
            case NO_CHALLENGE -> commands.fail(ctx.getSource(), "서버에 도전 과제가 하나도 없습니다");
        };
    }

    /** 정보에 자리 줄 다음으로 붙는 이벤트 상태. */
    private static List<Component> status(TraderEvent event) {

        List<Component> lines = new ArrayList<>();
        AdvancementHolder challenge = event.challenge();
        String chance = "매시 정각 " + (int) (TraderEvent.CHANCE * 100) + "% · 하루 한 번";

        if (challenge != null) {
            lines.add(Component.literal("와 있음 · 오늘의 부탁 ").append(TraderEvent.tag(challenge))
                    .append(Component.literal(" · 자정까지 " + minutes(event.msLeft()) + " · 해낸 사람 "
                            + event.doneCount() + "명").withStyle(ChatFormatting.GRAY)));
        } else if (event.openedToday()) {
            lines.add(Component.literal("오늘은 이미 다녀감 · 내일 다시 " + chance));
        } else {
            lines.add(Component.literal("아직 안 옴 · " + chance));
        }

        lines.add(Component.literal("부탁 후보: 도전 과제 " + event.challenges().size() + "개"));
        return lines;
    }

    private static String minutes(long ms) {
        long total = Math.max(1, (ms + 59_999) / 60_000);
        return total >= 60 ? total / 60 + "시간 " + total % 60 + "분" : total + "분";
    }
}
