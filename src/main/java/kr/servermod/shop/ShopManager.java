package kr.servermod.shop;

import kr.servermod.ServerMod;
import kr.servermod.backpack.Backpack;
import kr.servermod.coin.CoinManager;
import kr.servermod.cosmetic.FootstepManager;
import kr.servermod.enchant.ModItems;
import kr.servermod.name.NameStyleManager;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.UUID;

/**
 * 구매/판매 처리. 레거시 BuyManager + SellManager 를 합쳤다.
 * 둘 다 "가격표를 보고 코인과 아이템을 주고받는다"는 같은 일을 해서 나눌 이유가 없었다.
 */
public class ShopManager {

    private final CoinManager coinManager;
    private final SellLedger ledger;
    private final NameStyleManager nameStyles;
    private final DailyFood dailyFood;

    private ShopConfig config;

    /** 판 뒤 — 몇 개를 팔았는지([양배추] 칭호, 11-03). */
    public interface SoldListener {
        void sold(ServerPlayer player, Item item, int amount);
    }

    private SoldListener onSold = (player, item, amount) -> {
    };

    public ShopManager(CoinManager coinManager, SellLedger ledger, NameStyleManager nameStyles, DailyFood dailyFood) {
        this.coinManager = coinManager;
        this.ledger = ledger;
        this.nameStyles = nameStyles;
        this.dailyFood = dailyFood;
    }

    public void onSold(SoldListener listener) {
        this.onSold = listener;
    }

    /**
     * 사람에게 붙는 해금(아이템이 아니다) — 발자국(0.7.0) · 배낭(11-03). 하나만, 이미 있으면 못 산다.
     */
    public static boolean unlockItem(Item item) {
        return item == ModItems.FOOTSTEP_CHARM || item == ModItems.BACKPACK;
    }

    public static boolean owns(ServerPlayer player, Item item) {
        return item == ModItems.BACKPACK ? Backpack.owns(player) : FootstepManager.owns(player);
    }

    private static boolean unlock(ServerPlayer player, Item item) {
        return item == ModItems.BACKPACK ? Backpack.unlock(player) : FootstepManager.unlock(player);
    }

    /** 오늘의 음식이면 오늘 더 살 수 있는 개수(오늘 것이 아니면 0), 한도 없는 품목이면 -1. */
    public int dailyLeft(ServerPlayer player, Item item) {
        return ShopCatalog.DAILY_FOODS.contains(item) ? dailyFood.left(player.getUUID(), item) : -1;
    }

    /** 이름 색·칭호도 상점에서 판다. 파는 건 아이템이 아니라서 가격표가 저쪽에 있다. */
    public NameStyleManager nameStyles() {
        return nameStyles;
    }

    /**
     * 가격표를 읽는다. <b>서버가 시작될 때</b> 부를 것 — 모드 초기화 중에 부르면 안 된다.
     *
     * <p>가격표는 {@link ShopCatalog} 를 거치고, 그게 Farmer's Delight 아이템을 레지스트리에서
     * 찾는다. 그런데 Fabric 은 {@code depends} 에 FD 를 적어도 <b>초기화 순서를 보장하지 않는다.</b>
     * 예전에는 초기화 중에 읽었는데, 실서버에서는 우연히 FD 가 먼저라 돌았고 개발 서버에서는
     * 우리가 먼저라 "FD 아이템이 없다"며 부팅이 멈췄다. 모드를 하나 더하거나 빼기만 해도
     * 실서버 순서가 뒤집힐 수 있었다. 서버 시작 시점에는 모든 모드의 등록이 끝나 있다.
     */
    public void loadConfig() {
        this.config = ShopConfig.load();
    }

    /** 강화석 → 가공된 강화석 변환 비용. 레거시와 같은 값. */
    public static final long PROCESS_COST = 20_000L;

    public long coins(ServerPlayer player) {
        return coinManager.getCoins(player.getUUID());
    }

    public long buyPrice(Item item) {
        return config.buyPrice(item);
    }

    // =========================
    // 판매가 조회
    //
    // 판매가가 사람마다 다르다. 오늘 많이 판 사람은 싸게 받는다 — 이유는
    // SellLedger 클래스 주석에 있다.
    // =========================

    /** 깎이기 전의 값. 가격표에 적힌 그 값이다. */
    public long basePrice(Item item) {
        return config.sellPrice(item);
    }

    /** 오늘 이만큼까지는 제값을 다 받는다. 0 이면 이 품목엔 누진이 없다. */
    public int quota(Item item) {
        return config.quota(item);
    }

    public int soldToday(ServerPlayer player, Item item) {
        return ledger.sold(player.getUUID(), item);
    }

    /** 지금 이 사람이 받는 값이 제값의 몇 % 인지. */
    public int pricePercent(ServerPlayer player, Item item) {
        return SellLedger.percentAt(quota(item), soldToday(player, item));
    }

    /** 지금 이 사람이 한 개를 팔면 받는 값. */
    public long unitPrice(ServerPlayer player, Item item) {
        return SellLedger.unitPrice(basePrice(item), pricePercent(player, item));
    }

