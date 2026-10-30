package kr.servermod.dev;

import kr.servermod.ServerMod;
import kr.servermod.dev.SelfTest.Bot;
import kr.servermod.dev.SelfTest.Report;
import kr.servermod.story.Difficulty;
import kr.servermod.story.StoryChapter;
import kr.servermod.story.StoryManager;
import kr.servermod.story.StoryMode;
import kr.servermod.story.StoryWindow;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameType;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * 원정 스토리 모드 — 더 해 본 시험(10-29 사용자 "시험 몇개 더"):
 * <ul>
 *   <li>{@code storyhard}: 난이도마다 "최대 인챈트(네더라이트 보호 IV 갑옷 · 날카로움 V 네더라이트 검)로 좀비를 몇 번 때려 잡나 ·
 *       좀비에게 몇 번 맞으면 쓰러지나" — 서버 난이도(진짜 서버 easy)를 따라 바닐라 계산 그대로</li>
 *   <li>{@code storyduo}: 진짜 접속 두 명 — 방 만들기 · 참가 · 방장 시작 · 둘 다 확인 → 같은 설산 · 한 명이 목표 → 둘 다 다음 단계 → 둘 다 돌아가기</li>
 *   <li>{@code storyrestart1} / {@code storyrestart2}: 스토리 모드 중 서버를 껐다 켜고 같은 이름으로 다시 접속 → 새 판 · 지금 단계 자리 · 모험 모드,
 *       돌아가기 → 들어가기 전 자리 · 서바이벌</li>
 * </ul>
 */
final class StoryLiveTest {

    private StoryLiveTest() {
    }

    // =========================
    // 하드코어 체감 — 숫자로
    // =========================

    static int hard(CommandSourceStack source, StoryManager story) {

        StoryFixture.chapterOne(story);
        Report report = new Report(source);
        MinecraftServer server = source.getServer();
        StoryMode mode = story.mode();
        story.forceOpen(1);
        mode.standIn(null);

        for (Difficulty difficulty : Difficulty.values()) {
            UUID id = UUID.randomUUID();
            Bot outside = new Bot(server.overworld(), id, "HardTest");
            story.reset(id);
            outside.setGameMode(GameType.SURVIVAL);
            StoryMode.Run run = mode.enter(List.of(outside), 1, difficulty, false);
            if (run == null) {
                report.check(difficulty.label + " 판 열림", false);
                continue;
            }
            ServerLevel level = run.level();
            Bot bot = new Bot(level, id, "HardTest");
            bot.vulnerable = true;
            mode.standIn(bot);
            bot.snapTo(-1690.5, 93, 1978.5, 0, 0);
            equip(bot, level);

            Zombie zombie = EntityTypes.ZOMBIE.create(level, EntitySpawnReason.COMMAND);
            zombie.snapTo(-1689.5, 93, 1978.5, 0, 0);
            level.addFreshEntity(zombie);

            // 좀비가 한 번 때림 — 무적 시간이 없게 한 번만 재고 나눈다
            bot.setHealth(bot.getMaxHealth());
            bot.invulnerableTime = 0;
            zombie.doHurtTarget(level, bot);
            float taken = bot.getMaxHealth() - bot.getHealth();

            // 최대 인챈트 검으로 한 번(꽉 찬 공격) — 네더라이트 검 8 + 날카로움 V 3 = 11
            float before = zombie.getHealth();
            zombie.invulnerableTime = 0;
            zombie.hurtServer(level, bot.damageSources().playerAttack(bot), 11F);
            float dealt = before - zombie.getHealth();

            int toKill = dealt <= 0 ? -1 : (int) Math.ceil(zombie.getMaxHealth() / dealt);
            int toDie = taken <= 0 ? -1 : (int) Math.ceil(bot.getMaxHealth() / taken);
            String text = String.format("%s: 좀비 한 대 %.2f 피해 → %d번 맞으면 쓰러짐 · 내 한 대 %.2f → 좀비를 %d번에 잡음",
                    difficulty.label, taken, toDie, dealt, toKill);
            ServerMod.LOGGER.info("[하드코어 체감] {} (서버 난이도 {})", text, level.getDifficulty().getSerializedName());
            report.check(text, dealt > 0 && taken > 0);

            zombie.discard();
            mode.exit(bot, StoryMode.Reason.LEFT);
            story.reset(id);
        }
        mode.standIn(null);
        return report.finish("원정 난이도 숫자");
    }

