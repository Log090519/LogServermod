package kr.servermod.plot;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.context.CommandContext;
import kr.servermod.gui.GuiItems;
import kr.servermod.plot.PlotAuctionManager.AuctionState;
import kr.servermod.plot.PlotAuctionManager.PlotAuction;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.permissions.Permissions;

import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Map;

/**
 * <pre>
 * /plot status                                             32구획 소유 현황 (전체 공개)
 * /plot auction viewpending                                승인 대기 목록      (관리자)
 * /plot auction accept &lt;부지번호&gt; &lt;시작가&gt; [at &lt;0~23&gt;]      승인             (관리자)
 * /plot auction deny &lt;부지번호&gt;                             거절             (관리자)
 * </pre>
 *
 * 레거시와 동일한 구조. pending 번호는 부지 번호를 그대로 쓴다(부지당 경매가 하나뿐이라
 * 따로 채번할 이유가 없음).
 */
public final class PlotCommand {

    private static final ZoneId KST = ZoneId.of("Asia/Seoul");

    private PlotCommand() {
    }

    public static void register(
            CommandDispatcher<CommandSourceStack> dispatcher,
            PlotManager plots,
            PlotAuctionManager auctions
    ) {
        dispatcher.register(
                Commands.literal("plot")
                        // 화면은 부지 NPC 우클릭으로만 연다
                        .then(Commands.literal("status")
                                .executes(ctx -> status(ctx.getSource(), plots, auctions)))
                        .then(Commands.literal("auction")
                                .requires(source -> source.permissions()
                                        .hasPermission(Permissions.COMMANDS_GAMEMASTER))
                                .then(Commands.literal("viewpending")
                                        .executes(ctx -> viewPending(ctx.getSource(), auctions)))
                                .then(Commands.literal("accept")
                                        .then(Commands.argument("plot", IntegerArgumentType.integer(1, 32))
                                                .then(Commands.argument("price", LongArgumentType.longArg(
                                                        PlotAuctionManager.MIN_STARTING_PRICE))
                                                        .executes(ctx -> accept(ctx, auctions, null))
                                                        .then(Commands.literal("at")
                                                                .then(Commands.argument("hour",
                                                                        IntegerArgumentType.integer(0, 23))
                                                                        .executes(ctx -> accept(ctx, auctions,
                                                                                IntegerArgumentType.getInteger(ctx, "hour"))))))))
                                .then(Commands.literal("deny")
                                        .then(Commands.argument("plot", IntegerArgumentType.integer(1, 32))
                                                .executes(ctx -> deny(ctx, auctions))))
                                .then(Commands.literal("testnotice")
                                        .executes(ctx -> testNotice(ctx.getSource()))))
        );
    }

    // =========================
    // 현황
    // =========================

    private static int status(CommandSourceStack source, PlotManager plots,
                              PlotAuctionManager auctions) {

        source.sendSuccess(() -> Component.literal("===== 부지 현황 =====")
                .withStyle(ChatFormatting.GOLD), false);

        int owned = 0;

        for (Map.Entry<Integer, Plot> entry : plots.getPlots().entrySet()) {

            Plot plot = entry.getValue();

            if (!plot.isOwned()) {
                continue;
            }

            owned++;

            String name = auctions.nameOf(plot.getOwner());

            source.sendSuccess(() -> Component.literal("- ")
                    .withStyle(ChatFormatting.DARK_GRAY)
                    .append(Component.literal(plot.getId() + "번").withStyle(ChatFormatting.WHITE))
                    .append(GuiItems.gray(" : "))
                    .append(Component.literal(name).withStyle(ChatFormatting.YELLOW)), false);
        }

        int total = plots.getPlots().size();
        int free = total - owned;
        int ownedCount = owned;

        source.sendSuccess(() -> GuiItems.gray(
                "소유 " + ownedCount + "개 / 빈 부지 " + free + "개 (전체 " + total + "개)"), false);

        // 경매 현황도 같이 보여준다 (레거시와 동일)
        for (AuctionState state : new AuctionState[]{
                AuctionState.PENDING_APPROVAL, AuctionState.SCHEDULED, AuctionState.ACTIVE}) {

            for (PlotAuction auction : auctions.getAuctionsByState(state)) {
                source.sendSuccess(() -> Component.literal("- ")
                        .withStyle(ChatFormatting.DARK_GRAY)
                        .append(Component.literal(auction.plotId + "번 경매")
                                .withStyle(ChatFormatting.AQUA))
                        .append(GuiItems.gray(" : " + PlotAuctionManager.describeState(state))), false);
            }
        }

        return owned;
    }

    // =========================
    // 경매 관리
    // =========================

