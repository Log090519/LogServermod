package kr.servermod.coin;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.GameProfileArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.server.players.NameAndId;

import java.util.Collection;
import java.util.List;

/**
 * /coin — 관리자 전용.
 *
 * <pre>
 * /coin view                      접속 중인 플레이어 전원
 * /coin view database | db        DB 에 기록된 모든 플레이어
 * /coin view &lt;플레이어&gt;            개별 조회
 * /coin add|remove &lt;플레이어&gt; &lt;금액&gt;
 * </pre>
 *
 * Brigadier 는 리터럴을 인자보다 먼저 매칭하므로 셋이 충돌 없이 공존한다.
 * 다만 그 탓에 "database"/"db" 라는 닉네임은 개별 조회가 불가능하다 (실사용상 무해).
 *
 * 권한: 26.x 에서 정수 레벨 기반 hasPermission(int) 이 사라지고 PermissionSet 으로 바뀌었다.
 * COMMANDS_GAMEMASTER 가 구 레벨 2 에 해당하며, 바닐라 관리자 명령이 쓰는 기본값이다.
 */
public final class CoinCommand {

    private CoinCommand() {
    }

    public static void register(
            CommandDispatcher<CommandSourceStack> dispatcher,
            CoinManager coinManager
    ) {
        dispatcher.register(
                Commands.literal("coin")
                        .requires(source -> source.permissions()
                                .hasPermission(Permissions.COMMANDS_GAMEMASTER))
                        .then(Commands.literal("view")
                                .executes(ctx -> viewOnline(ctx, coinManager))
                                .then(Commands.literal("database")
                                        .executes(ctx -> viewDatabase(ctx, coinManager)))
                                .then(Commands.literal("db")
                                        .executes(ctx -> viewDatabase(ctx, coinManager)))
                                .then(Commands.argument("target", GameProfileArgument.gameProfile())
                                        .executes(ctx -> view(ctx, coinManager))))
                        .then(Commands.literal("add")
                                .then(Commands.argument("target", GameProfileArgument.gameProfile())
                                        .then(Commands.argument("amount", LongArgumentType.longArg(0))
                                                .executes(ctx -> add(ctx, coinManager)))))
                        .then(Commands.literal("remove")
                                .then(Commands.argument("target", GameProfileArgument.gameProfile())
                                        .then(Commands.argument("amount", LongArgumentType.longArg(0))
                                                .executes(ctx -> remove(ctx, coinManager)))))
        );
    }

    // =========================
    // 조회
    // =========================

    /** /coin view — 지금 접속 중인 플레이어 전원 */
    private static int viewOnline(
            CommandContext<CommandSourceStack> ctx,
            CoinManager coinManager
    ) {
        List<ServerPlayer> players =
                ctx.getSource().getServer().getPlayerList().getPlayers();

        if (players.isEmpty()) {
            ctx.getSource().sendFailure(
                    Component.literal("접속 중인 플레이어가 없습니다.")
                            .withStyle(ChatFormatting.RED)
            );
            return 0;
        }

        sendHeader(ctx, "접속 중인 플레이어 (" + players.size() + "명)");

        for (ServerPlayer player : players) {
            NameAndId nameAndId = player.nameAndId();

            coinManager.createPlayer(nameAndId.id(), nameAndId.name());

            sendRow(ctx, nameAndId.name(), coinManager.getCoins(nameAndId.id()));
        }

        return players.size();
    }

    /** /coin view database|db — DB 에 기록된 모든 플레이어 */
    private static int viewDatabase(
            CommandContext<CommandSourceStack> ctx,
            CoinManager coinManager
    ) {
        List<CoinManager.CoinEntry> entries = coinManager.getAllCoins();

        if (entries.isEmpty()) {
            ctx.getSource().sendFailure(
                    Component.literal("DB 에 기록된 플레이어가 없습니다.")
                            .withStyle(ChatFormatting.RED)
            );
            return 0;
        }

        sendHeader(ctx, "전체 기록 (" + entries.size() + "명)");

        for (CoinManager.CoinEntry entry : entries) {
            // 이름을 아직 못 받은 레거시 레코드는 UUID 로 대신 표시
            String label = entry.name() != null ? entry.name() : entry.uuid().toString();

            sendRow(ctx, label, entry.coins());
        }

        return entries.size();
    }

