package kr.servermod.dev;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import kr.servermod.coin.CoinManager;
import kr.servermod.dev.SelfTest.Bot;
import kr.servermod.dev.SelfTest.Report;
import kr.servermod.enchant.EnchantActionPayload;
import kr.servermod.enchant.EnchantManager;
import kr.servermod.enchant.EnchantWindow;
import kr.servermod.enchant.EnchantWindowPayload;
import kr.servermod.enchant.ModItems;
import kr.servermod.enchant.SpecialEnchant;
import kr.servermod.enchant.ToolCategory;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import static kr.servermod.dev.ShopTest.fresh;

/**
 * /selftest enchantwindow — 특별 마법 부여 창의 서버 쪽(10-11). 창 그리기는 클라이언트라 미리보기({@code client/DevPreview}
 * enchant)와 진짜 접속 시험({@code enchantlive} + {@code /selftest enchantopen})으로 본다.
 *
 * <p>가짜 플레이어에겐 새 창을 안 여는지, 창 내용(도구 종류·레벨·강화석 둘·다음에 쓸 것·지금 붙은 힘)이 맞는지, 물음표 책을
 * 누르면 특별 인챈트가 붙고 가공된 강화석부터 하나·레벨 10을 쓰는지, 그리고 받지 말아야 할 것 — 멀리서·레벨 부족·지난 창·
 * 닫은 뒤 — 을 거절하는지, 신호를 쓰고 읽어도 같은지 본다.
 */
final class EnchantWindowTest {

    private EnchantWindowTest() {
    }

