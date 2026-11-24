package kr.servermod.discord;

import com.google.gson.JsonObject;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import kr.servermod.ServerMod;
import kr.servermod.StartupLog;
import kr.servermod.database.Database;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;

import java.io.IOException;
import java.security.SecureRandom;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/**
 * 디스코드 닉네임 연동(11-04 사용자 "멀티플레이 내에서 닉네임으로 보이는 게 아니라 디스코드 연동을 시켜서 디스코드 닉네임으로").
 *
 * <p><b>연동(1.4.1 — 11-04 사용자 "디스코드 채널에 연동하기 버튼을 만들어서")</b> — 디스코드 연동 채널의 [Minecraft 연동하기] 단추를 누르면
 * 봇이 누른 사람에게만 보이는 6자리 숫자(10분)를 준다 → 게임 채팅에 {@code /연동 숫자} → 그 디스코드 계정과 짝짓는다. 숫자를 게임에서
 * 넣으니 남의 마크 계정을 가져갈 수 없고, 틀린 숫자 다섯 번이면 10분 동안 막아 숫자를 찍어 맞히지 못한다. 디스코드 계정 하나에 마크 계정 하나.
 * (1.4.0 엔 거꾸로 게임에서 받은 숫자를 채널에 보내게 했다 — 글 하나에 숫자를 잔뜩 넣어 남의 숫자를 맞힐 수 있어 바꿨다.)
 *
 * <p><b>보이는 이름</b> — 그 디스코드 서버의 별명, 없으면 디스코드 표시 이름. 이모지 · 마크 서식 기호(§) 같은 건 빼고 16자까지({@link #clean}).
 * 채팅 · 머리 위 · 탭 목록 · 입장 문구는 이름 꾸미기({@code name.NameStyleManager})가, 순위판은 {@code ranking.RankingBoard} 가 이걸 본다.
 * 명령어 대상 · 귓속말은 마크 닉 그대로({@code getName} 은 안 건드린다) — 채팅 이름에 마우스를 올리면 마크 닉이 보인다(바닐라).
 * 디스코드에서 별명을 바꾸면 접속할 때 · 10분마다 따라 바뀐다.
 *
 * <p><b>겹치는 이름은 안 쓴다(1.6.0 — 11-17 사용자 "막아 줘")</b> — 별명이 남의 마크 닉이나 먼저 연동한 사람의 디스코드 이름과 같으면
 * (대소문자 · 빈칸 무시) 그 사람은 제 마크 닉으로 보인다({@link #clashes}). 관리자 닉으로 바꿔 사칭하던 길.
 *
 * <p>단추 누름은 {@link DiscordGateway}(디스코드에 늘 붙어 있는 연결)가 받아 서버 스레드로 넘기고({@link #main}), 디스코드에 답하는 건 따로
 * 된 스레드에서({@link #io}) — 서버를 막지 않게. 디스코드 REST · 설정은 {@link DiscordBot}.
 */
public final class DiscordLink {

    /** 연동 숫자가 살아 있는 시간. */
    public static final long CODE_MILLIS = 10 * 60 * 1000L;
    /** 틀린 숫자를 이만큼 넣으면 {@link #LOCK_MILLIS} 동안 막는다. */
    public static final int MAX_WRONG = 5;
    public static final long LOCK_MILLIS = 10 * 60 * 1000L;
    /** 별명을 다시 볼 간격 — 10분. */
    private static final int REFRESH_TICKS = 20 * 60 * 10;
    /** 보이는 이름 최대 글자 수. */
    public static final int MAX_NAME = 16;
    /** 연동 단추의 이름표(디스코드가 누름과 함께 돌려준다). */
    public static final String BUTTON_ID = "logserver:link";

    private static DiscordLink instance;

    /** linkedAt = 처음 연동한 때 — 디스코드 이름이 겹치면 먼저 연동한 사람이 쓴다. */
    record Link(String discordId, String name, long linkedAt) {
    }

    /** 단추로 받은 숫자 — 누른 디스코드 계정 · 그때 이름 · 답을 고칠 때 쓰는 값(applicationId · token, 15분). */
    record Pending(String discordId, String name, String applicationId, String token, long expires) {
    }

