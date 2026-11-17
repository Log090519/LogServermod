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
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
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

    /**
     * 1.6.0 점검 — 부지 월드의 피스톤은 제 부지 안의 블록만 민다(슬라임 비행 기계가 빈 땅을 건너 남의 부지를 끌고 가던 길).
     * 맨 끝 부지(1023번)의 동쪽 가장자리에서: 안쪽으로 미는 건 되고, 가장자리 블록을 빈 땅으로 미는 건 안 된다. 놓은 블록은 지운다.
     */
    private static void pistonEdge(Report report, ServerLevel plots) {
        int index = 1023;
        int edge = PlotWorld.minX(index) + PlotWorld.SIZE - 1;   // 부지 안 마지막 줄
        int z = PlotWorld.minZ(index) + 50;
        int y = PlotWorld.GROUND_Y + 10;
        BlockPos outward = new BlockPos(edge - 1, y, z);         // 동쪽을 보는 피스톤, 앞 블록은 가장자리(edge) — 밀면 빈 땅으로
        BlockPos inward = new BlockPos(edge - 3, y, z + 4);      // 안쪽에서 안쪽으로
        java.util.List<BlockPos> placed = java.util.List.of(outward.east(), inward.east());
        try {
            for (BlockPos pos : placed) {
                plots.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
            }
            boolean out = new net.minecraft.world.level.block.piston.PistonStructureResolver(plots, outward, Direction.EAST, true).resolve();
            boolean in = new net.minecraft.world.level.block.piston.PistonStructureResolver(plots, inward, Direction.EAST, true).resolve();
            report.check("부지 월드 피스톤: 부지 안에서는 밀리고(" + in + "), 가장자리 블록을 사이 빈 땅으로는 못 민다(" + out + ")",
                    in && !out);
        } finally {
            for (BlockPos pos : placed) {
                plots.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
            }
        }
    }

    /** 1.6.0 점검 — 음수 잎 더하기 · 빼기는 거절(빼기에 음수가 들어가면 잎이 생겼다). */
    private static void negativeCoins(Report report, CoinManager coins) {
        UUID id = UUID.nameUUIDFromBytes("CoinGuardBot".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        coins.createPlayer(id, "CoinGuardBot");
        coins.setCoins(id, 1000);
        boolean removeRefused = !coins.removeCoins(id, -500);
        boolean addRefused = !coins.addCoins(id, -500);
        long after = coins.getCoins(id);
        report.check("음수 잎 빼기 · 더하기는 거절, 잔액 그대로(" + after + ")", removeRefused && addRefused && after == 1000);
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

        pistonEdge(report, plots);
        negativeCoins(report, coins);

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
            guards(report, manager, pass, overworld, owner, guest);
            visitors(report, manager, plots);
        } finally {
            pass.setPremium(owner.getUUID(), false);
            manager.deleteForTest(owner.getUUID());
            manager.deleteForTest(guest.getUUID());
        }
        monsterNearby(source, coins, manager, pass, overworld, spot);
        return report.finish("시즌패스 부지");
    }

    /** 몬스터 곁의 /부지 — 엔티티가 보이려면 청크를 붙잡고 2초 뒤에(개발 서버엔 사람이 없다). */
    private static void monsterNearby(CommandSourceStack source, CoinManager coins, PlotManager manager, SeasonPassManager pass,
                                      ServerLevel level, BlockPos spot) {

        ChunkPos chunk = new ChunkPos(spot.getX() >> 4, spot.getZ() >> 4);
        level.setChunkForced(chunk.x(), chunk.z(), true);

        SelfTest.later(40, () -> {

            Report report = new Report(source);
            Bot bot = new Bot(level, UUID.randomUUID(), "PlotMonster");
            coins.createPlayer(bot.getUUID(), "PlotMonster");
            bot.setPos(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5);
            bot.setGameMode(GameType.SURVIVAL);
            bot.setOnGround(true);
            pass.premium(bot);
            pass.setPremium(bot.getUUID(), true);

            try {
                Zombie zombie = EntityTypes.ZOMBIE.create(level, EntitySpawnReason.SPAWN_ITEM_USE);
                boolean refused = false;
                if (zombie != null) {
                    zombie.setPos(bot.position().add(3, 0, 0));
                    level.addFreshEntity(zombie);
                    refused = !manager.requestEnter(bot) && bot.chat.stream().anyMatch(line -> line.contains("몬스터"));
                    zombie.discard();
                }
                report.check("곁에 몬스터가 있으면 /부지 가 거절되고, 없으면 기다리기 시작", refused && manager.requestEnter(bot));
            } finally {
                pass.setPremium(bot.getUUID(), false);
                manager.deleteForTest(bot.getUUID());
                level.setChunkForced(chunk.x(), chunk.z(), false);
            }
            report.finish("시즌패스 부지(2초 뒤 확인)");
        });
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

    /** 위험한 순간의 /부지 · 3초 기다리기 — 돈 낸 사람만 쓰는 비상 탈출이 되지 않게(11-05 PR 검토). */
    private static void guards(Report report, PlotManager manager, SeasonPassManager pass, ServerLevel overworld, Bot owner, Bot guest) {

        UUID id = owner.getUUID();
        pass.setPremium(id, true);
        owner.setOnGround(true);
        guest.setOnGround(true);
        manager.clearHurtForTest(id);

        owner.setRemainingFireTicks(100);
        boolean fire = !manager.requestEnter(owner);
        owner.setRemainingFireTicks(0);

        owner.setOnGround(false);
        boolean air = !manager.requestEnter(owner);
        owner.setOnGround(true);

        hurt(owner);
        boolean hurt = !manager.requestEnter(owner);
        manager.clearHurtForTest(id);

        report.check("불붙음 · 공중 · 피해 직후엔 /부지 가 거절되고 맡기지도 않음", fire && air && hurt && !manager.hasStashForTest(id));

        boolean started = manager.requestEnter(owner);
        boolean instant = manager.hasStashForTest(id);
        wait(manager, PlotManager.WAIT_TICKS - 1);
        boolean early = manager.hasStashForTest(id);
        wait(manager, 1);
        report.check("/부지 는 바로 안 가고 3초(60틱) 뒤에 감", started && !instant && !early && manager.hasStashForTest(id));
        manager.exit(owner, true);

        Vec3 stood = owner.position();
        manager.requestEnter(owner);
        owner.setPos(stood.add(2, 0, 0));
        wait(manager, PlotManager.WAIT_TICKS);
        owner.setPos(stood);
        report.check("기다리다 움직이면 취소", !manager.hasStashForTest(id) && owner.chat.stream().anyMatch(line -> line.contains("취소")));

        manager.requestEnter(owner);
        hurt(owner);
        wait(manager, PlotManager.WAIT_TICKS);
        manager.clearHurtForTest(id);
        report.check("기다리다 피해를 입으면 취소", !manager.hasStashForTest(id));

        manager.invite(owner, guest);
        boolean waiting = manager.requestAccept(guest, "PlotOwner");
        boolean guestInstant = manager.visit(guest.getUUID()) != null;
        wait(manager, PlotManager.WAIT_TICKS);
        report.check("[수락]도 3초 뒤에 감", waiting && !guestInstant && manager.visit(guest.getUUID()) != null
                && manager.visit(guest.getUUID()).guest());
        manager.exit(guest, true);

        report.check("부지 밖에서 나가기는 거절됨", !manager.leave(owner));
    }

    private static void hurt(Bot bot) {
        ServerLivingEntityEvents.AFTER_DAMAGE.invoker().afterDamage(bot, bot.damageSources().generic(), 1.0F, 1.0F, false);
    }

    private static void wait(PlotManager manager, int ticks) {
        for (int i = 0; i < ticks; i++) {
            manager.tickWaits();
        }
    }

    /** 손님 · 침대 · 나가는 길 · 돌려줄 기록이 없을 때(11-05 PR 검토). */
    private static void visitors(Report report, PlotManager manager, ServerLevel plots) {

        int index = 902; // 시험용 먼 번호
        Vec3 center = PlotWorld.spawn(index);
        BlockPos in = BlockPos.containing(center);
        plots.getChunk(in);

        Bot host = new Bot(plots, UUID.randomUUID(), "PlotHost");
        Bot visitor = new Bot(plots, UUID.randomUUID(), "PlotVisitor");
        Bot stranded = new Bot(plots, UUID.randomUUID(), "PlotStranded");
        Bot lost = new Bot(plots, UUID.randomUUID(), "PlotLost");
        for (Bot bot : new Bot[]{host, visitor, stranded, lost}) {
            bot.setPos(center.x, center.y, center.z);
        }
        visitor.setGameMode(GameType.ADVENTURE);
        manager.putVisitForTest(host.getUUID(), new PlotManager.Visit(host.getUUID(), index, false));
        manager.putVisitForTest(visitor.getUUID(), new PlotManager.Visit(host.getUUID(), index, true));

        try {
            BlockPos bed = in.east(3);
            plots.setBlockAndUpdate(bed, Blocks.BED.red().defaultBlockState());
            report.check("침대는 주인도 손님도 못 씀(본 월드 리스폰을 덮어쓰지 않게)",
                    use(host, plots, bed) == InteractionResult.FAIL && use(visitor, plots, bed) == InteractionResult.FAIL);

            BlockPos chest = in.west(3);
            plots.setBlockAndUpdate(chest, Blocks.CHEST.defaultBlockState());
            BlockPos trapdoor = in.north(3);
            plots.setBlockAndUpdate(trapdoor, Blocks.OAK_TRAPDOOR.defaultBlockState());
            report.check("손님은 상자를 못 열고 다락문은 씀 · 주인은 상자를 염",
                    use(visitor, plots, chest) == InteractionResult.FAIL && use(visitor, plots, trapdoor) == InteractionResult.PASS
                            && use(host, plots, chest) == InteractionResult.PASS);

            ArmorStand stand = EntityTypes.ARMOR_STAND.create(plots, EntitySpawnReason.SPAWN_ITEM_USE);
            boolean entities = false;
            if (stand != null) {
                stand.setPos(center.add(2, 0, 0));
                plots.addFreshEntity(stand);
                entities = UseEntityCallback.EVENT.invoker().interact(visitor, plots, InteractionHand.MAIN_HAND, stand, null) == InteractionResult.FAIL
                        && AttackEntityCallback.EVENT.invoker().interact(visitor, plots, InteractionHand.MAIN_HAND, stand, null) == InteractionResult.FAIL
                        && UseEntityCallback.EVENT.invoker().interact(host, plots, InteractionHand.MAIN_HAND, stand, null) == InteractionResult.PASS;
                stand.discard();
            }
            report.check("손님은 갑옷 거치대 같은 것을 못 건드림 · 주인은 씀", entities);

            boolean ground = PlotWorld.safeSpawn(plots, index).y == center.y;
            plots.setBlockAndUpdate(in, Blocks.STONE.defaultBlockState());
            plots.setBlockAndUpdate(in.above(), Blocks.STONE.defaultBlockState());
            boolean onTop = PlotWorld.safeSpawn(plots, index).y == center.y + 2;
            plots.setBlockAndUpdate(in, Blocks.AIR.defaultBlockState());
            plots.setBlockAndUpdate(in.above(), Blocks.AIR.defaultBlockState());
            report.check("손님은 빈 땅이면 바닥, 지어 둔 것이 있으면 그 위에 섬(블록 속에 안 낌)", ground && onTop);

            stranded.setGameMode(GameType.CREATIVE);
            stranded.getInventory().setItem(0, new ItemStack(Items.NETHERITE_BLOCK, 64));
            manager.onJoin(stranded);
            report.check("맡긴 기록 없이 부지 안에서 접속하면 빈 가방 · 서바이벌로 스폰에(창작 모드가 본 월드로 안 나감)",
                    stranded.gameMode() == GameType.SURVIVAL && stranded.getInventory().isEmpty()
                            && !stranded.teleports.isEmpty() && stranded.teleports.getLast().newLevel() != plots);

            lost.setGameMode(GameType.CREATIVE);
            lost.getInventory().setItem(0, new ItemStack(Items.NETHERITE_BLOCK, 64));
            manager.putVisitForTest(lost.getUUID(), new PlotManager.Visit(lost.getUUID(), index, false));
            boolean left = manager.leave(lost);
            report.check("나가기 — 돌려줄 기록을 못 읽어도 나가고, 창작 · 부지 물건은 안 나감",
                    left && lost.gameMode() == GameType.SURVIVAL && lost.getInventory().isEmpty() && manager.visit(lost.getUUID()) == null
                            && !lost.teleports.isEmpty() && lost.teleports.getLast().newLevel() != plots);
        } finally {
            manager.forgetForTest(host.getUUID());
            manager.forgetForTest(visitor.getUUID());
        }
    }

    private static InteractionResult use(Bot bot, ServerLevel level, BlockPos pos) {
        return UseBlockCallback.EVENT.invoker().interact(bot, level, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false));
    }
}
