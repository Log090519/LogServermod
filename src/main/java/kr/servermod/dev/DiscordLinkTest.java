package kr.servermod.dev;

import kr.servermod.coin.CoinManager;
import kr.servermod.dev.SelfTest.Bot;
import kr.servermod.dev.SelfTest.Report;
import kr.servermod.discord.DiscordBot;
import kr.servermod.discord.DiscordLink;
import kr.servermod.name.NameStyleManager;
import kr.servermod.ranking.RankingBoard;
import kr.servermod.shop.ShopActionPayload;
import kr.servermod.shop.ShopWindow;
import kr.servermod.shop.ShopWindowPayload;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static kr.servermod.dev.ShopTest.fresh;

/**
 * /selftest discord — 디스코드 닉네임 연동(11-04). 진짜 디스코드 대신 가짜를 끼워 숫자 → 연동 → 보이는 이름 → 별명 바뀜 → 해제까지.
 */
final class DiscordLinkTest {

    /** 가짜 디스코드 — 채널 글 · 서버 멤버를 넣어 두고, 봇이 단 답글을 모은다. */
    private static final class Fake implements DiscordBot.Api {

        final List<DiscordBot.Message> queue = new ArrayList<>();
        final Map<String, DiscordBot.Member> members = new HashMap<>();
        final List<String> replies = new ArrayList<>();

        @Override
        public List<DiscordBot.Message> messagesAfter(String channelId, String afterId) {
            List<DiscordBot.Message> out = List.copyOf(queue);
            queue.clear();
            return out;
        }

        @Override
        public DiscordBot.Member member(String guildId, String userId) {
            return members.get(userId);
        }

        @Override
        public void reply(String channelId, String messageId, String text) {
            replies.add(text);
        }
    }

    private DiscordLinkTest() {
    }

    /** 그 시각에 쓴 글의 번호(snowflake). */
    private static String idAt(long millis, int seq) {
        return Long.toString(((millis - 1_420_070_400_000L) << 22) | seq);
    }

    static int run(CommandSourceStack source, NameStyleManager styles, CoinManager coins) {

        Report report = new Report(source);
        cleaning(report);

        DiscordLink link = DiscordLink.instance();
        if (link == null) {
            report.check("디스코드 연동이 서버에 붙어 있음", false);
            return report.finish("디스코드 연동");
        }

        boolean wasEnabled = link.enabled();
        ServerLevel level = source.getServer().overworld();
        BlockPos spot = new BlockPos(5000, 101, 5200);
        level.getChunk(spot);

        Bot bot = fresh(level, coins, 0, spot);
        Bot other = fresh(level, coins, 0, spot);
        String mcName = bot.getName().getString();

        // 꺼져 있을 때(봇 설정 없음) — 창에 잠김, 숫자 안 나옴
        if (!wasEnabled) {
            int session = ShopWindow.begin(bot, false);
            ShopWindowPayload payload = ShopWindow.payload(bot, session, true);
            report.check("봇 설정이 없으면 꺼짐 — 창 칸 비어 있음 · 숫자 안 나옴",
                    payload.discord().channel().isEmpty() && link.requestCode(bot) == null);
        }

        Fake fake = new Fake();
        Runnable restore = link.swapForTest(fake, List.of(bot, other));

        try {
            flow(report, link, fake, bot, other, mcName, styles);
        } finally {
            link.unlink(bot.getUUID());
            link.unlink(other.getUUID());
            restore.run();
        }

        report.check("시험 뒤 원래 상태로(켜짐 " + wasEnabled + ")", link.enabled() == wasEnabled);
        return report.finish("디스코드 연동");
    }

    private static void cleaning(Report report) {

        report.check("이름 정리: 이모지 · 앞뒤 빈칸 빼기", "홍길동".equals(DiscordLink.clean("  홍길동 🎮 ")));
        report.check("이름 정리: § 빼기(색 기호로 못 꾸밈)", "c빨강".equals(DiscordLink.clean("§c빨강")));
        report.check("이름 정리: 안 보이는 글자 · 이모지 모양 선택자 빼기, ★ ☀ 같은 기호는 남김",
                "해☀달".equals(DiscordLink.clean("해​☀️달")) && "★별★".equals(DiscordLink.clean("★별★")));
        report.check("이름 정리: 빈칸 여러 개는 하나로", "a b".equals(DiscordLink.clean("a    b")));
        report.check("이름 정리: 16자까지", "가나다라마바사아자차카타파하가나".equals(DiscordLink.clean("가나다라마바사아자차카타파하가나다라마")));
        report.check("이름 정리: 남는 게 없으면 없음(null)", DiscordLink.clean("🎮🔥") == null && DiscordLink.clean("   ") == null);
    }

