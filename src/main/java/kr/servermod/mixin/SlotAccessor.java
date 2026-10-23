package kr.servermod.mixin;

import net.minecraft.world.inventory.Slot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

/** 칸 자리 바꾸기 — 바닐라는 final 이다. 인벤토리 새 창(client/InventoryLayout)이 칸을 A안 자리로 옮긴다. 클라이언트 전용. */
@Mixin(Slot.class)
public interface SlotAccessor {

    @Mutable
    @Accessor("x")
    void servermod$setX(int x);

    @Mutable
    @Accessor("y")
    void servermod$setY(int y);
}
