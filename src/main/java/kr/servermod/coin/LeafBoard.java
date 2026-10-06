package kr.servermod.coin;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.FloatArgumentType;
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
 *   <li>크기는 배율 하나로 받침대·글자를 같이 줄이고 키운다. 처음 6칸 너비(배율 1)로 세웠더니 정자 기둥과 화분 선반을
 *       덮어 "너무 크다"(10-07) → 기본 {@link #DEFAULT_SCALE}(너비 3칸), {@code /순위판 크기} 로 게임 안에서 바꾼다.</li>
 *   <li>방향은 블록 결(0·90·180·270)에 맞춘다 — 사용자가 준 36.5 그대로 세웠더니 건물과 비스듬히 어긋났다.</li>
 *   <li>자리·크기는 설정 파일({@link PlaceConfig} "leaf_board", "leaf_board_scale") — 오픈 날 DB 를 새로 만들어도 남는다.
 *       그 근처가 열려 있으면 5초마다 둘 다 있는지 보고 없으면 세운다. 자리에서 벗어난 것·남는 것은 청크가 열릴 때 지운다.</li>
 *   <li>1분마다 순위를 다시 읽어 글자를 바꾸고 [황금 잎]을 맞춘다 — 아무도 없으면 바로 1위에게, 다른 사람이
 *       {@link #CROWN_MINUTES}분 내리 1위면 그 사람에게 넘어간다(잔고가 엎치락뒤치락할 때 알림이 쏟아지지 않게).</li>
 * </ul>
 */
public final class LeafBoard {

    public static final String TAG = "log_servermod_leaf_board";
    public static final String STAND_TAG = "log_servermod_leaf_board_stand";

    /** 사용자가 정한 자리(10-07). 방향은 사용자가 준 36.5 를 블록 결에 맞춘 0(남쪽을 본다). */
    public static final NpcPosition DEFAULT_PLACE = new NpcPosition(-105.5, 72.0, 150.5, 0F);

    public static final double DEFAULT_SCALE = 0.5;
    public static final double MIN_SCALE = 0.25;
    public static final double MAX_SCALE = 1.0;

    public static final int CROWN_MINUTES = 10;

    private static final int SIZE = 10;
    private static final int REFRESH_TICKS = 1200;
    private static final int ENSURE_TICKS = 100;

    private static final Identifier STAND_MODEL = Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "leaf_board_stand");

    /*
     * 배율 1 기준 칸 수. 받침대 모델은 8 단위 = 1칸으로 그렸고(2배로 씌움), 모델 바닥(y -16)이 땅이라 가운데는 땅에서 3칸 위.
     * C 의 트인 곳은 바닥판 윗면(0.5칸)부터 지붕 아랫면(4.125칸)까지, 뒤판 앞면은 가운데에서 0.5칸 뒤 — 글자는 그보다
     * 조금 앞(0.4375칸 뒤). 글자 한 줄은 0.25칸이고 트인 곳 가운데에 오게 줄 수에 맞춰 올린다.
     * 값은 tools/leafboard/install.py 와 맞춘다.
     */
    private static final float STAND_MODEL_SCALE = 2;
    private static final double STAND_UP = 3.0;
    private static final double OPEN_BOTTOM = 0.5;
    private static final double OPEN_HEIGHT = 3.625;
    private static final double TEXT_BACK = 0.4375;
    private static final double LINE = 0.25;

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
    private double scale = DEFAULT_SCALE;
    /** /순위판 제거 로 꺼 둠 — 세우지 않고, 나타나는 것도 지운다. 설치·원래대로 하면 다시 켜진다. */
    private boolean off;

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
                adopt(board, texts, textPos(place, scale, 1));
            } else if (entity instanceof Display.ItemDisplay stand && stand.entityTags().contains(STAND_TAG)) {
                adopt(stand, stands, standPos(place, scale));
            }
        });

        ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
            texts.remove(entity);
            stands.remove(entity);
        });
    }

    public void onServerStarted(MinecraftServer server) {
        this.server = server;
        // 저장된 방향은 그대로 — /순위판 방향 <각도> 로 직접 준 값(36.5 등)일 수 있다
        place = PlaceConfig.get("leaf_board", DEFAULT_PLACE);
        scale = clampScale(PlaceConfig.number("leaf_board_scale", DEFAULT_SCALE));
        off = PlaceConfig.number("leaf_board_off", 0) == 1;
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
            write(board, text, scale);
        }

        updateCrown(top);
    }

    // =========================
    // 자리 맞추기
    // =========================

    /** 그 근처가 열려 있으면 한 벌이 다 있는지 보고 없는 것을 세운다. 청크를 억지로 열지는 않는다. */
    private void ensure() {

        if (off) {
            return;
        }

        ServerLevel level = server.overworld();
        BlockPos at = place.blockPos();

        if (!level.isLoaded(at) || !level.areEntitiesLoaded(ChunkPos.pack(at))) {
            return;
        }

        texts.removeIf(Entity::isRemoved);
        stands.removeIf(Entity::isRemoved);

        if (texts.isEmpty()) {
            texts.add(spawnText(level, place, scale, text != null ? text : Component.literal("잎 순위")));
        }

        if (stands.isEmpty()) {
            stands.add(spawnStand(level, place, scale));
        }
    }

    /**
     * 청크가 열려 나타난 것 — 자리에서 벗어났거나 이미 한 벌이 있으면 지우고, 아니면 맡는다.
     * 글자 높이는 줄 수에 따라 바뀌어서 위아래는 보지 않는다.
     */
    private <T extends Display> void adopt(T entity, Set<T> tracked, Vec3 expected) {

        tracked.removeIf(Entity::isRemoved);

        double dx = entity.getX() - expected.x;
        double dz = entity.getZ() - expected.z;
        boolean moved = dx * dx + dz * dz > 0.01
                || (entity instanceof Display.ItemDisplay && Math.abs(entity.getY() - expected.y) > 0.01);

        if (off || moved || !tracked.isEmpty()) {
            entity.discard();
            return;
        }

        tracked.add(entity);

        if (entity instanceof Display.TextDisplay board && text != null) {
            write(board, text, scale);
        }
    }

    /**
     * 관리자가 선 자리로 옮긴다(꺼 뒀으면 다시 켠다). 블록 한가운데에, 방향은 보던 쪽을 블록 결에 맞춘다.
     * 옛 자리의 것은 지금 열려 있으면 바로, 아니면 그 청크가 열릴 때 지워진다(자리가 달라서).
     */
    public void move(NpcPosition at) {
        place = snap(new NpcPosition(Math.floor(at.x()) + 0.5, at.y(), Math.floor(at.z()) + 0.5, at.yaw()));
        PlaceConfig.set("leaf_board", place);
        setOff(false);
        rebuild();
    }

    /**
     * 자리는 그대로 두고 방향만 바꾼다(10-07 사용자 "방향 설정 어디갔어" — 설치는 서 있는 자리로 옮겨 버려서
     * 방향만 바꿀 길이 없었다). 직접 준 각도는 블록 결에 맞추지 않고 그대로 쓴다.
     */
    public void turn(float yaw) {
        place = new NpcPosition(place.x(), place.y(), place.z(), ((yaw % 360) + 360) % 360);
        PlaceConfig.set("leaf_board", place);
        rebuild();
    }

    /** 사용자가 정해 준 자리({@link #DEFAULT_PLACE})로 되돌린다 — 실수로 설치했을 때(10-07). */
    public void reset() {
        move(DEFAULT_PLACE);
    }

    /** 끈다 — 지금 열린 것은 바로, 나머지는 청크가 열릴 때 지운다. 다시 세우려면 설치·원래대로. */
    public int remove() {
        setOff(true);
        texts.removeIf(Entity::isRemoved);
        stands.removeIf(Entity::isRemoved);
        int removed = texts.size() + stands.size();
        texts.forEach(Entity::discard);
        stands.forEach(Entity::discard);
        texts.clear();
        stands.clear();
        return removed;
    }

    private void setOff(boolean value) {
        off = value;
        PlaceConfig.setNumber("leaf_board_off", value ? 1 : 0);
    }

    /** 크기를 바꾼다(받침대와 글자를 같이). 범위 밖이면 끝값으로. */
    public double resize(double wanted) {
        scale = clampScale(wanted);
        PlaceConfig.setNumber("leaf_board_scale", scale);
        rebuild();
        return scale;
    }

    private void rebuild() {
        texts.forEach(Entity::discard);
        stands.forEach(Entity::discard);
        texts.clear();
        stands.clear();
        ensure();
    }

    public NpcPosition place() {
        return place;
    }

    public double scale() {
        return scale;
    }

    /** 시험 — 가짜 플레이어 옆 청크는 ENTITY_LOAD 가 안 와서 직접 맡긴다. 맡은 순위판은 1분마다 글자가 바뀐다. */
    public void watch(Display.TextDisplay board) {
        texts.add(board);
    }

    /** 시험·미리보기 — 정해 둔 자리 대신 여기에 한 벌을 세운다(맡지는 않는다). 방향은 블록 결에 맞춘다. */
    public static Board spawnAt(ServerLevel level, NpcPosition at, double scale, Component text) {
        NpcPosition snapped = snap(at);
        return new Board(spawnText(level, snapped, scale, text), spawnStand(level, snapped, scale));
    }

    // =========================
    // 엔티티
    // =========================

    /** 방향을 가장 가까운 0·90·180·270 으로. */
    public static NpcPosition snap(NpcPosition at) {
        float yaw = Math.round(at.yaw() / 90F) * 90F;
        return new NpcPosition(at.x(), at.y(), at.z(), ((yaw % 360) + 360) % 360);
    }

    private static double clampScale(double scale) {
        return Math.max(MIN_SCALE, Math.min(MAX_SCALE, scale));
    }

    /** 앞면이 보는 쪽(바닐라 방향 각도 그대로 — 0 이면 남쪽). */
    private static Vec3 facing(NpcPosition at) {
        double yaw = Math.toRadians(at.yaw());
        return new Vec3(-Math.sin(yaw), 0, Math.cos(yaw));
    }

    /** 글자 바닥 — 트인 곳 가운데에 오게 줄 수만큼 내린다(11줄이어도 트인 곳보다 낮다). */
    private static Vec3 textPos(NpcPosition at, double scale, int lines) {
        double up = OPEN_BOTTOM + (OPEN_HEIGHT - lines * LINE) / 2;
        return new Vec3(at.x(), at.y() + up * scale, at.z()).subtract(facing(at).scale(TEXT_BACK * scale));
    }

    private static Vec3 standPos(NpcPosition at, double scale) {
        return new Vec3(at.x(), at.y() + STAND_UP * scale, at.z());
    }

    private static int lines(Component text) {
        return (int) text.getString().chars().filter(c -> c == '\n').count() + 1;
    }

    /** 글자를 바꾸고, 줄 수가 달라졌으면 그만큼 높이를 고친다(가운데 맞춤 — 지금 자리에서 상대로 옮긴다). */
    private static void write(Display.TextDisplay board, Component text, double scale) {
        TextDisplayAccessor accessor = (TextDisplayAccessor) board;
        int before = lines(accessor.servermod$getText());
        int after = lines(text);
        accessor.servermod$setText(text);
        if (before != after) {
            board.setPos(board.getX(), board.getY() + (before - after) * LINE * scale / 2, board.getZ());
        }
    }

    private static Display.TextDisplay spawnText(ServerLevel level, NpcPosition at, double scale, Component text) {

        Display.TextDisplay board = EntityTypes.TEXT_DISPLAY.create(level, EntitySpawnReason.COMMAND);

        board.setPos(textPos(at, scale, lines(text)));
        board.setYRot(at.yaw() + TEXT_YAW_OFFSET);
        board.addTag(TAG);

        DisplayAccessor display = (DisplayAccessor) board;
        // 받침대 앞에 고정 — 보는 사람을 따라 돌면 받침대와 어긋난다
        display.servermod$setBillboardConstraints(Display.BillboardConstraints.FIXED);
        display.servermod$setBrightnessOverride(Brightness.FULL_BRIGHT);
        float size = (float) scale;
        display.servermod$setTransformation(new Transformation(new Vector3f(), new Quaternionf(),
                new Vector3f(size, size, size), new Quaternionf()));

        TextDisplayAccessor accessor = (TextDisplayAccessor) board;
        accessor.servermod$setLineWidth(240);
        // 뒤판(짙은 참나무)이 바탕이 돼 주므로 글자 바탕은 비우고 그림자로 또렷하게
        accessor.servermod$setBackgroundColor(0);
        accessor.servermod$setFlags(Display.TextDisplay.FLAG_SHADOW);
        accessor.servermod$setText(text);

        level.addFreshEntity(board);
        return board;
    }

    private static Display.ItemDisplay spawnStand(ServerLevel level, NpcPosition at, double scale) {

        Display.ItemDisplay stand = EntityTypes.ITEM_DISPLAY.create(level, EntitySpawnReason.COMMAND);

        stand.setPos(standPos(at, scale));
        stand.setYRot(at.yaw() + STAND_YAW_OFFSET);
        stand.addTag(STAND_TAG);

        ItemStack model = new ItemStack(Items.PAPER);
        model.set(DataComponents.ITEM_MODEL, STAND_MODEL);
        ((ItemDisplayAccessor) stand).servermod$setItemStack(model);

        float size = (float) (STAND_MODEL_SCALE * scale);
        DisplayAccessor display = (DisplayAccessor) stand;
        display.servermod$setTransformation(new Transformation(new Vector3f(), new Quaternionf(),
                new Vector3f(size, size, size), new Quaternionf()));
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
                    ok(ctx.getSource(), "잎 순위판" + (boards.off ? "(꺼짐)" : "") + ": " + at.describe() + " · 방향 "
                            + at.yaw() + " · 크기 " + boards.scale() + " (너비 약 " + width(boards.scale()) + "칸)");
                    ok(ctx.getSource(), "방향: /순위판 방향 <남쪽|서쪽|북쪽|동쪽|각도> (각도 없이 치면 내가 보는 쪽)");
                    ok(ctx.getSource(), "옮기기: 그 자리에서 앞면이 볼 쪽을 보고 /순위판 설치 · 처음 자리로: /순위판 원래대로");
                    ok(ctx.getSource(), "크기: /순위판 크기 <" + MIN_SCALE + "~" + MAX_SCALE + "> · 치우기: /순위판 제거");
                    return 1;
                })
                .then(Commands.literal("설치").executes(ctx -> {
                    ServerPlayer player = ctx.getSource().getPlayerOrException();
                    boards.move(new NpcPosition(player.getX(), player.getY(), player.getZ(), player.getYRot()));
                    ok(ctx.getSource(), "잎 순위판을 " + boards.place().describe() + " 로 옮겼습니다(방향 "
                            + (int) boards.place().yaw() + ").");
                    return 1;
                }))
                .then(Commands.literal("방향")
                        // 각도 없이 — 지금 내가 보는 쪽(블록 결에 맞춤)
                        .executes(ctx -> turn(ctx.getSource(), boards,
                                snap(new NpcPosition(0, 0, 0, ctx.getSource().getPlayerOrException().getYRot())).yaw()))
                        .then(Commands.literal("남쪽").executes(ctx -> turn(ctx.getSource(), boards, 0)))
                        .then(Commands.literal("서쪽").executes(ctx -> turn(ctx.getSource(), boards, 90)))
                        .then(Commands.literal("북쪽").executes(ctx -> turn(ctx.getSource(), boards, 180)))
                        .then(Commands.literal("동쪽").executes(ctx -> turn(ctx.getSource(), boards, 270)))
                        .then(Commands.argument("각도", FloatArgumentType.floatArg(-360, 360))
                                .executes(ctx -> turn(ctx.getSource(), boards, FloatArgumentType.getFloat(ctx, "각도")))))
                .then(Commands.literal("원래대로").executes(ctx -> {
                    boards.reset();
                    ok(ctx.getSource(), "잎 순위판을 처음 자리 " + boards.place().describe() + " (방향 "
                            + (int) boards.place().yaw() + ")로 되돌렸습니다. 다른 곳에 세웠던 것은 지워집니다.");
                    return 1;
                }))
                .then(Commands.literal("제거").executes(ctx -> {
                    int removed = boards.remove();
                    ok(ctx.getSource(), "잎 순위판을 껐습니다" + (removed > 0 ? "" : "(멀리 있는 것은 그 근처가 열릴 때 지워집니다)")
                            + ". 다시 세우려면 /순위판 설치 또는 /순위판 원래대로");
                    return 1;
                }))
                .then(Commands.literal("크기")
                        .then(Commands.argument("배율", DoubleArgumentType.doubleArg(MIN_SCALE, MAX_SCALE))
                                .executes(ctx -> {
                                    double size = boards.resize(DoubleArgumentType.getDouble(ctx, "배율"));
                                    ok(ctx.getSource(), "잎 순위판 크기를 " + size + " 로 바꿨습니다(너비 약 "
                                            + width(size) + "칸).");
                                    return 1;
                                }))));
    }

    private static int turn(CommandSourceStack source, LeafBoard boards, float yaw) {
        boards.turn(yaw);
        ok(source, "잎 순위판 방향을 " + boards.place().yaw() + " 로 바꿨습니다(앞면이 " + compass(boards.place().yaw())
                + "을 봅니다 — 그쪽에 선 사람이 정면으로 봅니다).");
        return 1;
    }

    /** 바닐라 방향 각도 → 가장 가까운 방위. */
    private static String compass(float yaw) {
        String[] names = {"남쪽", "남서쪽", "서쪽", "북서쪽", "북쪽", "북동쪽", "동쪽", "남동쪽"};
        return names[Math.round(yaw / 45F) % 8];
    }

    /** 받침대 너비(칸) — 배율 1 이 6칸. */
    private static String width(double scale) {
        return String.format("%.1f", 6 * scale);
    }

    private static void ok(CommandSourceStack source, String text) {
        source.sendSuccess(() -> Component.literal(text).withStyle(ChatFormatting.GREEN), false);
    }
}
