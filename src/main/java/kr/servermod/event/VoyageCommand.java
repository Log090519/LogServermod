package kr.servermod.event;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import kr.servermod.gui.LiveCountdown;
import kr.servermod.npc.PlaceCommands;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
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
        LiteralArgumentBuilder<CommandSourceStack> root = captain.attach(Commands.literal("선장")
                .requires(source -> source.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER))
                .executes(ctx -> live(ctx.getSource(), event, captain.info(ctx.getSource())))
                .then(Commands.literal("시작").executes(ctx -> {
                    if (!event.start()) {
                        return captain.fail(ctx.getSource(), "이미 와 있습니다 — 먼저 /선장 끝");
                    }
                    captain.tell(ctx.getSource(), "불렀습니다", status(event));
                    return live(ctx.getSource(), event, 1);
                }))
                .then(Commands.literal("끝").executes(ctx -> {
                    if (!event.end()) {
                        return captain.fail(ctx.getSource(), "여행 중이 아닙니다");
                    }
                    captain.tell(ctx.getSource(), "여행을 끝냈습니다", status(event));
                    return 1;
                })));
        // 정보에도 움직이는 시간 줄을 붙인다(같은 이름이라 공용 "정보"를 덮는다)
        root.then(PlaceCommands.admin("정보").executes(ctx -> live(ctx.getSource(), event, captain.info(ctx.getSource()))));
        dispatcher.register(root);

        PlaceCommands yacht = new PlaceCommands("요트 선장", "요트선장", event.yachtCaptain, List::of);
        dispatcher.register(yacht.attach(Commands.literal("요트선장")
                .requires(source -> source.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER))
                .executes(ctx -> yacht.info(ctx.getSource()))));

        PlaceCommands arrival = new PlaceCommands("요트 도착", "요트도착", event.arrival, List::of);
        dispatcher.register(arrival.attach(Commands.literal("요트도착")
                .requires(source -> source.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER))
                .executes(ctx -> arrival.info(ctx.getSource()))));
    }

    /**
     * 승선을 받는 중이면 정보 아래에 "승선 마감까지 4:12" 줄 — 채팅에서 1초마다 줄어든다(10-24 사용자 "채팅이 안 움직인다",
     * {@link LiveCountdown}). 콘솔 · 모드 없는 클라이언트엔 멈춘 글로.
     */
    private static int live(CommandSourceStack source, VoyageEvent event, int result) {
        if (event.boardingOpen()) {
            ServerPlayer player = source.getPlayer();
            if (player == null || !LiveCountdown.send(player, "  승선 마감까지 ", event.boardingSecondsLeft(),
                    "  승선 마감 — 항해 중", 0x55FFFF)) {
                source.sendSystemMessage(Component.literal("  승선 마감까지 " + VoyageEvent.clock(event.boardingSecondsLeft()))
                        .withStyle(ChatFormatting.AQUA));
            }
        }
        return result;
    }

    private static List<Component> status(VoyageEvent event) {
        if (!event.active()) {
            return List.of(Component.literal("여행 중 아님 — 오늘 밤: " + event.tonight()).withStyle(ChatFormatting.GRAY));
        }
        return List.of(Component.literal(event.boardingOpen()
                ? "승선 받는 중"
                : "항해 중(승선 마감)").withStyle(ChatFormatting.AQUA));
    }
}
