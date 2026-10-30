package kr.servermod.dev;

import kr.servermod.ServerMod;
import kr.servermod.dev.SelfTest.Bot;
import kr.servermod.dev.SelfTest.Report;
import kr.servermod.enchant.ModItems;
import kr.servermod.story.Difficulty;
import kr.servermod.story.StoryBook;
import kr.servermod.story.StoryChapter;
import kr.servermod.story.StoryItems;
import kr.servermod.story.StoryManager;
import kr.servermod.story.StoryMode;
import kr.servermod.story.StoryRooms;
import kr.servermod.story.StoryWindow;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.pattern.BlockInWorld;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

/**
 * 프롤로그 준비(10-29) — 난이도 없는 장 · 이야기 물건(지도 · 일기장 · 채집 가위 · 등불 기름) · 지도 단서 풀림 · 항아리 → 기름.
 * 진짜 프롤로그 장은 아직 없어서(마을 맵 기다림) 시험용 0장을 config 에 잠깐 써 넣고 읽었다가 지운다.
 */
final class StoryBookTest {

    private static final String PROLOGUE = """
            {
              "chapter": 0, "title": "시험 프롤로그", "opens": "2026-10-01", "start_npc": "captain",
              "difficulty": false,
              "land": {"template": "expedition", "border": [-1683, 1939, 200], "biome": "frozen_ocean"},
              "camp":{"world": "expedition", "pos": [-1690.5, 93, 1978.5], "yaw": 180},
              "places": [{"id": "wreck", "world": "expedition", "pos": [-1683, 119, 1939], "radius": 8}],
              "breaks": [{"block": "decorated_pot", "item": "log_servermod:lamp_oil", "count": 1}],
              "steps": [
                {"dialog": [["", "얼음 밑, 검은 배 그림자가 보인다."]],
                 "objective": {"type": "go", "place": "wreck", "text": "난파선 찾기"},
                 "reward": {"items": [{"item": "log_servermod:story_map"}, {"item": "log_servermod:story_diary"},
                                      {"item": "log_servermod:harvest_shears"}]}},
                {"dialog": [["별지기 박사 주민", "이미 풀 수 있는 단서는 몇 개 풀어뒀어."]], "clue": 1,
                 "warp": {"world": "expedition", "pos": [-1690.5, 93, 1978.5], "yaw": 180, "border": [-1690, 1978, 100]},
                 "objective": {"type": "deliver", "item": "log_servermod:lamp_oil", "count": 1, "npc": "scientist", "text": "등불 기름"}}
              ]
            }
            """;

    private StoryBookTest() {
    }

