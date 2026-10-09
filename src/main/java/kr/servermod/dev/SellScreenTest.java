package kr.servermod.dev;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import kr.servermod.coin.CoinManager;
import kr.servermod.dev.SelfTest.Bot;
import kr.servermod.dev.SelfTest.Report;
import kr.servermod.shop.SellActionPayload;
import kr.servermod.shop.SellScreen;
import kr.servermod.shop.SellScreenPayload;
import kr.servermod.shop.ShopCatalog;
import kr.servermod.shop.ShopGui;
import kr.servermod.shop.ShopManager;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.Arrays;

import static kr.servermod.dev.SelfTest.click;
import static kr.servermod.dev.SelfTest.count;
import static kr.servermod.dev.SelfTest.shown;
import static kr.servermod.dev.ShopTest.fresh;

/**
 * /selftest sellscreen — 전용 판매 창의 서버 쪽(10-09). 창 그리기는 클라이언트라 미리보기({@code client/DevPreview} shop)로 본다.
 *
 * <p>가짜 플레이어는 우리 모드 신호를 못 받아서 상점 판매가 예전 상자 창으로 가는지부터 보고, 창 내용(값·가진 수·수량별
 * 받을 잎)이 상점 계산과 같은지, 신호를 쓰고 읽어도 같은지, 16개·전부 팔기, 그리고 서버가 받지 말아야 할 것 —
 * 지난 창 번호·단추에 없는 수량·판매 목록 밖·가진 것보다 많이·창을 연 자리에서 멀리·닫은 뒤 — 을 거절하는지,
 * "상점 처음으로"가 첫 화면을 여는지 본다.
 */
final class SellScreenTest {

    private static final int MAIN_SELL = 13;
    private static final int SELL_CROPS = 3;

    private SellScreenTest() {
    }

