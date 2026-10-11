package kr.servermod.plotworld;

import kr.servermod.gui.ChestGui;
import kr.servermod.gui.GuiItems;
import kr.servermod.gui.GuiPage;
import kr.servermod.gui.Sounds;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * 부지 월드 광장의 부지 관리인 창.
 *
 * <pre>
 *   부지 관리인 ─┬─ 지도 ──► (빈 칸) 구매 확인 ──► 그 칸으로 이동
 *               │         (내 칸·남의 칸) 그 칸으로 이동
 *               ├─ 내 부지 ──► 좌클릭 이동 / 우클릭 반납 확인
 *               └─ 돌아가기 ──► 넘어오기 전 자리
 * </pre>
 *
 * <p>칸이 2,600개 넘게 있어서 1차처럼 목록으로 늘어놓을 수 없다. 그래서 지도다 — 한 화면에
 * 9×5 칸을 보여주고 화살표로 넘긴다. 위가 북쪽(z 가 작은 쪽)이다.
 */
public final class PlotWorldGui {

    private PlotWorldGui() {
    }

    public static void open(ServerPlayer player, PlotWorldManager manager) {
        ChestGui.open(player, new Main(manager));
    }

    // =========================
    // 첫 화면
    // =========================

    /**
     * 부지 관리인 창은 전부 여섯 줄이다. 첫 화면만 세 줄이었더니 지도(여섯 줄)로 넘어갈 때마다
     * 창을 새로 열어 커서가 가운데로 튀었다(사용자 지적). 줄 수가 같으면 창 하나로 넘어간다.
     */
    private static final int ROWS = 6;

    private static final class Main implements GuiPage {

        private static final int SLOT_MAP = 20;
        private static final int SLOT_MINE = 22;
        private static final int SLOT_LEAVE = 24;
        private static final int SLOT_CLOSE = 49;

        private final PlotWorldManager manager;

        private Main(PlotWorldManager manager) {
            this.manager = manager;
        }

        @Override
        public Component title() {
            return Component.literal("부지 관리인");
        }

        @Override
        public int rows() {
            return ROWS;
        }

        @Override
        public void build(ServerPlayer player, ChestGui gui) {

            gui.set(SLOT_MAP, GuiItems.of(Items.MAP, GuiItems.text("부지 지도", ChatFormatting.AQUA)));
            gui.set(SLOT_MINE, GuiItems.of(Items.NAME_TAG, GuiItems.text("내 부지", ChatFormatting.GREEN)));
            gui.set(SLOT_LEAVE, GuiItems.of(Items.COMPASS, GuiItems.text("돌아가기", ChatFormatting.YELLOW)));
            gui.set(SLOT_CLOSE, GuiItems.of(Items.BARRIER, GuiItems.text("닫기", ChatFormatting.RED)));
        }

        @Override
        public void onClick(ServerPlayer player, ChestGui gui, int slot, boolean rightClick) {

            switch (slot) {
                case SLOT_MAP -> gui.setPage(new MapPage(manager, 0, 0));
                case SLOT_MINE -> gui.setPage(new MyPlots(manager));
                case SLOT_LEAVE -> leave(player, manager);
                case SLOT_CLOSE -> player.closeContainer();
                default -> {
                }
            }
        }
    }

    // =========================
    // 지도
    // =========================

    /**
     * 위 다섯 줄이 지도(9×5 칸), 맨 아랫줄이 조작. 가운데 칸이 {@code (centerX, centerZ)}.
     *
     * <p>연두 = 빈 칸, 파랑 = 내 칸, 빨강 = 남의 칸, 흰 = 광장, 검정 = 바둑판 밖.
     */
    private static final class MapPage implements GuiPage {

        private static final int WIDTH = 9;
        private static final int HEIGHT = 5;

        private static final int SLOT_WEST = 45;
        private static final int SLOT_NORTH = 46;
        private static final int SLOT_SOUTH = 47;
        private static final int SLOT_EAST = 48;
        private static final int SLOT_HOME = 50;
        private static final int SLOT_BACK = 53;