    private static void equip(Bot bot, ServerLevel level) {
        Holder<Enchantment> protection = level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.PROTECTION);
        Item[] armor = {Items.NETHERITE_HELMET, Items.NETHERITE_CHESTPLATE, Items.NETHERITE_LEGGINGS, Items.NETHERITE_BOOTS};
        EquipmentSlot[] slots = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
        for (int i = 0; i < armor.length; i++) {
            ItemStack stack = new ItemStack(armor[i]);
            stack.enchant(protection, 4);
            bot.setItemSlot(slots[i], stack);
        }
    }

    // =========================
    // 진짜 접속 두 명 — 멀티 방 한 판
    // =========================

    static int duo(CommandSourceStack source, StoryManager story) {

        StoryFixture.chapterOne(story);
        MinecraftServer server = source.getServer();
        List<ServerPlayer> players = new ArrayList<>(server.getPlayerList().getPlayers());
        if (players.size() < 2) {
            ServerMod.LOGGER.info("[selftest] FAIL 두 명이 접속해 있어야 함({})", players.size());
            return 0;
        }
        ServerPlayer a = players.get(0);
        ServerPlayer b = players.get(1);
        story.forceOpen(1);
        for (ServerPlayer player : List.of(a, b)) {
            if (StoryMode.active(player)) {
                story.mode().exit(player, StoryMode.Reason.LEFT);
            }
            StoryFixture.fresh(story, player.getUUID());
            command(server, "gamemode survival " + player.getName().getString());
        }
        command(server, "time set noon");
        command(server, "weather clear");
        command(server, "tp " + a.getName().getString() + " -66.5 70 154.5 -90 5");
        command(server, "tp " + b.getName().getString() + " -66.5 70 156.5 -90 5");

        SelfTest.later(60, story::keepNpcsAndProps);
        SelfTest.later(100, () -> {
            press(a, StoryWindow.Action.CREATE, Difficulty.HARD.ordinal());
            StoryWindow.open(a, story);
            note(server, a, "방 만들기");
        });
        SelfTest.later(160, () -> {
            int room = story.rooms().roomOf(a.getUUID()) == null ? -1 : story.rooms().roomOf(a.getUUID()).id();
            press(b, StoryWindow.Action.JOIN, room);
            StoryWindow.open(b, story);
            note(server, a, "참가 — 방장 화면");
            note(server, b, "참가 — 참가한 사람 화면");
        });
        SelfTest.later(240, () -> {
            a.closeContainer();
            b.closeContainer();
            int session = StoryWindow.begin(a, StoryWindow.GATE);
            StoryWindow.handle(a, new StoryWindow.Action(session, StoryWindow.Action.ROOM_START, 0));
        });
        SelfTest.later(270, () -> {
            note(server, a, "방장 시작 — 확인 창");
            note(server, b, "방장 시작 — 확인 창");
        });
        SelfTest.later(330, () -> {
            for (ServerPlayer player : List.of(a, b)) {
                int session = StoryWindow.begin(player, StoryWindow.CONFIRM);
                StoryWindow.handle(player, new StoryWindow.Action(session, StoryWindow.Action.CONFIRM, 1));
            }
        });
        SelfTest.later(460, () -> {
            Report report = new Report(source);
            StoryMode.Run run = story.mode().runOf(a);
            report.check("둘 다 같은 판 · 멀티 · 어려움 · 같은 설산 월드", run != null && run == story.mode().runOf(b) && run.multi
                    && run.difficulty == Difficulty.HARD && a.level() == run.level() && b.level() == run.level());
            report.check("둘 다 모험 모드 · 1장 1단계", a.gameMode() == GameType.ADVENTURE && b.gameMode() == GameType.ADVENTURE
                    && story.step(a.getUUID(), 1) == 0 && story.step(b.getUUID(), 1) == 0);
            report.finish("원정 멀티 — 출발");
            note(server, a, "같은 설산 — A");
            note(server, b, "같은 설산 — B");
        });
        SelfTest.later(540, () -> {
            StoryMode.Run run = story.mode().runOf(a);
            if (run != null) {
                command(server, "execute in " + run.level().dimension().identifier() + " run tp " + a.getName().getString() + " -1683 119 1939 180 -5");
            }
        });
        SelfTest.later(620, () -> {
            Report report = new Report(source);
            report.check("A 가 기슭에 가면 B 도 2단계", story.step(a.getUUID(), 1) == 1 && story.step(b.getUUID(), 1) == 1);
            report.finish("원정 멀티 — 같이 진행");
            note(server, b, "B 화면 — A 가 목표를 함");
        });
        SelfTest.later(700, () -> {
            for (ServerPlayer player : List.of(a, b)) {
                int session = StoryWindow.begin(player, StoryWindow.EXIT);
                StoryWindow.handle(player, new StoryWindow.Action(session, StoryWindow.Action.EXIT, 0));
            }
        });
        SelfTest.later(820, () -> {
            Report report = new Report(source);
            report.check("둘 다 돌아옴 · 본 월드 · 서바이벌 · 판 닫힘", !StoryMode.active(a) && !StoryMode.active(b)
                    && a.level() == server.overworld() && b.level() == server.overworld()
                    && a.gameMode() == GameType.SURVIVAL && b.gameMode() == GameType.SURVIVAL && story.mode().openRuns() == 0);
            report.finish("원정 멀티 — 돌아옴");
            note(server, a, "돌아옴 — A");
            note(server, b, "돌아옴 — B");
            for (ServerPlayer player : List.of(a, b)) {
                story.reset(player.getUUID());
            }
        });
        for (int i = 0; i < 4; i++) {
            final int n = i;
            SelfTest.later(900 + i * 40, () -> {
                note(server, a, "끝 " + n);
                note(server, b, "끝 " + n);
            });
        }
        return 1;
    }

    private static void press(ServerPlayer player, int action, int value) {
        int session = StoryWindow.begin(player, StoryWindow.GATE);
        StoryWindow.handle(player, new StoryWindow.Action(session, action, value));
    }

    // =========================
    // 서버를 껐다 켜도
    // =========================

    /** 1부 — 스토리 모드로 들어가 2단계까지(기슭 가기). 이대로 서버를 끈다. */
    static int restart1(CommandSourceStack source, StoryManager story) {

        StoryFixture.chapterOne(story);
        MinecraftServer server = source.getServer();
        story.forceOpen(1);
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (StoryMode.active(player)) {
                story.mode().exit(player, StoryMode.Reason.LEFT);
            }
            StoryFixture.fresh(story, player.getUUID());
            command(server, "gamemode survival " + player.getName().getString());
            command(server, "tp " + player.getName().getString() + " -66.5 70 154.5 -90 5");
            SelfTest.later(40, () -> {
                int session = StoryWindow.begin(player, StoryWindow.GATE);
                StoryWindow.handle(player, new StoryWindow.Action(session, StoryWindow.Action.START, Difficulty.NORMAL.ordinal()));
            });
            SelfTest.later(160, () -> {
                StoryMode.Run run = story.mode().runOf(player);
                if (run != null) {
                    command(server, "execute in " + run.level().dimension().identifier() + " run tp " + player.getName().getString()
                            + " -1683 119 1939 180 -5");
                }
            });
            SelfTest.later(260, () -> {
                Report report = new Report(source);
                report.check(player.getName().getString() + " 스토리 모드 · 2단계에서 서버를 끔", StoryMode.active(player)
                        && story.step(player.getUUID(), 1) == 1);
                report.finish("원정 재시작 1부");
            });
            for (int i = 0; i < 10; i++) {
                final int n = i;
                SelfTest.later(300 + i * 30, () -> note(server, player, "1부 " + n));
            }
        }
        return 1;
    }

    /** 2부 — 다시 켠 서버에 접속한 사람: 새 판 · 지금 단계 자리 · 모험 모드인지, 돌아가기 → 들어가기 전 자리 · 서바이벌. */
    static int restart2(CommandSourceStack source, StoryManager story) {

        StoryFixture.chapterOne(story);
        MinecraftServer server = source.getServer();
        story.forceOpen(1);
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            Report report = new Report(source);
            StoryMode.Run run = story.mode().runOf(player);
            StoryChapter chapter = story.chapter(1);
            report.check(player.getName().getString() + " 다시 접속 → 아직 스토리 모드 · 새 판 월드 안 · 모험 모드 · 2단계 그대로",
                    StoryMode.active(player) && run != null && player.level() == run.level()
                            && player.gameMode() == GameType.ADVENTURE && story.step(player.getUUID(), 1) == 1);
            report.check("캠프 자리(1단계에 warp 가 없어서 장의 캠프)", chapter != null
                    && player.position().distanceToSqr(chapter.camp().x(), chapter.camp().y(), chapter.camp().z()) < 4);
            report.finish("원정 재시작 2부 — 접속");
            note(server, player, "다시 켠 서버 — 이어서");
            SelfTest.later(100, () -> {
                int session = StoryWindow.begin(player, StoryWindow.EXIT);
                StoryWindow.handle(player, new StoryWindow.Action(session, StoryWindow.Action.EXIT, 0));
            });
            SelfTest.later(200, () -> {
                Report back = new Report(source);
                back.check(player.getName().getString() + " 돌아가기 → 들어가기 전 자리(-66.5, 70, 154.5) · 서바이벌 — 지금 "
                                + player.level().dimension().identifier() + " " + player.blockPosition().toShortString() + " " + player.gameMode(),
                        !StoryMode.active(player) && player.level() == server.overworld()
                                && player.position().distanceToSqr(-66.5, 70, 154.5) < 1 && player.gameMode() == GameType.SURVIVAL);
                back.finish("원정 재시작 2부 — 돌아감");
                note(server, player, "본 월드 원래 자리");
                story.reset(player.getUUID());
            });
            for (int i = 0; i < 9; i++) {
                final int n = i;
                SelfTest.later(260 + i * 30, () -> note(server, player, "2부 " + n));
            }
        }
        return 1;
    }

    private static void note(MinecraftServer server, ServerPlayer player, String text) {
        command(server, "tellraw " + player.getName().getString() + " {\"text\":\"[시험] " + text + "\",\"color\":\"gray\"}");
    }

    private static void command(MinecraftServer server, String command) {
        server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(), command);
    }
}
