package kr.servermod.enchant;

import kr.servermod.StartupLog;
import kr.servermod.ServerMod;
import net.fabricmc.fabric.api.creativetab.v1.FabricCreativeModeTab;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.advancements.predicates.BlockPredicate;
import net.minecraft.world.item.AdventureModePredicate;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.level.Level;

import java.util.List;
import java.util.function.BiFunction;

/**
 * 모드가 추가하는 아이템.
 *
 * <p>레거시는 자수정 조각에 PDC 태그와 커스텀 모델 데이터를 붙여 흉내냈는데, 그 탓에
 * <b>평범한 자수정 조각이 레시피에 통과하는 구멍</b>과 <b>레시피북에 "자수정 조각"으로만
 * 표시되는 문제</b>가 생겨 리스너 세 개로 막고 있었다. 모드에서는 별개의 아이템으로
 * 등록하므로 둘 다 애초에 발생하지 않는다.
 */
public final class ModItems {

    /** 빨주노초파남보 — 바람개비 텍스처의 밝은 쪽 날개 색과 같다.
     *  정적 필드는 위에서부터 초기화되므로 이걸 쓰는 아이템보다 먼저 선언해야 한다. */
    private static final int[] RAINBOW = {
            0xFF7070, 0xFFB060, 0xFFEC78, 0x96E268, 0x7CC2FF, 0x7C84E2, 0xC47CEC};

    public static final Item ENCHANT_STONE_FRAGMENT = register(
            "enchant_stone_fragment", "강화석 파편", ChatFormatting.YELLOW,
            List.of("자수정 군집과 함께 제작대에서 조합하면", "강화석으로 완성됩니다."));

    public static final Item ENCHANT_STONE = register(
            "enchant_stone", "강화석", ChatFormatting.AQUA,
            List.of("마법부여대 창 오른쪽의 강화석 탭에서", "도구에 특별한 힘을 부여할 때 사용됩니다."));

    public static final Item PROCESSED_ENCHANT_STONE = register(
            "processed_enchant_stone", "가공된 강화석", ChatFormatting.LIGHT_PURPLE,
            List.of("마법부여대 창 오른쪽의 강화석 탭에서", "도구에 특별한 힘을 부여할 때 사용됩니다.",
                    "강화석보다 좋은 결과가 나올 확률이 높습니다."));

    // =========================
    // 바람개비 — 들고 있으면 도는 코스메틱
    //
    // 도는 건 코드가 아니라 리소스가 한다. 아이템 모델 정의(items/pinwheel_*.json)가
    // 화면 속·바닥·액자에서는 멈춘 그림을, 손에 들었을 때는 움직이는 텍스처를 고른다.
    // 바닐라 삼지창이 손에 들 때만 3D 로 바뀌는 것과 같은 장치다.
    // =========================

    public static final Item PINWHEEL_RED = pinwheel("red", "빨간 바람개비", 0xFF7070);
    public static final Item PINWHEEL_ORANGE = pinwheel("orange", "주황 바람개비", 0xFFB060);
    public static final Item PINWHEEL_YELLOW = pinwheel("yellow", "노란 바람개비", 0xFFEC78);
    public static final Item PINWHEEL_GREEN = pinwheel("green", "초록 바람개비", 0x96E268);
    public static final Item PINWHEEL_BLUE = pinwheel("blue", "파란 바람개비", 0x7CC2FF);
    public static final Item PINWHEEL_INDIGO = pinwheel("indigo", "남색 바람개비", 0x7C84E2);
    public static final Item PINWHEEL_PURPLE = pinwheel("purple", "보라 바람개비", 0xC47CEC);

    /** 날개마다 색이 다른 바람개비. 이름도 글자마다 무지개색이다. */
    public static final Item PINWHEEL_RAINBOW = register(
            "pinwheel_rainbow", multicolor("무지개 바람개비", RAINBOW), 1,
            List.of("들고 있으면 바람을 받아 돌아갑니다."));

    /** 상점 진열 순서 그대로다 — 빨주노초파남보, 그리고 무지개. */
    public static final List<Item> PINWHEELS = List.of(
            PINWHEEL_RED, PINWHEEL_ORANGE, PINWHEEL_YELLOW, PINWHEEL_GREEN,
            PINWHEEL_BLUE, PINWHEEL_INDIGO, PINWHEEL_PURPLE, PINWHEEL_RAINBOW);

