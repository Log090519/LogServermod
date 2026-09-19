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

        Item item = new NamedItem(new Item.Properties()
                .setId(key)
                .component(DataComponents.LORE, new ItemLore(lore.stream()
                        .map(line -> (Component) Component.literal(line)
                                .withStyle(style -> style
                                        .withColor(ChatFormatting.GRAY)
                                        .withItalic(false)))
                        .toList())),
                Component.literal(name).withStyle(color));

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
    private static final class NamedItem extends Item {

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
}
