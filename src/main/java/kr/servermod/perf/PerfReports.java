package kr.servermod.perf;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import io.netty.buffer.ByteBuf;
import kr.servermod.ServerMod;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Util;

/**
 * Log Perf(팩의 클라 최적화 모드)가 보내는 프레임 측정 결과를 모은다 — 알파 테스트 동안 유저 PC 에서 효과가 나는지 보려고.
 *
 * 서버 폴더 logperf/reports.tsv 에 한 줄씩 쌓는다: 받은 시각, 플레이어, 보낸 내용("키=값" 탭 구분).
 * 정리는 LogPerf 프로젝트의 tools/reports.py. 받는 쪽을 열어 두는 것만으로 클라가 "이 서버는 받는다"를 알고 보내기 시작한다.
 *
 * 클라가 보내는 글이라 믿지 않는다 — "키=값" 모양인 칸만 남기고({@link #clean}), 한 사람당 10초에 한 번 · 쓰기 대기 32줄까지만 받고,
 * 파일이 너무 커지면 그만 쓴다.
 */
public final class PerfReports {

    /** Log Perf 의 ReportPayload 와 같은 id·최대 길이 (바꾸면 둘 다 바꿀 것) */
    private static final CustomPacketPayload.Type<Payload> TYPE =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("log_perf", "report"));
    private static final int MAX_LENGTH = 8192;

    private static final long MIN_INTERVAL_MS = 10_000;
    private static final long MAX_FILE_BYTES = 50L * 1024 * 1024;

    private static final Path FILE = FabricLoader.getInstance().getGameDir().resolve("logperf").resolve("reports.tsv");

    /**
     * 한 칸 = "키=값" — 키는 Log Perf 가 쓰는 소문자 · 숫자로 시작하고 밑줄 · 하이픈까지. 이 모양인 칸만 남긴다(11-16 외부 점검: 클라가
     * {@code \t=수식} 을 보내면 관리자가 tsv 를 엑셀 · 시트로 열 때 수식이 돈다). 글자 · 숫자로 시작하니 어떤 칸도 {@code = + - @} 로
     * 시작할 수 없다. 탭은 원래 칸 구분이라 지우지 않는다.
     */
    private static final java.util.regex.Pattern CELL = java.util.regex.Pattern.compile("[a-z0-9][a-z0-9_-]{0,31}=[^\\p{Cntrl}]*");

    /** 쓰기를 기다리는 줄이 이만큼이면 더 받지 않는다 — 여러 계정이 한꺼번에 보내도 IO 대기열이 끝없이 쌓이지 않게(11-16). */
    private static final int MAX_PENDING = 32;

    /** 서버 스레드에서만 만진다 */
    private final Map<UUID, Long> lastReceived = new HashMap<>();
    private final java.util.concurrent.atomic.AtomicInteger pending = new java.util.concurrent.atomic.AtomicInteger();
    private boolean fullWarned;

    public record Payload(String body) implements CustomPacketPayload {

        static final StreamCodec<ByteBuf, Payload> CODEC = ByteBufCodecs.stringUtf8(MAX_LENGTH).map(Payload::new, Payload::body);

        @Override
        public Type<Payload> type() {
            return TYPE;
        }
    }

    public void register() {
        PayloadTypeRegistry.serverboundPlay().register(TYPE, Payload.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(TYPE, this::receive);
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> lastReceived.remove(handler.getPlayer().getUUID()));
    }

    private void receive(Payload payload, ServerPlayNetworking.Context context) {

        ServerPlayer player = context.player();
        long now = System.currentTimeMillis();

        Long last = lastReceived.put(player.getUUID(), now);
        if (last != null && now - last < MIN_INTERVAL_MS) {
            return;
        }

        String body = clean(payload.body());
        if (body == null || pending.get() >= MAX_PENDING) {
            return;
        }

        var nameAndId = player.nameAndId();
        String line = String.join("\t",
                LocalDateTime.now().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME),
                "player=" + nameAndId.name(),
                "uuid=" + nameAndId.id(),
                body) + "\n";

        pending.incrementAndGet();
        Util.ioPool().execute(() -> {
            try {
                write(line);
            } finally {
                pending.decrementAndGet();
            }
        });
    }

    /**
     * "키=값" 모양인 칸만 남긴다(길이 제한에 잘린 마지막 칸 · 수식 같은 칸은 빠짐). 남는 칸이 없으면 null(그 보고는 버린다). 시험도 부른다.
     */
    public static String clean(String body) {
        if (body == null || body.isEmpty()) {
            return null;
        }
        String kept = java.util.Arrays.stream(body.split("\t", -1))
                .filter(cell -> CELL.matcher(cell).matches())
                .collect(java.util.stream.Collectors.joining("\t"));
        return kept.isEmpty() ? null : kept;
    }

    private synchronized void write(String line) {
        try {
            Files.createDirectories(FILE.getParent());

            if (Files.exists(FILE) && Files.size(FILE) > MAX_FILE_BYTES) {
                if (!fullWarned) {
                    fullWarned = true;
                    ServerMod.LOGGER.warn("{} 이 50MB 를 넘어 Log Perf 측정 결과를 더 쓰지 않습니다", FILE);
                }
                return;
            }

            Files.writeString(FILE, line, StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) {
            ServerMod.LOGGER.warn("Log Perf 측정 결과를 {} 에 못 썼습니다", FILE, e);
        }
    }
}