    // =========================
    // 프로펠러 모자 — 머리에 쓰면 프로펠러가 돈다
    //
    // 바닐라는 머리 장착 아이템에 갑옷 모델(equippable 의 asset)이 없으면 아이템 모델을
    // 그대로 머리에 그린다(HumanoidArmorLayer.shouldRender). 그래서 모델 JSON 만으로 모자가
    // 된다. 우클릭하면 바로 쓰고, 인벤토리 머리 칸에 넣어도 된다.
    // =========================

    /** 이름도 모자 네 면 색(빨·노·파·초)을 글자마다 돌려 입힌다. */
    public static final Item PROPELLER_HAT = register(
            "propeller_hat", multicolor("프로펠러 모자", 0xFF7070, 0xFFEC78, 0x7CC2FF, 0x96E268),
            new Item.Properties().equippable(EquipmentSlot.HEAD), 1,
            List.of("머리에 쓰면 프로펠러가 빙글빙글 돕니다."));

    // =========================
    // 머리 코스메틱 — 천사 고리, 왕관, 동물 귀 머리띠
    //
    // 프로펠러 모자와 같은 방식(asset 없는 머리 장착 → 아이템 모델을 머리에 그린다).
    // 모델은 tools/headwear 가 만든다. 전부 머리 위나 스킨 바깥 레이어 밖에 놓여 깜빡이지 않는다.
    // =========================

    public static final Item HALO = register(
            "halo", Component.literal("천사 고리").withStyle(style -> style.withColor(0xFFE88A)),
            new Item.Properties().equippable(EquipmentSlot.HEAD), 1,
            List.of("머리에 쓰면 빛나는 고리가 떠오릅니다."));

