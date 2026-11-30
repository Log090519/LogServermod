package kr.servermod.story;

import io.netty.buffer.ByteBuf;
import kr.servermod.ServerMod;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;

/**
 * 이야기 대사 상자(10-31 사용자 "DDLC 대화창처럼") — 서버 쪽. 모양은 클라이언트 {@code StoryDialogScreen}.
 * 장 파일의 대사 묶음(단계 · 끝 · 묻기)을 한 번에 보낸다. 채팅 기록에는 안 넣는다(10-31 밤 사용자 "이거 이제 없애고").
 * 대사를 다 읽은 뒤에 할 일(다음 자리로 데려가기 · 장 끝나고 본 월드로)은 {@link #showThen} — 클라이언트가 그 묶음을 다 넘기면(또는 Esc ·
 * 안전 닫기) {@link Done} 을 보내고, 안 오면 {@link #AFTER_MS} 뒤에 한다.
 * 우리 모드가 없는 클라이언트(시험 봇 포함)는 예전처럼 채팅 줄로.
 * 짧은 대답(say — "아직 모자라네" 등)은 상자로 띄우지 않고 채팅에 남긴다.
 */
public final class StoryDialog {

    private StoryDialog() {
    }

    /** 다 읽었다는 신호가 안 와도 이만큼(ms) 뒤엔 한다 — 상자를 띄워 둔 채 자리를 비워도 갇히지 않게. */
    static final long AFTER_MS = 90_000L;

    private record After(int token, Runnable action, long deadline) {
    }

    private static final java.util.Map<java.util.UUID, List<After>> AFTER = new java.util.HashMap<>();
    private static int nextToken = 1;

    /**
     * 대사를 띄우고 다 읽은 뒤에 action. 상자로 못 띄우면(대사 없음 · 모드 없는 클라이언트 · 시험 봇) 아무것도 안 하고 false —
     * 그때 action 은 부른 쪽이 알아서(바로 하거나 예전처럼 잠시 뒤).
     */
    public static boolean showThen(ServerPlayer player, List<StoryChapter.Line> lines, List<String> looks, Runnable action) {
        if (lines.isEmpty() || !ServerPlayNetworking.canSend(player, Payload.TYPE)) {
            show(player, lines, looks);
            return false;
        }
        int token = nextToken++;
        AFTER.computeIfAbsent(player.getUUID(), id -> new ArrayList<>()).add(new After(token, action, System.currentTimeMillis() + AFTER_MS));
        ServerPlayNetworking.send(player, new Payload(lines, looks, List.of(), token));
        return true;
    }

    /**
     * 짧은 장면 — 그 엔티티의 눈으로 seconds 초 보고 돌아온 뒤에 action({@code client/CutsceneScreen}). 못 보내면(모드 없는 클라이언트 ·
     * 시험 봇) 아무것도 안 하고 false — 그때 action 은 부른 쪽이 바로.
     */
    public static boolean cutsceneThen(ServerPlayer player, int entity, int seconds, Runnable action) {
        if (!ServerPlayNetworking.canSend(player, Cutscene.TYPE)) {
            return false;
        }
        int token = nextToken++;
        AFTER.computeIfAbsent(player.getUUID(), id -> new ArrayList<>()).add(new After(token, action, System.currentTimeMillis() + AFTER_MS));
        ServerPlayNetworking.send(player, new Cutscene(entity, seconds, token));
        return true;
    }

    /** 장면을 보여 줄 수 있는 클라이언트인가(우리 모드가 있나 — 시험 봇은 아니다). */
    public static boolean canScene(ServerPlayer player) {
        return ServerPlayNetworking.canSend(player, StoryScene.Payload.TYPE);
    }

    /**
     * 장면({@link StoryScene} — 카메라 이동 · 어두워지기)을 보여 주고 끝난 뒤에 action. 못 보내면 아무것도 안 하고 false — 그때 action 은
     * 부른 쪽이 바로.
     */
    public static boolean sceneThen(ServerPlayer player, StoryScene.Scene scene, Runnable action) {
        if (!canScene(player)) {
            return false;
        }
        int token = nextToken++;
        AFTER.computeIfAbsent(player.getUUID(), id -> new ArrayList<>()).add(new After(token, action, System.currentTimeMillis() + AFTER_MS));
        ServerPlayNetworking.send(player, new StoryScene.Payload(scene, token));
        return true;
    }

