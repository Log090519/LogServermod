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
 *   <li>{@link #DIARY}: 젖은 일기장 — 한 장(10-29 사용자, 그림은 사용자 수정본 그대로). 5장을 지나면 되살린 글 두 쪽이 붙는다</li>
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

    /** 일기장 빈칸이 다 채워지는 단서 — 11 「지워진 글씨」(5장 선장 금고의 마지막 장, 12-04). */
    public static final int DIARY_CLUE = 11;

    /**
     * 되살린 일기장(12-04 5장) — 쪽 번호 · 줄. 대괄호 안이 번져서 안 보이던 글(창에서 다른 색). 1쪽 = 그림의 다섯 단락,
     * 2쪽 = 선장 금고에서 나온 찢긴 아래쪽. 그림(diary.png)의 번진 칸 모양 · 3장 박사가 읽어 준 글과 맞춘다.
     */
    public static final List<String[]> RESTORED = List.of(
            new String[]{"1", "[12]월 [3]일. 북[극성]호 출항. 대원 1[3]명. 대장은 이번[에] 반드시 [별우물]에 닿[을] 거라 했다."},
            new String[]{"1", "사흘째 같[은] 별을 따[라간다]. 지도의 사각 별이 정[말 그] 별일까?"},
            new String[]{"1", "얼[음]이 배를 조여 온다. 선장이 [중얼거]렸다. '[별지기]의 경고를 [들]었어야 했어.'"},
            new String[]{"1", "밤마다 [남]쪽에서 불[빛이] 보인다. 우리 [말]고도 누가 이 길을 쫓[고] 있다."},
            new String[]{"1", "지도를 [별지기]에게 맡겨야 한다. 이 지[도가 그]들 손에 들어가면 [별우물의]"},
            new String[]{"2", "불이 꺼진다. 그러면 얼음 밑에서 잠든 것이 깬다고, 별지기가 말했다."},
            new String[]{"2", "오늘 밤 선장이 혼자 떠났다. 셋째 고리를 품에 넣고, 지도는 두고 갔다."},
            new String[]{"2", "'다리 건너에서 선발대를 만나 고리 셋을 모으겠다. 내가 돌아오지 않으면 지도를 별지기에게 전해라. 까마귀에게만은 안 된다.'"},
            new String[]{"2", "열이틀째 밤. 선장은 돌아오지 않는다. 얼음이 선창까지 올라왔다."},
            new String[]{"2", "나는 배에 남는다. 지도와 이 일기를 선장실 상자에 넣고, 마지막 장은 금고에 둔다. 한데 두면 한꺼번에 빼앗긴다."},
            new String[]{"2", "떠나는 별지기가 한 말이 자꾸 떠오른다. 불 꺼뜨리지 말게."});

    /** 창에 보일 것 — 시험도 이걸 본다. 일기장은 단서 11 이 풀렸으면 되살린 글을 clues 에 실어 보낸다(shape = 줄, meaning = 쪽). */
    public static Payload payload(ServerPlayer player, int kind, StoryManager story) {
        List<Clue> clues = new ArrayList<>();
        if (kind == DIARY && story.unlockedClues(player.getUUID()).contains(DIARY_CLUE)) {
            for (String[] line : RESTORED) {
                clues.add(new Clue(line[1], line[0], true));
            }
        }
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