        /** 화살표 한 번에 옮기는 칸 수 — 화면의 반쯤, 방금 보던 곳이 조금 남게. */
        private static final int STEP_X = 4;
        private static final int STEP_Z = 2;

        private final PlotWorldManager manager;
        private final int centerX;
        private final int centerZ;

        private MapPage(PlotWorldManager manager, int centerX, int centerZ) {
            this.manager = manager;
            this.centerX = clamp(centerX);
            this.centerZ = clamp(centerZ);
        }

        private static int clamp(int value) {
            return Math.max(-PlotWorld.RADIUS, Math.min(PlotWorld.RADIUS, value));
        }

        @Override
        public Component title() {
            return Component.literal("부지 지도 — 가운데 (" + centerX + ", " + centerZ + ")");
        }

        @Override
        public int rows() {
            return ROWS;
        }

        private PlotWorld.Cell cellAt(int slot) {
            int column = slot % 9;
            int row = slot / 9;
            return new PlotWorld.Cell(centerX - WIDTH / 2 + column, centerZ - HEIGHT / 2 + row);
        }

        @Override
        public void build(ServerPlayer player, ChestGui gui) {

            long coins = manager.coins(player);

            for (int slot = 0; slot < WIDTH * HEIGHT; slot++) {
                gui.set(slot, tile(player, cellAt(slot), coins));
            }

            gui.set(SLOT_WEST, arrow("◀ 서쪽"));
            gui.set(SLOT_NORTH, arrow("▲ 북쪽"));
            gui.set(SLOT_SOUTH, arrow("▼ 남쪽"));
            gui.set(SLOT_EAST, arrow("▶ 동쪽"));
            gui.set(SLOT_HOME, GuiItems.of(Items.COMPASS, GuiItems.text("광장으로", ChatFormatting.WHITE),
                    List.of(GuiItems.gray("지도를 가운데로 되돌립니다"))));
            gui.set(SLOT_BACK, GuiItems.of(Items.ARROW, GuiItems.gray("뒤로가기")));
        }

        private ItemStack tile(ServerPlayer player, PlotWorld.Cell cell, long coins) {

            if (!cell.inGrid()) {
                return GuiItems.of(Items.STAINED_GLASS_PANE.pick(DyeColor.BLACK),
                        GuiItems.text(cell.label() + " 바깥", ChatFormatting.DARK_GRAY));
            }

            if (cell.isPlaza()) {
                return GuiItems.of(Items.LODESTONE, GuiItems.text(cell.label() + " 광장", ChatFormatting.WHITE),
                        List.of(GuiItems.gray("가운데 광장 — 부지가 아닙니다")));
            }

            UUID owner = manager.owner(cell);

            if (owner == null) {
                return GuiItems.of(Items.STAINED_GLASS_PANE.pick(DyeColor.LIME),
                        GuiItems.text(cell.label() + " 빈 부지", ChatFormatting.GREEN), List.of(
                                GuiItems.blank(),
                                priceLine(PlotWorldManager.PRICE, coins),
                                GuiItems.text("클릭 ", ChatFormatting.GREEN).copy()
                                        .append(GuiItems.gray("- 구매"))));
            }

            if (owner.equals(player.getUUID())) {
                return GuiItems.of(Items.STAINED_GLASS_PANE.pick(DyeColor.BLUE),
                        GuiItems.text(cell.label() + " 내 부지", ChatFormatting.AQUA), List.of(
                                GuiItems.blank(),
                                GuiItems.text("클릭 ", ChatFormatting.GREEN).copy()
                                        .append(GuiItems.gray("- 이동"))));
            }

            return GuiItems.of(Items.STAINED_GLASS_PANE.pick(DyeColor.RED),
                    GuiItems.text(cell.label() + " " + manager.ownerName(owner) + "님의 부지", ChatFormatting.WHITE),
                    List.of(GuiItems.blank(),
                            GuiItems.text("클릭 ", ChatFormatting.GREEN).copy()
                                    .append(GuiItems.gray("- 구경 가기"))));
        }

