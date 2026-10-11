package kr.servermod.cosmetic;

import kr.servermod.enchant.ModItems;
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
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * 발자국 설정 창(상자 창). 인벤토리 화면의 발자국 단추로 연다 — 우리 모드가 있으면 직접 그린 새 창({@link FootstepWindow})이
 * 열리고, 이 창은 신호를 못 받는 쪽(가짜 플레이어 시험)만 쓴다. 고르기·켜고 끄기 함수는 둘이 같이 쓴다.
 *
 * <p>10-11 에 "발자국 부적"을 "발자국"으로 불렀다(사용자 — 아이템이 아니게 됐으니).
 *
 * <pre>
 *   [        켜짐/꺼짐        ]      ← 4번 칸 (부적이 없으면 "잠김")
 *   [하트 음표 벚꽃 … 반딧불]      ← 상점 모양 9종
 *   [시즌패스    눈장화 여우 펭귄 순록]  ← 시즌패스 발도장(18 이름표, 21~24)
 *   [          닫기           ]      ← 31번 칸
 * </pre>
 *
 * <p>시즌패스 발도장은 10-10 에 겨울 꾸미기에서 여기로 옮겼다(사용자: "시즌패스 발도장은 발자국 부적에 합류,
 * 시즌패스 칸을 따로"). 유료 줄에서 받은 것만 고를 수 있고, 안 받은 것은 몇 단계 보상인지 보인다.
 *
 * <p>부적을 안 샀어도 창은 열린다 — 무슨 모양이 있는지 보이고 어디서 사는지 알려 준다. 받은 발도장도
 * 부적을 사야 쓴다(10-10 사용자: "무조건 사게").
 */
final class FootstepGui implements GuiPage {

    private static final int SLOT_TOGGLE = 4;
    private static final int EFFECT_ROW = 1;
    private static final int SLOT_SEASON_LABEL = 18;
    private static final int SEASON_FIRST = 21;
    private static final int SLOT_CLOSE = 31;

    private final FootstepManager manager;

    FootstepGui(FootstepManager manager) {
        this.manager = manager;
    }

    @Override
    public Component title() {
        return Component.literal("발자국");
    }

    @Override
    public int rows() {
        return 4;
    }

    @Override
    public void build(ServerPlayer player, ChestGui gui) {

        boolean owned = FootstepManager.owns(player);
        boolean on = manager.enabled(player);
        // 받은 발도장을 골라 뒀으면 그것, 아니면 상점 모양
        WinterFootstep season = manager.seasonFor(player);
        FootstepEffect current = owned && season == null ? manager.effect(player) : null;

        gui.set(SLOT_TOGGLE, owned
                ? GuiItems.of(Items.DYE.pick(on ? DyeColor.LIME : DyeColor.GRAY),
                        on ? GuiItems.text("켜짐", ChatFormatting.GREEN) : GuiItems.text("꺼짐", ChatFormatting.GRAY),
                        List.of(GuiItems.blank(), GuiItems.gray(on ? "클릭 - 끄기" : "클릭 - 켜기")))
                : GuiItems.icon(ModItems.FOOTSTEP_CHARM, GuiItems.text("발자국 (잠김)", ChatFormatting.GRAY),
                        List.of(GuiItems.blank(), GuiItems.gray("상점의 특수 아이템에서 살 수 있습니다"))));

        FootstepEffect[] effects = FootstepEffect.values();
        int[] slots = ChestGui.centeredSlots(effects.length, EFFECT_ROW);

        for (int i = 0; i < slots.length; i++) {

            FootstepEffect effect = effects[i];
            boolean selected = effect == current;

            ItemStack icon = GuiItems.of(effect.icon(),
                    GuiItems.text(effect.displayName(), selected ? ChatFormatting.GOLD : ChatFormatting.WHITE),
                    List.of(GuiItems.blank(), !owned
                            ? GuiItems.gray("발자국을 사면 고를 수 있습니다")
                            : selected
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
            gui.set(SEASON_FIRST + i, seasonIcon(player, owned, steps[i], steps[i] == season));
        }

        gui.set(SLOT_CLOSE, GuiItems.of(Items.BARRIER, GuiItems.text("닫기", ChatFormatting.RED)));
    }

    private static ItemStack seasonIcon(ServerPlayer player, boolean owned, WinterFootstep step, boolean selected) {

        if (!WinterCosmetics.ownsFootstep(player, step)) {
            return GuiItems.of(Items.STAINED_GLASS_PANE.pick(DyeColor.GRAY), GuiItems.gray(step.displayName() + " (잠김)"),
                    List.of(GuiItems.blank(), GuiItems.text("시즌패스 " + tier(step) + "단계 (유료)", ChatFormatting.GOLD)));
        }

        if (!owned) {
            return GuiItems.icon(step.icon(), GuiItems.gray(step.displayName() + " (잠김)"),
                    List.of(GuiItems.blank(), GuiItems.gray("발자국을 사면 쓸 수 있습니다")));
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

        WinterFootstep step = seasonAt(slot);
        FootstepEffect chosen = effectAt(slot);

        if (slot == SLOT_TOGGLE) {
            toggle(player, manager);
        } else if (step != null) {
            chooseSeason(player, manager, step);
        } else if (chosen != null) {
            chooseEffect(player, manager, chosen);
        } else {
            return;
        }

        gui.refresh();
    }

    // =========================
    // 고르기 · 켜고 끄기 — 상자 창과 새 창({@link FootstepWindow})이 같이 쓴다(안내·소리·파티클까지 같게)
    // =========================

    /** 켜고 끈다. 발자국이 없으면 안내만 하고 false. */
    static boolean toggle(ServerPlayer player, FootstepManager manager) {

        if (!owned(player)) {
            return false;
        }

        boolean on = !manager.enabled(player);
        manager.setEnabled(player, on);

        if (on) {
            Sounds.select(player);
        } else {
            Sounds.click(player);
        }

        player.sendSystemMessage(on
                ? GuiItems.text("발자국을 켰습니다.", ChatFormatting.GREEN)
                : GuiItems.text("발자국을 껐습니다.", ChatFormatting.GRAY));
        return true;
    }

    /** 상점 모양을 고른다 — 고르자마자 발밑에 한 움큼 보여 준다(이름만으로는 어떤 모양인지 모른다). */
    static boolean chooseEffect(ServerPlayer player, FootstepManager manager, FootstepEffect effect) {

        if (!owned(player)) {
            return false;
        }

        manager.setEffect(player, effect);
        effect.burst(player.level(), player.position());
        Sounds.select(player);
        return true;
    }

    /** 시즌패스 발도장을 고른다 — 앞으로 걸어가는 네 걸음을 찍어 보여 준다. 안 받은 것이면 몇 단계 보상인지 안내. */
    static boolean chooseSeason(ServerPlayer player, FootstepManager manager, WinterFootstep step) {

        if (!owned(player)) {
            return false;
        }

        if (!manager.setSeasonStep(player, step)) {
            player.sendSystemMessage(GuiItems.text("시즌패스 " + tier(step) + "단계(유료)에서 얻을 수 있습니다.",
                    ChatFormatting.RED));
            Sounds.deny(player);
            return false;
        }

        // 바라보는 쪽으로 네 걸음 찍어 보여 준다
        Vec3 look = player.getLookAngle();
        double flat = Math.sqrt(look.x * look.x + look.z * look.z);
        if (flat < 1.0E-3) {
            step.preview(player.level(), player.position());
        } else {
            step.preview(player.level(), player.position(), look.x / flat, look.z / flat);
        }
        Sounds.select(player);
        return true;
    }

    /** 발자국을 샀는지 — 안 샀으면 어디서 사는지 알려 주고 false. */
    private static boolean owned(ServerPlayer player) {

        if (FootstepManager.owns(player)) {
            return true;
        }

        player.sendSystemMessage(GuiItems.text("발자국이 없습니다. 상점의 특수 아이템에서 살 수 있습니다.", ChatFormatting.RED));
        Sounds.deny(player);
        return false;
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