    private static int viewPending(CommandSourceStack source, PlotAuctionManager auctions) {

        var pending = auctions.getAuctionsByState(AuctionState.PENDING_APPROVAL);

        if (pending.isEmpty()) {
            source.sendSuccess(() -> GuiItems.gray("승인 대기 중인 경매가 없습니다."), false);
            return 0;
        }

        source.sendSuccess(() -> Component.literal("===== 경매 승인 대기 =====")
                .withStyle(ChatFormatting.GOLD), false);

        for (PlotAuction auction : pending) {
            source.sendSuccess(() -> Component.literal("- ")
                    .withStyle(ChatFormatting.DARK_GRAY)
                    .append(Component.literal(auction.plotId + "번")
                            .withStyle(ChatFormatting.WHITE))
                    .append(GuiItems.gray(" / 신청자 "))
                    .append(Component.literal(auctions.nameOf(auction.sellerUuid))
                            .withStyle(ChatFormatting.YELLOW))
                    .append(GuiItems.gray(auction.resetOnSale ? " / 초기화 후 판매" : " / 부지 유지")), false);
        }

        return pending.size();
    }

    private static int accept(CommandContext<CommandSourceStack> ctx,
                              PlotAuctionManager auctions, Integer kstHour) {

        int plotId = IntegerArgumentType.getInteger(ctx, "plot");
        long price = LongArgumentType.getLong(ctx, "price");

        Long scheduledFinal = kstHour == null ? null : nextKst(kstHour);

        switch (auctions.approveAuction(plotId, price, scheduledFinal)) {

            case SUCCESS -> ctx.getSource().sendSuccess(() -> Component
                    .literal(plotId + "번 부지 경매를 " + price + " 잎으로 승인했습니다."
                            + (scheduledFinal == null
                                    ? " (즉시 시작)"
                                    : " (KST " + kstHour + "시 시작 예약)"))
                    .withStyle(ChatFormatting.GREEN), true);

            case NOT_PENDING -> ctx.getSource().sendFailure(GuiItems.text(
                    plotId + "번 부지는 승인 대기 상태가 아닙니다.", ChatFormatting.RED));

            case PRICE_TOO_LOW -> ctx.getSource().sendFailure(GuiItems.text(
                    "시작가는 " + PlotAuctionManager.MIN_STARTING_PRICE + " 잎 이상이어야 합니다.",
                    ChatFormatting.RED));
        }

        return 1;
    }

    private static int deny(CommandContext<CommandSourceStack> ctx, PlotAuctionManager auctions) {

        int plotId = IntegerArgumentType.getInteger(ctx, "plot");

        if (!auctions.denyAuction(plotId)) {
            ctx.getSource().sendFailure(GuiItems.text(
                    plotId + "번 부지는 승인 대기 상태가 아닙니다.", ChatFormatting.RED));
            return 0;
        }

        ctx.getSource().sendSuccess(() -> Component
                .literal(plotId + "번 부지의 경매 신청을 거절했습니다. (등록비 전액 환불)")
                .withStyle(ChatFormatting.GREEN), true);

        return 1;
    }

    /** 디스코드 경매 알림 시험 글 — 웹훅 주소 · 역할을 넣은 뒤 확인용. */
    private static int testNotice(CommandSourceStack source) {

        if (!AuctionDiscord.test()) {
            source.sendFailure(GuiItems.text("디스코드 웹훅 주소가 비어 있거나 이상합니다 — config/log_servermod-discord.json 의 webhook_url",
                    ChatFormatting.RED));
            return 0;
        }

        source.sendSuccess(() -> Component.literal("디스코드로 시험 글을 보냈습니다. 채널에 왔는지 확인하세요(실패하면 서버 로그에 남습니다).")
                .withStyle(ChatFormatting.GREEN), false);

        return 1;
    }

    /**
     * 다음에 돌아오는 KST 정시의 epoch millis. 이미 지난 시각이면 다음 날로 넘긴다.
     *
     * <p>레거시는 {@code at=kst20} 이라는 한 덩어리를 직접 뜯었는데, Brigadier 는
     * 따옴표 없는 인자에 {@code =} 를 허용하지 않아 그대로는 파싱조차 되지 않았다.
     * {@code at} 리터럴 + 정수 인자로 나누면 탭 완성과 범위 검사까지 따라온다.
     */
    private static long nextKst(int hour) {

        ZonedDateTime now = ZonedDateTime.now(KST);
        ZonedDateTime target = now.withHour(hour).withMinute(0).withSecond(0).withNano(0);

        if (!target.isAfter(now)) {
            target = target.plusDays(1);
        }

        return target.toInstant().toEpochMilli();
    }
}
