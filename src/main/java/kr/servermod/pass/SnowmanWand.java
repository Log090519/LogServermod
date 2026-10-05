package kr.servermod.pass;

import com.mojang.math.Transformation;
import kr.servermod.ServerMod;
import kr.servermod.enchant.ModItems;
import kr.servermod.gui.Sounds;
import kr.servermod.mixin.DisplayAccessor;
import kr.servermod.mixin.ItemDisplayAccessor;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 눈사람 지팡이 — 시즌패스 손에 드는 것. 우클릭하면 바라본 바닥에 작은 눈사람이 쑥 솟았다가 10초 뒤 녹는다.
 *
 * <p>눈사람은 블록이 아니라 <b>아이템 표시 엔티티</b>다. 모양은 리소스의 {@code snowman_figure} 모델
 * (tools/held/install.py)이고, 클라이언트가 그린다. 그래서 땅을 건드리지 않고(부지 보호와 상관없음),
 * 부딪히지도 않는다. 크기를 보간으로 바꿔 솟고 녹는 모습을 낸다.
 *
 * <ul>
 *   <li><b>눈·얼음 위(눈 블록 · 눈 층 · 가루눈 · 얼음 종류)면 녹지 않는다</b>(10-05 사용자). 1초마다 발밑을 보고,
 *       눈 층을 치우는 식으로 발밑만 바뀌면 그때부터 10초 뒤 녹는다.</li>
 *   <li><b>받침이 사라지면 떨어진다</b>(10-05 사용자: 눈 블록을 치우니 공중에 떠 있었다). 중력은 여기서 직접 —
 *       매 틱 아래 받침 윗면까지 내려 보낸다. 눈·얼음에 떨어지면 거기서 다시 녹지 않고 서 있고, 다른 블록에 떨어지면
 *       <b>찌그러져 사라진다</b>. 서 있는 칸에 누가 블록을 놓아도 찌그러진다.</li>
 * </ul>
 *
 * <p>ChatGPT 가 떨어지는 아이템 엔티티로 바꾼 판을 시험해 봤는데(10-05), 아이템 엔티티는 바닥에서 늘 빙글빙글 돌고
 * 들썩여서 눈사람이 사람을 보지 않고, 깔때기에 빨려 들어갈 수 있었다. 그래서 표시 엔티티에 중력만 붙였다.
 *
 * <p>한 사람에 하나 — 새로 부르면 앞의 것이 바로 녹는다. 상점 지팡이(100번)와 달리 무한이다.
 * 서버가 꺼지면 남은 눈사람을 지우고, 혹시 저장된 채 남았다면 다시 불러올 때 지운다({@link #TAG}).
 * 녹지 않는 눈사람도 주변에 아무도 없어 그 땅이 내려가면 그때 사라진다.
 */
public class SnowmanWand {

    /** 이 표식이 붙은 표시 엔티티는 눈사람이다. 살아 있는 목록에 없으면 남은 것이라 지운다. */
    public static final String TAG = "log_servermod_snowman";

    private static final Identifier MODEL = Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "snowman_figure");

    private static final int COOLDOWN_TICKS = 40;
    private static final int LIFE_TICKS = 200;
    private static final int GROW_TICKS = 6;
    private static final int MELT_TICKS = 16;
    /** 떨어져 찌그러지는 건 녹는 것보다 훨씬 빠르다. */
    private static final int SQUASH_TICKS = 4;
    private static final double REACH = 5.0;

    /** 모델(높이 25 픽셀)을 줄이는 배율 — 무릎~허리 높이(약 1 블록). */
    private static final float SCALE = 0.6f;

    /** 공중을 겨눴을 때 아래로 찾아 내려가는 칸 수. */
    private static final int MAX_DROP = 3;

    /** 눈 위 눈사람이 아직 눈 위에 있는지 보는 간격. */
    private static final int SNOW_CHECK_TICKS = 20;

    /** 떨어질 때 틱마다 붙는 속도와 최대 속도(블록/틱). 바닐라 낙하하는 모래(0.04)와 비슷하게. */
    private static final double GRAVITY = 0.04;
    private static final double MAX_FALL = 1.5;

    /** 받침을 찾아 아래로 보는 칸 수. 그보다 깊으면 받침 없이 계속 떨어진다. */
    private static final int SUPPORT_SCAN = 64;

    /** 위치가 바뀔 때 클라이언트가 이만큼에 걸쳐 부드럽게 옮긴다(틱). */
    private static final int MOVE_SMOOTH_TICKS = 2;

    private static final double EPS = 1.0E-4;

    private static final class Snowman {
        final Display.ItemDisplay entity;
        final UUID owner;
        int age;
        /** 이 나이가 되면 녹기 시작. -1 이면 녹지 않음(눈·얼음 위). */
        int meltAt;
        int meltEnd = -1;
        /** 아래로 떨어지는 속도. 0 이면 서 있다. */
        double fallSpeed;

        Snowman(Display.ItemDisplay entity, UUID owner, boolean onSnow) {
            this.entity = entity;
            this.owner = owner;
            this.meltAt = onSnow ? -1 : LIFE_TICKS - MELT_TICKS;
        }
    }

    private final List<Snowman> snowmen = new ArrayList<>();
    private final Map<UUID, Snowman> byOwner = new HashMap<>();
    private final Set<UUID> live = new HashSet<>();

    public void register() {

        UseItemCallback.EVENT.register((player, level, hand) -> {

            ItemStack stack = player.getItemInHand(hand);

            if (!stack.is(ModItems.SNOWMAN_WAND)) {
                return InteractionResult.PASS;
            }

            if (player.getCooldowns().isOnCooldown(stack)) {
                return InteractionResult.FAIL;
            }

            if (level.isClientSide() || !(player instanceof ServerPlayer serverPlayer)) {
                return InteractionResult.SUCCESS;
            }

            if (summon(serverPlayer)) {
                serverPlayer.getCooldowns().addCooldown(stack, COOLDOWN_TICKS);
            } else {
                Sounds.deny(serverPlayer);
            }

            return InteractionResult.SUCCESS;
        });

        // 서버가 꺼질 때 저장되기 전에 치운다. 그래도 남은 것(튕김 등)은 다시 불러올 때 지운다
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> removeAll());
        ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
            if (entity.entityTags().contains(TAG) && !live.contains(entity.getUUID())) {
                entity.discard();
            }
        });
    }

    /** 바라본 바닥에 눈사람을 세운다. 세울 곳이 없으면(허공·벽 속) false. */
    public boolean summon(ServerPlayer player) {

        HitResult hit = player.pick(REACH, 1.0f, false);

        if (!(hit instanceof BlockHitResult block) || hit.getType() != HitResult.Type.BLOCK) {
            return false;
        }

        ServerLevel level = player.level();
        BlockPos spot = block.getDirection() == Direction.UP
                ? block.getBlockPos().above()
                : block.getBlockPos().relative(block.getDirection());

        Double ground = groundY(level, spot);

        for (int i = 0; i < MAX_DROP && ground == null && isOpen(level, spot); i++) {
            spot = spot.below();
            ground = groundY(level, spot);
        }

        if (ground == null || !isOpen(level, spot)) {
            return false;
        }

        // 앞의 것은 바로 녹인다 — 한 사람에 하나
        Snowman previous = byOwner.get(player.getUUID());
        if (previous != null) {
            melt(previous, MELT_TICKS);
        }

        Display.ItemDisplay display = EntityTypes.ITEM_DISPLAY.create(level, EntitySpawnReason.TRIGGERED);

        if (display == null) {
            return false;
        }

        double x = spot.getX() + 0.5;
        double z = spot.getZ() + 0.5;

        display.setPos(x, ground, z);
        // 얼굴이 부른 사람을 본다
        display.setYRot(player.getYRot());
        display.addTag(TAG);

        ItemStack figure = new ItemStack(Items.SNOWBALL);
        figure.set(DataComponents.ITEM_MODEL, MODEL);
        ((ItemDisplayAccessor) display).servermod$setItemStack(figure);

        DisplayAccessor accessor = (DisplayAccessor) display;
        accessor.servermod$setTransformation(transform(0.05f, 0.05f));
        accessor.servermod$setPosRotInterpolationDuration(MOVE_SMOOTH_TICKS);

        Snowman snowman = new Snowman(display, player.getUUID(), onSnow(level, display.getX(), ground, display.getZ()));
        live.add(display.getUUID());
        snowmen.add(snowman);
        byOwner.put(player.getUUID(), snowman);
        level.addFreshEntity(display);

        level.sendParticles(ParticleTypes.ITEM_SNOWBALL, x, ground + 0.3, z, 14, 0.25, 0.2, 0.25, 0.05);
        level.playSound(null, x, ground, z, SoundEvents.SNOW_PLACE, SoundSource.PLAYERS, 1.0f, 1.1f);

        return true;
    }

    public void tick() {

        for (Iterator<Snowman> it = snowmen.iterator(); it.hasNext(); ) {

            Snowman snowman = it.next();
            snowman.age++;

            // 청크가 내려가 저장된 경우 등 — 놓아 주면 다시 불러올 때 지워진다
            if (snowman.entity.isRemoved()) {
                forget(snowman);
                it.remove();
                continue;
            }

            // 첫 틱엔 아주 작게 보내 두고, 그다음 틱에 원래 크기로 보간 — 같은 틱에 하면 클라이언트가 처음 모습을 모른다
            if (snowman.age == 2) {
                DisplayAccessor accessor = (DisplayAccessor) snowman.entity;
                accessor.servermod$setTransformation(transform(SCALE, SCALE));
                accessor.servermod$setInterpolationDuration(GROW_TICKS);
                accessor.servermod$setInterpolationDelay(0);
            }

            if (snowman.meltEnd < 0 && snowman.entity.level() instanceof ServerLevel level) {
                fall(level, snowman);
            }

            // 눈 위 눈사람 — 발밑 눈 층만 치워지는 등(떨어지지 않고) 발밑이 바뀌면 지금부터 10초
            if (snowman.meltEnd < 0 && snowman.meltAt < 0 && snowman.fallSpeed == 0
                    && snowman.age % SNOW_CHECK_TICKS == 0
                    && snowman.entity.level() instanceof ServerLevel level
                    && !onSnow(level, snowman.entity.getX(), snowman.entity.getY(), snowman.entity.getZ())) {
                snowman.meltAt = snowman.age + LIFE_TICKS - MELT_TICKS;
            }

            if (snowman.meltEnd < 0 && snowman.meltAt >= 0 && snowman.age >= snowman.meltAt) {
                melt(snowman, MELT_TICKS);
            }

            if (snowman.meltEnd >= 0 && snowman.age >= snowman.meltEnd) {
                vanish(snowman);
                forget(snowman);
                it.remove();
            }
        }
    }

    /**
     * 한 틱 중력. 발밑 받침까지 틈이 있으면 내려가고, 닿는 순간 받침이 눈·얼음이면 녹지 않는 눈사람으로,
     * 아니면 찌그러뜨린다. 서 있는 칸이 블록으로 막혔어도 찌그러뜨린다.
     */
    private void fall(ServerLevel level, Snowman snowman) {

        Display.ItemDisplay entity = snowman.entity;
        double x = entity.getX();
        double y = entity.getY();
        double z = entity.getZ();

        double top = supportTop(level, x, y, z);

        if (Double.isInfinite(top) && top > 0) {
            squash(level, snowman);
            return;
        }

        if (!Double.isNaN(top) && y - top <= EPS) {
            return;
        }

        snowman.fallSpeed = Math.min(snowman.fallSpeed + GRAVITY, MAX_FALL);
        double next = y - snowman.fallSpeed;

        // 받침에 닿았다
        if (!Double.isNaN(top) && next <= top) {
            entity.setPos(x, top, z);
            snowman.fallSpeed = 0;

            if (onSnow(level, x, top, z)) {
                snowman.meltAt = -1;
                level.playSound(null, x, top, z, SoundEvents.SNOW_STEP, SoundSource.PLAYERS, 0.8f, 1.0f);
            } else {
                squash(level, snowman);
            }
            return;
        }

        // 받침 없이 세계 밑으로 빠졌다
        if (next < level.getMinY() - 8) {
            entity.discard();
            return;
        }

        entity.setPos(x, next, z);
    }

    /** 떨어져 납작해진다 — 녹는 것과 같은 모양을 훨씬 빠르게, 소리·눈가루는 크게. */
    private void squash(ServerLevel level, Snowman snowman) {

        Display.ItemDisplay entity = snowman.entity;
        level.sendParticles(ParticleTypes.ITEM_SNOWBALL, entity.getX(), entity.getY() + 0.2, entity.getZ(),
                24, 0.3, 0.15, 0.3, 0.12);
        level.playSound(null, entity.getX(), entity.getY(), entity.getZ(),
                SoundEvents.SNOW_BREAK, SoundSource.PLAYERS, 1.0f, 0.7f);

        melt(snowman, SQUASH_TICKS);
    }

    /** 지금 서 있는 눈사람 수 — 자가 시험용. */
    public int count() {
        return snowmen.size();
    }

    /** 이 사람이 세운(아직 녹기 전) 눈사람. 없으면 null — 자가 시험용. */
    public Display.ItemDisplay of(UUID owner) {
        Snowman snowman = byOwner.get(owner);
        return snowman == null ? null : snowman.entity;
    }

    /** 옆으로 퍼지며 주저앉는다. 다 녹으면 tick 이 지운다. */
    private void melt(Snowman snowman, int ticks) {

        if (snowman.meltEnd >= 0) {
            return;
        }

        snowman.meltEnd = snowman.age + ticks;

        DisplayAccessor accessor = (DisplayAccessor) snowman.entity;
        accessor.servermod$setTransformation(transform(SCALE * 1.35f, 0.04f));
        accessor.servermod$setInterpolationDuration(ticks);
        accessor.servermod$setInterpolationDelay(0);

        if (byOwner.get(snowman.owner) == snowman) {
            byOwner.remove(snowman.owner);
        }
    }

    private static void vanish(Snowman snowman) {

        Display.ItemDisplay entity = snowman.entity;

        if (entity.level() instanceof ServerLevel level) {
            level.sendParticles(ParticleTypes.ITEM_SNOWBALL, entity.getX(), entity.getY() + 0.1, entity.getZ(),
                    16, 0.3, 0.05, 0.3, 0.05);
            level.playSound(null, entity.getX(), entity.getY(), entity.getZ(),
                    SoundEvents.SNOW_BREAK, SoundSource.PLAYERS, 0.8f, 0.9f);
        }

        entity.discard();
    }

    private void forget(Snowman snowman) {
        live.remove(snowman.entity.getUUID());
        if (byOwner.get(snowman.owner) == snowman) {
            byOwner.remove(snowman.owner);
        }
    }

    private void removeAll() {
        for (Snowman snowman : snowmen) {
            snowman.entity.discard();
        }
        snowmen.clear();
        byOwner.clear();
        live.clear();
    }

    /**
     * 가로 배율 · 세로 배율. 아이템 모델은 엔티티 위치를 가운데로 그려서(모델 바닥이 -0.5) 세로 배율의 절반만큼
     * 올려야 바닥에 선다.
     */
    private static Transformation transform(float wide, float tall) {
        return new Transformation(new Vector3f(0, tall * 0.5f, 0), new Quaternionf(),
                new Vector3f(wide, tall, wide), new Quaternionf());
    }

    /** 이 칸에 서면 발이 닿는 높이 — 아래 블록 윗면. 아래가 비었으면 null. */
    private static Double groundY(ServerLevel level, BlockPos spot) {

        BlockPos below = spot.below();
        VoxelShape shape = level.getBlockState(below).getCollisionShape(level, below);

        return shape.isEmpty() ? null : below.getY() + shape.max(Direction.Axis.Y);
    }

    /**
     * 발(x, y, z) 아래로 가장 높은 받침 윗면. 발이 든 칸부터 아래로 본다(눈 층처럼 칸 안에서 끝나는 받침도 잡힌다).
     * 받침이 {@link #SUPPORT_SCAN} 칸 안에 없으면 NaN, 발이 든 칸이 발보다 높이 막혀 있으면(누가 블록을 놓음) +∞.
     */
    private static double supportTop(ServerLevel level, double x, double y, double z) {

        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int bx = Mth.floor(x);
        int bz = Mth.floor(z);
        int feet = Mth.floor(y + EPS);

        for (int by = feet; by > feet - SUPPORT_SCAN && by >= level.getMinY(); by--) {

            pos.set(bx, by, bz);
            VoxelShape shape = level.getBlockState(pos).getCollisionShape(level, pos);

            if (shape.isEmpty()) {
                continue;
            }

            double top = by + shape.max(Direction.Axis.Y);

            if (top <= y + EPS) {
                return top;
            }

            if (by == feet && shape.min(Direction.Axis.Y) + by < y + 0.5) {
                return Double.POSITIVE_INFINITY;
            }
        }

        return Double.NaN;
    }

    /**
     * 발밑이 눈·얼음인지 — 발이 든 칸의 눈 층, 또는 발 바로 아래 블록(눈 블록 · 가루눈 · 얼음 종류).
     * 바닐라 #snow · #ice 태그.
     */
    private static boolean onSnow(ServerLevel level, double x, double y, double z) {

        BlockPos feet = BlockPos.containing(x, y + EPS, z);
        BlockPos below = BlockPos.containing(x, y - EPS, z);

        return isSnowOrIce(level.getBlockState(feet)) || isSnowOrIce(level.getBlockState(below));
    }

    private static boolean isSnowOrIce(BlockState state) {
        return state.is(BlockTags.SNOW) || state.is(BlockTags.ICE);
    }

    /** 몸이 들어갈 수 있는 칸인지(공기·풀·눈 한 겹처럼 부딪히지 않는 것). */
    private static boolean isOpen(ServerLevel level, BlockPos spot) {
        return level.getBlockState(spot).getCollisionShape(level, spot).isEmpty();
    }
}
