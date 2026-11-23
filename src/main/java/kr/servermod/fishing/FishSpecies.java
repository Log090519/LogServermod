package kr.servermod.fishing;

import net.minecraft.world.item.Item;

/**
 * 모드가 넣은 물고기(1.7.0 낚시 개편, 11-22 사용자 "어류 자체를 직접적으로 모드 안에서 추가, 디자인 등 전부" ·
 * "기존 바닐라의 어류는 더이상 낚시로 얻을 수 없게"). 낚시로 나오는 물고기는 이제 이것뿐이다 — 대구 · 연어 · 열대어 · 복어는
 * 낚시로 안 나온다({@link FishTable}). 그림은 {@code tools/fish/draw.py}.
 *
 * <p>값은 사용자 "낚시로 얻는 어류의 가격 대폭 버프" — 예전 대구 · 연어 · 열대어 336 · 복어 672 에 견줘 흔한 물고기 2배 남짓,
 * 귀한 물고기 6~7배, 대어는 15,000 ~ 50,000. 한 번 낚을 때 평균 약 1,300 잎(예전 약 330 의 4배)이다. 상점 설정
 * 파일({@code config/log_servermod-shop.json})에서 바꿀 수 있다.
 *
 * <p>대어는 판정이 더 어렵고({@link FishingDuel}) 1~5% 로만 나온다({@link FishTable#bigChance}).
 */
public enum FishSpecies {

    // ---- 민물 ----
    CRUCIAN_CARP("crucian_carp", "붕어", Tier.COMMON, Habitat.FRESH, 700, 0xE0D49A),
    RAINBOW_TROUT("rainbow_trout", "무지개송어", Tier.UNCOMMON, Habitat.FRESH, 1_200, 0x8FE08A),
    MANDARIN_FISH("mandarin_fish", "쏘가리", Tier.RARE, Habitat.FRESH, 2_200, 0x7FC8FF),
    EEL("eel", "뱀장어", Tier.RARE, Habitat.FRESH, 2_400, 0x7FC8FF),

    // ---- 바다 ----
    MACKEREL("mackerel", "고등어", Tier.COMMON, Habitat.SEA, 700, 0xE0D49A),
    RED_SEA_BREAM("red_sea_bream", "참돔", Tier.UNCOMMON, Habitat.SEA, 1_300, 0x8FE08A),
    HAIRTAIL("hairtail", "갈치", Tier.RARE, Habitat.SEA, 2_200, 0x7FC8FF),
    MONKFISH("monkfish", "아귀", Tier.RARE, Habitat.SEA, 2_400, 0x7FC8FF),

    // ---- 추운 물(눈 오는 곳 — 민물 · 바다 둘 다) ----
    SMELT("smelt", "빙어", Tier.COMMON, Habitat.COLD, 800, 0xE0D49A),

    // ---- 대어 ----
    GIANT_CATFISH("giant_catfish", "왕메기", Tier.BIG, Habitat.FRESH, 15_000, 0xFFB347),
    STURGEON("sturgeon", "철갑상어", Tier.BIG, Habitat.FRESH, 20_000, 0xFFB347),
    BLUEFIN_TUNA("bluefin_tuna", "참다랑어", Tier.BIG, Habitat.SEA, 20_000, 0xFFB347),
    MARLIN("marlin", "청새치", Tier.BIG, Habitat.SEA, 25_000, 0xFFB347),
    GOLDEN_CARP("golden_carp", "황금 잉어", Tier.LEGEND, Habitat.ANY, 50_000, 0xFFD84A);

    /** 얼마나 드문지 — 판정 난이도도 이걸로 정한다({@link FishingDuel#forTier}). */
    public enum Tier {
        COMMON("흔함"), UNCOMMON("보통"), RARE("귀함"), BIG("대어"), LEGEND("전설의 대어");

        public final String label;

        Tier(String label) {
            this.label = label;
        }

        public boolean big() {
            return this == BIG || this == LEGEND;
        }
    }

    /** 어디서 나오는지. 추운 물은 민물 · 바다 어디서든 눈이 오는 곳이면 더해진다. */
    public enum Habitat {
        FRESH("민물"), SEA("바다"), COLD("눈 오는 곳의 물"), ANY("어디서나");

        public final String label;

        Habitat(String label) {
            this.label = label;
        }
    }

    public final String id;
    public final String koreanName;
    public final Tier tier;
    public final Habitat habitat;
    /** 기본 판매가(잎) — 상점 설정 파일이 없을 때 · 판이 바뀔 때 쓰인다. */
    public final long price;
    /** 이름 색. */
    public final int color;

    FishSpecies(String id, String koreanName, Tier tier, Habitat habitat, long price, int color) {
        this.id = id;
        this.koreanName = koreanName;
        this.tier = tier;
        this.habitat = habitat;
        this.price = price;
        this.color = color;
    }

    public Item item() {
        return FishItems.item(this);
    }

    public static FishSpecies of(Item item) {
        for (FishSpecies species : values()) {
            if (species.item() == item) {
                return species;
            }
        }
        return null;
    }
}
