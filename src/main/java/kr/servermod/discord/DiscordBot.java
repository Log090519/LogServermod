package kr.servermod.discord;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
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

/**
 * 디스코드 봇 — 닉네임 연동(11-04 사용자 "디스코드 연동을 시켜서 디스코드 닉네임으로 보이게")에 쓰는 아주 작은 연결.
 *
 * <p>따로 프로그램을 띄우지 않고 마크 서버가 직접 디스코드에 붙는다. 단추 누름은 늘 붙어 있는 연결({@link DiscordGateway})로 받고,
 * 나머지(단추에 답하기 · 답 고치기 · 단추 글 올리기 · 서버 멤버 별명 읽기)는 여기 REST 로 묻는다(1.4.0.1 — 그 전엔 연동 채널 글을
 * 5초마다 읽었다). 특별 권한(Intent)은 하나도 쓰지 않는다 — 권한 설정은 {@code docs/디스코드_봇_만들기.md}.
 *
 * <p>토큰 · 서버 번호 · 채널 번호는 {@code config/log_servermod-discord-bot.json} 에만 둔다 — 비밀값이라 저장소 · 채팅에 올리지 말 것.
 * 셋 중 하나라도 비면 연동 기능이 꺼진다.
 */
public final class DiscordBot {

    /** 설정. channelName 은 게임 창에 보여 줄 채널 이름(예: "#마크-연동") — 디스코드에 묻지 않으려고 적어 둔다. */
    public record Settings(String token, String guildId, String channelId, String channelName) {

        public boolean enabled() {
            return !token.isEmpty() && !guildId.isEmpty() && !channelId.isEmpty();
        }
    }

    /** 디스코드 서버 멤버 — nick = 이 서버 별명(없으면 null), name = 표시 이름(없으면 사용자 이름). */
    public record Member(String nick, String name) {
    }

    /** 디스코드에 묻는 것 — 시험은 가짜로 바꿔 끼운다. 실패는 IOException(서버 로그에만, 다음에 다시). */
    public interface Api {

        /** 서버 멤버. 서버에 없으면 null. */
        Member member(String guildId, String userId) throws IOException;

        /** 단추 누름에 답한다 — 누른 사람에게만 보이게(3초 안에). */
        void respond(String interactionId, String interactionToken, String text) throws IOException;

        /** 그 답을 고친다(누른 뒤 15분 안). */
        void editResponse(String applicationId, String interactionToken, String text) throws IOException;

        /** 채널에 단추 하나 달린 글을 올린다(아무도 안 울리게). 올린 글 번호. */
        String postButton(String channelId, String content, String label, String customId) throws IOException;
    }

    static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve(ServerMod.MOD_ID + "-discord-bot.json");

    private static final String NOTE = "디스코드 닉네임 연동 봇. bot_token = 디스코드 개발자 페이지 → 봇 → Reset Token 으로 받은 값"
            + "(비밀번호처럼 다룰 것 — 채팅 · 저장소에 올리지 말 것). guild_id = 디스코드 서버 번호, link_channel_id = 연동 채널 번호"
            + "(디스코드 설정 → 고급 → 개발자 모드를 켜고 서버 · 채널 우클릭 → ID 복사). link_channel_name = 게임 창에 보여 줄 채널 이름. "
            + "셋 중 하나라도 비면 연동이 꺼진다. 서버를 켤 때 읽는다.";
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    private DiscordBot() {
    }

    /** 설정을 읽는다. 파일이 없거나 칸이 빠졌으면 빈 값으로 채워 다시 쓴다(사용자가 찾아 넣을 수 있게). */
    public static Settings load() {
        return load(FILE);
    }

    static Settings load(Path file) {

        try {
            boolean exists = Files.exists(file);
            JsonObject json = exists
                    ? JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject()
                    : new JsonObject();

            Settings settings = new Settings(text(json, "bot_token").trim(), text(json, "guild_id").replaceAll("\\D", ""),
                    text(json, "link_channel_id").replaceAll("\\D", ""), text(json, "link_channel_name").trim());

            if (!exists || !json.has("bot_token") || !json.has("guild_id") || !json.has("link_channel_id")
                    || !json.has("link_channel_name")) {
                JsonObject out = new JsonObject();
                out.addProperty("_설명", NOTE);
                out.addProperty("bot_token", settings.token());
                out.addProperty("guild_id", settings.guildId());
                out.addProperty("link_channel_id", settings.channelId());
                out.addProperty("link_channel_name", settings.channelName().isEmpty() ? "#마크-연동" : settings.channelName());
                Files.createDirectories(file.getParent());
                Files.writeString(file, GSON.toJson(out) + "\n", StandardCharsets.UTF_8);
            }

            return new Settings(settings.token(), settings.guildId(), settings.channelId(),
                    settings.channelName().isEmpty() ? "#마크-연동" : settings.channelName());
        } catch (IOException | RuntimeException e) {
            ServerMod.LOGGER.warn("디스코드 봇 설정을 읽지 못했습니다 — 연동을 끈 채로 둡니다: {} ({})", file, e.toString());
            return new Settings("", "", "", "#마크-연동");
        }
    }

