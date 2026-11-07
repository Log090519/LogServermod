package kr.servermod.enchant;

import kr.servermod.ServerMod;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.BonemealableBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

/**
 * 괭이 3종: 풍작 / 도를 넘은 행운 / 농사기계.
 *
 * <p>레거시는 작물 다섯 종(밀·당근·감자·비트·네더와트)을 손으로 적어둔 표에 의존했다.
 * Farmer's Delight 작물이 들어오면서 그 표가 통째로 구멍이 됐고, 앞으로 모드를 더
 * 붙일 때마다 같은 일이 반복될 참이었다. 그래서 세 효과 모두 블록·아이템에게 직접
 * 물어보는 방식으로 바꿨다 — 어떤 작물이 오든 손댈 것이 없다.
 */
final class HoeEffects {

    private static final int TICKS_PER_CHECK = 20;

    /** 이만큼 가만히 있어야 주변 작물이 빨리 자란다. */
    private static final long STILL_REQUIRED_MS = 3_000L;

    /**
     * 레벨별 (반경, 초당 자라게 할 작물 수).
     *
     * <p>처음에는 반경 2/5/7 에 초당 24개였는데, 그러면 30분 걸릴 밭이 1분 만에 다 익었다.
     * 설명은 "빠르게 자랍니다"이고 원래 의도도 1.5배였는데 실제로는 30배였다. 그 결과
     * 농사 수입이 시간당 8만 코인까지 나와서, 채굴·낚시·퀘스트가 전부 의미를 잃었다
     * (그때 부지 한 칸이 5만이었다). 여기 숫자가 서버 경제를 직접 정한다 — 함부로 올리지 말 것.
     *
     * <p>레벨 3 기준 9×9 밭이 약 3분에 다 자란다. 자연 성장이 30분쯤이니 약 7배다.
     */
    private static final int[] RADIUS_BY_LEVEL = {0, 2, 3, 4};
    private static final int[] GROWTH_BY_LEVEL = {0, 1, 2, 3};

    private final Random random = new Random();

    /** 플레이어 UUID → 지금 서 있는 칸에 들어온 시각. */
    private final Map<UUID, Long> stillSince = new HashMap<>();
    private final Map<UUID, BlockPos> lastPos = new HashMap<>();

    private int tickCounter;

    /** 성장시킬 후보를 담아두는 곳. 매초 새로 만들지 않으려고 하나를 돌려 쓴다. */
    private final List<BlockPos> candidates = new ArrayList<>();

    // =========================
    // 수확
    // =========================

    void onBlockBroken(SpecialEnchants enchants, ServerLevel level, ServerPlayer player,
                       ItemStack tool, BlockPos pos, BlockState state) {

        IntegerProperty age = ageProperty(state);

        // 다 자란 작물만 대상
        if (age == null || state.getValue(age) < maxValue(age)) {
            return;
        }

        bumperCrop(enchants, level, player, tool, pos, state);
        autoFarmer(enchants, level, player, tool, pos, state.getBlock());
    }

    private void bumperCrop(SpecialEnchants enchants, ServerLevel level, ServerPlayer player,
                            ItemStack tool, BlockPos pos, BlockState state) {

        int enchantLevel = enchants.level(tool, SpecialEnchant.BUMPER_CROP);

        if (enchantLevel <= 0 || random.nextDouble() >= 0.05) {
            return;
        }

        int extra = switch (enchantLevel) {
            case 1 -> 2;
            case 2 -> 5;
            case 3 -> 10;
            default -> 0;
        };

        if (extra <= 0) {
            return;
        }

        Item produce = produceOf(state, level, player, tool, pos);

        if (produce == Items.AIR) {
            return;
        }

        Block.popResource(level, pos, new ItemStack(produce, extra));
    }

