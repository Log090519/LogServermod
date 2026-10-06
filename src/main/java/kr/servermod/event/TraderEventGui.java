package kr.servermod.event;

import kr.servermod.gui.ChestGui;
import kr.servermod.gui.GuiItems;
import kr.servermod.gui.GuiPage;
import kr.servermod.gui.Sounds;
import kr.servermod.pass.SeasonPass;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.List;

/**
 * 떠돌이 상인 창 — 부탁 하나와 "납품하기" 단추.
 *
 * <pre>
 * [            상인 · 남은 시간            ]   ← 4번 칸
 * [            부탁하는 물건               ]   ← 13번 칸
 * [            납품하기                    ]   ← 22번 칸
 * </pre>
 */
public final class TraderEventGui implements GuiPage {

    public static final int SLOT_INFO = 4;
    public static final int SLOT_REQUEST = 13;
    public static final int SLOT_DELIVER = 22;

    private final TraderEvent event;

    private TraderEventGui(TraderEvent event) {
        this.event = event;
    }

    public static void open(ServerPlayer player, TraderEvent event) {
        ChestGui.open(player, new TraderEventGui(event));
    }

    @Override
    public Component title() {
        return Component.literal("떠돌이 상인의 부탁");
    }

    @Override
    public void build(ServerPlayer player, ChestGui gui) {

        TraderEvent.Active active = event.active();

        if (active == null) {
            gui.set(SLOT_REQUEST, GuiItems.of(Items.BARRIER, GuiItems.text("상인이 떠났습니다", ChatFormatting.GRAY)));
            return;
        }

        TraderRequest request = active.request();
        long minutes = Math.max(1, (event.msLeft() + 59_999) / 60_000);

        gui.set(SLOT_INFO, GuiItems.of(Items.EMERALD, GuiItems.text("떠돌이 상인", ChatFormatting.GOLD), List.of(
                GuiItems.blank(),
                GuiItems.gray("남은 시간: ").copy().append(GuiItems.text(minutes + "분", ChatFormatting.WHITE)),
                GuiItems.gray("들어준 사람: ").copy().append(GuiItems.text(event.doneCount() + "명", ChatFormatting.WHITE)),
                GuiItems.blank(),
                GuiItems.gray("한 사람이 한 번씩 들어줄 수 있습니다"))));

        int have = TraderEvent.countInBag(player, request);

        ItemStack wanted = GuiItems.of(request.item(), GuiItems.text(request.describe(), ChatFormatting.YELLOW), List.of(
                GuiItems.blank(),
                GuiItems.gray("보상: ").copy().append(GuiItems.text(
                        String.format("%,d", request.reward()) + " 잎", ChatFormatting.YELLOW)),
                GuiItems.gray("        시즌패스 +" + SeasonPass.EVENT_POINTS + "점"),
                GuiItems.blank(),
                GuiItems.gray("가진 것: ").copy().append(GuiItems.text(
                        Math.min(have, request.amount()) + " / " + request.amount(),
                        have >= request.amount() ? ChatFormatting.GREEN : ChatFormatting.RED)),
                GuiItems.gray("한 번에 다 내야 합니다")));
        wanted.setCount(Math.min(wanted.getMaxStackSize(), request.amount()));
        gui.set(SLOT_REQUEST, wanted);

        if (event.hasDone(player)) {
            gui.set(SLOT_DELIVER, GuiItems.of(Items.GOLD_INGOT, GuiItems.text("들어줬습니다!", ChatFormatting.GOLD),
                    List.of(GuiItems.blank(), GuiItems.gray("상인이 고마워합니다"))));
        } else if (have >= request.amount()) {
            gui.set(SLOT_DELIVER, GuiItems.of(Items.WOOL.pick(DyeColor.LIME), GuiItems.text("납품하기", ChatFormatting.GREEN),
                    List.of(GuiItems.blank(), GuiItems.gray("누르면 " + request.describe() + "를 냅니다"))));
        } else {
            gui.set(SLOT_DELIVER, GuiItems.of(Items.WOOL.pick(DyeColor.GRAY), GuiItems.text("아직 모자랍니다", ChatFormatting.GRAY),
                    List.of(GuiItems.blank(), GuiItems.gray((request.amount() - have) + "개 더 필요합니다"))));
        }
    }

    @Override
    public void onClick(ServerPlayer player, ChestGui gui, int slot, boolean rightClick) {

        if (slot != SLOT_DELIVER) {
            return;
        }

        switch (event.deliver(player)) {
            case SUCCESS -> gui.refresh();
            case NOT_ACTIVE -> player.closeContainer();
            case FAILED -> {
                Sounds.deny(player);
                player.sendSystemMessage(Component.literal("납품하지 못했습니다. 물건은 그대로입니다.")
                        .withStyle(ChatFormatting.RED));
            }
            case ALREADY, NOT_ENOUGH -> Sounds.deny(player);
        }
    }
}