    public static final Item CROWN = register(
            "crown", Component.literal("왕관").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD),
            new Item.Properties().equippable(EquipmentSlot.HEAD), 1,
            List.of("루비·사파이어·에메랄드를 박은 금관.", "서버에서 가장 비싼 물건입니다."));

    public static final Item CAT_EARS = ears("cat_ears", "고양이 귀 머리띠", 0xB8B4C8);
    public static final Item RABBIT_EARS = ears("rabbit_ears", "토끼 귀 머리띠", 0xFFC0D0);
    public static final Item FOX_EARS = ears("fox_ears", "여우 귀 머리띠", 0xFF9A48);

    public static final List<Item> ANIMAL_EARS = List.of(CAT_EARS, RABBIT_EARS, FOX_EARS);

    // (우산·깃발은 0.15.0 에 넣었다가 0.16.1 에서 뺐다 — 게임에서 보니 서버 분위기와 안 어울렸다.)

    // =========================
    // 쓰면 줄어드는 코스메틱 — 폭죽 지팡이, 비눗방울 막대
    //
    // 내구도 100. 우클릭마다 1씩 줄고 다 쓰면 사라진다. 기능은 kr.servermod.cosmetic.WandManager.
    // =========================

    private static final int WAND_USES = 100;

    public static final Item FIREWORK_WAND = register(
            "firework_wand", multicolor("폭죽 지팡이", 0xFF7070, 0xFFEC78, 0x7CC2FF),
            new Item.Properties().durability(WAND_USES), 1,
            List.of("우클릭하면 머리 위로 불꽃놀이가 터집니다", "터져도 아무도 다치지 않습니다.", "100번 쓰면 사라집니다."));

    public static final Item BUBBLE_WAND = register(
            "bubble_wand", Component.literal("비눗방울 막대").withStyle(style -> style.withColor(0x9AD8FF)),
            new Item.Properties().durability(WAND_USES), 1,
            List.of("우클릭하면 비눗방울을 붑니다", "100번 쓰면 사라집니다."));

    // =========================
    // 시즌패스 손에 드는 것 — 유료 줄에서만 얻고, 받은 사람에게 귀속된다
    //
    // 귀속(남이 가지면 사라짐)과 다시 꺼내기는 kr.servermod.pass.WinterHeld, 눈사람 지팡이 기능은
    // kr.servermod.pass.SnowmanWand. 그림은 tools/held — 사탕 지팡이·눈사람 지팡이는 두께가 있는 입체다.
    // =========================

    /**
     * 곧은 쪽을 쥐고 휜 갈고리 끝으로 도끼처럼 내려찍는 무기(10-11 사용자 — 그 전엔 거꾸로 쥐고 찌르는 그림이었다).
     * 공격력·속도는 나무 검과 같다(10-05 사용자: 기능이 없다).
     */
    public static final Item CANDY_CANE = register(
            "candy_cane", multicolor("사탕 지팡이", 0xFF6A6A, 0xFFFFFF), candyCaneProperties(), 1,
            List.of("휜 끝으로 내려찍는 겨울 무기.", "공격력과 공격 속도는 나무 검과 같습니다."));

    public static final Item SNOWFLAKE_PINWHEEL = register(
            "snowflake_pinwheel", Component.literal("눈꽃 바람개비").withStyle(style -> style.withColor(0xBFE6FF)), 1,
            List.of("들고 있으면 눈꽃이 천천히 돌아갑니다."));

    public static final Item SNOWMAN_WAND = register(
            "snowman_wand", Component.literal("눈사람 지팡이").withStyle(style -> style.withColor(0xE8F4FF)), 1,
            List.of("우클릭하면 바라본 곳에 작은 눈사람이 생깁니다", "10초 뒤 녹습니다. 눈·얼음 위에서는 녹지 않습니다.",
                    "받침이 사라지면 떨어지고, 눈·얼음이 아닌 곳에 떨어지면 찌그러집니다.",
                    "몇 번이든 쓸 수 있습니다."));

    // =========================
    // 시즌패스 머리 장식 — 손에 드는 것과 같이 받은 사람에게 귀속된다(kr.servermod.pass.WinterHead)
    //
    // 상점 머리 꾸미기와 같은 방식(asset 없는 머리 장착 → 아이템 모델을 머리에 그린다). 그림은 tools/winterhead.
    // 상점 왕관·귀 머리띠와 모양부터 다르다 — 얼음 고리 왕관, 귀가 아니라 뿔(사용자 취향: 상점 것과 같은 종류면 모양부터 다르게).
    // =========================

    public static final Item SANTA_HAT = register(
            "santa_hat", multicolor("산타 모자", 0xFF6A6A, 0xFFFFFF),
            new Item.Properties().equippable(EquipmentSlot.HEAD), 1,
            List.of("끝이 뒤로 늘어진 빨간 고깔 모자.", "흰 털 방울이 달려 있습니다."));

    public static final Item POMPOM_BEANIE = register(
            "pompom_beanie", multicolor("방울 털모자", 0x8FB0FF, 0xFFFFFF),
            new Item.Properties().equippable(EquipmentSlot.HEAD), 1,
            List.of("다이아몬드 무늬 띠를 두른 털모자.", "정수리에 커다란 털 방울."));

    public static final Item REINDEER_HEADBAND = register(
            "reindeer_headband", Component.literal("루돌프 머리띠").withStyle(style -> style.withColor(0xE0A670)),
            new Item.Properties().equippable(EquipmentSlot.HEAD), 1,
            List.of("갈래진 뿔과 금방울이 달린 머리띠.", "쓰면 코끝에 빨간 불이 켜집니다."));

    public static final Item SNOWFLAKE_CROWN = register(
            "snowflake_crown", multicolor("눈꽃 왕관", 0xBFE6FF, 0xFFFFFF, 0x9FD4FF),
            new Item.Properties().equippable(EquipmentSlot.HEAD), 1,
            List.of("고드름과 눈꽃으로 엮은 얼음 왕관.", "어둠 속에서도 은은하게 빛납니다."));

    // =========================
    // 시즌패스 겨울 옷(1.7.0, 11-24 사용자 "이번에 추가할거 10개만") — 31~40단계. 머리 장식처럼 받은 사람에게 귀속된다
    // (kr.servermod.pass.WinterCloth). 장식품 칸 몸통 · 다리 · 발에 넣으면 그 부위 갑옷 대신 보이는 "갑옷 모양" 장식품이라
    // 장비 모양(assets/log_servermod/equipment/<이름>.json)이 있다. 진짜 갑옷 칸에도 입을 수 있지만 막아 주는 힘은 없다.
    // 그림은 tools/wintercloth/draw.py.
    // =========================

    public static final Item SANTA_COAT = cloth("santa_coat", multicolor("산타 코트", 0xFF6A6A, 0xFFFFFF),
            EquipmentSlot.CHEST, "흰 털 깃과 금 버클 허리띠를 단", "빨간 겨울 코트.");

    public static final Item CHRISTMAS_SWEATER = cloth("christmas_sweater",
            multicolor("크리스마스 니트", 0x6FD08A, 0xFF7A7A, 0xFFFFFF),
            EquipmentSlot.CHEST, "눈꽃 무늬 띠를 두른 초록 스웨터.", "밑단과 소매는 빨강 · 흰 지그재그.");

    public static final Item FROST_VEST = cloth("frost_vest", multicolor("서리 조끼", 0xBFE6FF, 0xFFFFFF, 0x9FD4FF),
            EquipmentSlot.CHEST, "얼음 결정 무늬의 하늘색 조끼.", "목둘레에 흰 털을 둘렀습니다.");

    public static final Item SANTA_PANTS = cloth("santa_pants", multicolor("산타 바지", 0xFF6A6A, 0xFFFFFF),
            EquipmentSlot.LEGS, "흰 털 밑단을 단 빨간 바지.");

    public static final Item CANDY_LEGGINGS = cloth("candy_leggings", multicolor("사탕 줄무늬 레깅스", 0xFF6A6A, 0xFFFFFF),
            EquipmentSlot.LEGS, "사탕 지팡이 같은 빨강 · 흰 줄무늬.");

    public static final Item SKI_PANTS = cloth("ski_pants", Component.literal("스키 바지").withStyle(style -> style.withColor(0x9AAEF0)),
            EquipmentSlot.LEGS, "무릎을 덧댄 남색 스키 바지.", "옆선에 흰 줄이 있습니다.");

    public static final Item SANTA_BOOTS = cloth("santa_boots", multicolor("산타 부츠", 0xFF6A6A, 0xFFFFFF),
            EquipmentSlot.FEET, "흰 털을 두른 검은 장화.");

    public static final Item POMPOM_BOOTS = cloth("pompom_boots", multicolor("방울 털부츠", 0xE8C89A, 0x8FB0FF),
            EquipmentSlot.FEET, "발목에 하늘색 방울을 단", "포근한 털부츠.");

    public static final Item REINDEER_BOOTS = cloth("reindeer_boots",
            Component.literal("순록 부츠").withStyle(style -> style.withColor(0xE0A670)),
            EquipmentSlot.FEET, "앞코가 발굽 모양인 갈색 털부츠.");

    public static final Item ICE_SKATES = cloth("ice_skates", multicolor("스케이트", 0xFFFFFF, 0xBFE6FF),
            EquipmentSlot.FEET, "은빛 날을 단 흰 스케이트화.");

    // =========================
    // 발자국 부적 — 걸을 때 발밑에 파티클
    //
    // 0.7.0 부터 부적은 아이템이 아니라 사람에게 붙는다 — 상점에서 사면 해금되고, 인벤토리 화면의 발자국 단추에서
    // 모양을 고르고 켜고 끈다(10-10 사용자). 기능은 kr.servermod.cosmetic.FootstepManager.
    // 아이템은 상점 아이콘으로 쓰고, 그 전에 산 부적은 우클릭(또는 단추)하면 해금으로 옮겨진다.
    // 그림은 인벤토리 단추와 같은 맨발 한 쌍(10-11 사용자: 아이콘도 바꿔 — tools/footstepbutton/draw.py). 켜짐을 보여 주던
    // 반짝임은 뺐다.
    // =========================

    public static final Item FOOTSTEP_CHARM = register(
            "footstep_charm", Component.literal("발자국").withStyle(ChatFormatting.GOLD),
            1, List.of("걸을 때 발밑에 발자국이 남습니다.", "인벤토리의 발자국 단추로 모양을 고르고 켜고 끕니다"));

    // =========================
    // 배낭(11-03 테스터 요청) — 발자국처럼 사람에게 붙는 해금. 상점에서 사면 인벤토리 화면에 배낭 단추가 생긴다.
    // 아이템은 상점 아이콘으로만 쓴다. 기능은 kr.servermod.backpack.Backpack, 그림은 tools/backpackbutton/draw.py(단추와 같은 그림).
    // =========================

    public static final Item BACKPACK = register(
            "backpack", Component.literal("배낭").withStyle(style -> style.withColor(0xC8925A)),
            1, List.of("27칸짜리 보관함입니다. 죽어도 안의 물건은 그대로 남습니다.", "인벤토리의 배낭 단추로 엽니다"));

    // =========================
    // 강화 망치 — 인챈트를 바닐라 최대 레벨 너머로 올린다
    //
    // 모루 창의 옆 탭으로 추가 강화 창을 연다(11-16 — 그 전엔 보조 손에 들고 모루를 눌렀다. 강화석 + 마법부여대와 같은 규칙).
    // 코인은 망치를 살 때 빠진다 — 강화 자체는 망치와 경험치만 쓴다. 기능은 kr.servermod.reinforce.
    // =========================

    public static final Item REINFORCE_HAMMER = register(
            "reinforce_hammer", "강화 망치", ChatFormatting.GOLD,
            List.of("모루 창 오른쪽의 망치 탭을 누르면", "가방 속 도구의 인챈트를 최대 레벨 너머로 강화합니다."));

    // =========================
    // 특수 소모품 — 귀환 주문서, 경험치 구슬
    // =========================

    /** 기능은 kr.servermod.consumable.ReturnScrollManager (우클릭 → 스폰/침대 고르기 → 3초 뒤 이동). */
    public static final Item RETURN_SCROLL = register(
            "return_scroll", Component.literal("귀환 주문서").withStyle(style -> style.withColor(0x8FA8FF)), 64,
            List.of("우클릭하면 스폰이나 내 침대로 돌아갑니다", "3초 동안 움직이거나 맞으면 취소됩니다."));

    /** 구슬 하나에 오르는 레벨. 강화·마법부여대·모루 비용이 전부 레벨이라 점수가 아니라 레벨로 준다. */
    public static final int EXP_BOTTLE_LEVELS = 5;

    /** 한 번 쓰고 다음까지 — 우클릭을 누르고 있으면 바닐라가 4틱마다 다시 쓰게 해서, 한 묶음이 순식간에 사라지지 않게. */
    public static final int EXP_ORB_COOLDOWN_TICKS = 10;

    /**
     * 경험치 구슬(11-20 사용자 "경험치 병 -> 경험치 구슬로 디자인, 우클릭 시 바로 사용"). 바닐라 경험치 병(던지면 구슬 3~11개가
     * 랜덤으로)과 다르다 — 우클릭하는 순간 정해진 레벨이 오른다. 그 전엔 1초 동안 마시는 병이었다.
     * <p>아이템 번호는 {@code exp_bottle} 그대로 — 가방 · 상점 설정 · 시즌패스 보상에 있던 병이 그대로 구슬이 된다.
     */
    public static final Item EXP_BOTTLE = register(
            "exp_bottle", Component.literal("경험치 구슬").withStyle(style -> style.withColor(0x9CFF5A)),
            new Item.Properties(),
            64, List.of("우클릭하면 레벨이 " + EXP_BOTTLE_LEVELS + " 오릅니다."),
            ExpOrbItem::new);

    /**
     * 사탕 지팡이 손에 쥐었을 때 — 나무 검과 같은 공격력 4 · 공격 속도 1.6(기본 1 · 4 에서 더하고 뺀다).
     * 유료 아이템이라 나무 검보다 세면 돈 주고 앞서는 셈이 된다. 내구도·쓸어 베기·막기는 없다.
     */
    private static Item.Properties candyCaneProperties() {
        return new Item.Properties().attributes(ItemAttributeModifiers.builder()
                .add(Attributes.ATTACK_DAMAGE, new AttributeModifier(
                                Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "candy_cane_attack_damage"),
                                3.0, AttributeModifier.Operation.ADD_VALUE),
                        EquipmentSlotGroup.MAINHAND)
                .add(Attributes.ATTACK_SPEED, new AttributeModifier(
                                Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "candy_cane_attack_speed"),
                                -2.4, AttributeModifier.Operation.ADD_VALUE),
                        EquipmentSlotGroup.MAINHAND)
                .build());
    }

    // =========================
    // 원정 이야기 물건(10-29 프롤로그) — 받은 사람에게 귀속, 버리거나 잃어버려도 돌아온다. 기능은 kr.servermod.story.StoryItems.
    // 지도 · 일기장은 우클릭하면 창(지도 = 단서, 일기장 = 젖은 한 장). 채집 가위는 스토리 모드(모험 모드)에서도 켈프 · 항아리만은
    // 캘 수 있다(바닐라 can_break — 10-29 사용자). 그림은 아직 바닐라 그림을 빌려 쓴다.
    // =========================

    public static final Item STORY_MAP = register(
            "story_map", Component.literal("미상의 지도").withStyle(style -> style.withColor(0xE8C987)), 1,
            List.of("우클릭하면 지도를 펼칩니다", "기호를 누르면 풀린 단서를 볼 수 있습니다."));

    public static final Item STORY_DIARY = register(
            "story_diary", Component.literal("젖은 일기장").withStyle(style -> style.withColor(0xC9A46A)), 1,
            List.of("우클릭하면 일기장을 읽습니다", "물에 젖어 군데군데 번지고 찢겨 있습니다."));

    /** 2장 동굴에서 줍는 검은 두건 무리의 지도(11-24) — 우클릭하면 3번 캠프를 치려고 그린 그림. */
    public static final Item STORY_ATTACK_MAP = register(
            "story_attack_map", Component.literal("낯선 지도").withStyle(style -> style.withColor(0xB8A07A)), 1,
            List.of("우클릭하면 지도를 펼칩니다", "동굴에서 주운, 누군가 그린 3번 캠프 지도입니다."));

    public static final Item HARVEST_SHEARS = register(
            "harvest_shears", Component.literal("채집 가위").withStyle(style -> style.withColor(0x9FD8B0)),
            new Item.Properties().component(DataComponents.CAN_BREAK, new AdventureModePredicate(List.of(
                    BlockPredicate.Builder.block().of(BuiltInRegistries.BLOCK, Blocks.KELP, Blocks.KELP_PLANT, Blocks.DECORATED_POT)
                            .build()))),
            1, List.of("원정 중에도 켈프와 항아리는 캘 수 있습니다.", "원정이 끝나면 돌려줍니다."));

    public static final Item LAMP_OIL = register(
            "lamp_oil", Component.literal("등불 기름").withStyle(style -> style.withColor(0xF2B84B)), 16,
            List.of("오래된 항아리에 남아 있던 기름."));

    public static final Item RUSTY_KEY = register(
            "rusty_key", Component.literal("녹슨 열쇠").withStyle(style -> style.withColor(0xB0703A)), 1,
            List.of("얼어붙은 선원이 쥐고 있던 열쇠.", "어느 문에 맞는 걸까?"));

    /** 6장 「별우물」(12-04) — 별우물 문을 여는 고리 셋. 단비 · 선발대 것을 받고, 셋째는 까마귀단 우두머리가 떨군다. */
    public static final Item STAR_RING = register(
            "star_ring", Component.literal("별지기 고리").withStyle(style -> style.withColor(0xB8D8F2)), 3,
            List.of("안쪽에 별 하나가 새겨진 쇠고리.", "셋을 모으면 별우물 문이 열린다고 한다."));

    private ModItems() {
    }

    /** 정적 필드 초기화를 강제해 등록을 일으킨다. 모드 초기화에서 한 번 부른다. */
    public static void init() {

        registerCreativeTab();

        StartupLog.add("아이템", "강화석 3 · 바람개비 " + PINWHEELS.size() + " · 머리 코스메틱 " + (3 + ANIMAL_EARS.size())
                + " · 지팡이 2 · 시즌패스(손 3 · 머리 4) · 발자국 부적 · 배낭 · 강화 망치 · 귀환 주문서 · 경험치 구슬 · 원정 물건 4");
    }

    /**
     * 크리에이티브 인벤토리의 "서버 아이템" 탭.
     *
     * <p>크리에이티브 검색은 <b>어느 탭에든 들어 있는 아이템만</b> 찾는다. 탭이 없어서 모드 아이템이
     * 검색에 안 떴고, /give 로만 받을 수 있었다(2026-09-24 사용자 요청).
     *
     * <p>목록을 손으로 적지 않고 우리 네임스페이스에 등록된 아이템을 전부 담는다 — 새 아이템을
     * 만들면 저절로 들어간다. 순서는 등록 순서. 클라이언트도 이 탭을 알아야 보이는데, init() 은
     * 서버·클라이언트 양쪽에서 불린다.
     */
    private static void registerCreativeTab() {

        ResourceKey<CreativeModeTab> key = ResourceKey.create(Registries.CREATIVE_MODE_TAB,
                Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "items"));

        CreativeModeTab tab = FabricCreativeModeTab.builder()
                .title(Component.literal("서버 아이템"))
                .icon(() -> new ItemStack(PINWHEEL_RAINBOW))
                .displayItems((parameters, output) -> {
                    for (Item item : BuiltInRegistries.ITEM) {
                        if (BuiltInRegistries.ITEM.getKey(item).getNamespace().equals(ServerMod.MOD_ID)) {
                            output.accept(item);
                        }
                    }
                })
                .build();

        Registry.register(BuiltInRegistries.CREATIVE_MODE_TAB, key, tab);
    }

    /** 강화석 계열인지 (마법부여대 가로채기 판정용). */
    public static boolean isEnchantStone(ItemStack stack) {
        return stack.is(ENCHANT_STONE) || stack.is(PROCESSED_ENCHANT_STONE);
    }

    private static Item register(String path, String name, ChatFormatting color,
                                 List<String> lore) {
        return register(path, Component.literal(name).withStyle(color), 64, lore);
    }

    /** 한 색짜리 바람개비. 이름 색은 텍스처의 밝은 쪽 날개 색과 같다. */
    private static Item pinwheel(String color, String name, int rgb) {
        return register("pinwheel_" + color,
                Component.literal(name).withStyle(style -> style.withColor(rgb)), 1,
                List.of("들고 있으면 바람을 받아 돌아갑니다."));
    }

    /** 시즌패스 겨울 옷 — 장비 모양 이름은 아이템 이름과 같다. 설명 끝에 장식품 칸 안내 한 줄. */
    private static Item cloth(String path, Component name, EquipmentSlot slot, String... lore) {
        ResourceKey<net.minecraft.world.item.equipment.EquipmentAsset> asset = ResourceKey.create(
                net.minecraft.world.item.equipment.EquipmentAssets.ROOT_ID,
                Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, path));
        List<String> lines = new java.util.ArrayList<>(List.of(lore));
        lines.add("장식품 칸에 넣으면 갑옷 대신 보입니다.");
        return register(path, name, new Item.Properties().component(DataComponents.EQUIPPABLE,
                net.minecraft.world.item.equipment.Equippable.builder(slot).setAsset(asset)
                        .setEquipSound(SoundEvents.ARMOR_EQUIP_LEATHER).build()), 1, lines);
    }

    /** 동물 귀 머리띠. 이름 색은 귀 털색에서 따왔다(검은 고양이는 읽히게 밝은 회보라). */
    private static Item ears(String path, String name, int rgb) {
        return register(path, Component.literal(name).withStyle(style -> style.withColor(rgb)),
                new Item.Properties().equippable(EquipmentSlot.HEAD), 1,
                List.of("머리에 쓰면 귀가 쫑긋 섭니다."));
    }

    /** 글자마다 색을 돌려 입힌다. 띄어쓰기는 색을 쓰지 않는다. */
    private static Component multicolor(String text, int... colors) {

        MutableComponent name = Component.empty();
        int next = 0;

        for (int i = 0; i < text.length(); i++) {

            String letter = String.valueOf(text.charAt(i));

            if (letter.isBlank()) {
                name.append(Component.literal(letter));
                continue;
            }

            int rgb = colors[next++ % colors.length];
            name.append(Component.literal(letter).withStyle(style -> style.withColor(rgb)));
        }

        return name;
    }

    private static Item register(String path, Component name, int maxStack, List<String> lore) {
        return register(path, name, new Item.Properties(), maxStack, lore);
    }

    private static Item register(String path, Component name, Item.Properties properties,
                                 int maxStack, List<String> lore) {
        return register(path, name, properties, maxStack, lore, NamedItem::new);
    }

    private static Item register(String path, Component name, Item.Properties properties,
                                 int maxStack, List<String> lore,
                                 BiFunction<Item.Properties, Component, Item> factory) {

        ResourceKey<Item> key = ResourceKey.create(Registries.ITEM,
                Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, path));

        Item item = factory.apply(properties
                .setId(key)
                .stacksTo(maxStack)
                .component(DataComponents.LORE, new ItemLore(lore.stream()
                        .map(line -> (Component) Component.literal(line)
                                .withStyle(style -> style
                                        .withColor(ChatFormatting.GRAY)
                                        .withItalic(false)))
                        .toList())),
                name);

        return Registry.register(BuiltInRegistries.ITEM, key, item);
    }

    /**
     * 이름을 직접 들고 있는 아이템.
     *
     * <p><b>26.2 에서 {@code Properties.component(ITEM_NAME, ...)} 은 아무 소용이 없다.</b>
     * {@code Item} 생성자가 {@code finalizeInitializer} 로
     * {@code 내가 넣은 것 .andThen(ITEM_NAME = translatable(descriptionId))} 를 만들어서,
     * 바닐라 기본값이 <b>뒤에 붙어 내 값을 덮어쓴다</b>. 그래서 아이템 이름이
     * {@code item.log_servermod.enchant_stone} 같은 번역 키로 그대로 나온다.
     * (모델 경로가 저절로 맞았던 것도 같은 자리에서 ITEM_MODEL 을 넣어주기 때문이다.)
     *
     * <p>언어 파일로 해결할 수도 있지만 그러면 색을 못 넣는다. 레거시의 색 구분
     * (강화석 하늘색 / 파편 노랑 / 가공 보라)을 살리려고 {@link #getName} 을 덮었다.
     * 모루로 이름을 바꾸면 CUSTOM_NAME 이 먼저 걸리므로 그쪽은 그대로 동작한다.
     */
    private static class NamedItem extends Item {

        private final Component name;

        private NamedItem(Properties properties, Component name) {
            super(properties);
            this.name = name;
        }

        @Override
        public Component getName(ItemStack stack) {
            return name;
        }
    }

    /**
     * 우클릭하는 순간 레벨을 올리고 하나를 줄인다(창작 모드는 안 줄어든다 — {@link ItemStack#consume}).
     * 쓰고 나면 {@link #EXP_ORB_COOLDOWN_TICKS} 동안 쉰다 — 바닐라가 쉬는 동안엔 use 를 부르지 않는다. 시험도 부른다({@link #useExpOrb}).
     */
    private static final class ExpOrbItem extends NamedItem {

        private ExpOrbItem(Properties properties, Component name) {
            super(properties, name);
        }

        @Override
        public InteractionResult use(Level level, Player player, InteractionHand hand) {
            ItemStack stack = player.getItemInHand(hand);
            if (player instanceof ServerPlayer server) {
                useExpOrb(server, stack);
            } else {
                player.getCooldowns().addCooldown(stack, EXP_ORB_COOLDOWN_TICKS);
            }
            return InteractionResult.SUCCESS;
        }
    }

    /** 경험치 구슬 하나를 쓴다 — 레벨 · 소리 · 하나 줄이기 · 쉬는 시간. 쉬는 중이면 false. */
    public static boolean useExpOrb(ServerPlayer player, ItemStack stack) {
        if (!stack.is(EXP_BOTTLE) || player.getCooldowns().isOnCooldown(stack)) {
            return false;
        }
        player.giveExperienceLevels(EXP_BOTTLE_LEVELS);
        // 머리 위에서 — 발치에서 내면 한쪽 귀로 쏠린다(gui/Sounds)
        kr.servermod.gui.Sounds.toPlayer(player, SoundEvents.EXPERIENCE_ORB_PICKUP, 0.5f, 1.2f);
        kr.servermod.gui.Sounds.toPlayer(player, SoundEvents.PLAYER_LEVELUP, 0.6f, 1.0f);
        player.getCooldowns().addCooldown(stack, EXP_ORB_COOLDOWN_TICKS);
        stack.consume(1, player);
        return true;
    }
}
