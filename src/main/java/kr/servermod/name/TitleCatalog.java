package kr.servermod.name;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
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
 *   <li><b>시즌패스</b> — 패스 단계 보상. 업적처럼 얻는 법이 창에 보인다</li>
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
    /**
     * 잎 순위 1위만 갖는다 — 1위가 바뀌면 넘어간다({@code ranking.LeafCrown}, 10-07 사용자). 이름은 10-08 사용자가 [황금 잎] → [잎 부자].
     * id 는 처음 이름 그대로 둔다 — DB 에 적힌 이름이라 바꾸면 가진 사람에게서 사라진다.
     */
    public static final String LEAF_RICH = "golden_leaf";
    /** 하루 퀘스트 세 개를 다 깬 날이 쌓이면({@code quest.QuestManager#TITLE_DAYS}) — 이름은 10-08 사용자("삼시세끼"+퀘스트). */
    public static final String THREE_QUESTS = "three_quests";
    /** 상점에 양배추를 모두 합쳐 {@link #CABBAGE_SOLD} 개 팔면(11-03 테스터 "양배추 태그 만들기"). */
    public static final String CABBAGE = "cabbage";
    public static final int CABBAGE_SOLD = 500;

    /** 칭호 창 셋째 줄 왼쪽(뒤로 단추 앞)에 놓인다 — 넷까지. 더 늘리면 {@code NameStyleGui.Titles} 자리를 다시 짤 것. */
    public static final List<Title> ACHIEVEMENTS = List.of(
            new Title(BLACKSMITH, "대장장이", 0xFF7043, Items.ANVIL, 0,
                    "강화 망치로 인챈트 하나를 끝까지 강화"),
            new Title(LEAF_RICH, "잎 부자", 0xFFC400, Items.OAK_LEAVES, 0,
                    "잎 순위 1위. 다른 사람이 10분 동안 1위를 지키면 넘어갑니다"),
            new Title(THREE_QUESTS, "삼시세퀘", 0x7986CB, Items.MUSHROOM_STEW, 0,
                    "하루 퀘스트 세 개를 다 깬 날이 모두 30일"),
            // 아이콘은 농부의 기쁨 양배추 — 나중에 찾는다({@link #lateIcon})
            new Title(CABBAGE, "양배추", 0x9CCC65, Items.AIR, 0, "상점에 양배추를 모두 합쳐 " + CABBAGE_SOLD + "개 팔기")
    );

    /** 설산 원정 보상 — 장 끝 보상으로만 받는다(장 파일 end_reward 의 title). 칭호 창에서 업적 뒤에 놓인다. */
    public static final List<Title> STORY = List.of(
            new Title("explorer", "탐험가", 0x81D4FA, Items.COMPASS, 0, "설산 원정 1장 끝내기"),
            // 2장 — 잠든 몹 곁을 웅크려 지나가는 장(이름은 12-03 그대로 확정)
            new Title("shadow_step", "그림자 걸음", 0x90A4AE, Items.LEATHER_BOOTS, 0, "설산 원정 2장 끝내기"),
            // 3장 「그믐」(12-03, 원정 이야기는 Claude 가 정함) — 달 없는 밤에 단비를 데리고 내려온 장
            new Title("new_moon", "그믐달", 0x9575CD, Items.CLOCK, 0, "설산 원정 3장 끝내기"),
            // 4장 「끊어진 다리」 — 한겨울이 「이번엔 돌아서지 않는다」며 무너지는 굴에 남은 장(나침반 = 한겨울이 돌아섰던 자리)
            new Title("unturning", "돌아서지 않는 자", 0x80CBC4, Items.COMPASS, 0, "설산 원정 4장 끝내기"),
            // 5장 「북극성호」 — 선장의 금고를 열고 일기장 마지막 장을 찾은 장
            new Title("polaris_mate", "북극성호 항해사", 0x64B5F6, Items.HEART_OF_THE_SEA, 0, "설산 원정 5장 끝내기"),
            // 6장 「별우물」(마지막 장) — 꺼져 가는 별불을 다시 붙인 사람. 단비 「이제 당신도 별지기니까요」
            new Title("star_keeper", "별지기", 0xFFE082, Items.BEACON, 0, "설산 원정 6장 끝내기(좋은 결말)")
    );

    /**
     * 다른 모드 아이템 아이콘 — 칭호 id → 아이템 id. 이 목록은 모드 초기화 중에 읽힐 때가 있어서(대결장 상점 목록이 칭호를 들고 있다)
     * 그때 찾으면 농부의 기쁨 등록 전이라 공기가 된다(11-03 시험에서 켤 때마다 달랐다). 그래서 쓸 때 찾는다({@link Title#icon()}).
     */
    private static final java.util.Map<String, Identifier> LATE_ICONS = java.util.Map.of(
            CABBAGE, Identifier.fromNamespaceAndPath("farmersdelight", "cabbage"));

    static net.minecraft.world.item.Item lateIcon(String id) {
        Identifier item = LATE_ICONS.get(id);
        return item == null ? Items.AIR : BuiltInRegistries.ITEM.getValue(item);
    }

    /**
     * 시즌패스 보상. [서버 개척자]는 무료 줄 30단계(첫 시즌 완주 기념, 사용자가 이름 지음 10-04),
     * 나머지는 유료 줄. 칭호 창 둘째 줄에 트리 칭호({@link #EVENT})와 같이 놓이므로 둘을 합쳐 아홉을 넘으면 안 된다
     * (업적은 셋째 줄 왼쪽, 특별 칭호는 셋째 줄 오른쪽 끝 — 10-08 [삼시세퀘]로 업적이 넷이 되며 바꿨다).
     */
    public static final List<Title> PASS = List.of(
            new Title("pioneer", "서버 개척자", 0x8BC34A, Items.FILLED_MAP, 0, "시즌패스 무료 30단계"),
            new Title("vanguard", "선구자", 0x4FC3F7, Items.SPYGLASS, 0, "시즌패스 유료 3단계"),
            new Title("stargazer", "별지기", 0xB39DDB, Items.AMETHYST_SHARD, 0, "시즌패스 유료 12단계"),
            new Title("dawn", "여명", 0xFFAB91, Items.SUNFLOWER, 0, "시즌패스 유료 17단계"),
            new Title("voyager", "항해자", 0x4DB6AC, Items.HEART_OF_THE_SEA, 0, "시즌패스 유료 24단계"),
            new Title("legend", "전설", 0xFFD54F, Items.NETHER_STAR, 0, "시즌패스 유료 30단계")
    );

    /**
     * 크리스마스 트리 기부 누적(ChristmasTree.TITLE_STEPS 와 같은 순서). 칭호 창 둘째 줄에 시즌패스 칭호와 같이
     * 놓는다 — 둘 다 이번 시즌 보상이다.
     */
    public static final List<Title> EVENT = List.of(
            new Title("tree_ornament", "첫 장식", 0x66BB6A, Items.SPRUCE_SAPLING, 0, "12월 25일까지 트리에 모두 2만 잎 기부"),
            new Title("tree_sparkle", "반짝이 요정", 0xFFD54F, Items.GLOWSTONE_DUST, 0, "12월 25일까지 트리에 모두 10만 잎 기부"),
            new Title("tree_angel", "크리스마스 천사", 0xF8BBD0, Items.FEATHER, 0, "12월 25일까지 트리에 모두 40만 잎 기부")
    );

    /** 트리 기부 1등만 갖는다(10-14 사용자 "트리 기부 1등 만들기") — 더 많이 낸 사람이 나오면 넘어간다({@code event.ChristmasTree}). */
    public static final String TREE_TOP = "tree_top";

    /**
     * 이벤트 1등 칭호 — 지금은 [산타] 하나. 기준을 넘으면 받는 {@link #EVENT} 와 달리 한 사람만 가져서 따로 둔다
     * (EVENT 는 {@code ChristmasTree.TITLE_STEPS} 와 순서가 맞물려 있다). 칭호 창 셋째 줄 뒤로 단추 오른쪽에 놓인다.
     */
    public static final List<Title> EVENT_TOP = List.of(
            new Title(TREE_TOP, "산타", 0xE53935, Items.BELL, 0, "12월 25일까지 트리 기부 1등. 더 많이 기부한 사람이 나오면 넘어갑니다")
    );

    /**
     * 대결장 상점(10-14 사용자 "PVP 전용 코인") — 잎이 아니라 PVP 코인으로만 산다(값은 {@code pvp.PvpManager#SHOP}).
     * 여기 값(잎)은 0 이라 상점 이름 꾸미기 탭에선 얻는 법만 보인다. 칭호 창 넷째 줄에 놓인다.
     */
    public static final List<Title> PVP = List.of(
            new Title("pvp_gladiator", "검투사", 0xB0BEC5, Items.IRON_SWORD, 0, "대결장 상점에서 PVP 코인 30개"),
            new Title("pvp_duelist", "결투가", 0x4DD0E1, Items.DIAMOND_SWORD, 0, "대결장 상점에서 PVP 코인 80개"),
            new Title("pvp_champion", "투기장의 왕", 0xFF7043, Items.NETHERITE_SWORD, 0, "대결장 상점에서 PVP 코인 200개")
    );

    public static final List<Title> SPECIAL = List.of(
            new Title("staff", "운영자", 0xFF5252, Items.COMMAND_BLOCK, 0, null)
    );

    public static final List<Title> ALL;

    static {
        List<Title> all = new ArrayList<>(SHOP);
        all.addAll(ACHIEVEMENTS);
        all.addAll(STORY);
        all.addAll(PASS);
        all.addAll(EVENT);
        all.addAll(EVENT_TOP);
        all.addAll(PVP);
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
