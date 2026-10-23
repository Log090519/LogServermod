package kr.servermod.mixin;

import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

import java.util.List;

/** 채팅 줄을 제자리에서 바꿔 쓰기 — 움직이는 시간 줄(client/LiveChat). 클라이언트 전용. */
@Mixin(ChatComponent.class)
public interface ChatComponentAccessor {

    @Accessor("allMessages")
    List<GuiMessage> servermod$allMessages();

    @Invoker("refreshTrimmedMessages")
    void servermod$refreshTrimmedMessages();
}
