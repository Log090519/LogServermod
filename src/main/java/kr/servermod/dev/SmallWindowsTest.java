package kr.servermod.dev;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import kr.servermod.coin.CoinManager;
import kr.servermod.consumable.ReturnScrollWindow;
import kr.servermod.dev.SelfTest.Bot;
import kr.servermod.dev.SelfTest.Report;
import kr.servermod.enchant.ModItems;
import kr.servermod.event.ChristmasTree;
import kr.servermod.event.TraderEvent;
import kr.servermod.event.TraderWindow;
import kr.servermod.event.TreeWindow;
import kr.servermod.npc.NpcPosition;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import static kr.servermod.dev.ShopTest.fresh;

/**
 * /selftest smallwindows — 귀환 주문서 · 떠돌이 상인 · 크리스마스 트리 창의 서버 쪽(10-12). 창 그리기는 클라이언트라
 * 미리보기({@code client/DevPreview} smallwindows)와 진짜 접속 시험({@code smalllive} + {@code /selftest smallopen})으로 본다.
 *
 * <p>가짜 플레이어에겐 새 창을 안 여는지, 귀환 주문서가 상자 창과 같은 함수로 귀환을 시작하는지(침대 없으면 안 함 · 지난 창
 * 무시 · 한 창에서 한 번), 상인이 없을 때의 창 내용, 트리 기부가 내 잎 · 내 기부 · 모두의 기부에 맞게 들어가는지와 멀리서 ·
 * 없는 단추 · 지난 창 · 닫은 뒤 거절, 신호를 쓰고 읽어도 같은지(상인은 바닐라 번역 글 조각째) 본다.
 */
final class SmallWindowsTest {

    private SmallWindowsTest() {
    }

    static int run(CommandSourceStack source, CoinManager coins, ChristmasTree tree, TraderEvent trader) {

        Report report = new Report(source);
        ServerLevel level = source.getServer().overworld();
        BlockPos spot = new BlockPos(5000, 101, 5320);
        level.getChunk(spot);

        Bot plain = fresh(level, coins, 0, spot);
        report.check("우리 모드 신호를 못 받는 플레이어에겐 새 창을 안 연다(셋 다 예전 상자 창으로)",
                !ReturnScrollWindow.open(plain) && !TraderWindow.open(plain, trader) && !TreeWindow.open(plain));

        // ---- 귀환 주문서 ----
        Bot walker = fresh(level, coins, 0, spot);
        walker.getInventory().add(new ItemStack(ModItems.RETURN_SCROLL, 2));
        int session = ReturnScrollWindow.begin(walker);
        ReturnScrollWindow.handle(walker, new ReturnScrollWindow.Action(session, ReturnScrollWindow.Action.BED));
        report.check("귀환 주문서: 침대가 없으면 침대를 골라도 귀환 안 함", !ReturnScrollWindow.casting(walker));

        session = ReturnScrollWindow.begin(walker);
        ReturnScrollWindow.handle(walker, new ReturnScrollWindow.Action(session - 1, ReturnScrollWindow.Action.SPAWN));
        report.check("지난 창 번호로 고르면 무시", !ReturnScrollWindow.casting(walker));
        ReturnScrollWindow.handle(walker, new ReturnScrollWindow.Action(session, ReturnScrollWindow.Action.SPAWN));
        report.check("스폰을 고르면 3초 귀환 시작(상자 창과 같은 함수)", ReturnScrollWindow.casting(walker));

        // 창에서 고를 때도 못 쓰는 곳인지 다시 본다(11-16 — 창을 열어 둔 채 대결장에 들어가 고르면 빠져나갔다)
        ServerLevel arena = source.getServer().getLevel(kr.servermod.pvp.PvpArena.KEY);
        Bot fighter = arena == null ? null : fresh(arena, coins, 0, BlockPos.containing(kr.servermod.pvp.PvpArena.ffaSpawn(0)));
        if (fighter != null) {
            fighter.getInventory().add(new ItemStack(ModItems.RETURN_SCROLL, 1));
            ReturnScrollWindow.handle(fighter, new ReturnScrollWindow.Action(ReturnScrollWindow.begin(fighter),
                    ReturnScrollWindow.Action.SPAWN));
        }
        report.check("대결장 월드에서 창으로 스폰을 골라도 귀환 안 함", fighter != null && !ReturnScrollWindow.casting(fighter));
        if (fighter != null) {
            ReturnScrollWindow.forget(fighter);
            fighter.discard();
        }

        ReturnScrollWindow.Payload scroll = new ReturnScrollWindow.Payload(7, true);
        ByteBuf scrollBuf = Unpooled.buffer();
        ReturnScrollWindow.Payload.CODEC.encode(scrollBuf, scroll);
        ReturnScrollWindow.Action pick = new ReturnScrollWindow.Action(7, ReturnScrollWindow.Action.BED);
        ByteBuf pickBuf = Unpooled.buffer();
        ReturnScrollWindow.Action.CODEC.encode(pickBuf, pick);
        report.check("귀환 주문서 신호를 쓰고 읽어도 같다", scroll.equals(ReturnScrollWindow.Payload.CODEC.decode(scrollBuf))
                && pick.equals(ReturnScrollWindow.Action.CODEC.decode(pickBuf)));
        ReturnScrollWindow.forget(walker);

        // ---- 떠돌이 상인 ----
        TraderWindow.Payload now = TraderWindow.payload(walker, trader);
        report.check("떠돌이 상인: 상인이 없으면 \"떠났어요\" 창, 있으면 그 부탁(" + now.title().getString() + ")",
                trader.active() == null ? !now.active() : now.active() && !now.title().getString().isEmpty());

        RegistryFriendlyByteBuf traderBuf = new RegistryFriendlyByteBuf(Unpooled.buffer(),
                source.getServer().registryAccess());
        TraderWindow.Payload sample = new TraderWindow.Payload(true,
                Component.translatable("advancements.adventure.kill_a_mob.title"),
                Component.translatable("advancements.adventure.kill_a_mob.description"),
                BuiltInRegistries.ITEM.getKey(Items.IRON_SWORD), 3_600_000L, 3, TraderWindow.Payload.TODO,
                TraderEvent.REWARD, 30);
        TraderWindow.Payload.CODEC.encode(traderBuf, sample);
        report.check("떠돌이 상인 신호를 쓰고 읽어도 같다(바닐라 번역 글 조각째)",
                sample.equals(TraderWindow.Payload.CODEC.decode(traderBuf)));

        // ---- 크리스마스 트리 ----
        Bot donor = fresh(level, coins, 100_000, spot);
        int treeSession = TreeWindow.begin(donor);
        TreeWindow.Payload before = TreeWindow.payload(donor, treeSession, true);
        report.check("트리 창 내용: 모두의 기부 " + before.total() + " · 내 잎 10만 · 내 기부 0",
                before.open() && before.coins() == 100_000 && before.mine() == 0 && before.total() == tree.total()
                        && before.donating() == tree.open());

        TreeWindow.handle(donor, new TreeWindow.Action(treeSession, TreeWindow.Action.DONATE, 1));
        TreeWindow.Payload after = TreeWindow.payload(donor, treeSession, false);
        report.check("10,000 잎 단추 → 내 기부 1만 · 내 잎 9만 · 모두의 기부 +1만(기부를 받는 동안)", !tree.open()
                || (after.mine() == 10_000 && after.coins() == 90_000 && after.total() == before.total() + 10_000));

        donor.setPos(spot.getX() + 50.5, spot.getY(), spot.getZ() + 0.5);
        TreeWindow.handle(donor, new TreeWindow.Action(treeSession, TreeWindow.Action.DONATE, 0));
        donor.setPos(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5);
        TreeWindow.handle(donor, new TreeWindow.Action(treeSession, TreeWindow.Action.DONATE, 7));
        report.check("연 자리에서 멀어지면 · 없는 단추는 거절", tree.donated(donor.getUUID()) == after.mine());

        int fresh = TreeWindow.begin(donor);
        TreeWindow.handle(donor, new TreeWindow.Action(treeSession, TreeWindow.Action.DONATE, 0));
        report.check("지난 창 번호로 누르면 무시", tree.donated(donor.getUUID()) == after.mine());
        TreeWindow.handle(donor, new TreeWindow.Action(fresh, TreeWindow.Action.CLOSE, 0));
        TreeWindow.handle(donor, new TreeWindow.Action(fresh, TreeWindow.Action.DONATE, 0));
        report.check("닫은 뒤에 누르면 무시", tree.donated(donor.getUUID()) == after.mine());

        TreeWindow.Payload treeSample = TreeWindow.payload(donor, fresh, true);
        ByteBuf treeBuf = Unpooled.buffer();
        TreeWindow.Payload.CODEC.encode(treeBuf, treeSample);
        TreeWindow.Action donate = new TreeWindow.Action(fresh, TreeWindow.Action.DONATE, 2);
        ByteBuf donateBuf = Unpooled.buffer();
        TreeWindow.Action.CODEC.encode(donateBuf, donate);
        report.check("트리 신호를 쓰고 읽어도 같다(창 내용 · 누름)", treeSample.equals(TreeWindow.Payload.CODEC.decode(treeBuf))
                && donate.equals(TreeWindow.Action.CODEC.decode(donateBuf)));
        TreeWindow.forget(donor);

        return report.finish("귀환 주문서 · 떠돌이 상인 · 트리 창");
    }

