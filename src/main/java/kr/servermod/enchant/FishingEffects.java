package kr.servermod.enchant;

import net.minecraft.world.item.ItemStack;

/**
 * 낚싯대 특별 인챈트 셋(1.7.0, 11-25 사용자 "낚1 낚2 낚3"). 수치만 여기 두고, 쓰는 곳은 낚시 판({@code fishing/FishingGame}).
 *
 * <p>레지스트리 없이 스택의 인챈트 키만 본다({@link SpecialEnchants#levelOnStack}) — 판이 열리는 순간 서버가 바로 읽고, 시험도
 * 서버 기능 없이 같은 값을 본다. 후보 문서(PC 세션 11-24)에 한 값만 적힌 것은 <b>III 이 그 값</b>, I · II 는 그보다 작게.
 *
 * <ul>
 *   <li><b>손맛</b>: 판정 창의 정확(노란칸) · 좋음 구역이 I · II · III 에 +15 · 30 · 45% 넓어진다(11-23 사용자 "특별 인챈트
 *       추가할때 이거 노란칸 버프하는 옵션"). 기본 판정은 그대로, 쉽게 하는 길은 이것뿐. 넓어진 판을 서버가 만들어 창에 보내고
 *       누름도 그 판으로 다시 판정하므로 클라이언트를 고쳐 넓히는 조작은 안 통한다.</li>
 *   <li><b>대어 사냥꾼</b>: 대어 확률 × 1.2 · 1.35 · 1.5(후보 문서 "대어 값이 커서 1.5배까지만"). 바다의 행운 · 스팟을 더한
 *       확률(최대 7%, 11-27 전엔 5%)에 곱한다 — III 이면 최대 10.5%.</li>
 *   <li><b>만선</b>: 낚으면 6 · 8 · 10% 로 같은 물고기가 한 마리 더. 대어 · 황금 잉어는 빼고(값이 너무 커서), 쓰레기 · 보물도 뺀다.</li>
 * </ul>
 */
public final class FishingEffects {

    private FishingEffects() {
    }

    private static int level(ItemStack rod, SpecialEnchant enchant) {
        return Math.max(0, Math.min(3, SpecialEnchants.levelOnStack(rod, enchant)));
    }

    /** 손맛 — 판정 구역 폭 배수(없으면 1). */
    public static float touchScale(ItemStack rod) {
        return 1.0f + 0.15f * level(rod, SpecialEnchant.FINE_TOUCH);
    }

    /** 대어 사냥꾼 — 대어 확률 배수(없으면 1). */
    public static double bigScale(ItemStack rod) {
        return switch (level(rod, SpecialEnchant.BIG_GAME)) {
            case 1 -> 1.2;
            case 2 -> 1.35;
            case 3 -> 1.5;
            default -> 1.0;
        };
    }

    /** 만선 — 한 마리 더 얻을 확률(없으면 0). */
    public static double haulChance(ItemStack rod) {
        return switch (level(rod, SpecialEnchant.FULL_HAUL)) {
            case 1 -> 0.06;
            case 2 -> 0.08;
            case 3 -> 0.10;
            default -> 0.0;
        };
    }
}
