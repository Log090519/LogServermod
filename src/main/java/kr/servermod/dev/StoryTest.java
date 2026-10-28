package kr.servermod.dev;

import kr.servermod.coin.CoinManager;
import kr.servermod.dev.SelfTest.Bot;
import kr.servermod.dev.SelfTest.Report;
import kr.servermod.story.StoryChapter;
import kr.servermod.story.StoryManager;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.UUID;

/**
 * 원정 이야기(10-27) — 시험용 1장을 가짜 플레이어로 처음부터 끝까지: 원정대장 우클릭으로 시작 → 능선 가기 → 깃발 조사(블록 우클릭) →
 * 좀비 2마리(돼지는 안 셈) → 눈덩이 3개 납품(2개로는 안 됨) → 끝 대사 · 잎 · 망원경, 다시 말 걸어도 보상 또 없음.
 * (16칸 안 같이 싸운 사람 인정은 가짜 플레이어가 월드에 안 올라가 시험 못 함 — 진짜 접속에서 본다.)
 */
final class StoryTest {

    private StoryTest() {
    }

    static int run(CommandSourceStack source, StoryManager story, CoinManager coins) {

        Report report = new Report(source);
        ServerLevel level = source.getServer().overworld();
        StoryChapter chapter = story.chapter(1);

        report.check("1장 읽음(단계 4 · 주민 원정대장)", chapter != null && chapter.steps().size() == 4 && chapter.npcs().containsKey("captain"));
        if (chapter == null) {
            return report.finish("원정 이야기");
        }

        story.forceOpen(1);
        StoryChapter.Npc npc = chapter.npcs().get("captain");
        BlockPos flag = chapter.props().getFirst().pos();
        level.getChunkAt(npc.blockPos());
        level.getChunkAt(flag);
        story.keepNpcsAndProps();

        List<Villager> captains = new java.util.ArrayList<>(level.getEntities(EntityTypeTest.forClass(Villager.class),
                v -> v.entityTags().contains("log_servermod_story_captain")));
        report.check("원정대장이 캠프 자리에 하나(안 움직임 · 안 다침)", captains.size() == 1 && captains.getFirst().isNoAi()
                && captains.getFirst().isInvulnerable() && captains.getFirst().distanceToSqr(npc.x(), npc.y(), npc.z()) < 1);
        report.check("깃발 소품이 놓임", net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(level.getBlockState(flag).getBlock()).getPath().equals("red_banner"));
        if (captains.isEmpty()) {
            return report.finish("원정 이야기");
        }

        UUID id = UUID.randomUUID();
        Bot bot = new Bot(level, id, "StoryBot");
        coins.createPlayer(id, "StoryBot");
        long before = coins.getCoins(id);
        story.reset(id);
        bot.snapTo(npc.x() - 2, npc.y(), npc.z(), -90, 0);

        InteractionResult talked = UseEntityCallback.EVENT.invoker().interact(bot, level, InteractionHand.MAIN_HAND, captains.getFirst(), null);
        report.check("원정대장 우클릭 → 1장 시작(1단계)", talked.consumesAction() && story.step(id, 1) == 0);

        story.checkGo(bot);
        report.check("능선 밖에서는 안 넘어감", story.step(id, 1) == 0);
        StoryChapter.Place ridge = chapter.places().get("north_ridge");
        bot.snapTo(ridge.x(), ridge.y(), ridge.z(), 0, 0);
        story.checkGo(bot);
        report.check("북쪽 능선에 가면 2단계 · 잎 +500", story.step(id, 1) == 1 && coins.getCoins(id) == before + 500);

        report.check("다른 블록 우클릭은 상관없음", !story.inspect(bot, flag.east()) && story.step(id, 1) == 1);
        InteractionResult inspected = UseBlockCallback.EVENT.invoker().interact(bot, level, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(flag), Direction.UP, flag, false));
        report.check("깃발 우클릭(로비 보호 안에서도) → 3단계 · 잎 +500", inspected.consumesAction() && story.step(id, 1) == 2
                && coins.getCoins(id) == before + 1000);

