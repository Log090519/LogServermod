package kr.servermod.cosmetic;

import kr.servermod.gui.ChestGui;
import kr.servermod.gui.GuiItems;
import kr.servermod.gui.GuiPage;
import kr.servermod.gui.Sounds;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.List;

/**
 * 발자국 부적 설정 창. 부적을 들고 우클릭하면 열린다.
 *
 * <pre>
 *   [        켜짐/꺼짐        ]      ← 4번 칸
 *   [하트 음표 벚꽃 … 반딧불]      ← 가운데 줄, 9종
 *   [          닫기           ]      ← 22번 칸
 * </pre>
 *
 * <p>창을 연 손을 기억해뒀다가 그 손의 부적을 고친다. 창이 열린 사이에 다른 걸 들었으면
 * 고치지 않고 창을 닫는다 — 엉뚱한 부적을 바꾸면 안 된다.
 */
final class FootstepGui implements GuiPage {

    private static final int SLOT_TOGGLE = 4;
    private static final int EFFECT_ROW = 1;
    private static final int SLOT_CLOSE = 22;

    private final InteractionHand hand;

    FootstepGui(InteractionHand hand) {
        this.hand = hand;
    }

    @Override
    public Component title() {
        return Component.literal("발자국 부적");
    }

    /** 창을 연 손에 아직 부적이 있는지. 없으면 null. */
    private ItemStack charm(ServerPlayer player) {

        ItemStack stack = player.getItemInHand(hand);

        return FootstepCharm.is(stack) ? stack : null;
    }

    @Override
    public void build(ServerPlayer player, ChestGui gui) {

        ItemStack charm = charm(player);

        if (charm == null) {
            return;
        }

        boolean on = FootstepCharm.enabled(charm);
        FootstepEffect current = FootstepCharm.effect(charm);

        gui.set(SLOT_TOGGLE, GuiItems.of(Items.DYE.pick(on ? DyeColor.LIME : DyeColor.GRAY),
                on ? GuiItems.text("켜짐", ChatFormatting.GREEN) : GuiItems.text("꺼짐", ChatFormatting.GRAY),
                List.of(GuiItems.blank(), GuiItems.gray(on ? "클릭 - 끄기" : "클릭 - 켜기"))));

        FootstepEffect[] effects = FootstepEffect.values();
        int[] slots = ChestGui.centeredSlots(effects.length, EFFECT_ROW);

        for (int i = 0; i < slots.length; i++) {

            FootstepEffect effect = effects[i];
            boolean selected = effect == current;

            ItemStack icon = GuiItems.of(effect.icon(),
                    GuiItems.text(effect.displayName(), selected ? ChatFormatting.GOLD : ChatFormatting.WHITE),
                    List.of(GuiItems.blank(), selected
                            ? GuiItems.text("선택됨", ChatFormatting.GREEN)
                            : GuiItems.gray("클릭 - 이걸로 바꾸기")));

            // 지금 쓰는 것만 반짝이게 — 글자를 읽지 않아도 한눈에 보이도록
            if (selected) {
                icon.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
            }

            gui.set(slots[i], icon);
        }

        gui.set(SLOT_CLOSE, GuiItems.of(Items.BARRIER, GuiItems.text("닫기", ChatFormatting.RED)));
    }

    @Override
    public void onClick(ServerPlayer player, ChestGui gui, int slot, boolean rightClick) {

        if (slot == SLOT_CLOSE) {
            player.closeContainer();
            return;
        }

        ItemStack charm = charm(player);

        if (charm == null) {
            player.sendSystemMessage(GuiItems.text("부적을 손에 들고 다시 열어주세요.", ChatFormatting.RED));
            Sounds.deny(player);
            player.closeContainer();
            return;
        }

        if (slot == SLOT_TOGGLE) {

            boolean on = !FootstepCharm.enabled(charm);
            FootstepCharm.setEnabled(charm, on);

            if (on) {
                Sounds.select(player);
            } else {
                Sounds.click(player);
            }

            player.sendSystemMessage(on
                    ? GuiItems.text("발자국 부적을 켰습니다.", ChatFormatting.GREEN)
                    : GuiItems.text("발자국 부적을 껐습니다.", ChatFormatting.GRAY));

            gui.refresh();
            return;
        }

        FootstepEffect chosen = effectAt(slot);

        if (chosen == null) {
            return;
        }

        FootstepCharm.setEffect(charm, chosen);

        // 고른 건 쓰려는 것이다 — 꺼져 있었으면 같이 켠다
        if (!FootstepCharm.enabled(charm)) {
            FootstepCharm.setEnabled(charm, true);
        }

        // 고르자마자 발밑에 한 움큼 보여준다. 이름만으로는 어떤 모양인지 모른다.
        chosen.burst(player.level(), player.position());
        Sounds.select(player);

        gui.refresh();
    }

    private static FootstepEffect effectAt(int slot) {

        FootstepEffect[] effects = FootstepEffect.values();
        int[] slots = ChestGui.centeredSlots(effects.length, EFFECT_ROW);

        for (int i = 0; i < slots.length; i++) {
            if (slots[i] == slot) {
                return effects[i];
            }
        }

        return null;
    }
}
