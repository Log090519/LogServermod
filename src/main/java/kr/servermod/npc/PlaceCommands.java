package kr.servermod.npc;

import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Supplier;

/**
 * 자리 있는 것들(잎 순위판·크리스마스 트리·떠돌이 상인)의 관리자 명령과 답을 한곳에서 만든다.
 * 10-07 사용자 "명령어마다 계속 바뀌니까 복잡해 죽겠다" — 셋이 저마다 다른 하위 명령(설치/위치, 정보/맨 명령)과
 * 다른 말투로 답했다. 이제 이름도 답 모양도 한 벌이다.
 *
 * <pre>
 * /X 정보                              지금 상태 + 쓸 수 있는 명령
 * /X 설치                              선 블록 가운데로, 방향은 보는 쪽을 블록 결(0·90·180·270)에
 * /X 방향 [남쪽|서쪽|북쪽|동쪽|각도]   자리는 그대로 방향만(없이 치면 내가 보는 쪽, 각도는 준 값 그대로)
 * /X 크기 &lt;배율&gt;                        크기를 바꿀 수 있는 것만
 * /X 원래대로                          처음 자리·방향·크기로(사용자가 정해 준 값)
 * /X 제거                              치워 둔다(치울 수 있는 것만). 설치·원래대로 하면 다시 선다
 * </pre>
 *
 * 답은 언제나 같은 모양: 첫 줄 "[이름] 한 일", 다음 줄부터 회색으로 지금 상태
 * ("자리 -100.5, 70.0, 146.5 · 방향 180.0(북쪽) · 크기 1.5(높이 4.5칸)"). 되돌릴 수 없는 명령은 끝에 {@code 확인} 을 붙여야 한다.
 */
public final class PlaceCommands {

    private static final String[] COMPASS = {"남쪽", "남서쪽", "서쪽", "북서쪽", "북쪽", "북동쪽", "동쪽", "남동쪽"};

    private final String name;
    private final String command;
    private final Placeable target;
    private final Supplier<List<Component>> details;
    private final List<String> more;

    /**
     * @param name    답 머리에 붙는 이름 — "[트리]"
     * @param command 명령 이름 — "/트리"
     * @param details 정보에 상태 줄 다음으로 붙일 줄들(단계·이벤트 상태 등)
     * @param more    정보의 명령 목록에 덧붙일 그것만의 하위 명령 이름
     */
    public PlaceCommands(String name, String command, Placeable target, Supplier<List<Component>> details, String... more) {
        this.name = name;
        this.command = command;
        this.target = target;
        this.details = details;
        this.more = List.of(more);
    }

    /** 정보·설치·방향·크기·원래대로·제거를 붙인다(크기·제거는 할 수 있는 것만). 전부 관리자. */
    public LiteralArgumentBuilder<CommandSourceStack> attach(LiteralArgumentBuilder<CommandSourceStack> root) {

        root.then(admin("정보").executes(ctx -> info(ctx.getSource())));

        root.then(admin("설치").executes(ctx -> {
            ServerPlayer player = ctx.getSource().getPlayerOrException();
            String blocked = target.cannotPlace(player);
            if (blocked != null) {
                return fail(ctx.getSource(), blocked);
            }
            target.move(standing(player.getX(), player.getY(), player.getZ(), player.getYRot()));
            done(ctx.getSource(), "자리를 여기로 옮겼습니다");
            return 1;
        }));

        root.then(admin("방향")
                .executes(ctx -> turn(ctx.getSource(), snap(ctx.getSource().getPlayerOrException().getYRot())))
                .then(Commands.literal("남쪽").executes(ctx -> turn(ctx.getSource(), 0)))
                .then(Commands.literal("서쪽").executes(ctx -> turn(ctx.getSource(), 90)))
                .then(Commands.literal("북쪽").executes(ctx -> turn(ctx.getSource(), 180)))
                .then(Commands.literal("동쪽").executes(ctx -> turn(ctx.getSource(), 270)))
                .then(Commands.argument("각도", FloatArgumentType.floatArg(-360, 360))
                        .executes(ctx -> turn(ctx.getSource(), FloatArgumentType.getFloat(ctx, "각도")))));

        if (target instanceof Placeable.Sized sized) {
            root.then(admin("크기")
                    .then(Commands.argument("배율", DoubleArgumentType.doubleArg(sized.minScale(), sized.maxScale()))
                            .executes(ctx -> {
                                sized.resize(DoubleArgumentType.getDouble(ctx, "배율"));
                                done(ctx.getSource(), "크기를 바꿨습니다");
                                return 1;
                            })));
        }

        root.then(admin("원래대로").executes(ctx -> {
            target.move(target.defaultPlace());
            if (target instanceof Placeable.Sized sized) {
                sized.resize(sized.defaultScale());
            }
            done(ctx.getSource(), target instanceof Placeable.Sized ? "처음 자리·방향·크기로 되돌렸습니다" : "처음 자리·방향으로 되돌렸습니다");
            return 1;
        }));

        if (target instanceof Placeable.Removable removable) {
            root.then(admin("제거").executes(ctx -> {
                removable.remove();
                done(ctx.getSource(), "치웠습니다 — 다시 세우려면 /" + command + " 설치 · /" + command + " 원래대로");
                return 1;
            }));
        }

        return root;
    }

