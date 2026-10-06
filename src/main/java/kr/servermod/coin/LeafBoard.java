package kr.servermod.coin;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.math.Transformation;
import kr.servermod.mixin.DisplayAccessor;
import kr.servermod.mixin.TextDisplayAccessor;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.TextColor;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.util.Brightness;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

/**
 * 잎 순위판 — 스폰 같은 곳에 세우는 글자 표시 엔티티(아이디어 2, 10-06). 클라이언트 모드 없이 보인다.
 *
 * <pre>
 * /순위판 설치    선 자리에 세운다(관리자)
 * /순위판 제거    5칸 안의 순위판을 치운다(관리자)
 * </pre>
 *
 * <p>자리를 따로 저장하지 않는다. 순위판 자체가 월드에 저장되는 엔티티라 청크가 열릴 때 태그로 알아보고
 * (ENTITY_LOAD) 닫힐 때 잊는다 — 그래서 오픈 날 DB 를 새로 만들어도 순위판은 그대로 남고, 여러 개 세워도 된다.
 * 1분마다 순위를 다시 읽어 지금 열려 있는 순위판에 모두 쓴다.
 */
public final class LeafBoard {

    public static final String TAG = "log_servermod_leaf_board";

    private static final int SIZE = 10;
    private static final int REFRESH_TICKS = 1200;
    private static final double REMOVE_RADIUS = 5;
    private static final float SCALE = 1.3f;

    /** 1·2·3위 — 금·은·동. */
    private static final TextColor[] MEDALS = {
            TextColor.fromLegacyFormat(ChatFormatting.GOLD), TextColor.fromRgb(0xD0D0D0), TextColor.fromRgb(0xD08A4A)};

    private final CoinManager coins;

    /** 지금 열린 청크에 있는 순위판. */
    private final Set<Display.TextDisplay> loaded = Collections.newSetFromMap(new IdentityHashMap<>());

    /** 마지막으로 읽은 순위. 서버가 막 떠서 아직 못 읽었으면 null — 그동안은 저장돼 있던 글자를 그대로 둔다. */
    private Component text;
    private int sinceRefresh = REFRESH_TICKS;

    public LeafBoard(CoinManager coins) {
        this.coins = coins;
    }

