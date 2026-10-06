package kr.servermod.event;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import kr.servermod.npc.NpcPosition;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;

/**
 * /트리 — 누구나: 창 열기, {@code /트리 기부 <금액>}. 관리자: 세우기·방향·크기·치우기·단계 미리보기·정보.
 *
 * <pre>
 * /트리                     기부 창
 * /트리 기부 &lt;금액&gt;          원하는 만큼 기부
 * /트리 설치                선 자리에 세운다(방향은 보던 쪽을 블록 결에)            ─┐
 * /트리 방향 &lt;남쪽|…|각도&gt;   자리는 그대로 방향만(각도 없이 치면 내가 보는 쪽)       │
 * /트리 크기 &lt;0.5~2.5&gt;       크기만(1.5 = 높이 약 4.5칸)                             │ 관리자
 * /트리 제거                끈다(기부는 그대로). 다시 세우려면 설치                  │
 * /트리 미리보기 &lt;0~5&gt;      그 단계 모습을 1분 동안                                 │
 * /트리 정보                자리·방향·크기·단계·모두의 기부                         ─┘
 * </pre>
 */
public final class ChristmasTreeCommand {

    private ChristmasTreeCommand() {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher, ChristmasTree tree) {

        dispatcher.register(Commands.literal("트리")
                .executes(ctx -> {
                    ChristmasTreeGui.open(ctx.getSource().getPlayerOrException(), tree);
                    return 1;
                })
                .then(Commands.literal("기부")
                        .then(Commands.argument("금액", LongArgumentType.longArg(1))
                                .executes(ctx -> {
                                    ServerPlayer player = ctx.getSource().getPlayerOrException();
                                    ChristmasTreeGui.report(player, tree.donate(player, LongArgumentType.getLong(ctx, "금액")));
                                    return 1;
                                })))
                .then(admin("설치").executes(ctx -> {
                    ServerPlayer player = ctx.getSource().getPlayerOrException();
                    tree.move(new NpcPosition(player.getX(), player.getY(), player.getZ(), player.getYRot()));
                    ok(ctx.getSource(), "트리를 " + tree.place().describe() + " 에 세웠습니다(방향 " + tree.place().yaw()
                            + "). 방향·크기는 /트리 방향 · /트리 크기");
                    return 1;
                }))
                .then(admin("방향")
                        .executes(ctx -> turn(ctx.getSource(), tree,
                                Math.round(ctx.getSource().getPlayerOrException().getYRot() / 90F) * 90F))
                        .then(Commands.literal("남쪽").executes(ctx -> turn(ctx.getSource(), tree, 0)))
                        .then(Commands.literal("서쪽").executes(ctx -> turn(ctx.getSource(), tree, 90)))
                        .then(Commands.literal("북쪽").executes(ctx -> turn(ctx.getSource(), tree, 180)))
                        .then(Commands.literal("동쪽").executes(ctx -> turn(ctx.getSource(), tree, 270)))
                        .then(Commands.argument("각도", FloatArgumentType.floatArg(-360, 360))
                                .executes(ctx -> turn(ctx.getSource(), tree, FloatArgumentType.getFloat(ctx, "각도")))))
                .then(admin("크기")
                        .then(Commands.argument("배율", DoubleArgumentType.doubleArg(ChristmasTree.MIN_SCALE, ChristmasTree.MAX_SCALE))
                                .executes(ctx -> {
                                    double size = tree.resize(DoubleArgumentType.getDouble(ctx, "배율"));
                                    ok(ctx.getSource(), "트리 크기를 " + size + " 로 바꿨습니다(높이 약 "
                                            + String.format("%.1f", 3 * size) + "칸).");
                                    return 1;
                                })))
                .then(admin("제거").executes(ctx -> {
                    tree.remove();
                    ok(ctx.getSource(), "트리를 치웠습니다(멀리 있는 것은 그 근처가 열릴 때 지워집니다). 기부는 그대로 받습니다. "
                            + "다시 세우려면 /트리 설치");
                    return 1;
                }))
                .then(admin("미리보기")
                        .then(Commands.argument("단계", IntegerArgumentType.integer(0, ChristmasTree.STAGES.length - 1))
                                .executes(ctx -> {
                                    int stage = IntegerArgumentType.getInteger(ctx, "단계");
                                    tree.preview(stage);
                                    ok(ctx.getSource(), stage + "단계(" + ChristmasTree.STAGE_NAMES[stage]
                                            + ") 모습을 1분 동안 보여 줍니다.");
                                    return 1;
                                })))
                .then(admin("정보").executes(ctx -> {
                    NpcPosition at = tree.place();
                    ok(ctx.getSource(), at == null ? "트리 자리: 아직 안 세움 — 세울 곳에서 /트리 설치"
                            : "트리" + (tree.isOff() ? "(치움)" : "") + ": " + at.describe() + " · 방향 " + at.yaw()
                            + " · 크기 " + tree.scale());
                    ok(ctx.getSource(), "단계 " + tree.stage() + "/" + (ChristmasTree.STAGES.length - 1) + " · 모두의 기부 "
                            + String.format("%,d", tree.total()) + " 잎 · " + (tree.open() ? "12월 25일까지 받는 중" : "기부 끝남"));
                    return 1;
                })));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> admin(String name) {
        return Commands.literal(name).requires(source -> source.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER));
    }

    private static int turn(CommandSourceStack source, ChristmasTree tree, float yaw) {
        if (!tree.turn(yaw)) {
            source.sendFailure(Component.literal("트리를 먼저 세워 주세요: 세울 곳에서 /트리 설치"));
            return 0;
        }
        ok(source, "트리 방향을 " + tree.place().yaw() + " 로 바꿨습니다(앞면이 그쪽을 봅니다).");
        return 1;
    }

    private static void ok(CommandSourceStack source, String text) {
        source.sendSuccess(() -> Component.literal(text).withStyle(ChatFormatting.GREEN), false);
    }
}
