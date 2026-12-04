package kr.servermod.story;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 시간 안에(6장 「별우물」 불을 끈 사이, 12-04) — 장 파일 단계 {@code "timer"}({@link StoryChapter.Timer}).
 * 대사를 다 읽은 때부터 센다(읽는 동안은 멈춤). 남은 초를 액션바에 보이고, 마지막 5초는 붉게 · 째깍 소리.
 * 다 지나면 {@link Result#FAIL} — StoryManager 가 fail 대사를 보이고 reset 자리로 되돌린다. 그 뒤 처음부터 다시 센다.
 */
public final class StoryTimer {

    public enum Result { NONE, TICK, FAIL }

    private static final class State {
        final int chapter;
        final int step;
        int left;

        State(int chapter, int step, int left) {
            this.chapter = chapter;
            this.step = step;
            this.left = left;
        }
    }

    private static final Map<UUID, State> STATES = new HashMap<>();

    private StoryTimer() {
    }

    /** 이 사람의 한 틱 — 그 단계에 timer 가 있을 때만 부른다. reading = 대사를 읽는 중(멈춤). */
    public static Result see(ServerPlayer player, int chapter, int step, StoryChapter.Timer timer, boolean reading) {
        int full = Math.max(1, timer.seconds()) * 20;
        State state = STATES.get(player.getUUID());
        if (state == null || state.chapter != chapter || state.step != step) {
            state = new State(chapter, step, full);
            STATES.put(player.getUUID(), state);
        }
        if (reading) {
            return Result.NONE;
        }
        state.left--;
        if (state.left <= 0) {
            state.left = full;
            player.sendOverlayMessage(Component.literal("시간이 다 됐습니다").withStyle(ChatFormatting.RED));
            return Result.FAIL;
        }
        if (state.left % 20 == 0 || state.left == full - 1) {
            int seconds = (state.left + 19) / 20;
            boolean hurry = seconds <= 5;
            player.sendOverlayMessage(Component.literal("남은 시간 " + seconds + "초")
                    .withStyle(hurry ? ChatFormatting.RED : ChatFormatting.GOLD, ChatFormatting.BOLD));
            if (hurry) {
                kr.servermod.gui.Sounds.toPlayer(player, SoundEvents.NOTE_BLOCK_HAT.value(), 0.8f, 1.4f);
            }
        }
        return Result.TICK;
    }

    /** 단계가 바뀌었거나 판을 나갔다. */
    public static void forget(UUID player) {
        STATES.remove(player);
    }

    /** 시험용 — 남은 틱(없으면 -1). */
    public static int leftForTest(UUID player) {
        State state = STATES.get(player);
        return state == null ? -1 : state.left;
    }

    public static void resetForTest() {
        STATES.clear();
    }
}
