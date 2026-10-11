package kr.servermod.plot;

import kr.servermod.gui.ChestGui;
import kr.servermod.gui.GuiItems;
import kr.servermod.gui.GuiPage;
import kr.servermod.gui.Sounds;
import kr.servermod.plot.PlotAuctionManager.AuctionState;
import kr.servermod.plot.PlotAuctionManager.PlotAuction;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Items;

import java.util.List;

/**
 * 부지 경매 화면들. 레거시 PlotAuctionGUI 배치를 그대로 옮겼다.
 *
 * 레거시는 화면이 상태를 못 들고 있어서 "선택한 유지/초기화"와 "조정 중인 시작가"를
 * 플레이어별 Map 에 임시 보관했는데, 화면이 객체가 되면서 그냥 필드로 들어갔다.
 * 아이템 이름에서 숫자만 뽑아 부지 번호를 알아내던 것도 필요 없어졌다.
 */
public final class PlotAuctionGui {

    private static final int ROWS = 4;
    private static final int SLOT_BACK = 35;

    private PlotAuctionGui() {
    }

    private static boolean isAdmin(ServerPlayer player) {
        return player.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER);
    }

    private static void tell(ServerPlayer player, String message, ChatFormatting color) {
        player.sendSystemMessage(Component.literal(message).withStyle(color));

        // 경매 창의 초록 안내는 전부 성공(입찰·등록 신청·승인)이다
        if (color == ChatFormatting.GREEN) {
            Sounds.select(player);
        } else {
            Sounds.forMessage(player, color);
        }
    }

    // =========================
    // 입찰 · 등록 신청 — 상자 창과 새 창({@link AuctionWindow})이 같이 쓴다(안내·소리까지 같게)
    // =========================

    /** 입찰. 됐으면 true. 잎은 낙찰될 때 빠진다. */
    static boolean bid(ServerPlayer player, PlotAuctionManager auctions, int plotId, long amount) {

        switch (auctions.placeBid(player, plotId, amount)) {
            case SUCCESS -> {
                tell(player, plotId + "번 부지에 " + amount + " 잎으로 입찰했습니다.", ChatFormatting.GREEN);
                return true;
            }
            case TOO_LOW -> tell(player, "입찰가가 너무 낮습니다.", ChatFormatting.RED);
            case NOT_ENOUGH_COINS -> tell(player, "잎이 부족합니다.", ChatFormatting.RED);
            case IS_SELLER -> tell(player, "자신이 등록한 부지엔 입찰할 수 없습니다.", ChatFormatting.RED);
            case NOT_ACTIVE -> tell(player, "이미 종료된 경매입니다.", ChatFormatting.RED);
        }

        return false;
    }

    /** 경매 등록 신청(등록비를 내고 관리자 승인을 기다린다). 됐으면 true. */
    static boolean list(ServerPlayer player, PlotAuctionManager auctions, int plotId, boolean resetOnSale) {

        switch (auctions.requestAuction(player, plotId, resetOnSale)) {
            case SUCCESS -> {
                tell(player, plotId + "번 부지를 경매에 등록 신청했습니다. "
                        + "관리자 승인을 기다려주세요. (-" + PlotAuctionManager.LISTING_FEE + " 잎)", ChatFormatting.GREEN);
                return true;
            }
            case NOT_OWNER -> tell(player, "당신이 소유한 부지가 아닙니다.", ChatFormatting.RED);
            case ALREADY_LISTED -> tell(player, "이미 경매 절차가 진행 중인 부지입니다.", ChatFormatting.RED);
            case ON_COOLDOWN -> tell(player, "유찰된 지 얼마 안 된 부지입니다. 잠시 후 다시 시도해주세요.",
                    ChatFormatting.RED);
            case NOT_ENOUGH_COINS -> tell(player,
                    "등록비(" + PlotAuctionManager.LISTING_FEE + " 잎)가 부족합니다.", ChatFormatting.RED);
        }

        return false;
    }

    // =========================
    // 경매장 (입찰자)
    // =========================

    static final class Market implements GuiPage {

        private final PlotManager plots;
        private final PlotAuctionManager auctions;

        /** 진열 슬롯 → 부지 번호 */
        private final int[] slotToPlot = new int[32];

        Market(PlotManager plots, PlotAuctionManager auctions) {
            this.plots = plots;
            this.auctions = auctions;
        }

        @Override
        public Component title() {
            return Component.literal("부지 경매장");
        }

        @Override
        public int rows() {
            return ROWS;
        }

        @Override
        public void build(ServerPlayer player, ChestGui gui) {

            java.util.Arrays.fill(slotToPlot, 0);

            int slot = 0;

            for (PlotAuction auction : auctions.getAuctionsByState(AuctionState.ACTIVE)) {

                if (slot > 31) {
                    break;
                }

                slotToPlot[slot] = auction.plotId;

                Component priceLine = auction.currentBid != null
                        ? GuiItems.gray("현재가: ").copy().append(Component
                                .literal(auction.currentBid + " 잎").withStyle(ChatFormatting.WHITE))
                        : GuiItems.gray("시작가: ").copy().append(Component
                                .literal(auction.startingPrice + " 잎").withStyle(ChatFormatting.WHITE));

                gui.set(slot, GuiItems.of(Items.GOLD_NUGGET,
                        Component.literal(auction.plotId + "번 부지 경매").withStyle(ChatFormatting.YELLOW),
                        List.of(
                                GuiItems.blank(),
                                priceLine,
                                GuiItems.gray("다음 최소 입찰가: ").copy().append(Component
                                        .literal(auctions.getMinimumNextBid(auction) + " 잎")
                                        .withStyle(ChatFormatting.WHITE)),
                                GuiItems.blank(),
                                GuiItems.text("클릭하여 상세 보기", ChatFormatting.GREEN)
                        )));

                slot++;
            }

            if (slot == 0) {
                gui.set(13, GuiItems.of(Items.BARRIER,
                        GuiItems.gray("진행 중인 경매가 없습니다")));
            }

            gui.set(SLOT_BACK, GuiItems.of(Items.ARROW, GuiItems.gray("뒤로가기")));
        }

        @Override
        public void onClick(ServerPlayer player, ChestGui gui, int slot, boolean rightClick) {

            if (slot == SLOT_BACK) {
                PlotGui.back(player, gui, PlotGui.mainPage(plots, auctions));
                return;
            }

            if (slot < 0 || slot > 31 || slotToPlot[slot] == 0) {
                return;
            }

            gui.setPage(new Detail(plots, auctions, slotToPlot[slot]));
        }
    }

    // =========================
    // 경매 상세 / 입찰
    // =========================

    private static final class Detail implements GuiPage {

        private static final int SLOT_BID = 11;
        private static final int SLOT_INFO = 13;

        private final PlotManager plots;
        private final PlotAuctionManager auctions;
        private final int plotId;

        private Detail(PlotManager plots, PlotAuctionManager auctions, int plotId) {
            this.plots = plots;
            this.auctions = auctions;
            this.plotId = plotId;
        }

        @Override
        public Component title() {
            return Component.literal("경매 상세 - " + plotId);
        }

        @Override
        public int rows() {
            return ROWS;
        }

        @Override
        public void build(ServerPlayer player, ChestGui gui) {

            PlotAuction auction = auctions.getAuction(plotId);

            if (auction == null || auction.state != AuctionState.ACTIVE) {
                gui.set(SLOT_INFO, GuiItems.of(Items.BARRIER,
                        GuiItems.text("이미 종료된 경매입니다", ChatFormatting.RED)));
                gui.set(SLOT_BACK, GuiItems.of(Items.ARROW, GuiItems.gray("뒤로가기")));
                return;
            }

            Component bidderLine = auction.currentBidderUuid != null
                    ? GuiItems.gray("현재 최고 입찰자: ").copy().append(Component
                            .literal(auctions.nameOf(auction.currentBidderUuid))
                            .withStyle(ChatFormatting.WHITE))
                    : GuiItems.gray("아직 입찰이 없습니다");

            long nextBid = auctions.getMinimumNextBid(auction);
            long jumpBid = auctions.getJumpBid(auction);

            Component priceLine = auction.currentBid != null
                    ? GuiItems.gray("현재가: ").copy().append(Component
                            .literal(auction.currentBid + " 잎").withStyle(ChatFormatting.YELLOW))
                    : GuiItems.gray("현재가: ").copy().append(Component
                            .literal(auction.startingPrice + " 잎 (시작가 그대로)")
                            .withStyle(ChatFormatting.YELLOW));

            gui.set(SLOT_INFO, GuiItems.of(Items.PAPER,
                    Component.literal(plotId + "번 부지 경매").withStyle(ChatFormatting.WHITE),
                    List.of(
                            GuiItems.blank(),
                            GuiItems.gray("시작가: ").copy().append(Component
                                    .literal(auction.startingPrice + " 잎")
                                    .withStyle(ChatFormatting.WHITE)),
                            priceLine,
                            bidderLine,
                            GuiItems.gray("마지막 입찰 후 " + PlotAuctionManager.SETTLE_MINUTES
                                    + "분간 추가 입찰이 없으면 낙찰됩니다"),
                            GuiItems.blank(),
                            GuiItems.text("다음 최소 입찰가: ", ChatFormatting.YELLOW).copy()
                                    .append(Component.literal(nextBid + " 잎")
                                            .withStyle(ChatFormatting.WHITE))
                    )));

            // 첫 입찰은 시작가 그대로 넣는 것이 정상이라 좌클릭이 "안 오르는" 것처럼 보인다.
            // 헷갈리지 않게 안내 문구를 붙였다.
            Component leftLine = auction.currentBid != null
                    ? GuiItems.gray("좌클릭: ").copy().append(Component
                            .literal(nextBid + " 잎 (+" + PlotAuctionManager.MIN_BID_INCREMENT + ")")
                            .withStyle(ChatFormatting.WHITE))
                    : GuiItems.gray("좌클릭: ").copy().append(Component
                            .literal(nextBid + " 잎 (시작가로 첫 입찰)")
                            .withStyle(ChatFormatting.WHITE));

            gui.set(SLOT_BID, GuiItems.of(Items.WOOL.pick(DyeColor.LIME),
                    GuiItems.text("입찰하기", ChatFormatting.GREEN),
                    List.of(
                            GuiItems.blank(),
                            leftLine,
                            GuiItems.gray("우클릭: ").copy().append(Component
                                    .literal(jumpBid + " 잎 (+"
                                            + PlotAuctionManager.JUMP_BID_INCREMENT + ")")
                                    .withStyle(ChatFormatting.WHITE))
                    )));

            gui.set(SLOT_BACK, GuiItems.of(Items.ARROW, GuiItems.gray("뒤로가기")));
        }

        @Override
        public void onClick(ServerPlayer player, ChestGui gui, int slot, boolean rightClick) {

            if (slot == SLOT_BACK) {
                gui.setPage(new Market(plots, auctions));
                return;
            }

            if (slot != SLOT_BID) {
                return;
            }

            PlotAuction auction = auctions.getAuction(plotId);

            if (auction == null) {
                gui.setPage(new Market(plots, auctions));
                return;
            }

            // 레거시는 쉬프트+클릭으로 크게 올렸는데, 쉬프트 클릭은 이제 GUI 에서 걸러지므로
            // 우클릭을 같은 용도로 쓴다. 표시된 금액과 어긋나지 않게 계산을 build() 와 공유한다.
            long amount = rightClick
                    ? auctions.getJumpBid(auction)
                    : auctions.getMinimumNextBid(auction);

            bid(player, auctions, plotId, amount);
            gui.refresh();
        }
    }

    // =========================
    // 판매자 - 등록 방식 선택
    // =========================

    static final class ListingChoice implements GuiPage {

        private static final int SLOT_KEEP = 11;
        private static final int SLOT_RESET = 15;

        private final PlotManager plots;
        private final PlotAuctionManager auctions;
        private final int plotId;

        ListingChoice(PlotManager plots, PlotAuctionManager auctions, int plotId) {
            this.plots = plots;
            this.auctions = auctions;
            this.plotId = plotId;
        }

        @Override
        public Component title() {
            return Component.literal("경매 등록 방식 - " + plotId);
        }

        @Override
        public int rows() {
            return ROWS;
        }

        @Override
        public void build(ServerPlayer player, ChestGui gui) {

            PlotAuction existing = auctions.getAuction(plotId);

            if (existing != null) {
                gui.set(13, GuiItems.of(Items.BARRIER,
                        GuiItems.text("이미 경매 절차가 진행 중입니다", ChatFormatting.RED),
                        List.of(GuiItems.blank(),
                                GuiItems.gray("상태: " + PlotAuctionManager.describeState(existing.state)))));
                gui.set(SLOT_BACK, GuiItems.of(Items.ARROW, GuiItems.gray("뒤로가기")));
                return;
            }

            gui.set(SLOT_KEEP, GuiItems.of(Items.GRASS_BLOCK,
                    GuiItems.text("부지를 유지한 채로 판매", ChatFormatting.GREEN),
                    List.of(GuiItems.blank(), GuiItems.gray("건축물이 그대로 낙찰자에게 넘어갑니다"))));

            gui.set(SLOT_RESET, GuiItems.of(Items.BARRIER,
                    GuiItems.text("부지를 초기화하고 판매", ChatFormatting.RED),
                    List.of(GuiItems.blank(),
                            GuiItems.gray("낙찰 시점에 빈 땅으로 초기화된 뒤"),
                            GuiItems.gray("낙찰자에게 넘어갑니다"))));

            gui.set(SLOT_BACK, GuiItems.of(Items.ARROW, GuiItems.gray("뒤로가기")));
        }

        @Override
        public void onClick(ServerPlayer player, ChestGui gui, int slot, boolean rightClick) {

            switch (slot) {
                case SLOT_KEEP -> gui.setPage(new ListingConfirm(plots, auctions, plotId, false));
                case SLOT_RESET -> gui.setPage(new ListingConfirm(plots, auctions, plotId, true));
                case SLOT_BACK -> PlotGui.back(player, gui, PlotGui.myPlotsPage(plots, auctions));
                default -> {
                }
            }
        }
    }

    // =========================
    // 판매자 - 등록 확인
    // =========================

    private static final class ListingConfirm implements GuiPage {

        private static final int SLOT_YES = 11;
        private static final int SLOT_INFO = 13;
        private static final int SLOT_NO = 15;

        private final PlotManager plots;
        private final PlotAuctionManager auctions;
        private final int plotId;
        private final boolean resetOnSale;

        private ListingConfirm(PlotManager plots, PlotAuctionManager auctions,
                               int plotId, boolean resetOnSale) {
            this.plots = plots;
            this.auctions = auctions;
            this.plotId = plotId;
            this.resetOnSale = resetOnSale;
        }

        @Override
        public Component title() {
            return Component.literal("경매 등록 확인 - " + plotId);
        }

        @Override
        public int rows() {
            return ROWS;
        }

        @Override
        public void build(ServerPlayer player, ChestGui gui) {

            gui.set(SLOT_INFO, GuiItems.of(Items.PAPER,
                    Component.literal(plotId + "번 부지 경매 등록").withStyle(ChatFormatting.WHITE),
                    List.of(
                            GuiItems.blank(),
                            GuiItems.gray("방식: ").copy().append(resetOnSale
                                    ? GuiItems.text("초기화 후 판매", ChatFormatting.RED)
                                    : GuiItems.text("부지 유지", ChatFormatting.GREEN)),
                            GuiItems.gray("등록비: ").copy().append(Component
                                    .literal(PlotAuctionManager.LISTING_FEE + " 잎")
                                    .withStyle(ChatFormatting.WHITE)),
                            GuiItems.blank(),
                            GuiItems.text("한 번 등록하면 되돌릴 수 없습니다", ChatFormatting.RED)
                    )));

            gui.set(SLOT_YES, GuiItems.of(Items.WOOL.pick(DyeColor.LIME),
                    GuiItems.text("등록 확정", ChatFormatting.GREEN)));

            gui.set(SLOT_NO, GuiItems.of(Items.WOOL.pick(DyeColor.RED),
                    GuiItems.text("취소", ChatFormatting.RED)));
        }

        @Override
        public void onClick(ServerPlayer player, ChestGui gui, int slot, boolean rightClick) {

            if (slot == SLOT_NO) {
                PlotGui.back(player, gui, PlotGui.myPlotsPage(plots, auctions));
                return;
            }

            if (slot != SLOT_YES) {
                return;
            }

            list(player, auctions, plotId, resetOnSale);
            PlotGui.back(player, gui, PlotGui.myPlotsPage(plots, auctions));
        }
    }

    // =========================
    // 관리자 - 승인 대기 목록
    // =========================

    static final class AdminPending implements GuiPage {

        private final PlotManager plots;
        private final PlotAuctionManager auctions;

        private final int[] slotToPlot = new int[32];

        AdminPending(PlotManager plots, PlotAuctionManager auctions) {
            this.plots = plots;
            this.auctions = auctions;
        }

        @Override
        public Component title() {
            return Component.literal("경매 승인 대기 목록");
        }

        @Override
        public int rows() {
            return ROWS;
        }

        @Override
        public void build(ServerPlayer player, ChestGui gui) {

            java.util.Arrays.fill(slotToPlot, 0);

            int slot = 0;

            for (PlotAuction auction : auctions.getAuctionsByState(AuctionState.PENDING_APPROVAL)) {

                if (slot > 31) {
                    break;
                }

                slotToPlot[slot] = auction.plotId;

                gui.set(slot, GuiItems.of(Items.WRITABLE_BOOK,
                        Component.literal(auction.plotId + "번 부지 경매 신청")
                                .withStyle(ChatFormatting.YELLOW),
                        List.of(
                                GuiItems.blank(),
                                GuiItems.gray("신청자: ").copy().append(Component
                                        .literal(auctions.nameOf(auction.sellerUuid))
                                        .withStyle(ChatFormatting.WHITE)),
                                GuiItems.gray("방식: ").copy().append(auction.resetOnSale
                                        ? GuiItems.text("초기화 후 판매", ChatFormatting.RED)
                                        : GuiItems.text("부지 유지", ChatFormatting.GREEN)),
                                GuiItems.blank(),
                                GuiItems.text("클릭하여 가격 설정/승인", ChatFormatting.GREEN)
                        )));

                slot++;
            }

            if (slot == 0) {
                gui.set(13, GuiItems.of(Items.BARRIER,
                        GuiItems.gray("승인 대기 중인 경매가 없습니다")));
            }

            gui.set(SLOT_BACK, GuiItems.of(Items.ARROW, GuiItems.gray("뒤로가기")));
        }

        @Override
        public void onClick(ServerPlayer player, ChestGui gui, int slot, boolean rightClick) {

            if (!isAdmin(player)) {
                return;
            }

            if (slot == SLOT_BACK) {
                PlotGui.back(player, gui, PlotGui.mainPage(plots, auctions));
                return;
            }

            if (slot < 0 || slot > 31 || slotToPlot[slot] == 0) {
                return;
            }

            gui.setPage(new AdminPrice(plots, auctions, slotToPlot[slot]));
        }
    }

    // =========================
    // 관리자 - 가격 설정
    // =========================

    private static final class AdminPrice implements GuiPage {

        /**
         * 시작가를 조정할 때 한 번에 움직이는 양. 우클릭은 열 배.
         *
         * <p>안내문과 실제 동작이 같은 값을 쓰게 상수로 뺐다. 0.7.0 에서 동작만 열 배로 바꾸고
         * 안내문은 그대로 둬서, 한동안 "+1,000" 이라 써놓고 1만씩 움직였다.
         */
        private static final long PRICE_STEP = 1_000L;
        private static final long PRICE_STEP_LARGE = 10_000L;

        private static final int SLOT_UP = 10;
        private static final int SLOT_INFO = 13;
        private static final int SLOT_DOWN = 16;
        private static final int SLOT_APPROVE = 21;
        private static final int SLOT_DENY = 23;

        private final PlotManager plots;
        private final PlotAuctionManager auctions;
        private final int plotId;

        /** 레거시는 관리자별 Map 에 담아뒀지만 화면이 객체가 되면서 필드로 충분해졌다. */
        private long price = PlotAuctionManager.MIN_STARTING_PRICE;

        private AdminPrice(PlotManager plots, PlotAuctionManager auctions, int plotId) {
            this.plots = plots;
            this.auctions = auctions;
            this.plotId = plotId;
        }

        @Override
        public Component title() {
            return Component.literal("경매 가격 설정 - " + plotId);
        }

        @Override
        public int rows() {
            return ROWS;
        }

        @Override
        public void build(ServerPlayer player, ChestGui gui) {

            gui.set(SLOT_INFO, GuiItems.of(Items.PAPER,
                    GuiItems.gray("현재 시작가: ").copy().append(Component
                            .literal(price + " 잎").withStyle(ChatFormatting.YELLOW)),
                    List.of(GuiItems.blank(),
                            GuiItems.gray("최소 " + PlotAuctionManager.MIN_STARTING_PRICE + " 잎"))));

            gui.set(SLOT_UP, GuiItems.of(Items.DYE.pick(DyeColor.LIME),
                    GuiItems.text("가격 올리기", ChatFormatting.GREEN),
                    List.of(GuiItems.blank(),
                            GuiItems.gray("좌클릭 +" + PRICE_STEP + " / 우클릭 +" + PRICE_STEP_LARGE))));

            gui.set(SLOT_DOWN, GuiItems.of(Items.DYE.pick(DyeColor.RED),
                    GuiItems.text("가격 내리기", ChatFormatting.RED),
                    List.of(GuiItems.blank(),
                            GuiItems.gray("좌클릭 -" + PRICE_STEP + " / 우클릭 -" + PRICE_STEP_LARGE))));

            gui.set(SLOT_APPROVE, GuiItems.of(Items.WOOL.pick(DyeColor.LIME),
                    GuiItems.text("이 가격으로 승인", ChatFormatting.GREEN)));

            gui.set(SLOT_DENY, GuiItems.of(Items.WOOL.pick(DyeColor.RED),
                    GuiItems.text("거절 (등록비 전액 환불)", ChatFormatting.RED)));

            gui.set(SLOT_BACK, GuiItems.of(Items.ARROW, GuiItems.gray("뒤로가기")));
        }

        @Override
        public void onClick(ServerPlayer player, ChestGui gui, int slot, boolean rightClick) {

            if (!isAdmin(player)) {
                return;
            }

            long delta = rightClick ? PRICE_STEP_LARGE : PRICE_STEP;

            switch (slot) {

                case SLOT_UP -> {
                    price += delta;
                    gui.refresh();
                }

                case SLOT_DOWN -> {
                    price = Math.max(PlotAuctionManager.MIN_STARTING_PRICE, price - delta);
                    gui.refresh();
                }

                case SLOT_APPROVE -> {
                    switch (auctions.approveAuction(plotId, price, null)) {
                        case SUCCESS -> tell(player,
                                plotId + "번 부지 경매를 " + price + " 잎으로 승인했습니다.",
                                ChatFormatting.GREEN);
                        case NOT_PENDING -> tell(player, "승인 대기 상태가 아닙니다.", ChatFormatting.RED);
                        case PRICE_TOO_LOW -> tell(player,
                                "시작가는 " + PlotAuctionManager.MIN_STARTING_PRICE + " 잎 이상이어야 합니다.",
                                ChatFormatting.RED);
                    }
                    gui.setPage(new AdminPending(plots, auctions));
                }

                case SLOT_DENY -> {
                    boolean denied = auctions.denyAuction(plotId);

                    tell(player,
                            denied ? plotId + "번 부지의 경매 신청을 거절했습니다. (등록비 전액 환불)"
                                   : "거절에 실패했습니다.",
                            denied ? ChatFormatting.GREEN : ChatFormatting.RED);

                    gui.setPage(new AdminPending(plots, auctions));
                }

                case SLOT_BACK -> gui.setPage(new AdminPending(plots, auctions));

                default -> {
                }
            }
        }
    }
}
