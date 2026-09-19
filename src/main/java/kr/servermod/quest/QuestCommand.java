package kr.servermod.quest;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import kr.servermod.gui.GuiItems;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.world.entity.EntityType;

/**
 * <pre>
 * /quest reload         설정 파일 다시 읽기            (관리자)
 * /quest debug          내 퀘스트 상태 전부 출력        (관리자)
 * /quest debug pickup   아이템 주울 때마다 채팅 표시     (관리자)
 * </pre>
 *
 * {@code /quest grace} 는 자정 연장 안내의 버튼이 누르는 자리라 누구나 쓸 수 있다.
 * 퀘스트 화면은 명령어가 아니라 퀘스트 NPC 우클릭으로 연다.
 */
public final class QuestCommand {

    private QuestCommand() {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher,
                                QuestManager quests) {

        dispatcher.register(
                Commands.literal("quest")
                        // 화면은 퀘스트 NPC 우클릭으로 연다. 여기 남은 것은 관리용과,
                        // 자정 연장 안내의 버튼이 누르는 grace 뿐이다.
                        .then(Commands.literal("grace")
                                .then(Commands.literal("continue")
                                        .executes(ctx -> grace(ctx.getSource(), quests, true)))
                                .then(Commands.literal("abandon")
                                        .executes(ctx -> grace(ctx.getSource(), quests, false))))
                        .then(Commands.literal("reload")
                                .requires(QuestCommand::isAdmin)
                                .executes(ctx -> reload(ctx.getSource(), quests)))
                        .then(Commands.literal("debug")
                                .requires(QuestCommand::isAdmin)
                                .executes(ctx -> debug(ctx.getSource(), quests))
                                .then(Commands.literal("pickup")
                                        .executes(ctx -> togglePickup(ctx.getSource(), quests))))
        );
    }

    private static boolean isAdmin(CommandSourceStack source) {
        return source.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER);
    }

    /** 자정 연장 안내의 [진행] / [포기]. 플레이어가 직접 칠 일은 거의 없다. */
    private static int grace(CommandSourceStack source, QuestManager quests, boolean keep)
            throws CommandSyntaxException {

        ServerPlayer player = source.getPlayerOrException();

        QuestManager.GraceResult result = quests.answerGrace(player, keep);
        long minutes = quests.graceMinutesLeft(player);

        switch (result) {

            case CONTINUED -> source.sendSuccess(() -> Component
                    .literal("연장했습니다. " + minutes + "분 남았습니다.")
                    .withStyle(ChatFormatting.GREEN), false);

            case ABANDONED -> source.sendSuccess(() -> Component
                    .literal("어제 퀘스트를 접었습니다. 오늘 퀘스트를 받을 수 있습니다.")
                    .withStyle(ChatFormatting.YELLOW), false);

            case NONE -> source.sendFailure(Component
                    .literal("연장할 퀘스트가 없습니다.")
                    .withStyle(ChatFormatting.RED));
        }

        return result == QuestManager.GraceResult.NONE ? 0 : 1;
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

    // =========================
    // 진단
    // =========================

    /**
     * 진행이 안 될 때 어디가 막혔는지 보려고 만들었다.
     * "수락이 안 된 것"과 "획득이 안 잡히는 것"은 증상이 같아서 구분할 수단이 필요하다.
     */
    private static int debug(CommandSourceStack source, QuestManager quests)
            throws CommandSyntaxException {

        ServerPlayer player = source.getPlayerOrException();
        QuestData data = quests.getData(player.getUUID());

        source.sendSuccess(() -> Component.literal("===== 퀘스트 진단 =====")
                .withStyle(ChatFormatting.GOLD), false);

        source.sendSuccess(() -> GuiItems.gray("등록된 퀘스트: ").copy()
                .append(Component.literal(quests.questCount() + "개")
                        .withStyle(ChatFormatting.WHITE)), false);

        source.sendSuccess(() -> GuiItems.gray("오늘(KST): ").copy()
                .append(Component.literal(QuestManager.todayKst())
                        .withStyle(ChatFormatting.WHITE))
                .append(GuiItems.gray("  /  내 데이터: "))
                .append(Component.literal(data.resetDate()).withStyle(ChatFormatting.WHITE)),
                false);

        Difficulty active = data.activeDifficulty();

        source.sendSuccess(() -> GuiItems.gray("진행 중: ").copy()
                .append(active == null
                        ? GuiItems.text("없음 (수락한 퀘스트가 없습니다)", ChatFormatting.RED)
                        : GuiItems.text(active.displayName(), ChatFormatting.GREEN))
                .append(GuiItems.gray("  /  오늘 수락 "))
                .append(Component.literal(data.acceptedCount() + "회")
                        .withStyle(ChatFormatting.WHITE)), false);

        for (Difficulty difficulty : Difficulty.values()) {

            Quest quest = quests.getQuest(data, difficulty);

            String targetText = quest == null ? "-" : describeTarget(quest);

            source.sendSuccess(() -> Component.literal("- ")
                    .withStyle(ChatFormatting.DARK_GRAY)
                    .append(GuiItems.text(difficulty.displayName(), difficulty.color()))
                    .append(GuiItems.gray(" / "))
                    .append(Component.literal(String.valueOf(data.questId(difficulty)))
                            .withStyle(ChatFormatting.WHITE))
                    .append(GuiItems.gray(" / "))
                    .append(Component.literal(data.state(difficulty).name())
                            .withStyle(ChatFormatting.AQUA))
                    .append(GuiItems.gray(" / "))
                    .append(Component.literal(data.progress(difficulty)
                            + " / " + (quest == null ? "?" : quest.amount()))
                            .withStyle(ChatFormatting.WHITE))
                    .append(GuiItems.gray(" / " + targetText)), false);
        }

        source.sendSuccess(() -> GuiItems.gray(
                "획득이 안 잡히면 /quest debug pickup 을 켜고 아이템을 주워보세요."), false);

        return 1;
    }

    private static String describeTarget(Quest quest) {

        if (quest.item() != null) {
            return quest.type() + " " + BuiltInRegistries.ITEM.getKey(quest.item());
        }

        if (quest.entityType() != null) {
            return quest.type() + " " + EntityType.getKey(quest.entityType());
        }

        return quest.type().name();
    }

    private static int togglePickup(CommandSourceStack source, QuestManager quests)
            throws CommandSyntaxException {

        ServerPlayer player = source.getPlayerOrException();

        boolean on = quests.togglePickupDebug(player.getUUID());

        source.sendSuccess(() -> on
                ? GuiItems.text("획득 추적을 켰습니다. 아이템을 주우면 채팅에 표시됩니다. "
                        + "아무것도 안 뜨면 그건 '줍기'로 잡히지 않는 경로입니다 "
                        + "(크리에이티브 인벤토리, 상자에서 꺼내기, 제작 등).", ChatFormatting.GREEN)
                : GuiItems.gray("획득 추적을 껐습니다."), false);

        return on ? 1 : 0;
    }
}
