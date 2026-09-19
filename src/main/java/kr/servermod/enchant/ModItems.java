package kr.servermod.enchant;

import kr.servermod.ServerMod;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemLore;

import java.util.List;

/**
 * 모드가 추가하는 아이템.
 *
 * <p>레거시는 자수정 조각에 PDC 태그와 커스텀 모델 데이터를 붙여 흉내냈는데, 그 탓에
 * <b>평범한 자수정 조각이 레시피에 통과하는 구멍</b>과 <b>레시피북에 "자수정 조각"으로만
 * 표시되는 문제</b>가 생겨 리스너 세 개로 막고 있었다. 모드에서는 별개의 아이템으로
 * 등록하므로 둘 다 애초에 발생하지 않는다.
 */
public final class ModItems {

    public static final Item ENCHANT_STONE_FRAGMENT = register(
            "enchant_stone_fragment", "강화석 파편", ChatFormatting.YELLOW,
            List.of("자수정 군집과 함께 제작대에서 조합하면", "강화석으로 완성됩니다."));

    public static final Item ENCHANT_STONE = register(
            "enchant_stone", "강화석", ChatFormatting.AQUA,
            List.of("마법부여대에서 특별한 힘을 부여할 때 사용됩니다."));

    public static final Item PROCESSED_ENCHANT_STONE = register(
            "processed_enchant_stone", "가공된 강화석", ChatFormatting.LIGHT_PURPLE,
            List.of("마법부여대에서 특별한 힘을 부여할 때 사용됩니다.",
                    "강화석보다 좋은 결과가 나올 확률이 높습니다."));

    private ModItems() {
    }

    /** 정적 필드 초기화를 강제해 등록을 일으킨다. 모드 초기화에서 한 번 부른다. */
    public static void init() {
        ServerMod.LOGGER.info("아이템 3종을 등록했습니다.");
    }

    /** 강화석 계열인지 (마법부여대 가로채기 판정용). */
    public static boolean isEnchantStone(ItemStack stack) {
        return stack.is(ENCHANT_STONE) || stack.is(PROCESSED_ENCHANT_STONE);
    }

    private static Item register(String path, String name, ChatFormatting color,
                                 List<String> lore) {

        ResourceKey<Item> key = ResourceKey.create(Registries.ITEM,
                Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, path));

        // 이름과 설명을 아이템 자체에 박아둔다. 언어 파일을 따로 두지 않으므로
        // 클라이언트 언어 설정과 무관하게 항상 같은 이름으로 보인다.
        Item item = new Item(new Item.Properties()
                .setId(key)
                .component(DataComponents.ITEM_NAME,
                        Component.literal(name).withStyle(color))
                .component(DataComponents.LORE, new ItemLore(lore.stream()
                        .map(line -> (Component) Component.literal(line)
                                .withStyle(style -> style
                                        .withColor(ChatFormatting.GRAY)
                                        .withItalic(false)))
                        .toList())));

        return Registry.register(BuiltInRegistries.ITEM, key, item);
    }
}
