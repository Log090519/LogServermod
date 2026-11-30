package kr.servermod.discord;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.brigadier.CommandDispatcher;
import kr.servermod.ServerMod;
import kr.servermod.StartupLog;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.permissions.Permissions;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;

/**
 * 서버가 켜지면 디스코드에 한 번 알린다(11-01 사용자 "서버 켜지면 알람 가게 웹후크 하나").
 *
 * <p>웹훅 주소 · 역할 번호는 {@code config/log_servermod-discord.json} 에만 둔다 — 비밀값이라 저장소에 올리지 말 것.
 * 주소가 비어 있으면 아무것도 안 보낸다. 이 파일은 예전 경매 알림(10-27 부지와 함께 없앰)이 쓰던 것이라, 그때 칸
 * ({@code webhook_url} · {@code role_id} · {@code notice_minutes})은 읽을 때 지운다(11-01 사용자 "웹후크 지워야 해" —
 * 디스코드 쪽 웹후크는 사용자가 지움). 보내기는 서버를 막지 않게 따로(비동기) 하고, 실패는 서버 로그에만 남긴다.
 *
 * <p><b>1분 뒤에 보낸다</b>(11-28 사용자 "서버 기능테스트할때 어쩔수없이 서버를 켜야하는 때가 오는데 그때마다 서버 On 알림이 간단 말이지 —
 * 알람을 서버 시작하고 1분 뒤로 미루고, 그 1분 사이에 /alarm off 를 입력하면 디스코드 서버 알람을 보내지 않게끔").
 * 다 켜진 뒤 {@link #DELAY_MS} 가 지나야 보내고, 그 전에 관리자가 {@code /alarm off} 를 치거나 서버가 꺼지면 이번엔 안 보낸다.
 * {@code /alarm} 만 치면 남은 시간을 알려 준다. 서버 콘솔에서도 된다.
 */
public final class StartNotice {

    public record Settings(String url, String roleId, String message) {
    }

    static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve(ServerMod.MOD_ID + "-discord.json");
    /**
     * 보낼 글 — 11-01 사용자가 준 그대로(디스코드 :green_circle: 은 웹훅에선 글자로 나와서 🟢 로, # · ## 는 디스코드 제목).
     * 11-24 사용자 "남긴거도 다 바꿔둬" — 말투만 합니다체로.
     */
    public static final List<String> DEFAULT_LINES = List.of(
            "🟢 🟢 🟢",
            "",
            "# 서버가 열렸습니다! 지금 접속할 수 있습니다!",
            "## 주소 : logleaf.m-c.kr");
    public static final String DEFAULT_MESSAGE = String.join("\n", DEFAULT_LINES);
    /**
     * 예전 판들의 기본 글 — 설정 파일에 이대로 남아 있으면 새 기본 글로 바꾼다(손으로 고친 글은 안 건드림).
     * 화면에 나오는 글이 아니라 옛 파일을 알아보는 표시라 말투를 바꾸면 안 된다.
     */
    static final List<String> OLD_DEFAULTS = List.of(
            "🟢 서버가 켜졌어요! 지금 들어올 수 있어요.",
            "🟢 🟢 🟢\n\n# 서버가 열렸어요! 지금 접속할 수 있어요!\n## 주소 : logleaf.m-c.kr");
    /** 예전 경매 알림 칸 — 읽을 때 지운다. */
    public static final List<String> OLD_KEYS = List.of("webhook_url", "role_id", "notice_minutes");

    private static final String NOTE = "서버 켜짐 디스코드 알림. start_webhook_url 이 비어 있으면 안 보낸다. "
            + "start_role_id 는 멘션할 역할 번호(디스코드 개발자 모드 → 역할 우클릭 → ID 복사, 비우면 멘션 없이). "
            + "start_message 는 보낼 글 — 한 줄씩 따옴표로 적고 빈 줄은 \"\" (# · ## 는 디스코드 제목). 서버를 켤 때 읽는다.";
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

    /** 다 켜진 뒤 이만큼 지나야 보낸다 — 그 사이 {@code /alarm off} 면 안 보낸다. */
    public static final long DELAY_MS = 60_000;

    /** 보내기를 기다리는 알림(없으면 null) · 보낼 때(밀리초). */
    private static Settings pending;
    private static long sendAt;
    /** 이번에 켜진 뒤 상태 — 아직 안 켜짐 · 기다림 · 보냄 · 취소. */
    private static String state = "없음";