        bot.snapTo(npc.x() - 2, npc.y(), npc.z() - 6, 0, 0);
        kill(level, bot, EntityTypes.PIG);
        report.check("돼지는 안 셈", story.step(id, 1) == 2);
        kill(level, bot, EntityTypes.ZOMBIE);
        report.check("좀비 1마리 — 아직 3단계", story.step(id, 1) == 2);
        kill(level, bot, EntityTypes.ZOMBIE);
        report.check("좀비 2마리 → 4단계 · 잎 +500", story.step(id, 1) == 3 && coins.getCoins(id) == before + 1500);

        bot.getInventory().add(new ItemStack(Items.SNOWBALL, 2));
        story.talk(bot, "captain");
        report.check("눈덩이 2개로는 안 됨(그대로 가짐)", story.step(id, 1) == 3 && bot.getInventory().countItem(Items.SNOWBALL) == 2);
        bot.getInventory().add(new ItemStack(Items.SNOWBALL, 1));
        story.talk(bot, "captain");
        report.check("눈덩이 3개 납품 → 1장 끝 · 눈덩이 가져감 · 잎 +3,000 · 망원경", story.done(id, 1)
                && bot.getInventory().countItem(Items.SNOWBALL) == 0 && coins.getCoins(id) == before + 4500
                && bot.getInventory().countItem(Items.SPYGLASS) == 1);

        story.talk(bot, "captain");
        report.check("끝난 뒤 다시 말 걸어도 보상 또 없음", coins.getCoins(id) == before + 4500 && bot.getInventory().countItem(Items.SPYGLASS) == 1);

        story.forget(id);
        report.check("나갔다 와도(DB) 끝난 걸로 남음", story.done(id, 1));

        story.reset(id);
        coins.setCoins(id, 0);
        return report.finish("원정 이야기");
    }

    /**
     * 진짜 접속 시험(storylive)용 — 접속한 사람을 시험용 1장 처음부터 끝까지 차례로 진행시킨다(장면 사이 4초). 클라이언트는 채팅이 올 때마다 찍는다.
     */
    static int showForPlayers(CommandSourceStack source, StoryManager story) {

        var server = source.getServer();
        story.forceOpen(1);

        for (net.minecraft.server.level.ServerPlayer player : server.getPlayerList().getPlayers()) {
            String name = player.getName().getString();
            Runnable tpCaptain = () -> command(server, "tp " + name + " -66.5 70 154.5 -90 5");
            story.reset(player.getUUID());
            command(server, "time set noon");
            command(server, "weather clear");
            command(server, "gamemode survival " + name);
            tpCaptain.run();
            SelfTest.later(40, story::keepNpcsAndProps);
            SelfTest.later(80, () -> story.talk(player, "captain"));
            SelfTest.later(160, () -> {
                int y = player.level().getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, -62, 108);
                command(server, "tp " + name + " -61.5 " + y + " 108.5 180 15");
            });
            SelfTest.later(240, () -> {
                command(server, "tp " + name + " -57.5 70 160.5 -90 20");
                story.inspect(player, new BlockPos(-55, 70, 160));
            });
            SelfTest.later(320, () -> {
                for (int i = 0; i < 2; i++) {
                    Mob zombie = EntityTypes.ZOMBIE.create(player.level(), EntitySpawnReason.COMMAND);
                    zombie.snapTo(player.getX() + 3, player.getY(), player.getZ() + i, 90, 0);
                    player.level().addFreshEntity(zombie);
                    zombie.hurtServer(player.level(), player.damageSources().playerAttack(player), 1000F);
                }
            });
            SelfTest.later(400, () -> {
                tpCaptain.run();
                player.getInventory().add(new ItemStack(Items.SNOWBALL, 3));
                story.talk(player, "captain");
            });
            SelfTest.later(480, () -> server.getCommands().performPrefixedCommand(player.createCommandSourceStack(), "원정"));
        }
        return 1;
    }

    private static void command(net.minecraft.server.MinecraftServer server, String command) {
        server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(), command);
    }

    private static void kill(ServerLevel level, Bot bot, EntityType<? extends Mob> type) {
        Mob mob = type.create(level, EntitySpawnReason.COMMAND);
        if (mob == null) {
            return;
        }
        mob.snapTo(bot.getX() + 1, bot.getY(), bot.getZ(), 0, 0);
        level.addFreshEntity(mob);
        mob.hurtServer(level, bot.damageSources().playerAttack(bot), 1000F);
    }
}
