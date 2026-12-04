package kr.servermod.dev;

import kr.servermod.gui.Sounds;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.ParseResults;
import kr.servermod.ServerMod;
import kr.servermod.coin.CoinManager;
import kr.servermod.event.ChristmasTree;
import kr.servermod.event.TreeWindow;
import kr.servermod.event.TraderEvent;
import kr.servermod.event.TraderEventGui;
import kr.servermod.npc.NpcManager;
import kr.servermod.npc.NpcPosition;
import kr.servermod.npc.PlaceCommands;
import kr.servermod.mixin.ItemDisplayAccessor;
import kr.servermod.mixin.TextDisplayAccessor;
import kr.servermod.enchant.EnchantManager;
import kr.servermod.cosmetic.FootstepEffect;
import kr.servermod.cosmetic.FootstepManager;
import kr.servermod.enchant.ModItems;
import kr.servermod.gui.ChestGui;
import kr.servermod.name.NameColor;
import kr.servermod.name.NameStyleManager;
import kr.servermod.name.Title;
import kr.servermod.name.TitleCatalog;
import kr.servermod.pass.SeasonPass;
import kr.servermod.pass.SeasonPassGui;
import kr.servermod.pass.SeasonPassManager;
import kr.servermod.pass.SnowmanWand;
import kr.servermod.pass.WinterAura;
import kr.servermod.pass.WinterCosmetic;
import kr.servermod.pass.WinterCosmetics;
import kr.servermod.pass.WinterEntrance;
import kr.servermod.pass.WinterFootstep;
import kr.servermod.pass.WinterHead;
import kr.servermod.pass.WinterHeld;
import kr.servermod.pass.WinterWings;
import kr.servermod.quest.Difficulty;
import kr.servermod.quest.QuestData;
import kr.servermod.quest.QuestGui;
import kr.servermod.quest.QuestManager;
import kr.servermod.quest.QuestState;
import kr.servermod.pvp.PvpManager;
import kr.servermod.ranking.AdvancementTally;
import kr.servermod.ranking.LeafCrown;
import kr.servermod.ranking.RankingBoard;
import kr.servermod.reinforce.ReinforceManager;
import kr.servermod.shop.ShopManager;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.advancements.AdvancementProgress;
import net.minecraft.advancements.AdvancementType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.wanderingtrader.WanderingTrader;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;
import java.util.function.IntSupplier;

/**
 * 개발 서버 전용 자체 시험. 가짜 플레이어로 창 클릭·블록 놓기/캐기·부지 사고팔기를 실제 경로
 * 그대로 밟는다 — 사용자가 게임에 들어가 일일이 눌러 보지 않아도 되게(10-04).
 * 운영 서버에서는 등록조차 하지 않는다({@code isDevelopmentEnvironment}).
 *
 * <pre>
 * /selftest quest          납품(창 클릭) · 채굴에서 놓은 블록 제외 · [삼시세퀘](세 개를 다 깬 날이 모두 합쳐 30일)
 * /selftest pass           시즌패스 — 점수, 단계, 무료·유료 받기(창 클릭), 모두 받기,
 *                          겨울 꾸미기(받으면 바로 켜짐, 창에서 바꾸기·끄기, 입장 문구 바꿔치기),
 *                          손에 드는 것(귀속, 남의 가방에선 사라짐, 다시 꺼내기, 눈사람 세우고 녹이기 ·
 *                          눈 위에선 안 녹음 · 받침이 사라지면 떨어짐 · 눈 아닌 곳에 떨어지거나 칸이 막히면 찌그러짐),
 *                          머리 장식(머리 칸에 쓰는 것, 쓴 것도 가진 것으로 침, 남이 머리에 써도 사라짐),
 *                          플레이 시간 점수(잠수면 멈춤, 나갔다 와도 이어짐)
 * /selftest board          잎 순위판 — 받침대와 함께 세우기, 순위가 바뀌면 글자도 바뀜, [잎 부자] 넘기기
 * /selftest event          떠돌이 상인 — 부탁 후보(바닐라 도전 과제), 그날 깨면 보상, 한 번만, 하루 한 번, 5% 확률
 * /selftest tree           크리스마스 트리 기부 — 잎 빠짐·합계, 모자람·마감, 칭호, 단계 오르면 모델 바뀜, 미리보기
 * /selftest shop           상점 — 판매(1개·64개·전부, 구간별 값, 묶음, 잔돈), 구매(낱개·묶음·확인 창·잎 부족·가방 참), 가공, 진열품 못 빼 감
 * /selftest enchant        강화석 부여·마법부여대 창, 특별 인챈트 효과(캐기·베기·피해), 추가 강화(망치·레벨·최대·[대장장이]), 모루 레벨 유지
 * /selftest name           이름 색·칭호 — 창에서 사기·바꾸기·떼기, 잎 부족·이미 가짐·살 수 없는 것, 채팅·탭 이름, 지급·회수, DB 다시 읽기
 * /selftest ranking        시즌 순위판 — 퀘스트 깬 수 · 발전 과제 수 · 트리 기부, 처음엔 꺼져 있음, /순위판 아래 명령 한 벌
 * /selftest mending        수선 — 주민 거래 · 전리품에서 수선 금지, 갑옷의 바닐라 수선 → 특별 수선(misc · enchant 에서 떼어 냄, 11-25)
 * /selftest misc           주민 우클릭, 지팡이, 발자국 부적 창, 귀환 주문서(창·3초 뒤 이동·움직이거나 맞으면 취소·침대),
 *                          도를 넘은 행운, 폭죽 지팡이 폭죽은 아무도 안 다침, 주민이 제자리에 서 있는지
 * /selftest questwindow    퀘스트 창(10-10) — 창 내용·신호, 수락·납품·보상, 한 번에 하나·상태·멀리서·지난 창 거절
 * /selftest questopen      접속한 사람에게 퀘스트를 정해 주고 퀘스트 창 열기(진짜 접속 시험 questlive 용)
 * /selftest reinforcewindow 추가 강화 창(10-10) — 창 내용·신호, 강화(단계만큼 거둠), 지난 레벨·허용 밖·멀리서·지난 창 거절
 * /selftest reinforceopen  접속한 사람에게 효율 V 곡괭이·망치·레벨을 주고 추가 강화 창 열기(reinforcelive 용)
 * /selftest enchantwindow 특별 마법 부여 창(10-11) — 창 내용·신호, 부여(가공된 강화석부터·레벨 10), 멀리서·레벨 부족·지난 창 거절
 * /selftest enchantopen   접속한 사람에게 검·가공된 강화석·레벨을 주고 특별 마법 부여 창 열기(enchantlive 용)
 * /selftest tabopen       접속한 사람 옆에 마법부여대 · 모루를 놓고 바닐라 창을 차례로 열기(tablive 용 — 옆 탭, 11-17, 진짜 서버에선 안 함)
 * /selftest tabstage      접속한 사람 옆에 마법부여대 · 모루를 놓고 도구 · 강화석 · 망치 · 레벨만 준다(사람이 직접 눌러 봄 — tools/test/play.sh)
 * /selftest footstepwindow 발자국 창(10-11) — 창 내용·신호, 켜고 끄기·모양 고르기, 안 샀을 때·안 받은 발도장·지난 창 거절
 * /selftest footstepopen   접속한 사람에게 발자국 해금(footsteplive 용 — 창은 클라이언트가 인벤토리 단추로 연다)
 * /selftest footprintopen  접속한 사람에게 발자국·눈 장화 발도장 + 하늘 돌길(footprintlive 용, 진짜 서버에선 안 함)
 * /selftest pvp            대결장(10-14) — 밖에선 못 때림, 난투장(쓰러지면 밖으로 · 코인 · 10분 제한 · 금 블록 나가기),
 *                          결투(신청 · 수락 · 시작 신호 · 승패 코인 · 내 장비 / 같은 장비 맡기기 · 기권 · 나가기 · 꽉 참), 상점, 창 신호
 * /selftest pvpopen        접속한 사람에게 PVP 코인 30 · 대결장 창(pvplive 용, 진짜 서버에선 안 함)
 * /selftest pvpduo         접속한 진짜 클라이언트 둘에게 다이아 검 · PVP 코인 0 · 대결장 창, 난투가 끝나면 코인 · K/D 확인
 *                          (duoA · duoB 용 — 클라이언트 둘을 같이 띄운다, 진짜 서버에선 안 함)
 * /selftest smallwindows   귀환 주문서 · 떠돌이 상인 · 크리스마스 트리 창(10-12) — 고르기 · 기부 · 거절 · 신호
 * /selftest smallopen      접속한 사람에게 트리 → 8초 뒤 상인 → 16초 뒤 귀환 주문서 창(smalllive 용, 진짜 서버에선 안 함)
 * /selftest passwindow     시즌패스 창(10-11) — 창 내용·신호, 받기·모두 받기·겨울 꾸미기 켜기·끄기·꺼내기, 잠긴 줄·지난 창 거절
 * /selftest passgift       시즌패스 구매 혜택(11-08) — 발자국 또는 그 값의 잎, 한 번만, 오프라인 지급, 튜토리얼 중엔 미룸
 * /selftest passopen       접속한 사람에게 1,240점·유료 줄(passlive 용 — 창은 클라이언트가 인벤토리 단추로 연다, 진짜 서버에선 안 함)
 * </pre>
 *
 * 결과는 채팅과 로그에 {@code [selftest] PASS/FAIL} 로 찍힌다. 시간이 걸리는 것(반납한 도로가 되돌아오기, 귀환 주문서
 * 3초 뒤 이동 등)은 {@link #later} 로 몇 초 뒤 따로 확인해서 "(몇 초 뒤 확인)" 묶음으로 찍힌다 — 그래서 개발 서버는
 * 사람이 없어도 멈추지 않게 둔다({@code run/server.properties} 의 {@code pause-when-empty-seconds=0}).
 */
public final class SelfTest {

    private static final UUID BOT_ID = UUID.fromString("00000000-0000-0000-0000-00000005e1f7");
    private static final String BOT_NAME = "SelfTestBot";

    /** 시험용 부지 칸. 사이 도로는 x 78~81 (가운데 79·80 매끄러운 돌), z 62~77. */

    private SelfTest() {
    }

    /** 몇 틱 뒤에 할 확인(엔티티가 불러와지기를 기다릴 때 등). 서버 틱마다 하나씩 줄인다. */
    private static final List<Later> LATER = new ArrayList<>();

    private static final class Later {
        int ticks;
        final Runnable task;

        Later(int ticks, Runnable task) {
            this.ticks = ticks;
            this.task = task;
        }
    }