        private static ItemStack arrow(String name) {
            return GuiItems.of(Items.SPECTRAL_ARROW, GuiItems.text(name, ChatFormatting.AQUA));
        }

        @Override
        public void onClick(ServerPlayer player, ChestGui gui, int slot, boolean rightClick) {

            switch (slot) {
                case SLOT_WEST -> gui.setPage(new MapPage(manager, centerX - STEP_X, centerZ));
                case SLOT_EAST -> gui.setPage(new MapPage(manager, centerX + STEP_X, centerZ));
                case SLOT_NORTH -> gui.setPage(new MapPage(manager, centerX, centerZ - STEP_Z));
                case SLOT_SOUTH -> gui.setPage(new MapPage(manager, centerX, centerZ + STEP_Z));
                case SLOT_HOME -> gui.setPage(new MapPage(manager, 0, 0));
                case SLOT_BACK -> gui.setPage(new Main(manager));
                default -> {
                    if (slot < WIDTH * HEIGHT) {
                        clickCell(player, gui, cellAt(slot));
                    }
                }
            }
        }

        private void clickCell(ServerPlayer player, ChestGui gui, PlotWorld.Cell cell) {

            if (!cell.isPlot()) {
                return;
            }

            if (manager.owner(cell) == null) {
                gui.setPage(new BuyConfirm(manager, cell, this));
                return;
            }

            visit(player, manager, cell);
        }
    }

    // =========================
    // 내 부지
    // =========================

    /** 가진 칸 목록 — 좌클릭 이동, 우클릭 반납. 광장에서 가까운 순. */
    private static final class MyPlots implements GuiPage {

        private static final int MAX_SHOWN = 45;
        private static final int SLOT_BACK = 49;

        private final PlotWorldManager manager;

        private MyPlots(PlotWorldManager manager) {
            this.manager = manager;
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

            List<PlotWorld.Cell> cells = manager.ownedBy(player.getUUID());

            if (cells.isEmpty()) {
                gui.set(22, GuiItems.of(Items.PAPER, GuiItems.text("아직 부지가 없습니다", ChatFormatting.GRAY),
                        List.of(GuiItems.gray("지도에서 빈 칸(연두)을 누르면 살 수 있습니다"))));
            }

            for (int i = 0; i < Math.min(cells.size(), MAX_SHOWN); i++) {

                PlotWorld.Cell cell = cells.get(i);

                gui.set(i, GuiItems.of(Items.STAINED_GLASS_PANE.pick(DyeColor.BLUE),
                        GuiItems.text(cell.label() + " 내 부지", ChatFormatting.AQUA), List.of(
                        GuiItems.blank(),
                        GuiItems.text("좌클릭 ", ChatFormatting.GREEN).copy().append(GuiItems.gray("- 이동")),
                        GuiItems.text("우클릭 ", ChatFormatting.RED).copy().append(GuiItems.gray("- 반납 ("
                                + PlotWorldManager.REFUND + " 잎 환급, 부지는 처음 상태로)")))));
            }

            gui.set(SLOT_BACK, GuiItems.of(Items.ARROW, GuiItems.gray("뒤로가기")));
        }

        @Override
        public void onClick(ServerPlayer player, ChestGui gui, int slot, boolean rightClick) {

            if (slot == SLOT_BACK) {
                gui.setPage(new Main(manager));
                return;
            }

            List<PlotWorld.Cell> cells = manager.ownedBy(player.getUUID());

            if (slot < 0 || slot >= Math.min(cells.size(), MAX_SHOWN)) {
                return;
            }

            PlotWorld.Cell cell = cells.get(slot);

            if (rightClick) {
                gui.setPage(new SellConfirm(manager, cell, this));
                return;
            }

            visit(player, manager, cell);
        }
    }

