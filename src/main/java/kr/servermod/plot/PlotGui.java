package kr.servermod.plot;

import kr.servermod.gui.ChestGui;
import kr.servermod.gui.GuiItems;
import kr.servermod.gui.GuiPage;
import kr.servermod.gui.Sounds;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

import java.util.List;

/**
 * 부지 관리 화면(상자 창). 레거시 PlotGUI 배치를 그대로 옮겼다. 우리 모드가 있으면 직접 그린 창({@link PlotWindow}, 10-10)이
 * 먼저 열리고, 이건 그게 안 될 때. 경매 화면들은 아직 상자 창이라 새 창에서도 여기로 들어온다.
 *
 * 모든 화면을 4줄(36칸)로 맞췄다 — 부지 목록이 32칸을 써야 해서인데, 줄 수가 같아야
 * 화면을 옮길 때 창을 새로 열지 않아 마우스 커서가 튀지 않는다.
 */
public final class PlotGui {

    private static final int ROWS = 4;
    private static final int SLOT_BACK = 35;

    private PlotGui() {
    }

    public static void open(ServerPlayer player, PlotManager plots, PlotAuctionManager auctions) {
        ChestGui.open(player, new Main(plots, auctions));
    }

    /** 경매 화면에서 "뒤로가기"로 돌아올 때 쓴다. */
    static GuiPage mainPage(PlotManager plots, PlotAuctionManager auctions) {
        return new Main(plots, auctions);
    }

    static GuiPage myPlotsPage(PlotManager plots, PlotAuctionManager auctions) {
        return new MyPlots(plots, auctions);
    }

    /**
     * 경매 화면의 "뒤로가기" — 우리 모드가 있으면 부지 관리 새 창(10-10)으로, 아니면 상자 창의 그 쪽으로.
     * 새 창에서 경매장·경매 등록으로 들어왔다가 돌아갈 때 예전 상자 창 메뉴가 나오지 않게.
     */
    static void back(ServerPlayer player, ChestGui gui, GuiPage chestPage) {
        if (!PlotWindow.open(player)) {
            gui.setPage(chestPage);
        }
    }

    // =========================
    // 사기 · 반납 — 상자 창과 새 창({@link PlotWindow})이 같이 쓴다(안내·소리까지 같게)
    // =========================

    /** 빈 부지를 산다. 됐으면 true. */
    static boolean buy(ServerPlayer player, PlotManager plots, int plotId) {

        Plot plot = plots.getPlot(plotId);

        if (plot == null) {
            return false;
        }

        if (plot.isOwned()) {

            player.sendSystemMessage(plot.isOwner(player.getUUID())
                    ? GuiItems.text("이미 당신이 소유한 부지입니다. '내 부지'에서 반납할 수 있습니다.",
                            ChatFormatting.YELLOW)
                    : GuiItems.text("이미 다른 플레이어가 소유한 부지입니다.", ChatFormatting.RED));
            Sounds.deny(player);

            return false;
        }

        if (plots.ownedCount(player.getUUID()) >= PlotManager.MAX_PLOTS_PER_PLAYER) {

            player.sendSystemMessage(GuiItems.text(
                    "부지는 한 사람당 " + PlotManager.MAX_PLOTS_PER_PLAYER
                            + "칸까지만 가질 수 있습니다.", ChatFormatting.RED));
            Sounds.deny(player);

            return false;
        }

        if (!plots.buyPlot(player.getUUID(), plotId)) {

            player.sendSystemMessage(GuiItems.text(
                    "부지 구매에 실패했습니다. 필요 잎: " + PlotManager.PLOT_PRICE,
                    ChatFormatting.RED));
            Sounds.deny(player);

            return false;
        }

        player.sendSystemMessage(
                Component.literal(plotId + "번 부지를 구매했습니다! ")
                        .withStyle(ChatFormatting.GREEN)
                        .append(Component.literal("-" + PlotManager.PLOT_PRICE + " 잎")
                                .withStyle(ChatFormatting.YELLOW)));
        Sounds.bigBuy(player);

        return true;
    }

