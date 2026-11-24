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

import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static kr.servermod.dev.ShopTest.fresh;

/**
 * /selftest discordlink — 디스코드 닉네임 연동(11-04, 1.4.1 단추). 진짜 디스코드 대신 가짜를 끼워 단추 누름 → 나만 보이는 숫자 →
 * /연동 숫자 → 보이는 이름 → 답 고침 → 별명 바뀜 → 해제까지, 그리고 틀린 숫자 다섯 번 막힘 · 만료 · 다른 디스코드 서버 · 이미 연동한 계정.
 * 진짜 디스코드 연결(게이트웨이)은 봇 토큰이 있는 서버에서 /디스코드연동 정보 로 본다.
 */
final class DiscordLinkTest {

    /** 가짜 디스코드 — 서버 멤버를 넣어 두고, 봇이 단 답 · 고친 답 · 올린 단추 글을 모은다. */
    private static final class Fake implements DiscordBot.Api {

        final Map<String, DiscordBot.Member> members = new HashMap<>();
        /** 답 하나 = 누름 token + 글. */
        final List<String[]> responses = new ArrayList<>();
        final List<String[]> edits = new ArrayList<>();
        final List<String> posts = new ArrayList<>();

        @Override
        public DiscordBot.Member member(String guildId, String userId) {
            return members.get(userId);
        }

        @Override
        public void respond(String interactionId, String interactionToken, String text) {
            responses.add(new String[]{interactionToken, text});
        }

        @Override
        public void editResponse(String applicationId, String interactionToken, String text) {
            edits.add(new String[]{interactionToken, text});
        }

        @Override
        public String postButton(String channelId, String content, String label, String customId) {
            posts.add(channelId + "|" + label + "|" + customId + "|" + content);
            return "1";
        }

        String lastResponse() {
            return responses.isEmpty() ? "" : responses.getLast()[1];
        }
    }

    private DiscordLinkTest() {
    }

    private static int clicks;

    /** 디스코드 단추 누름(INTERACTION_CREATE 의 d) — 진짜 모양 그대로. */
    private static JsonObject click(String guild, String userId, String username, String globalName, String nick, String customId) {
        JsonObject user = new JsonObject();
        user.addProperty("id", userId);
        user.addProperty("username", username);
        if (globalName != null) {
            user.addProperty("global_name", globalName);
        }
        JsonObject member = new JsonObject();
        member.add("user", user);
        if (nick != null) {
            member.addProperty("nick", nick);
        }
        JsonObject data = new JsonObject();
        data.addProperty("custom_id", customId);
        data.addProperty("component_type", 2);
        JsonObject d = new JsonObject();
        d.addProperty("id", "9" + (++clicks));
        d.addProperty("application_id", "777");
        d.addProperty("token", "tok" + clicks);
        d.addProperty("type", 3);
        d.addProperty("guild_id", guild);
        d.add("member", member);
        d.add("data", data);
        return d;
    }

