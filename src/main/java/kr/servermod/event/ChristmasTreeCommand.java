package kr.servermod.event;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.LongArgumentType;
import kr.servermod.npc.PlaceCommands;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;

/**
 * /트리 — 누구나: 창 열기, {@code /트리 기부 <금액>}. 관리자: 자리 명령 한 벌({@link PlaceCommands} — 순위판·상인과 같다)과
 * 트리만의 미리보기·초기화.
 *
 * <pre>
 * /트리                     기부 창
 * /트리 기부 &lt;금액&gt;          원하는 만큼 기부
 * /트리 정보 · 설치 · 방향 · 크기 · 원래대로 · 제거     ─ 관리자, 순위판·상인과 같은 한 벌
 * /트리 미리보기 &lt;0~5&gt;      그 단계 모습을 1분 동안                                    ─┐ 관리자
 * /트리 초기화 [확인]        기부 기록·단계·트리 칭호를 처음으로(자리는 그대로)          ─┘
 * </pre>
 */
public final class ChristmasTreeCommand {

    private ChristmasTreeCommand() {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher, ChristmasTree tree) {

        PlaceCommands commands = new PlaceCommands("트리", "트리", tree, () -> List.of(Component.literal(
                "단계 " + tree.stage() + "/" + (ChristmasTree.STAGES.length - 1) + "(" + ChristmasTree.STAGE_NAMES[tree.stage()]
                        + ") · 모두의 기부 " + String.format("%,d", tree.total()) + " 잎(" + tree.donors() + "명) · "
                        + (tree.open() ? "12월 25일까지 받는 중" : "기부 끝남"))),
                "미리보기", "초기화", "기부");

        dispatcher.register(commands.attach(Commands.literal("트리")
                .executes(ctx -> {
                    // 트리를 누른 것과 같은 창 — 우리 모드가 있으면 새 창
                    ServerPlayer player = ctx.getSource().getPlayerOrException();
                    if (!TreeWindow.open(player)) {
                        ChristmasTreeGui.open(player, tree);
                    }
                    return 1;
                })
                .then(Commands.literal("기부")
                        .then(Commands.argument("금액", LongArgumentType.longArg(1))
                                .executes(ctx -> {
                                    ServerPlayer player = ctx.getSource().getPlayerOrException();
                                    ChristmasTreeGui.report(player, tree.donate(player, LongArgumentType.getLong(ctx, "금액")));
                                    return 1;
                                })))
                .then(PlaceCommands.admin("미리보기")
                        .then(Commands.argument("단계", IntegerArgumentType.integer(0, ChristmasTree.STAGES.length - 1))
                                .executes(ctx -> {
                                    int stage = IntegerArgumentType.getInteger(ctx, "단계");
                                    tree.preview(stage);
                                    commands.say(ctx.getSource(), stage + "단계(" + ChristmasTree.STAGE_NAMES[stage]
                                            + ") 모습을 1분 동안 보여 줍니다");
                                    return 1;
                                })))
                .then(PlaceCommands.admin("초기화")
                        // 되돌릴 수 없어서 한 번은 무엇이 지워지는지만 보여 준다
                        .executes(ctx -> {
                            commands.say(ctx.getSource(), "초기화하면 이렇게 됩니다 — 자리·방향·크기는 그대로",
                                    "기부 기록 " + tree.donors() + "명 · 모두의 기부 " + String.format("%,d", tree.total())
                                            + " 잎 → 0 (단계 " + tree.stage() + " → 0)",
                                    "트리 칭호 " + tree.titleCount() + "개를 모두에게서 뺏습니다. 기부한 잎은 돌려주지 않습니다",
                                    "정말 하려면 /트리 초기화 확인");
                            return 1;
                        })
                        .then(Commands.literal("확인").executes(ctx -> {
                            ChristmasTree.Cleared cleared = tree.clearDonations();
                            if (cleared == null) {
                                return commands.fail(ctx.getSource(), "기부 기록을 지우지 못했습니다(서버 로그 확인)");
                            }
                            commands.say(ctx.getSource(), "초기화했습니다",
                                    "기부 기록 " + cleared.donors() + "명 · " + String.format("%,d", cleared.total())
                                            + " 잎을 지웠습니다 → 단계 0, 모두의 기부 0 잎",
                                    "트리 칭호 " + cleared.titles() + "개를 뺏었습니다");
                            return 1;
                        })))));
    }
}
