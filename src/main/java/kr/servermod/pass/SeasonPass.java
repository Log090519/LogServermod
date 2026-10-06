package kr.servermod.pass;

import kr.servermod.enchant.ModItems;
import kr.servermod.name.NameColor;
import kr.servermod.quest.Difficulty;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

import java.util.List;
import java.util.Map;

/**
 * 시즌패스 표 — 점수, 단계, 무료·유료 보상. 10-04 사용자와 정한 초안 그대로다.
 *
 * <p><b>점수</b>는 새 노가다를 만들지 않고 이미 하는 일에 붙였다. 출석 10, 퀘스트 쉬움 10 · 보통 20 ·
 * 어려움 30, 플레이 1시간마다 10(10-06 사용자 아이디어, 하루 제한 없음 — 처음엔 하루 2번이었는데 사용자가
 * "제한 둘 이유 없다"). 30단계 × 100점이라 매일 출석·퀘스트를 다 하고 2시간 놀면(하루 90) 약 5주(34일)에 끝난다
 * (시즌 10주). 퀘스트를 안 하는 사람도 출석 + 2시간이면 하루 30점이라 주 5일로 절반(15단계)까지는 간다.
 * 잠수로 시간만 채우는 건 {@link #IDLE_SECONDS} 가 막는다.
 *
 * <p><b>무료 줄</b>은 모두가 받으니 코인·소모품도 괜찮다. 다 합쳐 약 7만 코인어치 — 시즌 수입
 * 목표(400만)의 2% 라 경제를 흔들지 않는다. <b>유료 줄</b>은 전부 <b>유료 전용 꾸미기</b> — 상점 물건도,
 * 상점 꾸미기 색만 바꾼 것도 넣지 않는다(10-04 사용자: "재활용하면 값어치가 떨어진다"). 시즌 1 은 겨울
 * 테마(11월 말~2월 초). 코인·경험치 병처럼 강화·경매 경쟁으로 이어지는 건 당연히 없다 — 돈 받고
 * 남보다 앞서게 해 주면 마인크래프트 서버 규칙(EULA) 위반이다.
 *
 * <p>{@link #SEASON} 이 DB 의 시즌 칸이다. 다음 시즌에 올리면 점수·받은 기록이 새로 시작한다.
 */
public final class SeasonPass {

    public static final int SEASON = 1;

    public static final int TIERS = 30;
    public static final int POINTS_PER_TIER = 100;
    public static final int MAX_POINTS = TIERS * POINTS_PER_TIER;

    public static final int ATTENDANCE_POINTS = 10;

    /** 떠돌이 상인의 부탁을 들어주면(이벤트 한 번에 한 사람 한 번) — 어려움 퀘스트와 같다. */
    public static final int EVENT_POINTS = 30;

    /** 움직이며 논 시간 {@link #PLAY_SECONDS} 마다. */
    public static final int PLAY_POINTS = 10;
    public static final int PLAY_SECONDS = 3600;

    /**
     * 시선도 키 입력도 그대로인 채 이만큼 지나면 잠수로 보고 플레이 시간을 멈춘다. 물길·광산 수레에 실려
     * 가는 것은 위치만 바뀌어서 잠수다 — 바닐라 {@code getLastActionTime} 은 위치가 바뀌어도 활동으로 쳐서 안 쓴다.
     */
    public static final int IDLE_SECONDS = 180;

    private static final PassReward COINS = new PassReward.Coins(5_000);
    private static final PassReward EXP = new PassReward.Give(ModItems.EXP_BOTTLE, 1);
    private static final PassReward SCROLL = new PassReward.Give(ModItems.RETURN_SCROLL, 1);

    /** 짝수 단계마다 하나. */
    private static final Map<Integer, PassReward> FREE = Map.ofEntries(
            Map.entry(2, COINS), Map.entry(4, EXP), Map.entry(6, COINS), Map.entry(8, SCROLL),
            Map.entry(10, COINS), Map.entry(12, EXP), Map.entry(14, COINS), Map.entry(16, SCROLL),
            Map.entry(18, COINS), Map.entry(20, EXP), Map.entry(22, COINS), Map.entry(24, SCROLL),
            Map.entry(26, COINS), Map.entry(28, new PassReward.Give(ModItems.REINFORCE_HAMMER, 1)),
            Map.entry(30, new PassReward.TitleReward("pioneer")));