    /**
     * 이 작물에서 "수확물"이라 부를 만한 것을 고른다.
     *
     * <p>레거시는 심는 아이템을 그대로 더 줬다. 밀 풍작이 터지면 밀이 아니라 씨앗이
     * 쏟아졌다는 뜻이다. 대신 블록이 실제로 떨구는 것을 보고, 그중 <b>심을 수 없는
     * 것</b>을 고른다 — 심을 수 있는 것은 정의상 씨앗이다.
     *
     * <p>당근·감자·양파처럼 수확물이 곧 씨앗인 작물은 고를 것이 없으므로 첫 드롭을 쓴다.
     */
    private static Item produceOf(BlockState state, ServerLevel level, ServerPlayer player,
                                  ItemStack tool, BlockPos pos) {

        Item fallback = Items.AIR;

        for (ItemStack drop : Block.getDrops(state, level, pos, null, player, tool)) {

            if (drop.isEmpty()) {
                continue;
            }

            if (fallback == Items.AIR) {
                fallback = drop.getItem();
            }

            if (!(drop.getItem() instanceof BlockItem)) {
                return drop.getItem();
            }
        }

        return fallback;
    }

    /**
     * 보조 손에 맞는 씨앗을 들고 있어야 다시 심는다 (레거시와 동일).
     *
     * <p>무엇이 씨앗인지는 아이템에게 직접 묻는다. 씨앗은 전부 {@link BlockItem} 이고
     * 자기가 어떤 블록을 놓는지 알고 있다.
     */
    private void autoFarmer(SpecialEnchants enchants, ServerLevel level, ServerPlayer player,
                            ItemStack tool, BlockPos pos, Block crop) {

        ItemStack offHand = player.getOffhandItem();
        BlockItem seed = seedFor(enchants, tool, offHand, crop);

        if (seed == null) {
            return;
        }

        // 직접 블록을 놓지 않고 아이템에게 심으라고 시킨다.
        //
        // 벼를 캔 자리는 공기가 아니라 물이고, 벼는 그 물이 그대로 있어야 살아남는다.
        // 직접 놓으면 물이 지워져 심자마자 떨어진다. 어디에 어떤 상태로 놓을지는
        // 아이템과 블록이 이미 알고 있으니 그쪽에 맡기는 편이 모든 작물에 맞다.
        BlockHitResult hit = new BlockHitResult(
                Vec3.atCenterOf(pos), Direction.UP, pos.below(), false);

        seed.place(new BlockPlaceContext(player, InteractionHand.OFF_HAND, offHand, hit));
    }

    /** 다시 심을 씨앗 — 농사기계 괭이를 들고 보조 손에 이 작물의 씨앗이 있을 때만, 아니면 null. */
    private static BlockItem seedFor(SpecialEnchants enchants, ItemStack tool, ItemStack offHand, Block crop) {
        if (enchants.level(tool, SpecialEnchant.AUTO_FARMER) <= 0) {
            return null;
        }
        return offHand.getItem() instanceof BlockItem seed && seed.getBlock() == crop ? seed : null;
    }

    /**
     * 다시 심어 줄 작물이 덜 자랐는데 깨려는가 — 막는다(11-07 "몇 번은 심어지고 몇 번은 안 심어진대"). 작물은 바로 깨지는 블록이라
     * 생존 모드에서도 깨는 사이 기다림이 없어서, 왼쪽 버튼을 누른 채 있으면 방금 심은 새싹이 곧바로 다시 깨졌고, 덜 자란 작물은
     * 다시 심지 않아 빈 땅이 됐다. 씨앗을 안 든 블록(사탕수수처럼 age 만 있는 것)은 그대로 깬다.
     */
    boolean keepsUnripe(SpecialEnchants enchants, ServerPlayer player, BlockState state) {
        IntegerProperty age = ageProperty(state);
        return age != null && state.getValue(age) < maxValue(age)
                && seedFor(enchants, player.getMainHandItem(), player.getOffhandItem(), state.getBlock()) != null;
    }

    // =========================
    // 도를 넘은 행운
    // =========================

