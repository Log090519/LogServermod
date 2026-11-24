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
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;

/**
 * 시즌패스 창. 한 쪽에 아홉 단계씩, 네 쪽.
 *
 * <pre>
 *   [            내 점수 · 단계             ]   ← 4번 칸
 *   [ 1단계  2단계  …                9단계 ]   ← 닿은 단계는 연두, 다음 단계는 노랑
 *   [   -    코인   …   (무료 줄)          ]
 *   [ 주문서 발자국 …   (유료 줄)          ]
 *
 *   [ ◀            모두 받기  닫기       ▶ ]
 * </pre>
 *
 * <p>받을 수 있는 칸은 반짝인다. 처음 열면 받을 게 남은 가장 앞 쪽, 없으면 지금 단계가 있는 쪽을 보여 준다.
 */
public final class SeasonPassGui implements GuiPage {

    private static final int ROWS = 6;
    private static final int PER_PAGE = 9;
    private static final int PAGES = (SeasonPass.TIERS + PER_PAGE - 1) / PER_PAGE;

    private static final int SLOT_STATUS = 4;
    private static final int ROW_TIER = 9;
    private static final int ROW_FREE = 18;
    private static final int ROW_PAID = 27;
    private static final int SLOT_PREV = 45;
    private static final int SLOT_COSMETICS = 46;
    private static final int SLOT_CLAIM_ALL = 48;
    private static final int SLOT_CLOSE = 50;
    private static final int SLOT_NEXT = 53;

    private final SeasonPassManager pass;
    private int page;

    private SeasonPassGui(SeasonPassManager pass, int page) {
        this.pass = pass;
        this.page = page;
    }

    /** 상자 창. 우리 모드가 있는 사람은 새 창({@link SeasonPassWindow})이 먼저 열린다 — 이건 시험·예비용. */
    public static void open(ServerPlayer player, SeasonPassManager pass) {
        ChestGui.open(player, new SeasonPassGui(pass, firstPage(player, pass)));
    }

    private static int firstPage(ServerPlayer player, SeasonPassManager pass) {

        for (int tier = 1; tier <= pass.tier(player); tier++) {
            for (SeasonPassManager.Track track : SeasonPassManager.Track.values()) {
                if (pass.canClaim(player, tier, track) == SeasonPassManager.ClaimResult.SUCCESS) {
                    return (tier - 1) / PER_PAGE;
                }
            }
        }

        return Math.min(PAGES - 1, pass.tier(player) / PER_PAGE);
    }

    @Override
    public Component title() {
        return Component.literal("시즌패스 (" + (page + 1) + "/" + PAGES + ")");
    }

    @Override
    public int rows() {
        return ROWS;
    }

    @Override
    public void build(ServerPlayer player, ChestGui gui) {

        gui.set(SLOT_STATUS, status(player));

        for (int column = 0; column < PER_PAGE; column++) {

            int tier = page * PER_PAGE + column + 1;

            if (tier > SeasonPass.TIERS) {
                break;
            }

            gui.set(ROW_TIER + column, tierMarker(player, tier));
            gui.set(ROW_FREE + column, rewardIcon(player, tier, SeasonPassManager.Track.FREE));
            gui.set(ROW_PAID + column, rewardIcon(player, tier, SeasonPassManager.Track.PAID));
        }

        if (page > 0) {
            gui.set(SLOT_PREV, GuiItems.of(Items.ARROW, GuiItems.gray("이전 쪽")));
        }

        if (page < PAGES - 1) {
            gui.set(SLOT_NEXT, GuiItems.of(Items.ARROW, GuiItems.gray("다음 쪽")));
        }

        int claimable = pass.claimable(player);

        gui.set(SLOT_CLAIM_ALL, claimable > 0
                ? glint(GuiItems.of(Items.CHEST, GuiItems.text("모두 받기 (" + claimable + "개)", ChatFormatting.GREEN)))
                : GuiItems.of(Items.CHEST, GuiItems.gray("받을 보상이 없습니다")));

        gui.set(SLOT_CLOSE, GuiItems.of(Items.BARRIER, GuiItems.text("닫기", ChatFormatting.RED)));

        gui.set(SLOT_COSMETICS, GuiItems.of(Items.SNOWBALL, GuiItems.text("겨울 꾸미기", ChatFormatting.AQUA),
                List.of(GuiItems.blank(), GuiItems.gray("유료 줄에서 받은 오라 · 입장 연출 · 겉날개 스킨을"),
                        GuiItems.gray("켜고 끕니다 (발도장은 발자국 창에서)"))));
    }