    /**
     * 지금 이 사람이 {@code amount} 개를 팔면 받는 총액.
     *
     * <p>{@link #unitPrice} × 개수가 아니다. 파는 도중에 구간을 넘어가면 넘어간
     * 몫부터 값이 달라지고, 지난번 판매에서 넘어온 잔돈도 보태지기 때문이다.
     * 실제 판매와 같은 계산({@link SellLedger#settle})을 써서 보여준 값과 받는 값이 같다.
     */
    public long quote(ServerPlayer player, Item item, int amount) {
        return ledger.settle(player.getUUID(), item, basePrice(item), quota(item), amount).coins();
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

        // 발자국 · 배낭은 아이템이 아니라 사람에게 붙는다 — 하나만, 이미 있으면 못 산다
        boolean charm = unlockItem(item);

        if (charm && (amount != 1 || owns(player, item) || kr.servermod.tutorial.TutorialRun.inStage(player))) {
            return -1;
        }

        // 오늘의 음식 — 오늘 것만, 하루 한도 안에서
        int left = dailyLeft(player, item);

        if (left >= 0 && amount > left) {
            return -1;
        }

        long cost = price * amount;

        if (coinManager.getCoins(player.getUUID()) < cost) {
            return -1;
        }

        if (!coinManager.removeCoins(player.getUUID(), cost)) {
            return -1;
        }

        if (charm) {
            // 저장에 실패하면 잎을 돌려준다 — 받은 것 없이 잎만 빠지면 안 된다
            if (!unlock(player, item)) {
                coinManager.addCoins(player.getUUID(), cost);
                return -1;
            }
        } else {
            giveItems(player, item, amount);
        }

        // 튜토리얼 무대에서 산 건 잎을 되돌려서 한도에도 안 센다
        boolean stage = kr.servermod.tutorial.TutorialRun.inStage(player);

        if (left >= 0 && !stage) {
            dailyFood.record(player.getUUID(), amount);
        }

        if (stage) {
            kr.servermod.tutorial.TutorialRun.reached(player, kr.servermod.tutorial.TutorialRun.Goal.BUY);
        }
        // 무대에서 산 값은 나올 때 돌려준다(11-16 부터 잎을 통째로 덮지 않고 상점에서 오간 것만)
        kr.servermod.tutorial.TutorialRun.traded(player, cost);

        return cost;
    }

    /** 정해진 물건 하나를 값만큼 받고 준다(낚시꾼 — 마법부여 낚싯대처럼 아이템만으로 안 정해지는 것). 잎이 모자라면 -1. */
    public long buyStack(ServerPlayer player, ItemStack stack, long price) {

        if (price <= 0 || coinManager.getCoins(player.getUUID()) < price
                || !coinManager.removeCoins(player.getUUID(), price)) {
            return -1;
        }

        ItemStack give = stack.copy();
        if (!player.getInventory().add(give)) {
            player.drop(give, false);
        }

        return price;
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
        kr.servermod.tutorial.TutorialRun.traded(player, PROCESS_COST);

        return ProcessResult.SUCCESS;
    }

    /** 상점에 보이는 "가진 수". 발자국 · 배낭은 아이템이 아니라 해금이라 샀으면 1. */
    public int held(ServerPlayer player, Item item) {
        if (unlockItem(item)) {
            return owns(player, item) ? 1 : 0;
        }
        return countItems(player, item);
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

    /**
     * 판매 결과.
     *
     * @param amount     실제로 판 개수
     * @param reward     실제로 받은 코인
     * @param fullReward 누진이 없었다면 받았을 코인. 같으면 안 깎인 것이다.
     * @param percent    <b>판 뒤의</b> 시세. 다음에 팔 때 받을 비율이라 이걸 보여줘야 한다.
     */
    public record SellResult(int amount, long reward, long fullReward, int percent) {

        public boolean discounted() {
            return reward < fullReward;
        }
    }

    /** 성공하면 결과, 실패하면 null 을 반환한다. */
    public SellResult sell(ServerPlayer player, Item item, int amount) {

        long base = basePrice(item);

        if (base <= 0 || amount <= 0 || !canSell(player, item, amount)) {
            return null;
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
            return null;
        }

        UUID uuid = player.getUUID();
        int quota = quota(item);
        int sold = ledger.sold(uuid, item);

        SellLedger.Settlement settlement = ledger.settle(uuid, item, base, quota, removed);

        // 깊은 구간에서 한 개만 팔면 0코인일 수 있다(밀 5% = 0.3). 그래도 정상이다 —
        // 잔돈이 장부에 쌓였다가 다음 판매 때 나온다.
        if (!coinManager.addCoins(uuid, settlement.coins())) {
            return null;
        }

        // 코인을 준 뒤에 적는다. 반대로 하면 지급이 실패했을 때 판 것으로 남는다.
        // 튜토리얼 무대에서 판 건 잎을 되돌리니 오늘 판매량 · 판매 누적(칭호)에도 안 센다
        if (kr.servermod.tutorial.TutorialRun.inStage(player)) {
            kr.servermod.tutorial.TutorialRun.reached(player, kr.servermod.tutorial.TutorialRun.Goal.SELL);
            kr.servermod.tutorial.TutorialRun.traded(player, -settlement.coins()); // 무대에서 번 잎은 나올 때 거둔다
        } else {
            ledger.record(uuid, item, removed, settlement.remainder());
            onSold.sold(player, item, removed);
        }

        return new SellResult(
                removed,
                settlement.coins(),
                base * removed,
                SellLedger.percentAt(quota, sold + removed));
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
