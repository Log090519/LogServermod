package kr.servermod.dev;

import kr.servermod.coin.CoinManager;
import kr.servermod.cosmetic.CosmeticSlots;
import kr.servermod.dev.SelfTest.Bot;
import kr.servermod.dev.SelfTest.Report;
import kr.servermod.enchant.ModItems;
import kr.servermod.pass.SeasonPassManager;
import kr.servermod.plot.PlotManager;
import kr.servermod.plot.PlotWorld;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityLevelChangeEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/**
 * /selftest plot — 시즌패스 전용 부지(1.5.0). 가짜 플레이어는 다른 월드로 정말 가지 않아서(가는 곳만 적힌다) 들어가기 · 나가기는 본 월드에서
 * 가방 바꿔치기 · 맡긴 기록 · 가는 곳으로 보고, 부지 안의 막기는 부지 월드에 바로 만든 가짜 플레이어로 본다.
 */
final class PlotTest {

    private PlotTest() {
    }

    static int run(CommandSourceStack source, CoinManager coins) {

        Report report = new Report(source);
        ServerLevel overworld = source.getServer().overworld();
        ServerLevel plots = source.getServer().getLevel(PlotWorld.KEY);
        PlotManager manager = PlotManager.instance();
        SeasonPassManager pass = SeasonPassManager.instance();

        report.check("부지 월드 · 부지 관리 · 시즌패스가 서버에 붙어 있음", plots != null && manager != null && pass != null);
        if (plots == null || manager == null || pass == null) {
            return report.finish("시즌패스 부지");
        }

        // ---- 모양 ----
        report.check("모양: 0번 (0~99, 0~99) · 1번 x 200 · 33번 (200, 200) · 사이 빈 땅(150, 50)은 어느 부지도 아님",
                PlotWorld.indexAt(0, 0) == 0 && PlotWorld.indexAt(99, 99) == 0 && PlotWorld.indexAt(100, 50) == -1
                        && PlotWorld.indexAt(200, 0) == 1 && PlotWorld.indexAt(250, 250) == 33 && PlotWorld.indexAt(150, 50) == -1
                        && PlotWorld.indexAt(-1, 5) == -1 && PlotWorld.minX(33) == 200 && PlotWorld.minZ(33) == 200);

        BlockPos spot = new BlockPos(5000, 101, 5300);
        overworld.getChunk(spot);
        Bot owner = new Bot(overworld, UUID.randomUUID(), "PlotOwner");
        Bot guest = new Bot(overworld, UUID.randomUUID(), "PlotGuest");
        coins.createPlayer(owner.getUUID(), "PlotOwner");
        coins.createPlayer(guest.getUUID(), "PlotGuest");
        for (Bot bot : new Bot[]{owner, guest}) {
            bot.setPos(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5);
            bot.setGameMode(GameType.SURVIVAL);
        }

        try {
            flow(report, manager, pass, plots, overworld, owner, guest);
            inside(report, manager, plots, source);
        } finally {
            pass.setPremium(owner.getUUID(), false);
            manager.deleteForTest(owner.getUUID());
            manager.deleteForTest(guest.getUUID());
        }
        return report.finish("시즌패스 부지");
    }