    // =========================
    // 확인 — 구매 / 반납. 상점 구매 확인과 같은 배치(확정 11 · 정보 13 · 취소 15)
    // =========================

    private static final class BuyConfirm implements GuiPage {

        private final PlotWorldManager manager;
        private final PlotWorld.Cell cell;
        private final GuiPage back;

        private BuyConfirm(PlotWorldManager manager, PlotWorld.Cell cell, GuiPage back) {
            this.manager = manager;
            this.cell = cell;
            this.back = back;
        }

        @Override
        public Component title() {
            return Component.literal("부지 구매 확인");
        }

        @Override
        public int rows() {
            return ROWS;
        }

        @Override
        public void build(ServerPlayer player, ChestGui gui) {

            long coins = manager.coins(player);
            long price = PlotWorldManager.PRICE;

            List<Component> info = new ArrayList<>();
            info.add(GuiItems.blank());
            info.add(GuiItems.gray("크기: 16 × 16"));
            info.add(priceLine(price, coins));
            info.add(coins >= price
                    ? GuiItems.gray("구매 후: ").copy().append(Component.literal((coins - price) + " 잎")
                            .withStyle(ChatFormatting.WHITE))
                    : GuiItems.text((price - coins) + " 잎이 부족합니다", ChatFormatting.RED));
            info.add(GuiItems.blank());
            info.add(GuiItems.gray("붙은 내 부지와는 사이 도로도 내 땅이 됩니다"));
            info.add(GuiItems.gray("사면 그 부지 앞으로 데려다줍니다"));

            gui.set(22, GuiItems.of(Items.GRASS_BLOCK, GuiItems.text(cell.label() + " 빈 부지", ChatFormatting.GREEN), info));
            gui.set(20, GuiItems.of(Items.WOOL.pick(DyeColor.LIME), GuiItems.text("구매", ChatFormatting.GREEN)));
            gui.set(24, GuiItems.of(Items.WOOL.pick(DyeColor.RED), GuiItems.text("취소", ChatFormatting.RED)));
        }

        @Override
        public void onClick(ServerPlayer player, ChestGui gui, int slot, boolean rightClick) {

            if (slot == 24) {
                gui.setPage(back);
                return;
            }

            if (slot != 20) {
                return;
            }

            PlotWorldManager.BuyResult result = buy(player, manager, cell);

            // 산 경우는 buy 가 창을 닫았다. 잎이 모자라면 그대로, 그 밖엔 지도로
            if (result == PlotWorldManager.BuyResult.TAKEN || result == PlotWorldManager.BuyResult.NOT_PLOT
                    || result == PlotWorldManager.BuyResult.FAILED) {
                gui.setPage(back);
            }
        }
    }

    private static final class SellConfirm implements GuiPage {

        private final PlotWorldManager manager;
        private final PlotWorld.Cell cell;
        private final GuiPage back;

        private SellConfirm(PlotWorldManager manager, PlotWorld.Cell cell, GuiPage back) {
            this.manager = manager;
            this.cell = cell;
            this.back = back;
        }

        @Override
        public Component title() {
            return Component.literal("부지 반납 확인");
        }

        @Override
        public int rows() {
            return ROWS;
        }

        @Override
        public void build(ServerPlayer player, ChestGui gui) {

            List<Component> info = new ArrayList<>(List.of(
                    GuiItems.blank(),
                    GuiItems.gray("환급: ").copy().append(Component.literal(PlotWorldManager.REFUND + " 잎")
                            .withStyle(ChatFormatting.YELLOW)),
                    GuiItems.text("지은 것은 전부 사라지고 처음 풀밭으로 돌아갑니다", ChatFormatting.RED)));

            if (manager.hasMergedRoads(cell, player.getUUID())) {
                info.add(GuiItems.text("붙은 내 부지 사이 도로에 지은 것도 사라집니다", ChatFormatting.RED));
            }

            info.add(GuiItems.text("되돌릴 수 없습니다", ChatFormatting.RED));

            gui.set(22, GuiItems.of(Items.GRASS_BLOCK, GuiItems.text(cell.label() + " 반납", ChatFormatting.RED), info));
            gui.set(20, GuiItems.of(Items.WOOL.pick(DyeColor.RED), GuiItems.text("반납", ChatFormatting.RED)));
            gui.set(24, GuiItems.of(Items.WOOL.pick(DyeColor.LIGHT_GRAY), GuiItems.text("취소", ChatFormatting.GRAY)));
        }

