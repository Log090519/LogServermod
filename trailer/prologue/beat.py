"""
박자 트랙(11-01 사용자 "박자만" — "너무 빈다" 에 "음악 말고 비트를 더") — 노래 · 화음 없이 북만, 120 BPM.
컷이 바뀌는 순간마다 킥이 떨어진다. 기능 장면은 16분음표 리듬 두 가지(A · B)를 번갈아 — 킥 · 스네어 · 림 · 셰이커 · 하이햇 연타 · 808.
컷 시각은 build.py 의 표에서 읽는다 — 장면 길이를 바꾸면 `python build.py` 다음 `python beat.py`.
직접 합성한 소리라 저작권 걱정이 없다. 결과: assets/audio/beat.wav (44.1 kHz, 16비트, 모노).
"""

import array
import math
import pathlib
import random
import wave

import build

HERE = pathlib.Path(__file__).resolve().parent
SR = 44100
BEAT = 0.5  # 120 BPM
rng = random.Random(7)  # 늘 같은 소리


def noise(n):
    return [rng.uniform(-1.0, 1.0) for _ in range(n)]


def kick():
    n = int(0.38 * SR)
    out, phase = [], 0.0
    click = noise(int(0.004 * SR))
    for i in range(n):
        t = i / SR
        f = 46 + 90 * math.exp(-t * 28)
        phase += 2 * math.pi * f / SR
        s = math.sin(phase) * math.exp(-t * 8.5)
        if i < len(click):
            s += click[i] * 0.35 * (1 - i / len(click))
        out.append(s)
    return out


def clap():
    n = int(0.22 * SR)
    raw = noise(n)
    out, prev = [], 0.0
    for i in range(n):
        t = i / SR
        # 세 번 짧게 터지고 꼬리 — 손뼉 소리
        env = max(math.exp(-((t - d) if t >= d else 9) * 60) for d in (0.0, 0.011, 0.022))
        env = max(env, 0.55 * math.exp(-max(0.0, t - 0.022) * 18) if t >= 0.022 else 0.0)
        hp = raw[i] - prev  # 낮은 소리를 덜어 낸다
        prev = raw[i]
        tone = math.sin(2 * math.pi * 190 * t) * math.exp(-t * 35) * 0.25
        out.append((hp * 0.6 + raw[i] * 0.15) * env + tone)
    return out


def hat(length=0.045, decay=90):
    n = int(length * SR)
    raw = noise(n + 1)
    return [(raw[i + 1] - raw[i]) * 0.5 * math.exp(-(i / SR) * decay) for i in range(n)]


def impact():
    n = int(2.4 * SR)
    raw = noise(n + 1)
    out, phase, low = [], 0.0, 0.0
    for i in range(n):
        t = i / SR
        f = 42 + 40 * math.exp(-t * 10)
        phase += 2 * math.pi * f / SR
        boom = math.sin(phase) * math.exp(-t * 2.0)
        low += (raw[i] - low) * 0.05  # 낮게 우르릉
        crash = (raw[i + 1] - raw[i]) * 0.3 * math.exp(-t * 2.6)
        out.append(boom * 0.95 + low * 0.5 * math.exp(-t * 3.5) + crash)
    return out


def riser(length):
    n = int(length * SR)
    raw = noise(n + 1)
    out, prev = [], 0.0
    for i in range(n):
        p = i / n
        a = 0.02 + 0.6 * p  # 점점 밝게
        prev += (raw[i] - prev) * a
        out.append((raw[i] - prev) * (p ** 2) * 0.45)
    return out


def snare():
    n = int(0.2 * SR)
    raw = noise(n + 1)
    out = []
    for i in range(n):
        t = i / SR
        body = math.sin(2 * math.pi * (180 + 60 * math.exp(-t * 40)) * t) * math.exp(-t * 28) * 0.55
        rattle = (raw[i + 1] - raw[i] * 0.4) * math.exp(-t * 22) * 0.7
        out.append(body + rattle)
    return out


def rim():
    n = int(0.06 * SR)
    raw = noise(n)
    return [(math.sin(2 * math.pi * 1700 * i / SR) * 0.6 + raw[i] * 0.4) * math.exp(-(i / SR) * 70) for i in range(n)]


def shaker():
    n = int(0.07 * SR)
    raw = noise(n + 1)
    return [(raw[i + 1] - raw[i]) * 0.35 * min(1.0, (i / SR) / 0.012) * math.exp(-(i / SR) * 45) for i in range(n)]


def tom(f):
    n = int(0.3 * SR)
    out, ph = [], 0.0
    for i in range(n):
        t = i / SR
        ph += 2 * math.pi * f * (1 + 0.6 * math.exp(-t * 25)) / SR
        out.append(math.sin(ph) * math.exp(-t * 9))
    return out


def eight08():
    """808 — 길게 우는 킥(음악이 아니라 북의 꼬리)."""
    n = int(0.9 * SR)
    out, ph = [], 0.0
    for i in range(n):
        t = i / SR
        ph += 2 * math.pi * (44 + 70 * math.exp(-t * 30)) / SR
        out.append(math.tanh(math.sin(ph) * 1.6) * math.exp(-t * 3.2))
    return out


# 기능 장면 한 칸(2초 = 16분음표 16칸) 리듬 — 칸 번호
PATTERNS = [
    {"kick": [0, 6, 8], "snare": [4, 12], "ghost": [15], "rim": [3, 11], "open": [10]},
    {"kick": [0, 3, 8, 10], "snare": [4, 12], "ghost": [], "rim": [7], "open": [14], "roll": True},
]


