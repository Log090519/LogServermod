package kr.servermod.travel;

import io.netty.buffer.ByteBuf;
import kr.servermod.ServerMod;
import kr.servermod.enchant.ModItems;
import kr.servermod.gui.Sounds;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 월드 이동 주민 — 로비 입구의 주민을 우클릭하면 어느 월드로 갈지 묻는 창(11-11 사용자). 월드 2 · 3 을 고르면 X · Z 가 -1024 ~ 1024 인
 * 무작위 자리의 땅 위로 보낸다. 귀환 주문서가 가방에 있어야 갈 수 있고, 쓰지는 않는다(돌아올 때 쓰라고 — 11-11 사용자 "가지고만 있으면 됨").
 * 돌아오는 길은 귀환 주문서의 "스폰으로"(본 월드 로비).
 *
 * <p>창은 귀환 주문서 창과 같은 규칙(열 때마다 창 번호, 지난 창의 누름은 버림, 한 창에서 한 번). 자리는 청크를 비동기로 불러
 * 고른다 — 바다 · 용암 · 가루눈 · 선인장 위면 다른 자리로, {@value #TRIES} 번 안에 못 찾으면 안내만. 누른 그 틱에 보내지 않는다.
 */
public final class WorldTravel {

    /** 무작위 자리 범위(사용자 "X, Z = -1024 ~ 1024"). */
    public static final int RANGE = 1024;
    static final int TRIES = 12;

    private static final Map<UUID, Integer> SESSIONS = new HashMap<>();
    private static final Set<UUID> SEARCHING = new HashSet<>();
    private static int nextId = 1;

    private WorldTravel() {
    }

    /** 주민 우클릭 — 창을 연다. 우리 모드가 없는 클라이언트(가짜 플레이어 포함)면 false. */
    public static boolean open(ServerPlayer player) {

        if (!ServerPlayNetworking.canSend(player, Payload.TYPE)) {
            return false;
        }

        if (player.containerMenu != player.inventoryMenu) {
            player.closeContainer();
        }
        int session = begin(player);
        Sounds.click(player);
        ServerPlayNetworking.send(player, new Payload(session, hasScroll(player), Math.max(1, ExtraWorlds.number(player.level()))));
        return true;
    }

    /** 창을 연 것으로 적고 창 번호를 돌려준다. 시험은 신호 없이 여기부터 부른다. */
    public static int begin(ServerPlayer player) {
        int session = nextId++;
        SESSIONS.put(player.getUUID(), session);
        return session;
    }

    public static void forget(ServerPlayer player) {
        SESSIONS.remove(player.getUUID());
        SEARCHING.remove(player.getUUID());
    }

    /** 클라이언트가 고른 것. 서버 스레드. */
    public static void handle(ServerPlayer player, Action action) {

        Integer session = SESSIONS.get(player.getUUID());
        if (session == null || session != action.session()) {
            return;
        }
        SESSIONS.remove(player.getUUID());

        if (ExtraWorlds.NUMBERS.contains(action.world())) {
            String refused = travel(player, action.world());
            if (refused != null) {
                player.sendSystemMessage(Component.literal(refused).withStyle(ChatFormatting.RED));
                Sounds.deny(player);
            }
        }
    }

    /** 가방(보조 손 포함) 어딘가에 귀환 주문서가 있는지. */
    public static boolean hasScroll(ServerPlayer player) {
        Inventory inventory = player.getInventory();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            if (inventory.getItem(slot).is(ModItems.RETURN_SCROLL)) {
                return true;
            }
        }
        return false;
    }

    /** 자리 찾기를 시작한다. 못 가면 그 까닭(안내 문구), 시작했으면 null. */
    public static String travel(ServerPlayer player, int number) {

        if (!ExtraWorlds.NUMBERS.contains(number)) {
            return "없는 월드입니다.";
        }
        if (!hasScroll(player)) {
            return "귀환 주문서가 있어야 다른 월드로 갈 수 있습니다. 돌아올 때 쓰는 거라 가지고만 있으면 됩니다(쓰지 않습니다).";
        }
        if (kr.servermod.story.StoryMode.active(player) || kr.servermod.tutorial.TutorialRun.active(player)) {
            return "원정 · 튜토리얼 중에는 갈 수 없습니다.";
        }
        if (ExtraWorlds.number(player.level()) == number) {
            return "이미 " + ExtraWorlds.name(number) + "에 있습니다.";
        }
        if (!SEARCHING.add(player.getUUID())) {
            return "자리를 찾는 중입니다. 잠시만 기다려 주세요.";
        }

        MinecraftServer server = player.level().getServer();
        ServerLevel level = ExtraWorlds.level(server, number);
        player.sendSystemMessage(Component.literal(ExtraWorlds.name(number) + "에서 내릴 자리를 찾는 중입니다…").withStyle(ChatFormatting.GRAY));
        attempt(player, player.level(), level, number, 1);
        return null;
    }

    private static void attempt(ServerPlayer player, net.minecraft.world.level.Level from, ServerLevel level, int number, int tries) {

        ThreadLocalRandom random = ThreadLocalRandom.current();
        int x = random.nextInt(-RANGE, RANGE + 1);
        int z = random.nextInt(-RANGE, RANGE + 1);
        ChunkPos chunk = new ChunkPos(x >> 4, z >> 4);
        MinecraftServer server = level.getServer();

        level.getChunkSource().addTicketAndLoadWithRadius(TicketType.PORTAL, chunk, 0).whenCompleteAsync((ignored, error) -> {

            if (!SEARCHING.contains(player.getUUID()) || player.isRemoved() || !player.isAlive()) {
                SEARCHING.remove(player.getUUID());
                return;
            }

            BlockPos spot = error == null ? safeSpot(level, x, z) : null;

            if (spot == null) {
                if (tries < TRIES) {
                    attempt(player, from, level, number, tries + 1);
                } else {
                    SEARCHING.remove(player.getUUID());
                    player.sendSystemMessage(Component.literal("내릴 만한 땅을 찾지 못했습니다. 다시 해 주세요.").withStyle(ChatFormatting.RED));
                    Sounds.deny(player);
                }
                return;
            }

            SEARCHING.remove(player.getUUID());
            // 찾는 몇 초 사이에 주문서를 버렸거나, 다른 곳으로 옮겨졌으면(원정 · 튜토리얼 · 부지 · 결투 등) 안 보낸다
            if (!hasScroll(player)) {
                player.sendSystemMessage(Component.literal("귀환 주문서가 없어 이동하지 않았습니다.").withStyle(ChatFormatting.RED));
                return;
            }
            if (player.level() != from || kr.servermod.story.StoryMode.active(player) || kr.servermod.tutorial.TutorialRun.active(player)
                    || kr.servermod.tutorial.TutorialRun.inStage(player)) {
                player.sendSystemMessage(Component.literal("자리를 찾는 사이에 다른 곳으로 옮겨져서 이동하지 않았습니다.").withStyle(ChatFormatting.GRAY));
                return;
            }

            player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.8f, 1.0f);
            player.teleport(new TeleportTransition(level, new Vec3(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5), Vec3.ZERO,
                    player.getYRot(), 0, TeleportTransition.DO_NOTHING));
            level.playSound(null, spot, SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.8f, 1.0f);
            lastSpot.put(player.getUUID(), new Spot(number, spot));
            ServerMod.LOGGER.info("월드 이동: {} → {} ({}, {}, {}) · {}번째 자리", player.getName().getString(), ExtraWorlds.name(number),
                    spot.getX(), spot.getY(), spot.getZ(), tries);
            player.sendSystemMessage(Component.literal(ExtraWorlds.name(number) + "에 도착했습니다. ").withStyle(ChatFormatting.GREEN)
                    .append(Component.literal("돌아갈 땐 귀환 주문서 → 스폰으로.").withStyle(ChatFormatting.GRAY)));
        }, server);
    }

    /** 이 칸(x, z)에서 설 자리 — 땅 위 두 칸이 비고, 밟는 블록이 물 · 용암 · 위험한 것이 아니면. 없으면 null. */
    static BlockPos safeSpot(ServerLevel level, int x, int z) {

        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        if (y <= level.getMinY() + 1 || y >= level.getMaxY() - 2) {
            return null;
        }

        BlockPos feet = new BlockPos(x, y, z);
        BlockState ground = level.getBlockState(feet.below());

        if (!ground.getFluidState().isEmpty() || ground.isAir() || !ground.isFaceSturdy(level, feet.below(), net.minecraft.core.Direction.UP)
                || ground.is(Blocks.MAGMA_BLOCK) || ground.is(Blocks.CACTUS) || ground.is(Blocks.POWDER_SNOW) || ground.is(BlockTags.FIRE)
                || ground.is(BlockTags.CAMPFIRES)) {
            return null;
        }

        for (BlockPos at : new BlockPos[]{feet, feet.above()}) {
            BlockState state = level.getBlockState(at);
            if (!state.getFluidState().isEmpty() || !state.getCollisionShape(level, at).isEmpty() || state.is(Blocks.POWDER_SNOW)) {
                return null;
            }
        }

        return feet;
    }

    // =========================
    // 시험
    // =========================

    public record Spot(int world, BlockPos pos) {
    }

    private static final Map<UUID, Spot> lastSpot = new HashMap<>();

    /** 시험용 — 이 사람을 마지막으로 보낸 자리(없으면 null). */
    public static Spot lastSpotForTest(UUID uuid) {
        return lastSpot.get(uuid);
    }

    public static boolean searchingForTest(UUID uuid) {
        return SEARCHING.contains(uuid);
    }

    // =========================
    // 신호
    // =========================

    /** 서버 → 클라이언트: 창을 연다. {@code here} = 지금 있는 월드 번호(본 월드 1). */
    public record Payload(int session, boolean hasScroll, int here) implements CustomPacketPayload {

        public static final Type<Payload> TYPE =
                new Type<>(Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "world_travel_window"));

        public static final StreamCodec<ByteBuf, Payload> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Payload::session,
                ByteBufCodecs.BOOL, Payload::hasScroll,
                ByteBufCodecs.VAR_INT, Payload::here,
                Payload::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** 클라이언트 → 서버: 고른 월드 번호(2 · 3) 또는 {@link #CLOSE}. 주문서는 서버가 다시 본다. */
    public record Action(int session, int world) implements CustomPacketPayload {

        public static final int CLOSE = 0;

        public static final Type<Action> TYPE =
                new Type<>(Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "world_travel_action"));

        public static final StreamCodec<ByteBuf, Action> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Action::session,
                ByteBufCodecs.VAR_INT, Action::world,
                Action::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }
}
