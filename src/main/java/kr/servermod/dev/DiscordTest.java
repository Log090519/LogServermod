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
                    && rewritten.get("start_message").getAsString().equals(StartNotice.DEFAULT_MESSAGE)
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
        return report.finish("디스코드 켜짐 알림");
    }
}