    /** 내 부지를 반납한다(건물 초기화 · 환급). 경매가 걸려 있으면 안 된다. 됐으면 true. */
    static boolean release(ServerPlayer player, PlotManager plots, PlotAuctionManager auctions, int plotId) {

        if (auctions.isInProgress(plotId)) {

            player.sendSystemMessage(GuiItems.text(
                    "경매가 진행 중인 부지는 반납할 수 없습니다.", ChatFormatting.RED));
            Sounds.deny(player);

            return false;
        }

        if (!plots.sellPlot(player.getUUID(), plotId)) {
            player.sendSystemMessage(GuiItems.text("부지 반납에 실패했습니다.", ChatFormatting.RED));
            Sounds.deny(player);
            return false;
        }

        // 유찰 쿨다운 기록이 남아 있으면 다음 주인이 애먼 재등록 대기에 걸린다
        auctions.onPlotReleased(plotId);

        player.sendSystemMessage(
                Component.literal(plotId + "번 부지를 반납했습니다! ")
                        .withStyle(ChatFormatting.GREEN)
                        .append(Component.literal("+" + PlotManager.SELL_REFUND + " 잎")
                                .withStyle(ChatFormatting.YELLOW)));
        Sounds.sell(player);

        return true;
    }

    // =========================
    // 메인
    // =========================

    private static final class Main implements GuiPage {

        private static final int SLOT_LIST = 11;
        private static final int SLOT_MINE = 13;
        private static final int SLOT_AUCTION = 15;
        private static final int SLOT_ADMIN = 17;
        private static final int SLOT_CLOSE = 31;

        private final PlotManager plots;
        private final PlotAuctionManager auctions;

        private Main(PlotManager plots, PlotAuctionManager auctions) {
            this.plots = plots;
            this.auctions = auctions;
        }

        @Override
        public Component title() {
            return Component.literal("부지 관리");
        }

        @Override
        public int rows() {
            return ROWS;
        }

        @Override
        public void build(ServerPlayer player, ChestGui gui) {

            gui.set(SLOT_LIST, GuiItems.of(Items.MAP,
                    GuiItems.text("부지 목록", ChatFormatting.AQUA)));

            gui.set(SLOT_MINE, GuiItems.of(Items.NAME_TAG,
                    GuiItems.text("내 부지", ChatFormatting.GREEN)));

            gui.set(SLOT_AUCTION, GuiItems.of(Items.CLOCK,
                    GuiItems.text("부지 경매장", ChatFormatting.GOLD)));

            if (player.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER)) {
                gui.set(SLOT_ADMIN, GuiItems.of(Items.WRITABLE_BOOK,
                        GuiItems.text("경매 승인 관리", ChatFormatting.LIGHT_PURPLE),
                        List.of(GuiItems.blank(), GuiItems.gray("관리자 전용"))));
            }

            gui.set(SLOT_CLOSE, GuiItems.of(Items.BARRIER,
                    GuiItems.text("닫기", ChatFormatting.RED)));
        }

