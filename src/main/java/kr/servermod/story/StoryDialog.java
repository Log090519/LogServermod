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
 * 장 파일의 대사 묶음(단계 · 끝 · 창 여는 주민의 첫 말)을 한 번에 보낸다. 클라이언트는 받자마자 채팅 기록에도 넣는다(순서 그대로).
 * 우리 모드가 없는 클라이언트(시험 봇 포함)는 예전처럼 채팅 줄로.
 * 짧은 대답(say — "아직 모자라네" 등)은 상자로 띄우지 않고 채팅에 남긴다.
 */
public final class StoryDialog {

    private StoryDialog() {
    }

    /** looks = 줄마다 말하는 주민의 직업 id(상자 위 얼굴 — 10-31 사용자 "옆통수 살짝 보이게"), 해설 · 모르는 사람은 "". */
    public static void show(ServerPlayer player, List<StoryChapter.Line> lines, List<String> looks) {
        ask(player, lines, looks, List.of());
    }

    /** 마지막 줄 뒤에 고르는 단추(options, 비면 그냥 대사) — 고르면 클라이언트가 {@link Answer} 를 보낸다. */
    public static void ask(ServerPlayer player, List<StoryChapter.Line> lines, List<String> looks, List<String> options) {
        if (lines.isEmpty()) {
            return;
        }
        if (ServerPlayNetworking.canSend(player, Payload.TYPE)) {
            ServerPlayNetworking.send(player, new Payload(lines, looks, options));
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
        return Component.literal("[" + line.speaker() + "] ").withStyle(ChatFormatting.GOLD)
                .append(Component.literal(line.text()).withStyle(ChatFormatting.WHITE));
    }

    /** 서버 → 클라이언트: 이 대사들을 상자로. options = 마지막 줄 뒤 고르는 단추(없으면 빈 목록). */
    public record Payload(List<StoryChapter.Line> lines, List<String> looks, List<String> options) implements CustomPacketPayload {

        public Payload(List<StoryChapter.Line> lines, List<String> looks) {
            this(lines, looks, List.of());
        }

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
            return new Payload(lines, looks, options);
        }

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
