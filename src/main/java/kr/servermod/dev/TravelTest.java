package kr.servermod.dev;

import kr.servermod.dev.SelfTest.Bot;
import kr.servermod.dev.SelfTest.Report;
import kr.servermod.enchant.ModItems;
import kr.servermod.travel.ExtraWorlds;
import kr.servermod.travel.WorldTravel;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.portal.TeleportTransition;

import java.util.UUID;

/**
 * /selftest travel — 월드 2 · 3 과 로비의 월드 이동 주민(1.5.0). 가짜 플레이어는 다른 월드로 정말 가지 않아서(가는 곳만 적힌다)
 * 보낸 자리는 {@link Bot#teleports} 와 {@link WorldTravel#lastSpotForTest} 로 본다. 자리 찾기는 청크를 비동기로 부르므로 10초 뒤에 확인.
 */
final class TravelTest {

    private TravelTest() {
    }

    static int run(CommandSourceStack source) {

        Report report = new Report(source);
        MinecraftServer server = source.getServer();
        ServerLevel overworld = server.overworld();
        ServerLevel two = server.getLevel(ExtraWorlds.key(2));
        ServerLevel three = server.getLevel(ExtraWorlds.key(3));

        report.check("서버를 켤 때 월드 2 · 3 이 열려 있음", two != null && three != null);
        if (two == null || three == null) {
            return report.finish("월드 이동");
        }

        report.check("시드가 본 월드 · 서로와 다름 (" + overworld.getSeed() + " · " + two.getSeed() + " · " + three.getSeed() + ")",
                two.getSeed() != overworld.getSeed() && three.getSeed() != overworld.getSeed() && two.getSeed() != three.getSeed());
        report.check("월드 번호 · 본 월드는 아님", ExtraWorlds.number(two) == 2 && ExtraWorlds.number(three) == 3
                && !ExtraWorlds.isExtra(overworld));

        // 땅이 본 월드와 다른지 — 같은 자리 여덟 곳의 땅 높이
        int differ2 = 0;
        int differ3 = 0;
        for (int i = 0; i < 8; i++) {
            int x = 3000 + i * 700;
            int z = -2000 + i * 530;
            int h1 = height(overworld, x, z);
            int h2 = height(two, x, z);
            int h3 = height(three, x, z);
            differ2 += h1 != h2 ? 1 : 0;
            differ3 += h1 != h3 ? 1 : 0;
        }
        report.check("같은 자리 여덟 곳 중 땅 높이가 본 월드와 다른 곳: 월드 2 " + differ2 + " · 월드 3 " + differ3,
                differ2 >= 5 && differ3 >= 5);

        // 네더 차원문 — 월드 2 에서 흑요석 틀에 불을 붙이면 차원문이 생김(공용 네더로, 11-11 사용자)
        BlockPos base = new BlockPos(5000, 150, 5000);
        two.getChunk(base);
        for (int dx = -1; dx <= 2; dx++) {
            for (int dy = 0; dy <= 4; dy++) {
                BlockPos at = base.offset(dx, dy, 0);
                boolean edge = dx == -1 || dx == 2 || dy == 0 || dy == 4;
                two.setBlockAndUpdate(at, edge ? Blocks.OBSIDIAN.defaultBlockState() : Blocks.AIR.defaultBlockState());
            }
        }
        BlockPos fire = base.above();
        two.setBlockAndUpdate(fire, BaseFireBlock.getState(two, fire));
        boolean portal = two.getBlockState(fire).is(Blocks.NETHER_PORTAL) && two.getBlockState(fire.above(2).east()).is(Blocks.NETHER_PORTAL);
        report.check("월드 2 에서 네더 차원문에 불이 붙음", portal);
        for (int dx = -1; dx <= 2; dx++) {
            for (int dy = 0; dy <= 4; dy++) {
                two.setBlockAndUpdate(base.offset(dx, dy, 0), Blocks.AIR.defaultBlockState());
            }
        }

        // 주문서 없음 → 거절, 있음 → 찾기 시작
        Bot bot = new Bot(overworld, UUID.randomUUID(), "TravelBot");
        bot.setPos(0.5, 100, 0.5);

        String refused = WorldTravel.travel(bot, 2);
        report.check("주문서가 없으면 못 감 (" + refused + ")", refused != null && refused.contains("귀환 주문서")
                && !WorldTravel.searchingForTest(bot.getUUID()) && bot.teleports.isEmpty());

        report.check("없는 월드 · 월드 1 은 못 고름", WorldTravel.travel(bot, 1) != null && WorldTravel.travel(bot, 4) != null);

        bot.getInventory().add(new ItemStack(ModItems.RETURN_SCROLL, 1));
        String started = WorldTravel.travel(bot, 2);
        report.check("주문서가 있으면 자리 찾기 시작 (" + started + ")", started == null && WorldTravel.searchingForTest(bot.getUUID()));
        report.check("찾는 중에 또 누르면 거절", WorldTravel.travel(bot, 3) != null);

        // 창: 지난 창 번호의 누름은 버린다
        int session = WorldTravel.begin(bot);
        WorldTravel.handle(bot, new WorldTravel.Action(session - 1, 3));
        report.check("지난 창의 누름은 무시", bot.chat.stream().noneMatch(line -> line.contains("월드 3")));

        // 돌아오는 길 — 월드 2 에서 귀환 주문서를 쓰면(침대 없음 → 창 없이 3초 뒤) 본 월드 스폰으로, 도착할 때 한 장
        Bot home = new Bot(two, UUID.randomUUID(), "TravelHome");
        BlockPos land = new BlockPos(5000, 150, 5000);
        two.setBlockAndUpdate(land.below(), Blocks.STONE.defaultBlockState());
        home.snapTo(land.getX() + 0.5, land.getY(), land.getZ() + 0.5, 0F, 0F);
        home.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(ModItems.RETURN_SCROLL, 2));
        SelfTest.online(home, true);
        home.gameMode.useItem(home, two, home.getMainHandItem(), net.minecraft.world.InteractionHand.MAIN_HAND);

