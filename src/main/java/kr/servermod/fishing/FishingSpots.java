package kr.servermod.fishing;

import com.mojang.math.Transformation;
import kr.servermod.ServerMod;
import kr.servermod.event.VoyageEvent;
import kr.servermod.mixin.DisplayAccessor;
import kr.servermod.mixin.ItemDisplayAccessor;
import kr.servermod.mixin.TextDisplayAccessor;
import kr.servermod.npc.NpcPosition;
import kr.servermod.npc.PlaceConfig;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Brightness;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * 바다 낚시 스팟(1.7.0, 11-22 사용자 "모든 물 스팟이 낚시 속도 2배였으나, 이를 수정하고 인테리어를 새롭게 해 유저의 눈에 직접
 * '낚시 스팟' 이라는 곳이 보이게 해 항상 같은 자리에서 낚시하는 지루함 제거").
 *
 * <ul>
 *   <li>선장 여행 중 바다 월드의 요트 둘레 물 위에 스팟 셋이 생긴다 — 빨강 · 흰 줄 부표(불 켜진 꼭대기 · 물고기 깃발),
 *       그 위 "낚시 스팟" 글자와 남은 물고기 떼, 물 위에 눕힌 희미한 원(경계 · 11-23), 둘레의 물고기 물결 · 거품 · 고리,
 *       가끔 물고기가 튀어 오르는 물보라.</li>
 *   <li>찌가 스팟 안(가운데에서 {@link #RADIUS} 칸)에 떨어지면 입질 2배({@code FishingSpeedMixin}) · 대어 확률 +1%p
 *       ({@link FishTable#bigChance}). 스팟 밖 바다는 보통 낚시다.</li>
 *   <li>스팟은 물고기를 {@link #CATCHES} 마리 낚거나 2분 반 ~ 4분 반이 지나면 다른 자리로 옮겨 간다 — 늘 같은 자리에서
 *       낚지 않게. 옮길 때 바다에 있는 사람에게 알린다.</li>
 *   <li>자리는 요트 도착 자리에서 {@link #MIN_R} ~ {@link #MAX_R} 칸, 사방 두 칸이 탁 트인 물(요트 · 블록과 안 겹치게),
 *       스팟끼리 {@link #GAP} 칸 넘게 떨어진 곳. 범위는 {@code config/log_servermod-places.json} 의
 *       {@code fishing_spot_min} · {@code fishing_spot_max} 로 바꿀 수 있다.</li>
 * </ul>
 *
 * <p>표시 엔티티는 기억하지 않고 UUID 로 찾는다 — 청크가 닫혔다 열리면 객체가 바뀐다. 지금 스팟이 아닌 표시(끝난 여행 · 서버를
 * 다시 켬)는 청크가 열릴 때 지운다.
 */
public final class FishingSpots {

    public static final String TAG = ServerMod.MOD_ID + "_fishing_spot";
    /** 부표 모델(아이템 표시 엔티티 — 그림은 {@code tools/fish/buoy.py}). */
    public static final Identifier BUOY_MODEL = Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "fishing_buoy");
    /** 둘레 원 모델 — 물 위에 눕힌 반투명 고리(그림은 {@code tools/fish/spot_ring.py}). */
    public static final Identifier RING_MODEL = Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "fishing_spot_ring");
    /** 원 그림에서 고리 가운데 줄이 반 폭의 몇인지(64 칸 중 60 — spot_ring.py 의 RING_PX). 판 크기를 여기에 맞춘다. */
    static final float RING_FILL = 60f / 64f;

    /** 부표 크기 — 2 면 몸통이 블록 4분의 3 쯤, 등까지 두 칸 남짓(요트에서 한눈에 보이게). */
    static final float BUOY_SCALE = 2.0f;

    /** 스팟 수. */
    public static final int COUNT = 3;
    /** 찌가 가운데에서 이만큼(칸, 수평) 안이면 스팟 안. */
    public static final double RADIUS = 2.6;
    /** 이만큼 낚으면 옮겨 간다. */
    public static final int CATCHES = 6;
    /** 이만큼 지나면 옮겨 간다(ms) — 이 사이 아무 때. */
    static final long LIFE_MIN_MS = 150_000;
    static final long LIFE_MAX_MS = 270_000;
    static final double MIN_R = 5;
    static final double MAX_R = 16;
    static final double GAP = 7;

    /** 스팟 하나 — 가운데(물 위 높이)와 남은 것, 표시 엔티티 UUID. */
    static final class Spot {
        Vec3 center;
        long expiresAt;
        int catchesLeft;
        UUID buoy;
        UUID label;
        UUID ring;
        /** 시험용 대어 스팟 — 대어만 나오고 옮겨 가지 않는다(개발 서버 /selftest fishstage 만 세운다). */
        boolean bigOnly;

        Spot(Vec3 center, long expiresAt) {
            this.center = center;
            this.expiresAt = expiresAt;
            this.catchesLeft = CATCHES;
        }
    }

    private static final List<Spot> SPOTS = new ArrayList<>();
    private static final RandomSource RANDOM = RandomSource.create();
    private static int ticks;

    private FishingSpots() {
    }

    /** 지울 옛 표시 — 청크 상태를 바꾸는 도중(ENTITY_LOAD)에 지우면 바닐라가 돌던 목록이 깨진다. 다음 틱에 지운다. */
    private static final List<Entity> STALE = new ArrayList<>();

    public static void register() {
        // 지금 스팟이 아닌 표시는 청크가 열릴 때 지운다(끝난 여행 · 서버를 다시 켬)
        ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
            if (entity.entityTags().contains(TAG) && !known(entity.getUUID())) {
                STALE.add(entity);
            }
        });
    }

    private static boolean known(UUID uuid) {
        for (Spot spot : SPOTS) {
            if (uuid.equals(spot.buoy) || uuid.equals(spot.label) || uuid.equals(spot.ring)) {
                return true;
            }
        }
        return false;
    }

    /** 이 찌가 낚시 스팟 안에 있는지 — 낚시 2배 · 대어 확률. */
    public static boolean inSpot(FishingHook hook) {
        return VoyageEvent.inSea(hook.level()) && at(hook.position()) != null;
    }

    /** 이 찌가 시험용 대어 스팟 안에 있는지 — 낚시 표 대신 대어 하나. */
    public static boolean bigOnly(FishingHook hook) {
        if (!VoyageEvent.inSea(hook.level())) {
            return false;
        }
        Spot spot = at(hook.position());
        return spot != null && spot.bigOnly;
    }

    static Spot at(Vec3 position) {
        for (Spot spot : SPOTS) {
            double dx = position.x - spot.center.x;
            double dz = position.z - spot.center.z;
            if (dx * dx + dz * dz <= RADIUS * RADIUS && Math.abs(position.y - spot.center.y) < 3) {
                return spot;
            }
        }
        return null;
    }

    /** 지금 스팟 가운데들 — 시험 · 관리자 정보. */
    public static List<Vec3> centers() {
        return SPOTS.stream().map(spot -> spot.center).toList();
    }

    // =========================
    // 여행에 맞춰 — VoyageEvent 가 1초마다 · 끝날 때
    // =========================

    /**
     * 여행 중 바다에 누가 있으면 스팟을 세우고(없는 자리를 채우고) 시간이 다 된 스팟은 옮긴다. 여행이 끝났으면 치운다.
     * 매 틱 불러도 된다 — 무거운 일은 1초에 한 번.
     */
    public static void tick(ServerLevel sea, boolean active, NpcPosition anchor) {

        if (!STALE.isEmpty()) {
            for (Entity entity : STALE) {
                if (!entity.isRemoved() && !known(entity.getUUID())) {
                    entity.discard();
                }
            }
            STALE.clear();
        }
        if (sea == null) {
            return;
        }
        if (!active) {
            if (!SPOTS.isEmpty()) {
                clear(sea);
            }
            return;
        }

        List<ServerPlayer> fishers = sea.players();
        if (fishers.isEmpty()) {
            return;
        }

        ticks++;
        if (ticks % 10 == 0) {
            SPOTS.forEach(spot -> effects(sea, spot));
        }
        if (ticks % 20 != 0) {
            return;
        }

        long now = System.currentTimeMillis();
        while (SPOTS.stream().filter(spot -> !spot.bigOnly).count() < COUNT) {
            Spot spot = place(sea, anchor, now);
            if (spot == null) {
                break;
            }
            SPOTS.add(spot);
            show(sea, spot);
        }
        for (Spot spot : new ArrayList<>(SPOTS)) {
            if (now >= spot.expiresAt) {
                move(sea, spot, anchor, false);
            } else {
                ensureShown(sea, spot);
            }
        }

        // 찌가 스팟 안에 있으면 알려 준다 — 어디가 좋은 자리인지 손으로 느끼게
        for (ServerPlayer player : fishers) {
            if (player.fishing != null && !FishingGame.fighting(player) && inSpot(player.fishing)) {
                player.sendOverlayMessage(bigOnly(player.fishing)
                        ? Component.literal("대어 스팟(시험용) · 대어만 나옵니다").withStyle(ChatFormatting.GOLD)
                        : Component.literal("낚시 스팟 · 입질 2배 · 대어 확률 +1%p").withStyle(ChatFormatting.AQUA));
            }
        }
    }

    /** 여행이 끝났다 — 표시를 지우고 비운다. */
    public static void clear(ServerLevel sea) {
        for (Spot spot : SPOTS) {
            hide(sea, spot);
        }
        SPOTS.clear();
    }

    /** 스팟에서 한 마리 낚았다 — 다 낚으면 옮긴다. */
    static void onCatch(FishingHook hook) {
        Spot spot = at(hook.position());
        if (spot == null || spot.bigOnly || !(hook.level() instanceof ServerLevel sea)) {
            return;
        }
        spot.catchesLeft--;
        if (spot.catchesLeft <= 0) {
            move(sea, spot, null, true);
        } else {
            relabel(sea, spot);
        }
    }

    /** 다른 자리로 — 옛 자리에 물보라, 바다에 있는 사람에게 알림. anchor 가 null 이면 지금 스팟들의 가운데를 기준으로. */
    static void move(ServerLevel sea, Spot spot, NpcPosition anchor, boolean emptied) {

        hide(sea, spot);
        sea.sendParticles(ParticleTypes.SPLASH, spot.center.x, spot.center.y + 0.2, spot.center.z, 40, 1.2, 0.1, 1.2, 0.2);
        sea.playSound(null, spot.center.x, spot.center.y, spot.center.z, SoundEvents.GENERIC_SPLASH, SoundSource.AMBIENT, 0.8f, 1.2f);
        SPOTS.remove(spot);

        NpcPosition from = anchor != null ? anchor : VoyageAnchor.get();
        Spot next = from == null ? null : place(sea, from, System.currentTimeMillis());
        if (next != null) {
            SPOTS.add(next);
            show(sea, next);
        }
        for (ServerPlayer player : sea.players()) {
            player.sendSystemMessage(Component.literal(emptied ? "물고기 떼를 다 낚았습니다! 새 낚시 스팟이 생겼습니다."
                    : "물고기 떼가 자리를 옮겼습니다! 새 낚시 스팟을 찾아보세요.").withStyle(ChatFormatting.AQUA));
        }
    }

    // =========================
    // 자리 찾기
    // =========================

    /** 도착 자리 둘레에서 탁 트인 물 한 곳(못 찾으면 null). */
    static Spot place(ServerLevel sea, NpcPosition anchor, long now) {

        double minR = PlaceConfig.number("fishing_spot_min", MIN_R);
        double maxR = Math.max(minR + 1, PlaceConfig.number("fishing_spot_max", MAX_R));

        for (int attempt = 0; attempt < 80; attempt++) {
            double angle = RANDOM.nextDouble() * Math.PI * 2;
            double r = minR + RANDOM.nextDouble() * (maxR - minR);
            int x = (int) Math.floor(anchor.x() + Math.cos(angle) * r);
            int z = (int) Math.floor(anchor.z() + Math.sin(angle) * r);
            Integer surface = surface(sea, x, (int) Math.floor(anchor.y()), z);
            if (surface == null || !open(sea, x, surface, z)) {
                continue;
            }
            Vec3 center = new Vec3(x + 0.5, surface, z + 0.5);
            boolean far = SPOTS.stream().allMatch(other -> other.center.distanceTo(center) >= GAP);
            if (far) {
                return new Spot(center, now + LIFE_MIN_MS + (long) (RANDOM.nextDouble() * (LIFE_MAX_MS - LIFE_MIN_MS)));
            }
        }
        return null;
    }

    /** 이 기둥의 물 위 높이(물 블록 바로 위 y) — 위에서부터 내려가며 찾는다. */
    static Integer surface(ServerLevel sea, int x, int y, int z) {
        for (int at = y + 6; at >= y - 14; at--) {
            BlockPos pos = new BlockPos(x, at, z);
            if (sea.getFluidState(pos).is(FluidTags.WATER) && sea.getBlockState(pos.above()).isAir()) {
                return at + 1;
            }
        }
        return null;
    }

    /** 사방 두 칸이 물이고, 그 위 세 칸은 비었는지 — 요트 · 블록과 안 겹치게. */
    static boolean open(ServerLevel sea, int x, int surface, int z) {
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                BlockPos water = new BlockPos(x + dx, surface - 1, z + dz);
                if (!sea.getFluidState(water).is(FluidTags.WATER) || !sea.getBlockState(water).getCollisionShape(sea, water).isEmpty()) {
                    return false;
                }
                for (int up = 0; up < 3; up++) {
                    if (!sea.getBlockState(new BlockPos(x + dx, surface + up, z + dz)).isAir()) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    // =========================
    // 보이기 — 부표 · 글자 · 물결
    // =========================

    private static void show(ServerLevel sea, Spot spot) {

        sea.getChunkAt(BlockPos.containing(spot.center));

        Display.ItemDisplay buoy = EntityTypes.ITEM_DISPLAY.create(sea, EntitySpawnReason.COMMAND);
        Display.ItemDisplay ring = EntityTypes.ITEM_DISPLAY.create(sea, EntitySpawnReason.COMMAND);
        Display.TextDisplay label = EntityTypes.TEXT_DISPLAY.create(sea, EntitySpawnReason.COMMAND);
        if (buoy == null || ring == null || label == null) {
            return;
        }

        buoy.setPos(spot.center.x, spot.center.y - 0.15, spot.center.z);
        buoy.setYRot(RANDOM.nextFloat() * 360f);
        buoy.addTag(TAG);
        ItemStack model = new ItemStack(Items.PAPER);
        model.set(DataComponents.ITEM_MODEL, BUOY_MODEL);
        ((ItemDisplayAccessor) buoy).servermod$setItemStack(model);
        DisplayAccessor display = (DisplayAccessor) buoy;
        display.servermod$setTransformation(new Transformation(new Vector3f(0, 0.8f, 0), new Quaternionf(),
                new Vector3f(BUOY_SCALE, BUOY_SCALE, BUOY_SCALE), new Quaternionf()));
        display.servermod$setViewRange(3.0f);
        display.servermod$setShadowRadius(0);

        // 둘레 원 — 눕힌 반투명 고리, 가운데 줄이 딱 RADIUS(11-23 사용자 "약간 희미하게 원형으로").
        // 물 표면(물 블록 위 1/9 칸 아래)보다 조금 아래에 둔다 — 반투명 아이템은 물보다 먼저 그려져서, 물 위에 두면 그 밑 물이
        // 빠지고 바닥이 비쳐 회색 띠가 된다(미리보기로 확인). 물 밑이면 물이 위에 덮여 물 너머로 희미하게 보인다
        ring.setPos(spot.center.x, spot.center.y - 0.3, spot.center.z);
        ring.addTag(TAG);
        ItemStack ringModel = new ItemStack(Items.PAPER);
        ringModel.set(DataComponents.ITEM_MODEL, RING_MODEL);
        ((ItemDisplayAccessor) ring).servermod$setItemStack(ringModel);
        DisplayAccessor ringDisplay = (DisplayAccessor) ring;
        float side = (float) (RADIUS * 2 / RING_FILL);
        ringDisplay.servermod$setTransformation(new Transformation(new Vector3f(), new Quaternionf(),
                new Vector3f(side, 1, side), new Quaternionf()));
        ringDisplay.servermod$setViewRange(3.0f);
        ringDisplay.servermod$setShadowRadius(0);

        label.setPos(spot.center.x, spot.center.y + 3.0, spot.center.z);
        label.addTag(TAG);
        DisplayAccessor text = (DisplayAccessor) label;
        text.servermod$setBillboardConstraints(Display.BillboardConstraints.CENTER);
        text.servermod$setBrightnessOverride(Brightness.FULL_BRIGHT);
        text.servermod$setViewRange(3.0f);
        text.servermod$setTransformation(new Transformation(new Vector3f(), new Quaternionf(),
                new Vector3f(1.4f, 1.4f, 1.4f), new Quaternionf()));
        TextDisplayAccessor writer = (TextDisplayAccessor) label;
        writer.servermod$setLineWidth(200);
        writer.servermod$setBackgroundColor(0x50000000);
        writer.servermod$setText(labelText(spot));

        // UUID 를 먼저 적는다 — 넣는 순간 ENTITY_LOAD 가 "모르는 표시"로 보고 지우지 않게
        spot.buoy = buoy.getUUID();
        spot.label = label.getUUID();
        spot.ring = ring.getUUID();
        sea.addFreshEntity(buoy);
        sea.addFreshEntity(ring);
        sea.addFreshEntity(label);

        sea.playSound(null, spot.center.x, spot.center.y, spot.center.z, SoundEvents.FISH_SWIM, SoundSource.AMBIENT, 1.0f, 1.0f);
    }

    /** 청크가 닫혔다 열려 표시가 사라졌으면(열린 청크인데 못 찾음) 다시 세운다. */
    private static void ensureShown(ServerLevel sea, Spot spot) {
        if (!sea.isPositionEntityTicking(BlockPos.containing(spot.center))) {
            return;
        }
        if (spot.buoy == null || sea.getEntity(spot.buoy) == null || sea.getEntity(spot.label) == null
                || spot.ring == null || sea.getEntity(spot.ring) == null) {
            hide(sea, spot);
            show(sea, spot);
        }
    }

    private static void hide(ServerLevel sea, Spot spot) {
        for (UUID uuid : new UUID[]{spot.buoy, spot.label, spot.ring}) {
            Entity entity = uuid == null ? null : sea.getEntity(uuid);
            if (entity != null) {
                entity.discard();
            }
        }
        spot.buoy = null;
        spot.label = null;
        spot.ring = null;
    }

    private static void relabel(ServerLevel sea, Spot spot) {
        Entity entity = spot.label == null ? null : sea.getEntity(spot.label);
        if (entity instanceof Display.TextDisplay label) {
            ((TextDisplayAccessor) label).servermod$setText(labelText(spot));
        }
    }

    /** "낚시 스팟" + 남은 물고기 떼(● 남음 · ○ 낚음). */
    static Component labelText(Spot spot) {
        if (spot.bigOnly) {
            return Component.literal("대어 스팟(시험용)").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD)
                    .append(Component.literal("\n대어만 나옵니다").withStyle(ChatFormatting.WHITE));
        }
        MutableComponent text = Component.literal("낚시 스팟").withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD);
        text.append(Component.literal("\n물고기 떼 ").withStyle(ChatFormatting.WHITE));
        text.append(Component.literal("●".repeat(Math.max(0, spot.catchesLeft))).withStyle(ChatFormatting.GOLD));
        text.append(Component.literal("○".repeat(Math.max(0, CATCHES - spot.catchesLeft))).withStyle(ChatFormatting.DARK_GRAY));
        return text;
    }

    /** 반 초마다 — 둘레 고리 · 물고기 물결 · 거품, 가끔 물고기가 튀어 오른다. */
    private static void effects(ServerLevel sea, Spot spot) {

        double x = spot.center.x;
        double y = spot.center.y + 0.05;
        double z = spot.center.z;

        // 둘레 고리 — 어디까지가 스팟인지(흰 물보라 · 파란 물결이 천천히 돈다)
        // 점 하나에 신호 하나 — 스팟 셋이면 반 초에 50개 남짓(spark 로 본 서버가 빠듯해 가볍게)
        int points = 16;
        double turn = (ticks / 10 % points) * (Math.PI * 2 / points / 3);
        for (int i = 0; i < points; i++) {
            double a = turn + i * Math.PI * 2 / points;
            double rx = x + Math.cos(a) * RADIUS;
            double rz = z + Math.sin(a) * RADIUS;
            if (i % 2 == 0) {
                sea.sendParticles(ParticleTypes.SPLASH, rx, y + 0.15, rz, 2, 0.05, 0, 0.05, 0);
            } else {
                sea.sendParticles(ParticleTypes.DOLPHIN, rx, y + 0.1, rz, 2, 0.05, 0, 0.05, 0);
            }
        }
        // 물고기 물결 · 거품
        sea.sendParticles(ParticleTypes.FISHING, x, y, z, 4, RADIUS * 0.45, 0, RADIUS * 0.45, 0.02);
        sea.sendParticles(ParticleTypes.BUBBLE_POP, x, y, z, 3, RADIUS * 0.5, 0, RADIUS * 0.5, 0.01);
        // 가끔 튀어 오르는 물고기
        if (RANDOM.nextInt(6) == 0) {
            double fx = x + (RANDOM.nextDouble() - 0.5) * RADIUS * 1.4;
            double fz = z + (RANDOM.nextDouble() - 0.5) * RADIUS * 1.4;
            sea.sendParticles(ParticleTypes.SPLASH, fx, y + 0.1, fz, 14, 0.25, 0.05, 0.25, 0.15);
            sea.playSound(null, fx, y, fz, SoundEvents.FISH_SWIM, SoundSource.AMBIENT, 0.5f, 1.2f + RANDOM.nextFloat() * 0.3f);
        }
    }

    /** 요트 도착 자리 — 낚아서 옮길 때(틱 밖) 기준점. VoyageEvent 가 서버가 켜질 때 정한다. */
    public static final class VoyageAnchor {

        private static java.util.function.Supplier<NpcPosition> supplier = () -> null;

        private VoyageAnchor() {
        }

        public static void set(java.util.function.Supplier<NpcPosition> anchor) {
            supplier = anchor;
        }

        static NpcPosition get() {
            return supplier.get();
        }
    }

    /** 시험용 — 스팟을 다 지운다(표시 포함). */
    public static void resetForTest(ServerLevel sea) {
        clear(sea);
        ticks = 0;
    }

    /** 시험용 — 가운데 자리에 스팟 하나를 바로 세운다. */
    public static void addForTest(ServerLevel sea, Vec3 center) {
        Spot spot = new Spot(center, System.currentTimeMillis() + LIFE_MAX_MS);
        SPOTS.add(spot);
        show(sea, spot);
    }

    /** 시험용 — 도착 자리 둘레에서 자리를 찾아 스팟을 세운다(못 찾으면 false). */
    public static boolean placeForTest(ServerLevel sea, NpcPosition anchor) {
        Spot spot = place(sea, anchor, System.currentTimeMillis());
        if (spot == null) {
            return false;
        }
        SPOTS.add(spot);
        show(sea, spot);
        return true;
    }

    /**
     * 시험용 대어 스팟 — 도착 자리 둘레 트인 물에 하나 세운다(있던 것은 치우고). 대어만 나오고 옮겨 가지 않으며 스팟 셋과 따로 센다.
     * 개발 서버 /selftest fishstage 만 부른다(11-23 사용자 "테스트 환경에서 강제로 대어만 나오게 하는 스팟").
     */
    public static Vec3 addBigOnlyForTest(ServerLevel sea, NpcPosition anchor) {
        for (Spot old : new ArrayList<>(SPOTS)) {
            if (old.bigOnly) {
                hide(sea, old);
                SPOTS.remove(old);
            }
        }
        Spot spot = place(sea, anchor, System.currentTimeMillis());
        if (spot == null) {
            return null;
        }
        spot.bigOnly = true;
        spot.expiresAt = Long.MAX_VALUE;
        SPOTS.add(spot);
        show(sea, spot);
        return spot.center;
    }

    /** 시험용 — 한 마리 낚은 것처럼(그 자리의 스팟). */
    public static void catchForTest(FishingHook hook) {
        onCatch(hook);
    }

    /** 시험용 — 지금 스팟의 남은 수 · 표시 UUID. */
    public static List<int[]> stateForTest() {
        List<int[]> out = new ArrayList<>();
        for (Spot spot : SPOTS) {
            out.add(new int[]{spot.catchesLeft, spot.buoy == null ? 0 : 1, spot.label == null ? 0 : 1});
        }
        return out;
    }

    public static Set<UUID> entityIdsForTest() {
        Set<UUID> ids = new HashSet<>();
        for (Spot spot : SPOTS) {
            ids.add(spot.buoy);
            ids.add(spot.label);
            ids.add(spot.ring);
        }
        return ids;
    }
}