    /** 다 읽은 뒤 할 일이 남았나 — 그동안은 판 밖이라고 스토리 모드를 끝내지 않는다. */
    public static boolean waiting(ServerPlayer player) {
        List<After> list = AFTER.get(player.getUUID());
        return list != null && !list.isEmpty();
    }

    /** 클라이언트: 그 묶음을 다 읽음. 서버 스레드. */
    public static void done(ServerPlayer player, int token) {
        List<After> list = AFTER.get(player.getUUID());
        if (list == null) {
            return;
        }
        for (After each : List.copyOf(list)) {
            if (each.token() == token) {
                list.remove(each);
                each.action().run();
            }
        }
    }

    /** 신호가 너무 늦은 것은 그냥 한다. */
    public static void tick() {
        long now = System.currentTimeMillis();
        for (List<After> list : List.copyOf(AFTER.values())) {
            for (After each : List.copyOf(list)) {
                if (now > each.deadline()) {
                    list.remove(each);
                    each.action().run();
                }
            }
        }
        AFTER.values().removeIf(List::isEmpty);
    }

    /** 시험용 — 상자를 띄워 두고 다 읽기를 기다리는 상태로 둔다(시험 봇은 상자를 못 받는다). {@link #forget} 으로 푼다. */
    public static void holdForTest(ServerPlayer player) {
        AFTER.computeIfAbsent(player.getUUID(), id -> new ArrayList<>())
                .add(new After(nextToken++, () -> {
                }, System.currentTimeMillis() + AFTER_MS));
    }

    /** 나감 — 할 일은 버린다(다시 들어오면 지금 단계 자리로 보내 준다). */
    public static void forget(ServerPlayer player) {
        AFTER.remove(player.getUUID());
    }

    /** looks = 줄마다 말하는 주민의 직업 id(상자 위 얼굴 — 10-31 사용자 "옆통수 살짝 보이게"), 해설 · 모르는 사람은 "". */
    public static void show(ServerPlayer player, List<StoryChapter.Line> lines, List<String> looks) {
        ask(player, lines, looks, List.of());
    }

    /**
     * 묻는 대사를 띄우고 그 묶음이 끝나면(골랐거나 고르지 않고 닫음) action — 고른 것은 {@link Answer} 가 먼저 온다. 상자로 못 띄우면 false
     * (그때 action 은 부른 쪽이 알아서).
     */
    public static boolean askThen(ServerPlayer player, List<StoryChapter.Line> lines, List<String> looks, List<String> options, Runnable action) {
        if (lines.isEmpty() || !ServerPlayNetworking.canSend(player, Payload.TYPE)) {
            return false;
        }
        int token = nextToken++;
        AFTER.computeIfAbsent(player.getUUID(), id -> new ArrayList<>()).add(new After(token, action, System.currentTimeMillis() + AFTER_MS));
        ServerPlayNetworking.send(player, new Payload(lines, looks, options, token));
        return true;
    }

    /** 마지막 줄 뒤에 고르는 단추(options, 비면 그냥 대사) — 고르면 클라이언트가 {@link Answer} 를 보낸다. */
    public static void ask(ServerPlayer player, List<StoryChapter.Line> lines, List<String> looks, List<String> options) {
        if (lines.isEmpty()) {
            return;
        }
        if (ServerPlayNetworking.canSend(player, Payload.TYPE)) {
            ServerPlayNetworking.send(player, new Payload(lines, looks, options, 0));
            return;
        }
        for (StoryChapter.Line line : lines) {
            player.sendSystemMessage(chat(line));
        }
    }

