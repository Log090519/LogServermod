package kr.servermod.dev;

import io.netty.buffer.Unpooled;
import kr.servermod.coin.CoinManager;
import kr.servermod.dev.SelfTest.Bot;
import kr.servermod.dev.SelfTest.Report;
import kr.servermod.enchant.ModItems;
import kr.servermod.guide.ItemGuide;
import kr.servermod.guide.ItemGuides;
import kr.servermod.pass.WinterHeld;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.Arrays;
import java.util.List;

import static kr.servermod.dev.ShopTest.fresh;

/**
 * /selftest guide — 모드 전용 아이템을 처음 얻으면 한 번 뜨는 안내(10-20)의 서버 쪽. 창 모양은 미리보기
 * ({@code client/DevPreview} smallwindows).
 *
 * <p>처음 얻은 아이템이면 안내가 나오고 다시는 안 나오는지, 같은 안내를 덮는 다른 아이템(강화석 파편 → 강화석)도 다시 안
 * 나오는지, 보조 손도 보는지, 바닐라 아이템 · 꾸미기(장식품)는 아무것도 없는지, 나갔다 들어와도(캐시를 비워도) DB 에서
 * 본 것으로 읽는지, 신호를 쓰고 읽어도 같은지, 안내마다 아이템이 이어져 있는지 본다.
 */
final class ItemGuideTest {

    private ItemGuideTest() {
    }

    static int run(CommandSourceStack source, ItemGuides guides, CoinManager coins) {

        Report report = new Report(source);
        ServerLevel level = source.getServer().overworld();
        BlockPos spot = new BlockPos(5000, 101, 5360);
        level.getChunk(spot);

        // ---- 처음 한 번만 ----
        Bot bot = fresh(level, coins, 0, spot);
        report.check("가방이 비어 있으면 안내 없음", guides.newGuides(bot).isEmpty());

        bot.getInventory().add(new ItemStack(Items.DIAMOND, 3));
        report.check("바닐라 아이템(다이아)은 안내 없음", guides.newGuides(bot).isEmpty());

        bot.getInventory().add(new ItemStack(ModItems.PINWHEEL_RAINBOW));
        bot.getInventory().add(new ItemStack(ModItems.FIREWORK_WAND));
        bot.setItemSlot(EquipmentSlot.HEAD, new ItemStack(ModItems.CROWN));
        bot.getInventory().add(WinterHeld.SNOWMAN_WAND.stackFor(bot));
        report.check("꾸미기(바람개비 · 폭죽 지팡이 · 왕관 · 눈사람 지팡이)는 안내 없음", guides.newGuides(bot).isEmpty());

        bot.getInventory().add(new ItemStack(ModItems.REINFORCE_HAMMER));
        List<ItemGuides.Payload> first = guides.newGuides(bot);
        report.check("강화 망치를 처음 얻으면 \"추가 강화\" 안내 하나(아이콘은 강화 망치)",
                first.size() == 1 && first.get(0).guide().equals(ItemGuide.HAMMER.id())
                        && first.get(0).item().equals(BuiltInRegistries.ITEM.getKey(ModItems.REINFORCE_HAMMER)));
        report.check("한 번 뜬 안내는 다시 안 뜬다", guides.newGuides(bot).isEmpty()
                && guides.hasSeen(bot.getUUID(), ItemGuide.HAMMER));

        bot.getInventory().add(new ItemStack(ModItems.REINFORCE_HAMMER, 5));
        bot.getInventory().add(new ItemStack(ModItems.RETURN_SCROLL));
        bot.getInventory().add(new ItemStack(ModItems.EXP_BOTTLE, 2));
        List<String> second = guides.newGuides(bot).stream().map(ItemGuides.Payload::guide).toList();
        report.check("망치를 더 얻고 귀환 주문서 · 경험치 병을 처음 얻으면 그 둘만 " + second,
                second.equals(List.of(ItemGuide.RETURN_SCROLL.id(), ItemGuide.EXP_BOTTLE.id())));

        // ---- 같은 안내의 다른 아이템 · 보조 손 ----
        bot.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(ModItems.ENCHANT_STONE_FRAGMENT));
        List<ItemGuides.Payload> offhand = guides.newGuides(bot);
        report.check("보조 손에 든 강화석 파편도 본다(특별 마법 부여)",
                offhand.size() == 1 && offhand.get(0).guide().equals(ItemGuide.ENCHANT_STONE.id()));

