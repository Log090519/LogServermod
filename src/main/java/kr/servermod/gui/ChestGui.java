package kr.servermod.gui;

import net.minecraft.network.chat.Component;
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
 * 서버 측에서만 도는 상자 모양 GUI.
 *
 * Bukkit 의 {@code Bukkit.createInventory} + {@code InventoryClickEvent} 조합을
 * Fabric 에서 대체하는 최소 구현. 클라이언트는 평범한 상자 화면을 그리므로
 * 클라이언트 측 코드가 전혀 필요 없다 (모드를 안 깐 사람도 보임).
 *
 * 핵심은 {@link Menu#clicked}에서 바닐라 동작을 아예 실행하지 않는 것 —
 * 그래서 진열된 아이템을 꺼내갈 수 없다. Bukkit 의 event.setCancelled(true) 에 해당한다.
 */
public abstract class ChestGui {

    /** 세 줄짜리 상자 = 27칸. 레거시가 전부 27칸을 썼다. */
    public static final int ROWS = 3;
    public static final int SIZE = ROWS * 9;

    protected final SimpleContainer container = new SimpleContainer(SIZE);

    /** 화면 제목 */
    protected abstract Component title();

    /** 열릴 때마다 호출 — 이 안에서 {@link #set}으로 칸을 채운다. */
    protected abstract void build(ServerPlayer player);

    /**
     * 진열칸을 눌렀을 때.
     *
     * @param slot       0 ~ 26 (플레이어 인벤토리 클릭은 여기까지 오지 않는다)
     * @param rightClick 우클릭이면 true (레거시의 isRightClick 대응)
     */
    protected abstract void onClick(ServerPlayer player, int slot, boolean rightClick);

    public void open(ServerPlayer player) {
        container.clearContent();
        build(player);

        player.openMenu(new SimpleMenuProvider(
                (syncId, inventory, p) -> new Menu(syncId, inventory, this),
                title()
        ));
    }

    /**
     * 화면을 다시 열지 않고 내용만 새로 그린다.
     *
     * 같은 화면을 {@link #open}으로 다시 열면 클라이언트가 화면을 새로 만들면서
     * 마우스 커서가 화면 중앙으로 튄다. 1개 판매 후 보유량만 갱신하는 것처럼
     * 화면이 바뀌지 않는 경우에는 이 쪽을 쓴다.
     */
    public void refresh(ServerPlayer player) {
        container.clearContent();
        build(player);
    }

    protected void set(int slot, ItemStack stack) {
        if (slot >= 0 && slot < SIZE) {
            container.setItem(slot, stack);
        }
    }

    /**
     * 품목을 한 칸씩 띄워 가운데 정렬한 진열 칸을 만든다.
     *
     * 레거시는 칸 번호를 {9,11,13,15,17} 로 박아놔서 품목이 4종이면 마지막 칸이 비어
     * 왼쪽으로 쏠려 보였다. 개수에 맞춰 계산하면 몇 종이든 가운데 정렬된다.
     *
     * @param count 품목 수 (한 줄에 최대 5종)
     * @param row   0부터 세는 줄 번호
     */
    public static int[] centeredSlots(int count, int row) {

        int items = Math.min(count, 5);
        int span = items * 2 - 1;
        int start = row * 9 + (9 - span) / 2;

        int[] slots = new int[items];

        for (int i = 0; i < items; i++) {
            slots[i] = start + i * 2;
        }

        return slots;
    }

    // =========================
    // 내부 메뉴
    // =========================

    private static final class Menu extends ChestMenu {

        private final ChestGui gui;

        private Menu(int syncId, Inventory playerInventory, ChestGui gui) {
            super(MenuType.GENERIC_9x3, syncId, playerInventory, gui.container, ROWS);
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
            if (slotId >= 0 && slotId < SIZE) {
                // button 0 = 좌클릭, 1 = 우클릭
                gui.onClick(serverPlayer, slotId, button == 1);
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
