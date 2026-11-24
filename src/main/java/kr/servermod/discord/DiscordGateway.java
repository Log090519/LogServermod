package kr.servermod.discord;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * 디스코드에 늘 붙어 있는 연결(게이트웨이, 1.4.1) — 연동 채널의 [Minecraft 연동하기] 단추 누름(INTERACTION_CREATE)을 받으려고 쓴다.
 * 단추 누름은 특별 권한(Intent) 없이도 오므로 intents 는 0 이다.
 *
 * <p>디스코드가 정한 대로: 붙으면 HELLO 로 받은 간격마다 심장 박동을 보내고, 답(ACK)이 안 오면 끊고 다시 붙는다. 끊기면 이어 붙기(RESUME)를
 * 먼저 하고, 안 되면 처음부터(IDENTIFY). 다시 붙는 간격은 1 · 2 · 4 … 60초. 토큰이 틀리는 등 고칠 수 없는 끊김이면 멈추고 로그에 남긴다.
 * 모든 일은 따로 된 스레드 하나에서 — 마크 서버를 막지 않는다. 자바 기본 웹소켓만 쓴다(라이브러리 없음).
 */
final class DiscordGateway implements WebSocket.Listener {

    private static final String URL = "wss://gateway.discord.gg/?v=10&encoding=json";
    /** ServerMod.LOGGER 와 같은 이름 — 이 연결은 ServerMod 를 건드리지 않게(따로 떼어 시험할 수 있게) 직접 만든다. */
    private static final Logger LOG = LoggerFactory.getLogger("log_servermod");
    /** 고칠 수 없는 끊김 — 토큰 틀림 · 샤드 · 권한 설정 문제. 다시 붙지 않는다. */
    private static final java.util.Set<Integer> FATAL = java.util.Set.of(4004, 4010, 4011, 4012, 4013, 4014);
    /** 이어 붙기가 안 되는 끊김 — 처음부터 다시. */
    private static final java.util.Set<Integer> FRESH = java.util.Set.of(4007, 4009);