    /** 채팅에 남는 한 줄 — 해설(말하는 사람 없음)은 회색 기울임, 대사는 [이름] 금색 + 흰 글씨. 클라이언트 기록도 이걸 쓴다. */
    public static MutableComponent chat(StoryChapter.Line line) {
        if (line.speaker() == null || line.speaker().isEmpty()) {
            return Component.literal(line.text()).withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC);
        }
        if ("나".equals(line.speaker())) {
            // 혼잣말(11-27) — 상자에선 내 이름 · 내 얼굴, 채팅에선 하늘색 기울임
            return Component.literal("[나] ").withStyle(ChatFormatting.GRAY)
                    .append(Component.literal(line.text()).withStyle(ChatFormatting.AQUA, ChatFormatting.ITALIC));
        }
        return Component.literal("[" + line.speaker() + "] ").withStyle(ChatFormatting.GOLD)
                .append(Component.literal(line.text()).withStyle(ChatFormatting.WHITE));
    }

    /**
     * 서버 → 클라이언트: 이 대사들을 상자로. options = 마지막 줄 뒤 고르는 단추(없으면 빈 목록), token = 다 읽으면 {@link Done} 으로 돌려줄
     * 번호(0 = 없음).
     */
    public record Payload(List<StoryChapter.Line> lines, List<String> looks, List<String> options, int token) implements CustomPacketPayload {

        public static final Type<Payload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "story_dialog"));

        public static final StreamCodec<ByteBuf, Payload> CODEC = StreamCodec.of((buf, payload) -> payload.write(buf), Payload::read);

        private void write(ByteBuf buf) {
            ByteBufCodecs.VAR_INT.encode(buf, lines.size());
            for (StoryChapter.Line line : lines) {
                ByteBufCodecs.STRING_UTF8.encode(buf, line.speaker() == null ? "" : line.speaker());
                ByteBufCodecs.STRING_UTF8.encode(buf, line.text());
            }
            for (int i = 0; i < lines.size(); i++) {
                ByteBufCodecs.STRING_UTF8.encode(buf, i < looks.size() ? looks.get(i) : "");
            }
            ByteBufCodecs.VAR_INT.encode(buf, options.size());
            for (String option : options) {
                ByteBufCodecs.STRING_UTF8.encode(buf, option);
            }
            ByteBufCodecs.VAR_INT.encode(buf, token);
        }

        private static Payload read(ByteBuf buf) {
            int count = ByteBufCodecs.VAR_INT.decode(buf);
            List<StoryChapter.Line> lines = new ArrayList<>(Math.min(count, 64));
            for (int i = 0; i < count; i++) {
                lines.add(new StoryChapter.Line(ByteBufCodecs.STRING_UTF8.decode(buf), ByteBufCodecs.STRING_UTF8.decode(buf)));
            }
            List<String> looks = new ArrayList<>(lines.size());
            for (int i = 0; i < lines.size(); i++) {
                looks.add(ByteBufCodecs.STRING_UTF8.decode(buf));
            }
            int choices = ByteBufCodecs.VAR_INT.decode(buf);
            List<String> options = new ArrayList<>(Math.min(choices, 8));
            for (int i = 0; i < choices; i++) {
                options.add(ByteBufCodecs.STRING_UTF8.decode(buf));
            }
            return new Payload(lines, looks, options, ByteBufCodecs.VAR_INT.decode(buf));
        }

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** 서버 → 클라이언트: 짧은 장면 — entity(엔티티 번호)의 눈으로 seconds 초, 끝나면 {@link Done}(token). */
    public record Cutscene(int entity, int seconds, int token) implements CustomPacketPayload {

        public static final Type<Cutscene> TYPE = new Type<>(Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "story_cutscene"));

        public static final StreamCodec<ByteBuf, Cutscene> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Cutscene::entity, ByteBufCodecs.VAR_INT, Cutscene::seconds, ByteBufCodecs.VAR_INT, Cutscene::token,
                Cutscene::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** 클라이언트 → 서버: 그 묶음(token)을 다 읽음 — 넘겼거나 Esc · 안전 닫기. */
    public record Done(int token) implements CustomPacketPayload {

        public static final Type<Done> TYPE = new Type<>(Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "story_done"));

        public static final StreamCodec<ByteBuf, Done> CODEC = ByteBufCodecs.VAR_INT.map(Done::new, Done::token);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** 클라이언트 → 서버: 대사 상자에서 고른 단추(0 = 첫째). 서버는 지금 묻고 있는 것과 맞는지 본다({@link StoryManager#answer}). */
    public record Answer(int option) implements CustomPacketPayload {

        public static final Type<Answer> TYPE = new Type<>(Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "story_answer"));

        public static final StreamCodec<ByteBuf, Answer> CODEC = ByteBufCodecs.VAR_INT.map(Answer::new, Answer::option);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }
}
