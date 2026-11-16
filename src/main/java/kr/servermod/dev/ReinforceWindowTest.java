package kr.servermod.dev;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import kr.servermod.coin.CoinManager;
import kr.servermod.dev.SelfTest.Bot;
import kr.servermod.dev.SelfTest.Report;
import kr.servermod.enchant.ModItems;
import kr.servermod.reinforce.ReinforceActionPayload;
import kr.servermod.reinforce.ReinforceConfig;
import kr.servermod.reinforce.ReinforceManager;
import kr.servermod.reinforce.ReinforceWindow;
import kr.servermod.reinforce.ReinforceWindowPayload;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;

import static kr.servermod.dev.ShopTest.fresh;

/**
 * /selftest reinforcewindow — 추가 강화 창의 서버 쪽(10-10). 창 그리기는 클라이언트라 미리보기({@code client/DevPreview}
 * reinforce)와 진짜 접속 시험({@code reinforcelive} + {@code /selftest reinforceopen})으로 본다.
 *
 * <p>가짜 플레이어에겐 새 창을 안 여는지, 창 내용(허용 인챈트·상태·한 단계에 드는 것·가진 망치와 레벨·허용 목록)이 맞는지,
 * 신호를 쓰고 읽어도 같은지, 강화가 누를 때마다 단계만큼 거두고 올리는지, 그리고 받지 말아야 할 것 — 창이 본 레벨이
 * 지금과 다름·바닐라 최대 전·허용 목록 밖·모르는 인챈트·멀리서·지난 창·닫은 뒤 — 을 거절하는지 본다.
 */
final class ReinforceWindowTest {

    private ReinforceWindowTest() {
    }