    /** 답에서 숫자를 꺼낸다. */
    private static String codeIn(String text) {
        java.util.regex.Matcher matcher = java.util.regex.Pattern.compile("\\*\\*(\\d{6})\\*\\*").matcher(text);
        return matcher.find() ? matcher.group(1) : "";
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

        // 꺼져 있을 때(봇 설정 없음) — 창에 잠김, /연동 은 꺼져 있다고
        if (!wasEnabled) {
            int session = ShopWindow.begin(bot, false);
            ShopWindowPayload payload = ShopWindow.payload(bot, session, true);
            report.check("봇 설정이 없으면 꺼짐 — 창 칸 비어 있음 · [연동하기] 안내 없음 · /연동 은 꺼져 있다고",
                    payload.discord().channel().isEmpty() && !link.guide(bot)
                            && link.link(bot, "123456").getString().contains("꺼져"));
            ShopWindow.handle(bot, ShopActionPayload.close(session));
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

        String button = DiscordLink.BUTTON_ID;

        // 관리자 명령으로 단추 글 올리기
        List<String> done = new ArrayList<>();
        link.postButton(done::add);
        report.check("/디스코드연동 버튼 → 연동 채널(2)에 [Minecraft 연동하기] 단추 글 · 관리자에게 고정하라고",
                fake.posts.size() == 1 && fake.posts.getFirst().startsWith("2|Minecraft 연동하기|" + button + "|")
                        && fake.posts.getFirst().contains("**Minecraft와 Discord 계정 연동**") && fake.posts.getFirst().contains("`/연동해제`")
                        && done.size() == 1 && done.getFirst().contains("고정"));

        // 상점 창 [연동하기] → 채팅에 방법
        int session = ShopWindow.begin(bot, false);
        ShopWindow.handle(bot, ShopActionPayload.name(session, ShopActionPayload.DISCORD_LINK, ""));
        ShopWindowPayload before = ShopWindow.payload(bot, session, true);
        report.check("상점 [연동하기] → 채팅에 채널 단추 · /연동 안내, 창은 채널 이름만",
                bot.chat.stream().anyMatch(line -> line.contains("#시험-연동") && line.contains("Minecraft 연동하기") && line.contains("/연동"))
                        && "#시험-연동".equals(before.discord().channel()) && before.discord().name().isEmpty());

        // 단추 누름 → 나만 보이는 숫자
        fake.members.put("111", new DiscordBot.Member("길동이 🎮", "홍길동"));
        link.onInteraction(click("1", "111", "hong", "홍길동", "길동이 🎮", button));
        String code = codeIn(fake.lastResponse());
        report.check("단추 → 누른 사람에게 6자리 숫자 · /연동 안내(" + code + ")",
                code.matches("\\d{6}") && fake.lastResponse().contains("/연동 " + code) && fake.lastResponse().contains("나만"));
        link.onInteraction(click("1", "111", "hong", "홍길동", "길동이 🎮", button));
        report.check("10분 안에 또 누르면 같은 숫자 · 기다리는 숫자 하나", code.equals(codeIn(fake.lastResponse()))
                && link.pendingForTest().size() == 1);

        // 다른 단추 · 다른 디스코드 서버
        int answered = fake.responses.size();
        link.onInteraction(click("1", "111", "hong", "홍길동", null, "something:else"));
        report.check("다른 단추 누름은 모른 척", fake.responses.size() == answered);
        link.onInteraction(click("5", "333", "x", null, null, button));
        report.check("다른 디스코드 서버에서 누르면 거절(숫자 없음)", fake.lastResponse().contains("할 수 없습니다")
                && codeIn(fake.lastResponse()).isEmpty() && link.pendingForTest().size() == 1);

        // 틀린 숫자 — 네 번은 안내, 다섯 번째에 10분 막힘(맞는 숫자도 안 됨), 10분 뒤 풀림
        String wrong = code.equals("000000") ? "000001" : "000000";
        String last = "";
        for (int i = 0; i < 4; i++) {
            last = link.link(bot, wrong).getString();
        }
        report.check("틀린 숫자 네 번 → 안내 · 남은 기회(" + last + ")", last.contains("맞지 않") && last.contains("1번 더")
                && DiscordLink.displayName(bot.getUUID()) == null);
        String fifth = link.link(bot, "abc").getString();
        String locked = link.link(bot, code).getString();
        report.check("다섯 번째(글자도 틀린 것) → 10분 막힘 · 막힌 동안은 맞는 숫자도 안 됨",
                fifth.contains("막힙니다") && locked.contains("너무 많이") && DiscordLink.displayName(bot.getUUID()) == null);
        link.advanceForTest(DiscordLink.LOCK_MILLIS + 1000);
        // 시계를 10분 넘게 앞당겨서 그 숫자도 만료 — 다시 눌러 새 숫자
        String expired = link.link(bot, code).getString();
        report.check("10분 뒤 풀림 · 그새 숫자도 만료(" + expired + ")", expired.contains("시간이 지났") && !expired.contains("너무 많이"));
        link.onInteraction(click("1", "111", "hong", "홍길동", "길동이 🎮", button));
        String fresh = codeIn(fake.lastResponse());
        report.check("만료 뒤 다시 누르면 새 숫자", fresh.matches("\\d{6}"));

        // 맞는 숫자 → 연동
        String ok = link.link(bot, fresh).getString();
        report.check("/연동 맞는 숫자 → 연동 · 서버 별명(이모지 뺌) \"" + DiscordLink.displayName(bot.getUUID()) + "\"",
                "길동이".equals(DiscordLink.displayName(bot.getUUID())) && ok.contains("연동됐습니다") && link.pendingForTest().isEmpty());
        report.check("디스코드의 나만 보이는 답을 ✅ 로 고침(마지막 누름의 답)", fake.edits.size() == 1
                && fake.edits.getFirst()[0].equals(fake.responses.getLast()[0])
                && fake.edits.getFirst()[1].contains(mcName) && fake.edits.getFirst()[1].contains("길동이"));
        report.check("같은 숫자는 한 번만 — 또 넣으면 이미 연동", link.link(bot, fresh).getString().contains("이미"));

        // 보이는 곳 — 이름 꾸미기(채팅 · 탭 · 머리 위) · 순위판 · 창
        report.check("이름 꾸미기 이름이 디스코드 이름(" + styles.currentName(bot).getString() + ")",
                styles.currentName(bot).getString().contains("길동이") && !styles.currentName(bot).getString().contains(mcName)
                        && "길동이".equals(NameStyleManager.shownName(bot)));
        String board = RankingBoard.render(RankingBoard.LEAF,
                List.of(new RankingBoard.Row(bot.getUUID(), mcName, 1234))).getString();
        report.check("순위판에 디스코드 이름", board.contains("길동이") && !board.contains(mcName));
        ShopWindowPayload linked = ShopWindow.payload(bot, session, true);
        report.check("창: 연동한 이름이 보임 · [연동하기] 안내 안 나옴", "길동이".equals(linked.discord().name()) && !link.guide(bot));

        // 이미 연동한 디스코드 계정이 또 누르면 숫자 대신 어느 마크 계정인지
        link.onInteraction(click("1", "111", "hong", "홍길동", "길동이", button));
        report.check("이미 연동한 디스코드가 누르면 숫자 없이 마크 계정 이름 · /연동해제 안내",
                codeIn(fake.lastResponse()).isEmpty() && fake.lastResponse().contains(mcName) && fake.lastResponse().contains("/연동해제"));

        // 별명이 없으면 디스코드 표시 이름, 그것도 없으면 사용자 이름
        link.onInteraction(click("1", "222", "chulsoo", "철수★★", null, button));
        link.link(other, codeIn(fake.lastResponse()));
        report.check("별명이 없으면 디스코드 표시 이름(" + DiscordLink.displayName(other.getUUID()) + ")",
                "철수★★".equals(DiscordLink.displayName(other.getUUID())));
        link.unlink(other.getUUID());
        link.onInteraction(click("1", "444", "younghee", null, null, button));
        link.link(other, codeIn(fake.lastResponse()));
        report.check("표시 이름도 없으면 사용자 이름(" + DiscordLink.displayName(other.getUUID()) + ")",
                "younghee".equals(DiscordLink.displayName(other.getUUID())));

        // 겹치는 이름은 안 씀(1.6.0, 11-17 사용자 "막아 줘") — 남의 마크 닉 · 먼저 연동한 사람의 디스코드 이름
        java.util.UUID someone = java.util.UUID.nameUUIDFromBytes("ClashTestOwner".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        link.rememberMcName(someone, "Clash_Owner");
        String otherMc = other.getName().getString();
        fake.members.put("444", new DiscordBot.Member("clash_owner", "younghee"));
        link.refresh(other.getUUID());
        report.check("별명이 남의 마크 닉(대소문자 달라도)이면 제 마크 닉으로(" + styles.currentName(other).getString() + ")",
                DiscordLink.displayName(other.getUUID()) == null && styles.currentName(other).getString().contains(otherMc));
        fake.members.put("444", new DiscordBot.Member("길 동이", "younghee"));
        link.refresh(other.getUUID());
        report.check("먼저 연동한 사람의 디스코드 이름(빈칸 달라도)이면 나중 사람은 마크 닉 · 먼저 사람은 그대로",
                DiscordLink.displayName(other.getUUID()) == null && "길동이".equals(DiscordLink.displayName(bot.getUUID())));
        fake.members.put("444", new DiscordBot.Member("영희", "younghee"));
        link.refresh(other.getUUID());
        report.check("겹치지 않는 별명으로 바꾸면 다시 디스코드 이름(" + DiscordLink.displayName(other.getUUID()) + ")",
                "영희".equals(DiscordLink.displayName(other.getUUID())));
        link.unlink(other.getUUID());
        link.onInteraction(click("1", "555", "kim", null, "CLASH_OWNER", button));
        String clashed = link.link(other, codeIn(fake.lastResponse())).getString();
        report.check("연동할 때 이름이 겹치면 마크 닉으로 보인다고 알림(" + clashed + ")",
                clashed.contains("다른 사람 이름과 같아서") && clashed.contains(otherMc) && DiscordLink.displayName(other.getUUID()) == null
                        && fake.edits.getLast()[1].contains("다른 사람 이름과 같아서"));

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
