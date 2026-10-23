package kr.servermod.shop;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;

import java.util.List;

/**
 * 낚시꾼(10-24 사용자 "어류 판매랑 낚싯대 구매 등 물고기 관련 기능을 낚시터로 옮길게") — 낚시꾼에게서 사는 물건과 값.
 * 어류 판매는 일반 상점에서 빠져 낚시꾼으로 왔다(값 · 하루 판매량은 상점 설정 그대로, {@link ShopCatalog#FISH}).
 *
 * <p>값은 사용자가 정했다(10-24): 낚싯대 1,000 · 마법부여 낚싯대 15,000("5배 이상의 값어치") · 보트 100 · 물고기 양동이 500.
 * 마법부여는 I 단계만 — 더 높은 건 마법부여대 · 추가 강화의 몫. 상점 설정 파일이 아니라 여기서 바꾼다.
 */
public final class FishingCatalog {

    /**
     * 낚시꾼 물건 하나.
     *
     * @param variant 같은 아이템의 다른 판("lure" · "luck" — 마법부여 낚싯대). 보통은 빈 글자
     */
    public record Offer(Item item, String variant, long price) {
    }

    private FishingCatalog() {
    }

    /** 창에 놓이는 순서 그대로. 필드로 두지 않는 이유는 {@code ShopWindow#sellLists} 와 같다(초기화 순서). */
    public static List<Offer> offers() {
        return List.of(
                new Offer(Items.FISHING_ROD, "", 1_000),
                new Offer(Items.FISHING_ROD, "lure", 15_000),
                new Offer(Items.FISHING_ROD, "luck", 15_000),
                new Offer(Items.OAK_BOAT, "", 100),
                new Offer(Items.COD_BUCKET, "", 500),
                new Offer(Items.SALMON_BUCKET, "", 500),
                new Offer(Items.TROPICAL_FISH_BUCKET, "", 500),
                new Offer(Items.PUFFERFISH_BUCKET, "", 500));
    }

    public static Offer find(Item item, String variant) {
        for (Offer offer : offers()) {
            if (offer.item() == item && offer.variant().equals(variant)) {
                return offer;
            }
        }
        return null;
    }

    /** 실제로 주는(그리고 창에 보이는) 물건 — 마법부여 낚싯대는 I 단계를 붙인다. */
    public static ItemStack stack(Item item, String variant, HolderLookup.Provider registries) {
        ItemStack stack = new ItemStack(item);
        ResourceKey<Enchantment> enchant = enchantment(variant);
        if (enchant != null) {
            registries.lookupOrThrow(Registries.ENCHANTMENT).get(enchant).ifPresent(holder -> stack.enchant(holder, 1));
        }
        return stack;
    }

    /** 창 · 메시지에 보이는 이름. */
    public static Component name(Item item, String variant) {
        return switch (variant) {
            case "lure" -> Component.literal("낚싯대 · 미끼 I");
            case "luck" -> Component.literal("낚싯대 · 바다의 행운 I");
            default -> ShopCatalog.buyName(item);
        };
    }

    private static ResourceKey<Enchantment> enchantment(String variant) {
        return switch (variant) {
            case "lure" -> Enchantments.LURE;
            case "luck" -> Enchantments.LUCK_OF_THE_SEA;
            default -> null;
        };
    }
}
