package kr.servermod.event;

import com.mojang.brigadier.CommandDispatcher;
import kr.servermod.npc.PlaceCommands;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.permissions.Permissions;

import java.util.List;

/**
 * 선장 명령(관리자) — 자리 셋은 {@link PlaceCommands} 공용 명령(정보 · 설치 · 방향 · 원래대로).
 *
 * <pre>
 * /선장 [정보|설치|방향|원래대로]        마을 선장 자리
 * /선장 시작                           지금 부른다(정시를 기다리지 않고 — 시험용)
 * /선장 끝                             여행을 끝낸다(요트에 남은 사람은 마을로)
 * /요트선장 [정보|설치|방향|원래대로]    요트 위 선장 자리(하선) — 바다 월드에서
 * /요트도착 [정보|설치|방향|원래대로]    승선하면 서는 자리 — 바다 월드에서
 * </pre>
 * 바다 월드로 가기: {@code /execute in log_servermod:sea run tp @s 0 63 0}.
 */
public final class VoyageCommand {

    private VoyageCommand() {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher, VoyageEvent event) {

        PlaceCommands captain = new PlaceCommands("선장", "선장", event.captain, () -> status(event), "시작", "끝");
        dispatcher.register(captain.attach(Commands.literal("선장")
                .requires(source -> source.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER))
                .executes(ctx -> captain.info(ctx.getSource()))
                .then(Commands.literal("시작").executes(ctx -> {
                    if (!event.start()) {
                        return captain.fail(ctx.getSource(), "이미 와 있습니다 — 먼저 /선장 끝");
                    }
                    captain.tell(ctx.getSource(), "불렀습니다", status(event));
                    return 1;
                }))
                .then(Commands.literal("끝").executes(ctx -> {
                    if (!event.end()) {
                        return captain.fail(ctx.getSource(), "여행 중이 아닙니다");
                    }
                    captain.tell(ctx.getSource(), "여행을 끝냈습니다", status(event));
                    return 1;
                }))));

        PlaceCommands yacht = new PlaceCommands("요트 선장", "요트선장", event.yachtCaptain, List::of);
        dispatcher.register(yacht.attach(Commands.literal("요트선장")
                .requires(source -> source.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER))
                .executes(ctx -> yacht.info(ctx.getSource()))));

        PlaceCommands arrival = new PlaceCommands("요트 도착", "요트도착", event.arrival, List::of);
        dispatcher.register(arrival.attach(Commands.literal("요트도착")
                .requires(source -> source.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER))
                .executes(ctx -> arrival.info(ctx.getSource()))));
    }

    private static List<Component> status(VoyageEvent event) {
        if (!event.active()) {
            return List.of(Component.literal("여행 중 아님 — 3시간마다(0 · 3 · 6 … 21시) 온다").withStyle(ChatFormatting.GRAY));
        }
        return List.of(Component.literal(event.boardingOpen()
                ? "승선 받는 중 — 마감까지 " + VoyageEvent.clock(event.boardingSecondsLeft())
                : "항해 중(승선 마감)").withStyle(ChatFormatting.AQUA));
    }
}
