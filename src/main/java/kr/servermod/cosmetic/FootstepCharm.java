package kr.servermod.cosmetic;

import kr.servermod.enchant.ModItems;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

/**
 * 0.7.0 전에 산 발자국 부적 <b>아이템</b>의 설정 — 무슨 모양인지, 켜졌는지.
 *
 * <p>그때는 설정을 부적 자체(CUSTOM_DATA)에 담았다. 0.7.0 부터 부적은 사람에게 붙고(설정은 DB,
 * {@link FootstepManager}), 이 클래스는 남아 있는 옛 아이템을 해금으로 옮길 때 설정을 읽는 데만 쓴다.
 * 아이템 자체는 상점 아이콘으로도 쓰여서 등록은 그대로다({@link ModItems#FOOTSTEP_CHARM}).
 *
 * <p>아무것도 저장되지 않은 부적은 "하트, 켜짐"이었다. 시즌패스 발도장을 골라 둔 부적이면 그 발도장 id 가 들어 있다.
 */
public final class FootstepCharm {

    private static final String KEY_EFFECT = "footstep_effect";
    private static final String KEY_ON = "footstep_on";

    private FootstepCharm() {
    }

    public static boolean is(ItemStack stack) {
        return !stack.isEmpty() && stack.is(ModItems.FOOTSTEP_CHARM);
    }

    private static CompoundTag data(ItemStack stack) {
        return stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
    }

    /** 상점 모양 id 또는 시즌패스 발도장 id. 그대로 옮긴다 — 찍을 때 다시 가려 본다. */
    static String effectId(ItemStack stack) {
        return data(stack).getStringOr(KEY_EFFECT, FootstepEffect.HEART.id());
    }

    static boolean enabled(ItemStack stack) {
        return data(stack).getBooleanOr(KEY_ON, true);
    }

    /** 시험용 — 0.7.0 전 부적 아이템 그대로(설정이 박힌 것). */
    public static ItemStack legacy(String effectId, boolean on) {
        ItemStack stack = new ItemStack(ModItems.FOOTSTEP_CHARM);
        CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> {
            tag.putString(KEY_EFFECT, effectId);
            tag.putBoolean(KEY_ON, on);
        });
        return stack;
    }
}
