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
import java.util.function.Consumer;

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
    private static final int SLOT_PASS = 26;
    // [삼시세퀘]까지 쌓인 날을 왼쪽 아래(18)에 두던 칸은 뺐다 — 상점 창 이름 꾸미기에 이미 있다(10-10 사용자)

    /** 시즌패스 창 열기. 퀘스트가 패스 점수의 대부분이라 여기서도 열게 했다. 없으면 단추를 안 놓는다. */
    private static Consumer<ServerPlayer> passOpener;

    public static void setPassOpener(Consumer<ServerPlayer> opener) {
        passOpener = opener;
    }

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

            if (passOpener != null) {
                gui.set(SLOT_PASS, GuiItems.of(Items.NETHER_STAR, GuiItems.text("시즌패스", ChatFormatting.GOLD),
                        List.of(GuiItems.blank(), GuiItems.gray("퀘스트를 끝내면 패스 점수가 쌓입니다"),
                                GuiItems.gray("쉬움 +10 · 보통 +20 · 어려움 +30"))));
            }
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
                        .append(Component.literal(quest.reward() + " 잎")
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
                case SLOT_PASS -> openPass(player);
                default -> {
                }
            }
        }
    }

    // =========================
    // 상세 — 수락 / 납품 / 보상 수령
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
                gui.set(SLOT_QUEST, questIcon(player, data, quest));
            }

            gui.set(SLOT_BOTTOM, GuiItems.of(Items.ARROW, GuiItems.gray("뒤로가기")));
        }

        private net.minecraft.world.item.ItemStack questIcon(ServerPlayer player, QuestData data, Quest quest) {

            List<Component> lore = new ArrayList<>();

            lore.add(GuiItems.blank());
            lore.add(GuiItems.gray("난이도: ").copy().append(GuiItems.text(
                    difficulty.displayName(), difficulty.color())));
            lore.add(GuiItems.blank());
            lore.add(GuiItems.gray(quest.type() == Quest.Type.DELIVER ? "낸 개수: " : "진행도: ").copy()
                    .append(Component.literal(data.progress(difficulty) + " / " + quest.amount())
                            .withStyle(ChatFormatting.WHITE)));

            if (quest.type() == Quest.Type.DELIVER) {
                lore.add(GuiItems.gray("가방에 있는 수: ").copy().append(Component
                        .literal(quests.countInBag(player, quest) + "개").withStyle(ChatFormatting.WHITE)));
            }

            lore.add(GuiItems.blank());
            lore.add(GuiItems.gray("목표: ").copy().append(Component
                    .literal(quest.target()).withStyle(ChatFormatting.WHITE)));
            lore.add(countingRule(quest.type()));
            lore.add(GuiItems.blank());
            lore.add(GuiItems.gray("보상: ").copy().append(Component
                    .literal(quest.reward() + " 잎").withStyle(ChatFormatting.YELLOW)));
            lore.add(GuiItems.blank());
            lore.add(data.state(difficulty) == QuestState.ACTIVE && quest.type() == Quest.Type.DELIVER
                    ? GuiItems.text("클릭하여 납품 (가방에서 가져갑니다)", ChatFormatting.GREEN)
                    : stateLine(data.state(difficulty)));

            return GuiItems.of(quest.icon(),
                    Component.literal(quest.title()).withStyle(ChatFormatting.WHITE),
                    lore);
        }

        /** 무엇을 해야 진행도가 오르는지 못박아둔다. */
        private static Component countingRule(Quest.Type type) {

            return switch (type) {
                case DELIVER -> GuiItems.gray("(모아 와서 여기서 누르면 낸 만큼 오릅니다)");
                case BREAK -> GuiItems.gray("(직접 캐야 인정됩니다 · 놓았던 블록은 제외)");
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

                case NONE -> {
                    if (accept(player, quests, difficulty)) {
                        gui.refresh();
                    }
                }

                case ACTIVE -> {
                    switch (deliver(player, quests, difficulty)) {
                        case PARTIAL -> gui.refresh();
                        case CLAIMED -> gui.setPage(new Main(quests));
                        case NOTHING -> {
                        }
                    }
                }

                case COMPLETABLE -> {
                    if (claim(player, quests, difficulty)) {
                        gui.setPage(new Main(quests));
                    }
                }

                case COMPLETED -> tell(player, "오늘 이미 완료한 난이도입니다.", ChatFormatting.RED);
            }
        }
    }

    // =========================
    // 수락 · 납품 · 보상 — 상자 창과 새 창({@link QuestWindow})이 같이 쓴다(안내·소리까지 같게)
    // =========================

    /** 시즌패스 창 열기. 연결이 안 됐으면 아무 일도 없다. */
    static void openPass(ServerPlayer player) {
        if (passOpener != null) {
            passOpener.accept(player);
        }
    }

    /** 수락. 됐으면 true. */
    static boolean accept(ServerPlayer player, QuestManager quests, Difficulty difficulty) {

        switch (quests.acceptQuest(player, difficulty)) {

            case SUCCESS -> {
                Sounds.select(player);
                tell(player, difficulty.displayName() + " 퀘스트를 수락했습니다.",
                        ChatFormatting.GREEN);
                return true;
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

        return false;
    }

    /** 납품 결과 — 낸 게 없음 · 일부 냄 · 다 채워 보상까지 받음. */
    enum Delivered { NOTHING, PARTIAL, CLAIMED }

    /** 납품 퀘스트면 가방에서 낸다. 다 채우면 바로 보상까지 받는다. */
    static Delivered deliver(ServerPlayer player, QuestManager quests, Difficulty difficulty) {

        Quest quest = quests.getQuest(quests.getData(player.getUUID()), difficulty);

        if (quest == null || quest.type() != Quest.Type.DELIVER) {
            tell(player, "이미 진행 중인 퀘스트입니다.", ChatFormatting.YELLOW);
            return Delivered.NOTHING;
        }

        int taken = quests.deliver(player, difficulty);

        if (taken == 0) {
            tell(player, "가방에 낼 물건이 없습니다. (" + quest.target() + ")", ChatFormatting.RED);
            return Delivered.NOTHING;
        }

        QuestData after = quests.getData(player.getUUID());

        if (after.state(difficulty) == QuestState.COMPLETABLE) {
            return claim(player, quests, difficulty) ? Delivered.CLAIMED : Delivered.PARTIAL;
        }

        Sounds.sell(player);
        player.sendSystemMessage(Component.literal("[퀘스트] ").withStyle(ChatFormatting.AQUA)
                .append(Component.literal(taken + "개를 냈습니다. ").withStyle(ChatFormatting.GREEN))
                .append(GuiItems.gray("(" + after.progress(difficulty) + " / " + quest.amount() + ")")));
        return Delivered.PARTIAL;
    }

    /** 보상 받기. 됐으면 true. */
    static boolean claim(ServerPlayer player, QuestManager quests, Difficulty difficulty) {

        Quest quest = quests.getQuest(quests.getData(player.getUUID()), difficulty);

        if (!quests.claimQuest(player, difficulty)) {
            tell(player, "보상을 받을 수 없는 상태입니다.", ChatFormatting.RED);
            return false;
        }

        player.sendSystemMessage(Component
                .literal("[퀘스트] ").withStyle(ChatFormatting.AQUA)
                .append(Component.literal("보상을 받았습니다! ").withStyle(ChatFormatting.GREEN))
                .append(Component.literal("+" + (quest == null ? 0 : quest.reward()) + " 잎")
                        .withStyle(ChatFormatting.YELLOW)));

        Sounds.achievement(player);

        if (quests.getData(player.getUUID()).allCompleted()) {
            tell(player, "오늘 퀘스트를 모두 완료했습니다. 내일 다시 오세요!",
                    ChatFormatting.GOLD);
        }

        return true;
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
