package kr.servermod.pass;

import kr.servermod.gui.ChestGui;
import kr.servermod.gui.GuiItems;
import kr.servermod.gui.GuiPage;
import kr.servermod.gui.Sounds;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;

/**
 * 겨울 꾸미기 설정 — 시즌패스 창에서 들어온다(같은 6줄이라 커서가 튀지 않는다).
 *
 * <pre>
 *   [오라         끄기  …                                  안내]
 *   [입장 연출    끄기  …                                 ]
 *   [등 날개      끄기  …                                 ]
 *   [손에 드는 것       사탕 지팡이 눈꽃 바람개비 눈사람 지팡이 ]
 *   [머리 장식          산타 모자 방울 털모자 루돌프 머리띠 눈꽃 왕관 ]
 *   [                                                     뒤로]
 * </pre>
 *
 * <p>발도장 줄은 10-10 에 발자국 부적 창의 "시즌패스" 줄로 옮겼다(사용자: "발자국 부적에 합류").
 *
 * <p>종류마다 하나만 켠다. 손에 드는 것·머리 장식은 진짜 아이템이라 켜는 대신 누르면 가방으로 꺼낸다.
 * 안 가진 것은 몇 단계에서 얻는지 보여 준다. 처음엔 맨 윗줄이 제목이었는데, 종류가 다섯(머리 장식까지
 * 여섯)이 되면서 제목을 오른쪽 위 칸으로 옮기고 줄마다 한 종류씩 놓았다(10-05).
 */
final class WinterCosmeticsGui implements GuiPage {

    private static final int SLOT_INFO = 8;
    private static final int SLOT_BACK = 53;
    private static final int COL_LABEL = 0;
    private static final int COL_OFF = 2;
    private static final int COL_FIRST = 3;

    private static final WinterCosmetics.Kind[] ROWS = {
            WinterCosmetics.Kind.AURA, WinterCosmetics.Kind.ENTRANCE,
            WinterCosmetics.Kind.WINGS, WinterCosmetics.Kind.HELD, WinterCosmetics.Kind.HEAD};

    private static final Item[] LABELS = {
            Items.END_ROD, Items.BELL, Items.FEATHER, Items.STICK, Items.LEATHER_HELMET};

    private final WinterCosmetics cosmetics;
    private final GuiPage back;

    WinterCosmeticsGui(WinterCosmetics cosmetics, GuiPage back) {
        this.cosmetics = cosmetics;
        this.back = back;
    }

    @Override
    public Component title() {
        return Component.literal("겨울 꾸미기");
    }

    @Override
    public int rows() {
        return 6;
    }

    @Override
    public void build(ServerPlayer player, ChestGui gui) {

        gui.set(SLOT_INFO, GuiItems.of(Items.SNOWBALL, GuiItems.text("겨울 꾸미기", ChatFormatting.AQUA), List.of(
                GuiItems.blank(),
                GuiItems.gray("시즌패스 유료 줄에서만 얻는 것입니다"),
                GuiItems.gray("종류마다 하나씩 켤 수 있습니다"),
                GuiItems.gray("손에 드는 것·머리 장식은 눌러서 가방으로 꺼냅니다"),
                GuiItems.gray("발도장은 발자국 창의 \"시즌패스\" 줄에서 고릅니다"),
                GuiItems.gray("투명 상태 · 관전 중에는 보이지 않습니다"))));

        for (int row = 0; row < ROWS.length; row++) {

            WinterCosmetics.Kind kind = ROWS[row];
            int base = row * 9;
            WinterCosmetic chosen = cosmetics.chosen(player, kind);

            gui.set(base + COL_LABEL, GuiItems.of(LABELS[row], GuiItems.text(kind.displayName(), ChatFormatting.WHITE),
                    List.of(GuiItems.gray(describe(kind)))));

            if (!kind.isItem()) {
                gui.set(base + COL_OFF, selected(GuiItems.of(Items.DYE.pick(DyeColor.GRAY), GuiItems.gray("끄기"),
                        List.of(chosen == null ? GuiItems.text("사용 중", ChatFormatting.GREEN)
                                : GuiItems.text("클릭 ", ChatFormatting.GREEN).copy().append(GuiItems.gray("- 끄기")))),
                        chosen == null));
            }

            List<WinterCosmetic> all = kind.all();

            for (int i = 0; i < all.size(); i++) {
                gui.set(base + COL_FIRST + i, icon(player, kind, all.get(i), chosen));
            }
        }

        gui.set(SLOT_BACK, GuiItems.of(Items.ARROW, GuiItems.gray("뒤로가기")));
    }

    private static String describe(WinterCosmetics.Kind kind) {
        return switch (kind) {
            case FOOTSTEP -> "발자국 창의 \"시즌패스\" 줄에서 고릅니다";
            case AURA -> "늘 몸 주위에 떠 있습니다";
            case ENTRANCE -> "접속하면 모두에게 전용 문구가 뜹니다";
            case WINGS -> "겉날개를 입으면 겉날개가 이 모습으로 바뀝니다";
            case HELD -> "받은 사람 전용 아이템 · 잃어버려도 여기서 다시 꺼냅니다";
            case HEAD -> "머리 칸에 쓰는 받은 사람 전용 아이템 · 잃어버려도 여기서 다시 꺼냅니다";
            case TOP -> "장식품 칸 몸통에 넣는 받은 사람 전용 옷 · 잃어버려도 여기서 다시 꺼냅니다";
            case BOTTOM -> "장식품 칸 다리에 넣는 받은 사람 전용 옷 · 잃어버려도 여기서 다시 꺼냅니다";
            case SHOES -> "장식품 칸 발에 넣는 받은 사람 전용 신발 · 잃어버려도 여기서 다시 꺼냅니다";
        };
    }

