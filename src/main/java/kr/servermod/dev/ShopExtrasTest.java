package kr.servermod.dev;

import kr.servermod.InventoryViewCommand;
import kr.servermod.backpack.Backpack;
import kr.servermod.coin.CoinManager;
import kr.servermod.dev.SelfTest.Bot;
import kr.servermod.dev.SelfTest.Report;
import kr.servermod.enchant.ModItems;
import kr.servermod.gui.ChestGui;
import kr.servermod.name.NameStyleManager;
import kr.servermod.name.Title;
import kr.servermod.name.TitleCatalog;
import kr.servermod.pvp.PvpArena;
import kr.servermod.shop.DailyFood;
import kr.servermod.shop.ShopActionPayload;
import kr.servermod.shop.ShopCatalog;
import kr.servermod.shop.ShopManager;
import kr.servermod.shop.ShopWindow;
import kr.servermod.shop.ShopWindowPayload;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.UUID;

import static kr.servermod.dev.SelfTest.count;
import static kr.servermod.dev.ShopTest.fresh;

/**
 * /selftest shopextras — 11-03 테스터 요청 묶음: 양파 · 오늘의 음식(하루 32개) · 배낭 · [양배추] 칭호 · 관리자 인벤토리 보기.
 */
final class ShopExtrasTest {

    private ShopExtrasTest() {
    }

    static int run(CommandSourceStack source, ShopManager shop, CoinManager coins, NameStyleManager styles) {

        Report report = new Report(source);
        ServerLevel level = source.getServer().overworld();
        BlockPos spot = new BlockPos(5000, 101, 5120);
        level.getChunk(spot);

        dailyFood(report, level, spot, shop, coins);
        onion(report, level, spot, shop, coins);
        Bot packer = backpack(report, level, spot, shop, coins);
        inventoryView(report, level, spot, coins, packer);
        cabbage(report, level, spot, shop, coins, styles);

        return report.finish("상점 추가분(오늘의 음식 · 양파 뺌 · 배낭 · 양배추 · 인벤 보기)");
    }

    private static void dailyFood(Report report, ServerLevel level, BlockPos spot, ShopManager shop, CoinManager coins) {

        Item today = DailyFood.today();
        Item other = ShopCatalog.DAILY_FOODS.stream().filter(item -> item != today).findFirst().orElseThrow();

        report.check("오늘의 음식은 익힌 것만 · 판매 목록과 안 겹침(" + ShopCatalog.DAILY_FOODS.size() + "종, 오늘 "
                        + BuiltInRegistries.ITEM.getKey(today).getPath() + ")",
                ShopCatalog.DAILY_FOODS.stream().noneMatch(ShopCatalog.SELLABLE::contains)
                        && ShopCatalog.DAILY_FOODS.stream().allMatch(item -> shop.buyPrice(item) > 0)
                        && !ShopCatalog.DAILY_FOODS.contains(Items.BEEF) && !ShopCatalog.DAILY_FOODS.contains(Items.PORKCHOP));

        Bot eater = fresh(level, coins, 100_000, spot);
        int session = ShopWindow.begin(eater, true);
        ShopWindowPayload payload = ShopWindow.payload(eater, session, true);
        ShopWindowPayload.BuyEntry food = entry(payload, today);
        boolean otherHidden = payload.buy().stream().noneMatch(e -> e.item().equals(BuiltInRegistries.ITEM.getKey(other)));
        report.check("창: 씨앗·음식 칸에 오늘 것 하나만 · 남은 수 " + (food == null ? "없음" : food.left()) + " · 다른 줄은 남은 수 -1",
                food != null && food.category() == 6 && food.left() == ShopCatalog.DAILY_FOOD_LIMIT && otherHidden
                        && entry(payload, Items.GLASS).left() == -1);

        // 창에서 20개(단추에 없는 수도 오늘의 음식은 된다) → 16개는 남은 12보다 많아 거절 → 남은 12개
        long price = shop.buyPrice(today);
        long before = coins.getCoins(eater.getUUID());
        ShopWindow.handle(eater, ShopActionPayload.buy(session, BuiltInRegistries.ITEM.getKey(today), 20));
        boolean twenty = count(eater, today) == 20 && shop.dailyLeft(eater, today) == 12;
        ShopWindow.handle(eater, ShopActionPayload.buy(session, BuiltInRegistries.ITEM.getKey(today), 16));
        boolean overDenied = count(eater, today) == 20;
        ShopWindow.handle(eater, ShopActionPayload.buy(session, BuiltInRegistries.ITEM.getKey(today), 12));
        report.check("하루 32개: 20개 산 뒤 16개는 거절 · 남은 12개는 됨 · 잎 -" + (before - coins.getCoins(eater.getUUID())),
                twenty && overDenied && count(eater, today) == 32 && shop.dailyLeft(eater, today) == 0
                        && coins.getCoins(eater.getUUID()) == before - price * 32);

        before = coins.getCoins(eater.getUUID());
        report.check("다 산 뒤 1개 더 · 오늘 것 아닌 음식은 못 삼(잎 그대로) · 창 남은 수 0",
                shop.buy(eater, today, 1) < 0 && shop.buy(eater, other, 1) < 0
                        && coins.getCoins(eater.getUUID()) == before
                        && entry(ShopWindow.payload(eater, session, false), today).left() == 0);

        Bot fresh = fresh(level, coins, 100_000, spot);
        report.check("한도는 사람마다(다른 사람은 32개 그대로)", shop.dailyLeft(fresh, today) == ShopCatalog.DAILY_FOOD_LIMIT);
    }

