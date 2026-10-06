package kr.servermod.coin;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.math.Transformation;
import kr.servermod.ServerMod;
import kr.servermod.mixin.DisplayAccessor;
import kr.servermod.mixin.ItemDisplayAccessor;
import kr.servermod.mixin.TextDisplayAccessor;
import kr.servermod.name.NameStyleManager;
import kr.servermod.name.TitleCatalog;
import kr.servermod.npc.NpcPosition;
import kr.servermod.npc.PlaceConfig;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.TextColor;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.util.Brightness;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * 잎 순위판 — 마을에 서 있는 위 10명 순위(아이디어 2, 10-06). 클라이언트 모드 없이 보인다.
 *
 * <p>10-07 사용자: 자리는 {@link #DEFAULT_PLACE}, <b>C자형 받침대</b>에 끼워 세우고, 1위에게 칭호 [황금 잎].
 * <ul>
 *   <li>글자 표시 엔티티 + 받침대(아이템 표시 엔티티, 모델 {@code leaf_board_stand} — 옆에서 보면 C 자: 바닥판 · 뒤판 · 지붕,
 *       그림은 {@code tools/leafboard}). 받침대 앞에 고정이라 글자는 보는 사람을 따라 돌지 않는다.</li>
 *   <li>자리는 설정 파일({@link PlaceConfig} "leaf_board") — 오픈 날 DB 를 새로 만들어도 남는다. 그 근처가 열려 있으면
 *       5초마다 둘 다 있는지 보고 없으면 세운다. 자리에서 벗어난 것·남는 것은 청크가 열릴 때 지운다.</li>
 *   <li>1분마다 순위를 다시 읽어 글자를 바꾸고 [황금 잎]을 맞춘다 — 아무도 없으면 바로 1위에게, 다른 사람이
 *       {@link #CROWN_MINUTES}분 내리 1위면 그 사람에게 넘어간다(잔고가 엎치락뒤치락할 때 알림이 쏟아지지 않게).</li>
 * </ul>
 */
public final class LeafBoard {

    public static final String TAG = "log_servermod_leaf_board";
    public static final String STAND_TAG = "log_servermod_leaf_board_stand";

    /** 사용자가 정한 자리(10-07) — 이 방향(36.5)을 향해 선다. */
    public static final NpcPosition DEFAULT_PLACE = new NpcPosition(-105.5, 72.0, 150.5, 36.5F);

    public static final int CROWN_MINUTES = 10;

    private static final int SIZE = 10;
    private static final int REFRESH_TICKS = 1200;
    private static final int ENSURE_TICKS = 100;

    private static final Identifier STAND_MODEL = Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "leaf_board_stand");

    /**
     * 받침대 모델은 한 칸 = 8 단위로 그렸다(2배). 모델 바닥(y −16)이 땅에 닿게 가운데를 3칸 올리고,
     * 글자는 바닥판 위 0.6칸 · 뒤판 바로 앞(모델 z 4.5 → 가운데에서 0.44칸 뒤)에 둔다. 값은 {@code tools/leafboard/install.py} 와 맞춘다.
     */
    private static final float STAND_SCALE = 2;
    private static final double STAND_UP = 3.0;
    private static final double TEXT_UP = 0.6;
    private static final double TEXT_BACK = 0.4375;

    /**
     * 엔티티 방향을 "앞면이 이쪽을 본다"로 맞추는 보정. 아이템 표시는 모델의 남쪽 면이 엔티티가 보는 반대쪽으로
     * 나오고(눈사람 얼굴과 같다), 글자 표시는 보는 쪽으로 나온다 — 10-07 미리보기로 확인.
     */
    private static final float STAND_YAW_OFFSET = 180;
    private static final float TEXT_YAW_OFFSET = 0;

    /** 1·2·3위 — 금·은·동. */
    private static final TextColor[] MEDALS = {
            TextColor.fromLegacyFormat(ChatFormatting.GOLD), TextColor.fromRgb(0xD0D0D0), TextColor.fromRgb(0xD08A4A)};

    /** 세운 한 벌. */
    public record Board(Display.TextDisplay text, Display.ItemDisplay stand) {
    }

    private final CoinManager coins;
    private final NameStyleManager nameStyles;

    private MinecraftServer server;
    private NpcPosition place = DEFAULT_PLACE;

    /** 지금 열린 청크에 있는 것. 한 벌만 남긴다. */
    private final Set<Display.TextDisplay> texts = Collections.newSetFromMap(new IdentityHashMap<>());
    private final Set<Display.ItemDisplay> stands = Collections.newSetFromMap(new IdentityHashMap<>());

    /** 마지막으로 읽은 순위. 서버가 막 떠서 아직 못 읽었으면 null — 그동안은 저장돼 있던 글자를 그대로 둔다. */
    private Component text;
    private int sinceRefresh = REFRESH_TICKS;
    private int sinceEnsure;

    /** [황금 잎]을 넘겨받을 사람과 내리 1위였던 분. */
    private UUID crownCandidate;
    private int candidateMinutes;

    public LeafBoard(CoinManager coins, NameStyleManager nameStyles) {
        this.coins = coins;
        this.nameStyles = nameStyles;
    }

    public void register() {

        ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
            if (entity instanceof Display.TextDisplay board && board.entityTags().contains(TAG)) {
                adopt(board, texts, textPos(place));
            } else if (entity instanceof Display.ItemDisplay stand && stand.entityTags().contains(STAND_TAG)) {
                adopt(stand, stands, standPos(place));
            }
        });

        ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
            texts.remove(entity);
            stands.remove(entity);
        });
    }

    public void onServerStarted(MinecraftServer server) {
        this.server = server;
        place = PlaceConfig.get("leaf_board", DEFAULT_PLACE);
    }

    public void tick() {

        if (server == null) {
            return;
        }

        if (++sinceEnsure >= ENSURE_TICKS) {
            sinceEnsure = 0;
            ensure();
        }

        if (++sinceRefresh >= REFRESH_TICKS) {
            refresh();
        }
    }

    /** 순위를 다시 읽어 열린 순위판에 쓰고 [황금 잎]을 맞춘다. 시험에서도 부른다. */
    public void refresh() {

        sinceRefresh = 0;
        List<CoinManager.CoinEntry> top = coins.getTopCoins(SIZE);
        text = render(top);

        texts.removeIf(Entity::isRemoved);

        for (Display.TextDisplay board : texts) {
            ((TextDisplayAccessor) board).servermod$setText(text);
        }

        updateCrown(top);
    }

    // =========================
    // 자리 맞추기
    // =========================

    /** 그 근처가 열려 있으면 한 벌이 다 있는지 보고 없는 것을 세운다. 청크를 억지로 열지는 않는다. */
    private void ensure() {

        ServerLevel level = server.overworld();
        BlockPos at = place.blockPos();

        if (!level.isLoaded(at) || !level.areEntitiesLoaded(ChunkPos.pack(at))) {
            return;
        }

        texts.removeIf(Entity::isRemoved);
        stands.removeIf(Entity::isRemoved);

        if (texts.isEmpty()) {
            texts.add(spawnText(level, place, text != null ? text : Component.literal("잎 순위")));
        }

        if (stands.isEmpty()) {
            stands.add(spawnStand(level, place));
        }
    }

    /** 청크가 열려 나타난 것 — 자리에서 벗어났거나 이미 한 벌이 있으면 지우고, 아니면 맡는다. */
    private <T extends Display> void adopt(T entity, Set<T> tracked, Vec3 expected) {

        tracked.removeIf(Entity::isRemoved);

        if (entity.position().distanceTo(expected) > 0.5 || !tracked.isEmpty()) {
            entity.discard();
            return;
        }

        tracked.add(entity);

        if (entity instanceof Display.TextDisplay board && text != null) {
            ((TextDisplayAccessor) board).servermod$setText(text);
        }
    }

    /** 관리자가 선 자리·보는 방향으로 옮긴다. */
    public void move(NpcPosition at) {

        place = at;
        PlaceConfig.set("leaf_board", at);

        texts.forEach(Entity::discard);
        stands.forEach(Entity::discard);
        texts.clear();
        stands.clear();
        ensure();
    }

    public NpcPosition place() {
        return place;
    }

    /** 시험 — 가짜 플레이어 옆 청크는 ENTITY_LOAD 가 안 와서 직접 맡긴다. 맡은 순위판은 1분마다 글자가 바뀐다. */
    public void watch(Display.TextDisplay board) {
        texts.add(board);
    }

    /** 시험·미리보기 — 정해 둔 자리 대신 여기에 한 벌을 세운다(맡지는 않는다). */
    public static Board spawnAt(ServerLevel level, NpcPosition at, Component text) {
        return new Board(spawnText(level, at, text), spawnStand(level, at));
    }

    // =========================
    // 엔티티
    // =========================

    /** 앞면이 보는 쪽(바닐라 방향 각도 그대로 — 0 이면 남쪽). */
    private static Vec3 facing(NpcPosition at) {
        double yaw = Math.toRadians(at.yaw());
        return new Vec3(-Math.sin(yaw), 0, Math.cos(yaw));
    }

    private static Vec3 textPos(NpcPosition at) {
        return new Vec3(at.x(), at.y() + TEXT_UP, at.z()).subtract(facing(at).scale(TEXT_BACK));
    }

    private static Vec3 standPos(NpcPosition at) {
        return new Vec3(at.x(), at.y() + STAND_UP, at.z());
    }

    private static Display.TextDisplay spawnText(ServerLevel level, NpcPosition at, Component text) {

        Display.TextDisplay board = EntityTypes.TEXT_DISPLAY.create(level, EntitySpawnReason.COMMAND);

        board.setPos(textPos(at));
        board.setYRot(at.yaw() + TEXT_YAW_OFFSET);
        board.addTag(TAG);

        DisplayAccessor display = (DisplayAccessor) board;
        // 받침대 앞에 고정 — 보는 사람을 따라 돌면 받침대와 어긋난다
        display.servermod$setBillboardConstraints(Display.BillboardConstraints.FIXED);
        display.servermod$setBrightnessOverride(Brightness.FULL_BRIGHT);

        TextDisplayAccessor accessor = (TextDisplayAccessor) board;
        accessor.servermod$setLineWidth(240);
        // 뒤판(짙은 참나무)이 바탕이 돼 주므로 글자 바탕은 비우고 그림자로 또렷하게
        accessor.servermod$setBackgroundColor(0);
        accessor.servermod$setFlags(Display.TextDisplay.FLAG_SHADOW);
        accessor.servermod$setText(text);

        level.addFreshEntity(board);
        return board;
    }

    private static Display.ItemDisplay spawnStand(ServerLevel level, NpcPosition at) {

        Display.ItemDisplay stand = EntityTypes.ITEM_DISPLAY.create(level, EntitySpawnReason.COMMAND);

        stand.setPos(standPos(at));
        stand.setYRot(at.yaw() + STAND_YAW_OFFSET);
        stand.addTag(STAND_TAG);

        ItemStack model = new ItemStack(Items.PAPER);
        model.set(DataComponents.ITEM_MODEL, STAND_MODEL);
        ((ItemDisplayAccessor) stand).servermod$setItemStack(model);

        DisplayAccessor display = (DisplayAccessor) stand;
        display.servermod$setTransformation(new Transformation(new Vector3f(), new Quaternionf(),
                new Vector3f(STAND_SCALE, STAND_SCALE, STAND_SCALE), new Quaternionf()));
        display.servermod$setShadowRadius(0);

        level.addFreshEntity(stand);
        return stand;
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
    // [황금 잎]
    // =========================

    private void updateCrown(List<CoinManager.CoinEntry> top) {

        if (top.isEmpty()) {
            return;
        }

        UUID first = top.getFirst().uuid();
        Set<UUID> owners = nameStyles.owners(TitleCatalog.GOLDEN_LEAF);

        if (owners.size() == 1 && owners.contains(first)) {
            crownCandidate = null;
            return;
        }

        // 아무도 없으면 기다릴 것 없이
        if (owners.isEmpty()) {
            crown(first, owners);
            return;
        }

        if (!first.equals(crownCandidate)) {
            crownCandidate = first;
            candidateMinutes = 0;
        }

        if (++candidateMinutes >= CROWN_MINUTES) {
            crown(first, owners);
        }
    }

    private void crown(UUID to, Set<UUID> owners) {

        for (UUID owner : owners) {
            if (!owner.equals(to)) {
                nameStyles.revoke(owner, TitleCatalog.GOLDEN_LEAF);
            }
        }

        nameStyles.grant(to, TitleCatalog.GOLDEN_LEAF);
        crownCandidate = null;
        ServerMod.LOGGER.info("[황금 잎] → {}", to);
    }

    // =========================
    // 명령
    // =========================

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher, LeafBoard boards) {

        dispatcher.register(Commands.literal("순위판")
                .requires(source -> source.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER))
                .executes(ctx -> {
                    NpcPosition at = boards.place();
                    ctx.getSource().sendSuccess(() -> Component.literal("잎 순위판 자리: " + at.describe()
                            + " · 방향 " + at.yaw() + " — 옮기려면 그 자리에서 보는 방향으로 서서 /순위판 설치")
                            .withStyle(ChatFormatting.GREEN), false);
                    return 1;
                })
                .then(Commands.literal("설치").executes(ctx -> {
                    ServerPlayer player = ctx.getSource().getPlayerOrException();
                    NpcPosition at = new NpcPosition(player.getX(), player.getY(), player.getZ(), player.getYRot());
                    boards.move(at);
                    ctx.getSource().sendSuccess(() -> Component.literal(
                            "잎 순위판을 " + at.describe() + " 로 옮겼습니다(보는 방향 그대로).")
                            .withStyle(ChatFormatting.GREEN), true);
                    return 1;
                })));
    }
}
