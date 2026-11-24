package kr.servermod.consumable;

import kr.servermod.enchant.ModItems;
import kr.servermod.gui.ChestGui;
import kr.servermod.gui.GuiItems;
import kr.servermod.gui.Sounds;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/**
 * 귀환 주문서. 우클릭 → 스폰 / 내 침대 중 고르기 → 3초 뒤 이동.
 *
 * <p>3초 동안 움직이거나 맞으면 취소된다. 바로 이동하면 싸우다 불리할 때 빠져나가는
 * 도구가 된다 — 돌아가는 편의 기능이지 도망치는 기능이 아니다.
 *
 * <p>주문서는 <b>도착할 때</b> 한 장 없앤다. 고를 때 없애면 취소됐을 때 돌려줘야 하고,
 * 그 사이 인벤토리가 차 있으면 꼬인다. 그래서 도착 직전에 가졌는지 다시 확인한다.
 */
public class ReturnScrollManager {

    enum Destination {
        SPAWN("스폰", "스폰으로"), BED("침대", "침대로");

        final String displayName;
        /** 조사까지 붙인 꼴 — "(으)로" 대신 받침에 맞게(11-23 어색한 한국어 A2 · A3). */
        final String toward;

        Destination(String displayName, String toward) {
            this.displayName = displayName;
            this.toward = toward;
        }
    }

    private static final int CAST_TICKS = 60;

    /** 대결장 월드에서 쓰려 할 때. */
    public static final String ARENA_DENIED = "대결장에서는 귀환 주문서를 쓸 수 없습니다";

    /** 시작 자리에서 이만큼(블록) 벗어나면 움직인 것으로 친다. 고개 돌리기는 괜찮다. */
    private static final double MAX_MOVE = 0.5;

    private record Cast(Destination destination, ServerLevel level, Vec3 start, int ticksLeft) {

        Cast tick() {
            return new Cast(destination, level, start, ticksLeft - 1);
        }
    }

    private final Map<UUID, Cast> casts = new HashMap<>();

    private MinecraftServer server;

    public void onServerStarted(MinecraftServer server) {
        this.server = server;
    }

