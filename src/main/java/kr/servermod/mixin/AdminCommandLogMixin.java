package kr.servermod.mixin;

import com.mojang.brigadier.ParseResults;
import kr.servermod.admin.AdminLog;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 운영자 기록({@link AdminLog}, 11-13) — 채팅창 명령 · 서버 콘솔 · RCON 은 모두 여기를 지난다. 친 글자 그대로 넘긴다.
 */
@Mixin(Commands.class)
public abstract class AdminCommandLogMixin {

    @Inject(method = "performCommand", at = @At("HEAD"))
    private void servermod$logAdminCommand(ParseResults<CommandSourceStack> parse, String command, CallbackInfo info) {
        try {
            AdminLog.command(parse.getContext().getSource(), command);
        } catch (RuntimeException ignored) {
            // 기록이 명령을 막으면 안 된다
        }
    }
}