    private static void flow(Report report, PlotManager manager, SeasonPassManager pass, ServerLevel plots, ServerLevel overworld,
                             Bot owner, Bot guest) {

        owner.getInventory().setItem(0, new ItemStack(Items.DIAMOND, 3));
        owner.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
        owner.setExperienceLevels(7);
        long leaves = 12_345;

        // ---- 패스 없으면 못 감 ----
        pass.premium(owner);
        boolean refused = !manager.enter(owner);
        report.check("시즌패스 유료 줄이 없으면 못 감(\"구매한 사람만\")", refused && owner.chat.stream().anyMatch(line -> line.contains("구매한 사람만"))
                && owner.getInventory().getItem(0).is(Items.DIAMOND));

        // ---- 죽어 있는 동안엔 못 감(맡기기만 되고 안 옮겨지던 것, 11-05) ----
        pass.setPremium(owner.getUUID(), true);
        owner.setHealth(0.0F);
        boolean deadRefused = !manager.enter(owner) && !manager.hasStashForTest(owner.getUUID());
        owner.setHealth(owner.getMaxHealth());
        report.check("죽어 있는 동안(되살아나기 화면)엔 못 감 · 맡기지도 않음", deadRefused);

        // ---- 들어가기: 본 월드 것을 맡기고 빈 가방 · 창작 ----
        boolean entered = manager.enter(owner);
        int index = manager.plotOf(owner.getUUID());
        Vec3 to = owner.teleports.isEmpty() ? Vec3.ZERO : owner.teleports.getLast().position();
        report.check("유료 줄이 있으면 들어감 — 부지 " + index + "번 · 부지 월드 · 그 부지 안(" + (int) to.x + ", " + (int) to.z + ")",
                entered && index >= 0 && owner.teleports.getLast().newLevel() == plots && PlotWorld.inside(index, to.x, to.z));
        report.check("들어가면 본 월드 가방 · 갑옷 · 경험치를 맡기고 빈 가방 · 창작 모드 · 맡긴 기록",
                owner.getInventory().isEmpty() && owner.getItemBySlot(EquipmentSlot.HEAD).isEmpty() && owner.experienceLevel == 0
                        && owner.gameMode() == GameType.CREATIVE && manager.hasStashForTest(owner.getUUID())
                        && manager.visit(owner.getUUID()) != null && !manager.visit(owner.getUUID()).guest());
        report.check("부지 테두리(돌벽돌)가 깔림", plots.getBlockState(new BlockPos(PlotWorld.minX(index) - 1, PlotWorld.GROUND_Y,
                PlotWorld.minZ(index) - 1)).is(Blocks.STONE_BRICKS));

        // 부지에서 얻은 것
        owner.getInventory().setItem(3, new ItemStack(Items.NETHERITE_BLOCK, 64));
        owner.setExperienceLevels(30);
        manager.setMode(owner, GameType.SURVIVAL);

        // ---- 나가기: 그대로 돌려받고 부지 것은 부지 가방에 ----
        manager.exit(owner, true);
        report.check("나가면 맡긴 것을 그대로(다이아 3 · 철 투구 · 7레벨 · 서바이벌), 부지에서 얻은 네더라이트 · 30레벨은 안 나옴 · 본 월드로",
                owner.getInventory().getItem(0).is(Items.DIAMOND) && owner.getInventory().getItem(0).getCount() == 3
                        && owner.getItemBySlot(EquipmentSlot.HEAD).is(Items.IRON_HELMET) && owner.experienceLevel == 7
                        && owner.getInventory().countItem(Items.NETHERITE_BLOCK) == 0 && owner.gameMode() == GameType.SURVIVAL
                        && owner.teleports.getLast().newLevel() == overworld && !manager.hasStashForTest(owner.getUUID())
                        && manager.visit(owner.getUUID()) == null);

        manager.enter(owner);
        report.check("다시 들어가면 부지 가방 · 경험치 · 모드가 그대로(네더라이트 64 · 30레벨 · 서바이벌) · 같은 부지",
                owner.getInventory().countItem(Items.NETHERITE_BLOCK) == 64 && owner.experienceLevel == 30
                        && owner.gameMode() == GameType.SURVIVAL && manager.plotOf(owner.getUUID()) == index
                        && owner.getInventory().countItem(Items.DIAMOND) == 0);

        // ---- 다른 길로 부지를 떠나면 그 순간 돌려줌 ----
        ServerEntityLevelChangeEvents.AFTER_PLAYER_CHANGE_LEVEL.invoker().afterChangeLevel(owner, plots, overworld);
        report.check("다른 길로 부지를 떠나면(관리자 이동 등) 그 순간 돌려줌", owner.getInventory().countItem(Items.DIAMOND) == 3
                && owner.getInventory().countItem(Items.NETHERITE_BLOCK) == 0 && !manager.hasStashForTest(owner.getUUID()));

        // ---- 맡기지 않고 부지 월드로 옮겨진 사람: 옮기는 도중엔 다시 옮기지 않는다(다음 틱이 스폰으로) ----
        int before = guest.teleports.size();
        ServerEntityLevelChangeEvents.AFTER_PLAYER_CHANGE_LEVEL.invoker().afterChangeLevel(guest, overworld, plots);
        report.check("맡기지 않고 부지 월드로 옮겨지면 그 알림 안에서 또 옮기지 않음(서로 주고받다 서버가 멈춤, 11-05)",
                guest.teleports.size() == before);

        // ---- 부지에 있다 끊긴 뒤 본 월드에서 들어오면 돌려줌 ----
        manager.enter(owner);
        manager.forgetForTest(owner.getUUID());
        manager.onJoin(owner);
        report.check("맡긴 기록이 남은 채 본 월드로 들어오면 돌려줌", owner.getInventory().countItem(Items.DIAMOND) == 3
                && !manager.hasStashForTest(owner.getUUID()));

        // ---- 초대: 결투 신청처럼 [수락] [거절], 한 번 쓰면 끝 ----
        guest.getInventory().setItem(0, new ItemStack(Items.BREAD, 5));
        PlotManager.InviteResult sent = manager.invite(owner, guest);
        report.check("초대 → 상대 채팅에 [수락] [거절](" + sent + ")", sent == PlotManager.InviteResult.SENT
                && guest.chat.stream().anyMatch(line -> line.contains("PlotOwner") && line.contains("[수락]") && line.contains("[거절]")));
        report.check("같은 사람을 또 초대하면 이미 초대함", manager.invite(owner, guest) == PlotManager.InviteResult.ALREADY);
        boolean accepted = manager.accept(guest, "PlotOwner");
        report.check("[수락] → 맡기고 그 부지로 · 모험 모드 · 빈 가방 · 손님", accepted && guest.gameMode() == GameType.ADVENTURE
                && guest.getInventory().isEmpty() && manager.visit(guest.getUUID()) != null && manager.visit(guest.getUUID()).guest()
                && manager.visit(guest.getUUID()).index() == index && guest.teleports.getLast().newLevel() == plots);
        guest.getInventory().setItem(1, new ItemStack(Items.DIAMOND_BLOCK, 10));
        report.check("초대는 한 번 쓰면 끝 — 또 [수락]해도 안 됨", !manager.accept(guest, "PlotOwner"));
        boolean kicked = manager.kick(owner, guest);
        report.check("주인이 내보내면 맡긴 빵을 돌려받고, 부지에서 얻은 다이아 블록은 사라짐 · 서바이벌", kicked
                && guest.getInventory().countItem(Items.BREAD) == 5 && guest.getInventory().countItem(Items.DIAMOND_BLOCK) == 0
                && guest.gameMode() == GameType.SURVIVAL && manager.visit(guest.getUUID()) == null);
        manager.invite(owner, guest);
        report.check("[거절] → 초대가 사라짐", manager.decline(guest, "PlotOwner") && !manager.accept(guest, "PlotOwner"));

        // ---- 패스가 없으면 초대도 못 함 ----
        pass.setPremium(owner.getUUID(), false);
        report.check("유료 줄이 없으면 초대 못 함 · 들어가기도 못 함(부지는 그대로 남음)",
                manager.invite(owner, guest) == PlotManager.InviteResult.NO_PLOT && !manager.enter(owner) && manager.plotOf(owner.getUUID()) == index);
    }

