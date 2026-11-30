package kr.servermod.fishing;

import kr.servermod.event.VoyageEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BiomeTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.biome.Biome;

import java.util.ArrayList;
import java.util.List;

/**
 * 어떤 물고기가 나오는지(1.7.0). 바닐라 낚시 표가 "물고기" 몫을 뽑으면(85% 안팎 — 쓰레기 · 보물은 바닐라 그대로) 여기서 종류를
 * 다시 정한다. 바닐라 물고기 표({@code data/minecraft/loot_table/gameplay/fishing/fish.json})도 새 물고기로 바꿔 둬서, 이 길을
 * 안 거치더라도 대구 · 연어 · 열대어 · 복어는 낚시로 안 나온다.
 *
 * <ul>
 *   <li>바다(바다 생물군계 · 선장 여행의 바다 월드)면 바다 물고기, 아니면 민물 물고기.</li>
 *   <li>눈이 오는 곳이면 빙어가 더해진다.</li>
 *   <li>바다의 행운 한 단계마다 귀한 물고기 몫이 조금씩 는다.</li>
 *   <li>대어는 {@link #bigChance} — 기본 3%(11-27, 처음엔 1%), 바다의 행운 한 단계마다 +1%(III 까지), 낚시 스팟이면 +1% = 3 ~ 7%
 *       (사용자 "큰 어류들을 낚을 수 있는 확률을 약 1 ~ 5%").</li>
 * </ul>
 */
public final class FishTable {

    /**
     * 대어 기본 확률 · 바다의 행운 한 단계 · 낚시 스팟. 11-27 사용자 "기본 대어 확률 3%로 올려줘"(1% → 3%) — 행운 · 스팟 몫이 상한에 막히지
     * 않게 상한도 5% → 7%(기본 3 + 행운 III 3 + 스팟 1).
     */
    public static final double BIG_BASE = 0.03;
    public static final double BIG_PER_LUCK = 0.01;
    public static final double BIG_SPOT = 0.01;
    public static final double BIG_MAX = 0.07;

    /** 대어가 나왔을 때 황금 잉어일 몫(나머지는 그 물의 대어 둘이 6 : 4). */
    public static final double LEGEND_SHARE = 0.08;

    private FishTable() {
    }

    /** 낚은 자리의 물 — 바다인지 · 눈이 오는지. */
    public record Water(boolean sea, boolean cold) {
    }

    public static Water water(ServerLevel level, BlockPos pos) {
        Holder<Biome> biome = level.getBiome(pos);
        boolean sea = VoyageEvent.inSea(level) || biome.is(BiomeTags.IS_OCEAN) || biome.is(BiomeTags.IS_BEACH);
        boolean cold = biome.value().coldEnoughToSnow(pos, level.getSeaLevel());
        return new Water(sea, cold);
    }

    /** 대어 확률(0.03 ~ 0.07). */
    public static double bigChance(int luck, boolean spot) {
        double chance = BIG_BASE + BIG_PER_LUCK * Math.max(0, Math.min(3, luck)) + (spot ? BIG_SPOT : 0);
        return Math.min(BIG_MAX, chance);
    }

    /** 물고기 하나를 뽑는다 — 대어 먼저, 아니면 그 물의 일반 물고기. */
    public static FishSpecies roll(Water water, int luck, boolean spot, RandomSource random) {
        return roll(water, luck, spot, 1.0, random);
    }

    /** {@code bigScale}: 대어 확률 배수 — 낚싯대 특별 인챈트 「대어 사냥꾼」(1.7.0, {@code enchant/FishingEffects}). */
    public static FishSpecies roll(Water water, int luck, boolean spot, double bigScale, RandomSource random) {
        if (random.nextDouble() < bigChance(luck, spot) * bigScale) {
            return rollBig(water, random);
        }
        return rollRegular(water, luck, random);
    }

    public static FishSpecies rollBig(Water water, RandomSource random) {
        if (random.nextDouble() < LEGEND_SHARE) {
            return FishSpecies.GOLDEN_CARP;
        }
        boolean first = random.nextDouble() < 0.6;
        if (water.sea()) {
            return first ? FishSpecies.BLUEFIN_TUNA : FishSpecies.MARLIN;
        }
        return first ? FishSpecies.GIANT_CATFISH : FishSpecies.STURGEON;
    }

    public static FishSpecies rollRegular(Water water, int luck, RandomSource random) {
        List<FishSpecies> pool = new ArrayList<>();
        List<Integer> weights = new ArrayList<>();
        for (FishSpecies species : FishSpecies.values()) {
            int weight = weight(species, water, luck);
            if (weight > 0) {
                pool.add(species);
                weights.add(weight);
            }
        }
        int total = weights.stream().mapToInt(Integer::intValue).sum();
        int pick = random.nextInt(total);
        for (int i = 0; i < pool.size(); i++) {
            pick -= weights.get(i);
            if (pick < 0) {
                return pool.get(i);
            }
        }
        return pool.getLast();
    }

    /** 이 물에서 이 물고기의 몫(0 이면 안 나옴). 흔함 50 · 보통 26 · 귀함 11(+ 바다의 행운 한 단계에 3) · 빙어 35. */
    public static int weight(FishSpecies species, Water water, int luck) {
        if (species.tier.big()) {
            return 0;
        }
        if (species.habitat == FishSpecies.Habitat.COLD) {
            return water.cold() ? 35 : 0;
        }
        boolean here = species.habitat == (water.sea() ? FishSpecies.Habitat.SEA : FishSpecies.Habitat.FRESH);
        if (!here) {
            return 0;
        }
        return switch (species.tier) {
            case COMMON -> 50;
            case UNCOMMON -> 26;
            case RARE -> 11 + 3 * Math.max(0, Math.min(3, luck));
            default -> 0;
        };
    }
}