    public void register() {

        UseItemCallback.EVENT.register((player, level, hand) -> {

            if (!player.getItemInHand(hand).is(ModItems.RETURN_SCROLL)) {
                return InteractionResult.PASS;
            }

            if (level.isClientSide() || !(player instanceof ServerPlayer serverPlayer)) {
                return InteractionResult.SUCCESS;
            }

            if (denied(serverPlayer)) {
                // 까닭은 denied 가 알렸다
            } else if (casts.containsKey(serverPlayer.getUUID())) {
                serverPlayer.sendSystemMessage(GuiItems.text("이미 귀환하는 중입니다.", ChatFormatting.YELLOW));
            } else if (!hasBed(serverPlayer) || kr.servermod.tutorial.TutorialRun.inStage(serverPlayer)) {
                // 튜토리얼 무대에선 어디로 갈지 안 묻는다 — 튜토리얼을 끝내고 원래 자리로
                // 고를 게 스폰 하나뿐이면 창 없이 바로(10-10 사용자)
                start(serverPlayer, Destination.SPAWN);
            } else if (!ReturnScrollWindow.open(serverPlayer)) {
                // 우리 모드가 있으면 직접 그린 새 창(10-12), 아니면 예전 상자 창
                ChestGui.open(serverPlayer, new ReturnScrollGui(this));
            }

            return InteractionResult.SUCCESS;
        });

        ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, baseDamage, damageTaken, blocked) -> {
            if (damageTaken > 0 && entity instanceof ServerPlayer player && casts.remove(player.getUUID()) != null) {
                player.sendSystemMessage(GuiItems.text("공격을 받아 귀환이 취소됐습니다.",
                        ChatFormatting.RED));
                Sounds.cancel(player);
            }
        });

        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) ->
                casts.remove(handler.getPlayer().getUUID()));
    }

    /** 귀환하는 중인지 — 시험이 본다({@link ReturnScrollWindow#casting}). */
    boolean casting(ServerPlayer player) {
        return casts.containsKey(player.getUUID());
    }

    /** 침대(리스폰 지점)를 저장해 뒀는지. 창에서 침대 칸을 켤지 정한다. */
    boolean hasBed(ServerPlayer player) {
        return player.getRespawnConfig() != null;
    }

    /**
     * 주문서를 못 쓰는 곳이면 까닭을 알리고 true — 우클릭과 창에서 고를 때 둘 다 본다. 11-16 전엔 우클릭 때만 봐서, 창을 열어 둔 채
     * (고친 클라이언트) 대결장 · 부지 · 원정에 들어가 고르면 빠져나갔다(맡긴 물건 · 체력이 안 돌아옴).
     */
    private boolean denied(ServerPlayer player) {
        if (kr.servermod.story.StoryMode.active(player)) {
            // 스토리 모드(10-29) — 설산 원정대장에게 돌아가기로
            kr.servermod.story.StoryMode.deny(player);
            return true;
        }
        if (kr.servermod.pvp.PvpArena.inWorld(player.level())) {
            // 대결장(결투 · 난투) 안 — 싸우다 빠져나가는 길이 되고, 맡겨 둔 물건 · 체력이 안 돌아온다(11-02 사용자)
            player.sendOverlayMessage(Component.literal(ARENA_DENIED).withStyle(ChatFormatting.RED));
            Sounds.deny(player);
            return true;
        }
        if (kr.servermod.plot.PlotManager.busy(player)) {
            // 시즌패스 부지(1.5.0) — 나가는 길은 「부지 나가기」 주민(맡긴 물건을 그 자리에서 돌려준다)
            player.sendOverlayMessage(Component.literal("부지에서는 귀환 주문서를 쓸 수 없습니다. 「부지 나가기」 주민에게 가서 나가세요")
                    .withStyle(ChatFormatting.RED));
            Sounds.deny(player);
            return true;
        }
        return false;
    }

    /** 창에서 목적지를 고르면 부른다. 침대가 없으면 우클릭에서 바로 스폰으로. */
    void start(ServerPlayer player, Destination destination) {

        if (denied(player)) {
            return;
        }

        if (countScrolls(player) < 1) {
            player.sendSystemMessage(GuiItems.text("귀환 주문서가 없습니다.", ChatFormatting.RED));
            Sounds.deny(player);
            return;
        }

        if (destination == Destination.BED && !hasBed(player)) {
            player.sendSystemMessage(GuiItems.text("저장된 침대가 없습니다. 침대에서 한 번 자면 저장됩니다.",
                    ChatFormatting.RED));
            Sounds.deny(player);
            return;
        }

        casts.put(player.getUUID(), new Cast(destination, player.level(), player.position(), CAST_TICKS));

        player.sendSystemMessage(GuiItems.text(CAST_TICKS / 20 + "초 뒤 " + destination.toward
                + " 이동합니다. 움직이면 취소됩니다.", ChatFormatting.AQUA));

        player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 0.6f, 1.6f);
    }

    public void tick() {

        if (server == null || casts.isEmpty()) {
            return;
        }

        Iterator<Map.Entry<UUID, Cast>> it = casts.entrySet().iterator();

        while (it.hasNext()) {

            Map.Entry<UUID, Cast> entry = it.next();
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            Cast cast = entry.getValue().tick();

            if (player == null || !player.isAlive()) {
                it.remove();
                continue;
            }

            if (player.level() != cast.level() || player.position().distanceTo(cast.start()) > MAX_MOVE) {
                it.remove();
                player.sendSystemMessage(GuiItems.text("움직여서 귀환이 취소됐습니다.",
                        ChatFormatting.RED));
                Sounds.cancel(player);
                continue;
            }

            // 발밑에서 보랏빛이 피어오른다 — 곧 사라진다는 게 주변 사람에게도 보이게
            if (cast.ticksLeft() % 4 == 0) {
                cast.level().sendParticles(ParticleTypes.PORTAL,
                        player.getX(), player.getY() + 1.0, player.getZ(), 12, 0.4, 0.8, 0.4, 0.3);
            }

            if (cast.ticksLeft() > 0) {
                entry.setValue(cast);
                continue;
            }

            it.remove();
            arrive(player, cast.destination());
        }
    }

    private void arrive(ServerPlayer player, Destination destination) {

        TeleportTransition transition = destination == Destination.SPAWN
                ? TeleportTransition.createDefault(player, TeleportTransition.DO_NOTHING)
                // false = 리스폰 정박기 충전을 쓰지 않는다 (죽어서 부활하는 게 아니니까)
                : player.findRespawnPositionAndUseSpawnBlock(false, TeleportTransition.DO_NOTHING);

        // 침대가 부서졌으면 바닐라는 스폰으로 보내는데, 침대를 고른 사람을 몰래 스폰으로 보내면 안 된다
        if (destination == Destination.BED && (!hasBed(player) || transition.missingRespawnBlock())) {
            player.sendSystemMessage(GuiItems.text("침대가 없어져서 이동하지 못했습니다.",
                    ChatFormatting.RED));
            Sounds.deny(player);
            return;
        }

        if (!removeScroll(player)) {
            player.sendSystemMessage(GuiItems.text("귀환 주문서가 없어서 이동하지 못했습니다.", ChatFormatting.RED));
            Sounds.deny(player);
            return;
        }

        // 튜토리얼 무대 — 맡긴 것을 돌려주고 들어오기 전 자리로(튜토리얼이 보낸다)
        if (kr.servermod.tutorial.TutorialRun.inStage(player) && kr.servermod.tutorial.TutorialRun.instance() != null) {
            player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.8f, 1.0f);
            kr.servermod.tutorial.TutorialRun.instance().scrollUsed(player);
            return;
        }

        player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.8f, 1.0f);

        player.teleport(transition);

        player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.8f, 1.0f);

        player.sendSystemMessage(GuiItems.text(destination.toward + " 돌아왔습니다.", ChatFormatting.GREEN));
    }

    // =========================
    // 주문서 세기 / 한 장 쓰기 — 보조 손을 포함해 인벤토리 어디에 있든
    // =========================

    private static int countScrolls(ServerPlayer player) {

        Inventory inventory = player.getInventory();
        int total = 0;

        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {

            ItemStack stack = inventory.getItem(slot);

            if (stack.is(ModItems.RETURN_SCROLL)) {
                total += stack.getCount();
            }
        }

        return total;
    }

    private static boolean removeScroll(ServerPlayer player) {

        Inventory inventory = player.getInventory();

        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {

            ItemStack stack = inventory.getItem(slot);

            if (stack.is(ModItems.RETURN_SCROLL)) {
                stack.shrink(1);
                return true;
            }
        }

        return false;
    }
}
