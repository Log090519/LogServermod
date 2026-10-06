package kr.servermod.event;

import kr.servermod.gui.ChestGui;
import kr.servermod.gui.GuiItems;
import kr.servermod.gui.GuiPage;
import kr.servermod.pass.SeasonPass;
import net.minecraft.ChatFormatting;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.advancements.DisplayInfo;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;

import java.util.List;

/**
 * 떠돌이 상인 창 — 오늘의 부탁(바닐라 도전 과제 하나)을 이름·설명·아이콘 그대로 보여 준다.
 * 깨는 순간 보상이 들어오니 누를 단추는 없다.
 *
 * <pre>
 * [            상인 · 자정까지 남은 시간     ]   ← 4번 칸
 * [            오늘의 도전 과제(보라색)      ]   ← 13번 칸
 * </pre>
 */
public final class TraderEventGui implements GuiPage {

    public static final int SLOT_INFO = 4;
    public static final int SLOT_CHALLENGE = 13;

    private final TraderEvent event;

    private TraderEventGui(TraderEvent event) {
        this.event = event;
    }

    public static void open(ServerPlayer player, TraderEvent event) {
        ChestGui.open(player, new TraderEventGui(event));
    }

    @Override
    public Component title() {
        return Component.literal("떠돌이 상인");
    }

    @Override
    public void build(ServerPlayer player, ChestGui gui) {

        AdvancementHolder holder = event.challenge();

        if (holder == null) {
            gui.set(SLOT_CHALLENGE, GuiItems.of(Items.BARRIER, GuiItems.text("상인이 떠났습니다", ChatFormatting.GRAY)));
            return;
        }

        long minutes = Math.max(1, (event.msLeft() + 59_999) / 60_000);
        String left = minutes >= 60 ? minutes / 60 + "시간 " + minutes % 60 + "분" : minutes + "분";

        gui.set(SLOT_INFO, GuiItems.of(Items.EMERALD, GuiItems.text("떠돌이 상인", ChatFormatting.GOLD), List.of(
                GuiItems.blank(),
                GuiItems.gray("\"오늘 이 도전 과제를 깨 오면 후하게 쳐주지.\""),
                GuiItems.blank(),
                GuiItems.gray("마감: ").copy().append(GuiItems.text("오늘 자정 (" + left + " 남음)", ChatFormatting.WHITE)),
                GuiItems.gray("해낸 사람: ").copy().append(GuiItems.text(event.doneCount() + "명", ChatFormatting.WHITE)))));

        DisplayInfo display = TraderEvent.display(holder);

        Component status;
        if (event.hasDone(player)) {
            status = GuiItems.text("해냈습니다! 보상을 받았습니다", ChatFormatting.GREEN);
        } else if (TraderEvent.doneBefore(player, holder)) {
            status = GuiItems.text("예전에 이미 깬 도전 과제라 오늘은 할 수 없습니다", ChatFormatting.RED);
        } else {
            status = GuiItems.gray("오늘 자정 전에 깨면 바로 보상이 들어옵니다");
        }

        gui.set(SLOT_CHALLENGE, GuiItems.of(display.getIcon().create().getItem(), TraderEvent.tag(holder), List.of(
                display.getDescription().copy().withStyle(ChatFormatting.DARK_PURPLE),
                GuiItems.blank(),
                GuiItems.gray("보상: ").copy().append(GuiItems.text(
                        String.format("%,d", TraderEvent.REWARD) + " 잎", ChatFormatting.YELLOW)),
                GuiItems.gray("        시즌패스 +" + SeasonPass.EVENT_POINTS + "점"),
                GuiItems.blank(),
                status)));
    }

    @Override
    public void onClick(ServerPlayer player, ChestGui gui, int slot, boolean rightClick) {
    }
}