    private int turn(CommandSourceStack source, float yaw) {
        target.turn(((yaw % 360) + 360) % 360);
        done(source, "방향을 바꿨습니다");
        return 1;
    }

    // =========================
    // 답
    // =========================

    /** /X 정보 — 상태 줄, 그것만의 줄들, 쓸 수 있는 명령. */
    public int info(CommandSourceStack source) {

        List<Component> lines = new ArrayList<>();
        lines.add(Component.literal(state()));
        lines.addAll(details.get());
        lines.add(Component.literal("명령: /" + command + " " + String.join(" · ", commands()))
                .withStyle(ChatFormatting.DARK_GRAY));

        tell(source, "정보", lines);
        return 1;
    }

    /** 쓸 수 있는 하위 명령 이름 — 정보에 보여 준다. */
    public List<String> commands() {

        List<String> names = new ArrayList<>(List.of("정보", "설치", "방향"));

        if (target instanceof Placeable.Sized) {
            names.add("크기");
        }

        names.add("원래대로");

        if (target instanceof Placeable.Removable) {
            names.add("제거");
        }

        names.addAll(more);
        return names;
    }

    /** 한 일 + 지금 상태 한 줄. */
    public void done(CommandSourceStack source, String what) {
        tell(source, what, List.of(Component.literal(state())));
    }

    /** 한 일 + 아무 줄들(회색). */
    public void say(CommandSourceStack source, String what, String... lines) {
        tell(source, what, Arrays.stream(lines).<Component>map(Component::literal).toList());
    }

    public String name() {
        return name;
    }

    /** 못 했을 때 — 빨간 한 줄. 0 을 돌려준다(명령 결과). */
    public int fail(CommandSourceStack source, String why) {
        source.sendFailure(Component.literal("[" + name + "] " + why));
        return 0;
    }

    /** 한 일 + 줄들(회색, 줄마다 따로 색을 줄 수 있다). 모든 답이 이 모양이다. */
    public void tell(CommandSourceStack source, String what, List<Component> lines) {
        tell(source, name, what, lines);
    }

    /** 대상 하나에 묶이지 않은 답(주민 목록 등)도 같은 모양으로. */
    public static void tell(CommandSourceStack source, String name, String what, List<Component> lines) {

        source.sendSuccess(() -> Component.literal("[" + name + "] ").withStyle(ChatFormatting.GREEN)
                .append(Component.literal(what).withStyle(ChatFormatting.WHITE)), false);

        for (Component line : lines) {
            source.sendSuccess(() -> Component.literal("  ").withStyle(ChatFormatting.GRAY).append(line), false);
        }
    }

    /** "자리 -100.5, 70.0, 146.5 · 방향 180.0(북쪽) · 크기 1.5(높이 4.5칸)" — 꺼 뒀으면 " · 꺼 둠". */
    public String state() {

        NpcPosition at = target.place();
        StringBuilder text = new StringBuilder("자리 " + at.describe() + " · 방향 " + yaw(at.yaw()));

        if (target instanceof Placeable.Sized sized) {
            text.append(" · 크기 ").append(number(sized.scale())).append('(').append(sized.sizeNote(sized.scale())).append(')');
        }

        if (target instanceof Placeable.Removable removable && removable.isOff()) {
            text.append(" · 꺼 둠");
        }

        return text.toString();
    }

    // =========================
    // 도우미
    // =========================

    public static LiteralArgumentBuilder<CommandSourceStack> admin(String literal) {
        return Commands.literal(literal).requires(source -> source.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER));
    }

    /** 설치 자리 — 선 블록 가운데, 방향은 보는 쪽을 블록 결에. */
    public static NpcPosition standing(double x, double y, double z, float yaw) {
        return new NpcPosition(Math.floor(x) + 0.5, y, Math.floor(z) + 0.5, snap(yaw));
    }

    /** 가장 가까운 0·90·180·270. */
    public static float snap(float yaw) {
        float snapped = Math.round(yaw / 90F) * 90F;
        return ((snapped % 360) + 360) % 360;
    }

    /**
     * "180.0(북쪽)" — F3 화면과 같은 모양: 소수 한 자리, -180~180(-90 이 동쪽). 처음엔 0~360 으로 보여 줬더니
     * 사용자가 준 -90 이 270 으로 보였다(10-07).
     */
    public static String yaw(float yaw) {
        float normal = ((yaw % 360) + 360) % 360;
        if (normal > 180) {
            normal -= 360;
        }
        return String.format("%.1f", normal) + "(" + COMPASS[Math.floorMod(Math.round(normal / 45F), 8)] + ")";
    }

    /** 1.5 → "1.5", 3.0 → "3", 0.25 → "0.25". */
    public static String number(double value) {
        return BigDecimal.valueOf(Math.round(value * 100) / 100.0).stripTrailingZeros().toPlainString();
    }
}
