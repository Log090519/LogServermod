package kr.servermod.reinforce;

import kr.servermod.gui.ChestGui;
import kr.servermod.gui.GuiItems;
import kr.servermod.gui.GuiPage;
import kr.servermod.gui.Sounds;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 추가 강화 화면(상자 창). 우리 모드가 있으면 직접 그린 창({@link ReinforceWindow}, 10-10)이 먼저 열리고, 이건 그게 안 될 때.
 *
 * <pre>
 *   [        도구         ]      ← 4번 칸: 주 손에 든 것
 *   [효율 V  내구성 III …]      ← 가운데 줄: 허용 목록에 있는 인챈트
 *   [        닫기         ]      ← 22번 칸
 * </pre>
 *
 * <p>인챈트를 누르면 시도 화면으로 넘어간다. 한 번에 망치를 여덟 개까지 쓰므로 목록에서
 * 바로 굴리지 않는다. 시도 화면에서는 실패해도 그 자리에 남아 한 번 더 누를 수 있고,
 * 성공하면 목록으로 돌아온다 — 그대로 두면 다음 단계(더 비싼)를 모르고 눌러버린다.
 */
final class ReinforceGui implements GuiPage {

    private static final int SLOT_TOOL = 4;
    private static final int ENTRY_ROW = 1;
    private static final int SLOT_EMPTY = 13;
    private static final int SLOT_CLOSE = 22;

    private final ReinforceManager manager;

    ReinforceGui(ReinforceManager manager) {
        this.manager = manager;
    }

    @Override
    public Component title() {
        return Component.literal("추가 강화");
    }

    @Override
    public void build(ServerPlayer player, ChestGui gui) {

        ItemStack tool = player.getMainHandItem();

        gui.set(SLOT_CLOSE, GuiItems.of(Items.BARRIER, GuiItems.text("닫기", ChatFormatting.RED)));

        if (tool.isEmpty()) {
            gui.set(SLOT_EMPTY, GuiItems.of(Items.BARRIER,
                    GuiItems.text("주 손에 강화할 도구를 드세요", ChatFormatting.RED)));
            return;
        }

        gui.set(SLOT_TOOL, tool.copy());

        List<ReinforceManager.Entry> entries = manager.entries(tool);

        if (entries.isEmpty()) {
            gui.set(SLOT_EMPTY, GuiItems.of(Items.BARRIER,
                    GuiItems.text("강화할 수 있는 인챈트가 없습니다", ChatFormatting.RED),
                    allowedList(player)));
            return;
        }

        int[] slots = ChestGui.centeredSlots(entries.size(), ENTRY_ROW);
        int hammers = manager.countHammers(player);

        for (int i = 0; i < slots.length; i++) {
            gui.set(slots[i], card(entries.get(i), hammers, player.experienceLevel));
        }
    }

    /** 인챈트 한 칸. 상태에 따라 설명이 다르다. */
    private static ItemStack card(ReinforceManager.Entry entry, int hammers, int levels) {

        Component name = Enchantment.getFullname(entry.enchantment(), entry.level()).copy()
                .withStyle(ChatFormatting.WHITE);

        List<Component> lore = new ArrayList<>();
        lore.add(GuiItems.blank());

        switch (entry.state()) {

            case BELOW_VANILLA_MAX -> lore.add(GuiItems.gray("먼저 ").copy()
                    .append(fullname(entry, entry.vanillaMax()))
                    .append(GuiItems.gray("까지 올리세요")));

            case MAXED -> lore.add(GuiItems.text("최대 강화", ChatFormatting.GOLD));

            case UPGRADABLE -> {
                lore.add(GuiItems.gray("→ ").copy().append(fullname(entry, entry.level() + 1)
                        .copy().withStyle(ChatFormatting.AQUA)));
                lore.add(GuiItems.blank());
                lore.addAll(costLines(entry.step(), hammers, levels));
                lore.add(GuiItems.blank());
                lore.add(GuiItems.text("클릭 ", ChatFormatting.GREEN)
                        .copy().append(GuiItems.gray("- 강화하기")));
            }
        }

        return GuiItems.of(Items.ENCHANTED_BOOK, name, lore);
    }