    private ItemStack icon(ServerPlayer player, WinterCosmetics.Kind kind, WinterCosmetic cosmetic, WinterCosmetic chosen) {

        boolean owned = cosmetics.owns(player, kind, cosmetic);
        List<Component> lore = new ArrayList<>();
        lore.add(GuiItems.blank());

        if (!owned) {
            lore.add(GuiItems.text("시즌패스 " + SeasonPass.tierOf(kind, cosmetic) + "단계 (유료)", ChatFormatting.GOLD));
        } else if (cosmetic instanceof WinterItem item) {
            lore.add(WinterCosmetics.countItem(player, item) > 0
                    ? GuiItems.text("가방에 있음", ChatFormatting.GREEN)
                    : GuiItems.text("클릭 ", ChatFormatting.GREEN).copy().append(GuiItems.gray("- 꺼내기")));
        } else if (cosmetic == chosen) {
            lore.add(GuiItems.text("사용 중", ChatFormatting.GREEN));
        } else {
            lore.add(GuiItems.text("클릭 ", ChatFormatting.GREEN).copy().append(GuiItems.gray("- 켜기")));
        }

        ItemStack stack = owned
                ? GuiItems.icon(cosmetic.icon(), GuiItems.text(cosmetic.displayName(), ChatFormatting.AQUA), lore)
                : GuiItems.of(Items.STAINED_GLASS_PANE.pick(DyeColor.GRAY),
                        GuiItems.gray(cosmetic.displayName() + " (잠김)"), lore);

        return selected(stack, cosmetic == chosen);
    }

    private static ItemStack selected(ItemStack stack, boolean on) {
        if (on) {
            stack.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
        }
        return stack;
    }

    @Override
    public void onClick(ServerPlayer player, ChestGui gui, int slot, boolean rightClick) {

        if (slot == SLOT_BACK) {
            gui.setPage(back);
            return;
        }

        int row = slot / 9;
        int column = slot % 9;

        if (row >= ROWS.length) {
            return;
        }

        WinterCosmetics.Kind kind = ROWS[row];

        if (column == COL_OFF && !kind.isItem()) {
            if (turnOff(player, cosmetics, kind)) {
                gui.refresh();
            }
            return;
        }

        int index = column - COL_FIRST;

        if (index < 0 || index >= kind.all().size()) {
            return;
        }

        if (press(player, cosmetics, kind, kind.all().get(index))) {
            gui.refresh();
        }
    }

    /** 끄기 — 상자 창과 새 창({@link SeasonPassWindow})이 같이 쓴다. 켠 게 있었으면 true. */
    static boolean turnOff(ServerPlayer player, WinterCosmetics cosmetics, WinterCosmetics.Kind kind) {

        if (cosmetics.chosen(player, kind) == null) {
            return false;
        }

        cosmetics.choose(player, kind, null);
        Sounds.select(player);
        return true;
    }

    /**
     * 칸 누르기 — 상자 창과 새 창이 같이 쓴다(안내·소리까지 같게). 안 가졌으면 몇 단계인지 알리고, 손에 드는 것·머리
     * 장식은 가방으로 꺼내고, 나머지는 켠다(켜는 순간 한 번 보여 준다). 바뀌었으면 true.
     */
    static boolean press(ServerPlayer player, WinterCosmetics cosmetics, WinterCosmetics.Kind kind,
                         WinterCosmetic cosmetic) {

        if (!cosmetics.owns(player, kind, cosmetic)) {
            player.sendSystemMessage(GuiItems.text("시즌패스 유료 " + SeasonPass.tierOf(kind, cosmetic)
                    + "단계에서 얻을 수 있습니다.", ChatFormatting.RED));
            Sounds.deny(player);
            return false;
        }

        if (cosmetic instanceof WinterItem item) {
            return takeOut(player, cosmetics, item);
        }

        if (cosmetics.choose(player, kind, cosmetic)) {
            Sounds.select(player);
            cosmetics.preview(player, cosmetic);
            return true;
        }

        return false;
    }

    private static boolean takeOut(ServerPlayer player, WinterCosmetics cosmetics, WinterItem item) {

        switch (cosmetics.takeOut(player, item)) {
            case SUCCESS -> {
                Sounds.buy(player);
                return true;
            }
            case ALREADY_HAVE -> {
                player.sendSystemMessage(GuiItems.text(item.displayName() + kr.servermod.Josa.eunNeun(item.displayName()) + " 이미 가방에 있습니다.", ChatFormatting.YELLOW));
                Sounds.deny(player);
            }
            case FULL -> {
                player.sendSystemMessage(GuiItems.text("가방에 빈칸이 없습니다.", ChatFormatting.RED));
                Sounds.deny(player);
            }
            case NOT_OWNED -> Sounds.deny(player);
        }

        return false;
    }
}
