package kr.servermod.event;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.List;

/**
 * 떠돌이 상인의 부탁 한 가지 — 한 번에 많이 내는 납품(아이디어 5, 10-06).
 *
 * <p>어려움 퀘스트(64개 안팎, 3,600~4,320)보다 두세 배 큰 일이고 보상도 그만큼(6,000~8,000 + 시즌패스 30점).
 * 상점에서 살 수 없는 것만 골랐다 — 사서 내면 남는 구멍이 없다. 상점에 팔아서 받는 값(누진 하락 적용)의
 * 세 배쯤이라 상인에게 내는 쪽이 낫다.
 *
 * <p>3~5시간마다 한 번, 한 사람이 하루 두어 번 만나면 하루 1만 남짓 — 하드 유저 수입 목표(시즌 400만,
 * 하루 약 5.7만)를 흔들지 않는 선이다.
 *
 * @param key    DB 에 남는 이름
 * @param name   창·공지에 보이는 이름
 * @param amount 한 번에 다 내야 하는 개수
 */
public record TraderRequest(String key, String name, Item item, int amount, long reward) {

    public static final List<TraderRequest> POOL = List.of(
            new TraderRequest("iron", "철 주괴", Items.IRON_INGOT, 192, 6_000),
            new TraderRequest("gold", "금 주괴", Items.GOLD_INGOT, 128, 6_000),
            new TraderRequest("diamond", "다이아몬드", Items.DIAMOND, 24, 7_000),
            new TraderRequest("emerald", "에메랄드", Items.EMERALD, 48, 6_000),
            new TraderRequest("blaze_rod", "블레이즈 막대", Items.BLAZE_ROD, 48, 6_000),
            new TraderRequest("ender_pearl", "엔더 진주", Items.ENDER_PEARL, 32, 6_000),
            new TraderRequest("obsidian", "흑요석", Items.OBSIDIAN, 64, 6_000),
            new TraderRequest("slime_ball", "슬라임 볼", Items.SLIME_BALL, 64, 6_000),
            new TraderRequest("ancient_debris", "고대 잔해", Items.ANCIENT_DEBRIS, 6, 8_000),
            new TraderRequest("quartz", "네더 석영", Items.QUARTZ, 256, 6_000),
            new TraderRequest("gunpowder", "화약", Items.GUNPOWDER, 128, 6_000),
            new TraderRequest("lapis", "청금석", Items.LAPIS_LAZULI, 256, 6_000));

    /** 없으면 null. */
    public static TraderRequest byKey(String key) {
        for (TraderRequest request : POOL) {
            if (request.key.equals(key)) {
                return request;
            }
        }
        return null;
    }

    /** "철 주괴 192개" */
    public String describe() {
        return name + " " + amount + "개";
    }

    /** 이름표·인챈트가 붙은 것도 같은 아이템이면 받는다(퀘스트 납품과 같다). */
    public boolean accepts(ItemStack stack) {
        return !stack.isEmpty() && stack.is(item);
    }
}
