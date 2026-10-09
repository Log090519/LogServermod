package kr.servermod.cosmetic;

import kr.servermod.gui.ChestGui;
import kr.servermod.pass.WinterCosmetics;
import kr.servermod.pass.WinterFootstep;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 발자국 부적. 켜진 부적이 인벤토리에 있으면 걸을 때 발밑에 파티클이 남는다.
 *
 * <p>보조손이 아니라 <b>인벤토리 어디에 있든</b> 작동한다. 보조손을 차지하면 횃불이나
 * 방패를 못 들고, 농사기계 인챈트는 보조손의 씨앗을 쓰기 때문이다. 그 대신 끌 수 있게
 * 했다(부적을 들고 우클릭 → 설정 창).
 *
 * <p>발자국을 남기지 않는 때:
 * <ul>
 *   <li><b>투명 상태</b> — 투명 물약을 먹고 숨었는데 발자국이 보이면 안 된다</li>
 *   <li>관전 모드, 탈것 위, 물속</li>
 *   <li>제자리 — 틱마다 조금씩 움직이는 것까지 세면 서 있기만 해도 파티클이 샌다</li>
 * </ul>
 *
 * <p><b>공중에서도 남긴다.</b> 처음엔 "발자국이니 땅을 밟을 때만"으로 막았는데, 뛰면서
 * 점프하면 대부분 공중이라 자국이 뚝뚝 끊겨 고장 난 것처럼 보였다. 수직으로만 떨어질 때는
 * 가로로 안 움직이니 어차피 안 나온다.
 *
 * <p>시즌패스 발도장(10-10 부터 부적의 "시즌패스" 줄)은 걷는 방향으로 왼발·오른발을 번갈아 찍는다.
 * 그 발도장을 받은 사람이 지녔을 때만 — 남에게 넘어간 부적은 하트로 남는다.
 */
public class FootstepManager {

    /** 몇 틱마다 걸음을 확인할지. 3틱이면 걸을 때 초당 6~7번 — 발자국처럼 보이는 간격이다. */
    private static final int CHECK_INTERVAL_TICKS = 3;

    /** 그 사이에 이만큼(블록) 이상 움직였어야 걸은 것으로 친다. 웅크려 걷기(3틱에 0.2)도 들어간다. */
    private static final double MIN_STEP = 0.1;

    private final Map<UUID, Vec3> lastPositions = new HashMap<>();

    /** 발도장의 다음 발이 왼발인지. 번갈아 찍는다. */
    private final Map<UUID, Boolean> leftFoot = new HashMap<>();

    private MinecraftServer server;
    private int sinceLastCheck;

    public void register() {

        UseItemCallback.EVENT.register((player, level, hand) -> {

            if (level.isClientSide() || !(player instanceof ServerPlayer serverPlayer)) {
                return InteractionResult.PASS;
            }

            if (!FootstepCharm.is(player.getItemInHand(hand))) {
                return InteractionResult.PASS;
            }

            ChestGui.open(serverPlayer, new FootstepGui(hand));
            return InteractionResult.SUCCESS;
        });

        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            lastPositions.remove(handler.getPlayer().getUUID());
            leftFoot.remove(handler.getPlayer().getUUID());
        });
    }

    public void onServerStarted(MinecraftServer server) {
        this.server = server;
    }

    public void tick() {

        if (server == null || ++sinceLastCheck < CHECK_INTERVAL_TICKS) {
            return;
        }

        sinceLastCheck = 0;

        for (ServerPlayer player : server.getPlayerList().getPlayers()) {

            Vec3 now = player.position();
            Vec3 before = lastPositions.put(player.getUUID(), now);

            if (before == null) {
                continue;
            }

            double dx = now.x - before.x;
            double dz = now.z - before.z;

            if (dx * dx + dz * dz < MIN_STEP * MIN_STEP) {
                continue;
            }

            if (!canLeaveFootsteps(player)) {
                continue;
            }

            ItemStack charm = activeCharm(player);

            if (charm == null) {
                continue;
            }

            WinterFootstep season = seasonFor(player, charm);

            if (season != null) {
                double length = Math.sqrt(dx * dx + dz * dz);
                boolean left = leftFoot.getOrDefault(player.getUUID(), true);
                leftFoot.put(player.getUUID(), !left);
                season.stamp(player.level(), now, dx / length, dz / length, left);
            } else {
                FootstepCharm.effect(charm).step(player.level(), now);
            }
        }
    }

    /** 이 사람이 이 부적으로 찍을 시즌패스 발도장. 상점 모양이거나 그 발도장을 안 받았으면 null. */
    public static WinterFootstep seasonFor(ServerPlayer player, ItemStack charm) {
        WinterFootstep season = FootstepCharm.seasonStep(charm);
        return season != null && WinterCosmetics.ownsFootstep(player, season) ? season : null;
    }

    private static boolean canLeaveFootsteps(ServerPlayer player) {
        return !player.isInvisible()
                && !player.isSpectator()
                && !player.isPassenger()
                && !player.isInWater();
    }

    /** 인벤토리(보조손 포함)에서 처음 찾은 켜진 부적. 여러 개면 앞 칸 것이 이긴다. */
    private static ItemStack activeCharm(ServerPlayer player) {

        Inventory inventory = player.getInventory();

        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {

            ItemStack stack = inventory.getItem(slot);

            if (FootstepCharm.is(stack) && FootstepCharm.enabled(stack)) {
                return stack;
            }
        }

        return null;
    }
}