    private static PassReward step(WinterFootstep effect) {
        return new PassReward.Effect(WinterCosmetics.Kind.FOOTSTEP, effect.id());
    }

    private static PassReward aura(WinterAura effect) {
        return new PassReward.Effect(WinterCosmetics.Kind.AURA, effect.id());
    }

    private static PassReward entrance(WinterEntrance effect) {
        return new PassReward.Effect(WinterCosmetics.Kind.ENTRANCE, effect.id());
    }

    private static PassReward wings(WinterWings effect) {
        return new PassReward.Effect(WinterCosmetics.Kind.WINGS, effect.id());
    }

    private static PassReward held(WinterHeld held) {
        return new PassReward.Effect(WinterCosmetics.Kind.HELD, held.id());
    }

    private static PassReward soon(String name, Item icon) {
        return new PassReward.Soon(name + " (준비 중)", icon);
    }

    /**
     * 1단계부터 30단계까지 하나씩. 종류가 몰리지 않게 섞었다 — 칭호 5 · 이름 색 2 · 발도장 4 · 오라 4 ·
     * 입장 연출 4 · 등 날개 4 · 손에 드는 것 3 · 머리 장식 4.
     *
     * <p>등 날개는 10-05 에 들어왔다. 자리는 손에 드는 것(5 → 3: 오로라 지팡이는 오로라 재탕이라, 겨울 등불)과
     * 머리 장식(6 → 4: 귀마개, 눈사람 모자)에서 둘씩 뺐다(사용자 선택). 손에 드는 것은 같은 날 채웠고
     * (눈보라 지팡이 → 눈사람 지팡이, {@link WinterHeld} 주석), 머리 장식은 그림을 그려 다음 패치에 채운다.
     */
    private static final List<PassReward> PAID = List.of(
            step(WinterFootstep.SNOW_BOOT),                        // 1
            held(WinterHeld.CANDY_CANE),                           // 2
            new PassReward.TitleReward("vanguard"),                // 3
            aura(WinterAura.SNOW_CLOUD),                           // 4
            soon("산타 모자", Items.WOOL.pick(DyeColor.RED)),         // 5
            new PassReward.ColorReward(NameColor.SUNSET),          // 6
            entrance(WinterEntrance.BLIZZARD),                     // 7
            step(WinterFootstep.FOX_PAW),                          // 8
            held(WinterHeld.SNOWFLAKE_PINWHEEL),                   // 9
            wings(WinterWings.FROST),                              // 10
            aura(WinterAura.STAR_RING),                            // 11
            new PassReward.TitleReward("stargazer"),               // 12
            entrance(WinterEntrance.SLEIGH_BELLS),                 // 13
            soon("방울 털모자", Items.WOOL.pick(DyeColor.WHITE)),     // 14
            held(WinterHeld.SNOWMAN_WAND),                         // 15
            step(WinterFootstep.PENGUIN),                          // 16
            new PassReward.TitleReward("dawn"),                    // 17
            aura(WinterAura.SNOW_SWIRL),                           // 18
            soon("루돌프 머리띠", Items.DEAD_BUSH),                   // 19
            new PassReward.ColorReward(NameColor.AURORA),          // 20
            entrance(WinterEntrance.AURORA),                       // 21
            wings(WinterWings.OWL),                                // 22
            step(WinterFootstep.REINDEER),                         // 23
            new PassReward.TitleReward("voyager"),                 // 24
            wings(WinterWings.ICE),                                // 25
            aura(WinterAura.AURORA_BAND),                          // 26
            wings(WinterWings.NIGHT_SKY),                          // 27
            entrance(WinterEntrance.SHOOTING_STAR),                // 28
            soon("눈꽃 왕관", Items.DIAMOND),                         // 29
            new PassReward.TitleReward("legend"));                 // 30

    private SeasonPass() {
    }

    /** 이 단계의 무료 보상. 홀수 단계는 없다(null). */
    public static PassReward free(int tier) {
        return FREE.get(tier);
    }

    public static PassReward paid(int tier) {
        return PAID.get(tier - 1);
    }

    /** 이 겨울 꾸미기를 주는 유료 단계. 없으면 0. */
    public static int tierOf(WinterCosmetics.Kind kind, WinterCosmetic cosmetic) {

        for (int i = 0; i < PAID.size(); i++) {
            if (PAID.get(i) instanceof PassReward.Effect effect && effect.kind() == kind
                    && effect.id().equals(cosmetic.id())) {
                return i + 1;
            }
        }

        return 0;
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
