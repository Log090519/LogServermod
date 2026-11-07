package kr.servermod.dev;

import kr.servermod.coin.CoinManager;
import kr.servermod.dev.SelfTest.Bot;
import kr.servermod.dev.SelfTest.Report;
import kr.servermod.enchant.EnchantManager;
import kr.servermod.enchant.ModItems;
import kr.servermod.enchant.SpecialEnchant;
import kr.servermod.enchant.SpecialEnchants;
import kr.servermod.enchant.ToolCategory;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import static kr.servermod.dev.ShopTest.fresh;

/**
 * /selftest enchantodds — 특별 마법 부여 확률을 실제로 수천 번 붙여 재 본다(10-22 "테스트를 최대한 엄격하게"). 튜토리얼에 내건
 * 값: 강화석 I 80 · II 17 · III 3%, 가공된 강화석 65 · 30 · 5%, 수선 4% · 10%. 곡괭이엔 곡괭이 힘 셋(+수선)만, 셋이 고르게.
 *
 * <p>허용 폭은 이항분포 표준편차의 4배 — 맞는 코드가 우연히 떨어질 확률은 만에 하나도 안 되고, 확률을 몇 %p 만 바꿔도 걸린다.
 */
final class EnchantOddsTest {

    private static final int N = 4000;

    private EnchantOddsTest() {
    }

    static int run(CommandSourceStack source, EnchantManager enchanting, CoinManager coins) {

        Report report = new Report(source);
        ServerLevel level = source.getServer().overworld();
        Bot bot = fresh(level, coins, 0, new BlockPos(5000, 101, 5400));
        SpecialEnchants enchants = enchanting.enchants();

        Odds raw = roll(bot, enchanting, enchants, ModItems.ENCHANT_STONE);
        Odds processed = roll(bot, enchanting, enchants, ModItems.PROCESSED_ENCHANT_STONE);

        report.check("강화석 " + N + "번: 다 붙음(" + raw.success + ") · 곡괭이 힘(+수선)만(" + raw.wrong + "번 어긋남)",
                raw.success == N && raw.wrong == 0);
        report.check("강화석 수선 " + pct(raw.mending, N) + " (4% ± " + pct(tol(0.04, N), 1) + ")", near(raw.mending, N, 0.04));
        int rawRest = N - raw.mending;
        report.check("강화석 레벨 I " + pct(raw.levels[1], rawRest) + " · II " + pct(raw.levels[2], rawRest) + " · III "
                        + pct(raw.levels[3], rawRest) + " (80 · 17 · 3%)",
                near(raw.levels[1], rawRest, 0.80) && near(raw.levels[2], rawRest, 0.17) && near(raw.levels[3], rawRest, 0.03));

        report.check("가공된 강화석 " + N + "번: 다 붙음(" + processed.success + ") · 곡괭이 힘(+수선)만(" + processed.wrong + "번 어긋남)",
                processed.success == N && processed.wrong == 0);
        report.check("가공된 강화석 수선 " + pct(processed.mending, N) + " (10%)", near(processed.mending, N, 0.10));
        int procRest = N - processed.mending;
        report.check("가공된 강화석 레벨 I " + pct(processed.levels[1], procRest) + " · II " + pct(processed.levels[2], procRest)
                        + " · III " + pct(processed.levels[3], procRest) + " (65 · 30 · 5%)",
                near(processed.levels[1], procRest, 0.65) && near(processed.levels[2], procRest, 0.30)
                        && near(processed.levels[3], procRest, 0.05));

        List<SpecialEnchant> pickaxe = SpecialEnchant.forCategory(ToolCategory.PICKAXE);
        StringBuilder spread = new StringBuilder();
        boolean even = true;
        for (SpecialEnchant each : pickaxe) {
            int got = raw.kinds.getOrDefault(each, 0) + processed.kinds.getOrDefault(each, 0);
            int rest = rawRest + procRest;
            spread.append(each.displayName()).append(' ').append(pct(got, rest)).append(' ');
            even &= near(got, rest, 1.0 / pickaxe.size());
        }
        report.check("곡괭이 힘 셋이 고르게(각 33%) — " + spread.toString().strip(), pickaxe.size() == 3 && even);

        report.check("레벨이 늘 1~3, 수선은 늘 I", raw.levels[0] == 0 && processed.levels[0] == 0 && raw.badLevel == 0
                && processed.badLevel == 0);

        return report.finish("특별 마법 부여 확률");
    }

    private static final class Odds {
        int success;
        int wrong;
        int mending;
        int badLevel;
        final int[] levels = new int[4];
        final Map<SpecialEnchant, Integer> kinds = new EnumMap<>(SpecialEnchant.class);
    }

    private static Odds roll(Bot bot, EnchantManager enchanting, SpecialEnchants enchants, Item stone) {

        Odds odds = new Odds();
        List<SpecialEnchant> allowed = SpecialEnchant.forCategory(ToolCategory.PICKAXE);
        ItemStack tool = new ItemStack(Items.IRON_PICKAXE);
        bot.setItemInHand(InteractionHand.MAIN_HAND, tool);

        for (int i = 0; i < N; i++) {
            if (bot.getOffhandItem().isEmpty() || !bot.getOffhandItem().is(stone)) {
                bot.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(stone, 64));
            }
            bot.experienceLevel = 1_000;
            if (enchanting.attempt(bot) != EnchantManager.EnchantResult.SUCCESS) {
                continue;
            }
            odds.success++;
            SpecialEnchant got = enchants.current(bot.getMainHandItem());
            int lv = got == null ? 0 : enchants.level(bot.getMainHandItem(), got);
            if (got == SpecialEnchant.MENDING) {
                odds.mending++;
                if (lv != 1) {
                    odds.badLevel++;
                }
            } else if (got == null || !allowed.contains(got)) {
                odds.wrong++;
            } else {
                odds.kinds.merge(got, 1, Integer::sum);
                if (lv >= 1 && lv <= 3) {
                    odds.levels[lv]++;
                } else {
                    odds.badLevel++;
                }
            }
        }

        bot.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        bot.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
        return odds;
    }

    /** 표준편차 4배 안. */
    private static boolean near(int count, int total, double p) {
        return total > 0 && Math.abs((double) count / total - p) <= tol(p, total);
    }

    private static double tol(double p, int total) {
        return 4 * Math.sqrt(p * (1 - p) / total);
    }

    private static String pct(double count, int total) {
        return String.format("%.1f%%", 100.0 * count / total);
    }
}