        report.finish("월드 이동");

        SelfTest.later(200, () -> {
            Report later = new Report(source);
            WorldTravel.Spot spot = WorldTravel.lastSpotForTest(bot.getUUID());
            TeleportTransition last = bot.teleports.isEmpty() ? null : bot.teleports.getLast();
            later.check("10초 안에 월드 2 로 보냄 (" + spot + ")", spot != null && spot.world() == 2 && last != null
                    && last.newLevel() == two && !WorldTravel.searchingForTest(bot.getUUID()));
            if (spot != null) {
                BlockPos at = spot.pos();
                later.check("자리가 -1024 ~ 1024 안", Math.abs(at.getX()) <= WorldTravel.RANGE && Math.abs(at.getZ()) <= WorldTravel.RANGE);
                later.check("내린 자리가 땅 위(물 · 용암 아님, 위 두 칸 빔) — " + two.getBlockState(at.below()).getBlock().getName().getString(),
                        two.getBlockState(at.below()).getFluidState().isEmpty() && !two.getBlockState(at.below()).isAir()
                                && two.getBlockState(at).getCollisionShape(two, at).isEmpty());
            }
            later.check("주문서는 그대로 한 장", bot.getInventory().countItem(ModItems.RETURN_SCROLL) == 1);
            TeleportTransition back = home.teleports.isEmpty() ? null : home.teleports.getLast();
            later.check("월드 2 에서 귀환 주문서 → 본 월드 스폰, 주문서 한 장 씀 (" + (back == null ? "안 감" : back.newLevel().dimension().identifier()) + ")",
                    back != null && back.newLevel() == overworld && home.getInventory().countItem(ModItems.RETURN_SCROLL) == 1);
            SelfTest.online(home, false);
            two.setBlockAndUpdate(land.below(), Blocks.AIR.defaultBlockState());
            later.finish("월드 이동(10초 뒤 확인)");
        });

        return 1;
    }

    private static int height(ServerLevel level, int x, int z) {
        level.getChunk(x >> 4, z >> 4);
        return level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z);
    }
}
