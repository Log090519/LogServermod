package kr.servermod.event;

import kr.servermod.gui.ChestGui;
import kr.servermod.gui.GuiItems;
import kr.servermod.gui.GuiPage;
import kr.servermod.pass.SeasonPass;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;

/**
 * 떠돌이 상인 창 — 오늘의 도전을 보여 준다. 해내는 순간 보상이 들어오니 누를 단추는 없다.
 *
 * <pre>
 * [            상인 · 자정까지 남은 시간     ]   ← 4번 칸
 * [            오늘의 도전(보라색)           ]   ← 13번 칸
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

        TraderEvent.Active active = event.active();

        if (active == null) {
            gui.set(SLOT_CHALLENGE, GuiItems.of(Items.BARRIER, GuiItems.text("상인이 떠났습니다", ChatFormatting.GRAY)));
            return;
        }

        long minutes = Math.max(1, (event.msLeft() + 59_999) / 60_000);
        String left = minutes >= 60 ? minutes / 60 + "시간 " + minutes % 60 + "분" : minutes + "분";

        gui.set(SLOT_INFO, GuiItems.of(Items.EMERALD, GuiItems.text("떠돌이 상인", ChatFormatting.GOLD), List.of(
                GuiItems.blank(),
                GuiItems.gray("\"자네, 이걸 해낼 수 있겠나?\""),
                GuiItems.blank(),
                GuiItems.gray("마감: ").copy().append(GuiItems.text("오늘 자정 (" + left + " 남음)", ChatFormatting.WHITE)),
                GuiItems.gray("해낸 사람: ").copy().append(GuiItems.text(event.doneCount() + "명", ChatFormatting.WHITE)),
                GuiItems.gray("한 사람이 한 번씩 해낼 수 있습니다"))));

        TraderChallenge challenge = active.challenge();

        List<Component> lore = new ArrayList<>();
        lore.add(GuiItems.text(challenge.description(), ChatFormatting.DARK_PURPLE));
        lore.add(GuiItems.blank());
        lore.add(GuiItems.gray("보상: ").copy().append(GuiItems.text(
                String.format("%,d", challenge.reward()) + " 잎", ChatFormatting.YELLOW)));
        lore.add(GuiItems.gray("        시즌패스 +" + SeasonPass.EVENT_POINTS + "점"));

        if (challenge.shareRadius() > 0) {
            lore.add(GuiItems.gray(challenge.shareRadius() + "칸 안에서 함께 싸운 사람도 인정"));
        }

        lore.add(GuiItems.blank());
        lore.add(event.hasDone(player)
                ? GuiItems.text("해냈습니다! 보상을 받았습니다", ChatFormatting.GREEN)
                : GuiItems.gray("해내는 순간 보상이 들어옵니다"));

        gui.set(SLOT_CHALLENGE, GuiItems.of(challenge.icon(), TraderEvent.tag(challenge), lore));
    }

    @Override
    public void onClick(ServerPlayer player, ChestGui gui, int slot, boolean rightClick) {
    }
}
