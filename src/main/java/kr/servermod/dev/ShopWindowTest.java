package kr.servermod.dev;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import kr.servermod.coin.CoinManager;
import kr.servermod.cosmetic.FootstepManager;
import kr.servermod.dev.SelfTest.Bot;
import kr.servermod.dev.SelfTest.Report;
import kr.servermod.enchant.ModItems;
import kr.servermod.name.NameColor;
import kr.servermod.name.NameStyleManager;
import kr.servermod.name.Title;
import kr.servermod.name.TitleCatalog;
import kr.servermod.quest.QuestManager;
import kr.servermod.shop.ShopActionPayload;
import kr.servermod.shop.ShopCatalog;
import kr.servermod.shop.ShopManager;
import kr.servermod.shop.ShopWindow;
import kr.servermod.shop.ShopWindowPayload;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static kr.servermod.dev.SelfTest.count;
import static kr.servermod.dev.ShopTest.fresh;

/**
 * /selftest shopwindow — 전용 상점 창의 서버 쪽(10-09). 창 그리기는 클라이언트라 미리보기({@code client/DevPreview} shop)와
 * 진짜 접속 시험({@code shoplive} + {@code /selftest shopopen})으로 본다.
 *
 * <p>가짜 플레이어는 우리 모드 신호를 못 받아서 새 창을 안 여는지부터 보고, 창 내용(판매 시세·받을 잎, 구매 목록 = 살 수 있는
 * 것 전부, 이름 꾸미기)이 상점 계산과 같은지, 신호를 쓰고 읽어도 같은지, 팔기·사기·가공·이름 색/칭호 사기·바꾸기가 되는지,
 * 그리고 서버가 받지 말아야 할 것 — 단추에 없는 수량·목록 밖·꾸미기 여러 개·안 가진 것 바꾸기·이미 가진 것 사기·
 * {@code /칭호} 창에서 사고팔기·멀리서·지난 창·닫은 뒤 — 을 거절하는지 본다.
 */
final class ShopWindowTest {

    private ShopWindowTest() {
    }