    void tick(SpecialEnchants enchants, MinecraftServer server) {

        if (++tickCounter < TICKS_PER_CHECK) {
            return;
        }

        tickCounter = 0;

        long now = System.currentTimeMillis();

        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            tickPlayer(enchants, player, now);
        }
    }

    private void tickPlayer(SpecialEnchants enchants, ServerPlayer player, long now) {

        UUID uuid = player.getUUID();

        int level = enchants.level(player.getMainHandItem(), SpecialEnchant.OVERGROWN_LUCK);

        if (level <= 0) {
            stillSince.remove(uuid);
            lastPos.remove(uuid);
            return;
        }

        BlockPos pos = player.blockPosition();

        // 레거시는 이동 이벤트로 판정했는데, 어차피 1초마다 보므로 위치만 비교하면 된다
        if (!pos.equals(lastPos.get(uuid))) {
            lastPos.put(uuid, pos);
            stillSince.put(uuid, now);
            return;
        }

        Long since = stillSince.get(uuid);

        if (since == null || now - since < STILL_REQUIRED_MS) {
            return;
        }

        if (level >= RADIUS_BY_LEVEL.length) {
            return;
        }

        grow(player.level(), pos, RADIUS_BY_LEVEL[level], GROWTH_BY_LEVEL[level]);
    }

    /**
     * 주변 작물 몇 개를 골라 성장을 한 번씩 더 시킨다.
     *
     * <p>나이 값을 직접 올리지 않고 블록에게 성장을 시킨다. 숫자만 올리면 벼처럼 두 칸을
     * 차지하는 작물이 윗칸을 못 만들고 멈춘다. 블록 자신의 성장 로직을 태우면 그 모드가
     * 의도한 대로 자란다.
     *
     * <p>대상을 뼛가루가 먹히는 블록으로 좁힌 이유: 나이 값만 보고 고르면 불(fire)이
     * 걸린다. 괭이를 들고 가만히 서 있는 것만으로 주변에 불이 번지게 된다.
     *
     * <p>후보를 모은 뒤 그중에서 무작위로 고른다. 예전에는 좌표 순서대로 훑다가 상한에
     * 걸려 멈췄는데, 그러면 밭의 같은 구석만 계속 자라고 반대쪽은 영영 안 자랐다.
     */
    private void grow(ServerLevel level, BlockPos center, int radius, int count) {

        candidates.clear();

        for (BlockPos pos : BlockPos.betweenClosed(
                center.offset(-radius, -2, -radius),
                center.offset(radius, 2, radius))) {

            BlockState state = level.getBlockState(pos);

            if (!(state.getBlock() instanceof BonemealableBlock)) {
                continue;
            }

            IntegerProperty age = ageProperty(state);

            if (age == null || state.getValue(age) >= maxValue(age)) {
                continue;
            }

            // 자연 성장 대상이 아닌 블록에 성장 틱을 물리면 무슨 일이 날지 모른다
            if (!state.isRandomlyTicking()) {
                continue;
            }

            candidates.add(pos.immutable());
        }

        for (int i = 0; i < count && !candidates.isEmpty(); i++) {

            BlockPos pos = candidates.remove(random.nextInt(candidates.size()));

            // 남의 모드 코드를 부르는 자리다. 블록 하나가 이상하다고 서버가
            // 내려가서는 안 되므로 여기서 막고 로그만 남긴다.
            try {
                level.getBlockState(pos).randomTick(level, pos, level.getRandom());
            } catch (RuntimeException e) {
                ServerMod.LOGGER.error("작물 성장 처리 중 오류: {}", pos, e);
            }
        }
    }

    // =========================
    // 작물 나이 속성
    // =========================

    /**
     * 블록에 붙은 {@code age} 속성을 찾는다.
     *
     * 레거시는 Bukkit 의 {@code Ageable} 인터페이스를 썼는데 대응물이 없어서 속성을 직접
     * 뒤진다. 덕분에 Farmer's Delight 가 추가한 작물도 age 만 있으면 그대로 잡힌다.
     */
    private static IntegerProperty ageProperty(BlockState state) {

        for (Property<?> property : state.getProperties()) {
            if (property instanceof IntegerProperty integer && "age".equals(property.getName())) {
                return integer;
            }
        }

        return null;
    }

    private static int maxValue(IntegerProperty property) {
        return Collections.max(property.getPossibleValues());
    }
}
