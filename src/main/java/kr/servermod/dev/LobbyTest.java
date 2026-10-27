package kr.servermod.dev;

import kr.servermod.coin.CoinManager;
import kr.servermod.dev.SelfTest.Bot;
import kr.servermod.dev.SelfTest.Report;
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
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

import static kr.servermod.dev.ShopTest.fresh;

/**
 * /selftest lobby — 로비(본 월드 마을) 보호(10-21). 진짜 월드의 둑 모양({@code lobby_area.txt})이 맞는 자리를 덮는지, 관리자가 아닌
 * 사람이 안에서 부수기 · 놓기 · 괭이 · 양동이 · 갑옷 거치대를 못 하고 제작대(창이 열리는 블록) · 먹기는 되는지, 밖 · 부지 구역은
 * 상관없는지, 폭발이 안의 블록을 못 깨는지, 밖의 물이 흘러 들어오지 못하는지, 끄면 풀리는지 본다.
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

        // ---- 블록 우클릭 ----
        BlockPos table = in.east(2);
        set(level, placed, table, Blocks.CRAFTING_TABLE);
        BlockPos grass = in.west(2);
        set(level, placed, grass, Blocks.GRASS_BLOCK);
        set(level, placed, out, Blocks.STONE);

        report.check("로비에서 돌을 들고 돌 위에 놓기 — 막힘", use(bot, level, Items.STONE, in) == InteractionResult.FAIL);
        report.check("로비에서 돌을 들고 제작대 누르기(창 열기) — 됨", use(bot, level, Items.STONE, table) == InteractionResult.PASS);
        report.check("로비에서 괭이로 잔디 갈기 — 막힘", use(bot, level, Items.IRON_HOE, grass) == InteractionResult.FAIL);
        report.check("로비에서 뼛가루 — 막힘", use(bot, level, Items.BONE_MEAL, grass) == InteractionResult.FAIL);
        report.check("로비에서 빵을 들고 땅 누르기 — 막지 않음(먹기)", use(bot, level, Items.BREAD, in) == InteractionResult.PASS);
        report.check("밖에서 돌 놓기 — 상관없음", use(bot, level, Items.STONE, out) == InteractionResult.PASS);

        // ---- 양동이(쓰기) — 위에서 아래 돌을 내려다본다 ----
        // pick 은 지난 틱 자리 · 각도로 본다 — snapTo 가 둘 다 맞춘다
        bot.snapTo(in.getX() + 0.5, Y + 2, in.getZ() + 0.5, 0, 90);
        bot.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.WATER_BUCKET));
        InteractionResult bucket = UseItemCallback.EVENT.invoker().interact(bot, level, InteractionHand.MAIN_HAND);
        bot.snapTo(out.getX() + 0.5, Y + 2, out.getZ() + 0.5, 0, 90);
        InteractionResult bucketOut = UseItemCallback.EVENT.invoker().interact(bot, level, InteractionHand.MAIN_HAND);
        report.check("물 양동이: 로비 안은 막힘(" + bucket + "), 밖은 상관없음(" + bucketOut + ")",
                bucket == InteractionResult.FAIL && bucketOut == InteractionResult.PASS);
        bot.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);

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