    /** /연동 에서 틀린 횟수(서버 스레드에서만). */
    private static final class Attempts {
        int wrong;
        long lockedUntil;
    }

    private final Database database;
    private final SecureRandom random = new SecureRandom();

    /** 연동된 사람 전부(몇십 명이라 메모리에). */
    private final Map<UUID, Link> links = new HashMap<>();
    /** 연동 숫자 → 단추를 누른 디스코드 계정. */
    private final Map<String, Pending> pending = new HashMap<>();
    private final Map<UUID, Attempts> attempts = new HashMap<>();
    /** 마크 닉(소문자 · 빈칸 뺌, {@link #key}) → 그 사람. players 표에서 읽고, 접속할 때마다 보탠다. */
    private final Map<String, UUID> mcOwners = new HashMap<>();

    private DiscordBot.Settings settings = new DiscordBot.Settings("", "", "", "#마크-연동");
    private DiscordBot.Api api;
    private DiscordGateway gateway;
    private Executor io = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "LogServer-Discord");
        thread.setDaemon(true);
        return thread;
    });
    private Executor main = Runnable::run;
    /** 지금 시각 — 시험은 앞당겨 본다. */
    private java.util.function.LongSupplier clock = System::currentTimeMillis;

    private MinecraftServer server;
    /** 보이는 이름이 바뀌었을 때(이름 꾸미기가 탭 목록 · 이름표를 다시 보낸다). */
    private Consumer<UUID> onNameChanged = uuid -> {
    };
    /** 접속한 사람 찾기(시험은 가짜 플레이어도 찾게 바꿔 끼운다). */
    private java.util.function.Function<UUID, ServerPlayer> online =
            uuid -> server == null ? null : server.getPlayerList().getPlayer(uuid);
    /** 마크 닉(접속 안 한 사람 — 디스코드 답에 씀). */
    private java.util.function.Function<UUID, String> mcNames = UUID::toString;

    public DiscordLink(Database database) {
        this.database = database;
        instance = this;
    }

    public static DiscordLink instance() {
        return instance;
    }

    /** 연동된 사람의 보이는 이름. 연동 안 했거나 이름이 남과 겹치면 null(마크 닉을 쓴다). */
    public static String displayName(UUID uuid) {
        DiscordLink link = instance;
        Link found = link == null ? null : link.links.get(uuid);
        return found == null || found.name() == null || link.clashes(uuid, found) ? null : found.name();
    }

    /**
     * 이 사람의 디스코드 이름이 남과 겹치는지 — 다른 사람의 마크 닉이거나, 먼저 연동한(같은 때면 UUID 가 앞선) 사람의 디스코드 이름과
     * 같으면(대소문자 · 빈칸 무시). 겹치면 그 사람은 제 마크 닉으로 보인다. 남의 이름으로 바꿔 사칭하지 못하게(1.6.0).
     */
    boolean clashes(UUID uuid, Link mine) {
        String key = key(mine.name());
        if (key.isEmpty()) {
            return false;
        }
        UUID owner = mcOwners.get(key);
        if (owner != null && !owner.equals(uuid)) {
            return true;
        }
        for (Map.Entry<UUID, Link> each : links.entrySet()) {
            Link other = each.getValue();
            if (!each.getKey().equals(uuid) && key.equals(key(other.name()))
                    && (other.linkedAt() < mine.linkedAt() || other.linkedAt() == mine.linkedAt() && each.getKey().compareTo(uuid) < 0)) {
                return true;
            }
        }
        return false;
    }

    /** 겹침을 볼 때 쓰는 꼴 — 빈칸을 빼고 소문자. */
    static String key(String name) {
        return name == null ? "" : name.replaceAll("\\s", "").toLowerCase(java.util.Locale.ROOT);
    }

    /** 마크 닉을 기억한다(접속할 때 · 시험). 새로 생긴 이름이면 그 이름을 디스코드 이름으로 쓰던 사람의 이름을 다시 보낸다. */
    public void rememberMcName(UUID uuid, String name) {
        String key = key(name);
        if (!key.isEmpty() && !uuid.equals(mcOwners.put(key, uuid))) {
            touch(name);
        }
    }

    /** 디스코드 이름이 이 이름들과 같은(겹침이 바뀌었을 수 있는) 연동한 사람들의 이름을 다시 보낸다. */
    private void touch(String... names) {
        java.util.Set<String> keys = new java.util.HashSet<>();
        for (String name : names) {
            if (!key(name).isEmpty()) {
                keys.add(key(name));
            }
        }
        for (Map.Entry<UUID, Link> each : List.copyOf(links.entrySet())) {
            if (keys.contains(key(each.getValue().name()))) {
                onNameChanged.accept(each.getKey());
            }
        }
    }

    public void onNameChanged(Consumer<UUID> listener) {
        this.onNameChanged = listener;
    }

    public void mcNames(java.util.function.Function<UUID, String> lookup) {
        this.mcNames = lookup;
    }

    public boolean enabled() {
        return settings.enabled() && api != null;
    }

    public String channelName() {
        return settings.channelName();
    }

    // =========================
    // 켜기 · 끄기
    // =========================

    public void onServerStarted(MinecraftServer server) {

        this.server = server;
        this.main = server::execute;
        createTable();
        loadLinks();
        loadMcNames();

        settings = DiscordBot.load();
        api = settings.enabled() ? new DiscordBot.Http(settings.token()) : null;
        if (settings.enabled()) {
            gateway = new DiscordGateway(settings.token(), d -> main.execute(() -> onInteraction(d)));
            gateway.start();
        }
        StartupLog.add("디스코드 닉네임 연동", settings.enabled() ? "켜짐 · 연동 " + links.size() + "명 · " + settings.channelName()
                + " 단추 · 디스코드에 붙는 중" : "꺼짐(봇 설정 없음 — " + DiscordBot.FILE.getFileName() + ")");
    }

    public void onServerStopping() {
        if (gateway != null) {
            gateway.stop();
            gateway = null;
        }
    }

    public void register() {
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            rememberMcName(handler.getPlayer().getUUID(), handler.getPlayer().getName().getString());
            refresh(handler.getPlayer().getUUID());
        });
    }

    public void tick(MinecraftServer server) {

        if (!enabled()) {
            return;
        }

        long now = clock.getAsLong();
        pending.values().removeIf(each -> each.expires() < now);

        if (server.getTickCount() % REFRESH_TICKS == 0) {
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                if (links.containsKey(player.getUUID())) {
                    refresh(player.getUUID());
                }
            }
        }
    }

    // =========================
    // 디스코드 단추
    // =========================

    /**
     * 디스코드에서 단추를 눌렀다(서버 스레드). [Minecraft 연동하기]면 누른 사람에게만 보이게 숫자를 준다 — 10분 안에 또 누르면 같은 숫자.
     * 이미 연동한 디스코드 계정이면 숫자 대신 어느 마크 계정인지 알린다. 다른 디스코드 서버에서 누른 건 거절.
     */
    public void onInteraction(JsonObject d) {

        if (!enabled() || !d.has("type") || d.get("type").getAsInt() != 3 || !d.has("data")
                || !BUTTON_ID.equals(text(d.getAsJsonObject("data"), "custom_id"))) {
            return;
        }

        String interactionId = text(d, "id");
        String token = text(d, "token");

        if (!settings.guildId().equals(text(d, "guild_id")) || !d.has("member")) {
            respondLater(interactionId, token, "이 디스코드 서버에서는 마크 연동을 할 수 없습니다.");
            return;
        }

        JsonObject member = d.getAsJsonObject("member");
        JsonObject user = member.getAsJsonObject("user");
        String discordId = text(user, "id");
        String global = text(user, "global_name");
        String name = pick(new DiscordBot.Member(text(member, "nick").isEmpty() ? null : text(member, "nick"),
                global.isEmpty() ? text(user, "username") : global), null);

        UUID owner = owner(discordId);
        if (owner != null) {
            respondLater(interactionId, token, "이미 마크 계정 「" + nameOf(owner) + "」에 연동돼 있습니다. "
                    + "바꾸려면 게임에서 `/연동해제` 를 친 뒤 다시 눌러 주세요.");
            return;
        }

        long now = clock.getAsLong();
        pending.values().removeIf(each -> each.expires() < now);
        String code = null;
        for (Map.Entry<String, Pending> each : pending.entrySet()) {
            if (each.getValue().discordId().equals(discordId) && each.getValue().expires() > now) {
                code = each.getKey();
            }
        }
        long expires = code == null ? now + CODE_MILLIS : pending.get(code).expires();
        if (code == null) {
            do {
                code = String.format("%06d", random.nextInt(1_000_000));
            } while (pending.containsKey(code));
        }
        // 다시 누르면 숫자는 그대로, 고칠 답은 새 것으로(먼저 받은 답은 닫혔을 수 있다)
        pending.put(code, new Pending(discordId, name, text(d, "application_id"), token, expires));

        long minutes = Math.max(1, (expires - now + 59_999) / 60_000);
        respondLater(interactionId, token, "연동 숫자: **" + code + "**\n게임 채팅에 이렇게 쳐 주세요: `/연동 " + code + "` "
                + minutes + "분 동안 쓸 수 있습니다.\n이 글은 나만 보입니다. 숫자를 다른 사람에게 알려 주지 마세요.");
    }

    /** 채널에 연동 단추 글을 올린다(관리자 명령). 끝나면 done 에 결과 한 줄(서버 스레드). */
    public void postButton(Consumer<String> done) {

        if (!enabled()) {
            done.accept("디스코드 연동이 꺼져 있습니다.");
            return;
        }

        DiscordBot.Api current = api;
        String channel = settings.channelId();
        String content = "**Minecraft와 Discord 계정 연동**\n"
                + "\"연동하기\" 버튼을 누르면 6자리 코드가 나옵니다. `/연동 숫자` 를 치면 Minecraft에서 Discord 별명이 표시 됩니다.\n"
                + "해제를 원한다면 Minecraft에서 `/연동해제` 를 입력해 주세요.";
        io.execute(() -> {
            String result;
            try {
                current.postButton(channel, content, "Minecraft 연동하기", BUTTON_ID);
                result = "연동 채널에 단추를 올렸습니다. 디스코드에서 그 글을 고정해 주세요.";
            } catch (IOException | RuntimeException e) {
                ServerMod.LOGGER.warn("디스코드 연동 단추를 올리지 못했습니다: {}", e.toString());
                result = "단추를 올리지 못했습니다 — 서버 로그를 보세요(봇이 채널을 볼 수 있는지 · 메시지 보내기 권한).";
            }
            String line = result;
            main.execute(() -> done.accept(line));
        });
    }

    // =========================
    // 게임 쪽
    // =========================

    /** 상점 창 [연동하기] — 방법을 채팅에. 연동이 꺼져 있거나 이미 연동했으면 false. */
    public boolean guide(ServerPlayer player) {

        if (!enabled() || links.containsKey(player.getUUID())) {
            return false;
        }

        player.sendSystemMessage(Component.literal("[디스코드] ").withStyle(ChatFormatting.BLUE)
                .append(Component.literal("디스코드 " + settings.channelName() + " 채널의 ").withStyle(ChatFormatting.WHITE))
                .append(Component.literal("[Minecraft 연동하기]").withStyle(ChatFormatting.YELLOW, ChatFormatting.BOLD))
                .append(Component.literal(" 단추를 누르고, 나온 숫자를 채팅에 ").withStyle(ChatFormatting.WHITE))
                .append(Component.literal("/연동 숫자").withStyle(ChatFormatting.YELLOW))
                .append(Component.literal(" 로 쳐 주세요.").withStyle(ChatFormatting.WHITE)));
        return true;
    }

    /** /연동 숫자 — 맞으면 짝짓는다. 결과 한 줄(채팅에 보냄)을 돌려준다(시험이 본다). */
    public Component link(ServerPlayer player, String code) {

        UUID uuid = player.getUUID();

        if (!enabled()) {
            return bad("지금은 디스코드 연동이 꺼져 있습니다.");
        }
        if (links.containsKey(uuid)) {
            return bad("이미 디스코드와 연동돼 있습니다. 다른 디스코드로 바꾸려면 /연동해제 를 먼저 쳐 주세요.");
        }

        long now = clock.getAsLong();
        Attempts tries = attempts.computeIfAbsent(uuid, key -> new Attempts());
        if (tries.lockedUntil > now) {
            long minutes = Math.max(1, (tries.lockedUntil - now + 59_999) / 60_000);
            return bad("숫자를 너무 많이 틀렸습니다. " + minutes + "분 뒤에 다시 해 주세요.");
        }

        Pending found = code.matches("\\d{6}") ? pending.get(code) : null;
        if (found == null || found.expires() < now) {
            tries.wrong++;
            if (tries.wrong >= MAX_WRONG) {
                tries.wrong = 0;
                tries.lockedUntil = now + LOCK_MILLIS;
                return bad("숫자가 맞지 않습니다. " + MAX_WRONG + "번 틀려서 " + LOCK_MILLIS / 60_000 + "분 동안 막힙니다.");
            }
            return bad("숫자가 맞지 않거나 시간이 지났습니다. 디스코드에서 단추를 다시 눌러 주세요(" + (MAX_WRONG - tries.wrong)
                    + "번 더 틀리면 잠깐 막힙니다).");
        }

        pending.remove(code);
        UUID other = owner(found.discordId());
        if (other != null && !other.equals(uuid)) {
            return bad("그 디스코드 계정은 이미 다른 마크 계정과 연동돼 있습니다.");
        }

        attempts.remove(uuid);
        String mcName = player.getName().getString();
        rememberMcName(uuid, mcName);
        save(uuid, found.discordId(), found.name());
        String discordName = displayName(uuid);
        String shown = discordName == null ? mcName : discordName;
        // 이름이 남과 겹쳐 마크 닉으로 보일 때 — 왜 그런지 알린다(1.6.0)
        String clash = found.name() != null && discordName == null
                ? " 디스코드 이름 「" + found.name() + "」" + kr.servermod.Josa.eulReul(found.name()) + " 다른 사람도 쓰고 있어서 마크 닉으로 보입니다. 디스코드 별명을 바꾸면 10분 안에 따라 바뀝니다."
                : "";
        editLater(found, "✅ 마크 계정 「" + mcName + "」에 연동됐습니다. 게임에서는 「" + shown + "」" + (kr.servermod.Josa.hasFinal(shown) ? "이라는" : "라는") + " 이름으로 보입니다." + clash);
        ServerMod.LOGGER.info("디스코드 연동: {} ↔ {}{}", mcName, shown, clash.isEmpty() ? "" : " (디스코드 이름 " + found.name() + " 겹침)");
        return Component.literal("[디스코드] ").withStyle(ChatFormatting.BLUE)
                .append(Component.literal("연동됐습니다! 이제 「" + shown + "」" + (kr.servermod.Josa.hasFinal(shown) ? "이라는" : "라는") + " 이름으로 보입니다." + clash).withStyle(ChatFormatting.GREEN));
    }

    private static Component bad(String text) {
        return Component.literal("[디스코드] ").withStyle(ChatFormatting.BLUE)
                .append(Component.literal(text).withStyle(ChatFormatting.RED));
    }

    /** 연동을 푼다 — 다시 마크 닉으로. 풀었으면 true. */
    public boolean unlink(UUID uuid) {

        Link removed = links.remove(uuid);
        if (removed == null) {
            return false;
        }

        try (PreparedStatement statement = database.getConnection().prepareStatement(
                "DELETE FROM discord_links WHERE uuid = ?")) {
            statement.setString(1, uuid.toString());
            statement.executeUpdate();
        } catch (SQLException e) {
            ServerMod.LOGGER.error("디스코드 연동을 지우지 못했습니다: {}", uuid, e);
        }

        onNameChanged.accept(uuid);
        touch(removed.name());   // 이 이름에 밀려 마크 닉으로 보이던 사람이 디스코드 이름을 되찾는다
        return true;
    }

    /** 별명을 다시 묻는다(접속할 때 · 10분마다) — 바뀌었으면 이름을 다시 알린다. 디스코드 서버를 나갔으면 그대로 둔다. */
    public void refresh(UUID uuid) {

        Link link = links.get(uuid);
        if (!enabled() || link == null) {
            return;
        }

        DiscordBot.Api current = api;
        String guild = settings.guildId();

        io.execute(() -> {
            try {
                DiscordBot.Member member = current.member(guild, link.discordId());
                if (member == null) {
                    return;
                }
                main.execute(() -> {
                    String name = pick(member, null);
                    Link now = links.get(uuid);
                    if (now != null && name != null && !name.equals(now.name())) {
                        save(uuid, now.discordId(), name);
                    }
                });
            } catch (IOException | RuntimeException e) {
                ServerMod.LOGGER.warn("디스코드 별명을 다시 읽지 못했습니다: {}", e.toString());
            }
        });
    }

    /** 이 서버 별명 → 표시 이름 → fallback 순으로, 정리해서. 다 비면 null. */
    static String pick(DiscordBot.Member member, String fallback) {
        String name = member == null ? null : clean(member.nick());
        if (name == null && member != null) {
            name = clean(member.name());
        }
        return name != null ? name : clean(fallback);
    }

    /**
     * 게임에 쓸 수 있게 정리 — 이모지(유니코드 기본 판 밖) · 이모지 모양 선택자 · 보이지 않는 글자 · 줄바꿈 · 마크 서식 기호(§)를 빼고,
     * 띄어쓰기를 하나로, {@link #MAX_NAME} 자까지. ★ ♥ ☀ 같은 기본 판 기호는 마크 글꼴에 있어 남긴다. 남는 게 없으면 null.
     */
    public static String clean(String raw) {

        if (raw == null) {
            return null;
        }

        StringBuilder out = new StringBuilder();
        raw.codePoints().forEach(cp -> {
            boolean drop = cp > 0xFFFF || cp == '§' || Character.isISOControl(cp)
                    || Character.getType(cp) == Character.FORMAT || Character.getType(cp) == Character.SURROGATE
                    || Character.getType(cp) == Character.PRIVATE_USE || cp >= 0xFE00 && cp <= 0xFE0F;
            if (!drop) {
                out.appendCodePoint(Character.isWhitespace(cp) ? ' ' : cp);
            }
        });

        String text = out.toString().replaceAll(" {2,}", " ").trim();
        if (text.codePointCount(0, text.length()) > MAX_NAME) {
            text = text.substring(0, text.offsetByCodePoints(0, MAX_NAME)).trim();
        }
        return text.isEmpty() ? null : text;
    }

    private void respondLater(String interactionId, String token, String text) {
        DiscordBot.Api current = api;
        io.execute(() -> {
            try {
                current.respond(interactionId, token, text);
            } catch (IOException | RuntimeException e) {
                ServerMod.LOGGER.warn("디스코드 단추에 답하지 못했습니다: {}", e.toString());
            }
        });
    }

    private void editLater(Pending found, String text) {
        DiscordBot.Api current = api;
        io.execute(() -> {
            try {
                current.editResponse(found.applicationId(), found.token(), text);
            } catch (IOException | RuntimeException e) {
                ServerMod.LOGGER.warn("디스코드 연동 답을 고치지 못했습니다: {}", e.toString());
            }
        });
    }

    private static String text(JsonObject json, String key) {
        return json != null && json.has(key) && json.get(key).isJsonPrimitive() ? json.get(key).getAsString() : "";
    }

    private String nameOf(UUID uuid) {
        ServerPlayer player = online.apply(uuid);
        if (player != null) {
            return player.getName().getString();
        }
        String name = mcNames.apply(uuid);
        return name == null ? uuid.toString() : name;
    }

    private UUID owner(String discordId) {
        return links.entrySet().stream().filter(each -> each.getValue().discordId().equals(discordId))
                .map(Map.Entry::getKey).findFirst().orElse(null);
    }

    // =========================
    // DB
    // =========================

    private void save(UUID uuid, String discordId, String name) {

        Link before = links.get(uuid);
        long linkedAt = before != null && before.discordId().equals(discordId) ? before.linkedAt() : System.currentTimeMillis();
        links.put(uuid, new Link(discordId, name, linkedAt));

        try (PreparedStatement statement = database.getConnection().prepareStatement("""
                INSERT INTO discord_links (uuid, discord_id, name, linked_at) VALUES (?, ?, ?, ?)
                ON CONFLICT (uuid) DO UPDATE SET discord_id = excluded.discord_id, name = excluded.name
                """)) {
            statement.setString(1, uuid.toString());
            statement.setString(2, discordId);
            statement.setString(3, name);
            statement.setLong(4, linkedAt);
            statement.executeUpdate();
        } catch (SQLException e) {
            ServerMod.LOGGER.error("디스코드 연동을 적지 못했습니다: {}", uuid, e);
        }

        onNameChanged.accept(uuid);
        // 겹침이 바뀐 다른 사람들(전 이름에 밀리던 사람 · 새 이름과 같은 사람)
        touch(before == null ? null : before.name(), name);
    }

    private void loadLinks() {

        links.clear();

        try (PreparedStatement statement = database.getConnection().prepareStatement(
                "SELECT uuid, discord_id, name, linked_at FROM discord_links");
             ResultSet result = statement.executeQuery()) {
            while (result.next()) {
                links.put(UUID.fromString(result.getString("uuid")),
                        new Link(result.getString("discord_id"), result.getString("name"), result.getLong("linked_at")));
            }
        } catch (SQLException | IllegalArgumentException e) {
            ServerMod.LOGGER.error("디스코드 연동 기록을 읽지 못했습니다.", e);
        }
    }

    /** 들어와 본 사람들의 마크 닉(players 표) — 지금 접속 안 한 사람(관리자 등)의 닉도 사칭을 막는다. */
    private void loadMcNames() {

        mcOwners.clear();

        try (PreparedStatement statement = database.getConnection().prepareStatement(
                "SELECT uuid, name FROM players WHERE name IS NOT NULL");
             ResultSet result = statement.executeQuery()) {
            while (result.next()) {
                String key = key(result.getString("name"));
                if (!key.isEmpty()) {
                    mcOwners.put(key, UUID.fromString(result.getString("uuid")));
                }
            }
        } catch (SQLException | IllegalArgumentException e) {
            ServerMod.LOGGER.error("마크 닉 목록을 읽지 못했습니다(디스코드 이름 겹침 검사).", e);
        }
    }

    private void createTable() {
        try (PreparedStatement statement = database.getConnection().prepareStatement("""
                CREATE TABLE IF NOT EXISTS discord_links (
                    uuid TEXT PRIMARY KEY,
                    discord_id TEXT NOT NULL,
                    name TEXT,
                    linked_at INTEGER NOT NULL
                )
                """)) {
            statement.executeUpdate();
        } catch (SQLException e) {
            ServerMod.LOGGER.error("디스코드 연동 표를 만들지 못했습니다.", e);
        }
    }

    // =========================
    // 명령
    // =========================

    public void registerCommand(CommandDispatcher<CommandSourceStack> dispatcher) {

        // 누구나 — 디스코드 단추로 받은 숫자 넣기 · 내 연동 풀기
        dispatcher.register(Commands.literal("연동")
                .then(Commands.argument("숫자", StringArgumentType.word()).executes(ctx -> {
                    ServerPlayer player = ctx.getSource().getPlayerOrException();
                    player.sendSystemMessage(link(player, StringArgumentType.getString(ctx, "숫자")));
                    return 1;
                })));
        dispatcher.register(Commands.literal("연동해제").executes(ctx -> {
            ServerPlayer player = ctx.getSource().getPlayerOrException();
            boolean done = unlink(player.getUUID());
            player.sendSystemMessage(done
                    ? Component.literal("[디스코드] ").withStyle(ChatFormatting.BLUE)
                            .append(Component.literal("연동을 풀었습니다. 다시 마크 닉으로 보입니다.").withStyle(ChatFormatting.WHITE))
                    : bad("디스코드와 연동돼 있지 않습니다."));
            return done ? 1 : 0;
        }));

        dispatcher.register(Commands.literal("디스코드연동")
                .requires(source -> source.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER))
                .then(Commands.literal("정보").executes(ctx -> {
                    String state = !enabled() ? "꺼짐(봇 설정 없음)"
                            : gateway != null && gateway.connected() ? "켜짐 · 디스코드에 붙어 있음"
                            : "켜짐 · 디스코드에 안 붙어 있음" + (gateway != null && !gateway.problem().isEmpty()
                            ? " — " + gateway.problem() : "(붙는 중이거나 다시 붙는 중)");
                    ctx.getSource().sendSuccess(() -> Component.literal("[디스코드 연동] " + state + " · 연동 " + links.size()
                            + "명 · 채널 " + settings.channelName() + " · 기다리는 숫자 " + pending.size() + "개")
                            .withStyle(ChatFormatting.GREEN), false);
                    return 1;
                }))
                .then(Commands.literal("버튼").executes(ctx -> {
                    CommandSourceStack source = ctx.getSource();
                    postButton(line -> source.sendSuccess(() -> Component.literal("[디스코드 연동] " + line)
                            .withStyle(ChatFormatting.GREEN), true));
                    return 1;
                }))
                .then(Commands.literal("해제").then(Commands.argument("플레이어", EntityArgument.player()).executes(ctx -> {
                    ServerPlayer target = EntityArgument.getPlayer(ctx, "플레이어");
                    boolean done = unlink(target.getUUID());
                    ctx.getSource().sendSuccess(() -> Component.literal("[디스코드 연동] " + target.getName().getString()
                            + (done ? " 님의 연동을 풀었습니다." : " 님은 연동돼 있지 않습니다.")).withStyle(ChatFormatting.GREEN), true);
                    return done ? 1 : 0;
                })))
                .then(Commands.literal("새로고침").executes(ctx -> {
                    for (ServerPlayer player : ctx.getSource().getServer().getPlayerList().getPlayers()) {
                        refresh(player.getUUID());
                    }
                    ctx.getSource().sendSuccess(() -> Component.literal("[디스코드 연동] 접속한 사람들의 별명을 다시 묻습니다.")
                            .withStyle(ChatFormatting.GREEN), false);
                    return 1;
                })));
    }

    // =========================
    // 시험
    // =========================

    /** 시험 — 가짜 디스코드로 바꿔 끼우고 바로바로(같은 스레드) 돌린다. players = 가짜 플레이어들. 돌려받은 것으로 되돌린다. */
    public Runnable swapForTest(DiscordBot.Api fake, List<ServerPlayer> players) {
        java.util.function.Function<UUID, ServerPlayer> oldOnline = online;
        online = uuid -> players.stream().filter(each -> each.getUUID().equals(uuid)).findFirst()
                .orElseGet(() -> oldOnline.apply(uuid));
        DiscordBot.Settings oldSettings = settings;
        DiscordBot.Api oldApi = api;
        Executor oldIo = io;
        Executor oldMain = main;
        java.util.function.LongSupplier oldClock = clock;
        Map<String, Pending> oldPending = new HashMap<>(pending);
        settings = new DiscordBot.Settings("test", "1", "2", "#시험-연동");
        api = fake;
        io = Runnable::run;
        main = Runnable::run;
        pending.clear();
        for (ServerPlayer each : players) {
            attempts.remove(each.getUUID());
        }
        return () -> {
            settings = oldSettings;
            api = oldApi;
            io = oldIo;
            main = oldMain;
            clock = oldClock;
            pending.clear();
            pending.putAll(oldPending);
            online = oldOnline;
            for (ServerPlayer each : players) {
                attempts.remove(each.getUUID());
            }
        };
    }

    /** 시험 — 시계를 앞당긴다(숫자 만료 · 막힘 풀림). */
    public void advanceForTest(long millis) {
        java.util.function.LongSupplier base = clock;
        clock = () -> base.getAsLong() + millis;
    }

    /** 시험 — 지금 기다리는 숫자들. */
    public java.util.Set<String> pendingForTest() {
        return java.util.Set.copyOf(pending.keySet());
    }
}
