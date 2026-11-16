package kr.servermod.event;

import com.mojang.math.Transformation;
import kr.servermod.ServerMod;
import kr.servermod.coin.CoinManager;
import kr.servermod.database.Database;
import kr.servermod.gui.Sounds;
import kr.servermod.mixin.DisplayAccessor;
import kr.servermod.mixin.InteractionAccessor;
import kr.servermod.mixin.ItemDisplayAccessor;
import kr.servermod.name.NameStyleManager;
import kr.servermod.name.TitleCatalog;
import kr.servermod.npc.NpcPosition;
import kr.servermod.npc.PlaceCommands;
import kr.servermod.npc.PlaceConfig;
import kr.servermod.npc.Placeable;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Interaction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * 크리스마스 트리 기부(아이디어 7) — 잎을 기부하면 <b>모두의 기부</b>로 마을 트리가 단계별로 꾸며지고(서버 목표),
 * <b>내 기부</b>가 쌓이면 칭호를 받는다(개인 누적). 10-06 사용자 "둘 다", 10-07 "모드가 만든 3D 트리" ·
 * "오픈부터 12월 25일까지" · "3D 트리 모델은 손 좀 많이 봐 줘".
 *
 * <ul>
 *   <li>트리는 아이템 표시 엔티티에 씌운 모델 6단계({@code christmas_tree_0~5}, 그림·모양은 {@code tools/tree}) —
 *       월드 블록은 건드리지 않는다. 표시 엔티티는 누를 수 없어 아래쪽을 보이지 않는 상호작용 상자로 덮어 우클릭을 받는다.</li>
 *   <li>자리는 사용자가 {@code /트리 설치} 로 세운 {@link #DEFAULT_PLACE}(10-07). 방향·크기는 따로 바꾸는 명령이 있고
 *       (하나를 바꾸려다 다른 것까지 바뀌지 않게 — 10-07 순위판에서 배움), 명령 한 벌은 순위판·상인과 같다({@link PlaceCommands}).
 *       설정 파일이라 DB 를 새로 만들어도 남는다.</li>
 *   <li>{@code /트리 초기화 확인} — 기부 기록·단계·트리 칭호를 처음으로(10-07 사용자, 시험 기부를 지우려고). 자리는 그대로.</li>
 *   <li>기부는 {@link #END} 전까지. 그 뒤엔 마지막 모습 그대로 서 있고 기부만 닫힌다(시즌이 끝나면 {@code /트리 제거}).</li>
 *   <li>기부 기록은 DB — 오픈 날 DB 를 새로 만들면 0 부터. 잎을 태우는 곳이라 경제에는 좋은 쪽이다.</li>
 * </ul>
 */
public final class ChristmasTree implements Placeable, Placeable.Sized, Placeable.Removable {

    public static final String TAG = "log_servermod_tree";
    public static final String CLICK_TAG = "log_servermod_tree_click";

    /**
     * 단계마다 필요한 모두의 기부(잎). 0단계는 그냥 트리. 처음엔 5만~100만이었는데 10-08 수입이 두 배가 되면서 사용자가
     * 별을 300만으로(세 배) — 크리스마스까지 서버 전체가 버는 잎(어림 800만~1,500만)에서 다 같이 꽤 내야 닿는 정도.
     */
    public static final long[] STAGES = {0, 150_000, 450_000, 900_000, 1_500_000, 3_000_000};
    public static final String[] STAGE_NAMES = {"트리", "전구", "방울", "구슬 줄", "선물 상자", "별"};
    private static final String[] STAGE_NEWS = {
            "", "트리에 전구가 켜졌습니다!", "트리에 방울이 달렸습니다!", "트리에 금빛 구슬 줄이 걸렸습니다!",
            "트리 아래에 선물 상자가 놓였습니다!", "트리 꼭대기에 별이 떴습니다!"};

    /** 내 기부가 이만큼 쌓이면 칭호 — {@link TitleCatalog#EVENT} 와 같은 순서. 10-08 수입 두 배에 맞춰 두 배로. */
    public static final long[] TITLE_STEPS = {20_000, 100_000, 400_000};

    /** 창의 기부 단추. */
    public static final long[] DONATE_STEPS = {1_000, 10_000, 50_000};

    private static final ZoneId KST = ZoneId.of("Asia/Seoul");
    /** 기부 마감 — 12월 25일이 끝날 때(KST). 시즌 1 기준, 다음 시즌에 바꾼다. */
    public static final long END = LocalDate.of(2026, 12, 26).atStartOfDay(KST).toInstant().toEpochMilli();

    /** 사용자가 세운 자리(10-07 {@code /트리 설치} — 마을, 북쪽을 본다). */
    public static final NpcPosition DEFAULT_PLACE = new NpcPosition(-100.5, 70.0, 146.5, 180F);

    public static final double DEFAULT_SCALE = 1.5;
    public static final double MIN_SCALE = 0.5;
    public static final double MAX_SCALE = 2.5;

    private static final int ENSURE_TICKS = 100;
    private static final int PREVIEW_TICKS = 1200;

    /** 모델 바닥(y -16)이 땅에 닿게 — 크기 1 일 때 가운데가 땅에서 1.5칸 위(모델 16 단위 = 1칸). */
    private static final double MODEL_UP = 1.5;
    /** 모델 앞(+z)이 엔티티가 보는 반대쪽으로 나온다(순위판 받침대와 같다) — 앞이 방향 각도 쪽을 보게. */
    private static final float YAW_OFFSET = 180;

    public enum DonateResult { DONATED, CLOSED, NOT_ENOUGH, INVALID, FAILED }

    /** 초기화로 지운 것 — 기부한 사람 수·모두의 기부·뺏은 칭호 수. */
    public record Cleared(int donors, long total, int titles) {
    }

    private final Database database;
    private final CoinManager coins;
    private final NameStyleManager nameStyles;

    private MinecraftServer server;
    private NpcPosition place = DEFAULT_PLACE;
    private double scale = DEFAULT_SCALE;
    private boolean off;

    private long total;
    /** 관리자 미리보기 — 이 단계를 잠깐 보여 준다. -1 이면 없음. */
    private int previewStage = -1;
    private int previewLeft;

    private final Set<Display.ItemDisplay> trees = Collections.newSetFromMap(new IdentityHashMap<>());
    private final Set<Interaction> clicks = Collections.newSetFromMap(new IdentityHashMap<>());
    private int sinceEnsure;

    public ChristmasTree(Database database, CoinManager coins, NameStyleManager nameStyles) {
        this.database = database;
        this.coins = coins;
        this.nameStyles = nameStyles;
    }

    public void register() {

        UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
            if (level.isClientSide() || !(player instanceof ServerPlayer serverPlayer)
                    || !(entity instanceof Interaction click) || !click.entityTags().contains(CLICK_TAG)) {
                return InteractionResult.PASS;
            }
            if (hand == InteractionHand.MAIN_HAND) {
                Sounds.jingle(serverPlayer);
                // 우리 모드가 있으면 직접 그린 새 창(10-12), 아니면 예전 상자 창
                if (!TreeWindow.open(serverPlayer)) {
                    ChristmasTreeGui.open(serverPlayer, this);
                }
            }
            return InteractionResult.SUCCESS;
        });

        ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
            if (entity instanceof Display.ItemDisplay tree && tree.entityTags().contains(TAG)) {
                adopt(tree, trees, treePos(place, scale));
            } else if (entity instanceof Interaction click && click.entityTags().contains(CLICK_TAG)) {
                adopt(click, clicks, new Vec3(place.x(), place.y(), place.z()));
            }
        });

        ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
            trees.remove(entity);
            clicks.remove(entity);
        });
    }

    public void onServerStarted(MinecraftServer server) {
        this.server = server;
        place = PlaceConfig.get("tree", DEFAULT_PLACE);
        scale = clamp(PlaceConfig.number("tree_scale", DEFAULT_SCALE));
        off = PlaceConfig.number("tree_off", 0) == 1;
        createTable();
        total = loadTotal();
    }

    public void tick() {

        if (server == null) {
            return;
        }

        if (previewStage >= 0 && --previewLeft <= 0) {
            previewStage = -1;
            showStage();
        }

        if (++sinceEnsure >= ENSURE_TICKS) {
            sinceEnsure = 0;
            ensure();
        }
    }

    // =========================
    // 기부
    // =========================

    public long total() {
        return total;
    }

    /** 모두의 기부로 닿은 단계(0~5). */
    public int stage() {
        return stageOf(total);
    }

    public static int stageOf(long total) {
        int stage = 0;
        for (int i = 1; i < STAGES.length; i++) {
            if (total >= STAGES[i]) {
                stage = i;
            }
        }
        return stage;
    }

    public boolean open() {
        return open(System.currentTimeMillis());
    }

    public static boolean open(long now) {
        return now < END;
    }

    public DonateResult donate(ServerPlayer player, long amount) {
        return donate(player, amount, System.currentTimeMillis());
    }

    /** 시험은 시각을 넣어 마감 뒤를 본다. */
    public DonateResult donate(ServerPlayer player, long amount, long now) {

        if (!open(now)) {
            return DonateResult.CLOSED;
        }

        if (amount <= 0) {
            return DonateResult.INVALID;
        }

        // 튜토리얼 무대에선 기부 못 한다(11-16) — /트리 기부 는 어디서나 되는데, 무대에서 번 연습 잎이 기부로 남는다
        if (kr.servermod.tutorial.TutorialRun.inStage(player)) {
            return DonateResult.INVALID;
        }

        UUID uuid = player.getUUID();

        if (!coins.removeCoins(uuid, amount)) {
            return DonateResult.NOT_ENOUGH;
        }

        long mineBefore = donated(uuid);

        if (!addDonation(uuid, player.getName().getString(), amount)) {
            // 기록을 못 남겼으면 잎을 돌려준다
            coins.addCoins(uuid, amount);
            return DonateResult.FAILED;
        }

        int stageBefore = stage();
        total += amount;
        long mine = mineBefore + amount;

        Sounds.buy(player);
        player.sendSystemMessage(Component.literal("[트리] ").withStyle(ChatFormatting.GREEN)
                .append(Component.literal(String.format("%,d", amount) + " 잎을 기부했습니다. ").withStyle(ChatFormatting.WHITE))
                .append(Component.literal("내 기부 " + String.format("%,d", mine) + " 잎 · 모두 "
                        + String.format("%,d", total) + " 잎").withStyle(ChatFormatting.GRAY)));

        for (int i = 0; i < TITLE_STEPS.length; i++) {
            if (mineBefore < TITLE_STEPS[i] && mine >= TITLE_STEPS[i]) {
                nameStyles.grant(uuid, TitleCatalog.EVENT.get(i).id());
            }
        }

        crownTop(uuid, mine);

        int stageAfter = stage();

        if (stageAfter > stageBefore) {
            server.getPlayerList().broadcastSystemMessage(Component.literal("[트리] ").withStyle(ChatFormatting.GREEN)
                    .append(Component.literal("모두의 기부로 " + STAGE_NEWS[stageAfter]).withStyle(ChatFormatting.YELLOW))
                    .append(Component.literal(" (" + stageAfter + "/" + (STAGES.length - 1) + "단계)")
                            .withStyle(ChatFormatting.GRAY)), false);
            for (ServerPlayer each : server.getPlayerList().getPlayers()) {
                Sounds.achievement(each);
            }
            showStage();
            ServerMod.LOGGER.info("크리스마스 트리 {}단계 (모두 {})", stageAfter, total);
        }

        return DonateResult.DONATED;
    }

    /**
     * [산타] — 트리 기부 1등만(10-14 사용자 "트리 기부 1등 만들기"). 지금 가진 사람보다 <b>더</b> 많이 내야 넘어간다 — 똑같으면
     * 먼저 그만큼 낸 사람이 그대로. 기부는 줄지 않으니 [잎 부자]처럼 기다릴 것 없이 바로 넘긴다. 기부가 끝나면(12-26) 그대로 남는다.
     */
    private void crownTop(UUID uuid, long mine) {

        Set<UUID> holders = nameStyles.owners(TitleCatalog.TREE_TOP);

        if (holders.size() == 1 && holders.contains(uuid)) {
            return;
        }

        long best = 0;
        for (UUID holder : holders) {
            if (!holder.equals(uuid)) {
                best = Math.max(best, donated(holder));
            }
        }

        if (mine <= best) {
            return;
        }

        for (UUID holder : holders) {
            if (!holder.equals(uuid)) {
                nameStyles.revoke(holder, TitleCatalog.TREE_TOP);
            }
        }
        nameStyles.grant(uuid, TitleCatalog.TREE_TOP);
        ServerMod.LOGGER.info("[산타] → {} ({} 잎)", uuid, mine);
    }

    /** 기부한 사람 수. */
    public int donors() {
        try (Statement statement = database.getConnection().createStatement();
             ResultSet result = statement.executeQuery("SELECT COUNT(*) FROM tree_donations WHERE amount > 0")) {
            return result.next() ? result.getInt(1) : 0;
        } catch (SQLException e) {
            ServerMod.LOGGER.error("트리 기부한 사람 수를 읽지 못했습니다.", e);
            return 0;
        }
    }

    /** 트리 칭호(첫 장식·반짝이 요정·크리스마스 천사·산타)를 가진 수 — 한 사람이 넷이면 4. */
    public int titleCount() {
        int count = 0;
        for (var title : TitleCatalog.EVENT) {
            count += nameStyles.owners(title.id()).size();
        }
        return count + nameStyles.owners(TitleCatalog.TREE_TOP).size();
    }

    /**
     * 처음으로 — 기부 기록을 지우고(모두의 기부 0, 0단계) 트리 칭호를 모두에게서 뺏는다. 기부한 잎은 돌려주지 않는다.
     * 자리·방향·크기는 그대로. 지운 것을 돌려준다.
     */
    public Cleared clearDonations() {

        Cleared cleared = new Cleared(donors(), total, titleCount());

        try (Statement statement = database.getConnection().createStatement()) {
            statement.executeUpdate("DELETE FROM tree_donations");
        } catch (SQLException e) {
            ServerMod.LOGGER.error("트리 기부 기록을 지우지 못했습니다.", e);
            return null;
        }

        for (var title : TitleCatalog.EVENT) {
            for (UUID owner : nameStyles.owners(title.id())) {
                nameStyles.revoke(owner, title.id());
            }
        }
        for (UUID owner : nameStyles.owners(TitleCatalog.TREE_TOP)) {
            nameStyles.revoke(owner, TitleCatalog.TREE_TOP);
        }

        total = 0;
        previewStage = -1;
        showStage();
        ServerMod.LOGGER.info("크리스마스 트리 초기화 — 기부 {}명 {} 잎, 칭호 {}개", cleared.donors(), cleared.total(), cleared.titles());
        return cleared;
    }

    /** 창에 보여 줄 내 잎. */
    public long coins(ServerPlayer player) {
        return coins.getCoins(player.getUUID());
    }

    /** 그 사람이 지금까지 기부한 잎. */
    public long donated(UUID uuid) {

        try (PreparedStatement statement = database.getConnection().prepareStatement(
                "SELECT amount FROM tree_donations WHERE uuid = ?")) {
            statement.setString(1, uuid.toString());
            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? result.getLong("amount") : 0;
            }
        } catch (SQLException e) {
            ServerMod.LOGGER.error("트리 기부 기록을 읽지 못했습니다: {}", uuid, e);
            return 0;
        }
    }

    /** 기부한 사람 하나. */
    public record Donor(UUID uuid, String name, long amount) {
    }

    /** [산타]를 가진 사람(기부 1등) — 똑같이 낸 사람이 있어도 칭호를 가진 쪽. 아무도 없으면 null. */
    public Donor santa() {

        Set<UUID> holders = nameStyles.owners(TitleCatalog.TREE_TOP);

        if (holders.isEmpty()) {
            return null;
        }

        UUID uuid = holders.iterator().next();

        try (PreparedStatement statement = database.getConnection().prepareStatement(
                "SELECT name, amount FROM tree_donations WHERE uuid = ?")) {
            statement.setString(1, uuid.toString());
            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? new Donor(uuid, result.getString("name"), result.getLong("amount")) : null;
            }
        } catch (SQLException e) {
            ServerMod.LOGGER.error("[산타] 기록을 읽지 못했습니다: {}", uuid, e);
            return null;
        }
    }

    /** 많이 낸 순 — 트리 기부 순위판(10-08 시즌 랭킹). 같으면 이름 순. */
    public List<Donor> topDonors(int limit) {

        List<Donor> top = new ArrayList<>();

        try (PreparedStatement statement = database.getConnection().prepareStatement(
                "SELECT uuid, name, amount FROM tree_donations WHERE amount > 0 ORDER BY amount DESC, name ASC LIMIT ?")) {

            statement.setInt(1, Math.max(0, limit));

            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    top.add(new Donor(UUID.fromString(result.getString("uuid")), result.getString("name"),
                            result.getLong("amount")));
                }
            }

        } catch (SQLException | IllegalArgumentException e) {
            ServerMod.LOGGER.error("트리 기부 순위를 읽지 못했습니다.", e);
        }

        return top;
    }

    // =========================
    // 트리 엔티티
    // =========================

    /** 지금 보여 줄 단계 — 미리보기 중이면 그것. */
    private int shownStage() {
        return previewStage >= 0 ? previewStage : stage();
    }

    private void showStage() {
        trees.removeIf(Entity::isRemoved);
        ItemStack model = model(shownStage());
        for (Display.ItemDisplay tree : trees) {
            ((ItemDisplayAccessor) tree).servermod$setItemStack(model);
        }
    }

    /** 시험 — 가짜 플레이어 옆 청크는 ENTITY_LOAD 가 안 와서 직접 맡긴다. 맡은 트리는 단계가 오르면 모델이 바뀐다. */
    public void watch(Display.ItemDisplay tree) {
        trees.add(tree);
    }

    /** 관리자 미리보기 — 그 단계를 1분 동안 보여 준다. */
    public void preview(int stage) {
        previewStage = Math.max(0, Math.min(STAGES.length - 1, stage));
        previewLeft = PREVIEW_TICKS;
        showStage();
    }

    /** 그 근처가 열려 있으면 트리·클릭 상자가 다 있는지 보고 없는 것을 세운다. 청크를 억지로 열지는 않는다. */
    private void ensure() {

        if (off) {
            return;
        }

        ServerLevel level = server.overworld();
        BlockPos at = place.blockPos();

        if (!level.isLoaded(at) || !level.areEntitiesLoaded(ChunkPos.pack(at))) {
            return;
        }

        trees.removeIf(Entity::isRemoved);
        clicks.removeIf(Entity::isRemoved);

        if (trees.isEmpty()) {
            trees.add(spawnTree(level, place, scale, shownStage()));
        }

        if (clicks.isEmpty()) {
            clicks.add(spawnClick(level, place, scale));
        }
    }

    /** 청크가 열려 나타난 것 — 꺼 뒀거나 자리에서 벗어났거나 이미 하나 있으면 지우고, 아니면 맡는다. */
    private <T extends Entity> void adopt(T entity, Set<T> tracked, Vec3 expected) {

        tracked.removeIf(Entity::isRemoved);

        if (off || entity.position().distanceTo(expected) > 0.05 || !tracked.isEmpty()) {
            entity.discard();
            return;
        }

        tracked.add(entity);

        if (entity instanceof Display.ItemDisplay tree) {
            ((ItemDisplayAccessor) tree).servermod$setItemStack(model(shownStage()));
        }
    }

    private void rebuild() {
        trees.forEach(Entity::discard);
        clicks.forEach(Entity::discard);
        trees.clear();
        clicks.clear();
        ensure();
    }

    /** 그 자리에 세운다(꺼 뒀으면 다시 켠다). 블록 가운데·블록 결 맞춤은 {@code /트리 설치} 쪽에서 한다. */
    @Override
    public void move(NpcPosition at) {
        place = at;
        PlaceConfig.set("tree", place);
        setOff(false);
        rebuild();
    }

    /** 자리는 그대로, 방향만. 준 각도는 그대로 쓴다. */
    @Override
    public void turn(float yaw) {
        place = new NpcPosition(place.x(), place.y(), place.z(), ((yaw % 360) + 360) % 360);
        PlaceConfig.set("tree", place);
        rebuild();
    }

    @Override
    public NpcPosition defaultPlace() {
        return DEFAULT_PLACE;
    }

    @Override
    public double resize(double wanted) {
        scale = clamp(wanted);
        PlaceConfig.setNumber("tree_scale", scale);
        rebuild();
        return scale;
    }

    /** 끈다 — 지금 열린 것은 바로, 나머지는 청크가 열릴 때 지운다. 기부는 그대로 받는다. */
    @Override
    public void remove() {
        setOff(true);
        trees.forEach(Entity::discard);
        clicks.forEach(Entity::discard);
        trees.clear();
        clicks.clear();
    }

    private void setOff(boolean value) {
        off = value;
        PlaceConfig.setNumber("tree_off", value ? 1 : 0);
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

    /** 크기 1 이 높이 3칸. */
    @Override
    public String sizeNote(double scale) {
        return "높이 " + PlaceCommands.number(3 * scale) + "칸";
    }

    @Override
    public boolean isOff() {
        return off;
    }

    private static double clamp(double value) {
        return Math.max(MIN_SCALE, Math.min(MAX_SCALE, value));
    }

    private static Vec3 treePos(NpcPosition at, double scale) {
        return new Vec3(at.x(), at.y() + MODEL_UP * scale, at.z());
    }

    public static ItemStack model(int stage) {
        ItemStack stack = new ItemStack(Items.SPRUCE_SAPLING);
        stack.set(DataComponents.ITEM_MODEL, Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "christmas_tree_" + stage));
        return stack;
    }

    /** 트리 하나 — 미리보기({@code DevPreview})도 같은 모양으로 세우려고 따로 뺐다. */
    public static Display.ItemDisplay spawnTree(ServerLevel level, NpcPosition at, double scale, int stage) {

        Display.ItemDisplay tree = EntityTypes.ITEM_DISPLAY.create(level, EntitySpawnReason.COMMAND);

        tree.setPos(treePos(at, scale));
        tree.setYRot(at.yaw() + YAW_OFFSET);
        tree.addTag(TAG);
        ((ItemDisplayAccessor) tree).servermod$setItemStack(model(stage));

        float size = (float) scale;
        DisplayAccessor display = (DisplayAccessor) tree;
        display.servermod$setTransformation(new Transformation(new Vector3f(), new Quaternionf(),
                new Vector3f(size, size, size), new Quaternionf()));
        // 모델이 크다 — 멀리서도 보이게(기본 1배는 64칸쯤에서 사라진다)
        display.servermod$setViewRange(2.0F);
        display.servermod$setShadowRadius(1.2F * size);
        display.servermod$setShadowStrength(0.6F);

        level.addFreshEntity(tree);
        return tree;
    }

    /** 트리 아래쪽을 덮는 클릭 상자 — 줄기와 첫째 층 정도. */
    public static Interaction spawnClick(ServerLevel level, NpcPosition at, double scale) {

        Interaction click = EntityTypes.INTERACTION.create(level, EntitySpawnReason.COMMAND);

        click.setPos(at.x(), at.y(), at.z());
        click.addTag(CLICK_TAG);

        InteractionAccessor accessor = (InteractionAccessor) click;
        accessor.servermod$setWidth((float) (2.4 * scale));
        accessor.servermod$setHeight((float) (2.6 * scale));
        accessor.servermod$setResponse(true);

        level.addFreshEntity(click);
        return click;
    }

    // =========================
    // DB
    // =========================

    private void createTable() {

        String sql = """
                CREATE TABLE IF NOT EXISTS tree_donations (
                    uuid TEXT PRIMARY KEY,
                    name TEXT,
                    -- 지금까지 기부한 잎
                    amount INTEGER NOT NULL DEFAULT 0
                )
                """;

        try (Statement statement = database.getConnection().createStatement()) {
            statement.executeUpdate(sql);
        } catch (SQLException e) {
            ServerMod.LOGGER.error("트리 기부 표 생성에 실패했습니다.", e);
        }
    }

    private long loadTotal() {
        try (Statement statement = database.getConnection().createStatement();
             ResultSet result = statement.executeQuery("SELECT COALESCE(SUM(amount), 0) FROM tree_donations")) {
            return result.next() ? result.getLong(1) : 0;
        } catch (SQLException e) {
            ServerMod.LOGGER.error("트리 기부 합계를 읽지 못했습니다.", e);
            return 0;
        }
    }

    private boolean addDonation(UUID uuid, String name, long amount) {

        try (PreparedStatement statement = database.getConnection().prepareStatement(
                "INSERT INTO tree_donations (uuid, name, amount) VALUES (?, ?, ?) "
                        + "ON CONFLICT (uuid) DO UPDATE SET amount = amount + excluded.amount, name = excluded.name")) {
            statement.setString(1, uuid.toString());
            statement.setString(2, name);
            statement.setLong(3, amount);
            statement.executeUpdate();
            return true;
        } catch (SQLException e) {
            ServerMod.LOGGER.error("트리 기부 기록 실패: {} ({})", uuid, amount, e);
            return false;
        }
    }
}