    public void register() {

        ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
            if (entity instanceof Display.TextDisplay board && board.entityTags().contains(TAG)) {
                track(board);
            }
        });

        ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> loaded.remove(entity));
    }

    /**
     * 청크가 열려 순위판이 나타났다 — 지금 순위로 바꿔 둔다. 시험에서도 부른다(가짜 플레이어 옆 청크는
     * 엔티티가 "열린" 상태가 아니라 이 이벤트가 오지 않는다).
     */
    public void track(Display.TextDisplay board) {
        loaded.add(board);
        if (text != null) {
            ((TextDisplayAccessor) board).servermod$setText(text);
        }
    }

    public void tick() {
        if (++sinceRefresh >= REFRESH_TICKS) {
            refresh();
        }
    }

    /** 순위를 다시 읽어 열린 순위판에 모두 쓴다. 시험에서도 부른다. */
    public void refresh() {

        sinceRefresh = 0;
        text = render(coins.getTopCoins(SIZE));

        loaded.removeIf(Entity::isRemoved);

        for (Display.TextDisplay board : loaded) {
            ((TextDisplayAccessor) board).servermod$setText(text);
        }
    }

    /** 그 자리에 세운다. 글자는 지금 순위(아직 못 읽었으면 바로 읽는다). */
    public Display.TextDisplay place(ServerLevel level, Vec3 pos) {

        if (text == null) {
            refresh();
        }

        return spawn(level, pos, text);
    }

    /** 반지름 안의 순위판을 치운다. 치운 개수. 관리자가 옆에 서 있으니 그 순위판은 열린 청크에 있다. */
    public int removeNear(ServerLevel level, Vec3 pos, double radius) {

        List<Display.TextDisplay> near = loaded.stream()
                .filter(board -> !board.isRemoved() && board.level() == level
                        && board.position().distanceTo(pos) <= radius)
                .toList();

        near.forEach(Entity::discard);
        loaded.removeAll(near);
        return near.size();
    }

    /** 순위판 엔티티 하나 — 미리보기({@code DevPreview})도 같은 모양으로 세우려고 따로 뺐다. */
    public static Display.TextDisplay spawn(ServerLevel level, Vec3 pos, Component text) {

        Display.TextDisplay board = EntityTypes.TEXT_DISPLAY.create(level, EntitySpawnReason.COMMAND);

        board.setPos(pos);
        board.addTag(TAG);
        ((DisplayAccessor) board).servermod$setBillboardConstraints(Display.BillboardConstraints.CENTER);
        ((DisplayAccessor) board).servermod$setBrightnessOverride(Brightness.FULL_BRIGHT);
        // 기본 크기는 8칸 떨어지면 잘 안 읽힌다(10-06 미리보기)
        ((DisplayAccessor) board).servermod$setTransformation(new Transformation(new Vector3f(), new Quaternionf(),
                new Vector3f(SCALE, SCALE, SCALE), new Quaternionf()));
        ((TextDisplayAccessor) board).servermod$setLineWidth(240);
        // 기본 바탕(옅은 검정)은 눈·하늘 앞에서 회색 순위 글자가 흐려진다(10-06 미리보기)
        ((TextDisplayAccessor) board).servermod$setBackgroundColor(0x99000000);
        ((TextDisplayAccessor) board).servermod$setText(text);

        level.addFreshEntity(board);
        return board;
    }

    /** 제목 + "1위 이름  12,345 잎" 줄들. */
    public static Component render(List<CoinManager.CoinEntry> top) {

        // 빈 바탕에 하나씩 붙인다 — 제목에 붙이면 아래 줄이 제목의 굵은 초록을 물려받는다
        MutableComponent text = Component.empty();
        text.append(Component.literal("잎 순위").withStyle(ChatFormatting.GREEN, ChatFormatting.BOLD));

        if (top.isEmpty()) {
            text.append(Component.literal("\n아직 기록이 없습니다").withStyle(ChatFormatting.GRAY));
            return text;
        }

        for (int i = 0; i < top.size(); i++) {

            CoinManager.CoinEntry entry = top.get(i);
            TextColor rank = i < MEDALS.length ? MEDALS[i] : TextColor.fromLegacyFormat(ChatFormatting.GRAY);

            text.append(Component.literal("\n" + (i + 1) + "위 ").withStyle(style -> style.withColor(rank)));
            text.append(Component.literal(entry.name()).withStyle(ChatFormatting.WHITE));
            text.append(Component.literal("  " + String.format("%,d", entry.coins()) + " 잎")
                    .withStyle(ChatFormatting.YELLOW));
        }

        return text;
    }

    // =========================
    // 명령
    // =========================

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher, LeafBoard boards) {

        dispatcher.register(Commands.literal("순위판")
                .requires(source -> source.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER))
                .then(Commands.literal("설치").executes(ctx -> {
                    ServerPlayer player = ctx.getSource().getPlayerOrException();
                    boards.place(player.level(), player.position());
                    ctx.getSource().sendSuccess(() -> Component.literal(
                            "잎 순위판을 세웠습니다. 위 " + SIZE + "명을 1분마다 바꿉니다. 치우려면 /순위판 제거")
                            .withStyle(ChatFormatting.GREEN), true);
                    return 1;
                }))
                .then(Commands.literal("제거").executes(ctx -> {
                    ServerPlayer player = ctx.getSource().getPlayerOrException();
                    int removed = boards.removeNear(player.level(), player.position(), REMOVE_RADIUS);
                    if (removed == 0) {
                        ctx.getSource().sendFailure(Component.literal(
                                (int) REMOVE_RADIUS + "칸 안에 순위판이 없습니다."));
                        return 0;
                    }
                    ctx.getSource().sendSuccess(() -> Component.literal("순위판 " + removed + "개를 치웠습니다.")
                            .withStyle(ChatFormatting.GREEN), true);
                    return removed;
                })));
    }
}
