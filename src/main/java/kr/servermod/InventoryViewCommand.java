package kr.servermod;

import com.mojang.brigadier.CommandDispatcher;
import kr.servermod.backpack.Backpack;
import kr.servermod.enchant.ModItems;
import kr.servermod.gui.ChestGui;
import kr.servermod.gui.GuiItems;
import kr.servermod.gui.GuiPage;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * {@code /인벤 <플레이어>}(= {@code /invsee}) — 관리자가 남의 인벤토리 · 배낭 · 엔더 상자를 본다(11-03 테스터 "유저 인벤토리를
 * 관전 모드에서 볼 수 있는 기능, 개발자 전용"). 관전 모드에서도 열린다.
 *
 * <p><b>보기만 한다</b> — 상자 창({@link ChestGui})이라 칸을 눌러도 꺼내지지 않는다(보이는 건 복사본). 꺼낼 수 있게 하면 실수로
 * 남의 물건을 지우거나 복사할 수 있다. 열어 둔 동안 반 초마다 다시 그려서 상대가 움직이는 대로 바뀐다.
 */
public final class InventoryViewCommand {

    /** 다시 그리는 간격(틱). */
    private static final int REFRESH_TICKS = 10;

    /** 열어 둔 보기 창 — 닫히면 다음 다시 그리기 때 뺀다. */
    private static final Map<ChestGui, Boolean> OPEN = new WeakHashMap<>();

    private InventoryViewCommand() {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        for (String name : List.of("인벤", "invsee")) {
            dispatcher.register(Commands.literal(name)
                    .requires(source -> source.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER))
                    .then(Commands.argument("플레이어", EntityArgument.player())
                            .executes(ctx -> {
                                open(ctx.getSource().getPlayerOrException(), EntityArgument.getPlayer(ctx, "플레이어"));
                                return 1;
                            })));
        }
    }

    /** 보기 창을 연다(인벤토리 갈래부터). 시험도 이걸 부른다. */
    public static ChestGui open(ServerPlayer viewer, ServerPlayer target) {
        ChestGui gui = ChestGui.open(viewer, new View(target, Kind.INVENTORY));
        OPEN.put(gui, true);
        return gui;
    }

    /** 서버가 켜질 때 한 번 — 열린 보기 창을 반 초마다 다시 그린다. */
    public static void registerTicks() {
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (OPEN.isEmpty() || server.getTickCount() % REFRESH_TICKS != 0) {
                return;
            }
            for (ChestGui gui : new ArrayList<>(OPEN.keySet())) {
                if (gui.isOpen()) {
                    gui.refresh();
                } else {
                    OPEN.remove(gui);
                }
            }
        });
    }

    private enum Kind {
        INVENTORY("인벤토리"), BACKPACK("배낭"), ENDER("엔더 상자");

        final String label;

        Kind(String label) {
            this.label = label;
        }
    }

    /** 다섯 줄 — 위 네 줄에 내용, 맨 아래 줄에 갑옷 · 왼손과 갈래 단추. 갈래를 바꿔도 줄 수가 같아 창이 다시 안 열린다. */
    private record View(ServerPlayer target, Kind kind) implements GuiPage {

        private static final int NAV = 36;
        private static final int SLOT_INVENTORY = 42;
        private static final int SLOT_BACKPACK = 43;
        private static final int SLOT_ENDER = 44;

        @Override
        public Component title() {
            return Component.literal(target.getName().getString() + "의 " + kind.label);
        }

        @Override
        public int rows() {
            return 5;
        }

        @Override
        public void build(ServerPlayer player, ChestGui gui) {

            Inventory inventory = target.getInventory();

            switch (kind) {
                case INVENTORY -> {
                    // 윗줄 셋 = 가방(9~35), 넷째 줄 = 핫바(0~8) — 게임 인벤토리 화면과 같은 차례
                    for (int i = 9; i < 36; i++) {
                        gui.set(i - 9, inventory.getItem(i).copy());
                    }
                    for (int i = 0; i < 9; i++) {
                        gui.set(27 + i, inventory.getItem(i).copy());
                    }
                    List<EquipmentSlot> worn = List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
                            EquipmentSlot.FEET, EquipmentSlot.OFFHAND);
                    for (int i = 0; i < worn.size(); i++) {
                        gui.set(NAV + i, target.getItemBySlot(worn.get(i)).copy());
                    }
                }
                case BACKPACK -> {
                    if (Backpack.owns(target)) {
                        List<ItemStack> items = Backpack.items(target);
                        for (int i = 0; i < items.size(); i++) {
                            gui.set(i, items.get(i).copy());
                        }
                    } else {
                        gui.set(13, GuiItems.of(Items.BARRIER, GuiItems.text("배낭을 사지 않았습니다", ChatFormatting.RED)));
                    }
                }
                case ENDER -> {
                    var ender = target.getEnderChestInventory();
                    for (int i = 0; i < ender.getContainerSize(); i++) {
                        gui.set(i, ender.getItem(i).copy());
                    }
                }
            }

            gui.set(SLOT_INVENTORY, tab(Items.CHEST, Kind.INVENTORY));
            gui.set(SLOT_BACKPACK, tab(ModItems.BACKPACK, Kind.BACKPACK));
            gui.set(SLOT_ENDER, tab(Items.ENDER_CHEST, Kind.ENDER));
        }

        private ItemStack tab(net.minecraft.world.item.Item look, Kind each) {
            boolean here = each == kind;
            return GuiItems.icon(look, GuiItems.text(each.label + (here ? " (보는 중)" : " 보기"),
                    here ? ChatFormatting.GREEN : ChatFormatting.YELLOW));
        }

        @Override
        public void onClick(ServerPlayer player, ChestGui gui, int slot, boolean rightClick) {
            Kind next = switch (slot) {
                case SLOT_INVENTORY -> Kind.INVENTORY;
                case SLOT_BACKPACK -> Kind.BACKPACK;
                case SLOT_ENDER -> Kind.ENDER;
                default -> null;
            };
            if (next != null && next != kind) {
                gui.setPage(new View(target, next));
            }
        }
    }
}
