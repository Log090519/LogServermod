package kr.servermod.story;

import io.netty.buffer.ByteBuf;
import kr.servermod.ServerMod;
import kr.servermod.gui.Sounds;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * 이야기 물건 창 — 서버 쪽(10-29 프롤로그). 모양은 클라이언트 {@code StoryBookScreen}.
 *
 * <ul>
 *   <li>{@link #MAP}: 미상의 지도 — 기호 12개. 풀린 단서만 뜻을 보낸다(안 풀린 건 모양 이름만 — 미리 알 수 없게)</li>
 *   <li>{@link #DIARY}: 젖은 일기장 — 한 장(10-29 사용자, 그림은 사용자 수정본 그대로)</li>
 * </ul>
 * 보기만 하는 창이라 누름을 받지 않는다.
 */
public final class StoryBook {

    public static final int MAP = 0;
    public static final int DIARY = 1;
    /** 2장 낯선 지도 — 3번 캠프를 치려고 그린 그림 한 장(11-24). */
    public static final int ATTACK = 2;

    private StoryBook() {
    }

    /** 창을 연다. 우리 모드가 없는 클라이언트면 안내만. */
    static boolean open(ServerPlayer player, int kind, StoryManager story) {
        if (!ServerPlayNetworking.canSend(player, Payload.TYPE)) {
            player.sendSystemMessage(Component.literal("서버 모드팩으로 접속해야 볼 수 있습니다.").withStyle(ChatFormatting.GRAY));
            return false;
        }
        Sounds.click(player);
        ServerPlayNetworking.send(player, payload(player, kind, story));
        return true;
    }

    /** 창에 보일 것 — 시험도 이걸 본다. */
    public static Payload payload(ServerPlayer player, int kind, StoryManager story) {
        List<Clue> clues = new ArrayList<>();
        if (kind == MAP) {
            Set<Integer> open = story.unlockedClues(player.getUUID());
            List<StoryManager.ClueText> all = story.clues();
            for (int i = 0; i < all.size(); i++) {
                boolean unlocked = open.contains(i + 1);
                clues.add(new Clue(all.get(i).shape(), unlocked ? all.get(i).meaning() : "", unlocked));
            }
        }
        return new Payload(kind, clues);
    }

    /** 단서 한 개 — meaning 은 풀렸을 때만. */
    public record Clue(String shape, String meaning, boolean unlocked) {
    }

    /** 서버 → 클라이언트: 이 창을 연다. */
    public record Payload(int kind, List<Clue> clues) implements CustomPacketPayload {

        public static final Type<Payload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "story_book"));

        public static final StreamCodec<ByteBuf, Payload> CODEC = StreamCodec.of((buf, payload) -> payload.write(buf), Payload::read);

        private void write(ByteBuf buf) {
            ByteBufCodecs.VAR_INT.encode(buf, kind);
            ByteBufCodecs.VAR_INT.encode(buf, clues.size());
            for (Clue clue : clues) {
                ByteBufCodecs.STRING_UTF8.encode(buf, clue.shape());
                ByteBufCodecs.STRING_UTF8.encode(buf, clue.meaning());
                ByteBufCodecs.BOOL.encode(buf, clue.unlocked());
            }
        }

        private static Payload read(ByteBuf buf) {
            int kind = ByteBufCodecs.VAR_INT.decode(buf);
            int count = ByteBufCodecs.VAR_INT.decode(buf);
            List<Clue> clues = new ArrayList<>(Math.min(count, 64));
            for (int i = 0; i < count; i++) {
                clues.add(new Clue(ByteBufCodecs.STRING_UTF8.decode(buf), ByteBufCodecs.STRING_UTF8.decode(buf), ByteBufCodecs.BOOL.decode(buf)));
            }
            return new Payload(kind, clues);
        }

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }
}
