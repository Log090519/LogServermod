package kr.servermod.ranking;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.math.Transformation;
import kr.servermod.ServerMod;
import kr.servermod.mixin.DisplayAccessor;
import kr.servermod.mixin.ItemDisplayAccessor;
import kr.servermod.mixin.TextDisplayAccessor;
import kr.servermod.npc.NpcPosition;
import kr.servermod.npc.PlaceCommands;
import kr.servermod.npc.PlaceConfig;
import kr.servermod.npc.Placeable;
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
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * 마을에 서 있는 위 10명 순위판 — 잎(아이디어 2, 10-06)과 시즌 랭킹 셋(퀘스트·발전 과제·트리 기부, 10-08 사용자가 고름).
 * 클라이언트 모드 없이 보인다. 종류({@link Kind})마다 무엇을 세는지만 다르고 모양·명령은 한 벌이다 — 잎 순위판을 만든 뒤
 * 같은 판을 셋 더 세우게 되어 이름만 바꿔 뺐다(옛 {@code coin.LeafBoard}).
 *
 * <ul>
 *   <li>글자 표시 엔티티 + 받침대(아이템 표시 엔티티, 모델 {@code leaf_board_stand} — 옆에서 보면 C 자: 바닥판 · 뒤판 · 지붕,
 *       그림은 {@code tools/leafboard}). 받침대 앞에 고정이라 글자는 보는 사람을 따라 돌지 않는다.</li>
 *   <li>크기는 배율 하나로 받침대·글자를 같이 줄이고 키운다. 처음 6칸 너비(배율 1)로 세웠더니 정자 기둥과 화분 선반을
 *       덮어 "너무 크다"(10-07) → 기본 {@link #DEFAULT_SCALE}(너비 3칸), {@code /순위판 크기} 로 게임 안에서 바꾼다.</li>
 *   <li>관리자 명령(설치·방향·크기·원래대로·제거·정보)은 트리·떠돌이 상인과 같은 한 벌 — {@link PlaceCommands}.
 *       {@code /순위판 …} 은 잎(10-07 부터 쓰던 그대로), 나머지는 {@code /순위판 퀘스트 …} 처럼 종류 이름 아래.</li>
 *   <li>방향은 블록 결(0·90·180·270)에 맞춘다 — 사용자가 준 36.5 그대로 세웠더니 건물과 비스듬히 어긋났다.</li>
 *   <li>자리·크기는 설정 파일({@link PlaceConfig} "key", "key_scale", "key_off") — 오픈 날 DB 를 새로 만들어도 남는다.
 *       그 근처가 열려 있으면 5초마다 둘 다 있는지 보고 없으면 세운다. 자리에서 벗어난 것·남는 것은 청크가 열릴 때 지운다.</li>
 *   <li>1분마다 순위를 다시 읽어 글자를 바꾼다. 잎 순위판은 그때 [잎 부자]도 맞춘다({@link LeafCrown}).</li>
 * </ul>
 */
public final class RankingBoard implements Placeable, Placeable.Sized, Placeable.Removable {

    /** 판의 한 줄. */
    public record Row(UUID uuid, String name, long value) {
    }

    /**
     * 순위판 한 종류.
     *
     * @param key      설정 이름(자리 key · 크기 key_scale · 꺼 둠 key_off)이자 엔티티 표식의 바탕 — 바꾸면 서 있던 판을 못 알아본다
     * @param name     답 머리에 붙는 이름
     * @param command  {@code /순위판} 아래 하위 명령 이름
     * @param title    판 맨 위 제목
     * @param color    제목 색
     * @param unit     값 뒤에 붙는 말(띄어 쓸 것이면 앞에 빈칸까지)
     * @param place    처음 자리 — {@code 원래대로} 가 돌아가는 곳
     * @param startOff 처음엔 세우지 않는다 — 관리자가 {@code 설치} 해야 선다
     */
    public record Kind(String key, String name, String command, String title, ChatFormatting color, String unit,
                       NpcPosition place, boolean startOff) {

        public String tag() {
            return ServerMod.MOD_ID + "_" + key;
        }

        public String standTag() {
            return tag() + "_stand";
        }
    }

    /** 사용자가 정한 자리(10-07). 방향은 사용자가 준 36.5 를 블록 결에 맞춘 0(남쪽을 본다). */
    public static final Kind LEAF = new Kind("leaf_board", "잎 순위판", "잎", "잎 순위", ChatFormatting.GREEN, " 잎",
            new NpcPosition(-105.5, 72.0, 150.5, 0F), false);

    /*
     * 시즌 랭킹 셋(10-08 사용자 — 추천한 넷 중 "번 잎"을 뺀 셋). 자리는 10-10 사용자가 준 -99.5 70 181 · 방향 180 에서
     * 한 칸씩 띄워 쭉(판 너비 3칸이라 4칸 간격). 준 자리를 가운데로 두면 서쪽 판이 빨간 문 안쪽을 가려서
     * "오른쪽으로 한 칸씩" — 준 자리가 문 기둥 바로 옆 판이고 동쪽으로 선다. z 는 설치 명령처럼 블록 가운데(181.5).
     * 앞에서 보면 왼쪽부터 퀘스트 · 발전 과제 · 트리 기부(문 쪽). 미리보기 DevPreview "site".
     */
    public static final Kind QUESTS = new Kind("quest_board", "퀘스트 순위판", "퀘스트", "퀘스트 순위",
            ChatFormatting.AQUA, "개", new NpcPosition(-91.5, 70.0, 181.5, 180F), false);
    public static final Kind ADVANCEMENTS = new Kind("advancement_board", "발전 과제 순위판", "과제", "발전 과제 순위",
            ChatFormatting.LIGHT_PURPLE, "개", new NpcPosition(-95.5, 70.0, 181.5, 180F), false);
    public static final Kind DONATIONS = new Kind("donation_board", "트리 기부 순위판", "기부", "트리 기부 순위",
            ChatFormatting.RED, " 잎", new NpcPosition(-99.5, 70.0, 181.5, 180F), false);

    public static final double DEFAULT_SCALE = 0.5;
    public static final double MIN_SCALE = 0.25;
    public static final double MAX_SCALE = 1.0;

    /** 판에 적는 사람 수. */
    public static final int SIZE = 10;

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

    private final Kind kind;
    private final Supplier<List<Row>> rows;
    private final Consumer<List<Row>> afterRefresh;

    private MinecraftServer server;
    private NpcPosition place;
    private double scale = DEFAULT_SCALE;
    /** 제거로 꺼 둠 — 세우지 않고, 나타나는 것도 지운다. 설치·원래대로 하면 다시 켜진다. */
    private boolean off;

    /** 지금 열린 청크에 있는 것. 한 벌만 남긴다. */
    private final Set<Display.TextDisplay> texts = Collections.newSetFromMap(new IdentityHashMap<>());
    private final Set<Display.ItemDisplay> stands = Collections.newSetFromMap(new IdentityHashMap<>());

    /** 마지막으로 읽은 순위. 서버가 막 떠서 아직 못 읽었으면 null — 그동안은 저장돼 있던 글자를 그대로 둔다. */
    private Component text;
    private int sinceRefresh = REFRESH_TICKS;
    private int sinceEnsure;

    /**
     * @param rows         1위부터 {@link #SIZE}명 — 1분마다 부른다
     * @param afterRefresh 순위를 읽은 뒤 할 일(잎 순위판의 [잎 부자]). 없으면 아무것도 안 하는 것
     */
    public RankingBoard(Kind kind, Supplier<List<Row>> rows, Consumer<List<Row>> afterRefresh) {
        this.kind = kind;
        this.rows = rows;
        this.afterRefresh = afterRefresh;
        this.place = kind.place();
    }

    public Kind kind() {
        return kind;
    }

    public void register() {

        ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
            if (entity instanceof Display.TextDisplay board && board.entityTags().contains(kind.tag())) {
                adopt(board, texts, textPos(place, scale, 1));
            } else if (entity instanceof Display.ItemDisplay stand && stand.entityTags().contains(kind.standTag())) {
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
        // 저장된 방향은 그대로 — 방향 <각도> 로 직접 준 값(36.5 등)일 수 있다
        place = PlaceConfig.get(kind.key(), kind.place());
        scale = clampScale(PlaceConfig.number(kind.key() + "_scale", DEFAULT_SCALE));
        off = PlaceConfig.number(kind.key() + "_off", kind.startOff() ? 1 : 0) == 1;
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

    /** 순위를 다시 읽어 열린 순위판에 쓰고 뒤에 할 일을 한다. 시험에서도 부른다. */
    public void refresh() {

        sinceRefresh = 0;
        List<Row> top = rows.get();
        text = render(kind, top);

        texts.removeIf(Entity::isRemoved);

        for (Display.TextDisplay board : texts) {
            write(board, text, scale);
        }

        afterRefresh.accept(top);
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
            texts.add(spawnText(level, kind, place, scale, text != null ? text : Component.literal(kind.title())));
        }

        if (stands.isEmpty()) {
            stands.add(spawnStand(level, kind, place, scale));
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
     * 그 자리로 옮긴다(꺼 뒀으면 다시 켠다). 블록 가운데·블록 결 맞춤은 {@code 설치} 쪽에서 한다.
     * 옛 자리의 것은 지금 열려 있으면 바로, 아니면 그 청크가 열릴 때 지워진다(자리가 달라서).
     */
    @Override
    public void move(NpcPosition at) {
        place = at;
        PlaceConfig.set(kind.key(), place);
        setOff(false);
        rebuild();
    }

    /**
     * 자리는 그대로 두고 방향만 바꾼다(10-07 사용자 "방향 설정 어디갔어" — 설치는 서 있는 자리로 옮겨 버려서
     * 방향만 바꿀 길이 없었다). 직접 준 각도는 블록 결에 맞추지 않고 그대로 쓴다.
     */
    @Override
    public void turn(float yaw) {
        place = new NpcPosition(place.x(), place.y(), place.z(), ((yaw % 360) + 360) % 360);
        PlaceConfig.set(kind.key(), place);
        rebuild();
    }

    /** 원래대로 돌아갈 자리 — 실수로 설치했을 때(10-07). */
    @Override
    public NpcPosition defaultPlace() {
        return kind.place();
    }

    /** 끈다 — 지금 열린 것은 바로, 나머지는 청크가 열릴 때 지운다. 다시 세우려면 설치·원래대로. */
    @Override
    public void remove() {
        setOff(true);
        texts.forEach(Entity::discard);
        stands.forEach(Entity::discard);
        texts.clear();
        stands.clear();
    }

    @Override
    public boolean isOff() {
        return off;
    }

    private void setOff(boolean value) {
        off = value;
        PlaceConfig.setNumber(kind.key() + "_off", value ? 1 : 0);
    }

    /** 크기를 바꾼다(받침대와 글자를 같이). 범위 밖이면 끝값으로. */
    @Override
    public double resize(double wanted) {
        scale = clampScale(wanted);
        PlaceConfig.setNumber(kind.key() + "_scale", scale);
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

    @Override
    public NpcPosition place() {
        return place;
    }

    @Override
    public double scale() {
        return scale;
    }

    @Override
    public double minScale() {
        return MIN_SCALE;
    }

    @Override
    public double maxScale() {
        return MAX_SCALE;
    }

    @Override
    public double defaultScale() {
        return DEFAULT_SCALE;
    }

    /** 받침대 너비 — 배율 1 이 6칸. */
    @Override
    public String sizeNote(double scale) {
        return "너비 " + PlaceCommands.number(6 * scale) + "칸";
    }

    /** 시험 — 가짜 플레이어 옆 청크는 ENTITY_LOAD 가 안 와서 직접 맡긴다. 맡은 순위판은 1분마다 글자가 바뀐다. */
    public void watch(Display.TextDisplay board) {
        texts.add(board);
    }

    /** 시험·미리보기 — 정해 둔 자리 대신 여기에 한 벌을 세운다(맡지는 않는다). 방향은 블록 결에 맞춘다. */
    public static Board spawnAt(ServerLevel level, Kind kind, NpcPosition at, double scale, Component text) {
        NpcPosition snapped = snap(at);
        return new Board(spawnText(level, kind, snapped, scale, text), spawnStand(level, kind, snapped, scale));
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

    private static Display.TextDisplay spawnText(ServerLevel level, Kind kind, NpcPosition at, double scale,
                                                 Component text) {

        Display.TextDisplay board = EntityTypes.TEXT_DISPLAY.create(level, EntitySpawnReason.COMMAND);

        board.setPos(textPos(at, scale, lines(text)));
        board.setYRot(at.yaw() + TEXT_YAW_OFFSET);
        board.addTag(kind.tag());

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

    private static Display.ItemDisplay spawnStand(ServerLevel level, Kind kind, NpcPosition at, double scale) {

        Display.ItemDisplay stand = EntityTypes.ITEM_DISPLAY.create(level, EntitySpawnReason.COMMAND);

        stand.setPos(standPos(at, scale));
        stand.setYRot(at.yaw() + STAND_YAW_OFFSET);
        stand.addTag(kind.standTag());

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
    public static Component render(Kind kind, List<Row> top) {

        // 빈 바탕에 하나씩 붙인다 — 제목에 붙이면 아래 줄이 제목의 굵은 색을 물려받는다
        MutableComponent text = Component.empty();
        text.append(Component.literal(kind.title()).withStyle(kind.color(), ChatFormatting.BOLD));

        if (top.isEmpty()) {
            text.append(Component.literal("\n아직 기록이 없습니다").withStyle(ChatFormatting.GRAY));
            return text;
        }

        for (int i = 0; i < top.size(); i++) {

            Row row = top.get(i);
            TextColor rank = i < MEDALS.length ? MEDALS[i] : TextColor.fromLegacyFormat(ChatFormatting.GRAY);

            text.append(Component.literal("\n" + (i + 1) + "위 ").withStyle(style -> style.withColor(rank)));
            // 디스코드를 연동한 사람은 디스코드 이름(11-04)
            String discord = row.uuid() == null ? null : kr.servermod.discord.DiscordLink.displayName(row.uuid());
            String shown = discord != null ? discord : row.name();
            text.append(Component.literal(shown == null ? "?" : shown).withStyle(ChatFormatting.WHITE));
            text.append(Component.literal("  " + String.format("%,d", row.value()) + kind.unit())
                    .withStyle(ChatFormatting.YELLOW));
        }

        return text;
    }

    // =========================
    // 명령
    // =========================

    /**
     * /순위판 — 관리자 전용. 맨 명령은 잎 순위판(10-07 부터 쓰던 그대로, {@code /순위판 잎 …} 도 된다), 나머지는
     * {@code /순위판 퀘스트 …} 처럼 종류 이름 아래 같은 한 벌({@link PlaceCommands}).
     */
    public static void register(CommandDispatcher<CommandSourceStack> dispatcher, RankingBoard leaf,
                                List<RankingBoard> others) {

        String[] more = others.stream().map(board -> board.kind.command()).toArray(String[]::new);
        PlaceCommands leafCommands = new PlaceCommands(LEAF.name(), "순위판", leaf, List::of, more);

        LiteralArgumentBuilder<CommandSourceStack> root = leafCommands.attach(Commands.literal("순위판")
                .requires(source -> source.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER))
                .executes(ctx -> leafCommands.info(ctx.getSource())));

        root.then(leafCommands.attach(Commands.literal(LEAF.command())
                .executes(ctx -> leafCommands.info(ctx.getSource()))));

        for (RankingBoard board : others) {
            PlaceCommands commands = new PlaceCommands(board.kind.name(), "순위판 " + board.kind.command(), board, List::of);
            root.then(commands.attach(Commands.literal(board.kind.command())
                    .executes(ctx -> commands.info(ctx.getSource()))));
        }

        dispatcher.register(root);
    }
}
