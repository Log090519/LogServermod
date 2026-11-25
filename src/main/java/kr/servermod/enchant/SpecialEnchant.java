package kr.servermod.enchant;

import kr.servermod.ServerMod;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.enchantment.Enchantment;

import java.util.ArrayList;
import java.util.List;

/**
 * 특별 마법부여 28종. 도구 넷(검 · 곡괭이 · 도끼 · 괭이)의 12종과 수선은 레거시 그대로, 낚싯대 3종 · 방어구 12종은 1.7.0
 * (11-25 사용자가 후보 문서 {@code docs/특별인챈트_후보_1.7.0.md} 에서 고르고, 방어구 2차 7종은 사용자가 직접 정함 — 효과는
 * {@link FishingEffects} · {@link ArmorEffects}). 갑옷 셋째 칸 든든한 배는 11-25 밤 사용자가 고름.
 *
 * <p>레거시는 Bukkit PDC 에 {@code special_<id>} 키로 레벨을 박고 lore 줄을 직접 그려서
 * 인챈트를 흉내냈다. 모드에서는 <b>진짜 인챈트</b>(데이터팩 레지스트리)로 등록하므로
 * 이 enum 은 정의 자체가 아니라 <b>코드에서 인챈트를 가리키는 손잡이</b>일 뿐이다.
 * 실제 정의는 {@code data/servermod/enchantment/*.json} 에 있다.
 */
public enum SpecialEnchant {

    // =========================
    // 검
    // =========================

    FURY("fury", "광폭", ToolCategory.SWORD, 0,
            "공격할수록 피해량이 누적되어 증가합니다."),

    BLOODTHIRST("bloodthirst", "피의 갈증", ToolCategory.SWORD, 1,
            "적에게 입힌 피해만큼 체력을 회복합니다."),

    FIRST_STRIKE("first_strike", "선빵필승", ToolCategory.SWORD, 2,
            "오랜만의 전투라면 첫 공격에 추가 피해를 줍니다."),

    // =========================
    // 곡괭이
    // =========================

    KNOWLEDGE_VEIN("knowledge_vein", "지식 광맥", ToolCategory.PICKAXE, 0,
            "광물을 캘 때 더 많은 경험치를 얻습니다."),

    VEIN_MINING("vein_mining", "연결 채굴", ToolCategory.PICKAXE, 1,
            "연결된 같은 광물을 한 번에 채굴합니다."),

    MINING_MADNESS("mining_madness", "채광의 광기", ToolCategory.PICKAXE, 2,
            "광물을 캘 때 성급함을 얻습니다."),

    // =========================
    // 도끼
    // =========================

    CHAINSAW_MODE("chainsaw_mode", "체인소맨 모드", ToolCategory.AXE, 0,
            "나무와 나뭇잎을 한 번에 베어냅니다."),

    MACGYVER_AXE("macgyver_axe", "맥가이버 도끼", ToolCategory.AXE, 1,
            "몬스터에게 추가 피해를 입히고, 거미줄과 돌을 빠르게 캡니다."),

    CONCUSSION("concussion", "충격타", ToolCategory.AXE, 2,
            "치명타를 적중시키면 상대를 둔화시킵니다."),

    // =========================
    // 괭이
    // =========================

    BUMPER_CROP("bumper_crop", "풍작", ToolCategory.HOE, 0,
            "낮은 확률로 농작물을 추가로 얻습니다."),

    OVERGROWN_LUCK("overgrown_luck", "도를 넘은 행운", ToolCategory.HOE, 1,
            "가만히 있으면 주변 작물이 빠르게 자랍니다."),

    AUTO_FARMER("auto_farmer", "농사기계", ToolCategory.HOE, 2,
            "보조 손에 씨앗을 들고 수확하면 다시 심어줍니다."),

    // =========================
    // 낚싯대 (1.7.0)
    // =========================

    FINE_TOUCH("fine_touch", "손맛", ToolCategory.FISHING_ROD, 0,
            "낚시 판정의 정확 구역이 넓어집니다."),

    BIG_GAME("big_game", "대어 사냥꾼", ToolCategory.FISHING_ROD, 1,
            "대어가 더 잘 걸립니다."),

    FULL_HAUL("full_haul", "만선", ToolCategory.FISHING_ROD, 2,
            "낮은 확률로 같은 물고기를 한 마리 더 얻습니다."),

    // =========================
    // 방어구 (1.7.0) — 1차 부위마다 하나, 2차(11-25 사용자가 직접 정함) 부위마다 둘
    // =========================

    CLEAR_MIND("clear_mind", "맑은 정신", ToolCategory.HELMET, 0,
            "멀미 · 실명 · 어둠 효과가 짧아집니다."),