    private final String token;
    private final Consumer<JsonObject> onInteraction;
    private final String url;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15)).build();
    private final ScheduledExecutorService thread = Executors.newSingleThreadScheduledExecutor(runnable -> {
        Thread each = new Thread(runnable, "LogServer-Discord-Gateway");
        each.setDaemon(true);
        return each;
    });

    private WebSocket socket;
    /** 보내기는 하나씩 — 웹소켓은 앞 보내기가 끝나기 전에 또 보내면 안 된다. */
    private CompletableFuture<WebSocket> sending = CompletableFuture.completedFuture(null);
    private final StringBuilder partial = new StringBuilder();
    private ScheduledFuture<?> heartbeat;
    private boolean acked = true;

    private Integer sequence;
    private String sessionId;
    private String resumeUrl;
    private int failures;

    private volatile boolean connected;
    private volatile boolean stopped;
    private volatile String problem = "";

    DiscordGateway(String token, Consumer<JsonObject> onInteraction) {
        this(token, onInteraction, URL);
    }

    /** 시험용 — 가짜 게이트웨이 주소로. */
    DiscordGateway(String token, Consumer<JsonObject> onInteraction, String url) {
        this.token = token;
        this.onInteraction = onInteraction;
        this.url = url;
    }

    void start() {
        later(this::connect);
    }

    void stop() {
        stopped = true;
        later(() -> {
            cancelHeartbeat();
            if (socket != null) {
                socket.sendClose(WebSocket.NORMAL_CLOSURE, "server stopping");
            }
            thread.shutdown();
        });
    }

    /** 지금 붙어 있는지(READY · RESUMED 를 받았는지). */
    boolean connected() {
        return connected;
    }

    /** 멈춘 까닭(고칠 수 없는 끊김) — 없으면 빈 글자. */
    String problem() {
        return problem;
    }

    // =========================
    // 붙기 · 다시 붙기
    // =========================

    private void connect() {

        if (stopped) {
            return;
        }

        String target = sessionId != null && resumeUrl != null ? resumeUrl + "/?v=10&encoding=json" : url;
        partial.setLength(0);
        http.newWebSocketBuilder().connectTimeout(Duration.ofSeconds(15)).buildAsync(URI.create(target), this)
                .whenComplete((ws, error) -> {
                    if (error != null) {
                        later(() -> {
                            LOG.warn("디스코드에 붙지 못했습니다: {}", error.toString());
                            reconnectLater(false);
                        });
                    }
                });
    }

    /** fresh 면 이어 붙지 않고 처음부터. */
    private void reconnectLater(boolean fresh) {

        connected = false;
        cancelHeartbeat();
        if (fresh) {
            sessionId = null;
            resumeUrl = null;
            sequence = null;
        }
        if (stopped) {
            return;
        }
        long wait = Math.min(60, 1L << Math.min(failures, 6));
        failures++;
        try {
            thread.schedule(this::connect, wait, TimeUnit.SECONDS);
        } catch (java.util.concurrent.RejectedExecutionException ignored) {
            // 꺼지는 중
        }
    }

    /** 이 연결의 스레드에서 — 꺼진 뒤 늦게 온 것은 버린다. */
    private void later(Runnable task) {
        try {
            thread.execute(() -> {
                try {
                    task.run();
                } catch (RuntimeException e) {
                    LOG.warn("디스코드 연결 처리 오류: {}", e.toString());
                }
            });
        } catch (java.util.concurrent.RejectedExecutionException ignored) {
            // 꺼지는 중
        }
    }

    /** 지금 연결을 버리고 다시 붙는다(심장 박동 답이 없을 때 · 디스코드가 다시 붙으라 할 때). */
    private void drop(boolean fresh) {
        WebSocket old = socket;
        socket = null;
        if (old != null) {
            old.abort();
        }
        reconnectLater(fresh);
    }

    // =========================
    // 받기
    // =========================

    @Override
    public void onOpen(WebSocket webSocket) {
        // 받은 글보다 먼저 줄 서게 — 같은 스레드 하나라 차례가 지켜진다
        later(() -> socket = webSocket);
        webSocket.request(1);
    }

    @Override
    public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
        partial.append(data);
        if (last) {
            String text = partial.toString();
            partial.setLength(0);
            later(() -> handle(webSocket, text));
        }
        webSocket.request(1);
        return null;
    }

    @Override
    public CompletionStage<?> onClose(WebSocket webSocket, int statusCode, String reason) {
        later(() -> {
            if (webSocket != socket) {
                return; // 이미 버린 연결
            }
            socket = null;
            if (FATAL.contains(statusCode)) {
                connected = false;
                cancelHeartbeat();
                problem = "디스코드가 연결을 거절했습니다(" + statusCode + " " + reason + ") — 4004 면 봇 토큰이 틀렸습니다";
                LOG.error("{} · 다시 붙지 않습니다.", problem);
                return;
            }
            if (!stopped) {
                LOG.info("디스코드 연결이 끊겼습니다({} {}) — 다시 붙습니다.", statusCode, reason);
            }
            reconnectLater(FRESH.contains(statusCode));
        });
        return null;
    }

    @Override
    public void onError(WebSocket webSocket, Throwable error) {
        later(() -> {
            if (webSocket != socket) {
                return;
            }
            socket = null;
            LOG.warn("디스코드 연결 오류: {} — 다시 붙습니다.", error.toString());
            reconnectLater(false);
        });
    }

    private void handle(WebSocket webSocket, String text) {

        if (webSocket != socket) {
            return;
        }

        JsonObject payload;
        try {
            payload = JsonParser.parseString(text).getAsJsonObject();
        } catch (RuntimeException e) {
            LOG.warn("디스코드에서 알 수 없는 글을 받았습니다: {}", e.toString());
            return;
        }

        int op = payload.get("op").getAsInt();
        JsonElement d = payload.get("d");
        if (payload.has("s") && !payload.get("s").isJsonNull()) {
            sequence = payload.get("s").getAsInt();
        }

        switch (op) {
            case 10 -> hello(d.getAsJsonObject().get("heartbeat_interval").getAsLong());
            case 11 -> acked = true;
            case 1 -> beat();
            case 7 -> drop(false);                                         // RECONNECT — 이어 붙기
            case 9 -> {                                                   // INVALID_SESSION — 잠깐 쉬고
                boolean fresh = d == null || !d.isJsonPrimitive() || !d.getAsBoolean();
                WebSocket old = socket;
                socket = null;
                if (old != null) {
                    old.abort();
                }
                connected = false;
                cancelHeartbeat();
                if (fresh) {
                    sessionId = null;
                    resumeUrl = null;
                    sequence = null;
                }
                if (!stopped) {
                    try {
                        thread.schedule(this::connect, 1 + ThreadLocalRandom.current().nextInt(4), TimeUnit.SECONDS);
                    } catch (java.util.concurrent.RejectedExecutionException ignored) {
                        // 꺼지는 중
                    }
                }
            }
            case 0 -> dispatch(payload.get("t").getAsString(), d);
            default -> {
            }
        }
    }

    private void hello(long interval) {

        cancelHeartbeat();
        acked = true;
        long first = (long) (interval * ThreadLocalRandom.current().nextDouble());
        // 예외가 한 번이라도 새면 정해 둔 반복이 영영 멈춘다 — 안에서 다 잡는다
        heartbeat = thread.scheduleAtFixedRate(() -> {
            try {
                if (!acked) {
                    LOG.info("디스코드 심장 박동 답이 없어 다시 붙습니다.");
                    drop(false);
                    return;
                }
                beat();
            } catch (Throwable e) {
                LOG.warn("디스코드 심장 박동 오류: {}", e.toString());
            }
        }, first, interval, TimeUnit.MILLISECONDS);

        JsonObject d = new JsonObject();
        d.addProperty("token", token);
        if (sessionId != null) {
            d.addProperty("session_id", sessionId);
            d.addProperty("seq", sequence == null ? 0 : sequence);
            send(6, d);                                                   // RESUME
        } else {
            d.addProperty("intents", 0);
            JsonObject properties = new JsonObject();
            properties.addProperty("os", System.getProperty("os.name", "linux"));
            properties.addProperty("browser", "LogServerMod");
            properties.addProperty("device", "LogServerMod");
            d.add("properties", properties);
            send(2, d);                                                   // IDENTIFY
        }
    }

    private void dispatch(String type, JsonElement d) {
        switch (type) {
            case "READY" -> {
                JsonObject ready = d.getAsJsonObject();
                sessionId = ready.get("session_id").getAsString();
                resumeUrl = ready.has("resume_gateway_url") ? ready.get("resume_gateway_url").getAsString() : null;
                connected = true;
                failures = 0;
                problem = "";
                LOG.info("디스코드에 붙었습니다(연동 단추를 받습니다).");
            }
            case "RESUMED" -> {
                connected = true;
                failures = 0;
            }
            case "INTERACTION_CREATE" -> {
                try {
                    onInteraction.accept(d.getAsJsonObject());
                } catch (RuntimeException e) {
                    LOG.warn("디스코드 단추 누름을 처리하지 못했습니다: {}", e.toString());
                }
            }
            default -> {
            }
        }
    }

    // =========================
    // 보내기
    // =========================

    private void beat() {
        acked = false;
        JsonObject json = new JsonObject();
        json.addProperty("op", 1);
        if (sequence == null) {
            json.add("d", com.google.gson.JsonNull.INSTANCE);
        } else {
            json.addProperty("d", sequence);
        }
        sendRaw(json.toString());
    }

    private void send(int op, JsonObject d) {
        JsonObject json = new JsonObject();
        json.addProperty("op", op);
        json.add("d", d);
        sendRaw(json.toString());
    }

    private void sendRaw(String text) {
        WebSocket target = socket;
        if (target == null) {
            return;
        }
        sending = sending.handle((ignored, error) -> null)
                .thenCompose(ignored -> target.sendText(text, true))
                .exceptionally(error -> {
                    LOG.warn("디스코드에 보내지 못했습니다: {}", error.toString());
                    return null;
                });
    }

    private void cancelHeartbeat() {
        if (heartbeat != null) {
            heartbeat.cancel(false);
            heartbeat = null;
        }
    }
}