    /** 성공률 · 망치 · 경험치. 갖고 있으면 초록, 모자라면 빨강 — 상점 가격 표시와 같다. */
    static List<Component> costLines(ReinforceConfig.Step step, int hammers, int levels) {

        return List.of(
                GuiItems.text("성공률: ", ChatFormatting.YELLOW).copy()
                        .append(Component.literal(step.chance() + "%").withStyle(ChatFormatting.WHITE)),
                GuiItems.text("강화 망치: ", ChatFormatting.YELLOW).copy()
                        .append(Component.literal(step.hammers() + "개")
                                .withStyle(hammers >= step.hammers() ? ChatFormatting.GREEN : ChatFormatting.RED))
                        .append(GuiItems.gray(" (보유 " + hammers + ")")),
                GuiItems.text("경험치: ", ChatFormatting.YELLOW).copy()
                        .append(Component.literal(step.levels() + "레벨")
                                .withStyle(levels >= step.levels() ? ChatFormatting.GREEN : ChatFormatting.RED))
                        .append(GuiItems.gray(" (보유 " + levels + ")")));
    }

    static Component fullname(ReinforceManager.Entry entry, int level) {
        return Enchantment.getFullname(entry.enchantment(), level).copy().withStyle(ChatFormatting.WHITE);
    }

    /**
     * 무엇을 어디까지 올릴 수 있는지. 올릴 게 하나도 없을 때만 보여준다 — 그때가 이게
     * 궁금한 때다. 이름은 레지스트리에서 찾아 클라이언트 언어로 보인다.
     */
    private List<Component> allowedList(ServerPlayer player) {

        var registry = player.level().registryAccess().lookupOrThrow(Registries.ENCHANTMENT);

        List<Component> lore = new ArrayList<>();
        lore.add(GuiItems.blank());
        lore.add(GuiItems.gray("강화할 수 있는 인챈트:"));

        for (Map.Entry<String, Integer> allowed : manager.config().maxLevels().entrySet()) {

            Identifier id = Identifier.tryParse(allowed.getKey());

            if (id == null) {
                continue;
            }

            registry.get(ResourceKey.create(Registries.ENCHANTMENT, id)).ifPresent(holder ->
                    lore.add(GuiItems.gray(" · ").copy()
                            .append(Enchantment.getFullname(holder, allowed.getValue()).copy()
                                    .withStyle(ChatFormatting.WHITE))
                            .append(GuiItems.gray("까지"))));
        }

        return lore;
    }

    @Override
    public void onClick(ServerPlayer player, ChestGui gui, int slot, boolean rightClick) {

        if (slot == SLOT_CLOSE) {
            player.closeContainer();
            return;
        }

        List<ReinforceManager.Entry> entries = manager.entries(player.getMainHandItem());
        int[] slots = ChestGui.centeredSlots(entries.size(), ENTRY_ROW);

        for (int i = 0; i < slots.length; i++) {

            ReinforceManager.Entry entry = entries.get(i);

            if (slots[i] == slot && entry.state() == ReinforceManager.State.UPGRADABLE) {
                gui.setPage(new Attempt(manager, entry.enchantment(), entry.level()));
                return;
            }
        }
    }

    // =========================
    // 강화 한 번 — 상자 창과 새 창({@link ReinforceWindow})이 같이 쓴다(안내·소리까지 같게)
    // =========================

    /** 지금 도구에서 이 인챈트가 그 레벨로 붙어 있고 올릴 수 있으면 그 칸. 창을 연 사이 바뀌었으면 null. */
    static ReinforceManager.Entry upgradable(ReinforceManager manager, ServerPlayer player,
                                             Holder<Enchantment> enchantment, int level) {
        return upgradable(manager, player.getMainHandItem(), enchantment, level);
    }

    static ReinforceManager.Entry upgradable(ReinforceManager manager, ItemStack tool,
                                             Holder<Enchantment> enchantment, int level) {

        for (ReinforceManager.Entry entry : manager.entries(tool)) {
            if (entry.enchantment().equals(enchantment) && entry.level() == level
                    && entry.state() == ReinforceManager.State.UPGRADABLE) {
                return entry;
            }
        }

        return null;
    }

    /** 주 손 도구의 이 인챈트를 한 단계 올려 본다. 결과마다 안내와 소리를 낸다. */
    static ReinforceManager.Outcome attempt(ServerPlayer player, ReinforceManager manager,
                                            Holder<Enchantment> enchantment, int level) {
        return attempt(player, manager, player.getMainHandItem(), enchantment, level);
    }

