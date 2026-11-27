package kr.servermod.fishing;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * 낚시 판정(1.7.0, 11-22 사용자 "물고기가 감지되면 판정선을 가져와 2 - 3번 연속 정확을 띄워야 잡을 수 있게").
 *
 * <p>가로 막대에 <b>판정선</b>이 서 있고 물고기 표시가 막대 위를 왔다 갔다 한다. 표시가 판정선에 겹칠 때 누르면 "정확",
 * 조금 비껴가면 "좋음", 멀면 "놓침". <b>정확을 정해진 수만큼 연속으로</b> 띄우면 낚는다 — 좋음이나 놓침이 끼면 연속이 처음부터.
 * 놓침은 줄 하나를 잃고(줄이 다 끊기면 도망), 시간이 다 돼도 도망간다. 한 번 누를 때마다 판정선 자리가 바뀐다.
 *
 * <p>대어는 더 어렵다(사용자 "난이도도 더 어렵게") — 정확 3 ~ 4번, 더 빠르고 들쭉날쭉한 물고기, 좁은 판정, 움직이는 판정선, 줄 둘.
 *
 * <p>위치는 <b>시각(ms)만으로 정해지는 함수</b>라 서버 · 클라이언트가 같은 값을 얻는다(Math 가 아니라 StrictMath).
 * 클라이언트는 누른 시각만 보내고 판정은 서버가 그 시각으로 다시 한다 — "정확"이라고 우기는 신호는 통하지 않는다.
 *
 * @param required   낚으려면 연속으로 필요한 정확 수
 * @param lines      줄(놓침을 견디는 수)
 * @param speed      물고기 표시가 1초에 가는 거리(막대 길이 = 1)
 * @param perfect    정확 판정의 반폭(막대 길이 = 1)
 * @param good       좋음 판정의 반폭
 * @param wobble     물고기가 들쭉날쭉한 정도(0 이면 고르게) · wobbleHz 그 빠르기
 * @param drift      판정선이 흔들리는 폭(0 이면 서 있음) · driftHz 그 빠르기
 * @param timeoutMs  이 시간 안에 못 낚으면 도망
 * @param seed       판정선 자리 · 처음 위치를 정하는 씨앗
 */