    static int run(CommandSourceStack source, CoinManager coins) {

        Report report = new Report(source);
        ServerLevel level = source.getServer().overworld();
        BlockPos spot = new BlockPos(5000, 101, 5240);
        level.getChunk(spot);

        Bot plain = fresh(level, coins, 0, spot);
        report.check("우리 모드 신호를 못 받는 플레이어에겐 새 창을 안 연다(마법부여대는 예전 상자 창으로)",
                !EnchantWindow.open(plain));

        // ---- 빈손 ----
        Bot smith = fresh(level, coins, 0, spot);
        int session = EnchantWindow.begin(smith);
        EnchantWindowPayload empty = EnchantWindow.payload(smith, session, true, EnchantWindowPayload.NO_RESULT);
        report.check("빈손: 도구 없음 · 강화석 0 · 레벨 0 · 드는 레벨 " + empty.cost(), empty.open() && empty.category() == -1
                && empty.raw() == 0 && empty.processed() == 0 && empty.nextStone() == 0 && empty.levels() == 0
                && empty.cost() == EnchantManager.LEVEL_COST && empty.current().isEmpty());

        // ---- 곡괭이 · 레벨 30 · 가공 1 + 강화석 2 ----
        smith.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.DIAMOND_PICKAXE));
        smith.giveExperienceLevels(30);
        smith.getInventory().add(new ItemStack(ModItems.PROCESSED_ENCHANT_STONE, 1));
        smith.getInventory().add(new ItemStack(ModItems.ENCHANT_STONE, 2));
        EnchantWindowPayload ready = EnchantWindow.payload(smith, session, false, EnchantWindowPayload.NO_RESULT);
        report.check("곡괭이 · 레벨 30 · 강화석 2 + 가공된 강화석 1(다음엔 가공된 것)",
                ready.category() == ToolCategory.PICKAXE.ordinal() && ready.levels() == 30 && ready.raw() == 2
                        && ready.processed() == 1 && ready.nextStone() == 2);

        EnchantWindow.handle(smith, new EnchantActionPayload(session, EnchantActionPayload.ATTEMPT));
        EnchantWindowPayload after = EnchantWindow.payload(smith, session, false, EnchantWindowPayload.NO_RESULT);
        SpecialEnchant got = SpecialEnchant.byId(after.current());
        report.check("물음표 책 → 특별 인챈트(" + (got == null ? "없음" : got.displayName() + " " + after.currentLevel())
                        + ")가 붙고 가공된 강화석 1 · 레벨 10을 씀",
                got != null && (got.category() == ToolCategory.PICKAXE || got == SpecialEnchant.MENDING)
                        && after.currentLevel() >= 1 && after.levels() == 20 && after.processed() == 0 && after.raw() == 2);

        // ---- 거절 ----
        smith.setPos(spot.getX() + 50.5, spot.getY(), spot.getZ() + 0.5);
        EnchantWindow.handle(smith, new EnchantActionPayload(session, EnchantActionPayload.ATTEMPT));
        report.check("연 자리에서 멀어지면 거절", smith.experienceLevel == 20 && count(smith) == 2);
        smith.setPos(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5);

        smith.giveExperienceLevels(5 - smith.experienceLevel);
        EnchantWindow.handle(smith, new EnchantActionPayload(session, EnchantActionPayload.ATTEMPT));
        report.check("레벨이 모자라면 그대로(레벨 5 · 강화석 2)", smith.experienceLevel == 5 && count(smith) == 2);
        smith.giveExperienceLevels(25);

        int fresh = EnchantWindow.begin(smith);
        EnchantWindow.handle(smith, new EnchantActionPayload(session, EnchantActionPayload.ATTEMPT));
        report.check("지난 창 번호로 누르면 무시", smith.experienceLevel == 30 && count(smith) == 2);
        EnchantWindow.handle(smith, new EnchantActionPayload(fresh, EnchantActionPayload.CLOSE));
        EnchantWindow.handle(smith, new EnchantActionPayload(fresh, EnchantActionPayload.ATTEMPT));
        report.check("닫은 뒤에 누르면 무시", smith.experienceLevel == 30 && count(smith) == 2);

        // ---- 신호를 쓰고 읽어도 같다 ----
        EnchantWindowPayload sample = EnchantWindow.payload(smith, fresh, true, 1);
        ByteBuf buf = Unpooled.buffer();
        EnchantWindowPayload.CODEC.encode(buf, sample);
        EnchantActionPayload action = new EnchantActionPayload(fresh, EnchantActionPayload.ATTEMPT);
        ByteBuf actionBuf = Unpooled.buffer();
        EnchantActionPayload.CODEC.encode(actionBuf, action);
        report.check("신호를 쓰고 읽어도 같다(창 내용 · 누름)", sample.equals(EnchantWindowPayload.CODEC.decode(buf))
                && action.equals(EnchantActionPayload.CODEC.decode(actionBuf)));

        EnchantWindow.forget(smith);

        // ---- 가방의 도구 고르기(11-16) — 주 손(0번 칸)은 강화석, 검은 4번 · 괭이는 20번 칸 ----
        Bot picker = fresh(level, coins, 0, spot);
        picker.giveExperienceLevels(30);
        picker.getInventory().setItem(0, new ItemStack(ModItems.ENCHANT_STONE, 2));
        picker.getInventory().setItem(4, new ItemStack(Items.DIAMOND_SWORD));
        picker.getInventory().setItem(20, new ItemStack(Items.IRON_HOE));
        int pick = EnchantWindow.begin(picker);
        EnchantWindowPayload first = EnchantWindow.payload(picker, pick, true, EnchantWindowPayload.NO_RESULT);
        report.check("주 손이 도구가 아니면 가방의 첫 도구(4번 칸 검)가 골라짐 · 도구 칸 " + first.tools(),
                first.slot() == 4 && first.category() == ToolCategory.SWORD.ordinal()
                        && first.tools().equals(java.util.List.of(4, 20)) && !first.station());

        EnchantWindow.handle(picker, new EnchantActionPayload(pick, EnchantActionPayload.SELECT, 20));
        EnchantWindowPayload hoe = EnchantWindow.payload(picker, pick, false, EnchantWindowPayload.NO_RESULT);
        EnchantWindow.handle(picker, new EnchantActionPayload(pick, EnchantActionPayload.SELECT, 999));
        EnchantWindow.handle(picker, new EnchantActionPayload(pick, EnchantActionPayload.SELECT, -1));
        EnchantWindowPayload still = EnchantWindow.payload(picker, pick, false, EnchantWindowPayload.NO_RESULT);
        report.check("20번 칸을 고르면 괭이 · 없는 칸(999 · -1)은 무시",
                hoe.slot() == 20 && hoe.category() == ToolCategory.HOE.ordinal() && still.slot() == 20);

        EnchantWindow.handle(picker, new EnchantActionPayload(pick, EnchantActionPayload.ATTEMPT));
        EnchantWindowPayload onHoe = EnchantWindow.payload(picker, pick, false, EnchantWindowPayload.NO_RESULT);
        // 탭으로 연 창이 아니면 돌아갈 곳이 없다 — 창은 그대로
        EnchantWindow.handle(picker, new EnchantActionPayload(pick, EnchantActionPayload.BACK));
        EnchantWindow.handle(picker, new EnchantActionPayload(pick, EnchantActionPayload.SELECT, 4));
        EnchantWindowPayload onSword = EnchantWindow.payload(picker, pick, false, EnchantWindowPayload.NO_RESULT);
        report.check("부여는 고른 괭이에만(검은 그대로) · 강화석 1 · 레벨 10을 씀 · 탭 없이 연 창은 '돌아가기'를 무시",
                !onHoe.current().isEmpty() && onSword.slot() == 4 && onSword.current().isEmpty()
                        && count(picker) == 1 && picker.experienceLevel == 20);
        EnchantWindow.forget(picker);

        // ---- 옆 탭(11-16) — 바닐라 창이 열려 있을 때만, 칸에 둔 것은 가방으로 ----
        BlockPos table = spot.offset(2, 0, 0);
        var before = level.getBlockState(table);
        level.setBlockAndUpdate(table, net.minecraft.world.level.block.Blocks.ENCHANTING_TABLE.defaultBlockState());
        Bot tabber = fresh(level, coins, 0, spot);
        tabber.getInventory().setItem(0, new ItemStack(Items.DIAMOND_SWORD));

        kr.servermod.gui.StationTabs.handle(tabber,
                new kr.servermod.gui.StationTabPayload(kr.servermod.gui.StationTabPayload.ENCHANT));
        kr.servermod.gui.StationTabs.note(tabber, table, false);
        kr.servermod.gui.StationTabs.handle(tabber,
                new kr.servermod.gui.StationTabPayload(kr.servermod.gui.StationTabPayload.ENCHANT));
        boolean closedOnly = tabber.containerMenu == tabber.inventoryMenu;

        boolean back = kr.servermod.gui.StationTabs.back(tabber);
        boolean vanilla = tabber.containerMenu instanceof net.minecraft.world.inventory.EnchantmentMenu;
        // 모루 탭 신호는 마법부여대 창에서 안 통한다
        kr.servermod.gui.StationTabs.handle(tabber,
                new kr.servermod.gui.StationTabPayload(kr.servermod.gui.StationTabPayload.REINFORCE));
        boolean wrongKind = tabber.containerMenu instanceof net.minecraft.world.inventory.EnchantmentMenu;
        if (vanilla) {
            tabber.containerMenu.getSlot(0).set(tabber.getInventory().removeItemNoUpdate(0));
        }
        boolean moved = SelfTest.count(tabber, Items.DIAMOND_SWORD) == 0;
        kr.servermod.gui.StationTabs.handle(tabber,
                new kr.servermod.gui.StationTabPayload(kr.servermod.gui.StationTabPayload.ENCHANT));
        report.check("옆 탭: 바닐라 창이 없으면 아무 일 없음 · 마법부여대 창에서 누르면 창이 닫히고 칸의 검이 가방으로 · 모루 탭 신호는 무시",
                closedOnly && back && vanilla && wrongKind && moved
                        && tabber.containerMenu == tabber.inventoryMenu && SelfTest.count(tabber, Items.DIAMOND_SWORD) == 1);

        tabber.setPos(spot.getX() + 30.5, spot.getY(), spot.getZ() + 0.5);
        boolean farBack = kr.servermod.gui.StationTabs.back(tabber);
        tabber.setPos(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5);
        level.setBlockAndUpdate(table, before);
        boolean goneBack = kr.servermod.gui.StationTabs.back(tabber);
        report.check("돌아가기: 멀리서 · 마법부여대가 없어졌으면 안 열림", !farBack && !goneBack
                && tabber.containerMenu == tabber.inventoryMenu);
        kr.servermod.gui.StationTabs.forget(tabber);

        return report.finish("특별 마법 부여 창");
    }

    /**
     * 진짜 접속 시험 {@code enchantlive} 용 — 접속한 사람에게 다이아몬드 검 · 보조 손에 가공된 강화석 2 · 레벨 30을 주고
     * 특별 마법 부여 창을 연다. 클라이언트가 물음표 책을 눌러 본다.
     */
    static int openForPlayers(CommandSourceStack source) {

        Report report = new Report(source);

        for (ServerPlayer player : source.getServer().getPlayerList().getPlayers()) {

            if (player instanceof FakePlayer) {
                continue;
            }

            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.DIAMOND_SWORD));
            player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(ModItems.PROCESSED_ENCHANT_STONE, 2));
            player.giveExperienceLevels(30 - player.experienceLevel);
            report.check(player.getName().getString() + " 에게 특별 마법 부여 창 열기(우리 모드 신호를 받음)",
                    EnchantWindow.open(player));
        }

        return report.finish("특별 마법 부여 창 열기");
    }

    /**
     * 진짜 접속 시험 {@code tablive} 용(11-17) — 접속한 사람에게 날카로움 V 검 · 효율 V 곡괭이 · 강화석 · 망치 · 레벨을 주고, 옆에
     * 마법부여대를 놓아 바닐라 창을 연다. 12초 뒤엔 모루를 놓고 모루 창을 연다. 40초 뒤 두 블록을 되돌린다.
     */
    static int tabsForPlayers(CommandSourceStack source) {

        Report report = new Report(source);

        for (ServerPlayer player : source.getServer().getPlayerList().getPlayers()) {

            if (player instanceof FakePlayer) {
                continue;
            }

            ServerLevel level = player.level();
            var enchantments = level.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT);
            ItemStack sword = new ItemStack(Items.DIAMOND_SWORD);
            sword.enchant(enchantments.getOrThrow(net.minecraft.world.item.enchantment.Enchantments.SHARPNESS), 5);
            ItemStack pickaxe = new ItemStack(Items.DIAMOND_PICKAXE);
            pickaxe.enchant(enchantments.getOrThrow(net.minecraft.world.item.enchantment.Enchantments.EFFICIENCY), 5);
            pickaxe.enchant(enchantments.getOrThrow(net.minecraft.world.item.enchantment.Enchantments.UNBREAKING), 3);

            player.getInventory().clearContent();
            player.getInventory().setItem(0, sword);
            player.getInventory().setItem(1, pickaxe);
            player.getInventory().setItem(2, new ItemStack(ModItems.ENCHANT_STONE, 3));
            player.getInventory().setItem(3, new ItemStack(ModItems.REINFORCE_HAMMER, 16));
            player.getInventory().setItem(9, new ItemStack(Items.IRON_AXE));
            player.getInventory().setSelectedSlot(0);
            player.giveExperienceLevels(100 - player.experienceLevel);

            BlockPos table = player.blockPosition().offset(2, 0, 0);
            // 모루는 받침이 없으면 떨어진다 — 마법부여대 위에 놓는다
            BlockPos anvil = table.above();
            var tableBefore = level.getBlockState(table);
            var anvilBefore = level.getBlockState(anvil);

            level.setBlockAndUpdate(table, net.minecraft.world.level.block.Blocks.ENCHANTING_TABLE.defaultBlockState());
            kr.servermod.gui.StationTabs.note(player, table, false);
            report.check(player.getName().getString() + " 에게 마법부여대 창 열기",
                    player.openMenu(level.getBlockState(table).getMenuProvider(level, table)).isPresent());

            SelfTest.later(20 * 12, () -> {
                level.setBlockAndUpdate(anvil, net.minecraft.world.level.block.Blocks.ANVIL.defaultBlockState());
                kr.servermod.gui.StationTabs.note(player, anvil, true);
                player.openMenu(level.getBlockState(anvil).getMenuProvider(level, anvil));
            });
            SelfTest.later(20 * 40, () -> {
                level.setBlockAndUpdate(table, tableBefore);
                level.setBlockAndUpdate(anvil, anvilBefore);
            });
        }

        return report.finish("옆 탭 열기");
    }

    /**
     * 사람이 직접 옆 탭을 눌러 보게(11-17 사용자 "띄워 줘") — {@link #tabsForPlayers} 와 같은 물건을 주고, 마법부여대(2칸 동쪽) ·
     * 모루(2칸 동쪽 · 2칸 남쪽)를 돌 받침 위에 놓는다. 창은 안 열고 블록도 안 되돌린다(개발 월드).
     */
    static int tabStage(CommandSourceStack source) {

        Report report = new Report(source);

        for (ServerPlayer player : source.getServer().getPlayerList().getPlayers()) {

            if (player instanceof FakePlayer) {
                continue;
            }

            ServerLevel level = player.level();
            var enchantments = level.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT);
            ItemStack sword = new ItemStack(Items.DIAMOND_SWORD);
            sword.enchant(enchantments.getOrThrow(net.minecraft.world.item.enchantment.Enchantments.SHARPNESS), 5);
            ItemStack pickaxe = new ItemStack(Items.DIAMOND_PICKAXE);
            pickaxe.enchant(enchantments.getOrThrow(net.minecraft.world.item.enchantment.Enchantments.EFFICIENCY), 5);
            pickaxe.enchant(enchantments.getOrThrow(net.minecraft.world.item.enchantment.Enchantments.UNBREAKING), 3);

            player.getInventory().clearContent();
            player.getInventory().setItem(0, sword);
            player.getInventory().setItem(1, pickaxe);
            player.getInventory().setItem(2, new ItemStack(ModItems.ENCHANT_STONE, 16));
            player.getInventory().setItem(3, new ItemStack(ModItems.PROCESSED_ENCHANT_STONE, 16));
            player.getInventory().setItem(4, new ItemStack(ModItems.REINFORCE_HAMMER, 16));
            player.getInventory().setItem(5, new ItemStack(Items.LAPIS_LAZULI, 64));
            player.getInventory().setItem(9, new ItemStack(Items.IRON_AXE));
            player.getInventory().setItem(10, new ItemStack(Items.DIAMOND_CHESTPLATE));
            player.getInventory().setSelectedSlot(0);
            player.giveExperienceLevels(100 - player.experienceLevel);

            BlockPos table = player.blockPosition().offset(2, 0, 0);
            BlockPos anvil = table.offset(0, 0, 2);
            for (BlockPos pos : new BlockPos[]{table, anvil}) {
                level.setBlockAndUpdate(pos.below(), net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
                level.setBlockAndUpdate(pos.above(), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
            }
            level.setBlockAndUpdate(table, net.minecraft.world.level.block.Blocks.ENCHANTING_TABLE.defaultBlockState());
            level.setBlockAndUpdate(anvil, net.minecraft.world.level.block.Blocks.ANVIL.defaultBlockState());
            report.check(player.getName().getString() + " 옆에 마법부여대 · 모루 놓기",
                    level.getBlockState(table).is(net.minecraft.world.level.block.Blocks.ENCHANTING_TABLE)
                            && level.getBlockState(anvil).is(net.minecraft.world.level.block.Blocks.ANVIL));
        }

        return report.finish("옆 탭 둘러보기 차리기");
    }

    private static int count(Bot bot) {
        return SelfTest.count(bot, ModItems.ENCHANT_STONE) + SelfTest.count(bot, ModItems.PROCESSED_ENCHANT_STONE);
    }
}
