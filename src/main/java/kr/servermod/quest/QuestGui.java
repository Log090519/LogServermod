package kr.servermod.quest;

import kr.servermod.gui.ChestGui;
import kr.servermod.gui.GuiItems;
import kr.servermod.gui.GuiPage;
import kr.servermod.gui.Sounds;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;

/**
 * 퀘스트 화면. 레거시 QuestGUI 배치(3줄, 난이도 10/13/16)를 그대로 옮겼다.
 *
 * 레거시가 창 제목 문자열로 어느 난이도를 보고 있는지 판별하던 것은 화면 객체가 난이도를
 * 들고 있는 것으로 대체했다.
 */
public final class QuestGui {

    private static final int SLOT_EASY = 10;
    private static final int SLOT_NORMAL = 13;
    private static final int SLOT_HARD = 16;
    private static final int SLOT_BOTTOM = 22;

    /** 상세 화면에서 퀘스트가 놓이는 칸. */
    private static final int SLOT_QUEST = 13;

    private QuestGui() {
    }

    public static void open(ServerPlayer player, QuestManager quests) {
        ChestGui.open(player, new Main(quests));
    }

    private static void tell(ServerPlayer player, String message, ChatFormatting color) {
        player.sendSystemMessage(Component.literal(message).withStyle(color));
        Sounds.forMessage(player, color);
    }

    // =========================
    // 메인 — 난이도 선택
    // =========================

    private static final class Main implements GuiPage {

        private final QuestManager quests;

        private Main(QuestManager quests) {
            this.quests = quests;
        }

        @Override
        public Component title() {
            return Component.literal("퀘스트");
        }

        @Override
        public void build(ServerPlayer player, ChestGui gui) {

            QuestData data = quests.getData(player.getUUID());

            gui.set(SLOT_EASY, difficultyIcon(data, Difficulty.EASY));
            gui.set(SLOT_NORMAL, difficultyIcon(data, Difficulty.NORMAL));
            gui.set(SLOT_HARD, difficultyIcon(data, Difficulty.HARD));

            gui.set(SLOT_BOTTOM, GuiItems.of(Items.BARRIER,
                    GuiItems.text("닫기", ChatFormatting.RED)));
        }

        private net.minecraft.world.item.ItemStack difficultyIcon(
                QuestData data, Difficulty difficulty) {

            QuestState state = data.state(difficulty);
            Quest quest = quests.getQuest(data, difficulty);

            Component name = state == QuestState.COMPLETED
                    ? GuiItems.gray(difficulty.displayName() + " 퀘스트").copy()
                            .append(GuiItems.text(" ✔", ChatFormatting.GREEN))
                    : GuiItems.text(difficulty.displayName() + " 퀘스트", difficulty.color());

            List<Component> lore = new ArrayList<>();

            lore.add(GuiItems.blank());

            if (quest == null) {
                lore.add(GuiItems.gray("오늘 배정된 퀘스트가 없습니다"));
            } else {
                lore.add(GuiItems.gray("오늘의 퀘스트: ").copy()
                        .append(Component.literal(quest.title()).withStyle(ChatFormatting.WHITE)));
                lore.add(GuiItems.gray("보상: ").copy()
                        .append(Component.literal(quest.reward() + " 코인")
                                .withStyle(ChatFormatting.YELLOW)));
            }

            lore.add(GuiItems.blank());
            lore.add(stateLine(state));

            return GuiItems.of(Items.DYE.pick(dyeOf(difficulty)), name, lore);
        }

        @Override
        public void onClick(ServerPlayer player, ChestGui gui, int slot, boolean rightClick) {

            switch (slot) {
                case SLOT_EASY -> gui.setPage(new Detail(quests, Difficulty.EASY));
                case SLOT_NORMAL -> gui.setPage(new Detail(quests, Difficulty.NORMAL));
                case SLOT_HARD -> gui.setPage(new Detail(quests, Difficulty.HARD));
                case SLOT_BOTTOM -> player.closeContainer();
                default -> {
                }
            }
        }
    }

    // =========================
    // 상세 — 수락 / 보상 수령
    // =========================

    private static final class Detail implements GuiPage {

        private final QuestManager quests;
        private final Difficulty difficulty;

        private Detail(QuestManager quests, Difficulty difficulty) {
            this.quests = quests;
            this.difficulty = difficulty;
        }

        @Override
        public Component title() {
            return Component.literal("퀘스트 - " + difficulty.displayName());
        }

        @Override
        public void build(ServerPlayer player, ChestGui gui) {

            QuestData data = quests.getData(player.getUUID());
            Quest quest = quests.getQuest(data, difficulty);

            if (quest == null) {
                gui.set(SLOT_QUEST, GuiItems.of(Items.BARRIER,
                        GuiItems.gray("오늘 배정된 퀘스트가 없습니다"),
                        List.of(GuiItems.blank(),
                                GuiItems.gray("설정에 이 난이도의 퀘스트가 없을 수 있습니다"))));
            } else {
                gui.set(SLOT_QUEST, questIcon(data, quest));
            }

            gui.set(SLOT_BOTTOM, GuiItems.of(Items.ARROW, GuiItems.gray("뒤로가기")));
        }