    static int run(CommandSourceStack source, ShopManager shop, CoinManager coins) {

        Report report = new Report(source);
        ServerLevel level = source.getServer().overworld();
        BlockPos spot = new BlockPos(5000, 101, 5080);
        level.getChunk(spot);

        // ---- 우리 모드가 없으면 예전 상자 창 ----
        Bot plain = fresh(level, coins, 0, spot);
        ShopGui.open(plain, shop);
        click(plain, MAIN_SELL);
        report.check("우리 모드 신호를 못 받는 플레이어는 판매가 예전 상자 창(\"" + shown(plain, SELL_CROPS) + "\")",
                shown(plain, SELL_CROPS).equals("농작물"));
        plain.closeContainer();

        // ---- 창 내용 ----
        Bot bot = fresh(level, coins, 1_000, spot);
        bot.getInventory().add(new ItemStack(Items.CARROT, 100));
        int session = SellScreen.begin(bot);
        SellScreenPayload payload = SellScreen.payload(bot, shop, session, true);

        long sellable = ShopCatalog.SELLABLE.stream().filter(item -> shop.basePrice(item) > 0).count();
        report.check("창 내용: 판매 품목 전부(" + payload.entries().size() + " / " + sellable + "개) · 잎 "
                + payload.coins(), payload.entries().size() == sellable && payload.coins() == 1_000);

        SellScreenPayload.Entry carrot = entry(payload, Items.CARROT);
        report.check("당근 줄: 농작물 칸 · 값 " + carrot.base() + " · 가진 수 " + carrot.held() + " · 시세 "
                        + carrot.percent() + "%",
                carrot.category() == 1 && carrot.base() == shop.basePrice(Items.CARROT) && carrot.held() == 100
                        && carrot.percent() == 100 && carrot.unit() == shop.unitPrice(bot, Items.CARROT));

        long[] expected = {shop.quote(bot, Items.CARROT, 1), shop.quote(bot, Items.CARROT, 16),
                shop.quote(bot, Items.CARROT, 64), shop.quote(bot, Items.CARROT, 100)};
        report.check("당근 수량 단추별 받을 잎 = 상점 계산 " + Arrays.toString(carrot.quotes()),
                Arrays.equals(carrot.quotes(), expected));

        SellScreenPayload.Entry stew = entry(payload, ShopCatalog.MEALS_ICON);
        report.check("요리 줄엔 재료 안내(\"" + stew.ingredients() + "\"), 어류엔 묶음 이름(\""
                        + entry(payload, Items.COD).group() + "\")",
                !stew.ingredients().isEmpty() && entry(payload, Items.COD).group().equals("어류"));

        // ---- 신호를 쓰고 읽어도 같다 ----
        ByteBuf buf = Unpooled.buffer();
        SellScreenPayload.CODEC.encode(buf, payload);
        int bytes = buf.readableBytes();
        SellScreenPayload back = SellScreenPayload.CODEC.decode(buf);
        report.check("창 내용 신호 쓰고 읽기(" + bytes + "바이트) — 남는 바이트 없이 같은 값",
                buf.readableBytes() == 0 && same(payload, back));

        ByteBuf actionBuf = Unpooled.buffer();
        SellActionPayload action = SellActionPayload.sell(session, id(Items.CARROT), SellActionPayload.ALL);
        SellActionPayload.CODEC.encode(actionBuf, action);
        report.check("누름 신호 쓰고 읽기", SellActionPayload.CODEC.decode(actionBuf).equals(action));

        // ---- 팔기 ----
        long before = coins.getCoins(bot.getUUID());
        long quote16 = shop.quote(bot, Items.CARROT, 16);
        SellScreen.handle(bot, shop, SellActionPayload.sell(session, id(Items.CARROT), 16));
        report.check("16개 팔기: 당근 100 → " + count(bot, Items.CARROT) + " · 잎 +" + (coins.getCoins(bot.getUUID()) - before)
                        + "(창에 보인 값 " + quote16 + ")",
                count(bot, Items.CARROT) == 84 && coins.getCoins(bot.getUUID()) == before + quote16);

        before = coins.getCoins(bot.getUUID());
        long quoteAll = SellScreen.payload(bot, shop, session, false).entries().stream()
                .filter(e -> e.item().equals(id(Items.CARROT))).findFirst().orElseThrow().quotes()[3];
        SellScreen.handle(bot, shop, SellActionPayload.sell(session, id(Items.CARROT), SellActionPayload.ALL));
        report.check("전부 팔기: 남은 84개 다 · 잎 +" + (coins.getCoins(bot.getUUID()) - before) + "(창에 보인 값 "
                        + quoteAll + ")",
                count(bot, Items.CARROT) == 0 && coins.getCoins(bot.getUUID()) == before + quoteAll);

        SellScreenPayload after = SellScreen.payload(bot, shop, session, false);
        report.check("판 뒤 창 내용: 당근 가진 수 0 · 오늘 판 수 " + entry(after, Items.CARROT).sold(),
                entry(after, Items.CARROT).held() == 0 && entry(after, Items.CARROT).sold() == 100);

        // ---- 받지 말아야 할 것 ----
        bot.getInventory().add(new ItemStack(Items.CARROT, 10));
        bot.getInventory().add(new ItemStack(Items.DIRT, 5));
        long held = coins.getCoins(bot.getUUID());

        SellScreen.handle(bot, shop, SellActionPayload.sell(session - 1, id(Items.CARROT), 1));
        boolean stale = count(bot, Items.CARROT) == 10;
        SellScreen.handle(bot, shop, SellActionPayload.sell(session, id(Items.CARROT), 10));
        boolean oddAmount = count(bot, Items.CARROT) == 10;
        SellScreen.handle(bot, shop, SellActionPayload.sell(session, id(Items.DIRT), 1));
        boolean notSold = count(bot, Items.DIRT) == 5;
        SellScreen.handle(bot, shop, SellActionPayload.sell(session, id(Items.CARROT), 16));
        boolean tooMany = count(bot, Items.CARROT) == 10;
        report.check("거절: 지난 창 번호 · 단추에 없는 수량(10) · 판매 목록 밖(흙) · 가진 것보다 많이(16 > 10)",
                stale && oddAmount && notSold && tooMany && coins.getCoins(bot.getUUID()) == held);

        bot.setPos(spot.getX() + 12.5, spot.getY(), spot.getZ() + 0.5);
        SellScreen.handle(bot, shop, SellActionPayload.sell(session, id(Items.CARROT), 1));
        boolean far = count(bot, Items.CARROT) == 10;
        bot.setPos(spot.getX() + 3.5, spot.getY(), spot.getZ() + 0.5);
        SellScreen.handle(bot, shop, SellActionPayload.sell(session, id(Items.CARROT), 1));
        boolean near = count(bot, Items.CARROT) == 9;
        report.check("창을 연 자리에서 12블록 떨어지면 못 팔고, 3블록이면 팔림", far && near);

        SellScreen.handle(bot, shop, SellActionPayload.close(session));
        SellScreen.handle(bot, shop, SellActionPayload.sell(session, id(Items.CARROT), 1));
        report.check("창을 닫은 뒤의 판매 신호는 무시", count(bot, Items.CARROT) == 9);

        // ---- 상점 처음으로 ----
        int again = SellScreen.begin(bot);
        report.check("창을 다시 열면 새 창 번호(" + session + " → " + again + ")", again != session);
        SellScreen.handle(bot, shop, SellActionPayload.back(again));
        boolean main = shown(bot, MAIN_SELL).equals("판매");
        SellScreen.handle(bot, shop, SellActionPayload.sell(again, id(Items.CARROT), 1));
        report.check("\"상점 처음으로\" → 상점 첫 화면이 열리고, 그 창 번호로는 더 못 팖",
                main && count(bot, Items.CARROT) == 9);
        bot.closeContainer();

        return report.finish("전용 판매 창");
    }

    /**
     * /selftest sellopen — 접속한 진짜 플레이어(개발 클라이언트)에게 당근 300·대구 40을 주고 판매 창을 연다.
     * 클라이언트 미리보기 {@code shoplive} 가 이어서 눌러 보고 결과를 클라이언트 로그에 적는다(신호가 진짜로 오가는지).
     */
    static int openForPlayers(CommandSourceStack source, ShopManager shop) {

        Report report = new Report(source);

        for (ServerPlayer player : source.getServer().getPlayerList().getPlayers()) {

            if (player instanceof FakePlayer) {
                continue;
            }

            for (int left = 300; left > 0; left -= 64) {
                player.getInventory().add(new ItemStack(Items.CARROT, Math.min(64, left)));
            }
            player.getInventory().add(new ItemStack(Items.COD, 40));

            report.check(player.getName().getString() + " 에게 판매 창 열기(우리 모드 신호를 받음)",
                    SellScreen.open(player, shop));
        }

        return report.finish("전용 판매 창 열기");
    }

    private static Identifier id(Item item) {
        return BuiltInRegistries.ITEM.getKey(item);
    }

    private static SellScreenPayload.Entry entry(SellScreenPayload payload, Item item) {
        return payload.entries().stream().filter(e -> e.item().equals(id(item))).findFirst().orElseThrow();
    }

    private static boolean same(SellScreenPayload a, SellScreenPayload b) {

        if (a.session() != b.session() || a.open() != b.open() || a.coins() != b.coins()
                || a.entries().size() != b.entries().size()) {
            return false;
        }

        for (int i = 0; i < a.entries().size(); i++) {

            SellScreenPayload.Entry x = a.entries().get(i);
            SellScreenPayload.Entry y = b.entries().get(i);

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
