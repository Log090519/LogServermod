package kr.servermod.shop;

import kr.servermod.ServerMod;
import kr.servermod.coin.CoinManager;
import kr.servermod.enchant.ModItems;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * 구매/판매 처리. 레거시 BuyManager + SellManager 를 합쳤다.
 * 둘 다 "가격표를 보고 코인과 아이템을 주고받는다"는 같은 일을 해서 나눌 이유가 없었다.
 */
public class ShopManager {

    private final CoinManager coinManager;
    private final ShopConfig config;

    public ShopManager(CoinManager coinManager, ShopConfig config) {
        this.coinManager = coinManager;
        this.config = config;
    }

    /** 강화석 → 가공된 강화석 변환 비용. 레거시와 같은 값. */
    public static final long PROCESS_COST = 50_000L;

    public long coins(ServerPlayer player) {
        return coinManager.getCoins(player.getUUID());
    }

    public long buyPrice(Item item) {
        return config.buyPrice(item);
    }

    public long sellPrice(Item item) {
        return config.sellPrice(item);
    }

    // =========================
    // 구매
    // =========================

    /** 성공하면 차감된 코인, 실패하면 -1 을 반환한다. */
    public long buy(ServerPlayer player, Item item, int amount) {

        long price = buyPrice(item);

        if (price <= 0 || amount <= 0) {
            return -1;
        }

        long cost = price * amount;

        if (coinManager.getCoins(player.getUUID()) < cost) {
            return -1;
        }

        if (!coinManager.removeCoins(player.getUUID(), cost)) {
            return -1;
        }

        giveItems(player, item, amount);

        return cost;
    }

    /**
     * 인벤토리가 꽉 찼으면 남은 만큼 발밑에 떨어뜨린다.
     * 레거시는 addItem 반환값을 버려서 가득 찬 경우 아이템이 조용히 사라졌는데,
     * 코인을 이미 받은 뒤라 손해가 되므로 여기서 고쳤다.
     */
    private void giveItems(ServerPlayer player, Item item, int amount) {

        int remaining = amount;
        int maxStack = new ItemStack(item).getMaxStackSize();

        while (remaining > 0) {

            int give = Math.min(remaining, maxStack);
            remaining -= give;

            ItemStack stack = new ItemStack(item, give);

            if (!player.getInventory().add(stack)) {
                player.drop(stack, false);
            }
        }
    }

    // =========================
    // 판매
    // =========================

    // =========================
    // 강화석 가공
    // =========================

    public enum ProcessResult {
        SUCCESS, NO_STONE, NOT_ENOUGH_COINS, FAILED
    }

    /** 강화석 1개 + 코인을 받고 가공된 강화석 1개를 준다. */
    public ProcessResult processEnchantStone(ServerPlayer player) {

        if (countItems(player, ModItems.ENCHANT_STONE) < 1) {
            return ProcessResult.NO_STONE;
        }

        if (!coinManager.removeCoins(player.getUUID(), PROCESS_COST)) {
            return ProcessResult.NOT_ENOUGH_COINS;
        }

        if (removeItems(player, ModItems.ENCHANT_STONE, 1) < 1) {
            // 코인은 이미 빠졌는데 돌을 못 거뒀다. 되돌려준다.
            coinManager.addCoins(player.getUUID(), PROCESS_COST);
            return ProcessResult.FAILED;
        }

        giveItems(player, ModItems.PROCESSED_ENCHANT_STONE, 1);

        return ProcessResult.SUCCESS;
    }

    public int countItems(ServerPlayer player, Item item) {

        Inventory inventory = player.getInventory();
        int total = 0;

        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {

            ItemStack stack = inventory.getItem(slot);

            if (!stack.isEmpty() && stack.is(item)) {
                total += stack.getCount();
            }
        }

        return total;
    }

    public boolean canSell(ServerPlayer player, Item item, int amount) {
        return amount > 0 && countItems(player, item) >= amount;
    }

    /** 성공하면 지급된 코인, 실패하면 -1 을 반환한다. */
    public long sell(ServerPlayer player, Item item, int amount) {

        long price = sellPrice(item);

        if (price <= 0 || amount <= 0 || !canSell(player, item, amount)) {
            return -1;
        }

        int removed = removeItems(player, item, amount);

        if (removed < amount) {
            // 위 canSell 검사와 어긋난 상황. 실제로 회수한 만큼만 정산한다.
            ServerMod.LOGGER.warn(
                    "판매 수량 불일치: {} / {} 요청 {}개 중 {}개만 회수됨",
                    player.getName().getString(), item, amount, removed
            );
        }

        if (removed <= 0) {
            return -1;
        }

        long reward = price * removed;

        if (!coinManager.addCoins(player.getUUID(), reward)) {
            return -1;
        }

        return reward;
    }

    /** 실제로 회수한 개수를 반환한다. */
    private int removeItems(ServerPlayer player, Item item, int amount) {

        Inventory inventory = player.getInventory();
        int remaining = amount;

        for (int slot = 0; slot < inventory.getContainerSize() && remaining > 0; slot++) {

            ItemStack stack = inventory.getItem(slot);

            if (stack.isEmpty() || !stack.is(item)) {
                continue;
            }

            int remove = Math.min(remaining, stack.getCount());

            stack.shrink(remove);
            remaining -= remove;
        }

        return amount - remaining;
    }
}
