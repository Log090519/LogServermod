package kr.servermod.event;

import kr.servermod.gui.ChestGui;
import kr.servermod.gui.GuiItems;
import kr.servermod.gui.GuiPage;
import kr.servermod.gui.Sounds;
import kr.servermod.name.Title;
import kr.servermod.name.TitleCatalog;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;

/**
 * 크리스마스 트리 창 — 트리를 우클릭하거나 {@code /트리}.
 *
 * <pre>
 * [            트리 · 모두의 기부 · 다음 단계까지         ]   ← 4번 칸
 * [      1,000 잎       10,000 잎       50,000 잎         ]   ← 11 · 13 · 15
 * [            내 기부 · 칭호                             ]   ← 22번 칸
 * </pre>
 */
public final class ChristmasTreeGui implements GuiPage {

    public static final int SLOT_TREE = 4;
    public static final int[] SLOT_DONATE = {11, 13, 15};
    public static final int SLOT_MINE = 22;

    private static final Item[] DONATE_ICONS = {Items.GOLD_NUGGET, Items.GOLD_INGOT, Items.GOLD_BLOCK};

    private final ChristmasTree tree;

    private ChristmasTreeGui(ChristmasTree tree) {
        this.tree = tree;
    }

    public static void open(ServerPlayer player, ChristmasTree tree) {
        ChestGui.open(player, new ChristmasTreeGui(tree));
    }

    @Override
    public Component title() {
        return Component.literal("크리스마스 트리");
    }

    @Override
    public void build(ServerPlayer player, ChestGui gui) {

        int stage = tree.stage();
        int last = ChristmasTree.STAGES.length - 1;
        long total = tree.total();

        List<Component> about = new ArrayList<>();
        about.add(GuiItems.blank());
        about.add(GuiItems.gray("모두의 기부: ").copy().append(GuiItems.text(String.format("%,d", total) + " 잎", ChatFormatting.YELLOW)));
        if (stage < last) {
            about.add(GuiItems.gray("다음 \"" + ChristmasTree.STAGE_NAMES[stage + 1] + "\"까지: ").copy().append(GuiItems.text(
                    String.format("%,d", ChristmasTree.STAGES[stage + 1] - total) + " 잎", ChatFormatting.WHITE)));
        } else {
            about.add(GuiItems.text("트리를 다 꾸몄습니다! 모두 고맙습니다", ChatFormatting.GOLD));
        }
        about.add(GuiItems.blank());
        for (int i = 1; i <= last; i++) {
            boolean reached = stage >= i;
            about.add(GuiItems.text((reached ? "✔ " : "  ") + i + "단계 " + ChristmasTree.STAGE_NAMES[i] + " — "
                    + String.format("%,d", ChristmasTree.STAGES[i]) + " 잎", reached ? ChatFormatting.GREEN : ChatFormatting.GRAY));
        }
        about.add(GuiItems.blank());
        about.add(tree.open()
                ? GuiItems.gray("기부는 12월 25일까지 받습니다")
                : GuiItems.text("기부가 끝났습니다", ChatFormatting.RED));

        gui.set(SLOT_TREE, GuiItems.of(Items.SPRUCE_SAPLING, GuiItems.text("크리스마스 트리 · " + stage + "/" + last + "단계",
                ChatFormatting.GREEN), about));

        long balance = tree.coins(player);

        for (int i = 0; i < SLOT_DONATE.length; i++) {
            long amount = ChristmasTree.DONATE_STEPS[i];
            boolean can = tree.open() && balance >= amount;
            gui.set(SLOT_DONATE[i], GuiItems.of(DONATE_ICONS[i],
                    GuiItems.text(String.format("%,d", amount) + " 잎 기부", can ? ChatFormatting.YELLOW : ChatFormatting.GRAY),
                    List.of(GuiItems.blank(),
                            GuiItems.gray("내 잎: ").copy().append(GuiItems.text(String.format("%,d", balance),
                                    balance >= amount ? ChatFormatting.GREEN : ChatFormatting.RED)),
                            GuiItems.blank(),
                            can ? GuiItems.text("클릭 ", ChatFormatting.GREEN).copy().append(GuiItems.gray("- 기부하기"))
                                    : GuiItems.gray(tree.open() ? "잎이 모자랍니다" : "기부가 끝났습니다"))));
        }

        long mine = tree.donated(player.getUUID());
        List<Component> lore = new ArrayList<>();
        lore.add(GuiItems.blank());
        for (int i = 0; i < ChristmasTree.TITLE_STEPS.length; i++) {
            Title title = TitleCatalog.EVENT.get(i);
            boolean got = mine >= ChristmasTree.TITLE_STEPS[i];
            lore.add(Component.literal(got ? "✔ " : "  ").withStyle(got ? ChatFormatting.GREEN : ChatFormatting.GRAY)
                    .append(title.tag())
                    .append(GuiItems.gray(" — " + String.format("%,d", ChristmasTree.TITLE_STEPS[i]) + " 잎")));
        }
        // 기부 1등 — [산타](10-14)
        ChristmasTree.Donor santa = tree.santa();
        lore.add(Component.literal("  ").append(TitleCatalog.byId(TitleCatalog.TREE_TOP).tag())
                .append(GuiItems.gray(" — 기부 1등" + (santa == null ? " (아직 없음)"
                        : ": " + santa.name() + " " + String.format("%,d", santa.amount()) + " 잎"))));
        lore.add(GuiItems.blank());
        lore.add(GuiItems.gray("/트리 기부 <금액> 으로 원하는 만큼도 낼 수 있습니다"));

        gui.set(SLOT_MINE, GuiItems.of(Items.NAME_TAG, GuiItems.text("내 기부 · " + String.format("%,d", mine) + " 잎",
                ChatFormatting.AQUA), lore));
    }

    @Override
    public void onClick(ServerPlayer player, ChestGui gui, int slot, boolean rightClick) {

        for (int i = 0; i < SLOT_DONATE.length; i++) {
            if (slot == SLOT_DONATE[i]) {
                report(player, tree.donate(player, ChristmasTree.DONATE_STEPS[i]));
                gui.refresh();
                return;
            }
        }
    }

    /** 기부가 안 됐을 때만 알려 준다(된 것은 ChristmasTree 가 말한다). 명령에서도 쓴다. */
    static void report(ServerPlayer player, ChristmasTree.DonateResult result) {
        switch (result) {
            case DONATED -> {
            }
            case CLOSED -> deny(player, "기부가 끝났습니다(12월 25일까지).");
            case NOT_ENOUGH -> deny(player, "잎이 모자랍니다.");
            case INVALID -> deny(player, "1 잎 이상 기부할 수 있습니다.");
            case FAILED -> deny(player, "기부하지 못했습니다. 잎은 그대로입니다.");
        }
    }

    private static void deny(ServerPlayer player, String text) {
        Sounds.deny(player);
        player.sendSystemMessage(Component.literal(text).withStyle(ChatFormatting.RED));
    }
}
