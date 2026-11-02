package kr.servermod.gui;

import kr.servermod.ServerMod;
import net.minecraft.network.protocol.game.ClientboundOpenScreenPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;

/**
 * 서버 측에서만 도는 상자 모양 창. Bukkit 의 {@code createInventory} +
 * {@code InventoryClickEvent} 조합을 Fabric 에서 대체하는 최소 구현이다.
 * 클라이언트는 평범한 상자 화면을 그리므로 클라이언트 측 코드가 필요 없다.
 *
 * <p>설계에서 두 가지가 중요하다.
 *
 * <p>1. {@link Menu#clicked}에서 바닐라 동작을 아예 실행하지 않는다 —
 * 그래서 진열된 아이템을 꺼내갈 수 없다. Bukkit 의 {@code setCancelled(true)} 에 해당한다.
 *
 * <p>2. 화면을 옮길 때 창을 다시 열지 않는다. {@code openMenu} 는 기존 창을 닫고 새로 여는데,
 * 그 과정에서 클라이언트가 마우스를 붙잡았다 놓으면서 커서가 화면 중앙으로 튄다.
 * 대신 창 하나를 유지한 채 {@link #setPage}로 내용과 제목만 바꾼다.
 */
public final class ChestGui {

    private final SimpleContainer container;
    private final ServerPlayer player;
    private final int rows;

    private GuiPage page;
    private Menu menu;

    private ChestGui(ServerPlayer player, int rows) {
        this.player = player;
        this.rows = rows;
        this.container = new SimpleContainer(rows * 9);
    }

    /** 새 창을 연다. 이 시점엔 커서가 중앙으로 가는데, 상자를 여는 동작이라 자연스럽다. */
    public static ChestGui open(ServerPlayer player, GuiPage page) {

        ChestGui gui = new ChestGui(player, clampRows(page.rows()));
        gui.page = page;
        gui.rebuild();

        player.openMenu(new SimpleMenuProvider(
                (syncId, inventory, p) -> {
                    gui.menu = new Menu(syncId, inventory, gui);
                    return gui.menu;
                },
                page.title()
        ));

        return gui;
    }

    /**
     * 창을 닫지 않고 페이지만 갈아끼운다 — 마우스 커서가 그대로 유지된다.
     *
     * 제목은 이미 열려 있는 창에 open-screen 패킷을 다시 보내 바꾼다. 닫기 패킷이 가지 않으므로
     * 클라이언트는 화면만 다시 그리고 마우스는 건드리지 않는다.
     *
     * 줄 수가 다르면 상자 크기 자체가 달라서 새로 열 수밖에 없다(이때만 커서가 튄다).
     */
    public void setPage(GuiPage next) {

        Sounds.click(player);

        boolean sameSize = clampRows(next.rows()) == rows;
        boolean stillOpen = menu != null && player.containerMenu == menu;

        if (!sameSize || !stillOpen) {
            open(player, next);
            return;
        }

        this.page = next;
        rebuild();

        player.connection.send(new ClientboundOpenScreenPacket(
                menu.containerId, menu.getType(), next.title()
        ));

        menu.sendAllDataToRemote();
    }

    /** 페이지는 그대로 두고 내용만 다시 그린다 (보유량 갱신 등). */
    public void refresh() {
        rebuild();
    }

    public int size() {
        return rows * 9;
    }

    /** 이 창이 아직 열려 있는지 — 계속 고쳐 그리는 창(관리자 인벤토리 보기)이 닫혔는지 본다. */
    public boolean isOpen() {
        return menu != null && player.containerMenu == menu;
    }

    public void set(int slot, ItemStack stack) {
        if (slot >= 0 && slot < size()) {
            container.setItem(slot, stack);
        }
    }

    private void rebuild() {
        container.clearContent();
        page.build(player, this);
    }

    private static int clampRows(int rows) {
        return Math.max(1, Math.min(6, rows));
    }

    private static MenuType<ChestMenu> menuType(int rows) {
        return switch (rows) {
            case 1 -> MenuType.GENERIC_9x1;
            case 2 -> MenuType.GENERIC_9x2;
            case 4 -> MenuType.GENERIC_9x4;
            case 5 -> MenuType.GENERIC_9x5;
            case 6 -> MenuType.GENERIC_9x6;
            default -> MenuType.GENERIC_9x3;
        };
    }

    /**
     * 품목을 한 줄에 가운데 정렬한 진열 칸을 만든다.
     *
     * 레거시는 칸 번호를 {9,11,13,15,17} 로 박아놔서 품목이 4종이면 마지막 칸이 비어
     * 왼쪽으로 쏠려 보였다. 개수에 맞춰 계산하면 몇 종이든 가운데 정렬된다.
     *
     * 다섯 종까지는 한 칸씩 띄워 놓고, 그보다 많으면 붙여 놓는다. 한 줄은 아홉 칸이라
     * 아홉 종이 한계다 — 예전에는 다섯 종에서 말없이 잘라내서, 품목을 늘렸을 때
     * 뒤쪽이 화면에서 사라지는 것을 아무도 몰랐다.
     *
     * @param count 품목 수 (한 줄에 최대 9종)
     * @param row   0부터 세는 줄 번호
     */
    public static int[] centeredSlots(int count, int row) {

        int items = Math.min(count, 9);

        if (items < count) {
            ServerMod.LOGGER.warn("한 줄에는 {}종까지만 놓을 수 있어 {}종이 빠집니다.",
                    items, count - items);
        }

        int step = items * 2 - 1 <= 9 ? 2 : 1;
        int span = (items - 1) * step + 1;
        int start = row * 9 + (9 - span) / 2;

        int[] slots = new int[items];

        for (int i = 0; i < items; i++) {
            slots[i] = start + i * step;
        }

        return slots;
    }

    // =========================
    // 내부 메뉴
    // =========================

    private static final class Menu extends ChestMenu {

        private final ChestGui gui;

        private Menu(int syncId, Inventory playerInventory, ChestGui gui) {
            super(menuType(gui.rows), syncId, playerInventory, gui.container, gui.rows);
            this.gui = gui;
        }

        @Override
        public void clicked(int slotId, int button, ContainerInput input, Player player) {

            if (!(player instanceof ServerPlayer serverPlayer)) {
                return;
            }

            // 평범한 좌/우클릭만 받는다.
            // Q(THROW), 쉬프트클릭(QUICK_MOVE), 숫자키(SWAP), 더블클릭(PICKUP_ALL) 등도
            // 전부 이 메서드로 들어오는데, 걸러내지 않으면 Q 한 번에 구매/판매가 실행된다.
            if (input != ContainerInput.PICKUP) {
                sendAllDataToRemote();
                return;
            }

            // 진열칸을 눌렀을 때만 반응. 나머지(플레이어 인벤토리, 화면 밖)는 그냥 무시한다.
            if (slotId >= 0 && slotId < gui.size()) {
                // button 0 = 좌클릭, 1 = 우클릭
                gui.page.onClick(serverPlayer, gui, slotId, button == 1);
            }

            // 바닐라 클릭 처리를 호출하지 않으므로 아이템은 움직이지 않는다.
            // 클라이언트가 임의로 예측한 상태를 되돌리기 위해 전체 재동기화.
            sendAllDataToRemote();
        }

        /** 쉬프트 클릭으로 아이템이 오가는 것을 막는다. */
        @Override
        public ItemStack quickMoveStack(Player player, int index) {
            return ItemStack.EMPTY;
        }

        @Override
        public boolean stillValid(Player player) {
            return true;
        }
    }
}
