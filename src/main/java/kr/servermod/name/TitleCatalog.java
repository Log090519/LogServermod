package kr.servermod.name;

import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;

/**
 * 칭호 목록.
 *
 * <p>세 가지가 있다.
 * <ul>
 *   <li><b>구매</b> — 상점에서 코인으로. 직업처럼 "나는 이런 사람" 하고 내거는 것</li>
 *   <li><b>업적</b> — 무언가를 해내면 저절로 들어온다. 살 수 없어서 자랑거리가 된다.
 *       새 퀘스트를 만들 때 여기에 엮을 예정이다(사용자 구상, 2026-09-24)</li>
 *   <li><b>특별</b> — 운영자가 명령어로만 준다. 가진 사람 창에만 보인다</li>
 * </ul>
 *
 * <p>업적 칭호를 주는 코드는 각 시스템에 있고, 여기 적힌 id 로 찾는다
 * ({@code ServerMod} 의 "업적 칭호" 연결 참고).
 */
public final class TitleCatalog {

    private TitleCatalog() {
    }

    /** 칭호 하나 값. 이름 색 한 가지와 같다. */
    private static final long PRICE = 100_000L;

    /** [부자] — 왕관(50만)의 두 배. 코인을 태웠다는 것 자체가 자랑이 되는 칭호다. */
    private static final long RICH_PRICE = 1_000_000L;

    /** "칭호 없음" 칸과 합쳐 아홉 — 창 한 줄이 꽉 차게 맞췄다. 늘리면 줄이 넘친다. */
    public static final List<Title> SHOP = List.of(
            new Title("farmer", "농부", 0x9ACD32, Items.WHEAT, PRICE, null),
            new Title("miner", "광부", 0xB0BEC5, Items.IRON_PICKAXE, PRICE, null),
            new Title("fisher", "어부", 0x4FC3F7, Items.FISHING_ROD, PRICE, null),
            new Title("cook", "요리사", 0xFFB74D, Items.CAKE, PRICE, null),
            new Title("builder", "건축가", 0xD7A86E, Items.BRICKS, PRICE, null),
            new Title("adventurer", "모험가", 0x4DD0A1, Items.COMPASS, PRICE, null),
            new Title("hunter", "사냥꾼", 0xE57373, Items.BOW, PRICE, null),
            new Title("rich", "부자", 0xFFD740, Items.GOLD_BLOCK, RICH_PRICE, null)
    );

    public static final String BLACKSMITH = "blacksmith";
    public static final String LANDLORD = "landlord";

    public static final List<Title> ACHIEVEMENTS = List.of(
            new Title(BLACKSMITH, "대장장이", 0xFF7043, Items.ANVIL, 0,
                    "강화 망치로 인챈트 하나를 끝까지 강화"),
            new Title(LANDLORD, "지주", 0xBA68C8, Items.GRASS_BLOCK, 0,
                    "부지 네 칸(한 사람 최대)을 한꺼번에 갖기")
    );

    public static final List<Title> SPECIAL = List.of(
            new Title("staff", "운영자", 0xFF5252, Items.COMMAND_BLOCK, 0, null)
    );

    public static final List<Title> ALL;

    static {
        List<Title> all = new ArrayList<>(SHOP);
        all.addAll(ACHIEVEMENTS);
        all.addAll(SPECIAL);
        ALL = List.copyOf(all);
    }

    public static Title byId(String id) {

        for (Title title : ALL) {
            if (title.id().equals(id)) {
                return title;
            }
        }

        return null;
    }
}