    static int run(CommandSourceStack source, ReinforceManager reinforce, CoinManager coins) {

        Report report = new Report(source);
        ServerLevel level = source.getServer().overworld();
        BlockPos spot = new BlockPos(5000, 101, 5160);
        level.getChunk(spot);

        Bot plain = fresh(level, coins, 0, spot);
        report.check("우리 모드 신호를 못 받는 플레이어에겐 새 창을 안 연다(모루는 예전 상자 창으로)",
                !ReinforceWindow.open(plain));

        Holder<Enchantment> efficiency = enchantment(level, Enchantments.EFFICIENCY);
        Holder<Enchantment> unbreaking = enchantment(level, Enchantments.UNBREAKING);
        Holder<Enchantment> fortune = enchantment(level, Enchantments.FORTUNE);
        ReinforceConfig config = reinforce.config();

        Bot smith = fresh(level, coins, 0, spot);
        ItemStack pick = new ItemStack(Items.DIAMOND_PICKAXE);
        pick.enchant(efficiency, 5);
        pick.enchant(unbreaking, 2);
        pick.enchant(fortune, 3);
        smith.setItemInHand(InteractionHand.MAIN_HAND, pick);
        smith.getInventory().add(new ItemStack(ModItems.REINFORCE_HAMMER, 64));
        smith.giveExperienceLevels(10_000);

        // ---- 창 내용 ----
        int session = ReinforceWindow.begin(smith);
        ReinforceWindowPayload payload = ReinforceWindow.payload(smith, session, true, ReinforceWindowPayload.NO_RESULT);
        ReinforceWindowPayload.Entry eff = find(payload, Enchantments.EFFICIENCY);
        ReinforceWindowPayload.Entry unb = find(payload, Enchantments.UNBREAKING);
        ReinforceConfig.Step first = config.step(0);
        report.check("창 내용: 효율 V 올릴 수 있음(성공률·망치·레벨 = 첫 단계) · 내구성 II 바닐라 최대 전 · 행운 없음 · 망치 64 · 허용 목록",
                eff != null && eff.state() == ReinforceManager.State.UPGRADABLE.ordinal() && eff.level() == 5
                        && eff.max() == config.maxLevel("minecraft:efficiency") && eff.stepHammers() == first.hammers()
                        && eff.stepLevels() == first.levels() && eff.chance() == first.chance()
                        && unb != null && unb.state() == ReinforceManager.State.BELOW_VANILLA_MAX.ordinal()
                        && find(payload, Enchantments.FORTUNE) == null && payload.hammers() == 64
                        && payload.levels() == smith.experienceLevel
                        && payload.allowed().size() == config.maxLevels().size());

        ByteBuf buf = Unpooled.buffer();
        ReinforceWindowPayload.CODEC.encode(buf, payload);
        report.check("신호를 쓰고 읽어도 같음", ReinforceWindowPayload.CODEC.decode(buf).equals(payload));

        // ---- 강화: 누를 때마다 단계만큼 거두고, 성공하면 한 단계 오른다 ----
        boolean costs = true;
        int tries = 0;
        while (levelOf(efficiency, smith) == 5 && tries < 40) {
            int hammers = reinforce.countHammers(smith);
            int xp = smith.experienceLevel;
            ReinforceWindow.handle(smith, ReinforceActionPayload.attempt(session, id(efficiency), 5));
            costs &= reinforce.countHammers(smith) == hammers - first.hammers() && smith.experienceLevel == xp - first.levels();
            tries++;
        }
        report.check("강화 — 누를 때마다 망치 " + first.hammers() + "개·" + first.levels() + "레벨, " + tries + "번 만에 효율 VI",
                costs && levelOf(efficiency, smith) == 6);

        // ---- 거절 ----
        int hammers = reinforce.countHammers(smith);
        int xp = smith.experienceLevel;
        ReinforceWindow.handle(smith, ReinforceActionPayload.attempt(session, id(efficiency), 5));
        ReinforceWindow.handle(smith, ReinforceActionPayload.attempt(session, id(unbreaking), 2));
        ReinforceWindow.handle(smith, ReinforceActionPayload.attempt(session, id(fortune), 3));
        ReinforceWindow.handle(smith, ReinforceActionPayload.attempt(session,
                Identifier.fromNamespaceAndPath("minecraft", "no_such_enchantment"), 1));
        report.check("거절: 창이 본 레벨이 지금과 다름 · 바닐라 최대 전 · 허용 목록 밖 · 모르는 인챈트 — 망치·레벨·인챈트 그대로",
                reinforce.countHammers(smith) == hammers && smith.experienceLevel == xp && levelOf(efficiency, smith) == 6
                        && levelOf(unbreaking, smith) == 2 && levelOf(fortune, smith) == 3);

        smith.setPos(spot.getX() + 12.5, spot.getY(), spot.getZ() + 0.5);
        ReinforceWindow.handle(smith, ReinforceActionPayload.attempt(session, id(efficiency), 6));
        boolean far = reinforce.countHammers(smith) == hammers && levelOf(efficiency, smith) == 6;
        smith.setPos(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5);
        report.check("연 자리에서 12블록이면 강화가 막힘", far);

        int again = ReinforceWindow.begin(smith);
        ReinforceWindow.handle(smith, ReinforceActionPayload.attempt(session, id(efficiency), 6));
        ReinforceWindow.handle(smith, ReinforceActionPayload.close(again));
        ReinforceWindow.handle(smith, ReinforceActionPayload.attempt(again, id(efficiency), 6));
        report.check("지난 창 번호·닫은 뒤의 신호는 무시", reinforce.countHammers(smith) == hammers
                && levelOf(efficiency, smith) == 6);

        ReinforceWindow.forget(smith);

        // ---- 가방의 도구 고르기(11-16) — 주 손은 빈손, 곡괭이는 7번 칸, 보호 IV 흉갑은 입고 있다 ----
        Holder<Enchantment> protection = enchantment(level, Enchantments.PROTECTION);
        Bot picker = fresh(level, coins, 0, spot);
        ItemStack stored = new ItemStack(Items.DIAMOND_PICKAXE);
        stored.enchant(efficiency, 5);
        picker.getInventory().setItem(7, stored);
        ItemStack chest = new ItemStack(Items.DIAMOND_CHESTPLATE);
        chest.enchant(protection, 4);
        picker.setItemSlot(net.minecraft.world.entity.EquipmentSlot.CHEST, chest);
        picker.getInventory().setItem(8, new ItemStack(Items.DIAMOND_SWORD));
        picker.getInventory().setItem(1, new ItemStack(ModItems.REINFORCE_HAMMER, 64));
        picker.giveExperienceLevels(10_000);

        int window = ReinforceWindow.begin(picker);
        ReinforceWindowPayload opened = ReinforceWindow.payload(picker, window, true, ReinforceWindowPayload.NO_RESULT);
        int armorSlot = opened.tools().size() == 2 ? opened.tools().get(1) : -1;
        report.check("주 손에 강화할 게 없으면 가방의 첫 것(7번 칸 곡괭이) · 고를 수 있는 칸 " + opened.tools()
                        + "(인챈트 없는 검은 빠짐, 입은 흉갑은 들어감)",
                opened.slot() == 7 && find(opened, Enchantments.EFFICIENCY) != null && opened.tools().size() == 2
                        && opened.tools().get(0) == 7 && picker.getInventory().getItem(armorSlot).is(Items.DIAMOND_CHESTPLATE)
                        && !opened.station());

        ReinforceWindow.handle(picker, ReinforceActionPayload.select(window, armorSlot));
        ReinforceWindow.handle(picker, ReinforceActionPayload.select(window, 999));
        ReinforceWindowPayload onArmor = ReinforceWindow.payload(picker, window, false, ReinforceWindowPayload.NO_RESULT);
        // 흉갑을 고른 채 곡괭이의 효율을 올리라는 신호 — 고른 도구에 없는 인챈트라 거절
        int had = reinforce.countHammers(picker);
        ReinforceWindow.handle(picker, ReinforceActionPayload.attempt(window, id(efficiency), 5));
        report.check("흉갑을 고르면 보호 IV 가 뜨고(없는 칸 999 는 무시) · 그때 곡괭이 효율을 올리라는 신호는 거절",
                onArmor.slot() == armorSlot && find(onArmor, Enchantments.PROTECTION) != null
                        && find(onArmor, Enchantments.EFFICIENCY) == null && reinforce.countHammers(picker) == had
                        && EnchantmentHelper.getItemEnchantmentLevel(efficiency, picker.getInventory().getItem(7)) == 5);

        int armorTries = 0;
        while (EnchantmentHelper.getItemEnchantmentLevel(protection, picker.getItemBySlot(
                net.minecraft.world.entity.EquipmentSlot.CHEST)) == 4 && armorTries < 60) {
            ReinforceWindow.handle(picker, ReinforceActionPayload.attempt(window, id(protection), 4));
            armorTries++;
        }
        report.check("입은 흉갑의 보호 IV → V (" + armorTries + "번 만에) · 곡괭이는 그대로",
                EnchantmentHelper.getItemEnchantmentLevel(protection,
                        picker.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.CHEST)) == 5
                        && EnchantmentHelper.getItemEnchantmentLevel(efficiency, picker.getInventory().getItem(7)) == 5);
        ReinforceWindow.forget(picker);

