package kr.servermod.dev;

import kr.servermod.coin.CoinManager;
import kr.servermod.cosmetic.FootstepManager;
import kr.servermod.dev.SelfTest.Bot;
import kr.servermod.dev.SelfTest.Report;
import kr.servermod.enchant.ModItems;
import kr.servermod.shop.ShopCatalog;
import kr.servermod.shop.ShopGui;
import kr.servermod.shop.ShopManager;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.AABB;

import java.util.UUID;

import static kr.servermod.dev.SelfTest.click;
import static kr.servermod.dev.SelfTest.count;
import static kr.servermod.dev.SelfTest.shown;

/**
 * /selftest shop — 상점을 창 클릭 그대로 밟는다(10-07 전체 기능 시험 때 붙임).
 *
 * <p>판매: 1개(좌클릭)·64개·전부(우클릭 → 수량), 구간을 넘을 때 값이 100 → 80 → 50% 로 내려가는지(시험 안에서 따로 셈),
 * 한 개씩 판 것과 한 번에 판 것이 같은지, 어류 묶음 구간, 1잎 아래 잔돈이 다음 판매로 넘어가는지.
 * 구매: 낱개·64개, 잎이 모자라면 아무 일 없음, 비싼 물건은 확인 창, 가방이 차면 발밑에 떨굼.
 * 강화석 가공(모루 단추), 진열품을 쉬프트·Q·숫자키·더블클릭으로 빼 갈 수 없는지.
 */
final class ShopTest {

    /** 상점 첫 화면 칸(ShopGui) · 판매·구매 카테고리 칸(SellGui·BuyGui). */
    private static final int MAIN_BUY = 11;
    private static final int MAIN_SELL = 13;
    private static final int MAIN_PROCESS = 15;
    private static final int SELL_CROPS = 3;
    private static final int QTY_64 = 14;
    private static final int QTY_ALL = 16;
    private static final int BUY_BUILDING = 10;
    private static final int BUY_SPECIAL = 12;
    private static final int BUILDING_BASIC = 2;
    private static final int CONFIRM = 11;

    private ShopTest() {
    }

