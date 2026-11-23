package kr.servermod.fishing;

import kr.servermod.ServerMod;
import kr.servermod.StartupLog;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemLore;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * 새 물고기 아이템 등록({@link FishSpecies} 하나에 아이템 하나). {@code ModItems} 와 같은 까닭으로 서버 · 클라이언트 둘 다에서 부른다
 * — 레지스트리가 다르면 접속이 거부된다. 크리에이티브 "서버 아이템" 탭은 우리 이름공간을 통째로 담아서 저절로 들어간다.
 *
 * <p>먹을 수 없다 — 낚시꾼에게 파는 물건이다. 5만 잎짜리 황금 잉어를 실수로 먹으면 안 되니까. 대어는 반짝인다.
 */
public final class FishItems {

    /** 클래스가 처음 쓰일 때 한 번에 등록한다 — 상점 표(ShopCatalog)가 먼저 불러도 비지 않게. */
    private static final Map<FishSpecies, Item> ITEMS = new EnumMap<>(FishSpecies.class);

    static {
        for (FishSpecies species : FishSpecies.values()) {
            ITEMS.put(species, register(species));
        }
    }

    private FishItems() {
    }

    /** 모드 초기화에서 한 번 — 위 등록을 일으킨다. */
    public static void init() {
        StartupLog.add("물고기", "일반 " + regular().size() + " · 대어 " + big().size());
    }

    static Item item(FishSpecies species) {
        return ITEMS.get(species);
    }

    /** 일반 물고기(대어 빼고) — 판매 창 순서 그대로. */
    public static List<Item> regular() {
        List<Item> items = new ArrayList<>();
        for (FishSpecies species : FishSpecies.values()) {
            if (!species.tier.big()) {
                items.add(species.item());
            }
        }
        return items;
    }

    /** 대어 — 판매 창 순서 그대로. */
    public static List<Item> big() {
        List<Item> items = new ArrayList<>();
        for (FishSpecies species : FishSpecies.values()) {
            if (species.tier.big()) {
                items.add(species.item());
            }
        }
        return items;
    }

    /** 이름 — 전설(황금 잉어)은 글자마다 금빛을 번갈아. */
    public static Component name(FishSpecies species) {
        if (species.tier == FishSpecies.Tier.LEGEND) {
            MutableComponent name = Component.empty();
            int[] colors = {0xFFD84A, 0xFFF2A0, 0xFFB020};
            int next = 0;
            for (char letter : species.koreanName.toCharArray()) {
                int rgb = colors[next++ % colors.length];
                name.append(Component.literal(String.valueOf(letter)).withStyle(style -> style.withColor(rgb).withBold(true)));
            }
            return name;
        }
        MutableComponent name = Component.literal(species.koreanName).withStyle(style -> style.withColor(species.color));
        return species.tier.big() ? name.withStyle(ChatFormatting.BOLD) : name;
    }

    static List<String> lore(FishSpecies species) {
        List<String> lines = new ArrayList<>();
        lines.add(species.tier.label + " · " + species.habitat.label);
        lines.add(species.tier.big() ? "판정을 끝까지 버텨 낚은 대어." : "낚시로 낚은 물고기.");
        lines.add("마을 서쪽 낚시터의 낚시꾼에게 팔 수 있습니다.");
        return lines;
    }

    private static Item register(FishSpecies species) {

        ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, species.id));

        Item.Properties properties = new Item.Properties()
                .setId(key)
                .stacksTo(64)
                .component(DataComponents.LORE, new ItemLore(lore(species).stream()
                        .map(line -> (Component) Component.literal(line)
                                .withStyle(style -> style.withColor(ChatFormatting.GRAY).withItalic(false)))
                        .toList()));
        if (species.tier.big()) {
            properties.component(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
        }

        return Registry.register(BuiltInRegistries.ITEM, key, new FishItem(properties, name(species)));
    }

    /** 이름을 직접 들고 있는 아이템 — 까닭은 {@code ModItems.NamedItem}(26.2 에선 ITEM_NAME 이 덮어써진다). */
    private static final class FishItem extends Item {

        private final Component name;

        private FishItem(Properties properties, Component name) {
            super(properties);
            this.name = name;
        }

        @Override
        public Component getName(ItemStack stack) {
            return name;
        }
    }
}