    /** {@code tool} — 새 창이 가방에서 고른 도구. */
    static ReinforceManager.Outcome attempt(ServerPlayer player, ReinforceManager manager, ItemStack tool,
                                            Holder<Enchantment> enchantment, int level) {

        ReinforceManager.Entry entry = upgradable(manager, tool, enchantment, level);

        if (entry == null) {
            Sounds.deny(player);
            player.sendSystemMessage(GuiItems.text("도구가 바뀌었습니다. 다시 골라주세요.", ChatFormatting.RED));
            return ReinforceManager.Outcome.CHANGED;
        }

        ReinforceConfig.Step step = entry.step();
        ReinforceManager.Outcome outcome = manager.attempt(player, tool, enchantment, level);

        switch (outcome) {

            case SUCCESS -> {
                player.sendSystemMessage(Component.literal("강화 성공! ").withStyle(ChatFormatting.GREEN)
                        .append(fullname(entry, level + 1).copy().withStyle(ChatFormatting.AQUA)));
                sound(player, true);
            }

            case FAILURE -> {
                player.sendSystemMessage(GuiItems.text(
                        "강화 실패 — 망치 " + step.hammers() + "개와 경험치 " + step.levels()
                                + "레벨이 사라졌습니다.", ChatFormatting.RED));
                sound(player, false);
            }

            case NO_HAMMERS -> {
                player.sendSystemMessage(GuiItems.text(
                        "강화 망치가 부족합니다. (" + step.hammers() + "개 필요)", ChatFormatting.RED));
                Sounds.deny(player);
            }

            case NO_LEVELS -> {
                player.sendSystemMessage(GuiItems.text(
                        "경험치 레벨이 부족합니다. (" + step.levels() + "레벨 필요)", ChatFormatting.RED));
                Sounds.deny(player);
            }

            case CHANGED -> {
                Sounds.deny(player);
                player.sendSystemMessage(GuiItems.text("도구가 바뀌었습니다. 다시 골라주세요.", ChatFormatting.RED));
            }
        }

        return outcome;
    }

    /** 성공은 모루 소리 + 레벨업, 실패는 모루 떨어지는 소리. 주변 사람도 듣는다. */
    private static void sound(ServerPlayer player, boolean success) {

        var level = player.level();

        if (success) {
            level.playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.ANVIL_USE, SoundSource.BLOCKS, 1.0f, 1.0f);
            level.playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.8f, 1.2f);
        } else {
            level.playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.ANVIL_LAND, SoundSource.BLOCKS, 0.6f, 0.8f);
        }
    }

    // =========================
    // 시도 화면 — 강화 11 / 정보 13 / 뒤로 15 (구매 확인과 같은 배치)
    // =========================

    private static final class Attempt implements GuiPage {

        private static final int SLOT_TRY = 11;
        private static final int SLOT_INFO = 13;
        private static final int SLOT_BACK = 15;

        private final ReinforceManager manager;
        private final Holder<Enchantment> enchantment;
        private final int level;

        private Attempt(ReinforceManager manager, Holder<Enchantment> enchantment, int level) {
            this.manager = manager;
            this.enchantment = enchantment;
            this.level = level;
        }

        @Override
        public Component title() {
            return Component.literal("추가 강화 - ")
                    .append(Enchantment.getFullname(enchantment, level + 1).copy()
                            .withStyle(ChatFormatting.DARK_GRAY));
        }

        @Override
        public void build(ServerPlayer player, ChestGui gui) {

            ReinforceManager.Entry entry = upgradable(manager, player, enchantment, level);

            gui.set(SLOT_BACK, GuiItems.of(Items.ARROW, GuiItems.gray("뒤로가기")));

            if (entry == null) {
                return;
            }

            List<Component> info = new ArrayList<>();
            info.add(GuiItems.blank());
            info.addAll(costLines(entry.step(), manager.countHammers(player), player.experienceLevel));
            info.add(GuiItems.blank());
            info.add(GuiItems.gray("실패하면 망치와 경험치만 사라지고"));
            info.add(GuiItems.gray("인챈트는 그대로입니다."));

            gui.set(SLOT_INFO, GuiItems.of(Items.ENCHANTED_BOOK,
                    fullname(entry, level).copy()
                            .append(GuiItems.gray(" → "))
                            .append(fullname(entry, level + 1).copy().withStyle(ChatFormatting.AQUA)),
                    info));

            gui.set(SLOT_TRY, GuiItems.of(Items.ANVIL, GuiItems.text("강화하기", ChatFormatting.GREEN)));
        }

        @Override
        public void onClick(ServerPlayer player, ChestGui gui, int slot, boolean rightClick) {

            if (slot == SLOT_BACK) {
                gui.setPage(new ReinforceGui(manager));
                return;
            }

            if (slot != SLOT_TRY) {
                return;
            }

            switch (attempt(player, manager, enchantment, level)) {
                // 성공하면 목록으로 — 그대로 두면 다음 단계(더 비싼)를 모르고 눌러버린다
                case SUCCESS, CHANGED -> gui.setPage(new ReinforceGui(manager));
                // 실패하면 그 자리에서 한 번 더 누를 수 있게
                case FAILURE -> gui.refresh();
                default -> {
                }
            }
        }
    }
}