    static int run(CommandSourceStack source, ShopManager shop, CoinManager coins) {

        Report report = new Report(source);
        ServerLevel level = source.getServer().overworld();
        BlockPos spot = new BlockPos(5000, 101, 5040);
        level.getChunk(spot);

        // ---- 설정 파일 값 = 코드 기본값(옛 파일이 새 가격을 가로막지 않는지 — ConfigDefaults) ----
        java.util.Map<Item, Integer> quotas = ShopCatalog.defaultQuotas();
        ShopCatalog.normalizeQuotas(quotas);
        java.util.List<String> differ = new java.util.ArrayList<>();
        ShopCatalog.defaultSellPrices().forEach((item, price) -> {
            if (shop.basePrice(item) != price) differ.add("판매 " + item);
        });
        ShopCatalog.defaultBuyPrices().forEach((item, price) -> {
            if (shop.buyPrice(item) != price) differ.add("구매 " + item);
        });
        quotas.forEach((item, quota) -> {
            if (shop.quota(item) != quota) differ.add("구간 " + item);
        });
        report.check("상점 가격·구간이 코드 기본값과 같음(밀 " + shop.basePrice(Items.WHEAT) + "잎·구간 "
                + shop.quota(Items.WHEAT) + ")" + (differ.isEmpty() ? "" : " — 다른 것 " + differ.size() + "개: "
                + differ.subList(0, Math.min(5, differ.size()))), differ.isEmpty());
        // 11-11 사용자 "제값 삭제, 대신 기존 판매가 30% 하락" — 구간 표가 비어 있고 어느 품목도 구간이 없다
        report.check("누진 하락 없음(11-11): 기본 구간 표가 비어 있고 파는 품목 모두 구간 0 · 밀 70잎(1.6.0 — 90 에서 22.5% 인하)",
                quotas.isEmpty() && ShopCatalog.defaultSellPrices().keySet().stream().allMatch(item -> shop.quota(item) == 0)
                        && shop.basePrice(Items.WHEAT) == 70);

        // ---- 첫 화면 ----
        Bot seller = fresh(level, coins, 0, spot);
        ShopGui.open(seller, shop);
        report.check("첫 화면 \"가공\" 단추는 이름만(설명 줄 없음)", shown(seller, MAIN_PROCESS).equals("가공"));

        // ---- 판매: 밀 300개를 1 → 64 → 전부 ----
        long base = shop.basePrice(Items.WHEAT);
        int quota = shop.quota(Items.WHEAT);
        seller.getInventory().add(new ItemStack(Items.WHEAT, 300));

        click(seller, MAIN_SELL);
        click(seller, SELL_CROPS);
        int wheat = slotOf(seller, Items.WHEAT);
        report.check("판매 → 농작물 창에 밀", wheat >= 0);

        long cents = 0;
        click(seller, wheat);
        cents += expectedCents(base, quota, 0, 1);
        report.check("좌클릭 1개 판매 — 밀 299, 잎 +" + cents / 100,
                count(seller, Items.WHEAT) == 299 && coins.getCoins(seller.getUUID()) == cents / 100);

        rightClick(seller, wheat);
        click(seller, QTY_64);
        cents += expectedCents(base, quota, 1, 64);
        report.check("우클릭 → 64개 판매", count(seller, Items.WHEAT) == 235
                && coins.getCoins(seller.getUUID()) == cents / 100);

        rightClick(seller, slotOf(seller, Items.WHEAT));
        click(seller, QTY_ALL);
        cents += expectedCents(base, quota, 65, 235);
        report.check("전부 판매 — 300개를 다 팔아도 값 그대로(합계 " + cents / 100 + " = 300 × " + base + ")",
                count(seller, Items.WHEAT) == 0 && coins.getCoins(seller.getUUID()) == cents / 100
                        && cents / 100 == 300 * base);
        report.check("판 뒤에도 시세 100%(누진 없음, 11-11) · 오늘 판 수는 300 으로 적힘",
                shop.pricePercent(seller, Items.WHEAT) == 100 && shop.soldToday(seller, Items.WHEAT) == 300);
        seller.closeContainer();

        // ---- 한 개씩 40번 = 한 번에 40개, 어류는 종류마다 따로 센다(11-01) ----
        Bot oneByOne = fresh(level, coins, 0, spot);
        Bot atOnce = fresh(level, coins, 0, spot);
        oneByOne.getInventory().add(new ItemStack(Items.COD, 40));
        atOnce.getInventory().add(new ItemStack(Items.COD, 40));
        for (int i = 0; i < 40; i++) {
            shop.sell(oneByOne, Items.COD, 1);
        }
        shop.sell(atOnce, Items.COD, 40);
        report.check("대구 한 개씩 40번 = 한 번에 40개(" + coins.getCoins(atOnce.getUUID()) + " 잎)",
                coins.getCoins(oneByOne.getUUID()) == coins.getCoins(atOnce.getUUID())
                        && coins.getCoins(atOnce.getUUID()) > 0);
        report.check("어류는 종류마다 따로(11-01) — 대구 40개를 팔아도 연어 판 수는 0 · 연어는 제값 그대로",
                shop.soldToday(oneByOne, Items.COD) == 40 && shop.soldToday(oneByOne, Items.SALMON) == 0
                        && shop.pricePercent(oneByOne, Items.SALMON) == 100);

        // ---- 한 개씩 팔아도 값 그대로(누진이 있던 때는 80% 구간의 1잎 아래 잔돈이 다음 판매로 넘어가는지 봤다) ----
        Bot change = fresh(level, coins, 0, spot);
        change.getInventory().add(new ItemStack(Items.WHEAT, quota + 5));
        shop.sell(change, Items.WHEAT, quota);
        long afterQuota = coins.getCoins(change.getUUID());
        StringBuilder steps = new StringBuilder();
        boolean exact = true;
        long changeCents = 0;
        for (int i = 0; i < 5; i++) {
            shop.sell(change, Items.WHEAT, 1);
            changeCents += expectedCents(base, quota, quota + i, 1);
            long got = coins.getCoins(change.getUUID()) - afterQuota;
            steps.append(i == 0 ? "" : "·").append(got);
            exact &= got == changeCents / 100;
        }
        report.check("한 개씩 다섯 번 팔면 한 개 값의 1~5배(" + steps + ")", exact && changeCents == 5 * base * 100);

        // ---- 장치는 남아 있다 — 구간을 적으면 예전처럼(128개까지 100%, 2 · 4 · 8 · 16배까지 80 · 50 · 20 · 10%, 그 위 5%)
        report.check("구간 계산은 그대로(설정에 적으면 되살아남): 구간 128 → 127개째 100 · 128개째 80 · 256개째 50 · 2048개째 5%, 구간 0 은 늘 100%",
                kr.servermod.shop.SellLedger.percentAt(128, 127) == 100 && kr.servermod.shop.SellLedger.percentAt(128, 128) == 80
                        && kr.servermod.shop.SellLedger.percentAt(128, 256) == 50 && kr.servermod.shop.SellLedger.percentAt(128, 2048) == 5
                        && kr.servermod.shop.SellLedger.percentAt(0, 100_000) == 100
                        && kr.servermod.shop.SellLedger.revenueCents(100, 128, 120, 16) == expectedCents(100, 128, 120, 16)
                        && expectedCents(100, 128, 120, 16) == 100L * (8 * 100 + 8 * 80));

        // ---- 구매: 기본 자재 유리 ----
        Bot buyer = fresh(level, coins, 1_000_000, spot);
        long glass = shop.buyPrice(Items.GLASS);
        ShopGui.open(buyer, shop);
        click(buyer, MAIN_BUY);
        click(buyer, BUY_BUILDING);
        click(buyer, BUILDING_BASIC);
        int glassSlot = slotOf(buyer, Items.GLASS);
        click(buyer, glassSlot);
        report.check("구매 → 건축자재 → 기본: 유리 좌클릭 1개(" + glass + " 잎)",
                count(buyer, Items.GLASS) == 1 && coins.getCoins(buyer.getUUID()) == 1_000_000 - glass);

        rightClick(buyer, glassSlot);
        click(buyer, QTY_64);
        report.check("우클릭 → 64개 구매", count(buyer, Items.GLASS) == 65
                && coins.getCoins(buyer.getUUID()) == 1_000_000 - glass * 65);

        coins.setCoins(buyer.getUUID(), 0);
        click(buyer, QTY_64);
        report.check("잎이 모자라면 아무 일 없음", count(buyer, Items.GLASS) == 65 && coins.getCoins(buyer.getUUID()) == 0);
        buyer.closeContainer();

        // ---- 비싼 물건은 확인 창 ----
        long crown = shop.buyPrice(ModItems.CROWN);
        coins.setCoins(buyer.getUUID(), crown + 7);
        ShopGui.open(buyer, shop);
        click(buyer, MAIN_BUY);
        click(buyer, BUY_SPECIAL);
        click(buyer, slotOf(buyer, ModItems.CROWN));
        report.check("왕관을 누르면 바로 안 사고 확인 창", count(buyer, ModItems.CROWN) == 0
                && shown(buyer, CONFIRM).startsWith("구매"));
        click(buyer, CONFIRM);
        report.check("확인을 누르면 왕관(" + crown + " 잎)", count(buyer, ModItems.CROWN) == 1
                && coins.getCoins(buyer.getUUID()) == 7);
        buyer.closeContainer();

        // ---- 발자국 부적은 아이템 대신 해금, 사람에게 하나(0.7.0) ----
        long charm = shop.buyPrice(ModItems.FOOTSTEP_CHARM);
        Bot walker = fresh(level, coins, charm * 2, spot);
        for (int round = 0; round < 2; round++) {
            ShopGui.open(walker, shop);
            click(walker, MAIN_BUY);
            click(walker, BUY_SPECIAL);
            if (round == 1) {
                report.check("산 부적은 진열 칸에 \"보유 중\"", shown(walker, slotOf(walker, ModItems.FOOTSTEP_CHARM)).contains("보유 중"));
            }
            click(walker, slotOf(walker, ModItems.FOOTSTEP_CHARM));
            click(walker, CONFIRM);
            walker.closeContainer();
            if (round == 0) {
                report.check("발자국 부적을 사면 아이템 대신 해금(" + charm + " 잎)", FootstepManager.owns(walker)
                        && count(walker, ModItems.FOOTSTEP_CHARM) == 0 && coins.getCoins(walker.getUUID()) == charm);
            }
        }
        report.check("이미 있으면 다시 못 삼 — 잎 그대로", FootstepManager.owns(walker)
                && coins.getCoins(walker.getUUID()) == charm && shop.buy(walker, ModItems.FOOTSTEP_CHARM, 1) == -1
                && coins.getCoins(walker.getUUID()) == charm && count(walker, ModItems.FOOTSTEP_CHARM) == 0);

        // ---- 가방이 차 있으면 발밑에 — 떨군 아이템을 세려면 그 청크의 엔티티가 불러와져 있어야 해서
        //      (개발 서버엔 사람이 없다) 청크를 붙잡아 두고 2초 뒤에 따로 확인한다 ----
        ChunkPos chunk = new ChunkPos(spot.getX() >> 4, spot.getZ() >> 4);
        level.setChunkForced(chunk.x(), chunk.z(), true);
        long glassPrice = glass;
        SelfTest.later(40, () -> {
            Report later = new Report(source);
            Bot full = fresh(level, coins, 1_000_000, spot);
            for (int slot = 0; slot < 36; slot++) {
                full.getInventory().setItem(slot, new ItemStack(Items.STONE, 64));
            }
            AABB around = full.getBoundingBox().inflate(4);
            level.getEntitiesOfClass(ItemEntity.class, around, item -> item.getItem().is(Items.GLASS)).forEach(ItemEntity::discard);
            long cost = shop.buy(full, Items.GLASS, 16);
            int dropped = level.getEntitiesOfClass(ItemEntity.class, around, item -> item.getItem().is(Items.GLASS))
                    .stream().mapToInt(item -> item.getItem().getCount()).sum();
            later.check("가방이 차 있으면 산 유리 16개를 발밑에(잎은 빠짐, 떨군 " + dropped + "개)",
                    cost == glassPrice * 16 && dropped == 16 && coins.getCoins(full.getUUID()) == 1_000_000 - glassPrice * 16);
            level.getEntitiesOfClass(ItemEntity.class, around, item -> item.getItem().is(Items.GLASS)).forEach(ItemEntity::discard);
            level.setChunkForced(chunk.x(), chunk.z(), false);
            later.finish("상점(2초 뒤 확인)");
        });

        // ---- 강화석 가공 ----
        Bot smith = fresh(level, coins, ShopManager.PROCESS_COST + 100, spot);
        smith.getInventory().add(new ItemStack(ModItems.ENCHANT_STONE, 1));
        ShopGui.open(smith, shop);
        click(smith, MAIN_PROCESS);
        report.check("가공하기 단추는 모루", smith.containerMenu.getSlot(CONFIRM).getItem().is(Items.ANVIL));
        click(smith, CONFIRM);
        report.check("가공 — 강화석 1 + " + ShopManager.PROCESS_COST + " 잎 → 가공된 강화석",
                count(smith, ModItems.ENCHANT_STONE) == 0 && count(smith, ModItems.PROCESSED_ENCHANT_STONE) == 1
                        && coins.getCoins(smith.getUUID()) == 100);
        click(smith, CONFIRM);
        report.check("강화석이 없으면 아무 일 없음", count(smith, ModItems.PROCESSED_ENCHANT_STONE) == 1
                && coins.getCoins(smith.getUUID()) == 100);
        smith.closeContainer();

        // ---- 진열품은 못 빼 간다 ----
        Bot thief = fresh(level, coins, 0, spot);
        ShopGui.open(thief, shop);
        boolean safe = true;
        for (ContainerInput input : new ContainerInput[]{ContainerInput.QUICK_MOVE, ContainerInput.THROW,
                ContainerInput.SWAP, ContainerInput.PICKUP_ALL, ContainerInput.CLONE, ContainerInput.QUICK_CRAFT}) {
            thief.containerMenu.clicked(MAIN_BUY, 0, input, thief);
            safe &= count(thief, Items.EMERALD) == 0 && thief.containerMenu.getCarried().isEmpty()
                    && thief.containerMenu.getSlot(MAIN_BUY).getItem().is(Items.EMERALD);
        }
        report.check("쉬프트·Q·숫자키·더블클릭·휠클릭으로 진열품을 못 빼 감", safe);
        thief.closeContainer();

        return report.finish("상점");
    }

