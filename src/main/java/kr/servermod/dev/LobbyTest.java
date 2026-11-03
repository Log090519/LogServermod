package kr.servermod.dev;

import kr.servermod.coin.CoinManager;
import kr.servermod.dev.SelfTest.Bot;
import kr.servermod.dev.SelfTest.Report;
import kr.servermod.enchant.ModItems;
import kr.servermod.lobby.LobbyProtection;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.permissions.LevelBasedPermissionSet;
import net.minecraft.server.players.ServerOpListEntry;
import net.minecraft.world.level.block.piston.PistonStructureResolver;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

import static kr.servermod.dev.ShopTest.fresh;

/**
 * /selftest lobby — 로비(본 월드 마을) 보호(10-21). 진짜 월드의 둑 모양({@code lobby_area.txt})이 맞는 자리를 덮는지, 관리자가 아닌
 * 사람이 안에서 부수기 · 놓기 · 괭이 · 양동이(둑 밖 물 너머로 붓기도) · 갑옷 거치대 · 블록 우클릭(마법부여대 · 다락문 · 책장 · 상자 ·
 * 제작대 · 문, 11-01)을 못 하고 먹기는 되는지, 밖 · 부지 구역은 상관없는지, 폭발이 안의 블록을 못 깨는지, 밖의 물이 흘러 들어오지
 * 못하는지, 끄면 풀리는지 본다.
 *
 * <p>개발 월드는 진짜 월드와 땅이 달라서 y 200 하늘에 블록을 놓고 시험한 뒤 치운다.
 */
final class LobbyTest {

    private static final int Y = 200;

    private LobbyTest() {
    }