    static {
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (LATER.isEmpty()) {
                return;
            }
            List<Later> due = new ArrayList<>();
            for (Later each : LATER) {
                if (--each.ticks <= 0) {
                    due.add(each);
                }
            }
            LATER.removeAll(due);
            due.forEach(each -> {
                // 여기서 터지면 서버 틱 전체가 멈춘다 — 로그만 남기고 다음으로
                try {
                    each.task.run();
                } catch (RuntimeException e) {
                    ServerMod.LOGGER.error("[selftest] 몇 틱 뒤 확인이 도중에 멈췄습니다", e);
                }
            });
        });
    }

    /** 시험이 도중에 터지면 브리가디어가 "unexpected error" 한 줄만 남기고 삼킨다 — 어디서 터졌는지 로그에 남긴다. */
    /**
     * 창 시험 묶음 — 묶음 전체를 창 단추 처리 안({@link Sounds#duringAction})에서 돌리고, 그동안 서버가 딸깍을 내려 한 번이
     * 한 번이라도 있으면 실패(10-22 대결장 창 딸깍 두 번). 봇에겐 새 창이 안 열려(open 이 false) 여는 딸깍은 섞이지 않는다.
     */
    private static int windowGuarded(CommandSourceStack source, String what, IntSupplier test) {
        int before = Sounds.blockedClicks();
        int[] result = {0};
        Sounds.duringAction(() -> result[0] = guarded(source, what, test));
        int blocked = Sounds.blockedClicks() - before;
        Report sound = new Report(source);
        sound.check(what + ": 단추 처리 중 서버 딸깍 " + blocked + "번(0 이어야 — 클라이언트가 이미 딸깍)", blocked == 0);
        return sound.finish(what + " 소리") == 1 ? result[0] : 0;
    }

    private static int guarded(CommandSourceStack source, String what, IntSupplier test) {
        try {
            return test.getAsInt();
        } catch (RuntimeException e) {
            ServerMod.LOGGER.error("[selftest] {} 시험이 도중에 멈췄습니다", what, e);
            new Report(source).check(what + " 시험이 도중에 멈춤 — " + e, false);
            return 0;
        }
    }

    /** 이만큼 틱이 지난 뒤 서버 스레드에서 한다. */
    static void later(int ticks, Runnable task) {
        LATER.add(new Later(ticks, task));
    }

    /** 시험이 부르는 관리자들 — 시험이 늘 때마다 인자가 길어져서 하나로 묶었다(10-07). */
    public record Managers(QuestManager quests, CoinManager coins, SeasonPassManager pass,
                           NameStyleManager styles, SnowmanWand snowmen, RankingBoard boards, TraderEvent trader,
                           ChristmasTree christmasTree, ShopManager shop, EnchantManager enchanting,
                           ReinforceManager reinforce, NpcManager npcs,
                           List<RankingBoard> seasonBoards, AdvancementTally advancements, PvpManager pvp,
                           kr.servermod.story.StoryManager story) {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher, Managers m) {

        dispatcher.register(Commands.literal("selftest")
                .requires(source -> source.permissions().hasPermission(
                        net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER))
                .then(Commands.literal("quest")
                        .executes(ctx -> quest(ctx.getSource(), m.quests(), m.coins(), m.pass(), m.styles())))
                .then(Commands.literal("pass")
                        .executes(ctx -> pass(ctx.getSource(), m.pass(), m.coins(), m.styles(), m.snowmen())))
                .then(Commands.literal("board")
                        .executes(ctx -> board(ctx.getSource(), m.boards(), m.coins(), m.styles())))
                .then(Commands.literal("event")
                        .executes(ctx -> event(ctx.getSource(), m.trader(), m.coins(), m.pass())))
                .then(Commands.literal("tree")
                        .executes(ctx -> tree(ctx.getSource(), m.christmasTree(), m.coins(), m.styles())))
                .then(Commands.literal("shop")
                        .executes(ctx -> guarded(ctx.getSource(), "상점",
                                () -> ShopTest.run(ctx.getSource(), m.shop(), m.coins()))))
                .then(Commands.literal("shopopen")
                        .executes(ctx -> guarded(ctx.getSource(), "전용 상점 창 열기(진짜 접속)",
                                () -> ShopWindowTest.openForPlayers(ctx.getSource(), m.shop(), m.coins()))))
                .then(Commands.literal("tutorialrun")
                        .executes(ctx -> guarded(ctx.getSource(), "튜토리얼 무대", () -> TutorialRunTest.run(ctx.getSource(), m))))
                .then(Commands.literal("discordlink")
                        .executes(ctx -> guarded(ctx.getSource(), "디스코드 연동",
                                () -> DiscordLinkTest.run(ctx.getSource(), m.styles(), m.coins()))))
                .then(Commands.literal("shopextras")
                        .executes(ctx -> guarded(ctx.getSource(), "상점 추가분",
                                () -> ShopExtrasTest.run(ctx.getSource(), m.shop(), m.coins(), m.styles()))))
                .then(Commands.literal("shopwindow")
                        .executes(ctx -> windowGuarded(ctx.getSource(), "전용 상점 창",
                                () -> ShopWindowTest.run(ctx.getSource(), m.shop(), m.coins(), m.quests()))))
                .then(Commands.literal("questwindow")
                        .executes(ctx -> windowGuarded(ctx.getSource(), "퀘스트 창",
                                () -> QuestWindowTest.run(ctx.getSource(), m.quests(), m.coins()))))
                .then(Commands.literal("questopen")
                        .executes(ctx -> guarded(ctx.getSource(), "퀘스트 창 열기(진짜 접속)",
                                () -> QuestWindowTest.openForPlayers(ctx.getSource(), m.quests(), m.coins()))))
                .then(Commands.literal("reinforcewindow")
                        .executes(ctx -> windowGuarded(ctx.getSource(), "추가 강화 창",
                                () -> ReinforceWindowTest.run(ctx.getSource(), m.reinforce(), m.coins()))))
                .then(Commands.literal("reinforceopen")
                        .executes(ctx -> guarded(ctx.getSource(), "추가 강화 창 열기(진짜 접속)",
                                () -> ReinforceWindowTest.openForPlayers(ctx.getSource(), m.reinforce()))))
                .then(Commands.literal("enchantwindow")
                        .executes(ctx -> windowGuarded(ctx.getSource(), "특별 마법 부여 창",
                                () -> EnchantWindowTest.run(ctx.getSource(), m.coins()))))
                .then(Commands.literal("tabopen")
                        .executes(ctx -> guarded(ctx.getSource(), "옆 탭 열기(진짜 접속)",
                                () -> EnchantWindowTest.tabsForPlayers(ctx.getSource()))))
                .then(Commands.literal("tabstage")
                        .executes(ctx -> guarded(ctx.getSource(), "옆 탭 둘러보기 차리기",
                                () -> EnchantWindowTest.tabStage(ctx.getSource()))))
                .then(Commands.literal("gearopen")
                        .executes(ctx -> guarded(ctx.getSource(), "방어구 특별 인챈트(진짜 접속)",
                                () -> GearLiveTest.open(ctx.getSource(), m.enchanting()))))
                .then(Commands.literal("enchantopen")
                        .executes(ctx -> guarded(ctx.getSource(), "특별 마법 부여 창 열기(진짜 접속)",
                                () -> EnchantWindowTest.openForPlayers(ctx.getSource()))))
                .then(Commands.literal("footstepwindow")
                        .executes(ctx -> windowGuarded(ctx.getSource(), "발자국 창",
                                () -> FootstepWindowTest.run(ctx.getSource(), m.coins()))))
                .then(Commands.literal("footprintopen")
                        .executes(ctx -> guarded(ctx.getSource(), "시즌패스 발도장 주기(진짜 접속)",
                                () -> MiscTest.footprintForPlayers(ctx.getSource(), m.pass()))))
                .then(Commands.literal("pvp")
                        .executes(ctx -> windowGuarded(ctx.getSource(), "대결장",
                                () -> PvpTest.run(ctx.getSource(), m.pvp(), m.styles()))))
                .then(Commands.literal("pvpduo")
                        .executes(ctx -> guarded(ctx.getSource(), "대결장 — 진짜 클라이언트 둘",
                                () -> PvpTest.duoForPlayers(ctx.getSource(), m.pvp()))))
                .then(Commands.literal("pvpopen")
                        .executes(ctx -> guarded(ctx.getSource(), "대결장 창 열기(진짜 접속)",
                                () -> PvpTest.openForPlayers(ctx.getSource(), m.pvp(), m.styles()))))
                .then(Commands.literal("smallwindows")
                        .executes(ctx -> windowGuarded(ctx.getSource(), "귀환 주문서 · 떠돌이 상인 · 트리 창",
                                () -> SmallWindowsTest.run(ctx.getSource(), m.coins(), m.christmasTree(), m.trader()))))
                .then(Commands.literal("smallopen")
                        .executes(ctx -> guarded(ctx.getSource(), "작은 창 셋 열기(진짜 접속)",
                                () -> SmallWindowsTest.openForPlayers(ctx.getSource(), m.coins(), m.trader()))))
                .then(Commands.literal("passwindow")
                        .executes(ctx -> windowGuarded(ctx.getSource(), "시즌패스 창",
                                () -> PassWindowTest.run(ctx.getSource(), m.pass(), m.coins()))))
                .then(Commands.literal("passgift")
                        .executes(ctx -> guarded(ctx.getSource(), "시즌패스 구매 혜택",
                                () -> PassGiftTest.run(ctx.getSource(), m.pass(), m.coins()))))
                .then(Commands.literal("apology")
                        .executes(ctx -> guarded(ctx.getSource(), "사과 보상",
                                () -> ApologyTest.run(ctx.getSource(), m.coins()))))
                .then(Commands.literal("exporb")
                        .executes(ctx -> guarded(ctx.getSource(), "경험치 구슬",
                                () -> ApologyTest.expOrb(ctx.getSource()))))
                .then(Commands.literal("passopen")
                        .executes(ctx -> guarded(ctx.getSource(), "시즌패스 점수 주기(진짜 접속)",
                                () -> PassWindowTest.openForPlayers(ctx.getSource(), m.pass()))))
                .then(Commands.literal("footstepopen")
                        .executes(ctx -> guarded(ctx.getSource(), "발자국 해금(진짜 접속)",
                                () -> MiscTest.unlockForPlayers(ctx.getSource()))))
                .then(Commands.literal("enchant")
                        .executes(ctx -> guarded(ctx.getSource(), "강화석·인챈트",
                                () -> EnchantTest.run(ctx.getSource(), m.enchanting(), m.reinforce(), m.styles(),
                                        m.coins()))))
                .then(Commands.literal("name")
                        .executes(ctx -> guarded(ctx.getSource(), "칭호·이름 색",
                                () -> NameTest.run(ctx.getSource(), m.styles(), m.coins()))))
                .then(Commands.literal("ranking")
                        .executes(ctx -> guarded(ctx.getSource(), "시즌 순위판",
                                () -> RankingTest.run(ctx.getSource(), m))))
                .then(Commands.literal("sounds")
                        .executes(ctx -> guarded(ctx.getSource(), "딸깍 막이", () -> {
                            // 창 단추 처리 안에서는 막고 밖(창 처음 열기 · 상자 창)에서는 그대로 — 묶음 감싸기 밖에서 따로 본다
                            Report report = new Report(ctx.getSource());
                            Bot bot = new Bot(ctx.getSource().getServer().overworld());
                            int before = Sounds.blockedClicks();
                            Sounds.duringAction(() -> Sounds.click(bot));
                            boolean inside = Sounds.blockedClicks() == before + 1;
                            Sounds.duringAction(() -> Sounds.duringAction(() -> Sounds.click(bot)));
                            boolean nested = Sounds.blockedClicks() == before + 2;
                            Sounds.click(bot);
                            report.check("단추 처리 안 딸깍은 막음(" + inside + ") · 겹쳐 감싸도 막음(" + nested
                                    + ") · 밖에서는 그대로 냄", inside && nested && Sounds.blockedClicks() == before + 2);
                            boolean threw = false;
                            try {
                                Sounds.duringAction(() -> {
                                    throw new IllegalStateException("시험");
                                });
                            } catch (IllegalStateException e) {
                                threw = true;
                            }
                            Sounds.click(bot);
                            report.check("처리 중 예외가 나도 막이가 풀린다(그 뒤 밖 딸깍은 그대로)",
                                    threw && Sounds.blockedClicks() == before + 2);
                            return report.finish("딸깍 막이");
                        })))
                .then(Commands.literal("config")
                        .executes(ctx -> guarded(ctx.getSource(), "설정 파일 깨짐",
                                () -> ConfigRobustnessTest.run(ctx.getSource()))))
                .then(Commands.literal("tutorial")
                        .executes(ctx -> guarded(ctx.getSource(), "튜토리얼 숫자",
                                () -> TutorialFactsTest.run(ctx.getSource(), m.reinforce()))))
                .then(Commands.literal("bigodds")
                        .executes(ctx -> guarded(ctx.getSource(), "대어 확률",
                                () -> BigFishOddsTest.run(ctx.getSource(), m.enchanting(), m.coins()))))
                .then(Commands.literal("enchantodds")
                        .executes(ctx -> guarded(ctx.getSource(), "특별 마법 부여 확률",
                                () -> EnchantOddsTest.run(ctx.getSource(), m.enchanting(), m.coins()))))
                .then(Commands.literal("mixins")
                        .executes(ctx -> guarded(ctx.getSource(), "믹스인",
                                () -> MixinAuditTest.run(ctx.getSource()))))
                .then(Commands.literal("cosmetic")
                        .executes(ctx -> guarded(ctx.getSource(), "장식품 칸",
                                () -> CosmeticSlotTest.run(ctx.getSource(), m.pass()))))
                .then(Commands.literal("cosmeticduo")
                        .executes(ctx -> guarded(ctx.getSource(), "장식품 칸 둘(진짜 접속)",
                                () -> CosmeticSlotTest.openDuo(ctx.getSource()))))
                .then(Commands.literal("voyage")
                        .executes(ctx -> guarded(ctx.getSource(), "선장",
                                () -> VoyageTest.run(ctx.getSource(), m.coins()))))
                .then(Commands.literal("voyagefar")
                        .executes(ctx -> guarded(ctx.getSource(), "선장 · 아무도 없을 때",
                                () -> VoyageTest.far(ctx.getSource()))))
                .then(Commands.literal("fishing")
                        .executes(ctx -> guarded(ctx.getSource(), "낚시",
                                () -> FishingTest.run(ctx.getSource(), m.coins()))))
                .then(Commands.literal("fishstage")
                        .executes(ctx -> guarded(ctx.getSource(), "낚시 준비",
                                () -> FishingTest.stage(ctx.getSource()))))
                .then(Commands.literal("plot")
                        .executes(ctx -> guarded(ctx.getSource(), "시즌패스 부지",
                                () -> PlotTest.run(ctx.getSource(), m.coins()))))
                .then(Commands.literal("travel")
                        .executes(ctx -> guarded(ctx.getSource(), "월드 이동", () -> TravelTest.run(ctx.getSource()))))
                .then(Commands.literal("snowman")
                        .executes(ctx -> guarded(ctx.getSource(), "눈사람 당근 코", () -> SnowmanNoseTest.run(ctx.getSource()))))
                .then(Commands.literal("lobby")
                        .executes(ctx -> guarded(ctx.getSource(), "로비 보호",
                                () -> LobbyTest.run(ctx.getSource(), m.coins()))))
                .then(Commands.literal("story")
                        .executes(ctx -> guarded(ctx.getSource(), "원정 이야기",
                                () -> StoryTest.run(ctx.getSource(), m.story(), m.coins()))))
                .then(Commands.literal("storyleave")
                        .executes(ctx -> guarded(ctx.getSource(), "원정 접속 끊김",
                                () -> StoryLeaveTest.run(ctx.getSource(), m.story()))))
                // 사람이 직접 해 보는 레버 작동 시험 — 접속해 있는 첫 사람을 가짜 동료와 두 사람 판에(tools/story/lever_test.sh)
                .then(Commands.literal("levertrial")
                        .executes(ctx -> {
                            List<ServerPlayer> online = ctx.getSource().getServer().getPlayerList().getPlayers();
                            if (online.isEmpty()) {
                                ctx.getSource().sendFailure(Component.literal("접속한 사람이 없어요"));
                                return 0;
                            }
                            LeverTrial.start(online.getFirst());
                            return 1;
                        }))
                // 사람이 직접 해 보는 프롤로그 — 접속해 있는 첫 사람을 어부 앞에(tools/story/prologue_test.bat)
                .then(Commands.literal("chapter1")
                        .executes(ctx -> guarded(ctx.getSource(), "1장 한 바퀴",
                                () -> ChapterOneTest.run(ctx.getSource(), m.story(), m.coins()))))
                .then(Commands.literal("chapter1land")
                        .executes(ctx -> ChapterOneTest.land(ctx.getSource(), m.story(), m.coins())))
                .then(Commands.literal("chapter2")
                        .executes(ctx -> guarded(ctx.getSource(), "2장 한 바퀴",
                                () -> ChapterTwoTest.run(ctx.getSource(), m.story(), m.coins()))))
                .then(Commands.literal("chapter3")
                        .executes(ctx -> guarded(ctx.getSource(), "3장",
                                () -> ChapterThreeTest.run(ctx.getSource(), m.story(), m.coins()))))
                .then(Commands.literal("chapter4")
                        .executes(ctx -> guarded(ctx.getSource(), "4장",
                                () -> ChapterFourTest.run(ctx.getSource(), m.story(), m.coins()))))
                .then(Commands.literal("chapter5")
                        .executes(ctx -> guarded(ctx.getSource(), "5장",
                                () -> ChapterFiveTest.run(ctx.getSource(), m.story(), m.coins()))))
                .then(Commands.literal("chapter6")
                        .executes(ctx -> guarded(ctx.getSource(), "6장",
                                () -> ChapterSixTest.run(ctx.getSource(), m.story(), m.coins()))))
                .then(Commands.literal("chapter2trial")
                        .executes(ctx -> {
                            List<ServerPlayer> online = ctx.getSource().getServer().getPlayerList().getPlayers();
                            if (online.isEmpty()) {
                                ctx.getSource().sendFailure(Component.literal("접속한 사람이 없습니다"));
                                return 0;
                            }
                            ChapterTwoTest.trial(online.getFirst(), m.story());
                            return 1;
                        }))
                .then(Commands.literal("storyscan")
                        .executes(ctx -> ChapterTwoScan.run(ctx.getSource(), m.story(), m.coins())))
                .then(Commands.literal("storybox")
                        .executes(ctx -> ChapterTwoScan.box(ctx.getSource(), m.story(), m.coins())))
                .then(Commands.literal("chapter1trial")
                        .executes(ctx -> {
                            List<ServerPlayer> online = ctx.getSource().getServer().getPlayerList().getPlayers();
                            if (online.isEmpty()) {
                                ctx.getSource().sendFailure(Component.literal("접속한 사람이 없어요"));
                                return 0;
                            }
                            ChapterOneTest.trial(online.getFirst(), m.story());
                            return 1;
                        }))
                .then(Commands.literal("chapter1scene").then(Commands.argument("step", com.mojang.brigadier.arguments.IntegerArgumentType.integer(0, 17))
                        .executes(ctx -> {
                            List<ServerPlayer> online = ctx.getSource().getServer().getPlayerList().getPlayers();
                            if (online.isEmpty()) {
                                ctx.getSource().sendFailure(Component.literal("접속한 사람이 없어요"));
                                return 0;
                            }
                            ChapterOneTest.scene(online.getFirst(), m.story(), com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(ctx, "step"));
                            return 1;
                        })))
                .then(Commands.literal("chapter1end").executes(ctx -> {
                    List<ServerPlayer> online = ctx.getSource().getServer().getPlayerList().getPlayers();
                    if (!online.isEmpty()) {
                        ChapterOneTest.end(online.getFirst(), m.story());
                    }
                    return 1;
                }))
                .then(Commands.literal("chapter1state").executes(ctx -> {
                    List<ServerPlayer> online = ctx.getSource().getServer().getPlayerList().getPlayers();
                    if (!online.isEmpty()) {
                        ChapterOneTest.state(online.getFirst(), m.story(), "물어봄");
                    }
                    return 1;
                }))
                .then(Commands.literal("prologuetrial")
                        .executes(ctx -> {
                            List<ServerPlayer> online = ctx.getSource().getServer().getPlayerList().getPlayers();
                            if (online.isEmpty()) {
                                ctx.getSource().sendFailure(Component.literal("접속한 사람이 없어요"));
                                return 0;
                            }
                            PrologueTrial.start(online.getFirst(), m.story());
                            return 1;
                        }))
                .then(Commands.literal("prologue")
                        .executes(ctx -> guarded(ctx.getSource(), "프롤로그 한 바퀴", () -> {
                            try {
                                return PrologueTest.run(ctx.getSource(), m.story());
                            } catch (Exception e) {
                                throw new RuntimeException(e);
                            }
                        })))
                .then(Commands.literal("storybook")
                        .executes(ctx -> guarded(ctx.getSource(), "프롤로그 준비", () -> {
                            try {
                                return StoryBookTest.run(ctx.getSource(), m.story(), m.coins());
                            } catch (Exception e) {
                                throw new RuntimeException(e);
                            }
                        })))
                .then(Commands.literal("storyopen")
                        .executes(ctx -> StoryTest.showForPlayers(ctx.getSource(), m.story())))
                .then(Commands.literal("storyhard")
                        .executes(ctx -> guarded(ctx.getSource(), "원정 난이도 숫자",
                                () -> StoryLiveTest.hard(ctx.getSource(), m.story()))))
                .then(Commands.literal("storyduo")
                        .executes(ctx -> StoryLiveTest.duo(ctx.getSource(), m.story())))
                .then(Commands.literal("storyrestart1")
                        .executes(ctx -> StoryLiveTest.restart1(ctx.getSource(), m.story())))
                .then(Commands.literal("storyrestart2")
                        .executes(ctx -> StoryLiveTest.restart2(ctx.getSource(), m.story())))
                .then(Commands.literal("discord")
                        .executes(ctx -> guarded(ctx.getSource(), "디스코드 켜짐 알림",
                                () -> DiscordTest.run(ctx.getSource()))))
                .then(Commands.literal("mending")
                        .executes(ctx -> guarded(ctx.getSource(), "수선",
                                () -> MendingTest.run(ctx.getSource(), m.enchanting(), m.coins()))))
                .then(Commands.literal("misc")
                        .executes(ctx -> guarded(ctx.getSource(), "주민·지팡이·부적·귀환 주문서",
                                () -> MiscTest.run(ctx.getSource(), m))))
                .then(Commands.literal("adminlog")
                        .executes(ctx -> guarded(ctx.getSource(), "운영자 기록",
                                () -> AdminLogTest.run(ctx.getSource()))))
                .then(Commands.literal("perfreport")
                        .executes(ctx -> guarded(ctx.getSource(), "Log Perf 보고 받기",
                                () -> perfReport(ctx.getSource())))));
    }

    /** /selftest perfreport — 클라가 보낸 보고에서 "키=값" 칸만 남는지(11-16 외부 점검: tsv 수식 끼워 넣기). */
    private static int perfReport(CommandSourceStack source) {
        Report report = new Report(source);
        String good = "fps=144\tgpu=NVIDIA GeForce RTX 3060/PCIe/SSE2\tend-endermen=12.5\trd_eff=12";
        report.check("Log Perf 가 보내는 모양은 그대로", good.equals(kr.servermod.perf.PerfReports.clean(good)));
        report.check("수식으로 시작하는 칸 · 키 없는 칸 · 잘린 칸은 빠짐(=, +, -, @, 제어 문자)",
                "fps=60\tgpu=x".equals(kr.servermod.perf.PerfReports.clean(
                        "fps=60\t=HYPERLINK(\"http://x\")\t+1\t-1\t@SUM(A1)\tgpu=x\tbad=\u0007\tgp")));
        report.check("남는 칸이 없으면 보고를 버림", kr.servermod.perf.PerfReports.clean("=1+1\t@x") == null
                && kr.servermod.perf.PerfReports.clean("") == null);
        return report.finish("Log Perf 보고 받기");
    }

    // =========================
    // 퀘스트
    // =========================

    /**
     * 잎 보상이 안 들어가면 받은 기록을 되돌린다(11-13 — 전엔 기록만 남았다). 잎 지갑이 없는 사람(있을 수 없는 일이지만 잎 넣기가
     * 실패하는 유일하게 만들 수 있는 경우)으로 본다: 받기 실패 · 안 받은 것으로 남음 → 지갑이 생기면 다시 받아짐.
     */
    private static void claimRollback(CommandSourceStack source, SeasonPassManager pass, CoinManager coins, Report report) {

        Bot bot = new Bot(source.getServer().overworld(), UUID.randomUUID(), "NoWallet");
        UUID id = bot.getUUID();
        int tier = 0;
        for (int t = 1; t <= SeasonPass.TIERS && tier == 0; t++) {
            if (SeasonPassManager.reward(t, SeasonPassManager.Track.FREE) instanceof kr.servermod.pass.PassReward.Coins) {
                tier = t;
            }
        }
        pass.adjustPoints(id, tier * SeasonPass.POINTS_PER_TIER);
        SeasonPassManager.ClaimResult failed = pass.claim(bot, tier, SeasonPassManager.Track.FREE);
        boolean kept = !pass.claimed(bot, tier, SeasonPassManager.Track.FREE);
        coins.createPlayer(id, "NoWallet");
        long before = coins.getCoins(id);
        SeasonPassManager.ClaimResult again = pass.claim(bot, tier, SeasonPassManager.Track.FREE);
        report.check("잎 보상(" + tier + "단계)이 안 들어가면 받기 실패 · 받은 기록 되돌림 → 다시 누르면 받아짐 (" + failed + " → " + again + ")",
                tier > 0 && failed == SeasonPassManager.ClaimResult.FAILED && kept && again == SeasonPassManager.ClaimResult.SUCCESS
                        && coins.getCoins(id) > before && pass.claimed(bot, tier, SeasonPassManager.Track.FREE));
        bot.discard();
    }

    private static int quest(CommandSourceStack source, QuestManager quests, CoinManager coins,
                             SeasonPassManager pass, NameStyleManager styles) {

        ServerLevel level = source.getServer().overworld();
        Bot bot = new Bot(level);
        coins.createPlayer(BOT_ID, BOT_NAME);

        // 오늘치를 시험용으로 다시 깐다 — 쉬움 밀(납품 32), 보통 돌(채굴 128)
        QuestData data = quests.getData(BOT_ID);

        for (Difficulty difficulty : Difficulty.values()) {
            data.setState(difficulty, QuestState.NONE);
            data.setProgress(difficulty, 0);
        }

        data.carried().clear();
        data.setAcceptedCount(0);
        data.setGraceUntil(0);
        data.setQuestId(Difficulty.EASY, "easy.wheat");
        data.setQuestId(Difficulty.NORMAL, "normal.stone");
        data.setQuestId(Difficulty.HARD, "hard.diamond");
        quests.saveData(BOT_ID, data);

        long before = coins.getCoins(BOT_ID);
        int passBefore = pass.points(bot);
        Report report = new Report(source);

        // ---- 납품: 창을 열고 쉬움 → 수락 ----
        QuestGui.open(bot, quests);
        click(bot, 10);
        click(bot, 13);
        report.check("수락하면 진행 중", state(quests, Difficulty.EASY) == QuestState.ACTIVE);

        click(bot, 13);
        report.check("빈 가방으로 누르면 아무것도 안 됨", progress(quests, Difficulty.EASY) == 0);

        bot.getInventory().add(new ItemStack(Items.WHEAT, 20));
        click(bot, 13);
        report.check("밀 20개 내면 20/32, 가방 0", progress(quests, Difficulty.EASY) == 20
                && count(bot, Items.WHEAT) == 0);

        var hud = quests.hudPanelForTest(BOT_ID);
        report.check("퀘스트 도우미 창: 셋 다 보이고 쉬움은 진행 중 20 / 32 (" + hud + ")", hud != null && hud.show()
                && hud.lines().size() == 3 && hud.lines().get(0).state() == QuestState.ACTIVE.ordinal()
                && hud.lines().get(0).progress() == 20 && hud.lines().get(0).amount() == 32 && hud.lines().get(0).inBag() == 0
                && hud.lines().get(1).state() == QuestState.NONE.ordinal());

        bot.getInventory().add(new ItemStack(Items.WHEAT, 40));
        click(bot, 13);
        report.check("40개 중 12개만 가져감", count(bot, Items.WHEAT) == 28);
        report.check("다 채우면 바로 완료", state(quests, Difficulty.EASY) == QuestState.COMPLETED);
        hud = quests.hudPanelForTest(BOT_ID);
        report.check("퀘스트 도우미 창: 끝낸 쉬움은 「오늘 끝」", hud != null && hud.lines().get(0).state() == QuestState.COMPLETED.ordinal());
        report.check("보상 1,620 들어옴", coins.getCoins(BOT_ID) == before + 1_620);
        report.check("시즌패스 점수 +10 (가득 찼으면 그대로)", pass.points(bot) == Math.min(SeasonPass.MAX_POINTS,
                passBefore + 10));

        // ---- 채굴: 보통 → 수락, 놓은 돌은 안 세고 원래 있던 돌은 센다 ----
        click(bot, 13);
        click(bot, 13);
        report.check("보통 수락", state(quests, Difficulty.NORMAL) == QuestState.ACTIVE);

        BlockPos base = new BlockPos(5000, 100, 5000);
        BlockPos top = base.above();
        level.getChunk(base);
        level.setBlockAndUpdate(base, Blocks.BEDROCK.defaultBlockState());
        level.setBlockAndUpdate(top, Blocks.AIR.defaultBlockState());

        bot.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.STONE, 4));
        bot.gameMode.useItemOn(bot, level, bot.getMainHandItem(), InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(top), Direction.UP, base, false));
        report.check("돌 놓기", level.getBlockState(top).is(Blocks.STONE));

        bot.gameMode.destroyBlock(top);
        report.check("놓은 돌을 캐면 안 셈", level.getBlockState(top).isAir()
                && progress(quests, Difficulty.NORMAL) == 0);

        level.setBlockAndUpdate(top, Blocks.STONE.defaultBlockState());
        bot.gameMode.destroyBlock(top);
        report.check("원래 있던 돌을 캐면 셈", progress(quests, Difficulty.NORMAL) == 1);

        bot.closeContainer();

        // ---- [삼시세퀘] — 하루 세 개를 다 깬 날이 모두 합쳐 30일이면 칭호 ----
        Bot daily = new Bot(level, UUID.randomUUID());
        UUID dailyId = daily.getUUID();
        coins.createPlayer(dailyId, BOT_NAME);
        QuestData full = quests.getData(dailyId);
        for (Difficulty difficulty : Difficulty.values()) {
            full.setState(difficulty, QuestState.COMPLETABLE);
        }
        quests.saveData(dailyId, full);
        quests.claimQuest(daily, Difficulty.EASY);
        quests.claimQuest(daily, Difficulty.NORMAL);
        boolean notYet = quests.fullDays(dailyId) == 0;
        quests.claimQuest(daily, Difficulty.HARD);
        report.check("하루 세 개를 다 깨면 하루가 세어짐(두 개까지는 아직)", notYet && quests.fullDays(dailyId) == 1);

        quests.countFullDay(daily, QuestManager.todayKst());
        report.check("같은 날은 한 번만 셈", quests.fullDays(dailyId) == 1);

        for (int day = 2; day < QuestManager.TITLE_DAYS; day++) {
            quests.countFullDay(daily, String.format("2099-01-%02d", day));
        }
        Title threeQuests = TitleCatalog.byId(TitleCatalog.THREE_QUESTS);
        report.check("모두 합쳐 29일까지는 칭호 없음", quests.fullDays(dailyId) == QuestManager.TITLE_DAYS - 1
                && !styles.owns(daily, threeQuests));
        quests.countFullDay(daily, "2099-02-01");
        report.check("모두 합쳐 30일이면 [삼시세퀘](연속 아니어도 됨)", quests.fullDays(dailyId) == QuestManager.TITLE_DAYS
                && styles.owns(daily, threeQuests));

        // 퀘스트 창엔 [삼시세퀘] 칸이 없다 — 상점 창 이름 꾸미기에만(10-10 사용자 "이미 상점 창에 있다")
        QuestGui.open(daily, quests);
        report.check("퀘스트 창에 [삼시세퀘] 칸 없음(상점 창에만)", slotNamed(daily, "[삼시세퀘]") == -1
                && daily.containerMenu.getSlot(18).getItem().isEmpty());
        daily.closeContainer();

        return report.finish("퀘스트");
    }

    // =========================
    // 시즌패스
    // =========================

    /** 매번 새 사람으로 한다 — 받은 기록이 DB 에 남아서 같은 사람이면 두 번째부터 못 받는다. */
    private static int pass(CommandSourceStack source, SeasonPassManager pass, CoinManager coins,
                            NameStyleManager styles, SnowmanWand snowmen) {

        UUID id = UUID.randomUUID();
        Bot bot = new Bot(source.getServer().overworld(), id);
        coins.createPlayer(id, BOT_NAME);
        Report report = new Report(source);

        pass.onQuestCompleted(bot, Difficulty.HARD);
        report.check("어려움 퀘스트 +30점, 아직 0단계", pass.points(bot) == 30 && pass.tier(bot) == 0);

        pass.adjustPoints(id, 170);
        report.check("200점이면 2단계", pass.tier(bot) == 2);

        SeasonPassGui.open(bot, pass);
        long coinsBefore = coins.getCoins(id);

        // 화폐는 화면에서 "잎"(10-06, 내부 이름은 coin 그대로)
        report.check("무료 2단계 칸에 \"5,000 잎\"", shown(bot, 19).contains("5,000 잎") && !shown(bot, 19).contains("코인"));

        click(bot, 19);
        report.check("무료 2단계 잎 5,000", coins.getCoins(id) == coinsBefore + 5_000);

        click(bot, 19);
        report.check("두 번 눌러도 한 번만", coins.getCoins(id) == coinsBefore + 5_000);

        click(bot, 27);
        report.check("유료 줄은 잠김", !pass.claimed(bot, 1, SeasonPassManager.Track.PAID));

        WinterCosmetics cosmetics = pass.cosmetics();

        pass.setPremium(id, true);
        click(bot, 27);
        // 발도장은 받기만 — 켜는 건 발자국 부적의 "시즌패스" 줄에서(10-10)
        report.check("유료 열면 1단계 눈 장화 발도장을 받음(켜는 건 발자국 부적에서)",
                cosmetics.owns(bot, WinterCosmetics.Kind.FOOTSTEP, WinterFootstep.SNOW_BOOT)
                        && WinterCosmetics.ownsFootstep(bot, WinterFootstep.SNOW_BOOT)
                        && cosmetics.chosen(bot, WinterCosmetics.Kind.FOOTSTEP) == null);

        click(bot, 28);
        report.check("2단계 사탕 지팡이 — 가방에 들어오고 내 이름이 붙음",
                pass.claimed(bot, 2, SeasonPassManager.Track.PAID)
                        && WinterCosmetics.countItem(bot, WinterHeld.CANDY_CANE) == 1
                        && cosmetics.chosen(bot, WinterCosmetics.Kind.HELD) == null);

        click(bot, 29);
        report.check("아직 안 닿은 3단계는 못 받음", !pass.claimed(bot, 3, SeasonPassManager.Track.PAID));

        pass.adjustPoints(id, SeasonPass.MAX_POINTS);
        report.check("가득 채우면 " + SeasonPass.TIERS + "단계", pass.tier(bot) == SeasonPass.TIERS);

        // 남은 것: 무료 4~40 짝수 19 + 유료 40(칭호 5 · 색 2 · 꾸미기 23 · 겨울 옷 10) 중 1·2단계 뺀 38 = 57(1.7.0 40단계)
        int expected = pass.claimable(bot);
        click(bot, 48);
        report.check("모두 받기 " + expected + "개 (57 예상)", expected == 57 && pass.claimable(bot) == 0);
        report.check("칭호 [서버 개척자]·[전설]", styles.owns(bot, TitleCatalog.byId("pioneer"))
                && styles.owns(bot, TitleCatalog.byId("legend")));
        report.check("이름 색 노을·오로라", styles.owns(bot, NameColor.SUNSET) && styles.owns(bot, NameColor.AURORA));
        report.check("유료 줄에 상점 물건 없음 — 귀환 주문서는 무료 4장뿐", count(bot, ModItems.RETURN_SCROLL) == 4);
        report.check("경험치 구슬 4·강화 망치 2(28 · 40단계)", count(bot, ModItems.EXP_BOTTLE) == 4
                && count(bot, ModItems.REINFORCE_HAMMER) == 2);

        boolean allEffects = true;
        for (WinterCosmetics.Kind kind : WinterCosmetics.Kind.values()) {
            for (WinterCosmetic cosmetic : kind.all()) {
                allEffects &= cosmetics.owns(bot, kind, cosmetic);
            }
        }
        report.check("겨울 꾸미기 33개 전부 받음(겨울 옷 10 포함)", allEffects);
        report.check("손에 드는 것 셋이 가방에 하나씩", WinterCosmetics.countItem(bot, WinterHeld.CANDY_CANE) == 1
                && WinterCosmetics.countItem(bot, WinterHeld.SNOWFLAKE_PINWHEEL) == 1
                && WinterCosmetics.countItem(bot, WinterHeld.SNOWMAN_WAND) == 1);
        boolean heads = true;
        for (WinterHead head : WinterHead.values()) {
            ItemStack stack = new ItemStack(head.item());
            heads &= WinterCosmetics.countItem(bot, head) == 1 && stack.get(DataComponents.EQUIPPABLE) != null
                    && stack.get(DataComponents.EQUIPPABLE).slot() == EquipmentSlot.HEAD;
        }
        report.check("머리 장식 넷이 가방에 하나씩, 모두 머리 칸에 쓰는 것", heads);
        // 1.7.0 겨울 옷 — 31~40단계 유료 줄에 한 벌씩, 장식품 칸 부위와 장비 모양이 맞는지
        boolean clothes = true;
        java.util.Set<String> paidClothes = new java.util.HashSet<>();
        for (int t = 31; t <= SeasonPass.TIERS; t++) {
            if (SeasonPass.paid(t) instanceof kr.servermod.pass.PassReward.Effect effect
                    && effect.cosmetic() instanceof kr.servermod.pass.WinterCloth cloth) {
                paidClothes.add(cloth.id());
            }
        }
        for (kr.servermod.pass.WinterCloth cloth : kr.servermod.pass.WinterCloth.values()) {
            ItemStack stack = new ItemStack(cloth.item());
            var equippable = stack.get(DataComponents.EQUIPPABLE);
            var part = kr.servermod.cosmetic.CosmeticSlots.partOf(stack);
            clothes &= WinterCosmetics.countItem(bot, cloth) == 1 && equippable != null && equippable.slot() == cloth.slot()
                    && equippable.assetId().isPresent() && part != null && part.slot() == cloth.slot()
                    && cloth.kind().all().contains(cloth);
        }
        report.check("겨울 옷 열 벌 — 31~40단계에 한 벌씩(" + paidClothes.size() + ") · 가방에 하나씩 · 부위 칸과 갑옷 모양이 맞음",
                clothes && paidClothes.size() == 10 && kr.servermod.pass.WinterCloth.values().length == 10);
        report.check("입장 연출을 켜면 바닐라 입장 문구를 건너뜀", WinterCosmetics.replacesJoinMessage(bot));

        // 겨울 꾸미기 창 — 줄마다 한 종류: 0 오라 · 1 입장 · 2 날개 · 3 손에 드는 것 · 4 머리 장식
        // (발도장 줄은 10-10 에 발자국 부적으로). 칸: 2 = 끄기, 3 부터 하나씩, 53 = 뒤로
        click(bot, 46);
        report.check("겨울 꾸미기 창에 발도장 줄 없음(맨 윗줄은 오라)", shown(bot, 0).startsWith("오라")
                && slotNamed(bot, "발도장") == -1);
        click(bot, 3 + 1);
        report.check("창에서 오라를 별빛 고리로", cosmetics.chosen(bot, WinterCosmetics.Kind.AURA) == WinterAura.STAR_RING);
        click(bot, 2);
        report.check("창에서 오라 끄기", cosmetics.chosen(bot, WinterCosmetics.Kind.AURA) == null);
        // 입장 셋째 = 오로라 — 고르면 30틱짜리 연출이 돈다(틱 중에 터지면 로그에 남는다)
        click(bot, 9 + 3 + 2);
        report.check("창에서 입장 연출을 오로라로",
                cosmetics.chosen(bot, WinterCosmetics.Kind.ENTRANCE) == WinterEntrance.AURORA);
        // 날개 둘째 = 흰올빼미
        click(bot, 18 + 3 + 1);
        report.check("창에서 날개를 흰올빼미로", cosmetics.chosen(bot, WinterCosmetics.Kind.WINGS) == WinterWings.OWL);

        // ---- 손에 드는 것: 다시 꺼내기 · 귀속 ----
        click(bot, 27 + 3);
        report.check("이미 가방에 있으면 또 꺼내지 않음", WinterCosmetics.countItem(bot, WinterHeld.CANDY_CANE) == 1);

        ItemStack cane = takeAll(bot, ModItems.CANDY_CANE);
        click(bot, 27 + 3);
        report.check("잃어버린 사탕 지팡이를 창에서 다시 꺼냄", WinterCosmetics.countItem(bot, WinterHeld.CANDY_CANE) == 1);

        Bot stranger = new Bot(source.getServer().overworld(), UUID.randomUUID());
        stranger.getInventory().add(cane);
        stranger.getInventory().add(new ItemStack(ModItems.CANDY_CANE));
        int removed = cosmetics.checkItems(stranger);
        report.check("남의 사탕 지팡이는 주운 사람 가방에서 사라짐, 이름 없는 것(관리자용)은 남음",
                removed == 1 && count(stranger, ModItems.CANDY_CANE) == 1);
        report.check("주인 가방의 것은 그대로", cosmetics.checkItems(bot) == 0);

        // ---- 머리 장식: 머리에 쓴 것도 내 것으로 치고, 남이 머리에 쓰면 사라진다 ----
        ItemStack hat = takeAll(bot, ModItems.SANTA_HAT);
        bot.setItemSlot(EquipmentSlot.HEAD, hat);
        click(bot, 36 + 3);
        report.check("머리에 쓴 산타 모자도 가진 것으로 침(또 꺼내지 않음)",
                WinterCosmetics.countItem(bot, WinterHead.SANTA_HAT) == 1 && bot.getItemBySlot(EquipmentSlot.HEAD).is(ModItems.SANTA_HAT));
        ItemStack worn = bot.getItemBySlot(EquipmentSlot.HEAD).copy();
        bot.setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
        click(bot, 36 + 3);
        report.check("잃어버린 산타 모자를 창에서 다시 꺼냄", WinterCosmetics.countItem(bot, WinterHead.SANTA_HAT) == 1);
        stranger.setItemSlot(EquipmentSlot.HEAD, worn);
        report.check("남의 산타 모자는 머리에 써도 사라짐",
                cosmetics.checkItems(stranger) == 1 && stranger.getItemBySlot(EquipmentSlot.HEAD).isEmpty());
        click(bot, 53);
        bot.closeContainer();

        // ---- 발자국 부적의 "시즌패스" 줄(10-10): 받은 발도장을 골라 찍는다. 18 = 이름표, 21~24 = 발도장 넷, 31 = 닫기 ----
        // 0.7.0 부터 부적은 사람에게 붙고 발자국 단추로 연다. 받은 발도장도 부적을 사야 쓴다(10-10 사용자)
        FootstepManager footsteps = FootstepManager.get();
        footsteps.open(bot);
        report.check("부적을 안 샀으면 받은 발도장도 잠김", shown(bot, 24).contains("(잠김)")
                && !footsteps.setSeasonStep(bot, WinterFootstep.REINDEER));
        FootstepManager.unlock(bot);
        footsteps.open(bot);
        report.check("부적 창에 시즌패스 줄 — 받은 발도장은 잠기지 않음", shown(bot, 18).startsWith("시즌패스")
                && shown(bot, 21).startsWith(WinterFootstep.SNOW_BOOT.displayName()) && !shown(bot, 24).contains("(잠김)"));
        click(bot, 24);
        report.check("부적 창에서 발도장을 순록으로 — 걸으면 순록 발굽이 찍힘",
                footsteps.seasonFor(bot) == WinterFootstep.REINDEER && footsteps.enabled(bot));
        FootstepManager.unlock(stranger);
        report.check("발도장을 안 받은 사람은 부적이 있어도 순록을 못 고름",
                !footsteps.setSeasonStep(stranger, WinterFootstep.REINDEER) && footsteps.seasonFor(stranger) == null);
        click(bot, ChestGui.centeredSlots(FootstepEffect.values().length, 1)[1]);
        report.check("상점 모양(음표)을 고르면 발도장은 빠짐", footsteps.seasonFor(bot) == null
                && footsteps.effect(bot) == FootstepEffect.NOTE);
        click(bot, 31);
        report.check("부적 창 닫기는 31번 칸", bot.containerMenu == bot.inventoryMenu);
        // 아래 쪽 넘기기 시험은 패스 창이 열려 있어야 한다
        SeasonPassGui.open(bot, pass);

        // ---- 눈사람 지팡이: 앞 바닥을 보고 우클릭 → 눈사람, 녹으면 사라짐 ----
        ServerLevel level = source.getServer().overworld();
        BlockPos floor = new BlockPos(5000, 100, 5004);
        level.getChunk(floor);
        // 서 있는 칸(z 5002)부터 눈사람 칸(5004)까지 바닥은 기반암, 위 세 칸은 비운다
        for (int z = 5002; z <= 5005; z++) {
            level.setBlockAndUpdate(new BlockPos(5000, 100, z), Blocks.BEDROCK.defaultBlockState());
            for (int y = 101; y <= 103; y++) {
                level.setBlockAndUpdate(new BlockPos(5000, y, z), Blocks.AIR.defaultBlockState());
            }
        }
        // 남쪽(+z)을 39도 내려다보면 눈높이 1.62 에서 앞으로 2 칸 — 5004 칸 윗면에 닿는다
        bot.snapTo(5000.5, 101, 5002.5, 0, 39);
        bot.setItemInHand(InteractionHand.MAIN_HAND, takeAll(bot, ModItems.SNOWMAN_WAND));

        // 가짜 플레이어는 주변 청크를 "보이는" 상태로 올리지 않아 엔티티 찾기(getEntities)로는 안 잡힌다 —
        // 지팡이가 세운 엔티티를 직접 받아 자리를 본다
        int before = snowmen.count();
        bot.gameMode.useItem(bot, level, bot.getMainHandItem(), InteractionHand.MAIN_HAND);
        Display.ItemDisplay made = snowmen.of(bot.getUUID());
        report.check("눈사람 지팡이 우클릭 — 바라본 바닥(앞 2칸) 위 가운데에 눈사람", snowmen.count() == before + 1
                && made != null && made.blockPosition().equals(floor.above())
                && Math.abs(made.getX() - 5000.5) < 1.0E-6 && Math.abs(made.getZ() - 5004.5) < 1.0E-6
                && made.entityTags().contains(SnowmanWand.TAG));
        report.check("쓴 뒤 2초 대기", bot.getCooldowns().isOnCooldown(bot.getMainHandItem()));
        report.check("무한 사용 — 내구도 없음", !bot.getMainHandItem().isDamageableItem());

        tick(snowmen, 220);
        report.check("10초 뒤 녹아 사라짐", snowmen.count() == before && made != null && made.isRemoved());

        // 눈 블록 두 층(그 밑 기반암) 위 — 녹지 않는다(재사용 대기를 피해 직접 부른다)
        level.setBlockAndUpdate(floor, Blocks.SNOW_BLOCK.defaultBlockState());
        level.setBlockAndUpdate(floor.below(), Blocks.SNOW_BLOCK.defaultBlockState());
        level.setBlockAndUpdate(floor.below(2), Blocks.BEDROCK.defaultBlockState());
        snowmen.summon(bot);
        Display.ItemDisplay snowy = snowmen.of(bot.getUUID());
        tick(snowmen, 400);
        report.check("눈 위 눈사람은 20초가 지나도 그대로", snowy != null && !snowy.isRemoved());

        // 받침 눈을 치우면 공중에 뜨지 않고 한 칸 아래 눈 위로 떨어져, 거기서도 녹지 않는다(10-05 사용자)
        level.setBlockAndUpdate(floor, Blocks.AIR.defaultBlockState());
        tick(snowmen, 30);
        report.check("받침 눈을 치우면 아래 눈 위로 떨어짐", snowy != null && !snowy.isRemoved()
                && Math.abs(snowy.getY() - floor.getY()) < 1.0E-3);
        tick(snowmen, 400);
        report.check("떨어진 눈 위에서도 녹지 않음", snowy != null && !snowy.isRemoved());

        // 그 눈도 치우면 기반암에 떨어져 찌그러진다 — 10초를 기다리지 않는다
        level.setBlockAndUpdate(floor.below(), Blocks.AIR.defaultBlockState());
        tick(snowmen, 30);
        report.check("눈·얼음이 아닌 곳에 떨어지면 찌그러져 바로 사라짐",
                snowy != null && snowy.isRemoved() && snowmen.count() == before);

        // 서 있는 칸에 블록을 놓아도 찌그러진다
        level.setBlockAndUpdate(floor, Blocks.BEDROCK.defaultBlockState());
        snowmen.summon(bot);
        Display.ItemDisplay boxed = snowmen.of(bot.getUUID());
        level.setBlockAndUpdate(floor.above(), Blocks.STONE.defaultBlockState());
        tick(snowmen, 10);
        report.check("서 있는 칸에 블록을 놓으면 찌그러짐", boxed != null && boxed.isRemoved() && snowmen.count() == before);
        level.setBlockAndUpdate(floor.above(), Blocks.AIR.defaultBlockState());

        // 다락문 위 눈사람 — 다락문을 열면 0.19칸 내려앉기만 한다(반 칸 미만은 안 부서짐, 10-11 사용자)
        BlockPos hatch = floor.above();
        level.setBlockAndUpdate(hatch, Blocks.OAK_TRAPDOOR.defaultBlockState());
        snowmen.summon(bot);
        Display.ItemDisplay hatched = snowmen.of(bot.getUUID());
        boolean onHatch = hatched != null && Math.abs(hatched.getY() - (hatch.getY() + 3 / 16.0)) < 1.0E-3;
        level.setBlockAndUpdate(hatch, Blocks.OAK_TRAPDOOR.defaultBlockState().setValue(TrapDoorBlock.OPEN, true));
        tick(snowmen, 20);
        report.check("다락문 위 눈사람 — 다락문을 열면 0.19칸 내려앉고 안 부서짐(반 칸 미만)", onHatch
                && !hatched.isRemoved() && Math.abs(hatched.getY() - hatch.getY()) < 1.0E-3);
        level.setBlockAndUpdate(hatch, Blocks.AIR.defaultBlockState());

        // 짓밟으면 부서진다(10-11 사용자) — 접속 목록의 사람만 보므로 봇을 잠깐 넣는다
        Bot stomper = new Bot(level, UUID.randomUUID());
        stomper.setPos(hatch.getX() + 0.5, hatch.getY() + 2, hatch.getZ() + 0.5);
        online(stomper, true);
        tick(snowmen, 2);
        boolean above = !hatched.isRemoved();
        stomper.setPos(hatch.getX() + 0.5, hatch.getY() + 0.4, hatch.getZ() + 0.5);
        tick(snowmen, 10);
        report.check("머리 위에 있을 땐 그대로, 내려와 밟으면 찌그러져 사라짐", above && hatched.isRemoved());

        // 세울 때 그 자리에 서 있던 사람(제 발밑에 세움)은 비켜섰다가 다시 밟아야 부서진다
        stomper.setPos(hatch.getX() + 0.5, hatch.getY(), hatch.getZ() + 0.5);
        snowmen.summon(bot);
        Display.ItemDisplay under = snowmen.of(bot.getUUID());
        tick(snowmen, 10);
        boolean spared = under != null && !under.isRemoved();
        stomper.setPos(hatch.getX() + 0.5, hatch.getY(), hatch.getZ() + 2.5);
        tick(snowmen, 2);
        stomper.setPos(hatch.getX() + 0.5, hatch.getY(), hatch.getZ() + 0.5);
        tick(snowmen, 10);
        online(stomper, false);
        report.check("세울 때 서 있던 사람은 그대로 — 비켜섰다 다시 밟으면 찌그러짐", spared && under.isRemoved()
                && snowmen.count() == before);

        // 계단(10-11 사용자: 아래 칸을 겨눴는데 가운데 윗단에 섰다) — 겨눈 면 위, 몸이 윗단에 걸리지 않는 자리.
        // 남쪽으로 오르는 계단이라 앞(북쪽) 절반이 아래 칸, 뒤 절반이 윗단
        level.setBlockAndUpdate(hatch, Blocks.STONE_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.SOUTH));
        bot.snapTo(5000.5, 101, 5002.5, 0, 33);
        // 겨누는 방향은 머리 방향이다 — snapTo 는 몸만 돌려서, 앞 시험에서 남은 머리 방향(4.6도)으로 옆을 겨눠 가끔
        // 4분의 1 칸 옆에 섰다(10-11 · 10-14 우연 실패의 원인). 진짜 사람은 머리가 보는 쪽이라 상관없다
        bot.setYHeadRot(0);
        bot.yHeadRotO = 0;
        snowmen.summon(bot);
        Display.ItemDisplay low = snowmen.of(bot.getUUID());
        tick(snowmen, 20);
        boolean lowOk = low != null
                && !low.isRemoved() && Math.abs(low.getY() - (hatch.getY() + 0.5)) < 1.0E-3
                && Math.abs(low.getX() - (hatch.getX() + 0.5)) < 1.0E-3 && Math.abs(low.getZ() - (hatch.getZ() + 0.25)) < 1.0E-3;
        report.check("계단 아래 칸을 겨누면 아래 칸 위(반 칸 높이, 윗단에서 떨어진 4분의 1 칸)에 서 있음", lowOk);
        if (!lowOk) {
            // 가끔 한 번씩 실패(10-11 · 10-14) — 원인을 찾으려고 그때 값을 남긴다
            report.note("계단 실패 값 — 눈사람 " + (low == null ? "없음" : (low.isRemoved() ? "사라짐 " : "있음 ")
                    + String.format("(%.3f, %.3f, %.3f)", low.getX(), low.getY(), low.getZ()))
                    + " · 기대 " + String.format("(%.3f, %.3f, %.3f)", hatch.getX() + 0.5, hatch.getY() + 0.5, hatch.getZ() + 0.25)
                    + " · 계단 칸 " + level.getBlockState(hatch) + " · 봇 " + String.format("(%.2f, %.2f, %.2f) 고개 %.1f",
                    bot.getX(), bot.getY(), bot.getZ(), bot.getXRot()) + String.format(" · 몸 %.2f · 머리 %.2f",
                    bot.getYRot(), bot.getYHeadRot()) + " · 눈사람 수 " + snowmen.count());
        }
        bot.snapTo(5000.5, 101, 5002.5, 0, 15.5f);
        bot.setYHeadRot(0);
        bot.yHeadRotO = 0;
        snowmen.summon(bot);
        Display.ItemDisplay high = snowmen.of(bot.getUUID());
        tick(snowmen, 20);
        report.check("윗단을 겨누면 윗단 가운데(가장자리에 반쯤 떠 있지 않게)에 서 있음", high != null && !high.isRemoved()
                && Math.abs(high.getY() - (hatch.getY() + 1.0)) < 1.0E-3 && Math.abs(high.getZ() - (hatch.getZ() + 0.75)) < 1.0E-3);
        level.setBlockAndUpdate(hatch, Blocks.AIR.defaultBlockState());

        click(bot, 53);
        click(bot, 45);
        report.check("쪽 넘기기 후에도 창 그대로", bot.containerMenu != bot.inventoryMenu);

        bot.closeContainer();

        playTime(source, pass, report);
        passPoints(source, pass, report);
        claimRollback(source, pass, coins, report);
        return report.finish("시즌패스");
    }

    /**
     * 11-03 에 넓힌 점수 길 중 발전 과제 · 퀘스트 셋 다 끝낸 날. 선장 배 · 원정 한 장 · 결투 승리는 그 흐름을 끝까지 타야 해서 각자의
     * 시험(voyage · story · pvp)에서 본다.
     */
    private static void passPoints(CommandSourceStack source, SeasonPassManager pass, Report report) {

        net.minecraft.server.MinecraftServer server = source.getServer();
        Bot bot = new Bot(server.overworld(), UUID.randomUUID());

        java.util.Map<AdvancementType, AdvancementHolder> shownByType = new java.util.EnumMap<>(AdvancementType.class);
        AdvancementHolder hidden = null;
        for (AdvancementHolder holder : server.getAdvancements().getAllAdvancements()) {
            if (holder.value().display().isEmpty()) {
                hidden = hidden == null ? holder : hidden;
            } else {
                shownByType.putIfAbsent(holder.value().display().get().getType(), holder);
            }
        }

        // 가짜 플레이어는 Fabric 이 발전 과제를 막아 둬서 깬 순간(믹스인이 부르는 곳)을 직접 부른다
        int before = pass.points(bot);
        pass.onAdvancement(bot, shownByType.get(AdvancementType.TASK));
        int task = pass.points(bot) - before;
        pass.onAdvancement(bot, shownByType.get(AdvancementType.GOAL));
        int goal = pass.points(bot) - before - task;
        pass.onAdvancement(bot, shownByType.get(AdvancementType.CHALLENGE));
        int challenge = pass.points(bot) - before - task - goal;
        int beforeHidden = pass.points(bot);
        pass.onAdvancement(bot, hidden);
        report.check("발전 과제 일반 +" + task + " · 목표 +" + goal + " · 도전 +" + challenge + " · 화면에 안 보이는 과제(레시피 해금 "
                        + (hidden == null ? "없음" : hidden.id().getPath()) + ")는 0",
                task == 5 && goal == 10 && challenge == 20 && hidden != null && pass.points(bot) == beforeHidden);

        // 믹스인이 걸리는 줄(과제 보상 주기)을 못 찾았으면 서버가 아예 안 켜진다(defaultRequire 1) — 켜졌고 처리기가 붙어 있으면 된다
        boolean hooked = java.util.Arrays.stream(net.minecraft.server.PlayerAdvancements.class.getDeclaredMethods())
                .anyMatch(method -> method.getName().endsWith("servermod$passPoints"));
        report.check("발전 과제 믹스인이 붙음(안 깬 과제가 깬 것으로 바뀌는 순간)", hooked);

        QuestManager quests = QuestManager.instance();
        int beforeDay = pass.points(bot);
        quests.countFullDay(bot, "selftest");
        int once = pass.points(bot) - beforeDay;
        quests.countFullDay(bot, "selftest");
        report.check("오늘 퀘스트 셋 다 끝내면 +" + once + " · 같은 날 또 세지 않음",
                once == SeasonPass.FULL_DAY_POINTS && pass.points(bot) == beforeDay + SeasonPass.FULL_DAY_POINTS);

        pass.unload(bot.getUUID());
    }

    /**
     * 플레이 시간 점수 — 새 봇으로(위 봇은 점수가 차 있다). 봇은 접속 목록에 없어 서버 틱이 세지 않으므로
     * 1초 처리를 직접 부른다. 3시간을 다 돌려도 1만 번 남짓이라 금방이다.
     */
    private static void playTime(CommandSourceStack source, SeasonPassManager pass, Report report) {

        Bot walker = new Bot(source.getServer().overworld(), UUID.randomUUID());
        int hour = SeasonPass.PLAY_SECONDS;

        // 시선을 계속 돌리며 1시간
        for (int i = 0; i < hour; i++) {
            walker.setYRot(i % 2 == 0 ? 10 : 20);
            pass.playSecond(walker);
        }
        report.check("1시간 움직이면 +" + SeasonPass.PLAY_POINTS, pass.points(walker) == SeasonPass.PLAY_POINTS
                && pass.playSecondsLeft(walker) == hour);

        // 물길에 실려 가듯 위치만 바뀌고 시선·키는 그대로 — 처음 3분 빼고는 세지 않는다
        for (int i = 0; i < 600; i++) {
            walker.setPos(walker.getX() + 0.3, walker.getY(), walker.getZ());
            pass.playSecond(walker);
        }
        int counted = hour - pass.playSecondsLeft(walker);
        report.check("시선·키가 그대로면 " + SeasonPass.IDLE_SECONDS / 60 + "분 뒤 멈춤(위치만 바뀌어도)",
                counted == SeasonPass.IDLE_SECONDS - 1);

        // 키를 누르면 다시 센다
        walker.setLastClientInput(new Input(true, false, false, false, false, false, false));
        pass.playSecond(walker);
        report.check("키를 누르면 다시 셈", hour - pass.playSecondsLeft(walker) == counted + 1);

        // 나갔다 들어와도 이어진다(나갈 때 쓰고, 다시 읽는다)
        int left = pass.playSecondsLeft(walker);
        pass.unload(walker.getUUID());
        report.check("나갔다 와도 쌓인 시간·점수 그대로",
                pass.playSecondsLeft(walker) == left && pass.points(walker) == SeasonPass.PLAY_POINTS);

        // 두 번째 시간을 채우고, 한 시간 더 — 하루 제한 없음(10-06 사용자)
        for (int i = 0; i < left + hour; i++) {
            walker.setYRot(i % 2 == 0 ? 10 : 20);
            pass.playSecond(walker);
        }
        report.check("하루 제한 없이 3시간이면 +" + SeasonPass.PLAY_POINTS * 3,
                pass.points(walker) == SeasonPass.PLAY_POINTS * 3 && pass.playSecondsLeft(walker) == hour);

        pass.unload(walker.getUUID());
    }

    // =========================
    // 잎 순위판
    // =========================

    private static int board(CommandSourceStack source, RankingBoard boards, CoinManager coins, NameStyleManager styles) {

        Report report = new Report(source);
        ServerLevel level = source.getServer().overworld();
        NpcPosition at = new NpcPosition(5000.5, 101, 5008.5, 180);
        level.getChunk(at.blockPos());

        // 지난 시험이 남긴 [잎 부자]를 걷고 시작한다
        for (UUID owner : styles.owners(TitleCatalog.LEAF_RICH)) {
            styles.revoke(owner, TitleCatalog.LEAF_RICH);
        }

        // 시험 서버 DB 의 누구보다 많게 — 끝나면 0 으로 돌려 순위에서 빠지게 한다
        UUID rich = UUID.randomUUID();
        UUID richer = UUID.randomUUID();
        coins.createPlayer(rich, "SelfTestRich");
        coins.createPlayer(richer, "SelfTestRicher");
        coins.setCoins(rich, 4_000_000_000L);

        // 방향 170 → 블록 결에 맞춰 180
        RankingBoard.Board board = RankingBoard.spawnAt(level, RankingBoard.LEAF, new NpcPosition(at.x(), at.y(), at.z(), 170),
                RankingBoard.DEFAULT_SCALE, Component.literal("잎 순위"));
        boards.watch(board.text());
        boards.refresh();

        report.check("세우면 제목과 1위(가장 많은 사람)",
                boardText(board.text()).startsWith("잎 순위\n1위 SelfTestRich  4,000,000,000 잎"));
        int lines = boardText(board.text()).split("\n").length;
        report.check("방향은 블록 결로(170 → 180), 받침대는 땅에서 3칸×크기 위, 글자는 뒤판 앞 · 줄 수에 맞춰 가운데",
                board.stand().entityTags().contains(RankingBoard.LEAF.standTag())
                        && board.text().getYRot() == 180
                        && Math.abs(board.stand().getY() - (101 + 3 * RankingBoard.DEFAULT_SCALE)) < 1e-6
                        && Math.abs(board.text().getZ() - (5008.5 + 0.4375 * RankingBoard.DEFAULT_SCALE)) < 1e-6
                        && Math.abs(board.text().getY()
                                - (101 + RankingBoard.DEFAULT_SCALE * (0.5 + (3.625 - lines * 0.25) / 2))) < 1e-6);
        report.check("[잎 부자] — 아무도 없으면 바로 1위에게",
                styles.owners(TitleCatalog.LEAF_RICH).equals(Set.of(rich)));

        coins.setCoins(richer, 5_000_000_000L);
        boards.refresh();
        String second = boardText(board.text());
        report.check("순위가 바뀌면 글자도 바뀜(1위 SelfTestRicher, 2위 SelfTestRich)",
                second.startsWith("잎 순위\n1위 SelfTestRicher  5,000,000,000 잎\n2위 SelfTestRich  4,000,000,000 잎"));
        report.check("10명까지만", second.split("\n").length <= 11);
        report.check("1위가 바뀌어도 [잎 부자]는 바로 안 넘어감",
                styles.owners(TitleCatalog.LEAF_RICH).equals(Set.of(rich)));

        for (int minute = 1; minute < LeafCrown.MINUTES; minute++) {
            boards.refresh();
        }
        report.check(LeafCrown.MINUTES + "분 내리 1위면 [잎 부자]가 넘어감(전 1위는 잃음)",
                styles.owners(TitleCatalog.LEAF_RICH).equals(Set.of(richer)));

        board.text().discard();
        board.stand().discard();
        coins.setCoins(rich, 0);
        coins.setCoins(richer, 0);
        styles.revoke(richer, TitleCatalog.LEAF_RICH);
        return report.finish("잎 순위판");
    }

    private static String boardText(Display.TextDisplay board) {
        return ((TextDisplayAccessor) board).servermod$getText().getString();
    }

    // =========================
    // 떠돌이 상인
    // =========================

    private static int event(CommandSourceStack source, TraderEvent event, CoinManager coins, SeasonPassManager pass) {

        Report report = new Report(source);
        ServerLevel level = source.getServer().overworld();

        // 지난 시험이 남긴 게 있으면 닫고 시작한다
        event.end();

        List<AdvancementHolder> challenges = event.challenges();
        report.note("부탁 후보: " + challenges.stream().map(holder -> holder.id().toString()).toList());
        report.check("부탁 후보는 도전(보라색) 과제 전부(" + challenges.size() + "개)", challenges.size() >= 20
                && challenges.stream().allMatch(holder -> TraderEvent.display(holder).getType() == AdvancementType.CHALLENGE));

        AdvancementHolder letter = source.getServer().getAdvancements()
                .get(Identifier.withDefaultNamespace("nether/return_to_sender"));
        WanderingTrader trader = event.startAt(level, new NpcPosition(5000.5, 101, 5012.5, 85), letter);
        report.check("열면 그 자리에 태그 붙은 떠돌이 상인(움직이지 않고 다치지 않음)",
                trader != null && !trader.isRemoved() && trader.entityTags().contains(TraderEvent.TAG)
                        && trader.isNoAi() && trader.isInvulnerable());
        report.check("마감은 오늘 자정(24시간 안)", event.active() != null && event.msLeft() > 0
                && event.msLeft() <= 24 * 3_600_000L);

        Bot bot = new Bot(level, UUID.randomUUID());
        coins.createPlayer(bot.getUUID(), BOT_NAME);
        long coinsBefore = coins.getCoins(bot.getUUID());
        int pointsBefore = pass.points(bot);

        // 바닐라 기록 그대로 — 조건을 다 채우면 도전 과제를 깬 것. Fabric 이 가짜 플레이어에게는 발전 과제를 안 줘서
        // 같은 꼴의 기록을 직접 만들어 넣는다(조건마다 지금 시각이 적힌다)
        AdvancementProgress progress = new AdvancementProgress();
        progress.update(letter.value().requirements());
        report.check("아직 안 깼으면 아무 일 없음", !event.check(bot, progress) && !event.hasDone(bot));

        for (String criterion : letter.value().criteria().keySet()) {
            progress.grantProgress(criterion);
        }
        report.check("오늘 깨면 " + String.format("%,d", TraderEvent.REWARD) + " 잎 + 시즌패스 +" + SeasonPass.EVENT_POINTS,
                event.check(bot, progress) && coins.getCoins(bot.getUUID()) == coinsBefore + TraderEvent.REWARD
                        && pass.points(bot) == pointsBefore + SeasonPass.EVENT_POINTS);
        report.check("한 이벤트에 한 사람 한 번", !event.check(bot, progress)
                && coins.getCoins(bot.getUUID()) == coinsBefore + TraderEvent.REWARD);

        TraderEventGui.open(bot, event);
        String shownText = shown(bot, TraderEventGui.SLOT_CHALLENGE);
        report.check("창에 도전 과제 이름 그대로와 \"해냈습니다\"",
                shownText.contains(TraderEvent.display(letter).getTitle().getString()) && shownText.contains("해냈습니다"));
        bot.closeContainer();

        event.end();
        report.check("끝내면 상인이 사라지고 진행 중인 게 없음", event.active() == null && trader != null && trader.isRemoved());
        report.check("하루 한 번 — 오늘 이미 왔으면 주사위가 1%여도 안 옴",
                !event.roll(LocalDate.now(ZoneId.of("Asia/Seoul")).toString(), 0.01) && event.active() == null);
        report.check("다른 날 주사위 6%면 안 옴", !event.roll("2099-01-01", 0.06) && event.active() == null);
        report.check("다른 날 주사위 4%면 옴(5% 확률)", event.roll("2099-01-01", 0.04) && event.active() != null);
        event.end();

        return report.finish("떠돌이 상인");
    }

    // =========================
    // 크리스마스 트리
    // =========================

    private static int tree(CommandSourceStack source, ChristmasTree tree, CoinManager coins, NameStyleManager styles) {

        Report report = new Report(source);
        ServerLevel level = source.getServer().overworld();

        Bot bot = new Bot(level, UUID.randomUUID());
        UUID id = bot.getUUID();
        coins.createPlayer(id, BOT_NAME);
        coins.setCoins(id, 5_000_000L);
        long totalBefore = tree.total();

        report.check("1,000 잎 기부 — 잎이 빠지고 모두의 기부·내 기부가 오름",
                tree.donate(bot, 1_000) == ChristmasTree.DonateResult.DONATED
                        && coins.getCoins(id) == 5_000_000L - 1_000
                        && tree.total() == totalBefore + 1_000 && tree.donated(id) == 1_000);
        report.check("가진 것보다 많이는 못 냄(잎 그대로)",
                tree.donate(bot, 10_000_000) == ChristmasTree.DonateResult.NOT_ENOUGH && coins.getCoins(id) == 5_000_000L - 1_000);
        report.check("마감(12월 26일 0시) 뒤엔 못 냄",
                tree.donate(bot, 1_000, ChristmasTree.END) == ChristmasTree.DonateResult.CLOSED && tree.donated(id) == 1_000);

        tree.donate(bot, ChristmasTree.TITLE_STEPS[0] - 1_000);
        report.check("내 기부 누적 2만이면 [첫 장식]",
                styles.owners(TitleCatalog.EVENT.getFirst().id()).contains(id)
                        && !styles.owners(TitleCatalog.EVENT.get(1).id()).contains(id));

        // [산타] — 기부 1등만(10-14). 더 내야 넘어가고, 똑같으면 먼저 가진 사람이 그대로
        Bot rival = new Bot(level, UUID.randomUUID());
        UUID rivalId = rival.getUUID();
        coins.createPlayer(rivalId, BOT_NAME);
        ChristmasTree.Donor before = tree.santa();
        long top = Math.max(before == null ? 0 : before.amount(), tree.donated(id));
        coins.setCoins(rivalId, top + 1);
        tree.donate(rival, top + 1);
        report.check("지금 1등보다 1 잎 더 내면 [산타]가 넘어옴(한 사람만)",
                styles.owners(TitleCatalog.TREE_TOP).equals(Set.of(rivalId)) && tree.santa() != null
                        && tree.santa().uuid().equals(rivalId) && tree.santa().amount() == top + 1);
        long tie = tree.donated(rivalId) - tree.donated(id);
        coins.setCoins(id, tie + 1);
        tree.donate(bot, tie);
        report.check("똑같이 내면 먼저 가진 사람이 그대로", tree.donated(id) == tree.donated(rivalId)
                && styles.owners(TitleCatalog.TREE_TOP).equals(Set.of(rivalId)));
        tree.donate(bot, 1);
        report.check("1 잎 더 내면 넘어오고 앞사람은 뺏김", styles.owners(TitleCatalog.TREE_TOP).equals(Set.of(id)));
        report.check("트리 창에 기부 1등이 보임", TreeWindow.payload(bot, 1, true).topAmount() == tree.donated(id)
                && TreeWindow.payload(rival, 1, true).topAmount() == tree.donated(id));

        report.check("단계 경계(14만 9,999 → 0단계, 15만 → 1단계, 300만 → 5단계)",
                ChristmasTree.stageOf(149_999) == 0 && ChristmasTree.stageOf(150_000) == 1
                        && ChristmasTree.stageOf(2_999_999) == 4 && ChristmasTree.stageOf(3_000_000) == 5);

        // 세워 둔 트리 — 다음 단계 금액이 모이면 모델이 바뀌어야 한다
        Display.ItemDisplay shown = ChristmasTree.spawnTree(level, new NpcPosition(5000.5, 101, 5016.5, 0), 1.0, tree.stage());
        tree.watch(shown);
        int stage = tree.stage();

        if (stage < ChristmasTree.STAGES.length - 1) {
            long need = ChristmasTree.STAGES[stage + 1] - tree.total();
            coins.setCoins(id, need);
            tree.donate(bot, need);
            report.check("다음 단계 금액이 모이면 단계가 오르고 세워 둔 트리 모델이 바뀜(" + stage + " → " + (stage + 1) + ")",
                    tree.stage() == stage + 1 && treeModel(shown).equals("log_servermod:christmas_tree_" + (stage + 1)));
        } else {
            report.note("시험 서버의 트리가 이미 5단계라 단계 오르기는 건너뜀(시험 DB 에 기부가 쌓였다)");
        }

        tree.preview(0);
        report.check("미리보기는 그 단계 모델을 잠깐 보여 줌", treeModel(shown).equals("log_servermod:christmas_tree_0"));
        tree.preview(tree.stage());

        // 초기화 — 시험 DB 의 기부도 같이 지워진다(그래서 다음 시험에서도 단계 오르기를 본다)
        ChristmasTree.Cleared cleared = tree.clearDonations();
        report.check("초기화 — 기부 기록·단계·트리 칭호가 처음으로, 세워 둔 트리는 0단계 모델",
                cleared != null && cleared.donors() >= 1 && tree.total() == 0 && tree.stage() == 0 && tree.donated(id) == 0
                        && TitleCatalog.EVENT.stream().allMatch(title -> styles.owners(title.id()).isEmpty())
                        && styles.owners(TitleCatalog.TREE_TOP).isEmpty() && tree.santa() == null
                        && treeModel(shown).equals("log_servermod:christmas_tree_0"));

        // 자리 명령 한 벌 — 셋 다 같은 이름이 먹어야 한다(10-07 "명령어마다 계속 바뀌니까")
        List<String> same = List.of("순위판", "트리", "상인이벤트").stream()
                .flatMap(root -> List.of(" 정보", " 설치", " 방향", " 방향 북쪽", " 방향 36.5", " 원래대로").stream()
                        .map(sub -> root + sub))
                .collect(java.util.stream.Collectors.toCollection(ArrayList::new));
        same.addAll(List.of("순위판 크기 0.5", "트리 크기 1.5", "순위판 제거", "트리 제거", "트리 미리보기 3",
                "트리 초기화", "트리 초기화 확인", "상인이벤트 시작", "상인이벤트 끝",
                "주민", "주민 목록", "주민 다시읽기", "주민 상점 정보", "주민 퀘스트 설치", "주민 낚시꾼 방향 북쪽",
                "주민 대결장관리인 원래대로", "npc 상점 방향 -90", "npc"));
        List<String> broken = same.stream().filter(line -> !parses(source, line)).toList();
        report.check("순위판·트리·상인이벤트·주민 모두 정보·설치·방향·원래대로, 크기·제거는 순위판·트리"
                + (broken.isEmpty() ? "" : " — 안 먹는 것: " + broken), broken.isEmpty());
        report.check("상인은 크기·제거가 없음(상인이벤트 크기·제거는 안 먹음)",
                !parses(source, "상인이벤트 크기 1") && !parses(source, "상인이벤트 제거"));

        report.check("답 모양 — 방향은 F3 처럼 \"36.5(남서쪽)\"·\"180.0(북쪽)\"·\"-90.0(동쪽)\", 크기 \"3\"·\"0.25\", 설치는 블록 가운데·블록 결",
                PlaceCommands.yaw(36.5F).equals("36.5(남서쪽)") && PlaceCommands.yaw(-180F).equals("180.0(북쪽)")
                        && PlaceCommands.yaw(270F).equals("-90.0(동쪽)") && PlaceCommands.yaw(-142.5F).equals("-142.5(북동쪽)")
                        && PlaceCommands.number(3.0).equals("3") && PlaceCommands.number(0.25).equals("0.25")
                        && PlaceCommands.standing(-100.3, 70, 146.9, 172).equals(new NpcPosition(-100.5, 70, 146.5, 180)));

        shown.discard();
        for (Title title : TitleCatalog.EVENT) {
            styles.revoke(id, title.id());
        }
        return report.finish("트리");
    }

    /** 이 명령 줄이 끝까지 먹고 실행할 것이 있는지 — 실행은 하지 않는다. */
    static boolean parses(CommandSourceStack source, String line) {
        ParseResults<CommandSourceStack> parse = source.getServer().getCommands().getDispatcher().parse(line, source);
        return !parse.getReader().canRead() && parse.getExceptions().isEmpty() && parse.getContext().getCommand() != null;
    }

    private static String treeModel(Display.ItemDisplay tree) {
        return String.valueOf(((ItemDisplayAccessor) tree).servermod$getItemStack().get(DataComponents.ITEM_MODEL));
    }

    // =========================
    // 도우미
    // =========================

    /** 클라이언트가 칸을 좌클릭했을 때 서버가 받는 것과 같은 호출. */
    static void click(Bot bot, int slot) {
        bot.containerMenu.clicked(slot, 0, ContainerInput.PICKUP, bot);
    }

    /** 열린 창 그 칸에 보이는 글자 — 이름과 설명 줄을 줄바꿈으로 이어 붙인다. */
    static String shown(Bot bot, int slot) {
        ItemStack stack = bot.containerMenu.getSlot(slot).getItem();
        StringBuilder text = new StringBuilder(stack.getHoverName().getString());
        ItemLore lore = stack.get(DataComponents.LORE);
        if (lore != null) {
            lore.lines().forEach(line -> text.append('\n').append(line.getString()));
        }
        return text.toString();
    }

    /** 열린 창(가방 칸 빼고)에서 이름이 이것인 칸. 없으면 -1. */
    static int slotNamed(Bot bot, String name) {
        int size = bot.containerMenu.slots.size() - 36;
        for (int slot = 0; slot < size; slot++) {
            ItemStack stack = bot.containerMenu.getSlot(slot).getItem();
            if (!stack.isEmpty() && stack.getHoverName().getString().equals(name)) {
                return slot;
            }
        }
        return -1;
    }

    /** 글자에 처음 칠해진 색(RGB). 색이 없으면 null. */
    static Integer colorOf(Component text) {
        return text.visit((style, part) -> part.isEmpty() || style.getColor() == null
                ? Optional.<Integer>empty() : Optional.of(style.getColor().getValue()), Style.EMPTY).orElse(null);
    }

    /**
     * 가짜 플레이어를 접속 목록에 넣는다/뺀다 — 접속한 사람만 보는 기능(귀환 주문서 3초 뒤 이동, 도를 넘은 행운)을
     * 시험할 때. 월드의 플레이어 목록에는 넣지 않아서 몹·청크는 이 봇을 모른다. 넣었으면 끝날 때 꼭 뺀다.
     */
    static void online(Bot bot, boolean on) {
        PlayerList list = bot.level().getServer().getPlayerList();
        if (on) {
            list.getPlayers().add(bot);
            list.getPlayersByUUID().put(bot.getUUID(), bot);
        } else {
            list.getPlayers().remove(bot);
            list.getPlayersByUUID().remove(bot.getUUID());
        }
    }

    /** 돌 한 개를 들고 이 블록 윗면을 우클릭한다. */
    static void place(Bot bot, ServerLevel level, BlockPos against) {
        bot.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.STONE, 1));
        bot.gameMode.useItemOn(bot, level, bot.getMainHandItem(), InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(against.above()), Direction.UP, against, false));
    }

    private static QuestState state(QuestManager quests, Difficulty difficulty) {
        return quests.getData(BOT_ID).state(difficulty);
    }

    private static int progress(QuestManager quests, Difficulty difficulty) {
        return quests.getData(BOT_ID).progress(difficulty);
    }

    static int count(Bot bot, Item item) {
        return bot.getInventory().countItem(item);
    }

    /** 눈사람을 몇 틱 돌린다 — 가짜 플레이어는 서버 틱을 기다리지 않고 바로 확인한다. */
    private static void tick(SnowmanWand snowmen, int ticks) {
        for (int i = 0; i < ticks; i++) {
            snowmen.tick();
        }
    }

    /** 가방에서 이 아이템을 전부 꺼내 하나로 돌려준다(손에 쥐여 주거나 남에게 넘기기용). */
    static ItemStack takeAll(Bot bot, Item item) {

        ItemStack found = ItemStack.EMPTY;

        for (int slot = 0; slot < bot.getInventory().getContainerSize(); slot++) {
            ItemStack stack = bot.getInventory().getItem(slot);
            if (stack.is(item)) {
                found = stack.copy();
                bot.getInventory().setItem(slot, ItemStack.EMPTY);
            }
        }

        return found;
    }

    /**
     * 창이 열리는 가짜 플레이어. Fabric 의 FakePlayer 는 창 열기를 무시해서 그대로는 클릭을 시험할
     * 수 없다. 바닐라 openMenu 와 같은 순서로 창을 붙인다(동기화 연결은 빼도 된다 — 받을 클라이언트가 없다).
     */
    static final class Bot extends FakePlayer {

        private int menuCounter;

        /** 보내진 곳들(마지막이 가장 최근). 다른 월드로는 정말 보내지 않는다 — 가짜 플레이어가 그 월드에 남는다. */
        final List<TeleportTransition> teleports = new ArrayList<>();

        /** true 면 맞는다(귀환 주문서 "맞으면 취소" 시험). Fabric 가짜 플레이어는 원래 늘 무적이다. */
        boolean vulnerable;

        /** 받은 채팅(글만) — 누가 무슨 말을 했나 보는 시험용. */
        final List<String> chat = new ArrayList<>();

        Bot(ServerLevel level) {
            this(level, BOT_ID);
        }

        Bot(ServerLevel level, UUID id) {
            super(level, new GameProfile(id, BOT_NAME));
        }

        /** 이름으로 찾는 시험(결투 신청 등)용 — 보통 봇은 이름이 다 같다. 16자 안. */
        Bot(ServerLevel level, UUID id, String name) {
            super(level, new GameProfile(id, name));
        }

        @Override
        public ServerPlayer teleport(TeleportTransition transition) {
            teleports.add(transition);
            return transition.newLevel() == level() ? super.teleport(transition) : this;
        }

        @Override
        public void sendSystemMessage(net.minecraft.network.chat.Component message) {
            chat.add(message.getString());
            super.sendSystemMessage(message);
        }

        @Override
        public boolean isInvulnerableTo(ServerLevel level, DamageSource source) {
            return !vulnerable;
        }

        @Override
        public OptionalInt openMenu(MenuProvider provider) {

            if (provider == null) {
                return OptionalInt.empty();
            }

            if (containerMenu != inventoryMenu) {
                closeContainer();
            }

            menuCounter = menuCounter % 100 + 1;
            AbstractContainerMenu menu = provider.createMenu(menuCounter, getInventory(), this);

            if (menu == null) {
                return OptionalInt.empty();
            }

            containerMenu = menu;
            return OptionalInt.of(menuCounter);
        }
    }

    static final class Report {

        private final CommandSourceStack source;
        private int passed;
        private int failed;

        Report(CommandSourceStack source) {
            this.source = source;
        }

        void check(String name, boolean ok) {

            if (ok) {
                passed++;
            } else {
                failed++;
            }

            ServerMod.LOGGER.info("[selftest] {} {}", ok ? "PASS" : "FAIL", name);
            source.sendSuccess(() -> Component.literal((ok ? "PASS " : "FAIL ") + name)
                    .withStyle(ok ? ChatFormatting.GREEN : ChatFormatting.RED), false);
        }

        void note(String text) {
            ServerMod.LOGGER.info("[selftest] {}", text);
        }

        int finish(String what) {
            ServerMod.LOGGER.info("[selftest] {} 끝: 통과 {} · 실패 {}", what, passed, failed);
            return failed == 0 ? 1 : 0;
        }
    }
}
