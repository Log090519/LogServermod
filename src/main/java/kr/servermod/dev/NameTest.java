package kr.servermod.dev;

import kr.servermod.coin.CoinManager;
import kr.servermod.dev.SelfTest.Bot;
import kr.servermod.dev.SelfTest.Report;
import kr.servermod.gui.ChestGui;
import kr.servermod.name.NameColor;
import kr.servermod.name.NameStyleGui;
import kr.servermod.name.NameStyleManager;
import kr.servermod.name.TitleCatalog;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;

import java.lang.reflect.Field;
import java.util.Map;
import java.util.UUID;

import static kr.servermod.dev.SelfTest.click;
import static kr.servermod.dev.SelfTest.colorOf;
import static kr.servermod.dev.SelfTest.parses;
import static kr.servermod.dev.SelfTest.shown;
import static kr.servermod.dev.SelfTest.slotNamed;

/**
 * /selftest name — 이름 색·칭호를 창 클릭 그대로 밟는다(10-08 전체 기능 시험 때 붙임).
 *
 * <p>사기(확인 창 → 잎 빠짐 → 바로 달림), 가진 것끼리 공짜로 바꾸기·떼기, 시즌패스 색·업적 칭호는 못 삼, 잎 부족,
 * 이미 가짐, 채팅·입장에 쓰는 이름({@code getDisplayName})과 탭 이름, 운영자 칭호는 가진 사람 창에만, 지급·회수,
 * 나갔다 들어온 것처럼 DB 에서 다시 읽어도 그대로인지.
 */
final class NameTest {

    /** 첫 화면 · 색 · 칭호 · 확인 창 칸(NameStyleGui). */
    private static final int MAIN_COLOR = 11;
    private static final int MAIN_PREVIEW = 13;
    private static final int MAIN_TITLE = 15;
    private static final int BACK = 22;
    private static final int CONFIRM = 11;
    private static final int CONFIRM_INFO = 13;
    private static final int SPECIAL_CORNER = 26;
    private static final int FIRST_ACHIEVEMENT = 18;

    private NameTest() {
    }