    static int run(CommandSourceStack source, ShopManager shop, CoinManager coins, QuestManager quests) {

        Report report = new Report(source);
        ServerLevel level = source.getServer().overworld();
        BlockPos spot = new BlockPos(5000, 101, 5080);
        level.getChunk(spot);

        // ---- 우리 모드가 없으면 새 창을 안 연다 ----
        Bot plain = fresh(level, coins, 0, spot);
        report.check("우리 모드 신호를 못 받는 플레이어에겐 새 창을 안 연다(주민·/칭호 는 예전 상자 창으로)",
                !ShopWindow.open(plain) && !ShopWindow.openNames(plain));

        // ---- 창 내용 ----
        Bot bot = fresh(level, coins, 1_000, spot);
        UUID uuid = bot.getUUID();
        bot.getInventory().add(new ItemStack(Items.CARROT, 100));
        int session = ShopWindow.begin(bot, true);
        ShopWindowPayload payload = ShopWindow.payload(bot, session, true);

        long sellable = ShopCatalog.SELLABLE.stream()
                .filter(item -> shop.basePrice(item) > 0 && !ShopCatalog.FISH.contains(item)).count();
        report.check("판매 목록: 팔 수 있는 것 전부(어류는 낚시꾼 · " + payload.sell().size() + " / " + sellable + "개) · 잎 "
                + payload.coins(), payload.sell().size() == sellable && payload.coins() == 1_000 && payload.shop());

        Set<Identifier> listed = new HashSet<>();
        payload.buy().forEach(entry -> listed.add(entry.item()));
        // 오늘의 음식(11-03)은 그날 것 하나만 창에 나온다
        java.util.function.Predicate<Item> onSale = item -> shop.buyPrice(item) > 0
                && (!ShopCatalog.DAILY_FOODS.contains(item) || item == kr.servermod.shop.DailyFood.today());
        long buyable = ShopCatalog.BUYABLE.stream().filter(onSale).count();
        boolean everyBuyable = ShopCatalog.BUYABLE.stream().filter(onSale)
                .allMatch(item -> listed.contains(id(item)));
        report.check("구매 목록: 살 수 있는 것 전부 한 번씩(" + payload.buy().size() + " / " + buyable + "개, 색 블록 16색 포함)",
                everyBuyable && listed.size() == payload.buy().size() && payload.buy().size() == buyable);

        ShopWindowPayload.SellEntry carrot = sellEntry(payload, Items.CARROT);
        long[] expected = {shop.quote(bot, Items.CARROT, 1), shop.quote(bot, Items.CARROT, 16),
                shop.quote(bot, Items.CARROT, 64), shop.quote(bot, Items.CARROT, 100)};
        report.check("당근 줄: 농작물 칸 · 값 " + carrot.base() + " · 가진 수 " + carrot.held() + " · 받을 잎 "
                        + Arrays.toString(carrot.quotes()),
                carrot.category() == 1 && carrot.base() == shop.basePrice(Items.CARROT) && carrot.held() == 100
                        && Arrays.equals(carrot.quotes(), expected));

        ShopWindowPayload.BuyEntry glass = buyEntry(payload, Items.GLASS);
        report.check("유리 줄: 기본 자재 칸 · 값 " + glass.price() + " · 요리엔 재료(\""
                        + sellEntry(payload, ShopCatalog.MEALS_ICON).ingredients() + "\")",
                glass.category() == 0 && glass.price() == shop.buyPrice(Items.GLASS)
                        && !sellEntry(payload, ShopCatalog.MEALS_ICON).ingredients().isEmpty());

        // 발자국 부적은 아이템이 아니라 해금 — 창의 가진 수는 샀는지(0.7.0, 창은 1이면 "보유 중"으로 못 사게 한다)
        boolean noCharm = buyEntry(payload, ModItems.FOOTSTEP_CHARM).held() == 0;
        FootstepManager.unlock(bot);
        report.check("발자국 부적 줄의 가진 수 = 샀는지(아이템 없이 0 → 1)", noCharm
                && buyEntry(ShopWindow.payload(bot, session, true), ModItems.FOOTSTEP_CHARM).held() == 1);

        // ---- 신호를 쓰고 읽어도 같다 ----
        ByteBuf buf = Unpooled.buffer();
        ShopWindowPayload.CODEC.encode(buf, payload);
        int bytes = buf.readableBytes();
        ShopWindowPayload back = ShopWindowPayload.CODEC.decode(buf);
        report.check("창 내용 신호 쓰고 읽기(" + bytes + "바이트) — 남는 바이트 없이 같은 값",
                buf.readableBytes() == 0 && same(payload, back));

        boolean actions = true;
        for (ShopActionPayload action : List.of(
                ShopActionPayload.sell(session, id(Items.CARROT), ShopActionPayload.ALL),
                ShopActionPayload.buy(session, id(Items.GLASS), 256),
                ShopActionPayload.process(session),
                ShopActionPayload.name(session, ShopActionPayload.BUY_TITLE, "farmer"),
                ShopActionPayload.close(session))) {
            ByteBuf one = Unpooled.buffer();
            ShopActionPayload.CODEC.encode(one, action);
            actions &= ShopActionPayload.CODEC.decode(one).equals(action) && one.readableBytes() == 0;
        }
        report.check("누름 신호 쓰고 읽기(팔기·사기·가공·칭호·닫기)", actions);

        // ---- 팔기 ----
        long before = coins.getCoins(uuid);
        ShopWindow.handle(bot, ShopActionPayload.sell(session, id(Items.CARROT), 16));
        report.check("16개 팔기: 당근 100 → " + count(bot, Items.CARROT) + " · 잎 +" + (coins.getCoins(uuid) - before)
                        + "(창에 보인 값 " + expected[1] + ")",
                count(bot, Items.CARROT) == 84 && coins.getCoins(uuid) == before + expected[1]);

        before = coins.getCoins(uuid);
        long quoteAll = sellEntry(ShopWindow.payload(bot, session, false), Items.CARROT).quotes()[3];
        ShopWindow.handle(bot, ShopActionPayload.sell(session, id(Items.CARROT), ShopActionPayload.ALL));
        report.check("전부 팔기: 남은 84개 다 · 잎 +" + (coins.getCoins(uuid) - before) + "(창에 보인 값 " + quoteAll + ")",
                count(bot, Items.CARROT) == 0 && coins.getCoins(uuid) == before + quoteAll);

        // ---- 사기 ----
        coins.setCoins(uuid, 1_000_000);
        long glassPrice = shop.buyPrice(Items.GLASS);
        ShopWindow.handle(bot, ShopActionPayload.buy(session, id(Items.GLASS), 16));
        report.check("유리 16개 사기 → 16개 · 잎 -" + (1_000_000 - coins.getCoins(uuid)) + "(" + glassPrice + " × 16)",
                count(bot, Items.GLASS) == 16 && coins.getCoins(uuid) == 1_000_000 - glassPrice * 16);

        long held = coins.getCoins(uuid);
        ShopWindow.handle(bot, ShopActionPayload.buy(session, id(Items.GLASS), 10));
        ShopWindow.handle(bot, ShopActionPayload.buy(session, id(Items.DIAMOND), 1));
        ShopWindow.handle(bot, ShopActionPayload.buy(session, id(ModItems.CROWN), 16));
        report.check("거절: 단추에 없는 수량(10) · 상점에서 안 파는 것(다이아) · 꾸미기 여러 개(왕관 16)",
                count(bot, Items.GLASS) == 16 && count(bot, Items.DIAMOND) == 0 && count(bot, ModItems.CROWN) == 0
                        && coins.getCoins(uuid) == held);

        long crown = shop.buyPrice(ModItems.CROWN);
        ShopWindow.handle(bot, ShopActionPayload.buy(session, id(ModItems.CROWN), 1));
        report.check("왕관 1개 사기(" + crown + " 잎) → 가방에 왕관",
                count(bot, ModItems.CROWN) == 1 && coins.getCoins(uuid) == held - crown);

        coins.setCoins(uuid, 5);
        ShopWindow.handle(bot, ShopActionPayload.buy(session, id(Items.GLASS), 1));
        report.check("잎이 모자라면 아무 일 없음(5 잎으로 유리)", count(bot, Items.GLASS) == 16 && coins.getCoins(uuid) == 5);

        // ---- 가공 — 1.6.0 에 모루 옆 탭으로 옮겼다(11-19 사용자 "가공은 강화 특별 인챈트처럼 모루로 이전") ----
        coins.setCoins(uuid, 100_000);
        bot.getInventory().add(new ItemStack(ModItems.ENCHANT_STONE, 2));
        ShopWindow.handle(bot, ShopActionPayload.process(session));
        report.check("상점 창에선 가공 안 됨(옛 클라이언트가 보내도) — 강화석 2 · 잎 그대로",
                count(bot, ModItems.ENCHANT_STONE) == 2 && count(bot, ModItems.PROCESSED_ENCHANT_STONE) == 0
                        && coins.getCoins(uuid) == 100_000);

        int processSession = kr.servermod.shop.ProcessWindow.begin(bot);
        kr.servermod.shop.ProcessWindowPayload processView = kr.servermod.shop.ProcessWindow.payload(bot, processSession, true);
        report.check("가공 창 내용 = 가방 · 잎 · 값(강화석 " + processView.stones() + " · 잎 " + processView.coins() + ")",
                processView.stones() == 2 && processView.processed() == 0 && processView.coins() == 100_000
                        && processView.cost() == ShopManager.PROCESS_COST);
        ByteBuf processBuf = Unpooled.buffer();
        kr.servermod.shop.ProcessWindowPayload.CODEC.encode(processBuf, processView);
        report.check("가공 창 신호 쓰고 읽기", kr.servermod.shop.ProcessWindowPayload.CODEC.decode(processBuf).equals(processView)
                && processBuf.readableBytes() == 0);
        kr.servermod.shop.ProcessWindow.handle(bot, new kr.servermod.shop.ProcessActionPayload(processSession + 1,
                kr.servermod.shop.ProcessActionPayload.PROCESS));
        report.check("지난 창 번호의 가공 누름은 버림", count(bot, ModItems.ENCHANT_STONE) == 2);
        kr.servermod.shop.ProcessWindow.handle(bot, new kr.servermod.shop.ProcessActionPayload(processSession,
                kr.servermod.shop.ProcessActionPayload.PROCESS));
        report.check("모루 가공 창: 강화석 2 → " + count(bot, ModItems.ENCHANT_STONE) + " · 가공된 강화석 "
                        + count(bot, ModItems.PROCESSED_ENCHANT_STONE) + " · 잎 -" + (100_000 - coins.getCoins(uuid)),
                count(bot, ModItems.ENCHANT_STONE) == 1 && count(bot, ModItems.PROCESSED_ENCHANT_STONE) == 1
                        && coins.getCoins(uuid) == 100_000 - ShopManager.PROCESS_COST);
        bot.setPos(bot.getX() + 20, bot.getY(), bot.getZ());
        kr.servermod.shop.ProcessWindow.handle(bot, new kr.servermod.shop.ProcessActionPayload(processSession,
                kr.servermod.shop.ProcessActionPayload.PROCESS));
        report.check("연 자리에서 8칸 넘게 떨어지면 가공 안 됨", count(bot, ModItems.ENCHANT_STONE) == 1);
        bot.setPos(bot.getX() - 20, bot.getY(), bot.getZ());
        kr.servermod.shop.ProcessWindow.handle(bot, new kr.servermod.shop.ProcessActionPayload(processSession,
                kr.servermod.shop.ProcessActionPayload.CLOSE));
        report.check("가공 창 닫으면 창 번호도 지움", kr.servermod.shop.ProcessWindow.sessionOf(bot) == -1);

        // ---- 이름 꾸미기 ----
        NameStyleManager styles = shop.nameStyles();
        coins.setCoins(uuid, 2_000_000);
        NameColor color = Arrays.stream(NameColor.values()).filter(each -> NameStyleManager.price(each) > 0)
                .findFirst().orElseThrow();
        NameColor passColor = Arrays.stream(NameColor.values()).filter(NameColor::passOnly).findFirst().orElseThrow();

        ShopWindow.handle(bot, ShopActionPayload.name(session, ShopActionPayload.SET_COLOR, color.id()));
        boolean notOwned = styles.color(bot) == null;
        ShopWindow.handle(bot, ShopActionPayload.name(session, ShopActionPayload.BUY_COLOR, passColor.id()));
        boolean passRefused = !styles.owns(bot, passColor);
        report.check("거절: 안 가진 이름 색으로 바꾸기 · 시즌패스 색 사기", notOwned && passRefused);

        ShopWindow.handle(bot, ShopActionPayload.name(session, ShopActionPayload.BUY_COLOR, color.id()));
        report.check("이름 색 " + color.id() + " 사기 → 가짐·바로 그 색 · 잎 -" + (2_000_000 - coins.getCoins(uuid)),
                styles.owns(bot, color) && styles.color(bot) == color
                        && coins.getCoins(uuid) == 2_000_000 - NameStyleManager.price(color));

        ShopWindow.handle(bot, ShopActionPayload.name(session, ShopActionPayload.SET_COLOR, ""));
        report.check("기본색으로 바꾸기", styles.color(bot) == null);

        Title shopTitle = TitleCatalog.SHOP.getFirst();
        long beforeTitle = coins.getCoins(uuid);
        ShopWindow.handle(bot, ShopActionPayload.name(session, ShopActionPayload.BUY_TITLE, shopTitle.id()));
        report.check("칭호 [" + shopTitle.text() + "] 사기 → 가짐·바로 닮 · 잎 -" + (beforeTitle - coins.getCoins(uuid)),
                styles.owns(bot, shopTitle) && styles.title(bot) == shopTitle
                        && coins.getCoins(uuid) == beforeTitle - shopTitle.price());

        long afterTitle = coins.getCoins(uuid);
        Title achievement = TitleCatalog.ACHIEVEMENTS.getFirst();
        ShopWindow.handle(bot, ShopActionPayload.name(session, ShopActionPayload.SET_TITLE, achievement.id()));
        ShopWindow.handle(bot, ShopActionPayload.name(session, ShopActionPayload.BUY_TITLE, shopTitle.id()));
        ShopWindow.handle(bot, ShopActionPayload.name(session, ShopActionPayload.BUY_TITLE, achievement.id()));
        report.check("거절: 안 가진 업적 칭호 달기 · 이미 가진 칭호 또 사기 · 업적 칭호 사기",
                styles.title(bot) == shopTitle && !styles.owns(bot, achievement) && coins.getCoins(uuid) == afterTitle);

        ShopWindow.handle(bot, ShopActionPayload.name(session, ShopActionPayload.SET_TITLE, ""));
        report.check("칭호 떼기", styles.title(bot) == null);

        ShopWindowPayload names = ShopWindow.payload(bot, session, false);
        report.check("창 내용의 이름 꾸미기 = 가진 것(색 " + names.colors() + " · 칭호 " + names.titles() + ")",
                names.colors().contains(color.id()) && names.titles().contains(shopTitle.id())
                        && names.color().isEmpty() && names.title().isEmpty());

        // [삼시세퀘]까지 쌓인 날 — 칭호 줄에 n / 30일(10-10 사용자, 퀘스트 창에서 옮김)
        boolean noDays = names.questDays() == 0;
        quests.countFullDay(bot, "2099-03-01");
        quests.countFullDay(bot, "2099-03-02");
        report.check("창 내용의 [삼시세퀘] 날 = 퀘스트 기록(처음 0 → 이틀 깨면 2)", noDays
                && ShopWindow.payload(bot, session, false).questDays() == 2 && quests.fullDays(uuid) == 2);

        // ---- /칭호 로 연 창: 이름 꾸미기만 ----
        int namesOnly = ShopWindow.begin(bot, false);
        ShopWindowPayload titleWindow = ShopWindow.payload(bot, namesOnly, true);
        bot.getInventory().add(new ItemStack(Items.CARROT, 5));
        ShopWindow.handle(bot, ShopActionPayload.sell(namesOnly, id(Items.CARROT), 1));
        ShopWindow.handle(bot, ShopActionPayload.buy(namesOnly, id(Items.GLASS), 1));
        boolean noTrade = count(bot, Items.CARROT) == 5 && count(bot, Items.GLASS) == 16;
        ShopWindow.handle(bot, ShopActionPayload.name(namesOnly, ShopActionPayload.SET_TITLE, shopTitle.id()));
        report.check("/칭호 창: 사고팔 목록 없음 · 팔기·사기 거절 · 칭호 바꾸기는 됨",
                !titleWindow.shop() && titleWindow.sell().isEmpty() && titleWindow.buy().isEmpty() && noTrade
                        && styles.title(bot) == shopTitle);

        // ---- 자리 · 지난 창 · 닫기 ----
        int again = ShopWindow.begin(bot, true);
        bot.setPos(spot.getX() + 12.5, spot.getY(), spot.getZ() + 0.5);
        ShopWindow.handle(bot, ShopActionPayload.sell(again, id(Items.CARROT), 1));
        ShopWindow.handle(bot, ShopActionPayload.buy(again, id(Items.GLASS), 1));
        boolean far = count(bot, Items.CARROT) == 5 && count(bot, Items.GLASS) == 16;
        ShopWindow.handle(bot, ShopActionPayload.name(again, ShopActionPayload.SET_TITLE, ""));
        boolean namesFar = styles.title(bot) == null;
        bot.setPos(spot.getX() + 3.5, spot.getY(), spot.getZ() + 0.5);
        ShopWindow.handle(bot, ShopActionPayload.sell(again, id(Items.CARROT), 1));
        boolean near = count(bot, Items.CARROT) == 4;
        report.check("창을 연 자리에서 12블록이면 사고팔기는 막히고 이름 꾸미기는 됨, 3블록이면 팔림", far && namesFar && near);

        ShopWindow.handle(bot, ShopActionPayload.sell(namesOnly, id(Items.CARROT), 1));
        ShopWindow.handle(bot, ShopActionPayload.close(again));
        ShopWindow.handle(bot, ShopActionPayload.sell(again, id(Items.CARROT), 1));
        report.check("지난 창 번호·닫은 뒤의 신호는 무시", count(bot, Items.CARROT) == 4);

        // ---- 낚시꾼(10-24) — 어류 판매 · 낚시 용품 구매만, 어류는 상점 창에선 못 판다 ----
        Bot fisher = fresh(level, coins, 20_000, spot);
        fisher.getInventory().add(new ItemStack(Items.COD, 10));
        int fishShop = ShopWindow.begin(fisher, true, true);
        ShopWindowPayload fishing = ShopWindow.payload(fisher, fishShop, true);
        report.check("낚시꾼 창: 판매는 어류 " + fishing.sell().size() + "종뿐 · 구매는 낚시 용품 " + fishing.buy().size() + "개 · 강화석 칸 없음",
                fishing.fishing() && fishing.sell().size() == ShopCatalog.FISH.size() && ShopCatalog.FISH.size() == 18
                        && fishing.sell().stream().allMatch(e -> e.category() == 0)
                        && fishing.buy().size() == kr.servermod.shop.FishingCatalog.offers().size() && fishing.stones() == 0);
        report.check("상점 창 판매 목록엔 어류가 없음", ShopWindow.payload(fisher, ShopWindow.begin(fisher, true), true).sell().stream()
                .noneMatch(e -> e.item().equals(id(Items.COD))));
        int general = ShopWindow.begin(fisher, true);
        ShopWindow.handle(fisher, ShopActionPayload.sell(general, id(Items.COD), 1));
        boolean shopRefuses = count(fisher, Items.COD) == 10;
        fishShop = ShopWindow.begin(fisher, true, true);
        ShopWindow.handle(fisher, ShopActionPayload.sell(fishShop, id(Items.COD), 1));
        report.check("어류는 상점 창에선 안 팔리고 낚시꾼 창에선 팔림", shopRefuses && count(fisher, Items.COD) == 9);

        long fisherBefore = coins.getCoins(fisher.getUUID());
        ShopWindow.handle(fisher, ShopActionPayload.buy(fishShop, id(Items.FISHING_ROD), 1, "lure"));
        ItemStack rod = ItemStack.EMPTY;
        for (int i = 0; i < fisher.getInventory().getContainerSize(); i++) {
            if (fisher.getInventory().getItem(i).is(Items.FISHING_ROD)) {
                rod = fisher.getInventory().getItem(i);
            }
        }
        boolean lure = rod.getEnchantments().entrySet().stream()
                .anyMatch(e -> e.getKey().is(net.minecraft.world.item.enchantment.Enchantments.LURE) && e.getIntValue() == 1);
        report.check("미끼 I 낚싯대 — 마법부여가 붙어 오고 15,000잎", lure && coins.getCoins(fisher.getUUID()) == fisherBefore - 15_000);
        ShopWindow.handle(fisher, ShopActionPayload.buy(fishShop, id(Items.FISHING_ROD), 1, "luck"));
        ShopWindow.handle(fisher, ShopActionPayload.buy(fishShop, id(Items.FISHING_ROD), 16, ""));
        ShopWindow.handle(fisher, ShopActionPayload.buy(fishShop, id(Items.GLASS), 1, ""));
        report.check("잎이 모자라면(바다의 행운 I) · 여러 개 · 목록 밖은 거절", count(fisher, Items.FISHING_ROD) == 1
                && count(fisher, Items.GLASS) == 0);
        ShopWindow.handle(fisher, ShopActionPayload.buy(fishShop, id(Items.FISHING_ROD), 1, ""));
        report.check("그냥 낚싯대 1,000잎", count(fisher, Items.FISHING_ROD) == 2);

        return report.finish("전용 상점 창");
    }

