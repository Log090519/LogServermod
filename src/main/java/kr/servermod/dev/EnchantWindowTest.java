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

    private static int count(Bot bot) {
        return SelfTest.count(bot, ModItems.ENCHANT_STONE) + SelfTest.count(bot, ModItems.PROCESSED_ENCHANT_STONE);
    }
}