        @Override
        public void onClick(ServerPlayer player, ChestGui gui, int slot, boolean rightClick) {

            switch (slot) {
                case SLOT_LIST -> gui.setPage(new PlotList(plots, auctions));
                case SLOT_MINE -> gui.setPage(new MyPlots(plots, auctions));
                case SLOT_AUCTION -> gui.setPage(new PlotAuctionGui.Market(plots, auctions));
                case SLOT_ADMIN -> {
                    if (player.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER)) {
                        gui.setPage(new PlotAuctionGui.AdminPending(plots, auctions));
                    }
                }
                case SLOT_CLOSE -> player.closeContainer();
                default -> {
                }
            }
        }
    }

    // =========================
    // 부지 목록 (32칸 = 슬롯 0~31)
    // =========================

    private static final class PlotList implements GuiPage {

        private final PlotManager plots;
        private final PlotAuctionManager auctions;

        private PlotList(PlotManager plots, PlotAuctionManager auctions) {
            this.plots = plots;
            this.auctions = auctions;
        }

        @Override
        public Component title() {
            return Component.literal("부지 목록");
        }

        @Override
        public int rows() {
            return ROWS;
        }

        @Override
        public void build(ServerPlayer player, ChestGui gui) {

            for (Plot plot : plots.getPlots().values()) {

                int slot = plot.getId() - 1;

                if (slot < 0 || slot > 31) {
                    continue;
                }

                gui.set(slot, icon(player, plot));
            }

            gui.set(SLOT_BACK, GuiItems.of(Items.ARROW, GuiItems.gray("뒤로가기")));
        }

        private static net.minecraft.world.item.ItemStack icon(ServerPlayer player, Plot plot) {

            Item item;
            Component status;

            if (!plot.isOwned()) {
                item = Items.WOOL.pick(DyeColor.LIME);
                status = GuiItems.text("구매 가능", ChatFormatting.GREEN);
            } else if (plot.isOwner(player.getUUID())) {
                item = Items.WOOL.pick(DyeColor.BLUE);
                status = GuiItems.text("내 부지", ChatFormatting.AQUA);
            } else {
                item = Items.WOOL.pick(DyeColor.RED);
                status = GuiItems.text("다른 플레이어 소유", ChatFormatting.RED);
            }

            return GuiItems.of(item,
                    Component.literal(plot.getId() + "번 부지").withStyle(ChatFormatting.WHITE),
                    List.of(
                            GuiItems.blank(),
                            status,
                            GuiItems.blank(),
                            GuiItems.gray("가격: ")
                                    .copy().append(Component.literal(PlotManager.PLOT_PRICE + " 잎")
                                            .withStyle(ChatFormatting.WHITE))
                    ));
        }

        @Override
        public void onClick(ServerPlayer player, ChestGui gui, int slot, boolean rightClick) {

            if (slot == SLOT_BACK) {
                gui.setPage(new Main(plots, auctions));
                return;
            }

            if (slot < 0 || slot > 31) {
                return;
            }

            if (buy(player, plots, slot + 1)) {
                gui.refresh();
            }
        }
    }

    // =========================
    // 내 부지
    // =========================

    private static final class MyPlots implements GuiPage {

        private final PlotManager plots;
        private final PlotAuctionManager auctions;

        /** 슬롯 → 부지 번호. 레거시는 아이템 이름을 파싱했는데 그건 깨지기 쉬워서 표로 들고 있는다. */
        private final int[] slotToPlot = new int[32];

        private MyPlots(PlotManager plots, PlotAuctionManager auctions) {
            this.plots = plots;
            this.auctions = auctions;
        }

        @Override
        public Component title() {
            return Component.literal("내 부지");
        }

        @Override
        public int rows() {
            return ROWS;
        }

        @Override
        public void build(ServerPlayer player, ChestGui gui) {

            java.util.Arrays.fill(slotToPlot, 0);

            int slot = 0;

            for (Plot plot : plots.getPlots().values()) {

                if (!plot.isOwner(player.getUUID()) || slot > 31) {
                    continue;
                }

                slotToPlot[slot] = plot.getId();

                PlotAuctionManager.PlotAuction auction = auctions.getAuction(plot.getId());

                boolean locked = auction != null
                        && auction.state != PlotAuctionManager.AuctionState.COOLDOWN;

                List<Component> lore = locked
                        ? List.of(
                                GuiItems.blank(),
                                GuiItems.text(PlotAuctionManager.describeState(auction.state),
                                        ChatFormatting.GOLD),
                                GuiItems.blank(),
                                GuiItems.text("경매가 끝날 때까지 반납할 수 없습니다",
                                        ChatFormatting.RED))
                        : List.of(
                                GuiItems.blank(),
                                GuiItems.text("내 소유 부지", ChatFormatting.AQUA),
                                GuiItems.blank(),
                                GuiItems.text("좌클릭 ", ChatFormatting.YELLOW)
                                        .copy().append(GuiItems.gray("- 반납")),
                                GuiItems.text("우클릭 ", ChatFormatting.GOLD)
                                        .copy().append(GuiItems.gray("- 경매 등록")));

                gui.set(slot, GuiItems.of(
                        Items.WOOL.pick(locked ? DyeColor.ORANGE : DyeColor.BLUE),
                        Component.literal(plot.getId() + "번 부지").withStyle(ChatFormatting.WHITE),
                        lore));

                slot++;
            }

            if (slot == 0) {
                gui.set(13, GuiItems.of(Items.PAPER,
                        GuiItems.text("소유한 부지가 없습니다", ChatFormatting.GRAY),
                        List.of(GuiItems.blank(), GuiItems.gray("'부지 목록'에서 구매할 수 있습니다"))));
            }

            gui.set(SLOT_BACK, GuiItems.of(Items.ARROW, GuiItems.gray("뒤로가기")));
        }

        @Override
        public void onClick(ServerPlayer player, ChestGui gui, int slot, boolean rightClick) {

            if (slot == SLOT_BACK) {
                gui.setPage(new Main(plots, auctions));
                return;
            }

            if (slot < 0 || slot > 31 || slotToPlot[slot] == 0) {
                return;
            }

            int plotId = slotToPlot[slot];

            // 레거시는 쉬프트+클릭으로 경매 등록에 들어갔는데, 쉬프트 클릭은 이제 GUI 에서
            // 걸러지므로(Q·숫자키와 함께 차단) 우클릭을 같은 용도로 쓴다.
            if (rightClick) {
                gui.setPage(new PlotAuctionGui.ListingChoice(plots, auctions, plotId));
                return;
            }

            // 경매에 올려둔 부지를 반납해버리면 낙찰자에게 넘길 부지가 사라진다
            if (auctions.isInProgress(plotId)) {

                player.sendSystemMessage(GuiItems.text(
                        "경매가 진행 중인 부지는 반납할 수 없습니다.", ChatFormatting.RED));
                Sounds.deny(player);

                return;
            }

            gui.setPage(new Confirm(plots, auctions, plotId));
        }
    }

    // =========================
    // 반납 확인
    // =========================

    private static final class Confirm implements GuiPage {

        private static final int SLOT_YES = 11;
        private static final int SLOT_INFO = 13;
        private static final int SLOT_NO = 15;

        private final PlotManager plots;
        private final PlotAuctionManager auctions;
        private final int plotId;

        private Confirm(PlotManager plots, PlotAuctionManager auctions, int plotId) {
            this.plots = plots;
            this.auctions = auctions;
            this.plotId = plotId;
        }

        @Override
        public Component title() {
            return Component.literal("부지 반납 확인 - " + plotId);
        }

        @Override
        public int rows() {
            return ROWS;
        }

        @Override
        public void build(ServerPlayer player, ChestGui gui) {

            gui.set(SLOT_INFO, GuiItems.of(Items.PAPER,
                    Component.literal(plotId + "번 부지 반납").withStyle(ChatFormatting.WHITE),
                    List.of(
                            GuiItems.blank(),
                            GuiItems.gray("환급: ")
                                    .copy().append(Component.literal(PlotManager.SELL_REFUND + " 잎")
                                            .withStyle(ChatFormatting.WHITE)),
                            GuiItems.text("반납 시 건축물이 모두 초기화됩니다.", ChatFormatting.RED)
                    )));

            gui.set(SLOT_YES, GuiItems.of(Items.WOOL.pick(DyeColor.LIME),
                    GuiItems.text("반납 확정", ChatFormatting.GREEN)));

            gui.set(SLOT_NO, GuiItems.of(Items.WOOL.pick(DyeColor.RED),
                    GuiItems.text("취소", ChatFormatting.RED)));
        }

        @Override
        public void onClick(ServerPlayer player, ChestGui gui, int slot, boolean rightClick) {

            if (slot == SLOT_NO) {
                gui.setPage(new MyPlots(plots, auctions));
                return;
            }

            if (slot != SLOT_YES) {
                return;
            }

            release(player, plots, auctions, plotId);
            gui.setPage(new MyPlots(plots, auctions));
        }
    }
}