    static int run(CommandSourceStack source, StoryManager story) throws Exception {

        Report report = new Report(source);
        Path dir = FabricLoader.getInstance().getConfigDir().resolve(ServerMod.MOD_ID + "-story");
        Path file = dir.resolve("chapter_00.json");
        boolean hadFile = Files.exists(file);
        if (hadFile) {
            report.check("config 에 진짜 0장이 이미 있음 — 시험 건너뜀", false);
            return report.finish("프롤로그 준비");
        }
        Files.createDirectories(dir);
        Files.writeString(file, PROLOGUE);
        story.reload();

        StoryMode mode = story.mode();
        ServerLevel level = source.getServer().overworld();
        UUID id = UUID.randomUUID();
        UUID partner = UUID.randomUUID();
        try {
            StoryChapter prologue = story.chapter(0);
            report.check("0장 읽음 — 난이도 없음 · 항아리 규칙 · 2단계에 단서 1", prologue != null && !prologue.difficulty()
                    && prologue.breaks().size() == 1 && prologue.steps().get(1).clue() == 1 && story.clues().size() == 12);
            if (prologue == null) {
                return report.finish("프롤로그 준비");
            }
            mode.standIn(null);

            // ---- 난이도 없는 창 · 방
            Bot bot = new Bot(level, id, "BookBot");
            story.reset(id);
            bot.setGameMode(GameType.SURVIVAL);
            bot.snapTo(-60.5, 70, 150.5, 0, 0);
            StoryWindow.Payload gate = StoryWindow.payload(bot, StoryWindow.begin(bot, StoryWindow.GATE), StoryWindow.GATE, true, "", false);
            report.check("원정대장 창: 「프롤로그 · 시험 프롤로그」 · 난이도 -1(칸 숨김)",
                    gate.line().equals("프롤로그 · 시험 프롤로그") && gate.difficulty() == -1);

            Bot other = new Bot(level, partner, "BookPal");
            story.reset(partner);
            mode.standIn(other);
            StoryWindow.handle(other, new StoryWindow.Action(StoryWindow.begin(other, StoryWindow.GATE), StoryWindow.Action.CREATE,
                    Difficulty.HARDCORE.ordinal()));
            StoryRooms.Room room = story.rooms().roomOf(partner);
            report.check("방 이름에 난이도 없음 — 「BookPal의 프롤로그 파티」", room != null && room.name().equals("BookPal의 프롤로그 파티"));
            StoryWindow.handle(other, new StoryWindow.Action(StoryWindow.begin(other, StoryWindow.GATE), StoryWindow.Action.LEAVE, 0));

            int session = StoryWindow.begin(bot, StoryWindow.GATE);
            StoryWindow.handle(bot, new StoryWindow.Action(session, StoryWindow.Action.START, Difficulty.HARDCORE.ordinal()));
            StoryMode.Run run = mode.runOf(bot);
            report.check("하드코어로 보내도 보통으로 들어감", run != null && run.difficulty == Difficulty.NORMAL
                    && mode.difficulty(bot) == Difficulty.NORMAL);
            if (run == null) {
                return report.finish("프롤로그 준비");
            }
            ServerLevel snow = run.level();
            report.check("장의 땅 — 경계가 장 파일 그대로(중심 -1683, 1939 · 200칸)", snow.getWorldBorder().getSize() == 200
                    && snow.getWorldBorder().getCenterX() == -1683 && snow.getWorldBorder().getCenterZ() == 1939);
            Bot in = new Bot(snow, id, "BookBot");
            mode.standIn(in);
            report.check("시작 전엔 풀린 단서 없음", story.unlockedClues(id).isEmpty());

            // ---- 물건 받기
            StoryChapter.Place wreck = prologue.places().get("wreck");
            in.snapTo(wreck.x(), wreck.y(), wreck.z(), 0, 0);
            story.checkGo(in);
            ItemStack map = find(in, ModItems.STORY_MAP);
            report.check("난파선 → 지도 · 일기장 · 채집 가위(내 것으로 적힘)", story.step(id, 0) == 1 && map != null
                    && id.equals(StoryItems.owner(map)) && find(in, ModItems.STORY_DIARY) != null && find(in, ModItems.HARVEST_SHEARS) != null);
            report.check("2단계에 닿음 → 단서 1 풀림", story.unlockedClues(id).equals(java.util.Set.of(1)));
            report.check("2단계 데려가기 → 그 자리로 · 경계도 옮김(-1690, 1978 · 100칸)", in.teleports.getLast().position()
                    .distanceToSqr(-1690.5, 93, 1978.5) < 0.01 && snow.getWorldBorder().getSize() == 100
                    && snow.getWorldBorder().getCenterX() == -1690 && snow.getWorldBorder().getCenterZ() == 1978);

            StoryBook.Payload book = StoryBook.payload(in, StoryBook.MAP, story);
            report.check("지도 창: 12개 · 1번만 뜻이 감 · 2번은 모양만", book.clues().size() == 12 && book.clues().get(0).unlocked()
                    && book.clues().get(0).meaning().startsWith("북극성") && !book.clues().get(1).unlocked()
                    && book.clues().get(1).meaning().isEmpty() && book.clues().get(1).shape().equals("봉우리 셋 위의 눈송이"));

            // ---- 채집 가위 · 항아리
            ItemStack shears = find(in, ModItems.HARVEST_SHEARS);
            BlockPos at = new BlockPos(-1688, 94, 1981);
            snow.setBlockAndUpdate(at, Blocks.KELP.defaultBlockState());
            boolean kelp = shears != null && shears.get(DataComponents.CAN_BREAK).test(new BlockInWorld(snow, at, false));
            snow.setBlockAndUpdate(at, Blocks.STONE.defaultBlockState());
            boolean stone = shears != null && shears.get(DataComponents.CAN_BREAK).test(new BlockInWorld(snow, at, false));
            report.check("채집 가위: 켈프는 캘 수 있고 돌은 못 캠", kelp && !stone);

            snow.setBlockAndUpdate(at, Blocks.DECORATED_POT.defaultBlockState());
            BlockState pot = snow.getBlockState(at);
            boolean vanilla = PlayerBlockBreakEvents.BEFORE.invoker().beforeBlockBreak(snow, in, at, pot, snow.getBlockEntity(at));
            ItemStack oil = find(in, ModItems.LAMP_OIL);
            report.check("항아리 캐기 → 바닐라 드롭 막고 등불 기름 1(내 것) · 항아리 없어짐", !vanilla && snow.getBlockState(at).isAir()
                    && oil != null && oil.getCount() == 1 && id.equals(StoryItems.owner(oil)));

            // ---- 버려도 돌아옴 · 잃어버려도 다시
            int slot = in.getInventory().findSlotMatchingItem(map);
            ItemStack thrown = in.getInventory().removeItemNoUpdate(slot);
            ItemEntity entity = new ItemEntity(snow, in.getX(), in.getY(), in.getZ(), thrown);
            snow.addFreshEntity(entity);
            story.items().giveBack(entity);
            report.check("버린 지도 → 바닥에서 사라지고 가방으로", entity.isRemoved() && find(in, ModItems.STORY_MAP) != null);

            ItemEntity nobody = new ItemEntity(snow, in.getX(), in.getY(), in.getZ(), new ItemStack(ModItems.STORY_DIARY));
            snow.addFreshEntity(nobody);
            story.items().giveBack(nobody);
            report.check("주인 없는 이야기 물건이 떨어지면 지움", nobody.isRemoved());

            in.getInventory().removeItemNoUpdate(in.getInventory().findSlotMatchingItem(find(in, ModItems.STORY_DIARY)));
            story.items().ensure(in);
            report.check("일기장을 잃어버려도 다시 받음(한 권만)", count(in, ModItems.STORY_DIARY) == 1 && count(in, ModItems.STORY_MAP) == 1);

            // ---- 기름 납품 → 끝 → 가위 걷음 · 지도 · 일기장은 남음
            story.talk(in, "scientist");
            report.check("기름 납품 → 프롤로그 끝 · 채집 가위 걷음 · 지도 · 일기장 남음", story.done(id, 0)
                    && count(in, ModItems.HARVEST_SHEARS) == 0 && count(in, ModItems.LAMP_OIL) == 0
                    && count(in, ModItems.STORY_MAP) == 1 && count(in, ModItems.STORY_DIARY) == 1);
            report.check("끝낸 장은 단서도 그대로", story.unlockedClues(id).contains(1));
            mode.exit(in, StoryMode.Reason.DONE);
            report.check("나온 뒤에도 가위는 다시 안 줌", !StoryMode.active(in) && count(in, ModItems.HARVEST_SHEARS) == 0);
        } finally {
            mode.standIn(null);
            story.reset(id);
            story.reset(partner);
            Files.deleteIfExists(file);
            story.reload();
        }
        report.check("시험 0장 지움", story.chapter(0) == null);
        return report.finish("프롤로그 준비");
    }

    private static ItemStack find(Bot bot, Item item) {
        for (int i = 0; i < bot.getInventory().getContainerSize(); i++) {
            if (bot.getInventory().getItem(i).is(item)) {
                return bot.getInventory().getItem(i);
            }
        }
        return null;
    }

    private static int count(Bot bot, Item item) {
        int total = 0;
        for (int i = 0; i < bot.getInventory().getContainerSize(); i++) {
            if (bot.getInventory().getItem(i).is(item)) {
                total += bot.getInventory().getItem(i).getCount();
            }
        }
        return total;
    }
}