    /** /coin view &lt;플레이어&gt; */
    private static int view(
            CommandContext<CommandSourceStack> ctx,
            CoinManager coinManager
    ) throws CommandSyntaxException {

        Collection<NameAndId> targets =
                GameProfileArgument.getGameProfiles(ctx, "target");

        for (NameAndId target : targets) {
            coinManager.createPlayer(target.id(), target.name());

            long coins = coinManager.getCoins(target.id());

            ctx.getSource().sendSuccess(
                    () -> Component.literal(target.name())
                            .withStyle(ChatFormatting.WHITE)
                            .append(Component.literal("님의 코인: ")
                                    .withStyle(ChatFormatting.GRAY))
                            .append(Component.literal(String.valueOf(coins))
                                    .withStyle(ChatFormatting.WHITE)),
                    false
            );
        }

        return targets.size();
    }

    // =========================
    // 추가 / 차감
    // =========================

    private static int add(
            CommandContext<CommandSourceStack> ctx,
            CoinManager coinManager
    ) throws CommandSyntaxException {

        Collection<NameAndId> targets =
                GameProfileArgument.getGameProfiles(ctx, "target");

        long amount = LongArgumentType.getLong(ctx, "amount");

        int changed = 0;

        for (NameAndId target : targets) {
            coinManager.createPlayer(target.id(), target.name());

            if (!coinManager.addCoins(target.id(), amount)) {
                ctx.getSource().sendFailure(
                        Component.literal(target.name() + "님의 코인 추가에 실패했습니다.")
                                .withStyle(ChatFormatting.RED)
                );
                continue;
            }

            changed++;

            ctx.getSource().sendSuccess(
                    () -> Component.literal(target.name())
                            .withStyle(ChatFormatting.GREEN)
                            .append(Component.literal("님에게 " + amount + " 코인을 추가했습니다.")
                                    .withStyle(ChatFormatting.GRAY)),
                    true
            );
        }

        return changed;
    }

    private static int remove(
            CommandContext<CommandSourceStack> ctx,
            CoinManager coinManager
    ) throws CommandSyntaxException {

        Collection<NameAndId> targets =
                GameProfileArgument.getGameProfiles(ctx, "target");

        long amount = LongArgumentType.getLong(ctx, "amount");

        int changed = 0;

        for (NameAndId target : targets) {
            coinManager.createPlayer(target.id(), target.name());

            if (!coinManager.removeCoins(target.id(), amount)) {
                ctx.getSource().sendFailure(
                        Component.literal(target.name() + "님의 코인이 부족합니다.")
                                .withStyle(ChatFormatting.RED)
                );
                continue;
            }

            changed++;

            ctx.getSource().sendSuccess(
                    () -> Component.literal(target.name())
                            .withStyle(ChatFormatting.GREEN)
                            .append(Component.literal("님의 코인 " + amount + "을 차감했습니다.")
                                    .withStyle(ChatFormatting.GRAY)),
                    true
            );
        }

        return changed;
    }

    // =========================
    // 출력 유틸
    // =========================

    private static void sendHeader(CommandContext<CommandSourceStack> ctx, String title) {
        ctx.getSource().sendSuccess(
                () -> Component.literal("===== 코인 " + title + " =====")
                        .withStyle(ChatFormatting.GOLD),
                false
        );
    }

    private static void sendRow(CommandContext<CommandSourceStack> ctx, String label, long coins) {
        ctx.getSource().sendSuccess(
                () -> Component.literal("- ")
                        .withStyle(ChatFormatting.DARK_GRAY)
                        .append(Component.literal(label)
                                .withStyle(ChatFormatting.WHITE))
                        .append(Component.literal(" : ")
                                .withStyle(ChatFormatting.GRAY))
                        .append(Component.literal(String.valueOf(coins))
                                .withStyle(ChatFormatting.YELLOW)),
                false
        );
    }
}