    /** 부지 월드에 바로 만든 가짜 플레이어로 — 막기. */
    private static void inside(Report report, PlotManager manager, ServerLevel plots, CommandSourceStack source) {

        int index = 900; // 시험용 먼 번호 — 진짜 부지와 안 겹치게
        Vec3 center = PlotWorld.spawn(index);
        BlockPos ground = BlockPos.containing(center).below();
        plots.getChunk(ground);
        Bot builder = new Bot(plots, UUID.randomUUID(), "PlotBuilder");
        builder.setPos(center.x, center.y, center.z);
        manager.putVisitForTest(builder.getUUID(), new PlotManager.Visit(builder.getUUID(), index, false));

        try {
            report.check("부지 안이면 바쁨(배낭 · 귀환 주문서 · 결투 · 튜토리얼 · 보상 · 퀘스트 · 플레이 시간이 본다)", PlotManager.busy(builder));

            // 짓기 범위
            BlockPos in = ground.above();
            BlockPos out = new BlockPos(PlotWorld.minX(index) - 5, PlotWorld.GROUND_Y + 1, PlotWorld.minZ(index) + 5);
            plots.getChunk(out);
            plots.setBlockAndUpdate(in, Blocks.STONE.defaultBlockState());
            plots.setBlockAndUpdate(out, Blocks.STONE.defaultBlockState());
            boolean breakIn = PlayerBlockBreakEvents.BEFORE.invoker().beforeBlockBreak(plots, builder, in, plots.getBlockState(in), null);
            boolean breakOut = PlayerBlockBreakEvents.BEFORE.invoker().beforeBlockBreak(plots, builder, out, plots.getBlockState(out), null);
            builder.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.STONE));
            InteractionResult placeOut = UseBlockCallback.EVENT.invoker().interact(builder, plots, InteractionHand.MAIN_HAND,
                    new BlockHitResult(Vec3.atCenterOf(out), Direction.UP, out, false));
            report.check("제 부지 안은 부숨 · 밖(빈 땅)은 못 부수고 못 놓음", breakIn && !breakOut && placeOut == InteractionResult.FAIL);