        private net.minecraft.world.item.ItemStack questIcon(QuestData data, Quest quest) {

            List<Component> lore = new ArrayList<>();

            lore.add(GuiItems.blank());
            lore.add(GuiItems.gray("난이도: ").copy().append(GuiItems.text(
                    difficulty.displayName(), difficulty.color())));
            lore.add(GuiItems.blank());
            lore.add(GuiItems.gray("진행도: ").copy().append(Component
                    .literal(data.progress(difficulty) + " / " + quest.amount())
                    .withStyle(ChatFormatting.WHITE)));
            lore.add(GuiItems.blank());
            lore.add(GuiItems.gray("목표: ").copy().append(Component
                    .literal(quest.target()).withStyle(ChatFormatting.WHITE)));
            lore.add(countingRule(quest.type()));
            lore.add(GuiItems.blank());
            lore.add(GuiItems.gray("보상: ").copy().append(Component
                    .literal(quest.reward() + " 코인").withStyle(ChatFormatting.YELLOW)));
            lore.add(GuiItems.blank());
            lore.add(stateLine(data.state(difficulty)));

            return GuiItems.of(quest.icon(),
                    Component.literal(quest.title()).withStyle(ChatFormatting.WHITE),
                    lore);
        }

        /**
         * 무엇을 해야 진행도가 오르는지 못박아둔다.
         *
         * "수집"이 상자에서 꺼내거나 크리에이티브로 집는 것도 되는 줄 알기 쉬운데,
         * 땅에 떨어진 것을 주울 때만 잡힌다 (레거시도 마찬가지였다).
         */
        private static Component countingRule(Quest.Type type) {

            return switch (type) {
                case COLLECT -> GuiItems.gray("(땅에 떨어진 것을 주워야 인정됩니다)");
                case BREAK -> GuiItems.gray("(직접 부숴야 인정됩니다)");
                case KILL -> GuiItems.gray("(직접 처치해야 인정됩니다)");
            };
        }

        @Override
        public void onClick(ServerPlayer player, ChestGui gui, int slot, boolean rightClick) {

            if (slot == SLOT_BOTTOM) {
                gui.setPage(new Main(quests));
                return;
            }

            if (slot != SLOT_QUEST) {
                return;
            }

            QuestData data = quests.getData(player.getUUID());

            switch (data.state(difficulty)) {

                case NONE -> accept(player, gui);

                case ACTIVE -> tell(player, "이미 진행 중인 퀘스트입니다.", ChatFormatting.YELLOW);

                case COMPLETABLE -> claim(player, gui);

                case COMPLETED -> tell(player, "오늘 이미 완료한 난이도입니다.", ChatFormatting.RED);
            }
        }

        private void accept(ServerPlayer player, ChestGui gui) {

            switch (quests.acceptQuest(player, difficulty)) {

                case SUCCESS -> {
                    Sounds.select(player);
                    tell(player, difficulty.displayName() + " 퀘스트를 수락했습니다.",
                            ChatFormatting.GREEN);
                    gui.refresh();
                }

                case ALREADY_COMPLETED -> tell(player,
                        "오늘 이미 완료한 난이도입니다.", ChatFormatting.RED);

                case ALREADY_TAKEN -> tell(player,
                        "이미 진행 중이거나 완료한 퀘스트입니다.", ChatFormatting.RED);

                case LIMIT_REACHED -> tell(player,
                        "오늘 수락할 수 있는 퀘스트를 모두 수락했습니다.", ChatFormatting.RED);

                case OTHER_ACTIVE -> tell(player,
                        "이미 진행 중인 퀘스트가 있습니다. 먼저 완료해주세요.", ChatFormatting.RED);

                case NO_QUEST -> tell(player,
                        "오늘 배정된 퀘스트가 없습니다.", ChatFormatting.RED);
            }
        }

        private void claim(ServerPlayer player, ChestGui gui) {

            Quest quest = quests.getQuest(quests.getData(player.getUUID()), difficulty);

            if (!quests.claimQuest(player, difficulty)) {
                tell(player, "보상을 받을 수 없는 상태입니다.", ChatFormatting.RED);
                return;
            }

            player.sendSystemMessage(Component
                    .literal("[퀘스트] ").withStyle(ChatFormatting.AQUA)
                    .append(Component.literal("보상을 받았습니다! ").withStyle(ChatFormatting.GREEN))
                    .append(Component.literal("+" + (quest == null ? 0 : quest.reward()) + " 코인")
                            .withStyle(ChatFormatting.YELLOW)));

            Sounds.achievement(player);

            if (quests.getData(player.getUUID()).allCompleted()) {
                tell(player, "오늘 퀘스트를 모두 완료했습니다. 내일 다시 오세요!",
                        ChatFormatting.GOLD);
            }

            gui.setPage(new Main(quests));
        }
    }

    // =========================
    // 공통
    // =========================

    private static Component stateLine(QuestState state) {

        return switch (state) {
            case NONE -> GuiItems.text("클릭하여 수락", ChatFormatting.GREEN);
            case ACTIVE -> GuiItems.text("진행 중", ChatFormatting.YELLOW);
            case COMPLETABLE -> GuiItems.text("✔ 완료 - 클릭하여 보상 수령", ChatFormatting.GREEN);
            case COMPLETED -> GuiItems.gray("✔ 오늘 이미 완료함");
        };
    }

    private static DyeColor dyeOf(Difficulty difficulty) {

        return switch (difficulty) {
            case EASY -> DyeColor.LIME;
            case NORMAL -> DyeColor.YELLOW;
            case HARD -> DyeColor.RED;
        };
    }
}
