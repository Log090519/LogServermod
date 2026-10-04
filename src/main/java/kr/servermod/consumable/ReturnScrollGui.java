package kr.servermod.consumable;

import kr.servermod.gui.ChestGui;
import kr.servermod.gui.GuiItems;
import kr.servermod.gui.GuiPage;
import kr.servermod.gui.Sounds;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Items;

import java.util.List;

/**
 * 귀환 주문서를 우클릭하면 뜨는 창 — 스폰 11 / 침대 15 / 닫기 22.
 *
 * <p>침대를 저장한 적이 없으면 침대 칸이 회색이고 눌러도 안내만 한다.
 */
final class ReturnScrollGui implements GuiPage {

    private static final int SLOT_SPAWN = 11;
    private static final int SLOT_BED = 15;
    private static final int SLOT_CLOSE = 22;

    private final ReturnScrollManager manager;

    ReturnScrollGui(ReturnScrollManager manager) {
        this.manager = manager;
    }

    @Override
    public Component title() {
        return Component.literal("귀환 주문서");
    }

    @Override
    public void build(ServerPlayer player, ChestGui gui) {

        List<Component> howTo = List.of(
                GuiItems.blank(),
                GuiItems.gray("3초 뒤 이동 · 움직이거나 맞으면 취소"),
                GuiItems.gray("도착하면 주문서 한 장을 씁니다"));

        gui.set(SLOT_SPAWN, GuiItems.of(Items.COMPASS, GuiItems.text("스폰으로", ChatFormatting.GREEN), howTo));

        gui.set(SLOT_BED, manager.hasBed(player)
                ? GuiItems.of(Items.BED.pick(DyeColor.RED), GuiItems.text("내 침대로", ChatFormatting.GREEN), howTo)
                : GuiItems.of(Items.BED.pick(DyeColor.GRAY), GuiItems.text("저장된 침대 없음", ChatFormatting.GRAY),
                        List.of(GuiItems.blank(), GuiItems.gray("침대에서 한 번 자면 저장됩니다"))));

        gui.set(SLOT_CLOSE, GuiItems.of(Items.BARRIER, GuiItems.text("닫기", ChatFormatting.RED)));
    }

    @Override
    public void onClick(ServerPlayer player, ChestGui gui, int slot, boolean rightClick) {

        ReturnScrollManager.Destination destination = switch (slot) {
            case SLOT_SPAWN -> ReturnScrollManager.Destination.SPAWN;
            case SLOT_BED -> ReturnScrollManager.Destination.BED;
            case SLOT_CLOSE -> {
                player.closeContainer();
                yield null;
            }
            default -> null;
        };

        if (destination == null) {
            return;
        }

        if (destination == ReturnScrollManager.Destination.BED && !manager.hasBed(player)) {
            player.sendSystemMessage(GuiItems.text("저장된 침대가 없습니다. 침대에서 한 번 자면 저장됩니다.",
                    ChatFormatting.RED));
            Sounds.deny(player);
            return;
        }

        player.closeContainer();
        manager.start(player, destination);
    }
}
