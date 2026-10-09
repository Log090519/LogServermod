package kr.servermod.cosmetic;

import kr.servermod.gui.ChestGui;
import kr.servermod.gui.GuiItems;
import kr.servermod.gui.GuiPage;
import kr.servermod.gui.Sounds;
import kr.servermod.pass.SeasonPass;
import kr.servermod.pass.WinterCosmetics;
import kr.servermod.pass.WinterFootstep;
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
 *   [하트 음표 벚꽃 … 반딧불]      ← 상점 모양 9종
 *   [시즌패스    눈장화 여우 펭귄 순록]  ← 시즌패스 발도장(18 이름표, 21~24)
 *   [          닫기           ]      ← 31번 칸
 * </pre>
 *
 * <p>시즌패스 발도장은 10-10 에 겨울 꾸미기에서 여기로 옮겼다(사용자: "시즌패스 발도장은 발자국 부적에 합류,
 * 시즌패스 칸을 따로"). 유료 줄에서 받은 것만 고를 수 있고, 안 받은 것은 몇 단계 보상인지 보인다.
 *
 * <p>창을 연 손을 기억해뒀다가 그 손의 부적을 고친다. 창이 열린 사이에 다른 걸 들었으면
 * 고치지 않고 창을 닫는다 — 엉뚱한 부적을 바꾸면 안 된다.
 */
final class FootstepGui implements GuiPage {

    private static final int SLOT_TOGGLE = 4;
    private static final int EFFECT_ROW = 1;
    private static final int SLOT_SEASON_LABEL = 18;
    private static final int SEASON_FIRST = 21;
    private static final int SLOT_CLOSE = 31;

    private final InteractionHand hand;

    FootstepGui(InteractionHand hand) {
        this.hand = hand;
    }

    @Override
    public Component title() {
        return Component.literal("발자국 부적");
    }

    @Override
    public int rows() {
        return 4;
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
        // 받은 발도장을 골라 뒀으면 그것, 아니면 상점 모양(안 받은 발도장이 박힌 부적은 하트로 보인다)
        WinterFootstep season = FootstepManager.seasonFor(player, charm);
        FootstepEffect current = season == null ? FootstepCharm.effect(charm) : null;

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

            gui.set(slots[i], selected(icon, selected));
        }

        gui.set(SLOT_SEASON_LABEL, GuiItems.of(Items.NETHER_STAR, GuiItems.text("시즌패스", ChatFormatting.GOLD), List.of(
                GuiItems.blank(),
                GuiItems.gray("유료 줄에서 받은 발도장"),
                GuiItems.gray("걸을 때 바닥에 모양이 찍힙니다"),
                GuiItems.gray("받은 사람만 쓸 수 있습니다"))));

        WinterFootstep[] steps = WinterFootstep.values();

        for (int i = 0; i < steps.length; i++) {
            gui.set(SEASON_FIRST + i, seasonIcon(player, steps[i], steps[i] == season));
        }

        gui.set(SLOT_CLOSE, GuiItems.of(Items.BARRIER, GuiItems.text("닫기", ChatFormatting.RED)));
    }

    private static ItemStack seasonIcon(ServerPlayer player, WinterFootstep step, boolean selected) {

        if (!WinterCosmetics.ownsFootstep(player, step)) {
            return GuiItems.of(Items.STAINED_GLASS_PANE.pick(DyeColor.GRAY), GuiItems.gray(step.displayName() + " (잠김)"),
                    List.of(GuiItems.blank(), GuiItems.text("시즌패스 " + tier(step) + "단계 (유료)", ChatFormatting.GOLD)));
        }

        ItemStack icon = GuiItems.icon(step.icon(),
                GuiItems.text(step.displayName(), selected ? ChatFormatting.GOLD : ChatFormatting.AQUA),
                List.of(GuiItems.blank(), selected
                        ? GuiItems.text("선택됨", ChatFormatting.GREEN)
                        : GuiItems.gray("클릭 - 이걸로 바꾸기")));

        return selected(icon, selected);
    }

    /** 지금 쓰는 것만 반짝이게 — 글자를 읽지 않아도 한눈에 보이도록. */
    private static ItemStack selected(ItemStack icon, boolean selected) {
        if (selected) {
            icon.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
        }
        return icon;
    }

    private static int tier(WinterFootstep step) {
        return SeasonPass.tierOf(WinterCosmetics.Kind.FOOTSTEP, step);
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

        WinterFootstep step = seasonAt(slot);

        if (step != null) {

            if (!WinterCosmetics.ownsFootstep(player, step)) {
                player.sendSystemMessage(GuiItems.text("시즌패스 " + tier(step) + "단계(유료)에서 얻을 수 있습니다.",
                        ChatFormatting.RED));
                Sounds.deny(player);
                return;
            }

            FootstepCharm.setSeasonStep(charm, step);
            turnOn(charm);
            // 앞으로 걸어가는 네 걸음을 찍어 보여 준다
            step.preview(player.level(), player.position());
            Sounds.select(player);
            gui.refresh();
            return;
        }

        FootstepEffect chosen = effectAt(slot);

        if (chosen == null) {
            return;
        }

        FootstepCharm.setEffect(charm, chosen);
        turnOn(charm);

        // 고르자마자 발밑에 한 움큼 보여준다. 이름만으로는 어떤 모양인지 모른다.
        chosen.burst(player.level(), player.position());
        Sounds.select(player);

        gui.refresh();
    }

    /** 고른 건 쓰려는 것이다 — 꺼져 있었으면 같이 켠다. */
    private static void turnOn(ItemStack charm) {
        if (!FootstepCharm.enabled(charm)) {
            FootstepCharm.setEnabled(charm, true);
        }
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

    private static WinterFootstep seasonAt(int slot) {
        WinterFootstep[] steps = WinterFootstep.values();
        int index = slot - SEASON_FIRST;
        return index >= 0 && index < steps.length ? steps[index] : null;
    }
}