    private static void onion(Report report, ServerLevel level, BlockPos spot, ShopManager shop, CoinManager coins) {

        // 11-03 에 넣었다가 11-04 사용자가 다시 뺐다 — 서버 설정 파일엔 1.2.0 이 쓴 값(100)이 남아 있어도 안 읽힌다
        Bot farmer = fresh(level, coins, 10_000, spot);
        long before = coins.getCoins(farmer.getUUID());
        int session = ShopWindow.begin(farmer, true);
        report.check("양파는 다시 구매 목록에 없음(설정 파일에 값이 남아 있어도) · 사려 해도 안 됨 · 파는 값은 그대로 "
                        + shop.basePrice(ShopCatalog.ONION),
                !ShopCatalog.BUYABLE.contains(ShopCatalog.ONION) && shop.buyPrice(ShopCatalog.ONION) == 0
                        && shop.buy(farmer, ShopCatalog.ONION, 1) < 0 && coins.getCoins(farmer.getUUID()) == before
                        && entry(ShopWindow.payload(farmer, session, true), ShopCatalog.ONION) == null
                        && shop.basePrice(ShopCatalog.ONION) == 94); // 1.6.0 22.5% 인하(134 → 104) · 1.7.0 10% 인하(104 → 94)
    }

    private static Bot backpack(Report report, ServerLevel level, BlockPos spot, ShopManager shop, CoinManager coins) {

        Bot packer = fresh(level, coins, 100_000, spot);
        boolean none = !Backpack.owns(packer) && shop.held(packer, ModItems.BACKPACK) == 0;
        Backpack.open(packer);
        boolean closedWithout = packer.containerMenu == packer.inventoryMenu;
        long cost = shop.buy(packer, ModItems.BACKPACK, 1);
        report.check("배낭: 안 샀으면 안 열림 · 상점에서 " + cost + " 잎에 사면 생김 · 두 번은 못 삼",
                none && closedWithout && cost == shop.buyPrice(ModItems.BACKPACK) && Backpack.owns(packer)
                        && shop.held(packer, ModItems.BACKPACK) == 1 && shop.buy(packer, ModItems.BACKPACK, 1) < 0
                        && count(packer, ModItems.BACKPACK) == 0);

        packer.getInventory().setItem(0, new ItemStack(Items.DIAMOND, 10));
        Backpack.open(packer);
        boolean opened = packer.containerMenu instanceof ChestMenu chest && chest.getContainer().getContainerSize() == Backpack.SIZE;
        // 27칸 상자 창: 0~26 배낭, 27~53 가방, 54~62 핫바 — 핫바 첫 칸을 쉬프트 클릭
        packer.containerMenu.quickMoveStack(packer, 54);
        boolean moved = Backpack.items(packer).get(0).is(Items.DIAMOND) && Backpack.items(packer).get(0).getCount() == 10
                && count(packer, Items.DIAMOND) == 0;
        packer.closeContainer();
        Backpack.open(packer);
        boolean kept = packer.containerMenu instanceof ChestMenu chest && chest.getContainer().getItem(0).getCount() == 10;
        packer.closeContainer();
        report.check("배낭 27칸 · 넣은 다이아 10개가 닫고 다시 열어도 그대로", opened && moved && kept);

        // 다시 태어날 때 Fabric 이 붙인 데이터를 옮기는 곳(PlayerList.respawn 이 부르는 이벤트) — 죽은 경우(살아서 옮김 = false)
        Bot reborn = new Bot(level, packer.getUUID());
        net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents.AFTER_RESPAWN.invoker().afterRespawn(packer, reborn, false);
        report.check("죽고 다시 태어나도 배낭과 안의 물건이 따라옴",
                Backpack.owns(reborn) && Backpack.items(reborn).get(0).getCount() == 10);

        // 플레이어 데이터로 저장했다가 다시 읽기(= 서버를 다시 켜거나 나갔다 들어옴) — 마법 붙은 물건도
        ItemStack sword = new ItemStack(Items.DIAMOND_SWORD);
        sword.enchant(level.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT)
                .getOrThrow(net.minecraft.world.item.enchantment.Enchantments.SHARPNESS), 5);
        Backpack.open(packer);
        ((ChestMenu) packer.containerMenu).getContainer().setItem(5, sword);
        packer.closeContainer();
        var output = net.minecraft.world.level.storage.TagValueOutput.createWithContext(
                net.minecraft.util.ProblemReporter.DISCARDING, level.registryAccess());
        packer.saveWithoutId(output);
        Bot loaded = new Bot(level, packer.getUUID());
        loaded.load(net.minecraft.world.level.storage.TagValueInput.create(
                net.minecraft.util.ProblemReporter.DISCARDING, level.registryAccess(), output.buildResult()));
        ItemStack back = Backpack.items(loaded).get(5);
        report.check("저장했다 다시 읽어도 배낭 그대로(다이아 10 · 날카로움 V 검)",
                Backpack.owns(loaded) && Backpack.items(loaded).get(0).getCount() == 10
                        && back.is(Items.DIAMOND_SWORD) && ItemStack.isSameItemSameComponents(back, sword));

