package kr.servermod.dev;

import kr.servermod.admin.AdminLog;
import kr.servermod.dev.SelfTest.Bot;
import kr.servermod.dev.SelfTest.Report;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.protocol.game.ServerboundSetCreativeModeSlotPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.permissions.LevelBasedPermissionSet;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

/**
 * /selftest adminlog — 운영자 기록({@link AdminLog}, 11-13 사용자 "만들어둬"). 진짜 명령 길({@code performPrefixedCommand} → 믹스인)로
 * 친 것이 속성까지 그대로 적히는지, 운영자가 아닌 사람 · 귓속말은 안 적는지, IP 꼴은 가리는지, 창작 가방에서 꺼낸 것(진짜 신호 처리
 * 함수로) · 창작 모루 결과가 적히는지 본다.
 */
final class AdminLogTest {

    private AdminLogTest() {
    }

    static int run(CommandSourceStack source) {

        Report report = new Report(source);
        ServerLevel level = source.getServer().overworld();
        String tag = "t" + Long.toHexString(System.nanoTime() & 0xFFFFFF);
        Bot op = new Bot(level, UUID.randomUUID(), "AdminBot");
        Bot plain = new Bot(level, UUID.randomUUID(), "PlainBot");
        op.setPos(0.5, 100, 0.5);
        CommandSourceStack opSource = op.createCommandSourceStack().withPermission(LevelBasedPermissionSet.GAMEMASTER);
        var commands = source.getServer().getCommands();

        // ---- 운영자 명령 — 속성까지 그대로 ----
        int before = lines().size();
        commands.performPrefixedCommand(opSource,
                "give AdminBot minecraft:elytra[minecraft:unbreakable={},minecraft:custom_name=\"" + tag + "\"] 1");
        List<String> after = lines();
        String last = after.isEmpty() ? "" : after.getLast();
        report.check("운영자 /give 가 친 그대로(부서지지 않음 · 이름까지) · 이름 · 좌표 · 게임 모드와 함께 적힘",
                after.size() == before + 1 && last.contains("명령 AdminBot") && last.contains("unbreakable") && last.contains(tag)
                        && last.contains("0, 100, 0") && last.contains("["));

        // ---- 안 적는 것 · 가리는 것 ----
        before = lines().size();
        commands.performPrefixedCommand(plain.createCommandSourceStack(), "help " + tag);
        commands.performPrefixedCommand(opSource, "msg PlainBot " + tag);
        commands.performPrefixedCommand(opSource, "minecraft:tell PlainBot " + tag);
        boolean quiet = lines().size() == before;
        commands.performPrefixedCommand(opSource, "say " + tag + " 123.45.67.89");
        last = lines().getLast();
        report.check("운영자 아닌 사람 · 귓속말(msg · tell)은 안 적고, IP 꼴은 가림",
                quiet && last.contains(tag) && last.contains("(IP)") && !last.contains("123.45.67.89"));

        // ---- 창작 가방에서 꺼냄(진짜 신호 처리 함수) · 같은 것은 10분에 한 번 ----
        op.setGameMode(GameType.CREATIVE);
        ItemStack sword = new ItemStack(Items.STICK);
        sword.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal(tag + "c"));
        before = lines().size();
        op.connection.handleSetCreativeModeSlot(new ServerboundSetCreativeModeSlotPacket(36, sword.copy()));
        int once = lines().size();
        op.connection.handleSetCreativeModeSlot(new ServerboundSetCreativeModeSlotPacket(37, sword.copy()));
        last = lines().getLast();
        report.check("창작 가방에서 꺼낸 것을 속성까지 적음 · 같은 것을 또 옮기면 안 적음",
                once == before + 1 && lines().size() == once && last.contains("창작칸 AdminBot") && last.contains(tag + "c"));

        // ---- 창작 모루 결과 ----
        ItemStack elytra = new ItemStack(Items.ELYTRA);
        elytra.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal(tag + "a"));
        AdminLog.creativeAnvil(op, elytra);
        last = lines().getLast();
        report.check("창작 모루에서 꺼낸 결과를 속성까지 적음", last.contains("창작모루 AdminBot") && last.contains(tag + "a"));

        AdminLog.forget(op.getUUID());
        op.discard();
        plain.discard();
        report.check("파일: " + AdminLog.todayFileForTest().getFileName(), Files.exists(AdminLog.todayFileForTest()));
        return report.finish("운영자 기록");
    }

    private static List<String> lines() {
        Path file = AdminLog.todayFileForTest();
        try {
            return Files.exists(file) ? Files.readAllLines(file, StandardCharsets.UTF_8) : List.of();
        } catch (IOException e) {
            return List.of();
        }
    }
}