    /**
     * /selftest shopopen — 접속한 진짜 플레이어(개발 클라이언트)에게 당근 300·대구 40·강화석 2·잎 100만을 주고 상점 창을 연다.
     * 클라이언트 미리보기 {@code shoplive} 가 이어서 눌러 보고 결과를 클라이언트 로그에 적는다(신호가 진짜로 오가는지).
     */
    static int openForPlayers(CommandSourceStack source, ShopManager shop, CoinManager coins) {

        Report report = new Report(source);

        for (ServerPlayer player : source.getServer().getPlayerList().getPlayers()) {

            if (player instanceof FakePlayer) {
                continue;
            }

            for (int left = 300; left > 0; left -= 64) {
                player.getInventory().add(new ItemStack(Items.CARROT, Math.min(64, left)));
            }
            player.getInventory().add(new ItemStack(Items.COD, 40));
            player.getInventory().add(new ItemStack(ModItems.ENCHANT_STONE, 2));
            coins.setCoins(player.getUUID(), 1_000_000);

            report.check(player.getName().getString() + " 에게 상점 창 열기(우리 모드 신호를 받음)", ShopWindow.open(player));
        }

        return report.finish("전용 상점 창 열기");
    }

    private static Identifier id(Item item) {
        return BuiltInRegistries.ITEM.getKey(item);
    }