    /** 새 사람(장부·기록이 비어 있다), 잎은 이만큼. */
    static Bot fresh(ServerLevel level, CoinManager coins, long amount, BlockPos at) {
        Bot bot = new Bot(level, UUID.randomUUID());
        coins.createPlayer(bot.getUUID(), "SelfTestBot");
        coins.setCoins(bot.getUUID(), amount);
        bot.setPos(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
        return bot;
    }

    static void rightClick(Bot bot, int slot) {
        bot.containerMenu.clicked(slot, 1, ContainerInput.PICKUP, bot);
    }

    /** 열린 창(가방 칸 빼고)에서 이 아이템이 놓인 칸. 없으면 -1. */
    static int slotOf(Bot bot, Item item) {
        int size = bot.containerMenu.slots.size() - 36;
        for (int slot = 0; slot < size; slot++) {
            if (bot.containerMenu.getSlot(slot).getItem().is(item)) {
                return slot;
            }
        }
        return -1;
    }

    /**
     * 이미 sold 개 판 사람이 amount 개를 더 팔 때 받는 돈(1/100 잎) — 상점 코드를 쓰지 않고 한 개씩 따로 센다.
     * 구간: 제값 구간까지 100%, 2배 80%, 4배 50%, 8배 20%, 16배 10%, 그 위 5%.
     */
    static long expectedCents(long base, int quota, int sold, int amount) {
        long cents = 0;
        for (int i = 0; i < amount; i++) {
            long n = sold + i;
            int percent = quota <= 0 ? 100 : n < quota ? 100 : n < 2L * quota ? 80 : n < 4L * quota ? 50
                    : n < 8L * quota ? 20 : n < 16L * quota ? 10 : 5;
            cents += base * percent;
        }
        return cents;
    }
}
