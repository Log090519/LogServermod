package kr.servermod.mixin;

import net.minecraft.world.entity.Display;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** 아이템 표시 엔티티에 보여 줄 아이템 넣기 — 바닐라에선 private. {@link DisplayAccessor} 와 같은 이유. */
@Mixin(Display.ItemDisplay.class)
public interface ItemDisplayAccessor {

    @Invoker("setItemStack")
    void servermod$setItemStack(ItemStack stack);

    /** 시험용 — 지금 보여 주는 아이템(트리 단계 모델 확인). */
    @Invoker("getItemStack")
    ItemStack servermod$getItemStack();
}