    private static String text(JsonObject json, String key) {
        return json.has(key) && json.get(key).isJsonPrimitive() ? json.get(key).getAsString() : "";
    }

    // =========================
    // 진짜 디스코드(REST)
    // =========================

    /** 디스코드 REST API v10 — 봇 토큰으로. */
    public static final class Http implements Api {

        private static final String BASE = "https://discord.com/api/v10";
        private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

        private final String token;

        public Http(String token) {
            this.token = token;
        }

        @Override
        public Member member(String guildId, String userId) throws IOException {

            JsonElement body = send("GET", "/guilds/" + guildId + "/members/" + userId, null, true);

            if (body == null) {
                return null;
            }

            JsonObject member = body.getAsJsonObject();
            JsonObject user = member.getAsJsonObject("user");
            String nick = member.has("nick") && !member.get("nick").isJsonNull() ? member.get("nick").getAsString() : null;
            String global = user.has("global_name") && !user.get("global_name").isJsonNull()
                    ? user.get("global_name").getAsString() : null;
            return new Member(nick, global != null ? global : user.get("username").getAsString());
        }

        @Override
        public void respond(String interactionId, String interactionToken, String text) throws IOException {
            JsonObject data = new JsonObject();
            data.addProperty("content", text);
            data.addProperty("flags", 64); // EPHEMERAL — 누른 사람만 본다
            data.add("allowed_mentions", noMentions());
            JsonObject json = new JsonObject();
            json.addProperty("type", 4); // CHANNEL_MESSAGE_WITH_SOURCE
            json.add("data", data);
            send("POST", "/interactions/" + interactionId + "/" + interactionToken + "/callback", json.toString(), false);
        }

        @Override
        public void editResponse(String applicationId, String interactionToken, String text) throws IOException {
            JsonObject json = new JsonObject();
            json.addProperty("content", text);
            json.add("allowed_mentions", noMentions());
            send("PATCH", "/webhooks/" + applicationId + "/" + interactionToken + "/messages/@original", json.toString(), false);
        }

        @Override
        public String postButton(String channelId, String content, String label, String customId) throws IOException {
            JsonObject button = new JsonObject();
            button.addProperty("type", 2);  // 단추
            button.addProperty("style", 1); // 파란 단추
            button.addProperty("label", label);
            button.addProperty("custom_id", customId);
            JsonArray buttons = new JsonArray();
            buttons.add(button);
            JsonObject row = new JsonObject();
            row.addProperty("type", 1);     // 단추 줄
            row.add("components", buttons);
            JsonArray rows = new JsonArray();
            rows.add(row);
            JsonObject json = new JsonObject();
            json.addProperty("content", content);
            json.add("components", rows);
            json.add("allowed_mentions", noMentions());
            JsonElement body = send("POST", "/channels/" + channelId + "/messages", json.toString(), false);
            return body.isJsonObject() && body.getAsJsonObject().has("id") ? body.getAsJsonObject().get("id").getAsString() : "";
        }

        private static JsonObject noMentions() {
            JsonObject allowed = new JsonObject();
            allowed.add("parse", new JsonArray());
            return allowed;
        }

        /** 보내고 JSON 을 돌려준다. notFoundIsNull 이면 404 는 null. */
        private JsonElement send(String method, String path, String body, boolean notFoundIsNull) throws IOException {

            HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(BASE + path))
                    .timeout(Duration.ofSeconds(15))
                    .header("Authorization", "Bot " + token)
                    .header("User-Agent", "DiscordBot (https://log090519.github.io/Log-servermodpack, 1.0) LogServerMod");

            if (body != null) {
                builder.header("Content-Type", "application/json")
                        .method(method, HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8));
            } else {
                builder.method(method, HttpRequest.BodyPublishers.noBody());
            }

            HttpResponse<String> response;
            try {
                response = HTTP.send(builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IOException("끊김", e);
            }

            if (response.statusCode() == 404 && notFoundIsNull) {
                return null;
            }
            if (response.statusCode() >= 300) {
                throw new IOException("디스코드 " + method + " " + path.replaceAll("\\d{5,}", "…").replaceAll("/[A-Za-z0-9_\\-.]{40,}", "/…") + " → " + response.statusCode()
                        + " " + response.body());
            }
            return response.body().isBlank() ? new JsonObject() : JsonParser.parseString(response.body());
        }
    }
}
