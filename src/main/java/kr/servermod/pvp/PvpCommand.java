package kr.servermod.pvp;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import kr.servermod.npc.PlaceCommands;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.UUID;

/**
 * 대결장 명령.
 * <ul>
 *   <li>{@code /대결 수락 <이름>} · {@code /대결 거절 <이름>} — 결투 신청 채팅의 [수락] · [거절]이 부른다(누구나)</li>
 *   <li>{@code /pvp info} · {@code /pvp rebuild} · {@code /pvp coin <name> [amount]} — 관리자(amount 가 없으면 지금 코인, 음수면 빼기 · 11-18 영어로 바꿈, 옛 /대결장 은 없앰)</li>
 * </ul>
 * 대결장 관리인의 자리는 다른 주민과 같이 {@code /주민 대결장관리인 설치} 등.
 */
public final class PvpCommand {

    private PvpCommand() {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher, PvpManager pvp) {

        dispatcher.register(Commands.literal("대결")
                .then(Commands.literal("수락").then(Commands.argument("이름", StringArgumentType.word())
                        .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(
                                pvp.incoming(ctx.getSource().getPlayerOrException().getUUID()).stream()
                                        .map(PvpManager.Challenge::fromName), builder))
                        .executes(ctx -> {
                            ServerPlayer player = ctx.getSource().getPlayerOrException();
                            UUID from = find(ctx.getSource(), StringArgumentType.getString(ctx, "이름"), pvp, player);
                            PvpManager.AcceptResult result = from == null ? PvpManager.AcceptResult.NONE
                                    : pvp.accept(player, from);
                            if (result != PvpManager.AcceptResult.STARTED) {
                                player.sendSystemMessage(PvpManager.prefix("결투").append(Component.literal(
                                        PvpWindow.acceptNote(result)).withStyle(ChatFormatting.GRAY)));
                            }
                            return 1;
                        })))
                .then(Commands.literal("거절").then(Commands.argument("이름", StringArgumentType.word())
                        .executes(ctx -> {
                            ServerPlayer player = ctx.getSource().getPlayerOrException();
                            UUID from = find(ctx.getSource(), StringArgumentType.getString(ctx, "이름"), pvp, player);
                            boolean done = from != null && pvp.decline(player, from);
                            player.sendSystemMessage(PvpManager.prefix("결투").append(Component.literal(done
                                    ? "거절했습니다" : "신청이 없거나 시간이 지났습니다").withStyle(ChatFormatting.GRAY)));
                            return 1;
                        }))));

        // 관리자 명령은 영어로(1.6.0 — 11-18 사용자 "대결장 → pvp, 다시짓기 → rebuild, 정보 → info, 코인 → coin")
        dispatcher.register(Commands.literal("pvp")
                .then(PlaceCommands.admin("info").executes(ctx -> {
                    say(ctx.getSource(), "대결장 — 대결장 월드(log_servermod:pvp_arena) (" + PvpArena.OX + ", " + (PvpArena.FLOOR_Y + 1) + ", "
                            + PvpArena.OZ + ") · 난투장 " + pvp.ffaCount() + "명 · 결투장 " + pvp.busyRooms() + "/"
                            + PvpArena.ROOMS + " 사용 중");
                    say(ctx.getSource(), "보상 — 난투장 쓰러뜨림 +" + PvpManager.FFA_KILL + " · 결투 이김 +" + PvpManager.DUEL_WIN
                            + " · 짐 +" + PvpManager.DUEL_LOSE + " (같은 상대 하루 " + PvpManager.PAIR_DAILY + "번까지)");
                    return 1;
                }))
                .then(PlaceCommands.admin("rebuild").executes(ctx -> {
                    ServerLevel level = pvp.level();
                    if (level == null) {
                        say(ctx.getSource(), "대결장 월드가 없어 지을 수 없습니다");
                        return 0;
                    }
                    PvpArena.build(level);
                    say(ctx.getSource(), "대결장을 다시 지었습니다");
                    return 1;
                }))
                // 이름만 치면 지금 코인, 수까지 치면 더하기(음수면 빼기) — 이름은 Tab 으로 접속자 중에서(10-24 보강)
                .then(PlaceCommands.admin("coin").then(Commands.argument("name", StringArgumentType.word())
                        .suggests((ctx, builder) -> net.minecraft.commands.SharedSuggestionProvider.suggest(
                                ctx.getSource().getServer().getPlayerList().getPlayerNamesArray(), builder))
                        .executes(ctx -> {
                            String name = StringArgumentType.getString(ctx, "name");
                            ServerPlayer target = ctx.getSource().getServer().getPlayerList().getPlayerByName(name);
                            if (target == null) {
                                say(ctx.getSource(), name + " 님은 접속해 있지 않습니다");
                                return 0;
                            }
                            say(ctx.getSource(), target.getName().getString() + " 님 PVP 코인 " + pvp.coins(target.getUUID()));
                            return 1;
                        })
                        .then(Commands.argument("amount", IntegerArgumentType.integer())
                                .executes(ctx -> {
                                    String name = StringArgumentType.getString(ctx, "name");
                                    ServerPlayer target = ctx.getSource().getServer().getPlayerList().getPlayerByName(name);
                                    if (target == null) {
                                        say(ctx.getSource(), name + " 님은 접속해 있지 않습니다");
                                        return 0;
                                    }
                                    int amount = IntegerArgumentType.getInteger(ctx, "amount");
                                    pvp.addCoins(target.getUUID(), target.getName().getString(), amount);
                                    say(ctx.getSource(), name + " 님 PVP 코인 " + (amount >= 0 ? "+" : "") + amount
                                            + " → " + pvp.coins(target.getUUID()));
                                    // 대결장 창을 열어 둔 사람이면 숫자가 바로 바뀌게
                                    PvpWindow.refreshAll();
                                    return 1;
                                })))));
    }

    /** 신청한 사람 — 접속 중이면 이름으로, 아니면 받은 신청 목록에서. */
    private static UUID find(CommandSourceStack source, String name, PvpManager pvp, ServerPlayer to) {
        ServerPlayer online = source.getServer().getPlayerList().getPlayerByName(name);
        if (online != null) {
            return online.getUUID();
        }
        for (PvpManager.Challenge each : pvp.incoming(to.getUUID())) {
            if (each.fromName().equalsIgnoreCase(name)) {
                return each.from();
            }
        }
        return null;
    }

    private static void say(CommandSourceStack source, String text) {
        source.sendSystemMessage(Component.literal("[대결장] ").withStyle(ChatFormatting.RED)
                .append(Component.literal(text).withStyle(ChatFormatting.WHITE)));
    }
}
