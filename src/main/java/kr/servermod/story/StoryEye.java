package kr.servermod.story;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/**
 * 얼음 속의 눈(4장 「끊어진 다리」, 12-03) — 장 파일 단계 {@code "eye"}({@link StoryChapter.Eye}). 땅속 얼음 굴 벽에 박힌 커다란 눈이
 * 감겼다 떠졌다 한다. 떠 있을 때 움직이면 「눈이 당신을 보았습니다」 — 굴 들머리로 돌아간다.
 *
 * <p>판 월드 · 장 · 단계마다 눈 하나. 그 단계의 사람이 굴(area 장소) 안에 있을 때만 깜박이고, 아무도 없으면 감긴 채 잊는다.
 * 감김 → (closedMin ~ closedMax 틱) → 숨소리(warn 틱) → 떠짐(openTicks 틱) → 감김. 떠진 뒤 {@link #GRACE} 틱은 멈출 틈이다.
 * 대사를 읽는 사람은 보지 않는다.
 */
public final class StoryEye {

    /** 떠진 뒤 멈출 틈(틱). */
    static final int GRACE = 8;
    /** 들켜서 굴 들머리로 돌아간 뒤 멈출 틈(틱) — 키를 떼기 전에 연속으로 들키지 않게. */
    static final int CAUGHT_GRACE = 20;
    /** 이만큼(칸) 넘게 움직이면 들킨다 — 제자리 고개 돌리기 · 숨쉬기 흔들림은 괜찮게. */
    static final double MOVE = 0.3;
    /** 아무도 안 보면 이만큼(틱) 뒤 감고 잊는다. */
    static final int IDLE = 40;

    public enum Phase { CLOSED, WARN, OPEN }

    private static final class Watch {
        final ServerLevel level;
        final StoryChapter.Eye eye;
        Phase phase = Phase.CLOSED;
        int timer;
        int idle;
        boolean seen;
        /** 떠진 동안 사람마다 멈춰 선 자리. */
        final Map<UUID, Vec3> anchor = new HashMap<>();
        /** 들켜서 돌아간 직후 남은 유예 틱 — 0보다 크면 안 본다. */
        final Map<UUID, Integer> immune = new HashMap<>();

        Watch(ServerLevel level, StoryChapter.Eye eye) {
            this.level = level;
            this.eye = eye;
        }
    }

    private static final Map<String, Watch> WATCHES = new HashMap<>();

    private StoryEye() {
    }

    private static String key(ServerLevel level, int chapter, int step) {
        return level.dimension().identifier() + "#" + chapter + "#" + step;
    }

    /**
     * 이 틱에 이 사람이 눈의 단계에 있다 — inside = 굴 안, reading = 대사를 읽는 중. 들켰으면 true(되돌려 보냄).
     * {@link StoryManager} 가 매 틱 그 단계의 사람마다 부른다.
     */
    public static boolean see(ServerPlayer player, ServerLevel level, int chapter, int step, StoryChapter.Eye eye, boolean inside,
                              boolean reading) {
        Watch w = WATCHES.computeIfAbsent(key(level, chapter, step), k -> {
            Watch fresh = new Watch(level, eye);
            fresh.timer = closedFor(level.getRandom(), eye);
            show(fresh, false);
            return fresh;
        });
        if (!inside) {
            w.anchor.remove(player.getUUID());
            w.immune.remove(player.getUUID());
            return false;
        }
        w.seen = true;
        int rest = w.immune.getOrDefault(player.getUUID(), 0);
        if (rest > 0) {
            if (rest <= 1) {
                w.immune.remove(player.getUUID());
            } else {
                w.immune.put(player.getUUID(), rest - 1);
            }
            w.anchor.put(player.getUUID(), player.position());
            return false;
        }
        if (w.phase != Phase.OPEN || reading || w.timer > w.eye.openTicks() - GRACE) {
            // 감겼거나 · 대사 중이거나 · 막 떠진 틈 — 지금 자리를 멈춘 자리로
            w.anchor.put(player.getUUID(), player.position());
            return false;
        }
        Vec3 still = w.anchor.computeIfAbsent(player.getUUID(), id -> player.position());
        if (still.distanceTo(player.position()) <= MOVE) {
            return false;
        }
        caught(player, w);
        return true;
    }

