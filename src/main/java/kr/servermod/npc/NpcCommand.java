package kr.servermod.npc;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.tree.LiteralCommandNode;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.permissions.Permissions;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * 안내 주민 — 관리자 전용. 종류마다 자리 명령 한 벌({@link PlaceCommands} — 순위판·트리·떠돌이 상인과 같다).
 * 10-07 사용자 "명령어마다 계속 바뀌니까 복잡해 죽겠다" — 예전 {@code /npc create·remove·list·reload}(영어)를 바꿨다.
 * {@code /npc} 도 같은 명령으로 그대로 먹는다.
 *
 * <pre>
 * /주민 (목록)                              다섯 주민의 자리·방향, 지금 서 있는지
 * /주민 다시읽기                            설정 파일(log_servermod-npc.json)을 다시 읽는다
 * /주민 &lt;상점|퀘스트|부지|부지이동|부지관리인&gt; 정보 · 설치 · 방향 · 원래대로
 * </pre>
 *
 * 치우기(제거)는 없다 — 상점·퀘스트·부지 창을 여는 문이라 늘 서 있어야 한다. 부지 관리인은 부지 월드에서만 설치된다.
 */
public final class NpcCommand {

    private NpcCommand() {
    }

    /** 명령에 쓰는 이름 — 띄어쓰기 없이("부지 이동" → 부지이동). */
    public static String key(NpcType type) {
        return type.displayName().replace(" ", "");
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher, NpcManager npcs) {

        Map<NpcType, PlaceCommands> commands = new EnumMap<>(NpcType.class);

        LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal("주민")
                .requires(source -> source.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER))
                .executes(ctx -> list(ctx.getSource(), npcs, commands))
                .then(Commands.literal("목록").executes(ctx -> list(ctx.getSource(), npcs, commands)))
                .then(Commands.literal("다시읽기").executes(ctx -> {
                    npcs.reload();
                    PlaceCommands.tell(ctx.getSource(), "주민", "설정 파일을 다시 읽고 자리를 맞췄습니다", List.of());
                    return 1;
                }));

        for (NpcType type : NpcType.values()) {
            PlaceCommands each = new PlaceCommands(type.displayName() + " 주민", "주민 " + key(type), npcs.placeable(type),
                    () -> List.of(Component.literal(type.worldName() + " · " + (npcs.isPresent(type) ? "서 있음" : "없음"))));
            commands.put(type, each);
            root.then(each.attach(Commands.literal(key(type))));
        }

        LiteralCommandNode<CommandSourceStack> node = dispatcher.register(root);

        // 예전 이름 — 같은 명령으로 보낸다(/npc 상점 설치 = /주민 상점 설치)
        dispatcher.register(Commands.literal("npc")
                .requires(source -> source.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER))
                .executes(ctx -> list(ctx.getSource(), npcs, commands))
                .redirect(node));
    }

    private static int list(CommandSourceStack source, NpcManager npcs, Map<NpcType, PlaceCommands> commands) {

        List<Component> lines = new ArrayList<>();

        for (NpcType type : NpcType.values()) {
            lines.add(Component.literal(type.displayName() + " · " + commands.get(type).state() + " · " + type.worldName()
                    + " · " + (npcs.isPresent(type) ? "서 있음" : "없음")));
        }

        lines.add(Component.literal("명령: /주민 <" + String.join("|", Arrays.stream(NpcType.values()).map(NpcCommand::key).toList())
                + "> 정보 · 설치 · 방향 · 원래대로 · /주민 다시읽기").withStyle(ChatFormatting.DARK_GRAY));

        PlaceCommands.tell(source, "주민", "목록", lines);
        return NpcType.values().length;
    }
}