        return report.finish("추가 강화 창");
    }

    /**
     * /selftest reinforceopen — 접속한 진짜 플레이어(개발 클라이언트)의 주 손에 효율 V·내구성 III 다이아몬드 곡괭이, 보조 손에 강화 망치 32개,
     * 경험치 200레벨을 주고 추가 강화 창을 연다. 클라이언트 미리보기 {@code reinforcelive} 가 이어서 강화를 눌러 본다.
     */
    static int openForPlayers(CommandSourceStack source, ReinforceManager reinforce) {

        Report report = new Report(source);
        ServerLevel level = source.getServer().overworld();

        for (ServerPlayer player : source.getServer().getPlayerList().getPlayers()) {

            if (player instanceof FakePlayer) {
                continue;
            }

            ItemStack window = new ItemStack(Items.DIAMOND_PICKAXE);
            window.enchant(enchantment(level, Enchantments.EFFICIENCY), 5);
            window.enchant(enchantment(level, Enchantments.UNBREAKING), 3);
            player.setItemInHand(InteractionHand.MAIN_HAND, window);
            player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(ModItems.REINFORCE_HAMMER, 32));
            player.giveExperienceLevels(200 - player.experienceLevel);

            report.check(player.getName().getString() + " 에게 추가 강화 창 열기(우리 모드 신호를 받음)",
                    ReinforceWindow.open(player));
        }

        return report.finish("추가 강화 창 열기");
    }

    private static ReinforceWindowPayload.Entry find(ReinforceWindowPayload payload, ResourceKey<Enchantment> key) {
        return payload.entries().stream().filter(each -> each.enchantment().equals(key.identifier())).findFirst()
                .orElse(null);
    }

    private static Identifier id(Holder<Enchantment> enchantment) {
        return enchantment.unwrapKey().orElseThrow().identifier();
    }

    private static int levelOf(Holder<Enchantment> enchantment, Bot bot) {
        return EnchantmentHelper.getItemEnchantmentLevel(enchantment, bot.getMainHandItem());
    }

    private static Holder<Enchantment> enchantment(ServerLevel level, ResourceKey<Enchantment> key) {
        return level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(key);
    }
}
