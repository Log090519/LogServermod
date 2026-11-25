package kr.servermod.enchant;

import kr.servermod.gui.ChestGui;
import kr.servermod.gui.GuiItems;
import kr.servermod.gui.GuiPage;
import kr.servermod.gui.Sounds;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;

/**
 * 특별 마법부여 화면. 레거시 배치(3줄, 안내 4번 / ????? 11·13·15 / 닫기 22)를 그대로 옮겼다.
 *
 * 셋 중 무엇을 고르든 결과는 같다 — 고르는 재미만 주는 장치이고 레거시도 그랬다.
 */
public final class EnchantGui {

    private static final int SLOT_INFO = 4;
    private static final int[] SLOT_MYSTERY = {11, 13, 15};
    private static final int SLOT_CLOSE = 22;

    /** 어떤 인챈트가 있는지 미리 볼 수 있게. 레거시엔 없던 화면이다. */
    private static final int SLOT_CATALOG = 0;

    private EnchantGui() {
    }

    public static void open(ServerPlayer player, EnchantManager manager) {
        ChestGui.open(player, new Main(manager));
    }

    private static void tell(ServerPlayer player, String message, ChatFormatting color) {
        player.sendSystemMessage(Component.literal(message).withStyle(color));
        Sounds.forMessage(player, color);
    }

    // =========================
    // 메인
    // =========================

    private static final class Main implements GuiPage {

        private final EnchantManager manager;

        private Main(EnchantManager manager) {
            this.manager = manager;
        }

        @Override
        public Component title() {
            return Component.literal("특별 마법 부여");
        }

        @Override
        public void build(ServerPlayer player, ChestGui gui) {

            gui.set(SLOT_INFO, info(player));

            for (int slot : SLOT_MYSTERY) {
                gui.set(slot, mystery());
            }

            gui.set(SLOT_CATALOG, GuiItems.of(Items.BOOK,
                    GuiItems.text("어떤 힘이 깃들까?", ChatFormatting.AQUA),
                    List.of(GuiItems.blank(), GuiItems.gray("붙을 수 있는 인챈트를 봅니다"))));

            gui.set(SLOT_CLOSE, GuiItems.of(Items.BARRIER,
                    GuiItems.text("닫기", ChatFormatting.RED)));
        }

        /** 지금 들고 있는 도구와 강화석을 그대로 보여준다. 레거시는 고정 안내문이었다. */
        private ItemStack info(ServerPlayer player) {

            ToolCategory category = ToolCategory.of(player.getMainHandItem());

            List<Component> lore = new ArrayList<>();

            lore.add(GuiItems.blank());
            lore.add(GuiItems.gray("주손 도구: ").copy().append(category == null
                    ? GuiItems.text("없음 · 도구 · 낚싯대 · 방어구 중 하나를 드세요", ChatFormatting.RED)
                    : GuiItems.text(category.displayName(), ChatFormatting.GREEN)));

            lore.add(GuiItems.gray("경험치 레벨: ").copy().append(Component
                    .literal(player.experienceLevel + " / " + EnchantManager.LEVEL_COST)
                    .withStyle(player.experienceLevel >= EnchantManager.LEVEL_COST
                            ? ChatFormatting.GREEN : ChatFormatting.RED)));

            lore.add(GuiItems.blank());
            lore.add(GuiItems.gray("소모: 강화석 계열 1개 + 경험치 레벨 "
                    + EnchantManager.LEVEL_COST));
            lore.add(GuiItems.gray("가공된 강화석일수록 좋은 결과가 잘 나옵니다"));
            lore.add(GuiItems.blank());
            lore.add(GuiItems.text("이미 붙어 있는 특별 인챈트는 덮어씌워집니다",
                    ChatFormatting.RED));

            return GuiItems.of(Items.PAPER,
                    GuiItems.text("특별 마법 부여", ChatFormatting.LIGHT_PURPLE), lore);
        }

        private static ItemStack mystery() {
            return GuiItems.of(Items.ENCHANTED_BOOK,
                    Component.literal("?????").withStyle(ChatFormatting.OBFUSCATED),
                    List.of(GuiItems.gray("클릭하여 알 수 없는 힘을 부여합니다")));
        }

        @Override
        public void onClick(ServerPlayer player, ChestGui gui, int slot, boolean rightClick) {

            if (slot == SLOT_CLOSE) {
                player.closeContainer();
                return;
            }

            if (slot == SLOT_CATALOG) {
                gui.setPage(new Catalog(manager));
                return;
            }

            boolean mystery = false;

            for (int candidate : SLOT_MYSTERY) {
                if (candidate == slot) {
                    mystery = true;
                    break;
                }
            }

            if (!mystery) {
                return;
            }

            if (attempt(player, manager) == EnchantManager.EnchantResult.SUCCESS) {
                // 상자 창은 닫히니 채팅으로 알린다(새 창은 창 안에 같은 문구)
                tell(player, "알 수 없는 힘이 도구에 깃들었습니다...!", ChatFormatting.LIGHT_PURPLE);
                player.closeContainer();
            }
        }
    }