    private static ShopWindowPayload.SellEntry sellEntry(ShopWindowPayload payload, Item item) {
        return payload.sell().stream().filter(e -> e.item().equals(id(item))).findFirst().orElseThrow();
    }

    private static ShopWindowPayload.BuyEntry buyEntry(ShopWindowPayload payload, Item item) {
        return payload.buy().stream().filter(e -> e.item().equals(id(item))).findFirst().orElseThrow();
    }

    private static boolean same(ShopWindowPayload a, ShopWindowPayload b) {

        if (a.session() != b.session() || a.open() != b.open() || a.shop() != b.shop() || a.coins() != b.coins()
                || a.stones() != b.stones() || !a.color().equals(b.color()) || !a.title().equals(b.title())
                || a.questDays() != b.questDays()
                || !a.colors().equals(b.colors()) || !a.titles().equals(b.titles()) || !a.buy().equals(b.buy())
                || a.sell().size() != b.sell().size()) {
            return false;
        }

        for (int i = 0; i < a.sell().size(); i++) {

            ShopWindowPayload.SellEntry x = a.sell().get(i);
            ShopWindowPayload.SellEntry y = b.sell().get(i);

            boolean equal = x.item().equals(y.item()) && x.category() == y.category() && x.base() == y.base()
                    && x.quota() == y.quota() && x.sold() == y.sold() && x.percent() == y.percent()
                    && x.unit() == y.unit() && x.held() == y.held() && x.ingredients().equals(y.ingredients())
                    && x.group().equals(y.group()) && Arrays.equals(x.quotes(), y.quotes())
                    && Arrays.equals(x.percentsAfter(), y.percentsAfter());

            if (!equal) {
                return false;
            }
        }

        return true;
    }
}
