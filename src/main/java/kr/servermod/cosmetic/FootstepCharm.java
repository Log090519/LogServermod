package kr.servermod.cosmetic;

import kr.servermod.enchant.ModItems;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

/**
 * 발자국 부적의 설정 — 무슨 파티클인지, 켜졌는지.
 *
 * <p>설정을 플레이어가 아니라 <b>부적 자체</b>(CUSTOM_DATA)에 담는다. 그래서 DB 가 필요
 * 없고, 부적을 남에게 주면 설정도 같이 간다. 부적을 여러 개 가지면 각자 다른 파티클을
 * 걸어두고 바꿔 들 수도 있다.
 *
 * <p>아무것도 저장되지 않은 새 부적은 "하트, 켜짐"이다. 사자마자 바로 보이는 게 낫다.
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

    public static FootstepEffect effect(ItemStack stack) {
        return FootstepEffect.byId(data(stack).getStringOr(KEY_EFFECT, FootstepEffect.HEART.id()));
    }

    public static boolean enabled(ItemStack stack) {
        return data(stack).getBooleanOr(KEY_ON, true);
    }

    public static void setEffect(ItemStack stack, FootstepEffect effect) {
        CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.putString(KEY_EFFECT, effect.id()));
    }

    /**
     * 켜고 끈다. 반짝임도 같이 바꾼다.
     *
     * <p>반짝임은 아이템 기본값이 "켜짐"이라, 끌 때 컴포넌트를 <b>지우면 안 된다</b> —
     * 지우면 기본값(반짝임)으로 돌아간다. false 를 박아야 꺼진다.
     */
    public static void setEnabled(ItemStack stack, boolean on) {
        CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.putBoolean(KEY_ON, on));
        stack.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, on);
    }
}