public record FishingDuel(int required, int lines, float speed, float perfect, float good,
                          float wobble, float wobbleHz, float drift, float driftHz, int timeoutMs, long seed) {

    public static final StreamCodec<ByteBuf, FishingDuel> CODEC = StreamCodec.of(
            (buf, duel) -> {
                ByteBufCodecs.VAR_INT.encode(buf, duel.required);
                ByteBufCodecs.VAR_INT.encode(buf, duel.lines);
                buf.writeFloat(duel.speed);
                buf.writeFloat(duel.perfect);
                buf.writeFloat(duel.good);
                buf.writeFloat(duel.wobble);
                buf.writeFloat(duel.wobbleHz);
                buf.writeFloat(duel.drift);
                buf.writeFloat(duel.driftHz);
                ByteBufCodecs.VAR_INT.encode(buf, duel.timeoutMs);
                buf.writeLong(duel.seed);
            },
            buf -> new FishingDuel(ByteBufCodecs.VAR_INT.decode(buf), ByteBufCodecs.VAR_INT.decode(buf), buf.readFloat(),
                    buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(),
                    ByteBufCodecs.VAR_INT.decode(buf), buf.readLong()));

    public enum Judgment {
        PERFECT("정확"), GOOD("좋음"), MISS("놓침");

        public final String label;

        Judgment(String label) {
            this.label = label;
        }
    }

    /** 두 번 누름 사이 최소 간격 — 마구 눌러 맞히기를 막는다(그 사이 누름은 버린다). */
    public static final int MIN_GAP_MS = 120;

    /** 기본 판정 구역 배율 — 11-27 사용자 "기본 판정선도 아주살짝 넓히고"(정확 · 좋음 모두 1.1배, 흔함 정확 창 130 → 143ms). */
    public static final float BASE_WIDEN = 1.1f;
    private static final float W = BASE_WIDEN;

    /**
     * 물고기 등급마다 판정 — 정확 창(ms) = 2 × 반폭 ÷ 빠르기: 흔함 약 143 · 보통 106 · 귀함 85 · 대어 66 · 전설 53(11-27 1.1배 전엔 130 · 97 · 77 · 60 · 48).
     * 쓰레기 · 보물은 흔함과 같다(보물은 보통).
     */
    public static FishingDuel forTier(FishSpecies.Tier tier, long seed) {
        if (tier == null) {
            return new FishingDuel(2, 3, 1.0f, 0.065f * W, 0.16f * W, 0, 0, 0, 0, 20_000, seed);
        }
        return switch (tier) {
            case COMMON -> new FishingDuel(2, 3, 1.0f, 0.065f * W, 0.16f * W, 0, 0, 0, 0, 20_000, seed);
            case UNCOMMON -> new FishingDuel(2, 3, 1.2f, 0.058f * W, 0.15f * W, 0, 0, 0, 0, 20_000, seed);
            case RARE -> new FishingDuel(3, 3, 1.35f, 0.052f * W, 0.14f * W, 0.05f, 0.6f, 0, 0, 22_000, seed);
            case BIG -> new FishingDuel(3, 2, 1.5f, 0.045f * W, 0.12f * W, 0.10f, 0.7f, 0.10f, 0.35f, 25_000, seed);
            case LEGEND -> new FishingDuel(4, 2, 1.65f, 0.04f * W, 0.11f * W, 0.12f, 0.8f, 0.14f, 0.45f, 28_000, seed);
        };
    }

    /**
     * 판정 구역(정확 · 좋음)을 {@code scale} 배로 넓힌 판 — 낚싯대 특별 인챈트 「손맛」(1.7.0). 좋음은 정확보다 늘 넓게 같이 는다.
     * 1 이하면 그대로.
     */
    public FishingDuel widened(float scale) {
        if (scale <= 1.0f) {
            return this;
        }
        return new FishingDuel(required, lines, speed, perfect * scale, good * scale, wobble, wobbleHz, drift, driftHz,
                timeoutMs, seed);
    }

    /** 정확 창(ms) — 정확 구역을 물고기가 지나가는 시간(2 × 반폭 ÷ 빠르기). 시험 · 문서용. */
    public double perfectWindowMs() {
        return 2 * perfect / speed * 1000.0;
    }

    /** 보물(마법부여 책 등) — 보통과 같은 판정. */
    public static FishingDuel treasure(long seed) {
        return forTier(FishSpecies.Tier.UNCOMMON, seed);
    }

    // =========================
    // 위치
    // =========================

    /** 물고기 표시 위치(0 ~ 1) — 시각 ms. 막대 끝에서 튕겨 돌아온다. */
    public double fish(long ms) {
        double t = ms / 1000.0;
        double travel = start() + speed * t;
        if (wobble > 0) {
            // 고르게 가다 빨라졌다 느려졌다 — 뒤로 가지는 않게 폭을 줄였다
            double amp = Math.min(wobble, speed / (2 * StrictMath.PI * Math.max(0.01, wobbleHz)) * 0.9);
            travel += amp * StrictMath.sin(2 * StrictMath.PI * wobbleHz * t + hash(seed, 7) * 6.28);
        }
        return bounce(travel);
    }

    /** 판정선 위치(0 ~ 1) — 몇 번째 누름인지(round)와 시각. 누를 때마다 자리가 바뀐다. */
    public double line(int round, long ms) {
        double center = 0.18 + 0.64 * hash(seed, 100 + round);
        if (drift > 0) {
            double t = ms / 1000.0;
            center += drift * StrictMath.sin(2 * StrictMath.PI * driftHz * t + hash(seed, 300 + round) * 6.28);
        }
        return Math.max(0.08, Math.min(0.92, center));
    }

    /** round 번째 누름을 ms 에 했을 때의 판정. */
    public Judgment judge(int round, long ms) {
        double gap = Math.abs(fish(ms) - line(round, ms));
        if (gap <= perfect) {
            return Judgment.PERFECT;
        }
        return gap <= good ? Judgment.GOOD : Judgment.MISS;
    }

    /** 시험용 — from 이후 처음으로 정확이 나는 시각(없으면 -1). */
    public long nextPerfect(int round, long from) {
        for (long ms = from; ms < from + 10_000; ms += 2) {
            if (judge(round, ms) == Judgment.PERFECT) {
                return ms;
            }
        }
        return -1;
    }

    private double start() {
        return hash(seed, 1) * 2.0;
    }

    /** 0 → 1 → 0 … 막대 끝에서 튕긴다. */
    private static double bounce(double travel) {
        double m = travel - 2.0 * StrictMath.floor(travel / 2.0);
        return m <= 1.0 ? m : 2.0 - m;
    }

    /** seed · n 으로 0 ~ 1 사이 값(서버 · 클라이언트 같은 값). */
    static double hash(long seed, int n) {
        long z = seed + 0x9E3779B97F4A7C15L * (n + 1);
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        z = z ^ (z >>> 31);
        return (z >>> 11) / (double) (1L << 53);
    }

    // =========================
    // 진행 — 서버 · 클라이언트가 같은 규칙으로 센다
    // =========================

    /** 판 하나의 진행. 누를 때마다 {@link #press} — 결과는 낚음 · 도망 · 계속. */
    public static final class Progress {

        public enum State {
            PLAYING, CAUGHT, ESCAPED
        }

        private final FishingDuel duel;
        private int round;
        private int streak;
        private int lines;
        private long lastMs = -MIN_GAP_MS;
        private State state = State.PLAYING;
        private Judgment last;

        public Progress(FishingDuel duel) {
            this.duel = duel;
            this.lines = duel.lines();
        }

        /** ms 에 눌렀다 — 판정(너무 빨리 다시 누른 건 null, 버린다). */
        public Judgment press(long ms) {
            if (state != State.PLAYING || ms - lastMs < MIN_GAP_MS) {
                return null;
            }
            lastMs = ms;
            if (ms >= duel.timeoutMs()) {
                state = State.ESCAPED;
                return null;
            }
            Judgment judgment = duel.judge(round, ms);
            round++;
            last = judgment;
            switch (judgment) {
                case PERFECT -> {
                    streak++;
                    if (streak >= duel.required()) {
                        state = State.CAUGHT;
                    }
                }
                case GOOD -> streak = 0;
                case MISS -> {
                    streak = 0;
                    lines--;
                    if (lines <= 0) {
                        state = State.ESCAPED;
                    }
                }
            }
            return judgment;
        }

        /** 시간이 다 됐는지 보고 도망 처리. */
        public boolean timeout(long ms) {
            if (state == State.PLAYING && ms >= duel.timeoutMs()) {
                state = State.ESCAPED;
                return true;
            }
            return false;
        }

        /** 그만둠(창을 닫음 · 줄이 걷힘). */
        public void escape() {
            if (state == State.PLAYING) {
                state = State.ESCAPED;
            }
        }

        public int round() {
            return round;
        }

        public int streak() {
            return streak;
        }

        public int lines() {
            return lines;
        }

        public State state() {
            return state;
        }

        public Judgment last() {
            return last;
        }

        public long lastMs() {
            return lastMs;
        }

        public FishingDuel duel() {
            return duel;
        }
    }
}