    STONE_HEAD("stone_head", "돌머리", ToolCategory.HELMET, 1,
            "치명타로 받는 피해가 줄어듭니다."),

    AI_ASSIST("ai_assist", "AI 어시스트", ToolCategory.HELMET, 2, 1,
            "강한 몬스터가 나를 노리면 소리와 방향으로 알려 줍니다."),

    UNYIELDING("unyielding", "불굴", ToolCategory.CHESTPLATE, 0,
            "체력이 30% 아래로 떨어지면 잠시 저항을 얻습니다."),

    STURDY("sturdy", "더욱 단단하게", ToolCategory.CHESTPLATE, 1,
            "최대 체력이 늘어나는 대신 조금 느려집니다."),

    HEARTY("hearty", "든든한 배", ToolCategory.CHESTPLATE, 2,
            "배고픔이 천천히 닳습니다."),

    DASH("dash", "질주", ToolCategory.LEGGINGS, 0,
            "달릴 때 더 빨라집니다."),

    NIMBLE("nimble", "재빠른 몸놀림", ToolCategory.LEGGINGS, 1,
            "사다리 · 덩굴 · 비계를 더 빨리 오르내립니다."),

    CURRENT("current", "물살", ToolCategory.LEGGINGS, 2, 1,
            "물속에 잠기면 돌고래의 가호를 얻습니다."),

    SOFT_STEP("soft_step", "사뿐", ToolCategory.BOOTS, 0,
            "웅크리고 걸으면 몬스터가 늦게 알아챕니다."),

    SWIFT_APPROACH("swift_approach", "신속한 접근", ToolCategory.BOOTS, 1,
            "이동 속도가 빨라집니다."),

    FARMER_SENSE("farmer_sense", "농사꾼의 감각", ToolCategory.BOOTS, 2, 1,
            "밭을 밟아도 흙으로 바뀌지 않습니다."),

    // =========================
    // 공용 (도구 종류와 무관, 낮은 확률로 등장)
    // =========================

    MENDING("mending", "수선", null, -1, 1,
            "경험치를 사용해 장비 내구도를 회복합니다.");

    private final String id;
    private final String displayName;
    private final ToolCategory category;
    private final int slotIndex;
    private final int maxLevel;
    private final String description;
    private final ResourceKey<Enchantment> key;

    SpecialEnchant(String id, String displayName, ToolCategory category,
                   int slotIndex, String description) {
        this(id, displayName, category, slotIndex, 3, description);
    }

    /** 레벨이 하나뿐인 것(수선 · AI 어시스트 · 물살 · 농사꾼의 감각)은 maxLevel 1 — 강화석이 II · III 을 뽑아도 I. */
    SpecialEnchant(String id, String displayName, ToolCategory category,
                   int slotIndex, int maxLevel, String description) {

        this.id = id;
        this.displayName = displayName;
        this.category = category;
        this.slotIndex = slotIndex;
        this.maxLevel = maxLevel;
        this.description = description;
        this.key = ResourceKey.create(Registries.ENCHANTMENT,
                Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, id));
    }

    public String id() {
        return id;
    }

    public String displayName() {
        return displayName;
    }

    /** 공용 인챈트(수선)는 null. */
    public ToolCategory category() {
        return category;
    }

    public String description() {
        return description;
    }

    /** {@code data/servermod/enchantment/<id>.json} 을 가리킨다. */
    public ResourceKey<Enchantment> key() {
        return key;
    }

    public int maxLevel() {
        return maxLevel;
    }

    /** 레벨 표기(I·II·III …) — 새 창과 성공 채팅이 같이 쓴다. */
    public static String roman(int level) {
        return switch (level) {
            case 1 -> "I";
            case 2 -> "II";
            case 3 -> "III";
            case 4 -> "IV";
            case 5 -> "V";
            default -> String.valueOf(level);
        };
    }

    /** 도구 종류별 것을 슬롯 순서대로 — 도구 넷 · 낚싯대 · 투구 · 바지 · 신발은 3개, 갑옷은 지금 2개. */
    public static List<SpecialEnchant> forCategory(ToolCategory category) {

        List<SpecialEnchant> result = new ArrayList<>();

        for (SpecialEnchant enchant : values()) {
            if (enchant.category == category) {
                result.add(enchant);
            }
        }

        result.sort((a, b) -> Integer.compare(a.slotIndex, b.slotIndex));

        return result;
    }

    public static SpecialEnchant byId(String id) {

        for (SpecialEnchant enchant : values()) {
            if (enchant.id.equals(id)) {
                return enchant;
            }
        }

        return null;
    }
}
