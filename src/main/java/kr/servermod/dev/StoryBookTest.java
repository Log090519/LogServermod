package kr.servermod.dev;

import kr.servermod.ServerMod;
import kr.servermod.coin.CoinManager;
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
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.pattern.BlockInWorld;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

/**
 * 프롤로그 준비(10-29) — 난이도 없는 장 · 이야기 물건(지도 · 일기장 · 채집 가위 · 등불 기름) · 지도 단서 풀림 · 항아리 → 기름.
 * 난파선 장치(10-30) — 얼어붙은 선원 → 녹슨 열쇠 → 선장실 철문 · 일기장 읽기 · 멀티 전용 레버 문 · 한 번 받는 덤 상자.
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
                 "objective": {"type": "inspect", "world": "expedition", "pos": [-1686, 94, 1981], "text": "얼어붙은 선원"},
                 "reward": {"items": [{"item": "log_servermod:rusty_key"}]}},
                {"objective": {"type": "inspect", "world": "expedition", "pos": [-1684, 94, 1981], "item": "log_servermod:rusty_key",
                               "text": "선장실 문"}},
                {"objective": {"type": "read", "item": "log_servermod:story_diary", "text": "일기장 읽기"}},
                {"objective": {"type": "deliver", "item": "log_servermod:lamp_oil", "count": 1, "npc": "scientist", "text": "등불 기름"}}
              ],
              "lever_pairs": [{"levers": [[-1680, 94, 1981], [-1678, 94, 1981]], "door": [-1676, 94, 1981], "multi": true, "window": 40}],
              "bonuses": [{"id": "cargo", "pos": [-1674, 94, 1981], "reward": {"leaves": 500}, "text": "누군가 숨겨 둔 잎 주머니."}]
            }
            """;

    private StoryBookTest() {
    }

    static int run(CommandSourceStack source, StoryManager story, CoinManager coins) throws Exception {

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
        UUID third = UUID.randomUUID();
        BlockPos leverA = new BlockPos(-1680, 94, 1981);
        BlockPos leverB = new BlockPos(-1678, 94, 1981);
        BlockPos cargo = new BlockPos(-1676, 94, 1981);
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
            story.unlockForTest(id);
            bot.setGameMode(GameType.SURVIVAL);
            bot.snapTo(-60.5, 70, 150.5, 0, 0);
            StoryWindow.Payload gate = StoryWindow.payload(bot, StoryWindow.begin(bot, StoryWindow.GATE), StoryWindow.GATE, true, "", false);
            report.check("원정대장 창: 「프롤로그 · 시험 프롤로그」 · 난이도 -1(칸 숨김)",
                    gate.line().equals("프롤로그 · 시험 프롤로그") && gate.difficulty() == -1);
            // 도전 과제를 안 한 사람(10-31 사용자) — 창은 열리지만 시작 · 방 생성이 꺼지고 까닭이 보인다
            Bot lockBot = new Bot(level, java.util.UUID.randomUUID(), "LockBot");
            StoryWindow.Payload shut = StoryWindow.payload(lockBot, StoryWindow.begin(lockBot, StoryWindow.GATE), StoryWindow.GATE, true, "", false);
            report.check("도전 과제 [다이아몬드로 날 감싸줘] 없으면 못 떠남 — 시작 꺼짐 · 까닭 한 줄", gate.canGo() && !shut.canGo()
                    && shut.note().equals(kr.servermod.story.StoryManager.LOCKED_TEXT));

            Bot other = new Bot(level, partner, "BookPal");
            story.reset(partner);
            story.unlockForTest(partner);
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

            // ---- 얼어붙은 선원 → 녹슨 열쇠 → 선장실 철문
            ArmorStand stand = new ArmorStand(snow, -1686 + 0.5, 94, 1981 + 0.5);
            snow.addFreshEntity(stand);
            InteractionResult used = UseEntityCallback.EVENT.invoker().interact(in, snow, InteractionHand.MAIN_HAND, stand, null);
            ItemStack key = find(in, ModItems.RUSTY_KEY);
            report.check("얼어붙은 선원(갑옷 거치대) 조사 → 녹슨 열쇠 1(내 것)", used == InteractionResult.SUCCESS && story.step(id, 0) == 2
                    && key != null && key.getCount() == 1 && id.equals(StoryItems.owner(key)));

            BlockPos door = new BlockPos(-1684, 94, 1981);
            placeDoor(snow, door);
            if (key != null) {
                in.getInventory().removeItemNoUpdate(in.getInventory().findSlotMatchingItem(key));
            }
            story.items().ensure(in);
            report.check("문 단계에서 열쇠를 잃어버리면 다시 받음", count(in, ModItems.RUSTY_KEY) == 1);
            ItemStack again = find(in, ModItems.RUSTY_KEY);
            if (again != null) {
                in.getInventory().removeItemNoUpdate(in.getInventory().findSlotMatchingItem(again));
            }
            InteractionResult locked = useBlock(in, snow, door);
            report.check("열쇠 없이 철문 → 안 열림 · 단계 그대로", locked == InteractionResult.SUCCESS && story.step(id, 0) == 2
                    && !opened(snow, door));
            story.items().ensure(in);
            useBlock(in, snow, door.above());
            report.check("열쇠로 철문(위쪽 칸을 눌러도) → 열림 · 열쇠 씀",story.step(id, 0) == 3 && opened(snow, door) && count(in, ModItems.RUSTY_KEY) == 0);
            story.items().ensure(in);
            report.check("쓴 열쇠는 다시 안 줌", count(in, ModItems.RUSTY_KEY) == 0);

            // ---- 일기장 읽기
            story.onRead(in, ModItems.STORY_MAP);
            report.check("지도를 펴도 일기장 단계는 그대로", story.step(id, 0) == 3);
            story.onRead(in, ModItems.STORY_DIARY);
            report.check("일기장 읽기 → 다음 단계", story.step(id, 0) == 4);

            // ---- 화물칸 레버(혼자) · 덤 상자
            placeDoor(snow, cargo);
            report.check("혼자 판: 둘째 레버는 아무 일 없음 · 첫 레버 하나로 화물칸 열림(10-31 사용자 \"싱글은 레버 하나\")",
                    story.pullLever(in, leverB) && !opened(snow, cargo) && story.pullLever(in, leverA) && opened(snow, cargo));
            BlockPos chest = new BlockPos(-1674, 94, 1981);
            snow.setBlockAndUpdate(chest, Blocks.CHEST.defaultBlockState());
            coins.createPlayer(id, "BookBot"); // 진짜 사람은 접속할 때 장부 줄이 생긴다
            long before = coins.getCoins(id);
            InteractionResult first = useBlock(in, snow, chest);
            long after = coins.getCoins(id);
            InteractionResult second = useBlock(in, snow, chest);
            report.check("덤 상자 → +500잎 · 두 번째는 안 줌", first == InteractionResult.SUCCESS && second == InteractionResult.SUCCESS
                    && after == before + 500 && coins.getCoins(id) == after);

            // ---- 원정 땅에서 생긴 것 · 내 물건(11-05 사용자 — 원정 물건은 본 월드로 안 나온다)
            ItemEntity driedKelp = new ItemEntity(snow, in.getX(), in.getY(), in.getZ(), new ItemStack(Items.DRIED_KELP, 3));
            snow.addFreshEntity(driedKelp);
            in.getInventory().add(driedKelp.getItem().copy());
            driedKelp.discard();
            ItemEntity mine = new ItemEntity(snow, in.getX(), in.getY(), in.getZ(), new ItemStack(Items.DIAMOND, 2));
            mine.setThrower(in);
            snow.addFreshEntity(mine);
            in.getInventory().add(mine.getItem().copy());
            mine.discard();
            ItemEntity thrown2 = in.drop(new ItemStack(Items.EMERALD, 4), true);
            if (thrown2 != null) {
                in.getInventory().add(thrown2.getItem().copy());
                thrown2.discard();
            }

            // ---- 기름 납품 → 끝 → 가위 걷음 · 지도 · 일기장은 남음
            story.talk(in, "scientist");
            report.check("기름 납품 → 프롤로그 끝 · 채집 가위 걷음 · 지도 · 일기장 남음", story.done(id, 0)
                    && count(in, ModItems.HARVEST_SHEARS) == 0 && count(in, ModItems.LAMP_OIL) == 0
                    && count(in, ModItems.STORY_MAP) == 1 && count(in, ModItems.STORY_DIARY) == 1);
            report.check("끝낸 장은 단서도 그대로", story.unlockedClues(id).contains(1));
            mode.exit(in, StoryMode.Reason.DONE);
            report.check("나온 뒤에도 가위는 다시 안 줌", !StoryMode.active(in) && count(in, ModItems.HARVEST_SHEARS) == 0);
            report.check("나오면 지도 · 일기장 · 원정에서 생긴 말린 켈프가 사라짐", count(in, ModItems.STORY_MAP) == 0
                    && count(in, ModItems.STORY_DIARY) == 0 && count(in, Items.DRIED_KELP) == 0);
            report.check("내가 버렸다 주운 물건은 그대로", count(in, Items.DIAMOND) == 2 && count(in, Items.EMERALD) == 4);

            // ---- 업데이트 전에 들고 나온 옛 지도 · 일기장
            kr.servermod.backpack.Backpack.unlock(in);
            stow(in, StoryItems.stack(ModItems.STORY_MAP, 1, in));
            in.getEnderChestInventory().setItem(0, StoryItems.stack(ModItems.STORY_DIARY, 1, in));
            in.getEnderChestInventory().setItem(1, new ItemStack(Items.GOLD_INGOT, 5));
            in.getInventory().add(StoryItems.stack(ModItems.STORY_DIARY, 1, in));
            story.items().ensure(in);
            NonNullList<ItemStack> bag = kr.servermod.backpack.Backpack.items(in);
            report.check("본 월드의 옛 지도 · 일기장을 가방 · 배낭 · 엔더 상자에서 걷음(다른 물건은 그대로)", count(in, ModItems.STORY_DIARY) == 0
                    && bag.stream().noneMatch(stack -> stack.is(ModItems.STORY_MAP)) && bag.get(1).is(Items.DIAMOND)
                    && in.getEnderChestInventory().getItem(0).isEmpty() && in.getEnderChestInventory().getItem(1).getCount() == 5);
            ItemEntity old = new ItemEntity(level, in.getX(), in.getY(), in.getZ(), StoryItems.stack(ModItems.STORY_MAP, 1, in));
            level.addFreshEntity(old);
            story.items().giveBack(old);
            report.check("본 월드에 떨어진 옛 지도는 돌아오지 않고 사라짐", old.isRemoved() && count(in, ModItems.STORY_MAP) == 0);

            // ---- 다음 원정에 들어가면 다시 받음
            StoryMode.Run rerun = mode.enter(List.of(in), 0, Difficulty.NORMAL, false);
            report.check("다시 원정에 들어가면 지도 · 일기장을 다시 받음", rerun != null && StoryMode.active(in)
                    && count(in, ModItems.STORY_MAP) == 1 && count(in, ModItems.STORY_DIARY) == 1);
            mode.exit(in, StoryMode.Reason.LEFT);
            report.check("중간에 나와도 다시 사라짐", !StoryMode.active(in) && count(in, ModItems.STORY_MAP) == 0
                    && count(in, ModItems.STORY_DIARY) == 0);

            // ---- 멀티 판: 서로 다른 두 사람이 레버를 같이 당겨야 열림
            story.reset(third);
            story.unlockForTest(third);
            mode.standIn(null);
            Bot pal = new Bot(level, partner, "BookPal");
            Bot tri = new Bot(level, third, "BookTri");
            mode.standIn(pal);
            mode.standIn(tri);
            StoryMode.Run multi = mode.enter(List.of(pal, tri), 0, Difficulty.NORMAL, true);
            report.check("두 사람 멀티 판", multi != null && multi.multi);
            if (multi != null) {
                ServerLevel ice = multi.level();
                Bot a = new Bot(ice, partner, "BookPal");
                Bot b = new Bot(ice, third, "BookTri");
                mode.standIn(a);
                mode.standIn(b);
                placeDoor(ice, cargo);
                story.pullLever(a, leverA);
                story.pullLever(a, leverB);
                boolean alone = opened(ice, cargo);
                story.pullLever(b, leverA);
                report.check("멀티: 한 사람이 둘 다 당기면 안 열림 · 다른 사람이 같이 당기면 열림", !alone && opened(ice, cargo));
                mode.exit(a, StoryMode.Reason.LEFT);
                mode.exit(b, StoryMode.Reason.LEFT);
            }
        } finally {
            mode.standIn(null);
            story.reset(id);
            story.reset(partner);
            story.reset(third);
            coins.setCoins(id, 0);
            Files.deleteIfExists(file);
            story.reload();
        }
        report.check("시험 0장 지움 — 모드 안 프롤로그로 돌아감", story.chapter(0) == null || story.chapter(0).title().equals("미상의 지도, 새로운 모험"));
        return report.finish("프롤로그 준비");
    }

    private static void placeDoor(ServerLevel level, BlockPos pos) {
        level.setBlockAndUpdate(pos.below(), Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(pos, Blocks.IRON_DOOR.defaultBlockState());
        level.setBlockAndUpdate(pos.above(), Blocks.IRON_DOOR.defaultBlockState().setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
    }

    private static boolean opened(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        return state.is(Blocks.IRON_DOOR) && state.getValue(DoorBlock.OPEN);
    }

    private static InteractionResult useBlock(Bot bot, ServerLevel level, BlockPos pos) {
        return UseBlockCallback.EVENT.invoker().interact(bot, level, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false));
    }

    /** 가방의 지도를 배낭으로 — 사람은 배낭 창에서 옮기지만 원정 중엔 창이 안 열려서 붙인 데이터에 바로 넣는다. */
    private static void stow(Bot bot, ItemStack stack) {
        NonNullList<ItemStack> items = kr.servermod.backpack.Backpack.items(bot);
        items.set(0, stack);
        items.set(1, new ItemStack(Items.DIAMOND));
        bot.setAttached(kr.servermod.backpack.Backpack.CONTENTS, net.minecraft.world.item.component.ItemContainerContents.fromItems(items));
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