    private ItemStack status(ServerPlayer player) {

        int points = pass.points(player);
        int tier = pass.tier(player);

        List<Component> lore = new ArrayList<>();
        lore.add(GuiItems.blank());
        lore.add(GuiItems.gray("단계: ").copy().append(Component.literal(tier + " / " + SeasonPass.TIERS)
                .withStyle(ChatFormatting.WHITE)));

        if (tier < SeasonPass.TIERS) {
            int into = points - tier * SeasonPass.POINTS_PER_TIER;
            lore.add(GuiItems.gray("다음 단계까지: ").copy().append(Component.literal(
                    into + " / " + SeasonPass.POINTS_PER_TIER + "점").withStyle(ChatFormatting.WHITE)));
        } else {
            lore.add(GuiItems.text("완주했습니다!", ChatFormatting.GOLD));
        }

        lore.add(GuiItems.gray("유료 줄: ").copy().append(pass.premium(player)
                ? GuiItems.text("열림", ChatFormatting.GREEN)
                : GuiItems.text("잠김 — 구매하면 열립니다", ChatFormatting.RED)));
        lore.add(GuiItems.blank());
        lore.add(GuiItems.gray("점수 획득 방법"));
        lore.add(GuiItems.gray(" 출석(하루 첫 접속) +" + SeasonPass.ATTENDANCE_POINTS));
        lore.add(GuiItems.gray(" 퀘스트 쉬움 +10 · 보통 +20 · 어려움 +30"));
        lore.add(GuiItems.gray(" 오늘 퀘스트 셋 다 끝내면 +" + SeasonPass.FULL_DAY_POINTS + " 더"));
        lore.add(GuiItems.gray(" 플레이 1시간마다 +" + SeasonPass.PLAY_POINTS));
        // 1분이 안 남았어도 "0분" 대신 1분으로
        lore.add(GuiItems.text("   다음까지 " + Math.max(1, (pass.playSecondsLeft(player) + 59) / 60) + "분",
                ChatFormatting.WHITE));
        lore.add(GuiItems.gray("   가만히 " + SeasonPass.IDLE_SECONDS / 60 + "분이 지나면 멈춥니다"));
        lore.add(GuiItems.gray(" 발전 과제 일반 +5 · 목표 +10 · 도전 +20"));
        lore.add(GuiItems.gray(" 선장 배 승선 +" + SeasonPass.VOYAGE_POINTS));
        lore.add(GuiItems.gray(" 설산 원정 한 장 끝 +" + SeasonPass.CHAPTER_POINTS));
        lore.add(GuiItems.gray(" 대결장 결투 승리 +" + SeasonPass.DUEL_POINTS));
        lore.add(GuiItems.gray(" 떠돌이 상인의 부탁 +" + SeasonPass.EVENT_POINTS));
        lore.add(GuiItems.blank());
        lore.add(GuiItems.gray("둘째 줄은 무료, 셋째 줄은 유료 보상입니다"));

        return GuiItems.of(Items.NETHER_STAR, GuiItems.text("시즌패스 · " + points + "점", ChatFormatting.GOLD), lore);
    }

    private ItemStack tierMarker(ServerPlayer player, int tier) {

        int reached = pass.tier(player);
        DyeColor color = tier <= reached ? DyeColor.LIME : tier == reached + 1 ? DyeColor.YELLOW : DyeColor.GRAY;

        return GuiItems.of(Items.STAINED_GLASS_PANE.pick(color),
                GuiItems.text(tier + "단계", tier <= reached ? ChatFormatting.GREEN : ChatFormatting.GRAY),
                List.of(GuiItems.gray(tier * SeasonPass.POINTS_PER_TIER + "점에서 열림")));
    }

    private ItemStack rewardIcon(ServerPlayer player, int tier, SeasonPassManager.Track track) {

        PassReward reward = SeasonPassManager.reward(tier, track);

        if (reward == null) {
            return ItemStack.EMPTY;
        }

        List<Component> lore = new ArrayList<>();
        lore.add(GuiItems.gray((track == SeasonPassManager.Track.FREE ? "무료" : "유료") + " 줄 · " + tier + "단계"));
        lore.add(GuiItems.blank());

        SeasonPassManager.ClaimResult state = pass.canClaim(player, tier, track);

        lore.add(switch (state) {
            case SUCCESS -> GuiItems.text("클릭해서 받기", ChatFormatting.GREEN);
            case ALREADY -> GuiItems.gray("✔ 받음");
            case NOT_REACHED -> GuiItems.gray(tier + "단계에 닿으면 받을 수 있습니다");
            case NEED_PREMIUM -> GuiItems.text("유료 줄 — 구매하면 열립니다", ChatFormatting.RED);
            case NOT_READY -> GuiItems.text("다음 패치에서 받을 수 있습니다", ChatFormatting.LIGHT_PURPLE);
            case NO_REWARD, FAILED -> GuiItems.blank();
        });

        ItemStack icon = GuiItems.icon(reward.icon(), reward.label(), lore);

        return state == SeasonPassManager.ClaimResult.SUCCESS ? glint(icon) : icon;
    }