    /**
     * 진짜 접속 시험 {@code smalllive} 용 — 접속한 사람에게 잎 10만 · 귀환 주문서를 주고 트리 창을 연다. 8초 뒤 떠돌이 상인 창
     * (상인이 없으면 시험용으로 옆에 세웠다가 30초 뒤 돌려보낸다), 16초 뒤 귀환 주문서 창. 정품 인증 서버(진짜 서버)에서는
     * 하지 않는다 — 진짜 사람에게 잎을 주고 상인을 세우게 된다.
     */
    static int openForPlayers(CommandSourceStack source, CoinManager coins, TraderEvent trader) {

        Report report = new Report(source);
        MinecraftServer server = source.getServer();

        if (server.usesAuthentication()) {
            report.check("정품 인증 서버에서는 하지 않는다(진짜 사람에게 잎을 주므로)", false);
            return report.finish("작은 창 셋 열기");
        }

        for (ServerPlayer player : server.getPlayerList().getPlayers()) {

            if (player instanceof FakePlayer) {
                continue;
            }

            coins.addCoins(player.getUUID(), 100_000);
            player.getInventory().add(new ItemStack(ModItems.RETURN_SCROLL, 1));
            report.check(player.getName().getString() + " 에게 트리 창 열기(잎 10만)", TreeWindow.open(player));

            SelfTest.later(20 * 8, () -> {
                if (trader.active() == null && !trader.challenges().isEmpty()) {
                    trader.startAt(player.level(), new NpcPosition(player.getX() + 3, player.getY(), player.getZ(), 90f),
                            trader.challenges().getFirst());
                    SelfTest.later(20 * 30, trader::end);
                }
                TraderWindow.open(player, trader);
            });
            SelfTest.later(20 * 16, () -> ReturnScrollWindow.open(player));
        }

        return report.finish("작은 창 셋 열기");
    }
}
