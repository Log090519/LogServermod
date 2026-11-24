package kr.servermod.pass;

import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * 진짜 아이템인 겨울 꾸미기 — 손에 드는 것({@link WinterHeld}) · 머리 장식({@link WinterHead}) · 옷({@link WinterCloth}, 1.7.0).
 *
 * <p>그래서 <b>받은 사람에게 귀속</b>된다. 아이템에 주인을 적어 두고, 다른 사람 가방(머리 칸 포함)에 들어가면
 * {@link WinterCosmetics#checkItems} 가 1초 안에 지운다. 돈 낸 사람만 갖는 물건이 남에게 퍼지면 값어치가 떨어진다
 * (10-04 사용자). 대신 주인은 잃어버려도 패스 창의 "겨울 꾸미기"에서 몇 번이든 다시 꺼낼 수 있다.
 */
public interface WinterItem extends WinterCosmetic {

    /** 아이템 CUSTOM_DATA 에 적는 주인 UUID. */
    String OWNER_KEY = "log_servermod_owner";

    Item item();

    WinterCosmetics.Kind kind();

    /** 창 아이콘도 진짜 아이템 — 그린 모양이 그대로 보인다. */
    @Override
    default Item icon() {
        return item();
    }

    /** 손에 쥐거나 써 보면 되니 따로 보여 줄 게 없다. */
    @Override
    default void preview(ServerLevel level, Vec3 feet) {
    }

    /** 이 사람에게 귀속된 새 아이템. 설명 끝에 누구 것인지 한 줄 붙는다. */
    default ItemStack stackFor(ServerPlayer owner) {

        ItemStack stack = new ItemStack(item());

        CompoundTag tag = new CompoundTag();
        tag.putString(OWNER_KEY, owner.getUUID().toString());
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));

        List<Component> lore = new ArrayList<>(stack.getOrDefault(DataComponents.LORE, ItemLore.EMPTY).lines());
        lore.add(Component.literal(owner.getName().getString() + " 님 전용 · 남에게 가면 사라집니다")
                .withStyle(style -> style.withColor(ChatFormatting.DARK_AQUA).withItalic(false)));
        stack.set(DataComponents.LORE, new ItemLore(lore));

        return stack;
    }

    /** 귀속된 주인. 귀속 표시가 없으면(관리자가 /give 로 만든 것 등) null. */
    static UUID owner(ItemStack stack) {

        CustomData data = stack.get(DataComponents.CUSTOM_DATA);

        if (data == null || of(stack) == null) {
            return null;
        }

        try {
            return data.copyTag().getString(OWNER_KEY).map(UUID::fromString).orElse(null);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /** 이 아이템이 겨울 꾸미기 아이템이면 그것. 아니면 null. */
    static WinterItem of(ItemStack stack) {

        for (WinterItem each : WinterHeld.values()) {
            if (stack.is(each.item())) {
                return each;
            }
        }

        for (WinterItem each : WinterHead.values()) {
            if (stack.is(each.item())) {
                return each;
            }
        }

        for (WinterItem each : WinterCloth.values()) {
            if (stack.is(each.item())) {
                return each;
            }
        }

        return null;
    }
}
