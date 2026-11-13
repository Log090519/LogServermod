package kr.servermod.admin;

import com.mojang.serialization.DataResult;
import kr.servermod.ServerMod;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * 운영자 기록(11-13 사용자 "만들어둬") — 운영자가 쓴 명령을 <b>글자 그대로</b> 따로 남긴다.
 *
 * <p>왜: 서버 기록은 {@code /give} 를 "Gave 1 [Stick]" 처럼 이름만 적어서 인챈트 · 부서지지 않음 같은 속성이 안 남는다. 11-12 버그템
 * 조사 때 날카로움 255 막대기 · 보호 IV 겉날개가 어디서 나왔는지 기록으로 바로 못 짚었다. 그래서 세 가지를 적는다.
 * <ul>
 *   <li>명령 — 운영자(게임 관리 권한) · 서버 콘솔 · RCON 이 친 명령 전부, 친 그대로(속성 포함). 귓속말류(msg · tell · w · teammsg · tm)는 뺀다.</li>
 *   <li>창작 모드 칸 — 창작 가방에서 꺼낸 물건을 속성까지(같은 물건을 계속 옮기면 10분에 한 번). 시즌패스 부지는 뺀다(건축 공간).</li>
 *   <li>창작 모드 모루 — 창작에선 바닐라 모루가 안 붙는 마법도 붙인다(겉날개에 보호). 꺼낸 결과를 속성까지.</li>
 * </ul>
 *
 * <p>파일: 서버 폴더 {@code logs/admin/admin-날짜.log}(한국 시간 하루 한 파일). 줄마다 시각 · 이름 · UUID · 월드 · 좌표 · 게임 모드 · 내용.
 * 접속 주소(IP)는 적지 않고, 명령 글자 속 IP 꼴도 가린다. 운영진만 보는 파일이다.
 */
public final class AdminLog {

    private static final ZoneId KST = ZoneId.of("Asia/Seoul");
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final Pattern IP = Pattern.compile("(?<![\\d.])\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}(?![\\d.])");

    /** 귓속말류 — 운영자라도 사적인 말은 적지 않는다. */
    private static final Set<String> PRIVATE = Set.of("msg", "tell", "w", "teammsg", "tm");

    /** 같은 창작 물건을 다시 적기까지(같은 칸 안에서 옮겨 다니는 것까지 다 적으면 너무 많다). */
    private static final long CREATIVE_REPEAT_MS = 10 * 60 * 1000L;
    private static final Map<UUID, Map<String, Long>> lastCreative = new HashMap<>();

    /** 시험이 다른 곳에 쓰게 바꿀 수 있다. */
    private static Path dir = FabricLoader.getInstance().getGameDir().resolve("logs").resolve("admin");

    private AdminLog() {
    }

    // =========================
    // 적을 것
    // =========================

    /** 명령 — {@code Commands.performCommand} 앞에서 부른다({@code mixin/AdminCommandLogMixin}). 적었으면 true. */
    public static boolean command(CommandSourceStack source, String command) {
        if (source == null || command == null) {
            return false;
        }
        String text = command.startsWith("/") ? command.substring(1) : command;
        String name = text.split(" ", 2)[0].toLowerCase(Locale.ROOT);
        if (name.contains(":")) {
            name = name.substring(name.indexOf(':') + 1);
        }
        if (PRIVATE.contains(name) || !watched(source)) {
            return false;
        }
        Entity entity = source.getEntity();
        String who = entity instanceof ServerPlayer player ? describe(player)
                : source.getTextName() + " @ " + source.getLevel().dimension().identifier() + " " + pos(source.getPosition());
        write("명령 " + who + " /" + IP.matcher(text).replaceAll("(IP)"));
        return true;
    }

    /** 창작 모드 칸에 물건을 놓았다(창작 가방에서 꺼냄). 적었으면 true. */
    public static boolean creativeSlot(ServerPlayer player, int slot, ItemStack stack) {
        if (stack == null || stack.isEmpty() || kr.servermod.plot.PlotWorld.inWorld(player.level())) {
            return false;
        }
        String item = item(player, stack);
        long now = System.currentTimeMillis();
        Map<String, Long> seen = lastCreative.computeIfAbsent(player.getUUID(), id -> new HashMap<>());
        Long last = seen.get(item);
        if (last != null && now - last < CREATIVE_REPEAT_MS) {
            return false;
        }
        seen.put(item, now);
        seen.values().removeIf(at -> now - at >= CREATIVE_REPEAT_MS);
        write("창작칸 " + describe(player) + " 칸 " + slot + " ← " + item);
        return true;
    }

    /** 창작 모드에서 모루 결과를 꺼냈다. */
    public static void creativeAnvil(ServerPlayer player, ItemStack result) {
        if (result == null || result.isEmpty() || kr.servermod.plot.PlotWorld.inWorld(player.level())) {
            return;
        }
        write("창작모루 " + describe(player) + " → " + item(player, result));
    }

    /** 나가면 그 사람의 창작 물건 기억을 버린다. */
    public static void register() {
        net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents.DISCONNECT.register(
                (handler, server) -> forget(handler.getPlayer().getUUID()));
    }

    /** 나갈 때 — 창작 물건 기억을 버린다. */
    public static void forget(UUID uuid) {
        lastCreative.remove(uuid);
    }

    // =========================
    // 안쪽
    // =========================

    /** 운영자(게임 관리 권한)가 친 것 · 서버 콘솔 · RCON. 명령 블록 · 함수는 안 적는다(되풀이되는 것이 많다). */
    private static boolean watched(CommandSourceStack source) {
        Entity entity = source.getEntity();
        if (entity instanceof ServerPlayer) {
            return source.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER);
        }
        if (entity != null) {
            return false;
        }
        String name = source.getTextName();
        return "Server".equals(name) || "Rcon".equals(name);
    }

    private static String describe(ServerPlayer player) {
        return player.getName().getString() + " (" + player.getUUID() + ") @ " + player.level().dimension().identifier()
                + " " + pos(player.position()) + " [" + player.gameMode().getName() + "]";
    }

    private static String pos(Vec3 at) {
        return (int) Math.floor(at.x) + ", " + (int) Math.floor(at.y) + ", " + (int) Math.floor(at.z);
    }

    /** 물건을 속성까지 — {@code {id:"minecraft:elytra",count:1,components:{...}}}. 못 쓰면 이름 · 개수만. */
    private static String item(ServerPlayer player, ItemStack stack) {
        try {
            DataResult<Tag> tag = ItemStack.CODEC.encodeStart(
                    player.registryAccess().createSerializationContext(NbtOps.INSTANCE), stack);
            return tag.result().map(Tag::toString).orElseGet(() -> stack.getItem() + " x" + stack.getCount());
        } catch (RuntimeException e) {
            return stack.getItem() + " x" + stack.getCount();
        }
    }

    private static synchronized void write(String body) {
        LocalDateTime now = LocalDateTime.now(KST);
        String line = "[" + TIME.format(now) + "] " + body + System.lineSeparator();
        try {
            Files.createDirectories(dir);
            Files.writeString(file(now), line, StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) {
            ServerMod.LOGGER.warn("운영자 기록을 적지 못했습니다: {}", e.toString());
        }
    }

    private static Path file(LocalDateTime now) {
        return dir.resolve("admin-" + DAY.format(now) + ".log");
    }

    // =========================
    // 시험
    // =========================

    /** 시험용 — 오늘 파일. */
    public static Path todayFileForTest() {
        return file(LocalDateTime.now(KST));
    }
}
