package kr.servermod.plot;

import kr.servermod.StartupLog;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import kr.servermod.ServerMod;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Locale;

/**
 * 경매 디스코드 알림(10-23 사용자 — "경매가 곧 시작한다는 알림만 디스코드에, 반응으로 역할을 받은 사람만 멘션").
 * 예약 경매는 시작 {@code notice_minutes} 분 전에, 바로 시작하는 경매는 시작할 때 한 번 보낸다({@link PlotAuctionManager}).
 *
 * <p>웹훅 주소 · 역할 번호는 {@code config/log_servermod-discord.json} 에만 둔다 — 비밀값이라 저장소에 올리지 말 것.
 * 주소가 비어 있으면 아무것도 안 보낸다. 파일은 30초마다 다시 읽어서 서버를 다시 켜지 않아도 고친 값이 쓰인다.
 * 보내기는 서버 틱을 막지 않게 따로(비동기) 하고, 실패는 서버 로그에만 남긴다.
 */
public final class AuctionDiscord {

    public record Settings(String url, String roleId, int noticeMinutes) {
    }

    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve(ServerMod.MOD_ID + "-discord.json");
    private static final long RELOAD_MS = 30_000;
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

    private static final String DEFAULT = """
            {
              "_설명": "경매 디스코드 알림. webhook_url 이 비어 있으면 안 보낸다. role_id 는 멘션할 역할 번호(디스코드 개발자 모드 → 역할 우클릭 → ID 복사, 비우면 멘션 없이). notice_minutes 는 예약 경매 시작 몇 분 전에 알릴지(기본 15). 고친 값은 30초 안에 적용되고, /plot auction testnotice 로 시험 글을 보낼 수 있다.",
              "webhook_url": "",
              "role_id": "",
              "notice_minutes": 15
            }
            """;

    /** 시험용 — 있으면 파일 대신 이 값을 쓴다. */
    public static volatile Settings override;

    private static Settings cached;
    private static long loadedAt;

    private AuctionDiscord() {
    }

    /** 서버가 켜질 때 — 설정 파일이 없으면 빈 값으로 만들어 둔다(사용자가 찾아 넣을 수 있게). */
    static void init() {
        Settings settings = settings();
        StartupLog.add("경매 디스코드 알림", settings.url().isEmpty() ? "꺼짐(웹훅 주소 없음)"
                : "켜짐 · " + (settings.roleId().isEmpty() ? "멘션 없음" : "역할 멘션") + " · 예약 경매는 "
                + settings.noticeMinutes() + "분 전");
    }

    /** 예약 시각 몇 분 전에 "곧 시작"을 보낼지. */
    static int noticeMinutes() {
        return settings().noticeMinutes();
    }

    /** 예약 경매가 곧 시작한다. */
    public static void soon(int plotId, long startingPrice, boolean reset, long startTime) {
        long minutes = Math.max(1, Math.round((startTime - System.currentTimeMillis()) / 60_000.0));
        send("**부지 " + plotId + "번**의 경매가 " + minutes + "분 뒤 시작해요!" + info(startingPrice, reset));
    }

    /** 바로 시작한 경매. */
    public static void started(int plotId, long startingPrice, boolean reset) {
        send("**부지 " + plotId + "번**의 경매가 지금 시작했어요!" + info(startingPrice, reset));
    }

    /** 관리자 시험({@code /plot auction testnotice}). 보낼 주소가 없으면 false. */
    public static boolean test() {
        return send("경매 알림 시험이에요. 이 글이 보이면 디스코드 설정이 맞아요.");
    }

    /** 경매 정보 — 문구는 10-23 사용자가 준 그대로. */
    private static String info(long startingPrice, boolean reset) {
        return "\n\n----- 경매 정보 -----\n\n"
                + "시작가 : " + String.format(Locale.ROOT, "%,d", startingPrice) + " 잎\n"
                + "부지 유형 : " + (reset ? "초기화" : "유지") + "\n\n"
                + "-----------------------\n\n"
                + "# 입찰이 " + PlotAuctionManager.NO_BID_MINUTES + "분동안 없을 시 자동 취소되며, 입찰 시에 다음 입찰자가 "
                + PlotAuctionManager.SETTLE_MINUTES + "분동안 없을 경우 낙찰됩니다.";
    }

    /** 디스코드에 보낼 글 — 역할 멘션은 그 역할 하나만 울리게(allowed_mentions, @everyone 같은 건 안 울림). */
    static String body(Settings settings, String text) {
        JsonObject json = new JsonObject();
        json.addProperty("content", (settings.roleId().isEmpty() ? "" : "<@&" + settings.roleId() + ">\n") + text);
        JsonObject allowed = new JsonObject();
        allowed.add("parse", new JsonArray());
        JsonArray roles = new JsonArray();
        if (!settings.roleId().isEmpty()) {
            roles.add(settings.roleId());
        }
        allowed.add("roles", roles);
        json.add("allowed_mentions", allowed);
        return json.toString();
    }

    private static boolean send(String text) {

        Settings settings = settings();
        if (settings.url().isEmpty()) {
            return false;
        }

        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(settings.url()))
                    .timeout(Duration.ofSeconds(10))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body(settings, text), StandardCharsets.UTF_8))
                    .build();
            HTTP.sendAsync(request, HttpResponse.BodyHandlers.ofString()).whenComplete((response, error) -> {
                if (error != null) {
                    ServerMod.LOGGER.warn("디스코드 경매 알림을 보내지 못했습니다: {}", error.toString());
                } else if (response.statusCode() >= 300) {
                    ServerMod.LOGGER.warn("디스코드 경매 알림이 거절됐습니다({}): {}", response.statusCode(), response.body());
                }
            });
            return true;
        } catch (RuntimeException e) {
            ServerMod.LOGGER.warn("디스코드 웹훅 주소가 이상합니다 — {} 의 webhook_url: {}", FILE, e.toString());
            return false;
        }
    }

    private static synchronized Settings settings() {

        Settings forced = override;
        if (forced != null) {
            return forced;
        }

        long now = System.currentTimeMillis();
        if (cached == null || now - loadedAt >= RELOAD_MS) {
            loadedAt = now;
            cached = load();
        }
        return cached;
    }

    private static Settings load() {

        try {
            if (!Files.exists(FILE)) {
                Files.writeString(FILE, DEFAULT, StandardCharsets.UTF_8);
            }
            JsonObject json = JsonParser.parseString(Files.readString(FILE, StandardCharsets.UTF_8)).getAsJsonObject();
            String url = json.has("webhook_url") ? json.get("webhook_url").getAsString().trim() : "";
            // "<@&123>" · "@역할 123" 처럼 붙여 넣어도 숫자만 쓴다
            String role = json.has("role_id") ? json.get("role_id").getAsString().replaceAll("\\D", "") : "";
            int minutes = json.has("notice_minutes") ? Math.max(1, json.get("notice_minutes").getAsInt()) : 15;
            return new Settings(url, role, minutes);
        } catch (IOException | RuntimeException e) {
            ServerMod.LOGGER.warn("디스코드 설정을 읽지 못했습니다 — 알림을 끈 채로 둡니다: {} ({})", FILE, e.toString());
            return new Settings("", "", 15);
        }
    }
}