        bot.getInventory().add(new ItemStack(ModItems.ENCHANT_STONE));
        bot.getInventory().add(new ItemStack(ModItems.PROCESSED_ENCHANT_STONE));
        report.check("그 뒤 강화석 · 가공된 강화석을 얻어도 안 뜬다(같은 안내)", guides.newGuides(bot).isEmpty());

        // ---- 나갔다 들어와도 ----
        guides.dropCache(bot.getUUID());
        report.check("나갔다 들어와도(캐시를 비워도) DB 에서 본 것으로 읽는다",
                guides.hasSeen(bot.getUUID(), ItemGuide.HAMMER) && guides.hasSeen(bot.getUUID(), ItemGuide.ENCHANT_STONE)
                        && guides.newGuides(bot).isEmpty());

        Bot other = fresh(level, coins, 0, spot);
        other.getInventory().add(new ItemStack(ModItems.REINFORCE_HAMMER));
        report.check("본 기록은 사람마다 — 다른 사람은 처음이면 뜬다", guides.newGuides(other).size() == 1);

        guides.forget(bot.getUUID());
        report.check("기록을 지우면 가진 것 전부 다시 뜬다(시험용 forget)", guides.newGuides(bot).size() == 4);

        // ---- 신호 · 표 ----
        ItemGuides.Payload sample = new ItemGuides.Payload(ItemGuide.RETURN_SCROLL.id(),
                BuiltInRegistries.ITEM.getKey(ModItems.RETURN_SCROLL));
        RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), source.getServer().registryAccess());
        ItemGuides.Payload.CODEC.encode(buf, sample);
        report.check("안내 신호를 쓰고 읽어도 같다", sample.equals(ItemGuides.Payload.CODEC.decode(buf)));

        boolean linked = Arrays.stream(ItemGuide.values()).allMatch(guide -> !guide.lines().isEmpty()
                && ItemGuide.byId(guide.id()) == guide
                && BuiltInRegistries.ITEM.stream().anyMatch(item -> ItemGuide.of(item).contains(guide)));
        report.check("안내마다 글이 있고 이어진 아이템이 하나 이상", linked);

        guides.forget(bot.getUUID());
        guides.forget(other.getUUID());

        return report.finish("아이템 안내");
    }

    /**
     * /selftest guideopen — 진짜 접속 시험({@code client/DevPreview} guidelive): 접속한 사람의 가방과 본 기록을 비우고 강화 망치 ·
     * 귀환 주문서를 하나씩 준다. 그러면 1초 안에 서버가 안내 둘을 보내고, 클라이언트는 열린 창이 닫힌 뒤 차례로 띄운다.
     * 정품 인증 서버에서는 하지 않는다(진짜 사람 기록을 지우므로).
     */
    static int openForPlayers(CommandSourceStack source, ItemGuides guides) {

        Report report = new Report(source);
        MinecraftServer server = source.getServer();

        if (server.usesAuthentication()) {
            report.check("정품 인증 서버에서는 하지 않는다", false);
            return report.finish("아이템 안내 주기");
        }

        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (player instanceof FakePlayer) {
                continue;
            }
            // 개발 플레이어 가방엔 다른 시험이 준 강화석 · 경험치 병 등이 남아 있다 — 비워야 안내가 딱 둘
            player.getInventory().clearContent();
            guides.forget(player.getUUID());
            player.getInventory().add(new ItemStack(ModItems.REINFORCE_HAMMER));
            player.getInventory().add(new ItemStack(ModItems.RETURN_SCROLL));
            report.check(player.getName().getString() + " 에게 강화 망치 · 귀환 주문서(가방 · 본 기록 비움)", true);
        }

        return report.finish("아이템 안내 주기");
    }
}