    private StartNotice() {
    }

    /** 틱마다 때가 됐나 보고, 서버가 꺼지면 기다리던 알림을 버린다. */
    public static void register() {
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            Settings due = due(System.currentTimeMillis());
            if (due != null) {
                send(due);
            }
        });
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            if (pending != null) {
                ServerMod.LOGGER.info("서버가 1분 안에 꺼져 디스코드 켜짐 알림을 보내지 않았습니다");
            }
            pending = null;
        });
    }

    /** 서버가 다 켜졌을 때. 설정 파일이 없으면 빈 값으로 만들어 둔다(사용자가 찾아 넣을 수 있게). */
    public static void onServerStarted() {
        Settings settings = load(FILE);
        StartupLog.add("디스코드 켜짐 알림", settings.url().isEmpty() ? "꺼짐(웹훅 주소 없음)"
                : "켜짐 · " + (settings.roleId().isEmpty() ? "멘션 없음" : "역할 멘션") + " · 1분 뒤 보냄(/alarm off 면 안 보냄)");
        if (schedule(settings, System.currentTimeMillis())) {
            ServerMod.LOGGER.info("디스코드 켜짐 알림을 1분 뒤 보냅니다 — 보내지 않으려면 /alarm off");
        }
    }

    /** 보내기를 예약한다(주소가 없으면 안 함). 예약했으면 true. */
    public static boolean schedule(Settings settings, long now) {
        if (settings.url().isEmpty()) {
            pending = null;
            state = "꺼짐";
            return false;
        }
        pending = settings;
        sendAt = now + DELAY_MS;
        state = "기다림";
        return true;
    }

    /** 때가 된 알림 — 돌려주면서 기다림에서 뺀다. 아직이거나 없으면 null. */
    public static Settings due(long now) {
        if (pending == null || now < sendAt) {
            return null;
        }
        Settings out = pending;
        pending = null;
        state = "보냄";
        return out;
    }

    /** 기다리던 알림을 버린다({@code /alarm off}). 버렸으면 true. */
    public static boolean cancel() {
        if (pending == null) {
            return false;
        }
        pending = null;
        state = "취소";
        return true;
    }

    /** 보내기까지 남은 초(기다리는 알림이 없으면 -1). */
    public static long secondsLeft(long now) {
        return pending == null ? -1 : Math.max(0, (sendAt - now + 999) / 1000);
    }

    /** {@code /alarm} · {@code /alarm off} — 관리자 · 서버 콘솔만. */
    public static void registerCommand(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("alarm")
                .requires(source -> source.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER))
                .executes(ctx -> {
                    long left = secondsLeft(System.currentTimeMillis());
                    String text = left >= 0 ? "디스코드 서버 켜짐 알림을 " + left + "초 뒤 보냅니다. 보내지 않으려면 /alarm off 를 입력하십시오."
                            : switch (state) {
                                case "보냄" -> "디스코드 서버 켜짐 알림은 이미 보냈습니다.";
                                case "취소" -> "이번 디스코드 서버 켜짐 알림은 보내지 않습니다.";
                                case "꺼짐" -> "웹훅 주소가 없어 디스코드 서버 켜짐 알림을 보내지 않습니다.";
                                default -> "보낼 디스코드 서버 켜짐 알림이 없습니다.";
                            };
                    ctx.getSource().sendSuccess(() -> Component.literal(text).withStyle(ChatFormatting.YELLOW), false);
                    return 1;
                })
                .then(Commands.literal("off").executes(ctx -> {
                    if (cancel()) {
                        ServerMod.LOGGER.info("[alarm] {} 이(가) 이번 디스코드 켜짐 알림을 껐습니다", ctx.getSource().getTextName());
                        ctx.getSource().sendSuccess(() -> Component.literal("이번 디스코드 서버 켜짐 알림을 보내지 않습니다.")
                                .withStyle(ChatFormatting.GREEN), true);
                        return 1;
                    }
                    String text = switch (state) {
                        case "보냄" -> "디스코드 서버 켜짐 알림은 이미 보냈습니다.";
                        case "취소" -> "이미 꺼 두었습니다. 이번 켜짐 알림은 보내지 않습니다.";
                        case "꺼짐" -> "웹훅 주소가 없어 원래 보내지 않습니다.";
                        default -> "보낼 디스코드 서버 켜짐 알림이 없습니다.";
                    };
                    ctx.getSource().sendFailure(Component.literal(text));
                    return 0;
                })));
    }

    /** 디스코드에 보낼 글 — 역할 멘션은 그 역할 하나만 울리게(allowed_mentions, @everyone 같은 건 안 울림). */
    public static String body(Settings settings) {
        JsonObject json = new JsonObject();
        json.addProperty("content", (settings.roleId().isEmpty() ? "" : "<@&" + settings.roleId() + ">\n") + settings.message());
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

    private static void send(Settings settings) {

        if (settings.url().isEmpty()) {
            return;
        }

        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(settings.url()))
                    .timeout(Duration.ofSeconds(10))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body(settings), StandardCharsets.UTF_8))
                    .build();
            HTTP.sendAsync(request, HttpResponse.BodyHandlers.ofString()).whenComplete((response, error) -> {
                if (error != null) {
                    ServerMod.LOGGER.warn("디스코드 켜짐 알림을 보내지 못했습니다: {}", error.toString());
                } else if (response.statusCode() >= 300) {
                    ServerMod.LOGGER.warn("디스코드 켜짐 알림이 거절됐습니다({}): {}", response.statusCode(), response.body());
                } else {
                    ServerMod.LOGGER.info("디스코드에 서버 켜짐 알림을 보냈습니다");
                }
            });
        } catch (RuntimeException e) {
            // 예외 글에 주소가 통째로 들어간다 — 웹훅 주소는 비밀값이라 로그에 안 남긴다(1.6.0 점검)
            ServerMod.LOGGER.warn("디스코드 웹훅 주소가 이상합니다 — {} 의 start_webhook_url 을 확인하세요({})", FILE, e.getClass().getSimpleName());
        }
    }

    /** 설정을 읽는다 — 파일이 없거나, 예전 경매 칸이 남았거나, 새 칸이 빠졌으면 새 모양으로 다시 쓴다. */
    public static Settings load(Path file) {

        try {
            boolean exists = Files.exists(file);
            JsonObject json = exists
                    ? JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject()
                    : new JsonObject();
            boolean dirty = !exists;
            for (String key : OLD_KEYS) {
                dirty |= json.remove(key) != null;
            }
            dirty |= !json.has("start_webhook_url") || !json.has("start_role_id") || !json.has("start_message");

            String url = text(json, "start_webhook_url", "").trim();
            String role = text(json, "start_role_id", "");
            String message = message(json);
            if (OLD_DEFAULTS.contains(message)) {
                message = DEFAULT_MESSAGE;
                dirty = true;
            }

            if (dirty) {
                JsonObject out = new JsonObject();
                out.addProperty("_설명", NOTE);
                out.addProperty("start_webhook_url", url);
                out.addProperty("start_role_id", role);
                JsonArray lines = new JsonArray();
                message.lines().forEach(lines::add);
                out.add("start_message", lines);
                Files.writeString(file, GSON.toJson(out) + "\n", StandardCharsets.UTF_8);
            }
            // "<@&123>" · "@역할 123" 처럼 붙여 넣어도 숫자만 쓴다
            return new Settings(url, role.replaceAll("\\D", ""), message.isBlank() ? DEFAULT_MESSAGE : message);
        } catch (IOException | RuntimeException e) {
            ServerMod.LOGGER.warn("디스코드 설정을 읽지 못했습니다 — 켜짐 알림을 끈 채로 둡니다: {} ({})", file, e.toString());
            return new Settings("", "", DEFAULT_MESSAGE);
        }
    }

    /** 보낼 글 — 줄 목록(["…", "", "…"])이면 줄바꿈으로 잇고, 글 하나여도 된다. 없으면 기본 글. */
    private static String message(JsonObject json) {
        if (json.has("start_message") && json.get("start_message").isJsonArray()) {
            List<String> lines = new java.util.ArrayList<>();
            json.getAsJsonArray("start_message").forEach(line -> lines.add(line.isJsonPrimitive() ? line.getAsString() : ""));
            return String.join("\n", lines);
        }
        return text(json, "start_message", DEFAULT_MESSAGE);
    }

    private static String text(JsonObject json, String key, String fallback) {
        return json.has(key) && json.get(key).isJsonPrimitive() ? json.get(key).getAsString() : fallback;
    }
}
