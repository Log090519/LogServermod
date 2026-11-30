package kr.servermod.dev;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import kr.servermod.dev.SelfTest.Report;
import kr.servermod.discord.StartNotice;
import net.minecraft.commands.CommandSourceStack;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * 서버 켜짐 디스코드 알림 설정 — 예전 경매 알림 파일을 읽으면 그때 칸(주소 포함)을 지우고 새 칸으로 다시 쓰는지, 보낼 글 모양.
 * 진짜 설정 파일은 건드리지 않고 임시 파일로 한다. 주소는 가짜 값.
 */
final class DiscordTest {

    private DiscordTest() {
    }

    static int run(CommandSourceStack source) {
        try {
            return check(source);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static int check(CommandSourceStack source) throws IOException {

        Report report = new Report(source);
        Path file = Files.createTempFile("log_servermod-discord", ".json");
        try {
            // ---- 예전 경매 알림 파일 → 그때 칸은 지우고 새 칸(비어 있음)으로
            Files.writeString(file, """
                    {"_설명": "경매 디스코드 알림", "webhook_url": "https://example.invalid/old", "role_id": "111", "notice_minutes": 10}
                    """, StandardCharsets.UTF_8);
            StartNotice.Settings old = StartNotice.load(file);
            JsonObject rewritten = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject();
            boolean gone = StartNotice.OLD_KEYS.stream().noneMatch(rewritten::has);
            report.check("예전 경매 칸(주소 · 역할 · 몇 분 전) 지움 · 새 칸은 비어 있음 → 안 보냄", gone && old.url().isEmpty()
                    && old.roleId().isEmpty() && rewritten.get("start_webhook_url").getAsString().isEmpty()
                    && rewritten.get("start_message").isJsonArray() && rewritten.getAsJsonArray("start_message").size() == 4
                    && rewritten.getAsJsonArray("start_message").get(1).getAsString().isEmpty()
                    && !rewritten.get("_설명").getAsString().contains("경매"));

            // ---- 사용자가 넣은 값은 그대로 읽힘(역할은 숫자만), 다시 쓰지 않음
            Files.writeString(file, """
                    {"_설명": "x", "start_webhook_url": " https://example.invalid/hook ", "start_role_id": "<@&222>", "start_message": "켜졌다!"}
                    """, StandardCharsets.UTF_8);
            String before = Files.readString(file, StandardCharsets.UTF_8);
            StartNotice.Settings mine = StartNotice.load(file);
            report.check("넣은 주소 · 역할(<@&222> → 222) · 글을 그대로 읽고 파일은 안 건드림", mine.url().equals("https://example.invalid/hook")
                    && mine.roleId().equals("222") && mine.message().equals("켜졌다!")
                    && Files.readString(file, StandardCharsets.UTF_8).equals(before));

            // ---- 줄 목록으로 적은 글 · 처음 판의 기본 글은 새 기본 글(사용자가 준 글)로
            Files.writeString(file, """
                    {"start_webhook_url": "", "start_role_id": "", "start_message": ["가", "", "# 나"]}
                    """, StandardCharsets.UTF_8);
            String lines = StartNotice.load(file).message();
            Files.writeString(file, """
                    {"start_webhook_url": "", "start_role_id": "", "start_message": "🟢 서버가 켜졌어요! 지금 들어올 수 있어요."}
                    """, StandardCharsets.UTF_8);
            String fresh = "🟢 🟢 🟢\n\n# 서버가 열렸습니다! 지금 접속할 수 있습니다!\n## 주소 : logleaf.m-c.kr";
            report.check("줄 목록은 줄바꿈으로 이음 · 처음 판 기본 글은 새 글(🟢 🟢 🟢 · 빈 줄 · # 열렸습니다 · ## 주소)로",
                    lines.equals("가\n\n# 나") && StartNotice.load(file).message().equals(fresh));

            // ---- 11-01 판 기본 글(해요체 줄 목록)도 새 글로 · 파일도 새 글로 다시 씀
            Files.writeString(file, """
                    {"start_webhook_url": "", "start_role_id": "", "start_message": ["🟢 🟢 🟢", "", "# 서버가 열렸어요! 지금 접속할 수 있어요!", "## 주소 : logleaf.m-c.kr"]}
                    """, StandardCharsets.UTF_8);
            String moved = StartNotice.load(file).message();
            JsonObject movedFile = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject();
            report.check("11-01 기본 글(열렸어요)은 합니다체 새 글로 바꾸고 파일에도 씀", moved.equals(fresh)
                    && movedFile.getAsJsonArray("start_message").get(2).getAsString().equals("# 서버가 열렸습니다! 지금 접속할 수 있습니다!"));

            // ---- 보낼 글 — 역할 하나만 울리고 @everyone 은 안 울림
            JsonObject body = JsonParser.parseString(StartNotice.body(mine)).getAsJsonObject();
            report.check("보낼 글: 역할 멘션 + 글 · 그 역할만 울림", body.get("content").getAsString().equals("<@&222>\n켜졌다!")
                    && body.getAsJsonObject("allowed_mentions").getAsJsonArray("parse").isEmpty()
                    && body.getAsJsonObject("allowed_mentions").getAsJsonArray("roles").get(0).getAsString().equals("222"));
            JsonObject plain = JsonParser.parseString(StartNotice.body(new StartNotice.Settings("u", "", "켜짐"))).getAsJsonObject();
            report.check("역할을 비우면 멘션 없이 글만", plain.get("content").getAsString().equals("켜짐")
                    && plain.getAsJsonObject("allowed_mentions").getAsJsonArray("roles").isEmpty());

            // ---- 깨진 파일 → 끈 채로(서버는 그대로 켜짐)
            Files.writeString(file, "{ 깨짐", StandardCharsets.UTF_8);
            report.check("깨진 파일이면 알림만 끔", StartNotice.load(file).url().isEmpty());
        } finally {
            Files.deleteIfExists(file);
        }
        // ---- 1분 뒤에 보냄 · /alarm off(11-28 사용자 "그 1분 사이에 /alarm off 를 입력하면 디스코드 서버 알람을 보내지 않게끔")
        // 같은 서버 틱 안에서 끝나므로 틱마다 보내는 쪽과 섞이지 않는다. 끝에 기다리는 알림을 남기지 않는다
        StartNotice.Settings fake = new StartNotice.Settings("https://example.invalid/hook", "", "켜짐");
        long t0 = System.currentTimeMillis();
        boolean scheduled = StartNotice.schedule(fake, t0);
        boolean early = StartNotice.due(t0 + StartNotice.DELAY_MS - 1) == null;
        long left = StartNotice.secondsLeft(t0 + 1_000);
        boolean onTime = StartNotice.due(t0 + StartNotice.DELAY_MS) == fake && StartNotice.due(t0 + StartNotice.DELAY_MS + 1) == null;
        report.check("켜짐 알림은 1분 뒤 한 번 — 59.999초엔 아직 · 1초 지나 남은 " + left + "초 · 60초에 보냄 · 다시는 안 보냄",
                StartNotice.DELAY_MS == 60_000 && scheduled && early && left == 59 && onTime);
        StartNotice.schedule(fake, t0);
        boolean off = StartNotice.cancel();
        report.check("1분 안에 /alarm off → 때가 지나도 안 보냄 · 두 번 꺼도 그대로",
                off && StartNotice.due(t0 + StartNotice.DELAY_MS * 2) == null && !StartNotice.cancel() && StartNotice.secondsLeft(t0) == -1);
        report.check("웹훅 주소가 없으면 예약 안 함",
                !StartNotice.schedule(new StartNotice.Settings("", "", "켜짐"), t0) && StartNotice.secondsLeft(t0) == -1);
        return report.finish("디스코드 켜짐 알림");
    }
}