            // 엔더 상자
            BlockPos chest = in.east(2);
            plots.setBlockAndUpdate(chest, Blocks.ENDER_CHEST.defaultBlockState());
            builder.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            InteractionResult ender = UseBlockCallback.EVENT.invoker().interact(builder, plots, InteractionHand.MAIN_HAND,
                    new BlockHitResult(Vec3.atCenterOf(chest), Direction.UP, chest, false));
            report.check("엔더 상자는 못 염(본 월드와 같은 상자)", ender == InteractionResult.FAIL);

            // 장식품 칸 잠김
            var cosmetic = builder.inventoryMenu.slots.get(CosmeticSlots.FIRST_MENU_SLOT);
            report.check("장식품 칸 잠김(왕관을 못 넣음)", !cosmetic.mayPlace(new ItemStack(ModItems.CROWN)));

            // 차원문
            report.check("차원문을 못 탐", !builder.canUsePortal(false));

            // 발전 과제
            AdvancementHolder stone = source.getServer().getAdvancements().get(Identifier.withDefaultNamespace("story/mine_stone"));
            boolean awarded = stone != null && builder.getAdvancements().award(stone, "get_stone");
            report.check("발전 과제가 안 깨짐(" + (stone == null ? "과제 없음" : "story/mine_stone") + ")",
                    stone != null && !awarded && !builder.getAdvancements().getOrStartProgress(stone).isDone());

            // 몹 · TNT 안 생김, 갑옷 거치대는 됨
            Zombie zombie = EntityTypes.ZOMBIE.create(plots, EntitySpawnReason.SPAWN_ITEM_USE);
            ArmorStand stand = EntityTypes.ARMOR_STAND.create(plots, EntitySpawnReason.SPAWN_ITEM_USE);
            boolean zombieAdded = false;
            boolean standAdded = false;
            if (zombie != null && stand != null) {
                zombie.setPos(center);
                stand.setPos(center.add(2, 0, 0));
                zombieAdded = plots.addFreshEntity(zombie);
                standAdded = plots.addFreshEntity(stand);
                stand.discard();
            }
            var tnt = EntityTypes.TNT.create(plots, EntitySpawnReason.TRIGGERED);
            boolean tntAdded = tnt != null && plots.addFreshEntity(tnt);
            report.check("몹(좀비) · 불붙은 TNT는 안 생기고 갑옷 거치대는 생김", !zombieAdded && !tntAdded && standAdded);

            // 폭발이 블록을 안 깸
            BlockPos boom = in.above(3);
            plots.setBlockAndUpdate(boom.east(), Blocks.STONE.defaultBlockState());
            plots.explode(null, boom.getX() + 0.5, boom.getY() + 0.5, boom.getZ() + 0.5, 4f, Level.ExplosionInteraction.TNT);
            report.check("폭발이 블록을 안 깸", plots.getBlockState(boom.east()).is(Blocks.STONE));

            // 물이 부지 밖으로 안 흐름
            BlockPos edge = new BlockPos(PlotWorld.minX(index), PlotWorld.GROUND_Y + 1, PlotWorld.minZ(index) + 20);
            plots.getChunk(edge.west());
            plots.setBlockAndUpdate(edge.west(), Blocks.AIR.defaultBlockState());
            plots.setBlockAndUpdate(edge, Blocks.WATER.defaultBlockState());
            for (int i = 0; i < 4; i++) {
                plots.getFluidState(edge).tick(plots, edge, plots.getBlockState(edge));
            }
            report.check("물이 부지 밖(빈 땅)으로 안 흐름 · 안쪽으론 흐름", plots.getFluidState(edge.west()).isEmpty()
                    && !plots.getFluidState(edge.east()).isEmpty());
            plots.setBlockAndUpdate(edge, Blocks.AIR.defaultBlockState());
            plots.setBlockAndUpdate(edge.east(), Blocks.AIR.defaultBlockState());

            // 「부지 나가기」 주민
            report.check("「부지 나가기」 주민 판정(태그)", PlotWorld.NPC_NAME.equals("부지 나가기"));
        } finally {
            manager.forgetForTest(builder.getUUID());
        }
    }
}