    static int run(CommandSourceStack source, CoinManager coins) {

        Report report = new Report(source);
        ServerLevel level = source.getServer().overworld();
        List<BlockPos> placed = new ArrayList<>();

        // ---- 모양(진짜 월드 기준 좌표) ----
        report.check("모양: 월드 스폰(-109, 154) · 북쪽 둑 꼭대기(-100, 107) · 서쪽 옛 부지 주민 건물(-147, 155) · 동쪽 둑 발치(-29, 150) · "
                        + "남쪽 둑(-60, 204)은 안",
                LobbyProtection.inArea(-109, 154) && LobbyProtection.inArea(-100, 107) && LobbyProtection.inArea(-147, 155)
                        && LobbyProtection.inArea(-29, 150) && LobbyProtection.inArea(-60, 204));
        report.check("모양: 둑 바깥 북(-100, 100) · 서(-160, 155) · 동(-25, 150) · 남(-60, 209) · 서남 둥근 귀퉁이 바깥(-150, 195)은 밖",
                !LobbyProtection.inArea(-100, 100) && !LobbyProtection.inArea(-160, 155) && !LobbyProtection.inArea(-25, 150)
                        && !LobbyProtection.inArea(-60, 209) && !LobbyProtection.inArea(-150, 195));
        report.check("낚시터(10-24): 다리(-212, 208) · 발판(-212, 204) · 계단 통로(-226, 214) · 낚시꾼 방(-226, 226)은 안, "
                        + "앞바다(-212, 200) · 다리 남쪽 물(-212, 216) · 다리와 통로 사이(-223, 208) · 마을과의 사이(-170, 200)는 밖",
                LobbyProtection.inArea(-212, 208) && LobbyProtection.inArea(-212, 204) && LobbyProtection.inArea(-226, 214)
                        && LobbyProtection.inArea(-226, 226) && !LobbyProtection.inArea(-212, 200) && !LobbyProtection.inArea(-212, 216)
                        && !LobbyProtection.inArea(-223, 208) && !LobbyProtection.inArea(-170, 200));
        report.check("옛 부지 32칸 자리(-60, 150)도 둑 사이 잔디(-38, 150)도 지킨다(10-27 부지 폐지)",
                LobbyProtection.protects(level, new BlockPos(-60, Y, 150)) && LobbyProtection.protects(level, new BlockPos(-38, Y, 150)));
        ServerLevel nether = source.getServer().getLevel(Level.NETHER);
        report.check("본 월드만 — 네더의 같은 좌표는 상관없음",
                nether == null || !LobbyProtection.protects(nether, new BlockPos(-109, 70, 154)));

        BlockPos in = new BlockPos(-109, Y, 154);
        BlockPos out = new BlockPos(-175, Y, 154);
        level.getChunk(in);
        level.getChunk(out);

        Bot bot = fresh(level, coins, 0, in.above(2));

        // ---- 밭 밟기(10-24) — 로비 밭은 흙으로 안 바뀌고, 둑 밖(야생)은 바닐라대로 ----
        for (BlockPos farm : List.of(in.below(), out.below())) {
            set(level, placed, farm, Blocks.FARMLAND);
            Blocks.FARMLAND.fallOn(level, Blocks.FARMLAND.defaultBlockState(), farm, bot, 3.0);
        }
        report.check("밭 밟기: 로비 밭은 그대로 · 둑 밖 밭은 흙으로(바닐라)",
                level.getBlockState(in.below()).is(Blocks.FARMLAND) && level.getBlockState(out.below()).is(Blocks.DIRT));

        // ---- 부수기 ----
        set(level, placed, in, Blocks.STONE);
        set(level, placed, out, Blocks.STONE);
        bot.setPos(in.getX() + 0.5, Y + 1, in.getZ() + 0.5);
        bot.gameMode.destroyBlock(in);
        bot.setPos(out.getX() + 0.5, Y + 1, out.getZ() + 0.5);
        bot.gameMode.destroyBlock(out);
        report.check("로비 안 돌은 못 부수고, 밖 돌은 부순다",
                level.getBlockState(in).is(Blocks.STONE) && level.getBlockState(out).isAir());

        // ---- 높이: 바닥(y 45) 밑은 야생처럼 캔다(11-03 사용자 "스폰 보호에 y 제한이 없어서 아래쪽 블럭이 안 캐진대") ----
        int floor = LobbyProtection.floor();
        BlockPos deep = new BlockPos(in.getX(), floor - 1, in.getZ());
        BlockPos atFloor = new BlockPos(in.getX(), floor, in.getZ());
        set(level, placed, deep, Blocks.STONE);
        set(level, placed, atFloor, Blocks.STONE);
        bot.setPos(in.getX() + 0.5, floor - 3, in.getZ() + 0.5);
        bot.gameMode.destroyBlock(atFloor);
        bot.gameMode.destroyBlock(deep);
        report.check("높이: 바닥 y " + floor + "(기본 " + LobbyProtection.DEFAULT_FLOOR + ")부터 지킴 — y " + floor + " 돌은 못 부수고, y " + (floor - 1)
                        + " 돌은 부순다 · 낚시꾼 방 바닥(y 50) · 마을 땅(y 70)은 지킴",
                floor == LobbyProtection.DEFAULT_FLOOR && level.getBlockState(atFloor).is(Blocks.STONE) && level.getBlockState(deep).isAir()
                        && LobbyProtection.protects(level, new BlockPos(-226, 50, 226)) && LobbyProtection.protects(level, new BlockPos(-109, 70, 154))
                        && !LobbyProtection.protects(level, new BlockPos(-109, 12, 154)));
        LobbyProtection.setFloor(floor + 10);
        boolean moved = !LobbyProtection.protects(level, atFloor) && LobbyProtection.protects(level, atFloor.above(10));
        LobbyProtection.setFloor(floor);
        report.check("/로비보호 바닥 <y> 로 바닥을 옮김 · 되돌림", moved && LobbyProtection.protects(level, atFloor));

        // ---- 블록 우클릭 — 바닐라 스폰 보호처럼 전부 막힘(11-01 사용자: 마법부여대 · 다락문 · 책장이 OP 없이 됐다) ----
        BlockPos table = in.east(2);
        set(level, placed, table, Blocks.CRAFTING_TABLE);
        BlockPos grass = in.west(2);
        set(level, placed, grass, Blocks.GRASS_BLOCK);
        set(level, placed, out, Blocks.STONE);
        BlockPos enchanting = in.north(2);
        set(level, placed, enchanting, Blocks.ENCHANTING_TABLE);
        BlockPos trapdoor = in.south(2);
        set(level, placed, trapdoor, Blocks.OAK_TRAPDOOR);
        BlockPos bookshelf = in.north(2).east(2);
        set(level, placed, bookshelf, Blocks.CHISELED_BOOKSHELF);
        BlockPos chest = in.south(2).east(2);
        set(level, placed, chest, Blocks.CHEST);
        BlockPos door = in.north(2).west(2);
        set(level, placed, door, Blocks.OAK_DOOR);
        BlockPos beacon = in.south(2).west(2);
        set(level, placed, beacon, Blocks.BEACON);
        BlockPos outTrapdoor = out.north(2);
        set(level, placed, outTrapdoor, Blocks.OAK_TRAPDOOR);

        report.check("로비에서 돌을 들고 돌 위에 놓기 — 막힘", use(bot, level, Items.STONE, in) == InteractionResult.FAIL);
        report.check("로비에서 돌을 들고 제작대 누르기 — 막힘(창도 안 열림, 11-01)", use(bot, level, Items.STONE, table) == InteractionResult.FAIL);
        List<String> opened = new ArrayList<>();
        for (BlockPos target : List.of(enchanting, trapdoor, bookshelf, chest, table, beacon)) {
            if (use(bot, level, Items.AIR, target) != InteractionResult.FAIL) {
                opened.add(level.getBlockState(target).getBlock().getName().getString());
            }
        }
        report.check("로비에서 빈손으로 마법부여대 · 다락문 · 조각된 책장 · 상자 · 제작대 · 신호기 누르기 — 전부 막힘"
                + (opened.isEmpty() ? "" : "(안 막힌 것: " + String.join(", ", opened) + ")"), opened.isEmpty());
        // 문은 열린다(11-02 사용자) — 빈손 · 무언가 든 손 모두. 웅크린 채 블록을 들고 누르면 놓기라 막힘
        report.check("로비에서 문은 열림(빈손 · 빵) · 웅크려 돌 들고 누르면 막힘", use(bot, level, Items.AIR, door) == InteractionResult.PASS
                && use(bot, level, Items.BREAD, door) == InteractionResult.PASS && sneakUse(bot, level, Items.STONE, door) == InteractionResult.FAIL);
        report.check("로비에서 빵을 들고 상자 누르기 — 막힘(들고 누르면 열리던 길)", use(bot, level, Items.BREAD, chest) == InteractionResult.FAIL);
        // 보조 손 강화석 · 망치 창도 로비에선 못 연다(11-03 사용자 "보조손 저거도 막아둬") — 마법부여대 · 모루 가로채기가 로비 보호로 넘긴다
        BlockPos anvil = in.south(4);
        set(level, placed, anvil, Blocks.ANVIL);
        bot.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(ModItems.ENCHANT_STONE));
        InteractionResult stoneTable = use(bot, level, Items.IRON_SWORD, enchanting);
        bot.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(ModItems.REINFORCE_HAMMER));
        InteractionResult hammerAnvil = use(bot, level, Items.IRON_SWORD, anvil);
        bot.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
        report.check("로비에서 보조 손 강화석 → 마법부여대(" + stoneTable + ") · 망치 → 모루(" + hammerAnvil + ") — 창 안 열리고 막힘",
                stoneTable == InteractionResult.FAIL && hammerAnvil == InteractionResult.FAIL);
        report.check("로비에서 괭이로 잔디 갈기 — 막힘", use(bot, level, Items.IRON_HOE, grass) == InteractionResult.FAIL);
        report.check("로비에서 뼛가루 — 막힘", use(bot, level, Items.BONE_MEAL, grass) == InteractionResult.FAIL);
        report.check("로비에서 발광 열매 · 당근(먹을 것이면서 블록) 놓기 — 막힘",
                use(bot, level, Items.GLOW_BERRIES, in) == InteractionResult.FAIL
                        && use(bot, level, Items.CARROT, grass) == InteractionResult.FAIL);
        report.check("밖에서 돌 놓기 · 빈손으로 다락문 — 상관없음", use(bot, level, Items.STONE, out) == InteractionResult.PASS
                && use(bot, level, Items.AIR, outTrapdoor) == InteractionResult.PASS);

        // ---- 양동이(쓰기) — 위에서 아래 돌을 내려다본다 ----
        // pick 은 지난 틱 자리 · 각도로 본다 — snapTo 가 둘 다 맞춘다
        bot.snapTo(in.getX() + 0.5, Y + 2, in.getZ() + 0.5, 0, 90);
        bot.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.WATER_BUCKET));
        InteractionResult bucket = UseItemCallback.EVENT.invoker().interact(bot, level, InteractionHand.MAIN_HAND);
        bot.snapTo(out.getX() + 0.5, Y + 2, out.getZ() + 0.5, 0, 90);
        InteractionResult bucketOut = UseItemCallback.EVENT.invoker().interact(bot, level, InteractionHand.MAIN_HAND);
        report.check("물 양동이: 로비 안은 막힘(" + bucket + "), 밖은 상관없음(" + bucketOut + ")",
                bucket == InteractionResult.FAIL && bucketOut == InteractionResult.PASS);
        bot.snapTo(in.getX() + 0.5, Y + 2, in.getZ() + 0.5, 0, 90);
        report.check("빈 양동이 · 수련잎도 로비 안은 막힘, 빵 · 당근 먹기(쓰기)는 그대로",
                useItem(bot, level, Items.BUCKET) == InteractionResult.FAIL && useItem(bot, level, Items.LILY_PAD) == InteractionResult.FAIL
                        && useItem(bot, level, Items.BREAD) == InteractionResult.PASS
                        && useItem(bot, level, Items.CARROT) == InteractionResult.PASS);

        // ---- 물 양동이: 둑 밖 물을 지나 둑 안을 겨눔(11-01 사용자 "스폰 구역에서 물이 설치되는데 회수는 안 됨") ----
        // 물 양동이는 물을 지나 보는데(ClipContext.Fluid.NONE) 예전 검사는 "아무 물"에 멈추는 한 줄만 봐서, 둑 밖 물에 맞으면 밖으로 알고
        // 놓게 뒀다. 동쪽 둑 끝 칸 위에 빈 칸, 그 바로 바깥에 물 근원(바닥 · 벽으로 가둠) — 바깥 하늘에서 서쪽 아래 45도로 물 너머 둑 안 돌 윗면을 본다
        int sz = 150;
        int se = LobbyProtection.eastEdge(sz);
        int sy = Y + 30;
        level.getChunk(new BlockPos(se + 3, sy, sz));
        BlockPos target = new BlockPos(se, sy - 1, sz);
        set(level, placed, target, Blocks.STONE);
        set(level, placed, new BlockPos(se + 1, sy - 1, sz), Blocks.STONE);
        set(level, placed, new BlockPos(se + 1, sy, sz - 1), Blocks.STONE);
        set(level, placed, new BlockPos(se + 1, sy, sz + 1), Blocks.STONE);
        set(level, placed, new BlockPos(se + 2, sy, sz), Blocks.STONE);
        set(level, placed, new BlockPos(se + 1, sy, sz), Blocks.WATER);
        placed.add(target.above());
        bot.snapTo(se + 2.5, sy + 2.0 - bot.getEyeHeight(), sz + 0.5, 90, 45);
        Vec3 eye = bot.getEyePosition();
        Vec3 end = eye.add(bot.getLookAngle().scale(bot.blockInteractionRange()));
        BlockHitResult throughWater = level.clip(new ClipContext(eye, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, bot));
        BlockHitResult atWater = level.clip(new ClipContext(eye, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.ANY, bot));
        BlockPos pour = throughWater.getBlockPos().relative(throughWater.getDirection());
        bot.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.WATER_BUCKET));
        InteractionResult overWater = UseItemCallback.EVENT.invoker().interact(bot, level, InteractionHand.MAIN_HAND);
        bot.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        report.check("물 양동이: 둑 밖 물(" + atWater.getBlockPos().toShortString() + ") 너머 둑 안(" + pour.toShortString()
                        + ")에 붓기 — 막힘(" + overWater + ")",
                throughWater.getBlockPos().equals(target) && atWater.getBlockPos().equals(new BlockPos(se + 1, sy, sz))
                        && LobbyProtection.protects(level, pour) && overWater == InteractionResult.FAIL);

        // ---- 갑옷 거치대 ----
        ArmorStand stand = EntityTypes.ARMOR_STAND.create(level, EntitySpawnReason.COMMAND);
        stand.setPos(in.getX() + 0.5, Y + 1, in.getZ() + 0.5);
        level.addFreshEntity(stand);
        InteractionResult hitStand = AttackEntityCallback.EVENT.invoker().interact(bot, level, InteractionHand.MAIN_HAND, stand, null);
        report.check("로비의 갑옷 거치대는 못 때림", hitStand == InteractionResult.FAIL);
        stand.discard();

        // ---- 폭발 ----
        BlockPos boom = in.above(5);
        BlockPos boomOut = out.above(5);
        int lobbyBefore = ring(level, placed, boom);
        int outBefore = ring(level, placed, boomOut);
        level.explode(null, boom.getX() + 0.5, boom.getY() + 0.5, boom.getZ() + 0.5, 4f, Level.ExplosionInteraction.TNT);
        level.explode(null, boomOut.getX() + 0.5, boomOut.getY() + 0.5, boomOut.getZ() + 0.5, 4f, Level.ExplosionInteraction.TNT);
        int lobbyAfter = count(level, boom);
        int outAfter = count(level, boomOut);
        report.check("폭발: 로비 안 돌 " + lobbyBefore + " → " + lobbyAfter + "(그대로), 밖 돌 " + outBefore + " → " + outAfter + "(깨짐)",
                lobbyAfter == lobbyBefore && outAfter < outBefore);

        // ---- 피스톤: 둑 밖 피스톤이 로비 블록을 밀거나 끌지 못한다(10-22 보강) ----
        int pz = 150;
        int pe = LobbyProtection.eastEdge(pz);
        int py = Y + 20;
        level.getChunk(new BlockPos(pe + 6, py, pz));
        set(level, placed, new BlockPos(pe + 2, py, pz), Blocks.STONE);
        set(level, placed, new BlockPos(pe + 1, py, pz), Blocks.STONE);
        boolean pushIn = new PistonStructureResolver(level, new BlockPos(pe + 3, py, pz), Direction.WEST, true).resolve();
        set(level, placed, new BlockPos(pe + 5, py, pz), Blocks.STONE);
        boolean pushOut = new PistonStructureResolver(level, new BlockPos(pe + 6, py, pz), Direction.WEST, true).resolve();
        set(level, placed, new BlockPos(pe, py + 2, pz), Blocks.STONE);
        boolean pull = new PistonStructureResolver(level, new BlockPos(pe + 2, py + 2, pz), Direction.WEST, false).resolve();
        report.check("피스톤: 밖에서 둑 안으로 밀기 막힘(" + !pushIn + ") · 둑 안 블록 끌어오기 막힘(" + !pull + ") · 밖끼리는 그대로(" + pushOut + ")",
                !pushIn && !pull && pushOut);

        // ---- 바닐라 스폰 보호: 로비 보호가 켜져 있으면 끈다(10-22 보강 — 효과로 본다) ----
        // 운영자가 한 명도 없으면 바닐라가 스스로 꺼서, 시험용 가짜 운영자를 잠깐 넣는다(우리 봇은 운영자가 아님)
        Bot fakeOp = new Bot(level, java.util.UUID.randomUUID(), "LobbyFakeOp");
        var ops = source.getServer().getPlayerList().getOps();
        ops.add(new ServerOpListEntry(fakeOp.nameAndId(), LevelBasedPermissionSet.OWNER, false));
        try {
            BlockPos spawn = level.getRespawnData().pos();
            LobbyProtection.setOn(false);
            boolean vanilla = source.getServer().isUnderSpawnProtection(level, spawn, bot);
            LobbyProtection.setOn(true);
            boolean lobby = source.getServer().isUnderSpawnProtection(level, spawn, bot);
            report.check("바닐라 스폰 보호: 로비 보호를 끄면 스폰 자리가 보호됨(" + vanilla + "), 켜면 꺼짐(" + !lobby + ")",
                    vanilla && !lobby);
        } finally {
            ops.remove(fakeOp.nameAndId());
            LobbyProtection.setOn(true);
        }

        // ---- 끄면 풀림 ----
        LobbyProtection.setOn(false);
        boolean offOk = !LobbyProtection.protects(level, in) && use(bot, level, Items.STONE, in) == InteractionResult.PASS;
        LobbyProtection.setOn(true);
        report.check("끄면(/로비보호 끄기) 안에서도 막지 않고, 다시 켜면 막는다",
                offOk && LobbyProtection.protects(level, in));

        // ---- 물 흘러 들어오기(2초 뒤) — 동쪽 둑 발치 바깥에 물을 붓는다 ----
        int z = 150;
        int edge = LobbyProtection.eastEdge(z);
        BlockPos source0 = new BlockPos(edge + 2, Y + 10, z);
        level.getChunk(source0);
        // 막힌 물길(바닥 + 양옆 벽 + 양끝 마개) — 구멍이 있으면 물이 구멍 쪽으로만 흘러 시험이 안 된다
        for (int x = edge - 6; x <= edge + 6; x++) {
            for (int dz = -1; dz <= 1; dz++) {
                set(level, placed, new BlockPos(x, Y + 9, z + dz), Blocks.STONE);
                if (dz != 0 || x == edge - 6 || x == edge + 6) {
                    set(level, placed, new BlockPos(x, Y + 10, z + dz), Blocks.STONE);
                }
            }
        }
        set(level, placed, source0, Blocks.WATER);
        BlockPos inner = new BlockPos(edge, Y + 10, z);
        BlockPos outer = new BlockPos(edge + 1, Y + 10, z);
        placed.add(inner);
        placed.add(outer);
        for (int x = edge - 4; x < edge; x++) {
            placed.add(new BlockPos(x, Y + 10, z));
        }

        // 개발 서버는 사람이 없으면 청크가 안 돌아 물이 안 흐른다 — 물 칸마다 흐름 틱을 직접 몇 번 돌린다
        for (int round = 0; round < 6; round++) {
            for (int x = edge - 5; x <= edge + 5; x++) {
                BlockPos pos = new BlockPos(x, Y + 10, z);
                if (!level.getFluidState(pos).isEmpty()) {
                    level.getFluidState(pos).tick(level, pos, level.getBlockState(pos));
                }
            }
        }
        StringBuilder row = new StringBuilder();
        for (int x = edge - 2; x <= edge + 3; x++) {
            row.append(x).append(':').append(level.getFluidState(new BlockPos(x, Y + 10, z)).getAmount()).append(' ');
        }
        report.check("물: 밖(" + (edge + 1) + ")으로는 흐르고 둑 안(" + edge + ")으로는 안 흘러 들어옴 [" + row.toString().strip() + "]",
                !level.getFluidState(outer).isEmpty() && level.getFluidState(inner).isEmpty());

        // 안에서 안으로는 흐른다(분수 등)
        BlockPos innerSource = inner.west(3);
        set(level, placed, innerSource, Blocks.WATER);
        level.getFluidState(innerSource).tick(level, innerSource, level.getBlockState(innerSource));
        report.check("물: 둑 안에서 붓은 물은 안에서 흐른다", !level.getFluidState(innerSource.east()).isEmpty());

        for (BlockPos pos : placed) {
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2);
        }
        for (int x = edge - 6; x <= edge + 8; x++) {
            level.setBlock(new BlockPos(x, Y + 10, z), Blocks.AIR.defaultBlockState(), 2);
        }

        return report.finish("로비 보호");
    }

    private static InteractionResult use(Bot bot, ServerLevel level, net.minecraft.world.item.Item item, BlockPos target) {
        bot.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(item));
        BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(target).add(0, 0.5, 0), Direction.UP, target, false);
        InteractionResult result = UseBlockCallback.EVENT.invoker().interact(bot, level, InteractionHand.MAIN_HAND, hit);
        bot.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        return result;
    }

    /** 웅크린 채 들고 블록 누르기. */
    private static InteractionResult sneakUse(Bot bot, ServerLevel level, net.minecraft.world.item.Item item, BlockPos target) {
        bot.setShiftKeyDown(true);
        InteractionResult result = use(bot, level, item, target);
        bot.setShiftKeyDown(false);
        return result;
    }

    /** 손에 들고 "쓰기"(허공 · 물에 대고 우클릭) — 지금 바라보는 방향 그대로. */
    private static InteractionResult useItem(Bot bot, ServerLevel level, net.minecraft.world.item.Item item) {
        bot.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(item));
        InteractionResult result = UseItemCallback.EVENT.invoker().interact(bot, level, InteractionHand.MAIN_HAND);
        bot.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        return result;
    }

    private static void set(ServerLevel level, List<BlockPos> placed, BlockPos pos, net.minecraft.world.level.block.Block block) {
        level.setBlock(pos, block.defaultBlockState(), 3);
        placed.add(pos);
    }

    /** 가운데를 비운 3×3×3 돌 — 놓은 수. */
    private static int ring(ServerLevel level, List<BlockPos> placed, BlockPos center) {
        int n = 0;
        for (BlockPos pos : BlockPos.betweenClosed(center.offset(-1, -1, -1), center.offset(1, 1, 1))) {
            if (!pos.equals(center)) {
                set(level, placed, pos.immutable(), Blocks.STONE);
                n++;
            }
        }
        return n;
    }

    private static int count(ServerLevel level, BlockPos center) {
        int n = 0;
        for (BlockPos pos : BlockPos.betweenClosed(center.offset(-1, -1, -1), center.offset(1, 1, 1))) {
            if (level.getBlockState(pos).is(Blocks.STONE)) {
                n++;
            }
        }
        return n;
    }
}