    /** 들켰다 — 눈부심 · 어둠, 굴 들머리로. */
    private static void caught(ServerPlayer player, Watch w) {
        ServerLevel level = w.level;
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ELDER_GUARDIAN_CURSE, SoundSource.HOSTILE, 1.0f, 0.6f);
        player.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 30, 0, false, false));
        player.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 80, 0, false, false));
        player.sendSystemMessage(Component.literal("눈이 당신을 보았습니다. 굴 들머리로 돌아갑니다.").withStyle(ChatFormatting.DARK_AQUA), true);
        StoryChapter.Warp reset = w.eye.reset();
        if (reset != null) {
            player.teleport(new TeleportTransition(level, new Vec3(reset.x(), reset.y(), reset.z()), Vec3.ZERO, reset.yaw(), 0F,
                    TeleportTransition.DO_NOTHING));
        }
        w.anchor.put(player.getUUID(), player.position());
        w.immune.put(player.getUUID(), CAUGHT_GRACE);
    }

    /** 매 틱 — 깜박임을 넘기고, 아무도 안 보는 눈은 감고 잊는다. */
    public static void tick() {
        Iterator<Watch> it = WATCHES.values().iterator();
        while (it.hasNext()) {
            Watch w = it.next();
            if (!w.seen) {
                if (++w.idle >= IDLE) {
                    show(w, false);
                    it.remove();
                }
                continue;
            }
            w.seen = false;
            w.idle = 0;
            if (--w.timer > 0) {
                continue;
            }
            switch (w.phase) {
                case CLOSED -> {
                    // 숨소리 — 곧 떠진다
                    w.phase = Phase.WARN;
                    w.timer = Math.max(1, w.eye.warnTicks());
                    sound(w, SoundEvents.WARDEN_HEARTBEAT, 1.6f, 0.7f);
                    sound(w, SoundEvents.WARDEN_HEARTBEAT, 1.6f, 0.7f);
                }
                case WARN -> {
                    w.phase = Phase.OPEN;
                    w.timer = Math.max(GRACE + 1, w.eye.openTicks());
                    w.anchor.clear();
                    show(w, true);
                    sound(w, SoundEvents.ELDER_GUARDIAN_CURSE, 0.5f, 0.5f);
                }
                case OPEN -> {
                    w.phase = Phase.CLOSED;
                    w.timer = closedFor(w.level.getRandom(), w.eye);
                    w.anchor.clear();
                    show(w, false);
                    sound(w, SoundEvents.AMETHYST_BLOCK_RESONATE, 1.2f, 0.5f);
                }
            }
        }
    }

    private static int closedFor(RandomSource random, StoryChapter.Eye eye) {
        int lo = Math.max(1, eye.closedMin());
        int hi = Math.max(lo, eye.closedMax());
        return lo + random.nextInt(hi - lo + 1);
    }

    /** 눈 블록을 떠진 · 감긴 모양으로. */
    private static void show(Watch w, boolean open) {
        for (StoryChapter.Cell cell : open ? w.eye.open() : w.eye.closed()) {
            if (w.level.isLoaded(cell.pos())) {
                w.level.setBlockAndUpdate(cell.pos(), StoryManager.propState(cell.block()));
            }
        }
    }

    /** 눈 자리에서 나는 소리 — 굴 안 어디서나 들리게 크게. */
    private static void sound(Watch w, net.minecraft.sounds.SoundEvent sound, float volume, float pitch) {
        StoryChapter.Cell middle = w.eye.open().isEmpty() ? null : w.eye.open().get(w.eye.open().size() / 2);
        if (middle != null) {
            w.level.playSound(null, middle.pos(), sound, SoundSource.HOSTILE, volume * 3f, pitch);
        }
    }

    /** 판이 닫혔다 — 그 판의 눈을 잊는다. */
    public static void forget(ServerLevel level) {
        WATCHES.values().removeIf(w -> w.level == level);
    }

    /** 시험용 — 지금 눈 모양(떠졌나). 그 눈이 없으면 null. */
    public static Phase phaseForTest(ServerLevel level, int chapter, int step) {
        Watch w = WATCHES.get(key(level, chapter, step));
        return w == null ? null : w.phase;
    }

    /** 시험용 — 남은 틱을 줄여 다음 모양으로 곧 넘어가게. */
    public static void hurryForTest(ServerLevel level, int chapter, int step) {
        Watch w = WATCHES.get(key(level, chapter, step));
        if (w != null) {
            w.timer = 1;
        }
    }

    /** 시험용 — 지금 모양의 남은 틱을 정한다(떠진 뒤 멈출 틈을 지나게). */
    public static void timerForTest(ServerLevel level, int chapter, int step, int ticks) {
        Watch w = WATCHES.get(key(level, chapter, step));
        if (w != null) {
            w.timer = ticks;
        }
    }

    /** 시험용 — 모두 잊는다. */
    public static void resetForTest() {
        WATCHES.clear();
    }
}
