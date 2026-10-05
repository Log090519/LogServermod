package kr.servermod.pass;

import kr.servermod.enchant.ModItems;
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
 * 시즌패스(겨울) 손에 드는 것. 다른 겨울 꾸미기와 달리 진짜 아이템이다 — 손에 들어야 하니까.
 *
 * <p>그래서 <b>받은 사람에게 귀속</b>된다. 아이템에 주인을 적어 두고, 다른 사람 가방에 들어가면
 * {@link WinterCosmetics} 가 1초 안에 지운다. 돈 낸 사람만 갖는 물건이 남에게 퍼지면 값어치가 떨어진다
 * (10-04 사용자). 대신 주인은 잃어버려도 패스 창의 "겨울 꾸미기"에서 몇 번이든 다시 꺼낼 수 있다.
 *
 * <p>상점에도 바람개비·지팡이가 있어서 모양부터 다르게 했다(사용자 취향) — 눈꽃 바람개비는 날개 넷이 아니라
 * 가지 여섯 눈꽃, 눈사람 지팡이는 상점 지팡이(100번 쓰면 끝)와 달리 무한이고 하는 일도 다르다.
 * 원래 셋째는 "눈보라 지팡이"였는데 입장 연출 [눈보라]와 이름·효과가 겹쳐(재탕) 눈사람으로 바꿨다(10-05).
 *
 * <p>{@link #id} 는 DB 에 저장된다. 배포한 뒤로는 바꾸지 말 것.
 */
public enum WinterHeld implements WinterCosmetic {

    CANDY_CANE("candy_cane", "사탕 지팡이", ModItems.CANDY_CANE),
    SNOWFLAKE_PINWHEEL("snowflake_pinwheel", "눈꽃 바람개비", ModItems.SNOWFLAKE_PINWHEEL),
    SNOWMAN_WAND("snowman_wand", "눈사람 지팡이", ModItems.SNOWMAN_WAND);

    /** 아이템 CUSTOM_DATA 에 적는 주인 UUID. */
    private static final String OWNER_KEY = "log_servermod_owner";

    private final String id;
    private final String displayName;
    private final Item item;

    WinterHeld(String id, String displayName, Item item) {
        this.id = id;
        this.displayName = displayName;
        this.item = item;
    }

    @Override
    public String id() {
        return id;
    }

    @Override
    public String displayName() {
        return displayName;
    }

    /** 창 아이콘도 진짜 아이템 — 그린 모양이 그대로 보인다. */
    @Override
    public Item icon() {
        return item;
    }

    public Item item() {
        return item;
    }

    /** 손에 쥐어 보면 되니 따로 보여 줄 게 없다. */
    @Override
    public void preview(ServerLevel level, Vec3 feet) {
    }

    /** 이 사람에게 귀속된 새 아이템. 설명 끝에 누구 것인지 한 줄 붙는다. */
    public ItemStack stackFor(ServerPlayer owner) {

        ItemStack stack = new ItemStack(item);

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
    public static UUID owner(ItemStack stack) {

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

    /** 이 아이템이 손에 드는 겨울 꾸미기면 그것. 아니면 null. */
    public static WinterHeld of(ItemStack stack) {

        for (WinterHeld held : values()) {
            if (stack.is(held.item)) {
                return held;
            }
        }

        return null;
    }
}