    private static void flow(Report report, DiscordLink link, Fake fake, Bot bot, Bot other, String mcName,
                             NameStyleManager styles) {

        long now = System.currentTimeMillis();
        fake.members.put("111", new DiscordBot.Member("길동이 🎮", "홍길동"));

        // 숫자 받기 — 창 단추로
        int session = ShopWindow.begin(bot, false);
        ShopWindow.handle(bot, ShopActionPayload.name(session, ShopActionPayload.DISCORD_LINK, ""));
        String code = link.codeOf(bot.getUUID());
        ShopWindowPayload before = ShopWindow.payload(bot, session, true);
        report.check("[연동하기] → 6자리 숫자 · 채팅 안내 · 창에 숫자와 채널(" + code + ")",
                code.matches("\\d{6}") && bot.chat.stream().anyMatch(line -> line.contains(code) && line.contains("#시험-연동"))
                        && code.equals(before.discord().code()) && "#시험-연동".equals(before.discord().channel())
                        && before.discord().name().isEmpty());
        report.check("한 번 더 눌러도 같은 숫자", code.equals(link.requestCode(bot)));

        // 숫자를 받기 전에 쓴 글 · 봇 글 · 틀린 숫자는 안 센다
        fake.queue.add(new DiscordBot.Message(idAt(now - 5 * 60_000L, 1), "111", "홍길동", false, code));
        fake.queue.add(new DiscordBot.Message(idAt(now, 2), "999", "어떤봇", true, code));
        fake.queue.add(new DiscordBot.Message(idAt(now, 3), "111", "홍길동", false, "1234567"));
        link.pollNow();
        report.check("숫자 받기 전 글 · 봇 글 · 7자리 숫자는 무시", DiscordLink.displayName(bot.getUUID()) == null
                && code.equals(link.codeOf(bot.getUUID())) && fake.replies.isEmpty());

        // 맞는 글 — 문장 속 숫자도 된다
        fake.queue.add(new DiscordBot.Message(idAt(now + 1000, 4), "111", "홍길동", false, "제 코드는 " + code + " 입니다"));
        link.pollNow();
        report.check("맞는 글 → 연동 · 서버 별명(이모지 뺌) \"" + DiscordLink.displayName(bot.getUUID()) + "\"",
                "길동이".equals(DiscordLink.displayName(bot.getUUID())) && link.codeOf(bot.getUUID()).isEmpty());
        report.check("디스코드에 답글 · 게임에 안내",
                fake.replies.size() == 1 && fake.replies.get(0).contains(mcName) && fake.replies.get(0).contains("길동이")
                        && bot.chat.stream().anyMatch(line -> line.contains("연동됐어요")));

        // 보이는 곳 — 이름 꾸미기(채팅 · 탭 · 머리 위) · 순위판 · 창
        report.check("이름 꾸미기 이름이 디스코드 이름(" + styles.currentName(bot).getString() + ")",
                styles.currentName(bot).getString().contains("길동이") && !styles.currentName(bot).getString().contains(mcName)
                        && "길동이".equals(NameStyleManager.shownName(bot)));
        String board = RankingBoard.render(RankingBoard.LEAF,
                List.of(new RankingBoard.Row(bot.getUUID(), mcName, 1234))).getString();
        report.check("순위판에 디스코드 이름", board.contains("길동이") && !board.contains(mcName));
        ShopWindowPayload linked = ShopWindow.payload(bot, session, true);
        report.check("창: 연동한 이름이 보이고 숫자는 사라짐", "길동이".equals(linked.discord().name()) && linked.discord().code().isEmpty());
        report.check("이미 연동했으면 숫자 안 나옴", link.requestCode(bot) == null);

        // 같은 디스코드 계정으로 다른 마크 계정은 안 된다
        String otherCode = link.requestCode(other);
        fake.queue.add(new DiscordBot.Message(idAt(now + 2000, 5), "111", "홍길동", false, otherCode));
        link.pollNow();
        report.check("같은 디스코드로 두 번째 마크 계정은 거절 · 디스코드 · 게임에 알림",
                DiscordLink.displayName(other.getUUID()) == null && fake.replies.size() == 2
                        && fake.replies.get(1).contains("이미 다른") && other.chat.stream().anyMatch(line -> line.contains("이미 다른")));

        // 서버 멤버가 아니면(별명을 못 읽으면) 디스코드 표시 이름으로
        String thirdCode = link.requestCode(other);
        fake.queue.add(new DiscordBot.Message(idAt(now + 3000, 6), "222", "철수★★", false, thirdCode));
        link.pollNow();
        report.check("별명을 못 읽으면 디스코드 표시 이름(" + DiscordLink.displayName(other.getUUID()) + ")",
                "철수★★".equals(DiscordLink.displayName(other.getUUID())));

        // 디스코드에서 별명을 바꾸면 다시 볼 때 따라 바뀐다
        fake.members.put("111", new DiscordBot.Member(null, "새이름"));
        link.refresh(bot.getUUID());
        report.check("별명을 지우면 표시 이름으로 바뀜(" + DiscordLink.displayName(bot.getUUID()) + ")",
                "새이름".equals(DiscordLink.displayName(bot.getUUID())));
        fake.members.remove("111");
        link.refresh(bot.getUUID());
        report.check("디스코드 서버를 나가도 이름은 그대로", "새이름".equals(DiscordLink.displayName(bot.getUUID())));

        // 창의 [해제] → 마크 닉으로
        ShopWindow.handle(bot, ShopActionPayload.name(session, ShopActionPayload.DISCORD_UNLINK, ""));
        report.check("[해제] → 다시 마크 닉(" + styles.currentName(bot).getString() + ")",
                DiscordLink.displayName(bot.getUUID()) == null && styles.currentName(bot).getString().contains(mcName)
                        && ShopWindow.payload(bot, session, true).discord().name().isEmpty());
        ShopWindow.handle(bot, ShopActionPayload.close(session));
    }
}