    private static ItemStack glint(ItemStack stack) {
        stack.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
        return stack;
    }

    @Override
    public void onClick(ServerPlayer player, ChestGui gui, int slot, boolean rightClick) {

        if (slot == SLOT_PREV && page > 0) {
            page--;
            gui.setPage(this);
            return;
        }

        if (slot == SLOT_NEXT && page < PAGES - 1) {
            page++;
            gui.setPage(this);
            return;
        }

        if (slot == SLOT_CLOSE) {
            player.closeContainer();
            return;
        }

        if (slot == SLOT_COSMETICS) {
            gui.setPage(new WinterCosmeticsGui(pass.cosmetics(), this));
            return;
        }

        if (slot == SLOT_CLAIM_ALL) {
            claimAll(player, pass);
            gui.refresh();
            return;
        }

        SeasonPassManager.Track track = slot >= ROW_FREE && slot < ROW_FREE + PER_PAGE ? SeasonPassManager.Track.FREE
                : slot >= ROW_PAID && slot < ROW_PAID + PER_PAGE ? SeasonPassManager.Track.PAID
                : null;

        if (track == null) {
            return;
        }

        int tier = page * PER_PAGE + (slot - (track == SeasonPassManager.Track.FREE ? ROW_FREE : ROW_PAID)) + 1;

        if (tier > SeasonPass.TIERS || SeasonPassManager.reward(tier, track) == null) {
            return;
        }

        claim(player, pass, tier, track);
        gui.refresh();
    }

    /**
     * 가방이 따로 노는 곳에선 못 받는다 — 받은 물건이 그 가방에 들어가 본 월드로 못 가지고 나온다(받은 기록만 남고 잃는다).
     * 부지(1.5.0) 는 전부터, 튜토리얼 무대 · 원정 · 대결장은 1.6.0 점검에서 더함(상자 창 길은 무대를 안 막았다). 막았으면 true.
     */
    static boolean blockedHere(ServerPlayer player) {
        String where = kr.servermod.plot.PlotManager.busy(player) ? "부지에서는"
                : kr.servermod.tutorial.TutorialRun.inStage(player) ? "튜토리얼 중에는"
                : kr.servermod.story.StoryMode.active(player) ? "원정 중에는"
                : kr.servermod.pvp.PvpArena.inWorld(player.level()) ? "대결장에서는" : null;
        if (where == null) {
            return false;
        }
        player.sendSystemMessage(net.minecraft.network.chat.Component.literal(where + " 보상을 받을 수 없습니다 — 본 월드에서 받아 주세요")
                .withStyle(net.minecraft.ChatFormatting.RED));
        Sounds.deny(player);
        return true;
    }

    /** 한 칸 받기 — 상자 창과 새 창({@link SeasonPassWindow})이 같이 쓴다(안내·소리까지 같게). */
    static void claim(ServerPlayer player, SeasonPassManager pass, int tier, SeasonPassManager.Track track) {

        if (blockedHere(player)) {
            return;
        }

        SeasonPassManager.ClaimResult result = pass.claim(player, tier, track);

        switch (result) {
            case SUCCESS -> {
                Sounds.buy(player);
                player.sendSystemMessage(GuiItems.text("[시즌패스] " + tier + "단계 보상: ", ChatFormatting.GREEN)
                        .copy().append(SeasonPassManager.reward(tier, track).label()));
            }
            case NEED_PREMIUM -> deny(player, "유료 줄은 구매하면 열립니다.");
            case NOT_REACHED -> deny(player, tier + "단계에 아직 닿지 않았습니다.");
            case NOT_READY -> deny(player, "아직 준비 중인 보상입니다. 다음 패치에서 받을 수 있습니다.");
            case FAILED -> deny(player, "보상을 받지 못했습니다. 잠시 뒤 다시 눌러 주세요.");
            case ALREADY, NO_REWARD -> {
            }
        }
    }

    /** 모두 받기 — 상자 창과 새 창이 같이 쓴다. */
    static void claimAll(ServerPlayer player, SeasonPassManager pass) {

        if (blockedHere(player)) {
            return;
        }

        int count = pass.claimAll(player);

        if (count > 0) {
            Sounds.achievement(player);
            player.sendSystemMessage(GuiItems.text("[시즌패스] 보상 " + count + "개를 받았습니다.", ChatFormatting.GREEN));
        } else {
            Sounds.deny(player);
        }
    }

    private static void deny(ServerPlayer player, String message) {
        player.sendSystemMessage(GuiItems.text(message, ChatFormatting.RED));
        Sounds.deny(player);
    }
}
