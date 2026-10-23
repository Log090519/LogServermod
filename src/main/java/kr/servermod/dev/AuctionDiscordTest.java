package kr.servermod.dev;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpServer;
import kr.servermod.dev.SelfTest.Report;
import kr.servermod.plot.AuctionDiscord;
import kr.servermod.plot.AuctionDiscord.Settings;
import net.minecraft.commands.CommandSourceStack;

import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * 경매 디스코드 알림 — 진짜 디스코드 대신 이 컴퓨터에 작은 웹 서버를 띄워 받은 글을 본다
 * (역할 멘션 · 그 역할만 울림 · 문구 · 시작가 · 역할을 비우면 멘션 없이 · 주소가 비면 안 보냄).
 */
final class AuctionDiscordTest {

    private static final String ROLE = "123456789012345678";

    private AuctionDiscordTest() {
    }

    static int run(CommandSourceStack source) {

        Report report = new Report(source);
        BlockingQueue<String> received = new LinkedBlockingQueue<>();
        HttpServer server;

        try {
            server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        } catch (IOException e) {
            report.check("시험용 웹 서버를 못 띄움 — " + e, false);
            return report.finish("경매 디스코드 알림");
        }

        server.createContext("/hook", exchange -> {
            try (InputStream in = exchange.getRequestBody()) {
                received.add(new String(in.readAllBytes(), StandardCharsets.UTF_8));
            }
            exchange.sendResponseHeaders(204, -1);
            exchange.close();
        });
        server.start();

        try {
            String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/hook";
            AuctionDiscord.override = new Settings(url, ROLE, 10);

            AuctionDiscord.soon(7, 100_000, false, System.currentTimeMillis() + 10 * 60_000L);
            JsonObject soon = poll(received, 5);
            String soonText = content(soon);
            report.check("곧 시작 — 역할 멘션 · 부지 7번 · 10분 뒤 · 시작가 100,000 · 유지 · 유찰 180분: " + soonText,
                    soonText.startsWith("<@&" + ROLE + ">\n**부지 7번**의 경매가 10분 뒤 시작해요!")
                            && soonText.contains("시작가 : 100,000 잎") && soonText.contains("부지 유형 : 유지")
                            && soonText.contains("# 입찰이 180분동안 없을 시") && soonText.contains("5분동안 없을 경우 낙찰됩니다."));
            report.check("곧 시작 — 그 역할 하나만 울림(@everyone 같은 건 안 울림)", soon != null
                    && soon.getAsJsonObject("allowed_mentions").getAsJsonArray("parse").size() == 0
                    && soon.getAsJsonObject("allowed_mentions").getAsJsonArray("roles").toString().equals("[\"" + ROLE + "\"]"));

            AuctionDiscord.started(7, 150_000, true);
            String startedText = content(poll(received, 5));
            report.check("바로 시작 — 지금 시작 · 시작가 150,000: " + startedText,
                    startedText.contains("**부지 7번**의 경매가 지금 시작했어요!") && startedText.contains("시작가 : 150,000 잎")
                            && startedText.contains("부지 유형 : 초기화"));

            AuctionDiscord.override = new Settings(url, "", 10);
            AuctionDiscord.started(8, 100_000, false);
            String noRole = content(poll(received, 5));
            report.check("역할을 비우면 멘션 없이", noRole.startsWith("**부지 8번**"));

            AuctionDiscord.override = new Settings("", ROLE, 10);
            report.check("주소가 비면 안 보냄", !AuctionDiscord.test() && poll(received, 1) == null);
        } finally {
            AuctionDiscord.override = null;
            server.stop(0);
        }

        return report.finish("경매 디스코드 알림");
    }

    private static String content(JsonObject body) {
        return body == null ? "(안 옴)" : body.get("content").getAsString();
    }

    private static JsonObject poll(BlockingQueue<String> queue, int seconds) {
        try {
            String body = queue.poll(seconds, TimeUnit.SECONDS);
            return body == null ? null : JsonParser.parseString(body).getAsJsonObject();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        }
    }
}