def main():

    # build.py 표에서 컷 시각
    cuts, t = [], 0.0
    for _, _, dur, _ in build.INTRO:
        cuts.append(t)
        t += dur
    groove_from = t
    for _ in build.FEATURES:
        cuts.append(t)
        t += build.PANEL
    groove_to = t
    outro = []
    for _, _, dur, _ in build.OUTRO:
        outro.append(t)
        cuts.append(t)
        t += dur
    end = t
    total = end + build.END

    buf = array.array("f", [0.0]) * int(total * SR + SR)

    def put(at, sound, gain):
        start = int(round(at * SR))
        for i, s in enumerate(sound):
            j = start + i
            if j < len(buf):
                buf[j] += s * gain

    K, C, H, OH, BOOM = kick(), clap(), hat(), hat(0.16, 22), impact()

    # 시작: 자막마다(1초) 킥 — 쿵 · 쿵 · 쿵 · 쿵, 8분음표 하이햇, "Log Server." 에서 쾅
    brk = cuts[len(build.INTRO) - 1]  # 마지막 자막("뭐가 있냐면,") = 빌드업
    x = 0.0
    while x < brk - 1e-6:
        put(x, K, 0.95)
        put(x + BEAT, H, 0.35)
        x += BEAT * 2
    big = [c for c, (_, _, _, extra) in zip(cuts, build.INTRO) if extra == "big"]
    for c in big:
        put(c, BOOM, 0.45)

    # 빌드업(11-01 사용자 "그다음 자막을 음악으로 절묘하게"): 북을 멈추고 박수가 16분음표로 점점 세게 + 차오르는 바람,
    # 첫 기능 장면에서 쾅(드롭). 사이를 비우면 어색하다(11-01 사용자 "비우지 말고 채워") — 끝까지 채운다
    gap = 0.0
    hits = int(round((groove_from - brk - gap) / (BEAT / 4)))
    for i in range(hits):
        put(brk + i * BEAT / 4, C, 0.1 + 0.42 * i / max(1, hits - 1))
    put(brk, riser(groove_from - brk - gap), 1.1)
    put(groove_from, BOOM, 0.7)
    put(groove_from, OH, 0.4)

    # 기능 장면: 2초마다 A · B 리듬을 번갈아. 칸 0(컷)은 킥 + 808 꼬리, 16분음표 하이햇(8분음표에 강세), 셰이커 엇박,
    # B 는 끝에 하이햇 연타(32분음표). 마지막 장면 끝은 탐 필로 마무리 쪽에 넘긴다
    SN, RM, SH, E8 = snare(), rim(), shaker(), eight08()
    TOMS = [tom(196), tom(147), tom(110), tom(82)]
    step = BEAT / 4
    for i in range(len(build.FEATURES)):
        a = groove_from + i * build.PANEL
        pat = PATTERNS[i % 2]
        last = i == len(build.FEATURES) - 1
        for k in pat["kick"]:
            put(a + k * step, K, 0.92 if k == 0 else 0.75)
        put(a, E8, 0.42)
        put(a, BOOM, 0.1)
        for k in pat["snare"]:
            put(a + k * step, SN, 0.6)
            put(a + k * step, C, 0.25)
        for k in pat["ghost"]:
            put(a + k * step, SN, 0.18)
        for k in pat["rim"]:
            put(a + k * step, RM, 0.3)
        for k in pat["open"]:
            put(a + k * step, OH, 0.26)
        for k in range(16):
            if last and k >= 12:
                continue
            if pat.get("roll") and k >= 13:
                for r in range(2):
                    put(a + k * step + r * step / 2, H, 0.16 + 0.04 * r)
                continue
            put(a + k * step, H, 0.24 if k % 2 == 0 else 0.11)
        for k in (2, 6, 10, 14):
            put(a + k * step, SH, 0.3)
        if last:
            for n, t in enumerate(TOMS):
                put(a + (12 + n) * step, t, 0.55)

    # 끝 앞: 북 소리를 빼고 컷마다 킥 + 차오르는 바람 소리, 마지막 한 박은 16분음표 박수
    for c in outro:
        put(c, K, 0.9)
    put(groove_to, riser(end - groove_to), 1.0)
    roll = end - BEAT
    for i in range(4):
        put(roll + i * BEAT / 4, C, 0.25 + 0.12 * i)

    # 끝 화면: 쾅 하고 울림만
    put(end, K, 1.0)
    put(end, BOOM, 0.9)

    # 부드럽게 눌러 담기 · 끝 1.5초 줄이기
    peak = 0.0
    fade_from = int((total - 1.5) * SR)
    for i in range(len(buf)):
        s = math.tanh(buf[i] * 1.15)
        if i >= fade_from:
            s *= max(0.0, 1 - (i - fade_from) / (1.5 * SR))
        buf[i] = s
        peak = max(peak, abs(s))
    scale = 0.89 / peak if peak else 1.0

    out = HERE / "assets" / "audio"
    out.mkdir(parents=True, exist_ok=True)
    pcm = array.array("h", (int(max(-1.0, min(1.0, s * scale)) * 32767) for s in buf[: int(total * SR)]))
    with wave.open(str(out / "beat.wav"), "wb") as w:
        w.setnchannels(1)
        w.setsampwidth(2)
        w.setframerate(SR)
        w.writeframes(pcm.tobytes())
    print(f"beat.wav — {total:g}초, 컷 {len(cuts)}개, 기능 장면 {groove_from:g}~{groove_to:g}초")


if __name__ == "__main__":
    main()