    /**
     * 부여 — 상자 창과 새 창({@link EnchantWindow})이 같이 쓴다(안내·소리까지 같게). 셋 중 무엇을 눌렀든 같다.
     * 성공하면 소리만 — 상자 창은 닫으며 채팅으로 알리고, 새 창은 열어 둔 채 창 안에 "알 수 없는 힘이 도구에 깃들었습니다...!"
     * (10-11 사용자: 이 채팅은 지우고 창의 결과 줄을 이 문구로 대체).
     */
    static EnchantManager.EnchantResult attempt(ServerPlayer player, EnchantManager manager) {
        return attempt(player, manager, player.getMainHandItem());
    }

    static EnchantManager.EnchantResult attempt(ServerPlayer player, EnchantManager manager, ItemStack tool) {

        EnchantManager.EnchantResult result = manager.attempt(player, tool);

        switch (result) {

            case SUCCESS -> Sounds.enchant(player);

            case NOT_A_TOOL -> tell(player,
                    "주손에 곡괭이, 검, 도끼, 괭이를 들어야 합니다.", ChatFormatting.RED);

            case NOT_ENOUGH_LEVELS -> tell(player,
                    "경험치 레벨이 부족합니다. (필요: " + EnchantManager.LEVEL_COST + ")",
                    ChatFormatting.RED);

            case NO_STONE -> tell(player, "강화석이 없습니다.", ChatFormatting.RED);

            case NOT_READY -> tell(player,
                    "마법부여를 준비하지 못했습니다. 관리자에게 문의해주세요.",
                    ChatFormatting.RED);
        }

        return result;
    }

    // =========================
    // 도감 — 어떤 인챈트가 있는지
    // =========================

    private static final class Catalog implements GuiPage {

        private final EnchantManager manager;

        private Catalog(EnchantManager manager) {
            this.manager = manager;
        }

        @Override
        public Component title() {
            return Component.literal("특별 인챈트 목록");
        }

        @Override
        public int rows() {
            return 3;
        }

        @Override
        public void build(ServerPlayer player, ChestGui gui) {

            ToolCategory[] categories = ToolCategory.values();
            int rod = ToolCategory.FISHING_ROD.ordinal();

            // 한 줄에 한 종류씩은 27칸에 안 들어가서, 종류별로 한 칸씩 묶어 보여준다 — 윗줄은 도구 넷 + 수선,
            // 가운데 줄은 낚싯대 + 방어구 넷(1.7.0)
            int[] top = ChestGui.centeredSlots(rod + 1, 0);
            int[] middle = ChestGui.centeredSlots(categories.length - rod, 1);

            for (int i = 0; i < categories.length; i++) {
                gui.set(i < rod ? top[i] : middle[i - rod], categoryIcon(categories[i]));
            }

            gui.set(top[rod], GuiItems.of(Items.EXPERIENCE_BOTTLE,
                    GuiItems.text("✦ " + SpecialEnchant.MENDING.displayName(),
                            ChatFormatting.LIGHT_PURPLE),
                    List.of(GuiItems.blank(),
                            GuiItems.gray(SpecialEnchant.MENDING.description()),
                            GuiItems.blank(),
                            GuiItems.gray("종류와 상관없이 낮은 확률로 붙습니다"))));

            gui.set(SLOT_CLOSE, GuiItems.of(Items.ARROW, GuiItems.gray("뒤로가기")));
        }

        private static ItemStack categoryIcon(ToolCategory category) {

            List<Component> lore = new ArrayList<>();

            lore.add(GuiItems.blank());

            for (SpecialEnchant enchant : SpecialEnchant.forCategory(category)) {
                lore.add(GuiItems.text("✦ " + enchant.displayName(),
                        ChatFormatting.LIGHT_PURPLE));
                lore.add(GuiItems.gray("  " + enchant.description()));
            }

            return GuiItems.of(iconItem(category),
                    GuiItems.text(category.displayName(), ChatFormatting.WHITE), lore);
        }

        private static net.minecraft.world.item.Item iconItem(ToolCategory category) {
            return switch (category) {
                case SWORD -> Items.IRON_SWORD;
                case PICKAXE -> Items.IRON_PICKAXE;
                case AXE -> Items.IRON_AXE;
                case HOE -> Items.IRON_HOE;
                case FISHING_ROD -> Items.FISHING_ROD;
                case HELMET -> Items.IRON_HELMET;
                case CHESTPLATE -> Items.IRON_CHESTPLATE;
                case LEGGINGS -> Items.IRON_LEGGINGS;
                case BOOTS -> Items.IRON_BOOTS;
            };
        }

        @Override
        public void onClick(ServerPlayer player, ChestGui gui, int slot, boolean rightClick) {

            if (slot == SLOT_CLOSE) {
                gui.setPage(new Main(manager));
            }
        }
    }
}
