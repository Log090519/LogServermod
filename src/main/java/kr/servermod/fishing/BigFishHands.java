package kr.servermod.fishing;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 대어는 두 손으로 든다(1.7.0, 11-23 사용자 "대어는 왼손에 못 들게하고, 왼손에 다른 아이템이랑 같이 못 들게 해둬").
 *
 * <ul>
 *   <li>대어가 왼손에 들어가면(F 키 · 가방에서 왼손 칸에 놓기) 오른손이 비었으면 오른손으로, 아니면 가방으로 돌려보낸다
 *       (가방이 꽉 찼으면 발밑에 떨어뜨린다).</li>
 *   <li>오른손에 대어를 든 채 왼손에 다른 물건이 있으면 그 물건을 가방에 넣는다(꽉 찼으면 발밑에). 단축칸을 휙 넘기다 대어를
 *       잠깐 지나칠 때는 그냥 두게 {@link #GRACE_TICKS} 틱 넘게 들고 있을 때만.</li>
 * </ul>
 *
 * 화면 안내 문구는 안 띄운다(시킬 때만 — 사용자 규칙). 1인칭 두 팔은 {@code BigFishHandsMixin}, 모양은 {@code tools/fish/big3d.py}.
 */
public final class BigFishHands {

    /** 오른손 대어 + 왼손 물건이 이만큼(틱) 이어지면 왼손을 비운다 — 0.5초. */
    public static final int GRACE_TICKS = 10;

    private static final Map<UUID, Integer> HELD = new HashMap<>();

    private BigFishHands() {
    }

    public static boolean isBig(ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        FishSpecies species = FishSpecies.of(stack.getItem());
        return species != null && species.tier.big();
    }

    /** 서버 틱마다(ServerMod) — 접속한 사람 모두. 손 두 칸만 보니 가볍다. */
    public static void tick(MinecraftServer server) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            check(player);
        }
    }

    /** 한 사람 — 시험도 이걸 부른다. */
    public static void check(ServerPlayer player) {

        ItemStack off = player.getOffhandItem();
        if (isBig(off)) {
            HELD.remove(player.getUUID());
            player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
            if (player.getMainHandItem().isEmpty()) {
                player.setItemInHand(InteractionHand.MAIN_HAND, off);
            } else {
                stow(player, off);
            }
            return;
        }

        if (!isBig(player.getMainHandItem()) || off.isEmpty()) {
            HELD.remove(player.getUUID());
            return;
        }
        int held = HELD.merge(player.getUUID(), 1, Integer::sum);
        if (held < GRACE_TICKS) {
            return;
        }
        HELD.remove(player.getUUID());
        player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
        stow(player, off);
    }

    /** 가방에 넣고, 못 넣은 만큼은 발밑에. */
    private static void stow(ServerPlayer player, ItemStack stack) {
        player.getInventory().add(stack);
        if (!stack.isEmpty()) {
            player.drop(stack, false);
        }
    }

    /** 시험용 — 들고 있던 시간 비우기. */
    public static void resetForTest(ServerPlayer player) {
        HELD.remove(player.getUUID());
    }
}