    static int run(CommandSourceStack source, NameStyleManager styles, CoinManager coins) {

        Report report = new Report(source);
        ServerLevel level = source.getServer().overworld();
        BlockPos spot = new BlockPos(5000, 101, 5050);
        Bot bot = ShopTest.fresh(level, coins, 300_000, spot);
        UUID id = bot.getUUID();
        String name = bot.getName().getString();

        ChestGui.open(bot, new NameStyleGui.Main(styles, null));
        report.check("첫 화면 미리보기 — 꾸민 게 없으면 이름 그대로", shown(bot, MAIN_PREVIEW).startsWith(name + "\n"));

        // ---- 이름 색 ----
        click(bot, MAIN_COLOR);
        click(bot, slotNamed(bot, "빨강"));
        report.check("안 가진 색을 누르면 구매 확인 창(가격 100000 잎)", shown(bot, CONFIRM).equals("구매")
                && shown(bot, CONFIRM_INFO).contains("구매 가격: 100000 잎"));
        click(bot, CONFIRM);
        report.check("빨강 사기 — 10만 잎 빠지고 바로 칠해짐", coins.getCoins(id) == 200_000
                && styles.owns(bot, NameColor.RED) && styles.color(bot) == NameColor.RED);
        report.check("채팅·입장 이름이 빨강(" + hex(colorOf(bot.getDisplayName())) + ")",
                bot.getDisplayName().getString().equals(name) && Integer.valueOf(0xFF5555).equals(colorOf(bot.getDisplayName())));

        click(bot, slotNamed(bot, "기본"));
        report.check("\"기본\"을 누르면 색을 빼고 산 색은 그대로", styles.color(bot) == null && styles.owns(bot, NameColor.RED)
                && colorOf(bot.getDisplayName()) == null);
        click(bot, slotNamed(bot, "빨강"));
        report.check("가진 색은 다시 눌러도 공짜", styles.color(bot) == NameColor.RED && coins.getCoins(id) == 200_000);

        click(bot, slotNamed(bot, "노을"));
        report.check("시즌패스 색(노을)은 눌러도 확인 창이 안 뜨고 못 삼", !shown(bot, CONFIRM).equals("구매")
                && !styles.owns(bot, NameColor.SUNSET) && coins.getCoins(id) == 200_000);

        click(bot, slotNamed(bot, "무지개"));
        boolean warned = shown(bot, CONFIRM_INFO).contains("300000 잎이 부족합니다");
        click(bot, CONFIRM);
        report.check("무지개(50만) — 확인 창에 \"30만 잎이 부족\", 눌러도 안 사짐", warned
                && !styles.owns(bot, NameColor.RAINBOW) && coins.getCoins(id) == 200_000);
        report.check("이미 가진 색은 또 못 삼(잎 그대로)", styles.buy(bot, NameColor.RED) == NameStyleManager.Result.ALREADY_OWNED
                && coins.getCoins(id) == 200_000);

        // ---- 칭호 ----
        click(bot, BACK);
        click(bot, MAIN_TITLE);
        int event = slotNamed(bot, "[첫 장식]");
        report.check("칭호 창 둘째 줄에 시즌패스·트리 칭호, 셋째 줄 왼쪽에 업적 칭호 셋([대장장이]~[삼시세퀘] — [지주]는 10-27 부지 폐지로 뺐다)",
                event >= 9 && event <= 17 && shown(bot, event).contains("이벤트 칭호")
                        && slotNamed(bot, "[서버 개척자]") == 9
                        && shown(bot, FIRST_ACHIEVEMENT).startsWith("[대장장이]") && shown(bot, FIRST_ACHIEVEMENT).contains("업적 칭호")
                        && slotNamed(bot, "[삼시세퀘]") == FIRST_ACHIEVEMENT + 2);
        report.check("운영자 칭호는 안 가졌으면 안 보임", bot.containerMenu.getSlot(SPECIAL_CORNER).getItem().isEmpty());

        click(bot, slotNamed(bot, "[농부]"));
        click(bot, CONFIRM);
        report.check("[농부] 사기 — 10만 잎 빠지고 바로 달림", coins.getCoins(id) == 100_000
                && styles.title(bot) == TitleCatalog.byId("farmer"));
        report.check("채팅·입장 이름 \"[농부]" + name + "\"", bot.getDisplayName().getString().equals("[농부]" + name));
        Component tab = bot.getTabListDisplayName();
        report.check("탭 목록·머리 위 이름도 \"[농부]" + name + "\"", tab != null && tab.getString().equals("[농부]" + name));

        click(bot, slotNamed(bot, "[대장장이]"));
        report.check("업적 칭호([대장장이])는 눌러도 못 삼", !shown(bot, CONFIRM).equals("구매")
                && !styles.owns(bot, TitleCatalog.byId(TitleCatalog.BLACKSMITH)));

        click(bot, slotNamed(bot, "[부자]"));
        click(bot, CONFIRM);
        report.check("[부자](100만)는 잎이 모자라 안 사짐", !styles.owns(bot, TitleCatalog.byId("rich"))
                && coins.getCoins(id) == 100_000);

        click(bot, slotNamed(bot, "칭호 없음"));
        report.check("\"칭호 없음\" — 떼도 산 칭호는 그대로", styles.title(bot) == null
                && styles.owns(bot, TitleCatalog.byId("farmer")) && bot.getDisplayName().getString().equals(name));

        // ---- 운영자 지급·회수 ----
        report.check("운영자 칭호 지급 — 단 게 없으면 바로 달림", styles.grant(id, "staff")
                && styles.title(bot) == TitleCatalog.byId("staff"));
        report.check("같은 칭호를 또 주면 아무 일 없음", !styles.grant(id, "staff"));
        click(bot, BACK);
        click(bot, MAIN_TITLE);
        report.check("가진 사람 창에만 셋째 줄 끝에 [운영자]", shown(bot, SPECIAL_CORNER).startsWith("[운영자]"));
        report.check("달고 있던 칭호를 거두면 떼짐", styles.revoke(id, "staff") && styles.title(bot) == null
                && !styles.owns(bot, TitleCatalog.byId("staff")));

        click(bot, slotNamed(bot, "[농부]"));
        report.check("가진 칭호는 다시 눌러도 공짜", styles.title(bot) == TitleCatalog.byId("farmer") && coins.getCoins(id) == 100_000);
        bot.closeContainer();

        // ---- 나갔다 들어온 것처럼 — 메모리에서 지우고 DB 에서 다시 읽는다 ----
        forget(styles, id);
        report.check("DB 에서 다시 읽어도 색·칭호 그대로(빨강, [농부])", styles.color(bot) == NameColor.RED
                && styles.title(bot) == TitleCatalog.byId("farmer") && styles.ownedColors(bot) == 1
                && styles.ownedTitles(bot) == 1);

        report.check("명령: /칭호 · /칭호 grant · /칭호 revoke", parses(source, "칭호")
                && parses(source, "칭호 grant " + name + " farmer") && parses(source, "칭호 revoke " + name + " farmer"));
        report.check("플레이어는 /칭호 · /시즌패스 · /패스 를 못 씀(관리자 전용)", !parses(bot.createCommandSourceStack(), "칭호")
                && !parses(bot.createCommandSourceStack(), "시즌패스") && !parses(bot.createCommandSourceStack(), "패스"));

        styles.revoke(id, "farmer");
        coins.setCoins(id, 0);
        return report.finish("칭호·이름 색");
    }

    /** 접속을 끊은 것처럼 메모리의 상태를 지운다(다음에 물으면 DB 에서 다시 읽는다). */
    @SuppressWarnings("unchecked")
    private static void forget(NameStyleManager styles, UUID id) {
        try {
            Field field = NameStyleManager.class.getDeclaredField("profiles");
            field.setAccessible(true);
            ((Map<UUID, ?>) field.get(styles)).remove(id);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String hex(Integer rgb) {
        return rgb == null ? "색 없음" : String.format("#%06X", rgb);
    }
}
