package kr.servermod.shop;

import kr.servermod.gui.ChestGui;
import kr.servermod.gui.GuiItems;
import kr.servermod.gui.GuiPage;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;

import java.util.List;

/** 상점 메인 화면. 레거시 ShopGUI 의 27칸 배치를 그대로 옮겼다. */
public final class ShopGui implements GuiPage {

    private static final int SLOT_BUY = 11;
    private static final int SLOT_SELL = 13;
    private static final int SLOT_PROCESS = 15;
    private static final int SLOT_CLOSE = 22;

    private final ShopManager shop;

    ShopGui(ShopManager shop) {
        this.shop = shop;
    }

    /** 상점을 처음 열 때 (명령어나 NPC에서 호출) */
    public static void open(ServerPlayer player, ShopManager shop) {
        ChestGui.open(player, new ShopGui(shop));
    }

    @Override
    public Component title() {
        return Component.literal("상점");
    }

    @Override
    public void build(ServerPlayer player, ChestGui gui) {

        gui.set(SLOT_BUY, GuiItems.of(Items.EMERALD,
                GuiItems.text("구매", ChatFormatting.GREEN)));

        gui.set(SLOT_SELL, GuiItems.of(Items.GOLD_INGOT,
                GuiItems.text("판매", ChatFormatting.YELLOW)));

        // 강화석 가공은 강화석 시스템이 아직 이식 전이라 안내만 한다
        gui.set(SLOT_PROCESS, GuiItems.of(Items.AMETHYST_SHARD,
                GuiItems.text("가공", ChatFormatting.LIGHT_PURPLE),
                List.of(GuiItems.blank(), GuiItems.gray("준비 중"))));

        gui.set(SLOT_CLOSE, GuiItems.of(Items.BARRIER,
                GuiItems.text("닫기", ChatFormatting.RED)));
    }

    @Override
    public void onClick(ServerPlayer player, ChestGui gui, int slot, boolean rightClick) {

        switch (slot) {
            case SLOT_BUY -> gui.setPage(new BuyGui.Categories(shop));
            case SLOT_SELL -> gui.setPage(new SellGui.Categories(shop));
            case SLOT_PROCESS -> player.sendSystemMessage(
                    GuiItems.text("강화석 가공은 아직 준비 중입니다.", ChatFormatting.RED));
            case SLOT_CLOSE -> player.closeContainer();
            default -> {
            }
        }
    }
}