        @Override
        public void onClick(ServerPlayer player, ChestGui gui, int slot, boolean rightClick) {

            if (slot == 24) {
                gui.setPage(back);
                return;
            }

            if (slot != 20) {
                return;
            }

            sell(player, manager, cell);
            gui.setPage(back);
        }
    }

    // =========================
    // 누름 — 직접 그린 새 창(PlotWorldWindow)도 이걸 불러 안내·소리·규칙이 같다
    // =========================

    /** 그 칸 앞으로 — 창을 닫고 데려다준다(지도의 내 칸·남의 칸, 내 부지 목록). */
    static void visit(ServerPlayer player, PlotWorldManager manager, PlotWorld.Cell cell) {
        player.closeContainer();
        manager.goTo(player, cell);
    }

    /** "돌아가기" — 창을 닫고 본 월드의 부지 이동 주민 앞으로. */
    static void leave(ServerPlayer player, PlotWorldManager manager) {
        player.closeContainer();
        manager.leave(player);
    }

    /** 사기 — 소리·안내를 내고, 사면 창을 닫고 그 부지 앞으로 데려다준다. 창을 어디로 돌릴지는 부른 쪽이 결과를 보고 정한다. */
    static PlotWorldManager.BuyResult buy(ServerPlayer player, PlotWorldManager manager, PlotWorld.Cell cell) {

        PlotWorldManager.BuyResult result = manager.buy(player, cell);

        if (result == PlotWorldManager.BuyResult.SUCCESS) {
            Sounds.bigBuy(player);
        } else {
            Sounds.deny(player);
        }

        switch (result) {
            case SUCCESS -> {
                player.closeContainer();
                player.sendSystemMessage(Component.literal(cell.label() + " 부지를 샀습니다. ")
                        .withStyle(ChatFormatting.GREEN)
                        .append(Component.literal("-" + PlotWorldManager.PRICE + " 잎")
                                .withStyle(ChatFormatting.YELLOW)));
                manager.goTo(player, cell);
            }
            case TAKEN -> player.sendSystemMessage(GuiItems.text("방금 다른 사람이 샀습니다.", ChatFormatting.RED));
            case NOT_ENOUGH_COINS -> player.sendSystemMessage(GuiItems.text("잎이 부족합니다.", ChatFormatting.RED));
            case NOT_PLOT, FAILED ->
                    player.sendSystemMessage(GuiItems.text("구매하지 못했습니다. 잎은 빠지지 않았습니다.", ChatFormatting.RED));
        }

        return result;
    }

    /** 반납 — 소리·안내. 반납했으면 true. */
    static boolean sell(ServerPlayer player, PlotWorldManager manager, PlotWorld.Cell cell) {

        if (manager.sell(player, cell)) {
            Sounds.sell(player);
            player.sendSystemMessage(Component.literal(cell.label() + " 부지를 반납했습니다. ")
                    .withStyle(ChatFormatting.YELLOW)
                    .append(Component.literal("+" + PlotWorldManager.REFUND + " 잎")
                            .withStyle(ChatFormatting.GREEN)));
            return true;
        }

        player.sendSystemMessage(GuiItems.text("반납하지 못했습니다.", ChatFormatting.RED));
        Sounds.deny(player);
        return false;
    }

    private static Component priceLine(long price, long coins) {
        return GuiItems.text("가격: ", ChatFormatting.YELLOW).copy()
                .append(Component.literal(price + " 잎")
                        .withStyle(coins >= price ? ChatFormatting.GREEN : ChatFormatting.RED));
    }
}
