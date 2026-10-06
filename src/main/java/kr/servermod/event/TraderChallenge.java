package kr.servermod.event;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

/**
 * 떠돌이 상인의 도전 — 바닐라 "도전" 발전과제(보라색, 예: 전해지지 않은 러브레터)처럼 드물고 극한인 것만
 * (10-07 사용자). 처치·한 방 피해로 판정해서 서버만으로 알 수 있다.
 *
 * <p>보상은 어려움 퀘스트(3,600~4,320)의 두세 배 + 시즌패스 30점. 하루 많아야 한 번이라 경제를 흔들지 않는다.
 *
 * @param shareRadius 보스는 이만큼 안에서 같이 싸운 사람도 인정한다(엔더 드래곤은 바닐라 "엔드 해방"처럼 넓게).
 *                    0 이면 마지막 한 방을 친 사람만
 */
public enum TraderChallenge {

    RETURN_LETTER("return_letter", "반송된 러브레터", "가스트의 화염구를 되받아쳐 그 가스트를 처치하세요",
            Items.FIRE_CHARGE, 8_000, 0),
    WARDEN("warden", "침묵을 깨운 대가", "고대 도시의 워든을 처치하세요",
            Items.ECHO_SHARD, 15_000, 32),
    WITHER("wither", "시들지 않는 자", "위더를 처치하세요",
            Items.NETHER_STAR, 12_000, 64),
    DRAGON("dragon", "두 번째 해방", "엔더 드래곤을 처치하세요",
            Items.DRAGON_HEAD, 12_000, 192),
    ELDER_GUARDIAN("elder_guardian", "심해의 노인", "바다 유적의 엘더 가디언을 처치하세요",
            Items.WET_SPONGE, 10_000, 32),
    BLOWBACK("blowback", "되돌아온 바람", "브리즈의 돌풍구를 되받아쳐 그 브리즈를 처치하세요",
            Items.BREEZE_ROD, 8_000, 0),
    SNIPER("sniper", "오십 칸 너머", "50칸 넘게 떨어진 스켈레톤을 화살로 처치하세요",
            Items.BOW, 8_000, 0),
    MACE("mace", "하늘에서 떨어진 별", "철퇴 한 방으로 하트 50개만큼 피해를 주세요",
            Items.MACE, 10_000, 0);

    private final String key;
    private final String title;
    private final String description;
    private final Item icon;
    private final long reward;
    private final int shareRadius;

    TraderChallenge(String key, String title, String description, Item icon, long reward, int shareRadius) {
        this.key = key;
        this.title = title;
        this.description = description;
        this.icon = icon;
        this.reward = reward;
        this.shareRadius = shareRadius;
    }

    /** DB 에 남는 이름. */
    public String key() {
        return key;
    }

    /** 괄호 없이 — 보일 땐 "[반송된 러브레터]". */
    public String title() {
        return title;
    }

    public String description() {
        return description;
    }

    public Item icon() {
        return icon;
    }

    public long reward() {
        return reward;
    }

    public int shareRadius() {
        return shareRadius;
    }

    /** 없으면 null(옛 납품 이벤트의 이름 등). */
    public static TraderChallenge byKey(String key) {
        for (TraderChallenge challenge : values()) {
            if (challenge.key.equals(key)) {
                return challenge;
            }
        }
        return null;
    }
}
