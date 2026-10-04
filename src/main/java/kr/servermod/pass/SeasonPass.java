package kr.servermod.pass;

import kr.servermod.enchant.ModItems;
import kr.servermod.name.NameColor;
import kr.servermod.quest.Difficulty;
import net.minecraft.world.item.Items;

import java.util.List;
import java.util.Map;

/**
 * 시즌패스 표 — 점수, 단계, 무료·유료 보상. 10-04 사용자와 정한 초안 그대로다.
 *
 * <p><b>점수</b>는 새 노가다를 만들지 않고 이미 하는 일에 붙였다. 출석 10, 퀘스트 쉬움 10 · 보통 20 ·
 * 어려움 30 — 하루 최대 70. 30단계 × 100점이라 매일 다 하면 6주, 주 5일이면 9주에 끝난다(시즌 10주).
 *
 * <p><b>무료 줄</b>은 모두가 받으니 코인·소모품도 괜찮다. 다 합쳐 약 7만 코인어치 — 시즌 수입
 * 목표(400만)의 2% 라 경제를 흔들지 않는다. <b>유료 줄</b>은 꾸미기 + 가벼운 편의(귀환 주문서)만.
 * 코인·경험치 병·강화 망치처럼 강화·경매 경쟁으로 이어지는 건 넣지 않는다 — 돈 받고 남보다 앞서게
 * 해 주면 마인크래프트 서버 규칙(EULA) 위반이다. 상점에서 코인으로 사는 꾸미기도 넣지 않는다
 * (그만큼 코인을 아껴 주는 셈이라 결국 코인을 주는 것과 같다).
 *
 * <p>{@link #SEASON} 이 DB 의 시즌 칸이다. 다음 시즌에 올리면 점수·받은 기록이 새로 시작한다.
 */
public final class SeasonPass {

    public static final int SEASON = 1;

    public static final int TIERS = 30;
    public static final int POINTS_PER_TIER = 100;
    public static final int MAX_POINTS = TIERS * POINTS_PER_TIER;

    public static final int ATTENDANCE_POINTS = 10;

    private static final PassReward COINS = new PassReward.Coins(5_000);
    private static final PassReward EXP = new PassReward.Give(ModItems.EXP_BOTTLE, 1);
    private static final PassReward SCROLL = new PassReward.Give(ModItems.RETURN_SCROLL, 1);
    private static final PassReward SCROLLS = new PassReward.Give(ModItems.RETURN_SCROLL, 2);

    /** 짝수 단계마다 하나. */
    private static final Map<Integer, PassReward> FREE = Map.ofEntries(
            Map.entry(2, COINS), Map.entry(4, EXP), Map.entry(6, COINS), Map.entry(8, SCROLL),
            Map.entry(10, COINS), Map.entry(12, EXP), Map.entry(14, COINS), Map.entry(16, SCROLL),
            Map.entry(18, COINS), Map.entry(20, EXP), Map.entry(22, COINS), Map.entry(24, SCROLL),
            Map.entry(26, COINS), Map.entry(28, new PassReward.Give(ModItems.REINFORCE_HAMMER, 1)),
            Map.entry(30, new PassReward.TitleReward("pioneer")));

    private static PassReward footstep() {
        return new PassReward.Soon("한정 발자국 (준비 중)", Items.LEATHER_BOOTS);
    }

    private static PassReward pinwheel() {
        return new PassReward.Soon("한정 바람개비 (준비 중)", ModItems.PINWHEEL_RAINBOW);
    }

    private static PassReward hat() {
        return new PassReward.Soon("한정 모자 (준비 중)", ModItems.CROWN);
    }

    private static PassReward wand() {
        return new PassReward.Soon("한정 폭죽 지팡이 (준비 중)", ModItems.FIREWORK_WAND);
    }

    /** 1단계부터 30단계까지 하나씩. 좋은 것이 몰리지 않게 섞었다. */
    private static final List<PassReward> PAID = List.of(
            SCROLLS,                                         // 1
            footstep(),                                      // 2
            new PassReward.TitleReward("vanguard"),          // 3
            pinwheel(),                                      // 4
            SCROLLS,                                         // 5
            new PassReward.ColorReward(NameColor.SUNSET),    // 6
            wand(),                                          // 7
            footstep(),                                      // 8
            SCROLLS,                                         // 9
            hat(),                                           // 10
            pinwheel(),                                      // 11
            new PassReward.TitleReward("stargazer"),         // 12
            SCROLLS,                                         // 13
            footstep(),                                      // 14
            pinwheel(),                                      // 15
            SCROLLS,                                         // 16
            new PassReward.TitleReward("dawn"),              // 17
            hat(),                                           // 18
            footstep(),                                      // 19
            new PassReward.ColorReward(NameColor.AURORA),    // 20
            SCROLLS,                                         // 21
            pinwheel(),                                      // 22
            wand(),                                          // 23
            new PassReward.TitleReward("voyager"),           // 24
            SCROLLS,                                         // 25
            footstep(),                                      // 26
            pinwheel(),                                      // 27
            SCROLLS,                                         // 28
            hat(),                                           // 29
            new PassReward.TitleReward("legend"));           // 30

    private SeasonPass() {
    }

    /** 이 단계의 무료 보상. 홀수 단계는 없다(null). */
    public static PassReward free(int tier) {
        return FREE.get(tier);
    }

    public static PassReward paid(int tier) {
        return PAID.get(tier - 1);
    }

    /** 점수로 닿은 단계. 0 이면 아직 1단계 전. */
    public static int tierOf(int points) {
        return Math.min(TIERS, points / POINTS_PER_TIER);
    }

    public static int questPoints(Difficulty difficulty) {
        return switch (difficulty) {
            case EASY -> 10;
            case NORMAL -> 20;
            case HARD -> 30;
        };
    }
}