        ServerLevel arena = level.getServer().getLevel(PvpArena.KEY);
        if (arena != null) {
            Bot fighter = new Bot(arena, UUID.randomUUID());
            Backpack.unlock(fighter);
            Backpack.open(fighter);
            report.check("대결장 월드에선 배낭이 안 열림", fighter.containerMenu == fighter.inventoryMenu);
        }

        return packer;
    }

    private static void inventoryView(Report report, ServerLevel level, BlockPos spot, CoinManager coins, Bot target) {

        Bot viewer = fresh(level, coins, 0, spot);
        target.getInventory().setItem(0, new ItemStack(Items.GOLD_INGOT, 5));
        target.getInventory().setItem(9, new ItemStack(Items.IRON_INGOT, 3));
        target.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));

        ChestGui gui = InventoryViewCommand.open(viewer, target);
        var menu = viewer.containerMenu;
        boolean shown = menu.getSlot(27).getItem().is(Items.GOLD_INGOT) && menu.getSlot(0).getItem().getCount() == 3
                && menu.getSlot(36).getItem().is(Items.IRON_HELMET);

        menu.clicked(27, 0, ContainerInput.PICKUP, viewer);
        menu.clicked(27, 0, ContainerInput.QUICK_MOVE, viewer);
        boolean untouched = menu.getCarried().isEmpty() && count(viewer, Items.GOLD_INGOT) == 0
                && target.getInventory().getItem(0).getCount() == 5;

        target.getInventory().setItem(1, new ItemStack(Items.EMERALD, 2));
        gui.refresh();
        boolean live = menu.getSlot(28).getItem().is(Items.EMERALD);

        menu.clicked(43, 0, ContainerInput.PICKUP, viewer);
        boolean pack = menu.getSlot(0).getItem().is(Items.DIAMOND) && menu.getSlot(0).getItem().getCount() == 10;

        var commands = level.getServer().getCommands().getDispatcher().getRoot();
        report.check("관리자 인벤 보기: 가방 · 핫바 · 갑옷이 제자리 · 눌러도 안 꺼내짐 · 다시 그리면 바뀐 대로 · 배낭 갈래 · 명령 /인벤 · /invsee",
                shown && untouched && live && pack && commands.getChild("인벤") != null && commands.getChild("invsee") != null
                        && gui.isOpen());
        viewer.closeContainer();
    }

    private static void cabbage(Report report, ServerLevel level, BlockPos spot, ShopManager shop, CoinManager coins,
                                NameStyleManager styles) {

        Title title = TitleCatalog.byId(TitleCatalog.CABBAGE);
        Bot farmer = fresh(level, coins, 0, spot);
        farmer.getInventory().add(new ItemStack(ShopCatalog.CABBAGE, 64 * 8));
        shop.sell(farmer, ShopCatalog.CABBAGE, TitleCatalog.CABBAGE_SOLD - 1);
        boolean notYet = !styles.owns(farmer, title);
        shop.sell(farmer, ShopCatalog.CABBAGE, 1);
        report.check("[양배추]: 양배추 " + (TitleCatalog.CABBAGE_SOLD - 1) + "개 팔면 아직(" + notYet + ") · 하나 더 팔면 받음("
                        + styles.owns(farmer, title) + ") · 아이콘 " + BuiltInRegistries.ITEM.getKey(title.icon()),
                notYet && styles.owns(farmer, title) && title.icon() == ShopCatalog.CABBAGE
                        && TitleCatalog.ACHIEVEMENTS.contains(title));
    }

    private static ShopWindowPayload.BuyEntry entry(ShopWindowPayload payload, Item item) {
        return payload.buy().stream().filter(e -> e.item().equals(BuiltInRegistries.ITEM.getKey(item))).findFirst().orElse(null);
    }
}
