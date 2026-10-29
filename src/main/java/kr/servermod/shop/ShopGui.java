package kr.servermod.shop;

import kr.servermod.enchant.ModItems;
import kr.servermod.gui.ChestGui;
import kr.servermod.gui.GuiItems;
import kr.servermod.gui.GuiPage;
import kr.servermod.gui.Sounds;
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
        if (kr.servermod.story.StoryMode.active(player)) {
            kr.servermod.story.StoryMode.deny(player);
            return;
        }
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

        // 다른 단추처럼 이름만(10-07 사용자: 가공 설명 지우기)
        gui.set(SLOT_PROCESS, GuiItems.of(ModItems.ENCHANT_STONE,
                GuiItems.text("가공", ChatFormatting.LIGHT_PURPLE)));

        gui.set(SLOT_CLOSE, GuiItems.of(Items.BARRIER,
                GuiItems.text("닫기", ChatFormatting.RED)));
    }

    @Override
    public void onClick(ServerPlayer player, ChestGui gui, int slot, boolean rightClick) {

        switch (slot) {
            case SLOT_BUY -> gui.setPage(new BuyGui.Categories(shop));
            case SLOT_SELL -> gui.setPage(new SellGui.Categories(shop));
            case SLOT_PROCESS -> gui.setPage(new Process(shop));
            case SLOT_CLOSE -> player.closeContainer();
            default -> {
            }
        }
    }

    // =========================
    // 강화석 가공 확인
    // =========================

    /** 레거시 배치 그대로 — 확정 11 / 안내 13 / 뒤로 15. */
    private static final class Process implements GuiPage {

        private static final int SLOT_CONFIRM = 11;
        private static final int SLOT_INFO = 13;
        private static final int SLOT_BACK = 15;

        private final ShopManager shop;

        private Process(ShopManager shop) {
            this.shop = shop;
        }

        @Override
        public Component title() {
            return Component.literal("강화석 가공");
        }

        @Override
        public void build(ServerPlayer player, ChestGui gui) {

            int owned = shop.countItems(player, ModItems.ENCHANT_STONE);
            long coins = shop.coins(player);

            boolean hasStone = owned > 0;
            boolean hasCoins = coins >= ShopManager.PROCESS_COST;

            gui.set(SLOT_INFO, GuiItems.of(ModItems.PROCESSED_ENCHANT_STONE,
                    GuiItems.text("강화석 가공", ChatFormatting.LIGHT_PURPLE),
                    List.of(
                            GuiItems.blank(),
                            GuiItems.gray("보유 강화석: ").copy().append(Component
                                    .literal(owned + "개").withStyle(hasStone
                                            ? ChatFormatting.GREEN : ChatFormatting.RED)),
                            GuiItems.gray("보유 잎: ").copy().append(Component
                                    .literal(String.valueOf(coins)).withStyle(hasCoins
                                            ? ChatFormatting.GREEN : ChatFormatting.RED)),
                            GuiItems.blank(),
                            GuiItems.gray("필요: 강화석 1개 + "
                                    + ShopManager.PROCESS_COST + " 잎"))));

            // 모루(10-07 사용자) — 할 수 있는지는 글자 색(초록/회색)으로
            gui.set(SLOT_CONFIRM, GuiItems.of(Items.ANVIL,
                    GuiItems.text("가공하기", hasStone && hasCoins
                            ? ChatFormatting.GREEN : ChatFormatting.GRAY)));

            gui.set(SLOT_BACK, GuiItems.of(Items.ARROW, GuiItems.gray("뒤로가기")));
        }

        @Override
        public void onClick(ServerPlayer player, ChestGui gui, int slot, boolean rightClick) {

            if (slot == SLOT_BACK) {
                gui.setPage(new ShopGui(shop));
                return;
            }

            if (slot != SLOT_CONFIRM) {
                return;
            }

            process(player, shop);
            gui.refresh();
        }
    }

    /** 강화석 하나를 가공하고 소리·안내를 낸다. 전용 상점 창({@link ShopWindow})도 같은 것을 쓴다. */
    static void process(ServerPlayer player, ShopManager shop) {

            ShopManager.ProcessResult result = shop.processEnchantStone(player);

            if (result == ShopManager.ProcessResult.SUCCESS) {
                Sounds.craft(player);
            } else {
                Sounds.deny(player);
            }

            switch (result) {

                case SUCCESS -> player.sendSystemMessage(Component
                        .literal("강화석을 가공했습니다. ").withStyle(ChatFormatting.LIGHT_PURPLE)
                        .append(Component.literal("-" + ShopManager.PROCESS_COST + " 잎")
                                .withStyle(ChatFormatting.YELLOW)));

                case NO_STONE -> player.sendSystemMessage(
                        GuiItems.text("강화석이 없습니다.", ChatFormatting.RED));

                case NOT_ENOUGH_COINS -> player.sendSystemMessage(GuiItems.text(
                        "잎이 부족합니다. (필요: " + ShopManager.PROCESS_COST + ")",
                        ChatFormatting.RED));

                case FAILED -> player.sendSystemMessage(
                        GuiItems.text("가공에 실패했습니다. 잎은 돌려드렸습니다.",
                                ChatFormatting.RED));
            }
    }
}
