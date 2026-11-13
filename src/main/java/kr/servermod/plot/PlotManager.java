package kr.servermod.plot;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import kr.servermod.ServerMod;
import kr.servermod.database.Database;
import kr.servermod.gui.Sounds;
import kr.servermod.npc.PlaceCommands;
import kr.servermod.pass.SeasonPassManager;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityLevelChangeEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.TagParser;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.EnderChestBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.RespawnAnchorBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.phys.Vec3;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 시즌패스 전용 부지(1.5.0, 11-05 사용자). 시즌패스 유료 줄을 산 사람만 — 이미 산 사람도 받는다. 패스를 거두면 부지는 그대로 두고 잠근다.
 *
 * <p><b>들어가기 · 나가기</b> — {@code /부지} 로 내 부지에(3초 가만히, 위험한 순간엔 못 간다). {@code /부지 나가기} 또는 부지 북서쪽
 * 모서리의 「부지 나가기」 주민을 우클릭하면 바로 원래 자리로.
 * 들어갈 때 본 월드의 가방(갑옷 · 왼손) · 경험치 · 게임 모드 · 체력 · 배고픔 · 효과 · 자리를 DB({@code plot_stash})에 맡기고, 나갈 때
 * 그대로 돌려준다. 잎은 건드리지 않는다(부지 안에서 잎이 바뀔 일이 없다 — 튜토리얼처럼 되돌리면 그게 오히려 구멍).
 * 주인은 부지 쪽 가방 · 경험치 · 모드를 따로 가진다({@code plot_bag}) — 다음에 들어오면 그대로. 처음엔 창작 모드.
 *
 * <p><b>모드</b> — 주인은 {@code /부지 창작} · {@code /부지 서바이벌} 로 바꾼다. 초대받은 사람은 모험 모드(구경만), 빈 가방으로 들어와
 * 나갈 때 부지에서 얻은 것은 사라진다. 손님은 문 · 버튼 · 레버만 쓴다. 초대는 결투 신청처럼 채팅의 [수락] [거절](1분), 한 번 쓰면 끝.
 * 주인은 {@code /부지 내보내기}.
 *
 * <p><b>새는 길 막기</b> — 부지 물건이 본 월드로, 본 월드 물건이 부지로 못 가고, 부지에서 한 일이 본 월드의 이득이 되지 않게:
 * <ul>
 *   <li>{@code /부지} · [수락]은 3초 가만히 있어야 하고, 피해 직후 · 불 · 공중 · 몬스터 곁에선 안 된다 — 돈 낸 사람만 쓰는 비상 탈출이
 *       되지 않게({@link #danger})</li>
 *   <li>나가는 길은 {@code /부지 나가기} · 주민. 그래도 다른 길로 월드가 바뀌면(관리자 이동 등) 그 순간 한곳({@link #exit})에서 돌려준다.
 *       돌려줄 기록 없이 부지 것을 들고 있으면 빈 가방 · 서바이벌로({@link #strip}) — 창작 모드가 본 월드로 나가지 않게</li>
 *   <li>엔더 상자 · 침대 · 리스폰 정박기는 못 쓴다(침대는 본 월드 리스폰을 덮어쓴다). 차원문은 안 탄다({@code mixin/PlotPortalMixin}). 배낭 · 귀환 주문서 · 결투 · 난투 · 튜토리얼은
 *       부지에서 못 쓴다(각 시스템에서 {@link #busy} 로 본다). 장식품 칸은 잠근다. 창작 탭의 우리 모드 아이템은 못 꺼낸다
 *       ({@code mixin/PlotCreativeSlotMixin})</li>
 *   <li>발전 과제가 안 깨진다({@code mixin/PlotAdvancementMixin} — 순위판 · 원정 개방 · 떠돌이 상인 · 시즌패스 점수 모두). 플레이 시간 점수 ·
 *       퀘스트 진행도 안 센다. 시즌패스 보상은 못 받는다(받은 물건이 부지에 남는다)</li>
 *   <li>몹 · TNT · 위더 · 엔드 수정 · 화염구는 안 생기고({@code mixin/PlotEntityMixin}) 폭발은 블록을 안 깬다. 물 · 용암은 부지 밖으로 안 흐른다</li>
 *   <li>부지 밖(경계)으로 못 나가고, 부지 밖엔 못 짓는다. 쓰러지지 않는다(체력을 채우고 부지 가운데로)</li>
 * </ul>
 * 관리자는 {@code /부지 관리 가기 <이름>} 으로 남의 부지에 가서 지울 수 있다(맡기지 않는다 — 관리자는 믿는다).
 */
public final class PlotManager {

    /** 초대가 살아 있는 시간 — 결투 신청과 같게 1분. */
    static final long INVITE_MS = 60_000L;

    /** {@code /부지} · [수락] 뒤 가만히 기다리는 시간 — 귀환 주문서와 같게 3초. */
    public static final int WAIT_TICKS = 60;
    /** 피해를 입고 이만큼(틱) 안에는 못 간다. */
    static final int HURT_TICKS = 200;
    /** 기다리는 자리에서 이만큼(블록) 벗어나면 움직인 것 — 고개 돌리기는 괜찮다. */
    private static final double MAX_MOVE = 0.5;

    private static PlotManager instance;

    /** 지금 부지에 있는 사람 — 어느 주인의 몇 번 부지인지, 손님인지. 메모리에만(맡긴 기록은 DB 라 다시 들어오면 되살린다). */
    public record Visit(UUID owner, int index, boolean guest) {
    }

    record Invite(UUID from, String fromName, UUID to, long expiresAt) {
    }

    /** 부지로 가려고 가만히 기다리는 중 — 다 기다리면 action. */
    private record Waiting(ServerPlayer player, ServerLevel level, Vec3 start, int ticksLeft, Runnable action) {

        Waiting tick() {
            return new Waiting(player, level, start, ticksLeft - 1, action);
        }
    }

    private final Database database;
    private final kr.servermod.coin.CoinManager coins;
    private final Map<UUID, Integer> plots = new HashMap<>();
    private final Map<UUID, Visit> visits = new HashMap<>();
    private final List<Invite> invites = new ArrayList<>();
    private final Map<UUID, Waiting> waits = new HashMap<>();
    /** 마지막으로 피해를 입은 서버 틱. */
    private final Map<UUID, Integer> lastHurt = new HashMap<>();

    private MinecraftServer server;

    public PlotManager(Database database, kr.servermod.coin.CoinManager coins) {
        this.database = database;
        this.coins = coins;
        instance = this;
    }

    public static PlotManager instance() {
        return instance;
    }

    /** 부지 월드 안인지 — 배낭 · 귀환 주문서 · 결투 · 튜토리얼 · 시즌패스 보상 · 퀘스트 · 플레이 시간이 본다. */
    public static boolean busy(Player player) {
        return player != null && PlotWorld.inWorld(player.level());
    }

    public Visit visit(UUID uuid) {
        return visits.get(uuid);
    }

    /** 이 사람의 부지 번호 — 없으면 −1(아직 안 받음). */
    public int plotOf(UUID uuid) {
        return plots.getOrDefault(uuid, -1);
    }

    // =========================
    // 켜기
    // =========================

    public void onServerStarted(MinecraftServer server) {
        this.server = server;
        createTables();
        loadPlots();
        if (server.getLevel(PlotWorld.KEY) == null) {
            ServerMod.LOGGER.error("부지 월드({})가 없습니다 — /부지 를 쓸 수 없어요.", PlotWorld.KEY.identifier());
        }
        kr.servermod.StartupLog.add("시즌패스 부지", plots.size() + "곳");
    }

    public void register() {

        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> onJoin(handler.getPlayer()));
        // 부지 기록이 있는 채 부지 밖에서 되살아나면 돌려준다(부지에선 쓰러지지 않으니 원래는 없는 일)
        net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> {
            if (!PlotWorld.inWorld(newPlayer.level()) && (visits.containsKey(newPlayer.getUUID())
                    || readRow("plot_stash", newPlayer.getUUID()) != null)) {
                exit(newPlayer, false);
            }
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            UUID uuid = handler.getPlayer().getUUID();
            visits.remove(uuid);
            waits.remove(uuid);
            invites.removeIf(each -> each.from().equals(uuid) || each.to().equals(uuid));
        });

        ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
            if (entity instanceof ServerPlayer player && taken > 0 && server != null) {
                lastHurt.put(player.getUUID(), server.getTickCount());
            }
        });

        // 다른 길로 부지를 떠나면(관리자 이동 등) 그 순간 돌려준다(옮기지는 않는다). 맡기지 않고 부지에 들어온 사람(관리자 빼고)은 여기서 옮기지
        // 않고 다음 틱({@link #tick})이 스폰으로 — 이 알림은 옮기는 도중에 와서, 여기서 또 옮기면 바닐라가 처음 옮기기를 다시 해 서로
        // 끝없이 주고받다 서버가 멈췄다(11-05 진짜 접속 시험: 관리자가 /execute in … tp 로 부지 월드에 넣었을 때 StackOverflowError)
        ServerEntityLevelChangeEvents.AFTER_PLAYER_CHANGE_LEVEL.register((player, origin, destination) -> {
            if (PlotWorld.inWorld(origin) && !PlotWorld.inWorld(destination)) {
                exit(player, false);
            }
        });

        // 「부지 나가기」 주민
        UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
            if (level.isClientSide() || !(player instanceof ServerPlayer serverPlayer)) {
                return InteractionResult.PASS;
            }
            // 손님은 구경만 — 액자 · 갑옷 거치대 · 상자 수레는 주인 것
            if (!PlotWorld.isExitNpc(entity)) {
                return isGuest(serverPlayer) ? InteractionResult.FAIL : InteractionResult.PASS;
            }
            if (hand == InteractionHand.MAIN_HAND) {
                if (visits.containsKey(serverPlayer.getUUID())) {
                    exit(serverPlayer, true);
                } else {
                    toSpawn(serverPlayer);
                }
            }
            return InteractionResult.SUCCESS;
        });
        // 창작 모드는 무적인 것도 때려잡는다 — 주민은 못 때린다. 손님은 아무것도 못 때린다(액자 · 갑옷 거치대)
        AttackEntityCallback.EVENT.register((player, level, hand, entity, hit) ->
                !level.isClientSide() && !isAdmin(player) && (PlotWorld.isExitNpc(entity) || isGuest(player))
                        ? InteractionResult.FAIL : InteractionResult.PASS);

        // 부지에선 쓰러지지 않는다 — 체력을 채우고 부지 가운데로(부지 가방이 바닥에 쏟아지지 않게)
        ServerLivingEntityEvents.ALLOW_DEATH.register((entity, source, amount) -> {
            if (entity instanceof ServerPlayer player && PlotWorld.inWorld(player.level())) {
                player.setHealth(player.getMaxHealth());
                Visit visit = visits.get(player.getUUID());
                if (visit != null) {
                    teleport(player, (ServerLevel) player.level(), PlotWorld.safeSpawn((ServerLevel) player.level(), visit.index()), 0.0F);
                }
                return false;
            }
            return true;
        });

        // 부지 밖 · 남의 부지엔 못 짓고 못 부순다(주인이 제 부지 안에서만)
        PlayerBlockBreakEvents.BEFORE.register((level, player, pos, state, blockEntity) ->
                !PlotWorld.inWorld(level) || mayBuild(player, pos));

        UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
            if (level.isClientSide() || !PlotWorld.inWorld(level) || isAdmin(player)) {
                return InteractionResult.PASS;
            }
            BlockPos clicked = hit.getBlockPos();
            Block block = level.getBlockState(clicked).getBlock();
            // 엔더 상자는 본 월드와 같은 상자 — 부지 물건이 새는 길. 리스폰 정박기는 여기서 터진다.
            // 침대는 눌렀을 뿐인데(낮에도) 본 월드 리스폰을 부지로 덮어쓴다 — 패스 없는 손님까지
            boolean denied = block instanceof EnderChestBlock || block instanceof RespawnAnchorBlock || block instanceof BedBlock;
            // 손님은 구경만 — 상자에서 꺼낸 물건은 나갈 때 사라져서 주인 것이 없어진다
            if (denied || (isGuest(player) && !guestMayUse(block))) {
                player.sendOverlayMessage(Component.literal("부지에서는 쓸 수 없어요.").withStyle(ChatFormatting.RED));
                return InteractionResult.FAIL;
            }
            ItemStack stack = player.getItemInHand(hand);
            if (stack.getItem() instanceof BlockItem) {
                BlockPos placed = level.getBlockState(clicked).canBeReplaced() ? clicked : clicked.relative(hit.getDirection());
                if (!mayBuild(player, placed)) {
                    if (player instanceof ServerPlayer serverPlayer) {
                        serverPlayer.connection.send(new ClientboundBlockUpdatePacket(level, placed));
                        serverPlayer.inventoryMenu.sendAllDataToRemote();
                    }
                    return InteractionResult.FAIL;
                }
            }
            return InteractionResult.PASS;
        });
    }

    /** 손님이 쓸 수 있는 블록 — 구경하며 돌아다니는 데 필요한 것만. */
    private static boolean guestMayUse(Block block) {
        return block instanceof DoorBlock || block instanceof TrapDoorBlock || block instanceof FenceGateBlock
                || block instanceof ButtonBlock || block instanceof LeverBlock;
    }

    private boolean isGuest(Player player) {
        Visit visit = visits.get(player.getUUID());
        return visit != null && visit.guest();
    }

    /** 이 자리에 짓고 부술 수 있는지 — 관리자, 또는 제 부지 안의 주인. */
    private boolean mayBuild(Player player, BlockPos pos) {
        if (isAdmin(player)) {
            return true;
        }
        Visit visit = visits.get(player.getUUID());
        return visit != null && !visit.guest() && PlotWorld.inside(visit.index(), pos.getX(), pos.getZ());
    }

    /** 매 틱 — 부지 밖으로 나간 사람은 안으로. 2초마다 주민을 챙기고, 패스를 거둔 주인 · 그 손님은 내보내고, 지난 초대를 지운다. */
    public void tick(MinecraftServer server) {

        ServerLevel level = server.getLevel(PlotWorld.KEY);
        if (level == null) {
            return;
        }

        tickWaits();

        for (ServerPlayer player : List.copyOf(level.players())) {
            Visit visit = visits.get(player.getUUID());
            if (visit == null) {
                if (!isAdmin(player)) {
                    toSpawn(player);
                }
                continue;
            }
            Vec3 at = player.position();
            if (!PlotWorld.inside(visit.index(), at.x, at.z) || at.y < level.getMinY()) {
                teleport(player, level, PlotWorld.clampInside(visit.index(), at), player.getYRot());
            }
        }

        if (server.getTickCount() % 40 != 0) {
            return;
        }

        long now = System.currentTimeMillis();
        invites.removeIf(each -> each.expiresAt() <= now);

        java.util.Set<Integer> occupied = new java.util.HashSet<>();
        for (Visit visit : visits.values()) {
            occupied.add(visit.index());
        }
        for (int index : occupied) {
            PlotWorld.ensureNpc(level, index);
        }

        SeasonPassManager pass = SeasonPassManager.instance();
        for (ServerPlayer player : List.copyOf(level.players())) {
            Visit visit = visits.get(player.getUUID());
            if (visit != null && !visit.guest() && pass != null && !pass.premium(player)) {
                ServerMod.LOGGER.info("{} 님의 시즌패스가 없어져 부지를 잠급니다.", player.getName().getString());
                for (Map.Entry<UUID, Visit> each : List.copyOf(visits.entrySet())) {
                    ServerPlayer guest = server.getPlayerList().getPlayer(each.getKey());
                    if (guest != null && each.getValue().guest() && each.getValue().owner().equals(player.getUUID())) {
                        exit(guest, true);
                    }
                }
                exit(player, true);
                player.sendSystemMessage(text("시즌패스 유료 줄이 없어 부지가 잠겼어요. 지은 것은 그대로 남아 있어요.", ChatFormatting.YELLOW));
            }
        }
    }

    // =========================
    // 들어가기 · 나가기
    // =========================

    /** {@code /부지} — 3초 기다린 뒤 {@link #enter}. 못 가면 까닭을 알리고 false. */
    public boolean requestEnter(ServerPlayer player) {
        SeasonPassManager pass = SeasonPassManager.instance();
        String denied = pass == null || !pass.premium(player) ? "시즌패스 유료 줄을 구매한 사람만 쓸 수 있는 부지예요."
                : notHere(player);
        return startWait(player, denied, () -> enter(player));
    }

    /** [수락] — 3초 기다린 뒤 {@link #accept}. 못 가면 까닭을 알리고 false. */
    public boolean requestAccept(ServerPlayer target, String ownerName) {
        String denied = findInvite(target, ownerName) == null ? "받을 초대가 없어요(1분이 지났거나 이미 받았어요)." : notHere(target);
        return startWait(target, denied, () -> accept(target, ownerName));
    }

    private boolean startWait(ServerPlayer player, String denied, Runnable action) {

        if (denied == null) {
            denied = waits.containsKey(player.getUUID()) ? "이미 부지로 가는 중이에요." : danger(player);
        }
        if (denied != null) {
            player.sendSystemMessage(text(denied, ChatFormatting.RED));
            Sounds.deny(player);
            return false;
        }

        waits.put(player.getUUID(), new Waiting(player, player.level(), player.position(), WAIT_TICKS, action));
        player.sendSystemMessage(text(WAIT_TICKS / 20 + "초 뒤 부지로 갑니다. 움직이면 취소됩니다.", ChatFormatting.AQUA));
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 0.6f, 1.6f);
        return true;
    }

    /**
     * 위험한 순간이면 까닭, 아니면 null. 부지가 급할 때 도망치는 길이 되면 돈 낸 사람만 안전해진다 — 11-05 사용자 조건 "이점 없음".
     * 나올 때 불 · 낙하를 지우는 것은 부지에서 묻혀 온 것을 치우는 것이고, 들어갈 때 여기서 걸러서 본 월드 위험이 지워지는 일은 없다.
     */
    private String danger(ServerPlayer player) {
        Integer hurt = lastHurt.get(player.getUUID());
        if (hurt != null && server != null && server.getTickCount() - hurt < HURT_TICKS) {
            return "피해를 입은 지 얼마 안 돼서 지금은 갈 수 없어요.";
        }
        return surroundings(player);
    }

    /**
     * 밖에서 쓰는 위험 검사 — {@code /튜토리얼} 로 무대를 열 때도 같은 조건(11-12 사용자 "/튜토리얼 하면 무대까지"). 아무 때나 열리면
     * 용암 · 몬스터 곁에서 빠져나가는 비상 탈출이 된다. 부지 기능이 꺼져 있으면 피해 기록 없이 나머지만 본다.
     */
    public static String dangerOf(ServerPlayer player) {
        return instance != null ? instance.danger(player) : surroundings(player);
    }

    /** 피해 기록을 뺀 나머지 — 불 · 공중 · 몬스터 곁. */
    private static String surroundings(ServerPlayer player) {
        if (player.isOnFire() || player.isInLava()) {
            return "불이 붙어 있으면 갈 수 없어요.";
        }
        if (!player.onGround()) {
            return "땅에 서 있을 때만 갈 수 있어요.";
        }
        if (!player.level().getEntitiesOfClass(Monster.class, player.getBoundingBox().inflate(8.0, 5.0, 8.0)).isEmpty()) {
            return "주변에 몬스터가 있어서 갈 수 없어요.";
        }
        return null;
    }

    /** 기다리는 사람을 한 틱 — 움직이거나 위험해지면 취소. 시험에서도 직접 부른다. */
    public void tickWaits() {

        for (UUID uuid : List.copyOf(waits.keySet())) {

            Waiting wait = waits.get(uuid);
            ServerPlayer player = wait.player();

            if (player.hasDisconnected() || !player.isAlive()) {
                waits.remove(uuid);
                continue;
            }

            String danger = danger(player);
            if (danger != null || player.level() != wait.level() || player.position().distanceTo(wait.start()) > MAX_MOVE) {
                waits.remove(uuid);
                player.sendSystemMessage(text(danger != null ? danger : "움직여서 부지로 가는 것이 취소됐어요.", ChatFormatting.RED));
                Sounds.cancel(player);
                continue;
            }

            if (wait.ticksLeft() % 4 == 0) {
                wait.level().sendParticles(ParticleTypes.PORTAL, player.getX(), player.getY() + 1.0, player.getZ(), 12, 0.4, 0.8, 0.4, 0.3);
            }

            if (wait.ticksLeft() > 1) {
                waits.put(uuid, wait.tick());
                continue;
            }

            waits.remove(uuid);
            wait.action().run();
        }
    }

    /**
     * 바로 내 부지로 — 위험 검사 · 기다리기는 {@link #requestEnter}. 못 가면 까닭을 알리고 false.
     */
    public boolean enter(ServerPlayer player) {

        SeasonPassManager pass = SeasonPassManager.instance();
        String denied = pass == null || !pass.premium(player) ? "시즌패스 유료 줄을 구매한 사람만 쓸 수 있는 부지예요."
                : notHere(player);

        if (denied == null && (server == null || server.getLevel(PlotWorld.KEY) == null)) {
            denied = "부지 월드를 찾지 못했어요.";
        }
        if (denied != null) {
            player.sendSystemMessage(text(denied, ChatFormatting.RED));
            Sounds.deny(player);
            return false;
        }

        // 지난번에 맡긴 것이 남아 있으면(이상하게 끝난 판) 먼저 돌려준다 — 새로 맡기며 덮어쓰지 않게
        if (readRow("plot_stash", player.getUUID()) != null) {
            exit(player, false);
        }

        int index = assign(player.getUUID());
        if (index < 0) {
            player.sendSystemMessage(text("부지를 정하지 못했어요. 관리자에게 알려 주세요.", ChatFormatting.RED));
            return false;
        }

        ServerLevel level = server.getLevel(PlotWorld.KEY);
        PlotWorld.prepare(level, index);

        if (!go(player, player.getUUID(), index, false)) {
            return false;
        }

        // 부지 쪽 가방 · 경험치 · 모드(처음이면 빈 가방 · 창작)
        CompoundTag bag = readRow("plot_bag", player.getUUID());
        if (bag != null) {
            applyInventory(player, bag);
            applyXp(player, bag);
        }
        player.setGameMode(GameType.byName(bag == null ? "creative" : bag.getStringOr("GameMode", "creative"), GameType.CREATIVE));
        if (player.gameMode() == GameType.ADVENTURE || player.gameMode() == GameType.SPECTATOR) {
            player.setGameMode(GameType.CREATIVE);
        }

        Vec3 at = lastSpot(player.getUUID(), index);
        teleport(player, level, at, 0.0F);
        PlotWorld.ensureNpc(level, index);

        player.sendSystemMessage(text("내 부지예요(100 × 100). /부지 창작 · /부지 서바이벌 로 모드를 바꾸고, /부지 초대 <이름> 으로 구경시킬 수 있어요."
                + " 나갈 땐 /부지 나가기 를 치거나 북서쪽 모서리의 「부지 나가기」 주민을 우클릭하세요.", ChatFormatting.GREEN));
        ServerMod.LOGGER.info("{} 님이 부지 {}번에 들어갔습니다.", player.getName().getString(), index);
        saveNow();
        return true;
    }

    /** 들어가는 공통 — 본 월드 것을 맡기고 가방을 비운다. 못 맡기면 false. */
    private boolean go(ServerPlayer player, UUID owner, int index, boolean guest) {

        player.closeContainer();
        player.stopRiding();

        CompoundTag stash = new CompoundTag();
        if (!writeInventory(player, stash)) {
            player.sendSystemMessage(text("물건을 맡기지 못해 부지에 들어가지 못했어요.", ChatFormatting.RED));
            Sounds.deny(player);
            return false;
        }
        writeXp(player, stash);
        stash.putString("GameMode", player.gameMode().getName());
        stash.putFloat("Health", player.getHealth());
        stash.putInt("Food", player.getFoodData().getFoodLevel());
        stash.putFloat("Saturation", player.getFoodData().getSaturationLevel());
        ListTag effects = new ListTag();
        RegistryOps<Tag> ops = player.registryAccess().createSerializationContext(NbtOps.INSTANCE);
        for (MobEffectInstance effect : player.getActiveEffects()) {
            MobEffectInstance.CODEC.encodeStart(ops, effect).result().ifPresent(effects::add);
        }
        stash.put("Effects", effects);
        stash.putString("World", player.level().dimension().identifier().toString());
        stash.putDouble("X", player.getX());
        stash.putDouble("Y", player.getY());
        stash.putDouble("Z", player.getZ());
        stash.putFloat("Yaw", player.getYRot());
        stash.putFloat("Pitch", player.getXRot());
        stash.putString("Owner", owner.toString());
        stash.putInt("Index", index);
        stash.putBoolean("Guest", guest);

        if (!writeRow("plot_stash", player.getUUID(), stash)) {
            player.sendSystemMessage(text("물건을 맡기지 못해 부지에 들어가지 못했어요.", ChatFormatting.RED));
            Sounds.deny(player);
            return false;
        }

        player.getInventory().clearContent();
        player.removeAllEffects();
        player.experienceProgress = 0;
        player.totalExperience = 0;
        player.setExperienceLevels(0);
        visits.put(player.getUUID(), new Visit(owner, index, guest));
        kr.servermod.backpack.Backpack.sync(player);
        return true;
    }

    /**
     * 부지에서 나간다 — 주인이면 부지 쪽 가방 · 경험치 · 모드 · 자리를 남기고, 맡긴 본 월드 것을 돌려준다. teleport 면 원래 자리로
     * (아니면 이미 다른 데로 옮겨진 것 — 그 자리에서 돌려주기만). 맡긴 기록이 없으면 부지 안일 때 스폰으로만.
     */
    public void exit(ServerPlayer player, boolean teleport) {

        UUID uuid = player.getUUID();
        Visit visit = visits.remove(uuid);
        player.closeContainer();

        CompoundTag stash = readRow("plot_stash", uuid);
        if (stash == null) {
            // 부지에 있던 사람인데 돌려줄 기록을 못 읽었다 — 부지 것을 든 채 나가지 않게(DB 에 남았으면 다음 접속 때 돌려받는다)
            if (visit != null) {
                strip(player);
            }
            if (teleport && PlotWorld.inWorld(player.level())) {
                toSpawn(player);
            }
            return;
        }

        boolean guest = visit != null ? visit.guest() : stash.getBooleanOr("Guest", true);
        if (!guest) {
            CompoundTag bag = new CompoundTag();
            if (writeInventory(player, bag)) {
                writeXp(player, bag);
                bag.putString("GameMode", player.gameMode().getName());
                if (PlotWorld.inWorld(player.level())) {
                    bag.putDouble("X", player.getX());
                    bag.putDouble("Y", player.getY());
                    bag.putDouble("Z", player.getZ());
                }
                writeRow("plot_bag", uuid, bag);
            }
        }

        // 기록을 먼저 지운다 — 못 지우면 돌려주지 않는다(두 번 받지 않게, 다음 접속 때 다시)
        if (!deleteRow("plot_stash", uuid)) {
            return;
        }

        applyInventory(player, stash);
        applyXp(player, stash);
        player.removeAllEffects();
        RegistryOps<Tag> ops = player.registryAccess().createSerializationContext(NbtOps.INSTANCE);
        for (Tag tag : stash.getListOrEmpty("Effects")) {
            MobEffectInstance.CODEC.parse(ops, tag).result().ifPresent(player::addEffect);
        }
        player.setGameMode(GameType.byName(stash.getStringOr("GameMode", "survival"), GameType.SURVIVAL));
        player.setHealth(Math.max(1.0F, stash.getFloatOr("Health", player.getMaxHealth())));
        player.getFoodData().setFoodLevel(stash.getIntOr("Food", 20));
        player.getFoodData().setSaturation(stash.getFloatOr("Saturation", 5.0F));
        player.setRemainingFireTicks(0);
        player.fallDistance = 0;
        kr.servermod.backpack.Backpack.sync(player);

        if (teleport) {
            ResourceKey<Level> world = ResourceKey.create(Registries.DIMENSION,
                    Identifier.parse(stash.getStringOr("World", "minecraft:overworld")));
            ServerLevel back = server == null ? null : server.getLevel(world);
            if (back == null || PlotWorld.inWorld(back)) {
                toSpawn(player);
            } else {
                teleport(player, back, new Vec3(stash.getDoubleOr("X", 0), stash.getDoubleOr("Y", 0), stash.getDoubleOr("Z", 0)),
                        stash.getFloatOr("Yaw", 0F));
            }
        }

        player.sendSystemMessage(text(guest ? "부지에서 나왔어요." : "부지에서 나왔어요. 맡겨 둔 물건 · 경험치를 그대로 돌려드렸어요.",
                ChatFormatting.GREEN));

        // 기록은 위에서 지웠다 — 플레이어 파일이 옛 상태(부지 · 창작)로 남은 채 서버가 죽으면 돌려받은 것이 없어지고 창작 모드로 깨어난다.
        // 옮긴 뒤에 저장한다(옮기기 전에 저장하면 "부지 안 · 기록 없음"이 파일에 남아 strip 이 진짜 물건을 비운다).
        // teleport 가 아니면 다른 길로 옮겨지는 도중의 알림일 수 있어 건너뛴다 — 관리자 이동 같은 드문 길
        if (teleport) {
            saveNow();
        }
    }

    /** 플레이어 파일을 바로 쓴다 — 맡긴 기록(DB)과 파일이 어긋나는 틈을 줄인다. 들어가고 나갈 때만이라 드물다. */
    private void saveNow() {
        if (server != null) {
            server.getPlayerList().saveAll();
        }
    }

    /** {@code /부지 나가기} — 주민과 같다. 주민이 막혔거나 못 찾아도 나갈 수 있게(손님은 벽을 못 부수고, 갇히면 맡긴 물건도 못 돌려받는다). */
    public boolean leave(ServerPlayer player) {

        if (!PlotWorld.inWorld(player.level())) {
            player.sendSystemMessage(text("부지에 있을 때만 쓸 수 있어요.", ChatFormatting.RED));
            Sounds.deny(player);
            return false;
        }

        if (visits.containsKey(player.getUUID())) {
            exit(player, true);
        } else {
            toSpawn(player);
        }
        return true;
    }

    /**
     * 돌려줄 기록 없이 부지 것을 들고 있을 때 — 빈 가방 · 서바이벌. 이대로 본 월드에 나가면 창작 모드와 부지 물건이 샌다
     * (나간 직후 서버가 죽었거나 버전을 되돌린 뒤 등).
     */
    private static void strip(ServerPlayer player) {
        ServerMod.LOGGER.warn("{} 님이 맡긴 기록 없이 부지 물건을 들고 있어 비웠습니다.", player.getName().getString());
        player.getInventory().clearContent();
        player.removeAllEffects();
        player.experienceProgress = 0;
        player.totalExperience = 0;
        player.setExperienceLevels(0);
        player.setGameMode(GameType.SURVIVAL);
        kr.servermod.backpack.Backpack.sync(player);
    }

    /** 들어올 때 — 맡긴 기록이 있으면 부지 안이면 이어서, 밖이면 돌려준다. 맡긴 것 없이 부지 안이면(관리자 빼고) 비우고 스폰으로. */
    public void onJoin(ServerPlayer player) {

        CompoundTag stash = readRow("plot_stash", player.getUUID());

        if (stash == null) {
            if (PlotWorld.inWorld(player.level()) && !isAdmin(player)) {
                strip(player);
                toSpawn(player);
            }
            return;
        }

        if (!PlotWorld.inWorld(player.level())) {
            exit(player, false);
            return;
        }

        UUID owner;
        try {
            owner = UUID.fromString(stash.getStringOr("Owner", player.getUUID().toString()));
        } catch (IllegalArgumentException e) {
            owner = player.getUUID();
        }
        visits.put(player.getUUID(), new Visit(owner, stash.getIntOr("Index", 0), stash.getBooleanOr("Guest", false)));
    }

    private void toSpawn(ServerPlayer player) {
        player.teleport(TeleportTransition.createDefault(player, TeleportTransition.DO_NOTHING));
        player.fallDistance = 0;
    }

    /** 부지로 갈 수 없는 상태면 까닭, 갈 수 있으면 null. */
    private static String notHere(ServerPlayer player) {
        Level level = player.level();
        if (PlotWorld.inWorld(level)) {
            return "이미 부지에 있어요.";
        }
        // 죽어 있는 동안(되살아나기 화면) — 맡기기만 되고 옮겨지지 않았다(11-05 진짜 접속 시험)
        if (!player.isAlive()) {
            return "되살아난 뒤에 해 주세요.";
        }
        if (kr.servermod.story.StoryMode.active(player)) {
            return "설산 원정 중에는 부지에 갈 수 없어요.";
        }
        if (kr.servermod.tutorial.TutorialRun.active(player) || kr.servermod.tutorial.TutorialRun.inStage(player)) {
            return "튜토리얼 중에는 부지에 갈 수 없어요.";
        }
        if (kr.servermod.pvp.PvpArena.inWorld(level)) {
            return "대결장에서는 부지에 갈 수 없어요.";
        }
        if (level.dimension() != Level.OVERWORLD && level.dimension() != Level.NETHER && level.dimension() != Level.END
                && !kr.servermod.travel.ExtraWorlds.isExtra(level)) {
            return "여기서는 부지에 갈 수 없어요.";
        }
        return null;
    }

    // =========================
    // 모드 · 초대
    // =========================

    /** 주인이 제 부지에서 창작 ↔ 서바이벌. */
    public boolean setMode(ServerPlayer player, GameType mode) {
        Visit visit = visits.get(player.getUUID());
        if (visit == null || visit.guest()) {
            player.sendSystemMessage(text("내 부지 안에서만 바꿀 수 있어요.", ChatFormatting.RED));
            Sounds.deny(player);
            return false;
        }
        player.setGameMode(mode);
        player.sendOverlayMessage(text(mode == GameType.CREATIVE ? "창작 모드" : "서바이벌 모드", ChatFormatting.GREEN));
        return true;
    }

    public enum InviteResult { SENT, NO_PLOT, OFFLINE, SELF, BUSY, ALREADY }

    /** {@code /부지 초대 <이름>} — 상대 채팅에 [수락] [거절](1분). */
    public InviteResult invite(ServerPlayer owner, ServerPlayer target) {

        SeasonPassManager pass = SeasonPassManager.instance();
        if (pass == null || !pass.premium(owner)) {
            return InviteResult.NO_PLOT;
        }
        if (target == null || target.hasDisconnected()) {
            return InviteResult.OFFLINE;
        }
        if (target == owner) {
            return InviteResult.SELF;
        }
        if (notHere(target) != null && !visitingOwnersPlotOf(target, owner)) {
            return InviteResult.BUSY;
        }

        long now = System.currentTimeMillis();
        invites.removeIf(each -> each.expiresAt() <= now);
        for (Invite each : invites) {
            if (each.from().equals(owner.getUUID()) && each.to().equals(target.getUUID())) {
                return InviteResult.ALREADY;
            }
        }

        String ownerName = owner.getName().getString();
        invites.add(new Invite(owner.getUUID(), ownerName, target.getUUID(), now + INVITE_MS));
        owner.sendSystemMessage(prefix().append(text(target.getName().getString() + "님을 부지에 초대했어요 — 1분 안에 받으면 와요.",
                ChatFormatting.WHITE)));
        target.sendSystemMessage(prefix().append(text(ownerName + "님이 부지에 초대했어요 ", ChatFormatting.WHITE))
                .append(button("[수락]", ChatFormatting.GREEN, "/부지 수락 " + ownerName, "누르고 3초 가만히 있으면 그 부지로 가요(구경만 · 모험 모드)"))
                .append(Component.literal(" "))
                .append(button("[거절]", ChatFormatting.RED, "/부지 거절 " + ownerName, "누르면 거절해요")));
        Sounds.ding(target);
        return InviteResult.SENT;
    }

    private boolean visitingOwnersPlotOf(ServerPlayer target, ServerPlayer owner) {
        Visit visit = visits.get(target.getUUID());
        return visit != null && visit.owner().equals(owner.getUUID());
    }

    private Invite findInvite(ServerPlayer target, String ownerName) {
        long now = System.currentTimeMillis();
        invites.removeIf(each -> each.expiresAt() <= now);
        return invites.stream().filter(each -> each.to().equals(target.getUUID())
                && each.fromName().equalsIgnoreCase(ownerName)).findFirst().orElse(null);
    }

    /** 바로 맡기고 그 부지로(모험 모드, 빈 가방) — 기다리기는 {@link #requestAccept}. 초대는 한 번 쓰면 끝. */
    public boolean accept(ServerPlayer target, String ownerName) {

        Invite invite = findInvite(target, ownerName);

        if (invite == null) {
            target.sendSystemMessage(text("받을 초대가 없어요(1분이 지났거나 이미 받았어요).", ChatFormatting.RED));
            Sounds.deny(target);
            return false;
        }

        int index = plotOf(invite.from());
        String denied = index < 0 ? "아직 부지가 없는 사람이에요." : notHere(target);
        if (denied != null) {
            target.sendSystemMessage(text(denied, ChatFormatting.RED));
            Sounds.deny(target);
            return false;
        }

        invites.remove(invite);
        ServerLevel level = server.getLevel(PlotWorld.KEY);
        if (level == null || !go(target, invite.from(), index, true)) {
            return false;
        }
        PlotWorld.prepare(level, index);
        target.setGameMode(GameType.ADVENTURE);
        teleport(target, level, PlotWorld.safeSpawn(level, index), 0.0F);
        PlotWorld.ensureNpc(level, index);

        target.sendSystemMessage(text(invite.fromName() + "님의 부지에 왔어요(구경만). 나갈 땐 /부지 나가기 를 치거나 북서쪽 모서리의 「부지 나가기」 주민을 우클릭하세요.",
                ChatFormatting.GREEN));
        ServerPlayer owner = server.getPlayerList().getPlayer(invite.from());
        if (owner != null) {
            owner.sendSystemMessage(prefix().append(text(target.getName().getString() + "님이 부지에 왔어요.", ChatFormatting.WHITE)));
        }
        saveNow();
        return true;
    }

    public boolean decline(ServerPlayer target, String ownerName) {
        Invite invite = invites.stream().filter(each -> each.to().equals(target.getUUID())
                && each.fromName().equalsIgnoreCase(ownerName)).findFirst().orElse(null);
        if (invite == null) {
            return false;
        }
        invites.remove(invite);
        target.sendSystemMessage(text("초대를 거절했어요.", ChatFormatting.GRAY));
        ServerPlayer owner = server.getPlayerList().getPlayer(invite.from());
        if (owner != null) {
            owner.sendSystemMessage(prefix().append(text(target.getName().getString() + "님이 초대를 거절했어요.", ChatFormatting.GRAY)));
        }
        return true;
    }

    /** 주인이 손님을 내보낸다. */
    public boolean kick(ServerPlayer owner, ServerPlayer target) {
        Visit visit = target == null ? null : visits.get(target.getUUID());
        if (visit == null || !visit.guest() || !visit.owner().equals(owner.getUUID())) {
            return false;
        }
        exit(target, true);
        target.sendSystemMessage(text(owner.getName().getString() + "님이 부지에서 내보냈어요.", ChatFormatting.YELLOW));
        return true;
    }

    // =========================
    // 맡기기 (DB)
    // =========================

    private static boolean writeInventory(ServerPlayer player, CompoundTag into) {
        RegistryOps<Tag> ops = player.registryAccess().createSerializationContext(NbtOps.INSTANCE);
        Inventory inventory = player.getInventory();
        ListTag items = new ListTag();
        try {
            for (int i = 0; i < inventory.getContainerSize(); i++) {
                ItemStack stack = inventory.getItem(i);
                if (!stack.isEmpty()) {
                    CompoundTag entry = new CompoundTag();
                    entry.putInt("Slot", i);
                    entry.put("Item", ItemStack.CODEC.encodeStart(ops, stack).getOrThrow());
                    items.add(entry);
                }
            }
        } catch (RuntimeException e) {
            ServerMod.LOGGER.error("부지: 맡길 수 없는 아이템이 있습니다: {}", player.getUUID(), e);
            return false;
        }
        into.put("Items", items);
        return true;
    }

    private static void applyInventory(ServerPlayer player, CompoundTag from) {
        RegistryOps<Tag> ops = player.registryAccess().createSerializationContext(NbtOps.INSTANCE);
        Inventory inventory = player.getInventory();
        inventory.clearContent();
        for (Tag tag : from.getListOrEmpty("Items")) {
            if (!(tag instanceof CompoundTag entry) || entry.get("Item") == null) {
                continue;
            }
            int slot = entry.getIntOr("Slot", -1);
            ItemStack stack = ItemStack.CODEC.parse(ops, entry.get("Item")).resultOrPartial(error ->
                    ServerMod.LOGGER.error("부지: 돌려줄 아이템을 읽지 못했습니다: {}", error)).orElse(ItemStack.EMPTY);
            if (stack.isEmpty()) {
                continue;
            }
            if (slot >= 0 && slot < inventory.getContainerSize() && inventory.getItem(slot).isEmpty()) {
                inventory.setItem(slot, stack);
            } else if (!inventory.add(stack)) {
                player.drop(stack, false);
            }
        }
        player.inventoryMenu.sendAllDataToRemote();
    }

    private static void writeXp(ServerPlayer player, CompoundTag into) {
        into.putInt("XpLevel", player.experienceLevel);
        into.putFloat("XpProgress", player.experienceProgress);
        into.putInt("XpTotal", player.totalExperience);
    }

    private static void applyXp(ServerPlayer player, CompoundTag from) {
        player.experienceProgress = from.getFloatOr("XpProgress", 0F);
        player.totalExperience = from.getIntOr("XpTotal", 0);
        player.setExperienceLevels(from.getIntOr("XpLevel", 0));
    }

    /** 주인이 지난번 부지에서 있던 자리(부지 안일 때만), 없으면 부지 가운데. */
    private Vec3 lastSpot(UUID uuid, int index) {
        CompoundTag bag = readRow("plot_bag", uuid);
        if (bag != null && bag.contains("X")) {
            Vec3 at = new Vec3(bag.getDoubleOr("X", 0), bag.getDoubleOr("Y", 0), bag.getDoubleOr("Z", 0));
            if (PlotWorld.inside(index, at.x, at.z) && at.y >= PlotWorld.GROUND_Y) {
                return at;
            }
        }
        return PlotWorld.spawn(index);
    }

    private CompoundTag readRow(String table, UUID uuid) {
        try (PreparedStatement statement = database.getConnection().prepareStatement(
                "SELECT data FROM " + table + " WHERE uuid = ?")) {
            statement.setString(1, uuid.toString());
            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? TagParser.parseCompoundFully(result.getString("data")) : null;
            }
        } catch (Exception e) {
            ServerMod.LOGGER.error("부지: {} 를 읽지 못했습니다: {}", table, uuid, e);
            return null;
        }
    }

    private boolean writeRow(String table, UUID uuid, CompoundTag data) {
        try (PreparedStatement statement = database.getConnection().prepareStatement(
                "INSERT INTO " + table + " (uuid, data) VALUES (?, ?) ON CONFLICT (uuid) DO UPDATE SET data = excluded.data")) {
            statement.setString(1, uuid.toString());
            statement.setString(2, data.toString());
            statement.executeUpdate();
            return true;
        } catch (SQLException e) {
            ServerMod.LOGGER.error("부지: {} 에 쓰지 못했습니다: {}", table, uuid, e);
            return false;
        }
    }

    private boolean deleteRow(String table, UUID uuid) {
        try (PreparedStatement statement = database.getConnection().prepareStatement("DELETE FROM " + table + " WHERE uuid = ?")) {
            statement.setString(1, uuid.toString());
            statement.executeUpdate();
            return true;
        } catch (SQLException e) {
            ServerMod.LOGGER.error("부지: {} 에서 지우지 못했습니다(다음 접속 때 다시): {}", table, uuid, e);
            return false;
        }
    }

    /** 부지 번호를 정한다(이미 있으면 그것) — 빈 번호 중 가장 작은 것. */
    private int assign(UUID uuid) {

        Integer existing = plots.get(uuid);
        if (existing != null) {
            return existing;
        }

        java.util.Set<Integer> used = new java.util.HashSet<>(plots.values());
        int index = 0;
        while (used.contains(index)) {
            index++;
        }

        try (PreparedStatement statement = database.getConnection().prepareStatement(
                "INSERT INTO plots (uuid, idx, created) VALUES (?, ?, ?)")) {
            statement.setString(1, uuid.toString());
            statement.setInt(2, index);
            statement.setLong(3, System.currentTimeMillis());
            statement.executeUpdate();
        } catch (SQLException e) {
            ServerMod.LOGGER.error("부지: 번호를 적지 못했습니다: {}", uuid, e);
            return -1;
        }

        plots.put(uuid, index);
        ServerMod.LOGGER.info("부지 {}번을 {} 에게 줬습니다.", index, uuid);
        return index;
    }

    private void loadPlots() {
        plots.clear();
        try (PreparedStatement statement = database.getConnection().prepareStatement("SELECT uuid, idx FROM plots");
             ResultSet result = statement.executeQuery()) {
            while (result.next()) {
                plots.put(UUID.fromString(result.getString("uuid")), result.getInt("idx"));
            }
        } catch (SQLException | IllegalArgumentException e) {
            ServerMod.LOGGER.error("부지 목록을 읽지 못했습니다.", e);
        }
    }

    /**
     * 옛 부지 시스템(10-27 에 없앰)의 표가 같은 이름 {@code plots}(plot_id, owner_uuid)로 남은 DB — 개발 서버 · 오픈 전 백업. 그대로 두면
     * {@code CREATE TABLE IF NOT EXISTS} 가 건너뛰어 번호를 못 적는다. 쓰지 않는 표라 지우지 않고 이름만 비켜 준다.
     */
    private void moveLegacyTable() {

        boolean legacy = false;
        try (PreparedStatement statement = database.getConnection().prepareStatement("PRAGMA table_info(plots)");
             ResultSet result = statement.executeQuery()) {
            while (result.next()) {
                legacy |= "plot_id".equals(result.getString("name"));
            }
        } catch (SQLException e) {
            ServerMod.LOGGER.error("부지 표를 살피지 못했습니다.", e);
        }

        if (!legacy) {
            return;
        }

        try (PreparedStatement statement = database.getConnection().prepareStatement("ALTER TABLE plots RENAME TO plots_legacy")) {
            statement.executeUpdate();
            ServerMod.LOGGER.info("옛 부지 표 plots 를 plots_legacy 로 옮겼습니다.");
        } catch (SQLException e) {
            ServerMod.LOGGER.error("옛 부지 표를 옮기지 못했습니다.", e);
        }
    }

    private void createTables() {
        moveLegacyTable();
        for (String sql : List.of(
                "CREATE TABLE IF NOT EXISTS plots (uuid TEXT PRIMARY KEY, idx INTEGER NOT NULL UNIQUE, created INTEGER NOT NULL)",
                "CREATE TABLE IF NOT EXISTS plot_stash (uuid TEXT PRIMARY KEY, data TEXT NOT NULL)",
                "CREATE TABLE IF NOT EXISTS plot_bag (uuid TEXT PRIMARY KEY, data TEXT NOT NULL)")) {
            try (PreparedStatement statement = database.getConnection().prepareStatement(sql)) {
                statement.executeUpdate();
            } catch (SQLException e) {
                ServerMod.LOGGER.error("부지 표를 만들지 못했습니다.", e);
            }
        }
    }

    // =========================
    // 명령
    // =========================

    public void registerCommand(CommandDispatcher<CommandSourceStack> dispatcher) {

        dispatcher.register(Commands.literal("부지")
                .executes(ctx -> requestEnter(ctx.getSource().getPlayerOrException()) ? 1 : 0)
                .then(Commands.literal("나가기").executes(ctx -> leave(ctx.getSource().getPlayerOrException()) ? 1 : 0))
                .then(Commands.literal("창작").executes(ctx -> setMode(ctx.getSource().getPlayerOrException(), GameType.CREATIVE) ? 1 : 0))
                .then(Commands.literal("서바이벌").executes(ctx -> setMode(ctx.getSource().getPlayerOrException(), GameType.SURVIVAL) ? 1 : 0))
                .then(Commands.literal("초대").then(Commands.argument("이름", StringArgumentType.word()).executes(ctx -> {
                    ServerPlayer owner = ctx.getSource().getPlayerOrException();
                    String name = StringArgumentType.getString(ctx, "이름");
                    InviteResult result = invite(owner, server.getPlayerList().getPlayerByName(name));
                    if (result != InviteResult.SENT) {
                        owner.sendSystemMessage(text(switch (result) {
                            case NO_PLOT -> "시즌패스 유료 줄을 구매한 사람만 초대할 수 있어요.";
                            case OFFLINE -> name + "님은 지금 접속해 있지 않아요.";
                            case SELF -> "나를 초대할 수는 없어요.";
                            case BUSY -> name + "님은 지금 올 수 없는 곳에 있어요(원정 · 튜토리얼 · 대결장 · 다른 부지).";
                            case ALREADY -> "이미 초대했어요. 1분 동안 기다려 주세요.";
                            default -> "초대하지 못했어요.";
                        }, ChatFormatting.RED));
                        Sounds.deny(owner);
                    }
                    return result == InviteResult.SENT ? 1 : 0;
                })))
                .then(Commands.literal("수락").then(Commands.argument("이름", StringArgumentType.word()).executes(ctx ->
                        requestAccept(ctx.getSource().getPlayerOrException(), StringArgumentType.getString(ctx, "이름")) ? 1 : 0)))
                .then(Commands.literal("거절").then(Commands.argument("이름", StringArgumentType.word()).executes(ctx ->
                        decline(ctx.getSource().getPlayerOrException(), StringArgumentType.getString(ctx, "이름")) ? 1 : 0)))
                .then(Commands.literal("내보내기").then(Commands.argument("이름", StringArgumentType.word()).executes(ctx -> {
                    ServerPlayer owner = ctx.getSource().getPlayerOrException();
                    String name = StringArgumentType.getString(ctx, "이름");
                    boolean done = kick(owner, server.getPlayerList().getPlayerByName(name));
                    owner.sendSystemMessage(text(done ? name + "님을 내보냈어요." : name + "님은 내 부지의 손님이 아니에요.",
                            done ? ChatFormatting.GREEN : ChatFormatting.RED));
                    return done ? 1 : 0;
                })))
                .then(PlaceCommands.admin("관리")
                        .then(Commands.literal("정보").executes(ctx -> {
                            ctx.getSource().sendSuccess(() -> text("[부지] 받은 사람 " + plots.size() + "명 · 지금 부지에 " + visits.size()
                                    + "명 · 기다리는 초대 " + invites.size() + "개", ChatFormatting.GREEN), false);
                            return 1;
                        }))
                        .then(Commands.literal("가기").then(Commands.argument("이름", StringArgumentType.word()).executes(ctx -> {
                            ServerPlayer admin = ctx.getSource().getPlayerOrException();
                            String name = StringArgumentType.getString(ctx, "이름");
                            UUID owner = ownerByName(name);
                            ServerLevel level = server.getLevel(PlotWorld.KEY);
                            if (owner == null || level == null) {
                                ctx.getSource().sendFailure(text(name + "님의 부지를 찾지 못했어요.", ChatFormatting.RED));
                                return 0;
                            }
                            // 관리자는 맡기지 않는다 — 지울 것을 지우러 가는 것(창작 모드로 가서 지우면 된다)
                            teleport(admin, level, PlotWorld.spawn(plots.get(owner)), 0.0F);
                            return 1;
                        })))));
    }

    private UUID ownerByName(String name) {
        ServerPlayer online = server.getPlayerList().getPlayerByName(name);
        if (online != null && plots.containsKey(online.getUUID())) {
            return online.getUUID();
        }
        for (UUID uuid : plots.keySet()) {
            if (name.equalsIgnoreCase(coins.getName(uuid))) {
                return uuid;
            }
        }
        return null;
    }

    // =========================
    // 시험
    // =========================

    /** 시험 — 부지 월드에 바로 만든 가짜 플레이어를 그 부지에 있는 것으로. */
    public void putVisitForTest(UUID uuid, Visit visit) {
        visits.put(uuid, visit);
    }

    /** 시험 — 접속이 끊긴 것처럼 메모리에서만 지운다(맡긴 기록은 그대로). */
    public void forgetForTest(UUID uuid) {
        visits.remove(uuid);
    }

    /** 시험 — 이 사람의 부지 · 맡긴 것 · 부지 가방을 지운다. */
    /** 시험용 — 부지로 가려고 3초 기다리는 중인지. */
    public boolean waitingForTest(UUID uuid) {
        return waits.containsKey(uuid);
    }

    public void deleteForTest(UUID uuid) {
        visits.remove(uuid);
        waits.remove(uuid);
        lastHurt.remove(uuid);
        plots.remove(uuid);
        invites.removeIf(each -> each.from().equals(uuid) || each.to().equals(uuid));
        deleteRow("plots", uuid);
        deleteRow("plot_stash", uuid);
        deleteRow("plot_bag", uuid);
    }

    /** 시험 — 피해 기록을 지운다(앞 시험의 피해가 다음 시험을 막지 않게). */
    public void clearHurtForTest(UUID uuid) {
        lastHurt.remove(uuid);
    }

    /** 시험 — 맡긴 기록이 있는지. */
    public boolean hasStashForTest(UUID uuid) {
        return readRow("plot_stash", uuid) != null;
    }

    // =========================
    // 도움
    // =========================

    static void teleport(ServerPlayer player, ServerLevel level, Vec3 pos, float yaw) {
        player.teleport(new TeleportTransition(level, pos, Vec3.ZERO, yaw, 0.0F, TeleportTransition.DO_NOTHING));
        player.fallDistance = 0;
    }

    static boolean isAdmin(Player player) {
        return player instanceof ServerPlayer serverPlayer && serverPlayer.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER);
    }

    private static MutableComponent prefix() {
        return Component.literal("[부지] ").withStyle(ChatFormatting.GREEN);
    }

    private static MutableComponent text(String text, ChatFormatting color) {
        return Component.literal(text).withStyle(color);
    }

    private static MutableComponent button(String label, ChatFormatting color, String command, String hover) {
        return Component.literal(label).withStyle(style -> style.withColor(color).withBold(true)
                .withClickEvent(new ClickEvent.RunCommand(command))
                .withHoverEvent(new HoverEvent.ShowText(Component.literal(hover))));
    }
}
