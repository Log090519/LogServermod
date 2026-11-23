"""새 어류 14종 그림(1.7.0 낚시 개편, 11-22 사용자 "어류 자체를 모드 안에서 추가, 디자인 등 전부").

    python tools/fish/draw.py            # 그림 → tools/fish/textures, 모아 보기 → tools/fish/preview.png
    python tools/fish/draw.py --install  # 그림을 src/main/resources/assets/log_servermod/textures/item 로 복사

바닐라 물고기(대구 · 연어)처럼 머리가 왼쪽 아래, 꼬리가 오른쪽 위인 대각선 그림이다.
몸은 대각선 축(머리 → 꼬리)을 따라 두께를 정해 채우고(등은 왼쪽 위, 배는 오른쪽 아래), 무늬 · 지느러미 · 눈은 물고기마다 덧그린다.
"""
import math
import pathlib
import shutil
import sys

from PIL import Image

HERE = pathlib.Path(__file__).resolve().parent
ROOT = HERE.parents[1]
OUT = HERE / 'textures'
ASSET = ROOT / 'src/main/resources/assets/log_servermod/textures/item'


def hexc(s, a=255):
    s = s.lstrip('#')
    return (int(s[0:2], 16), int(s[2:4], 16), int(s[4:6], 16), a)


def mix(a, b, t):
    return tuple(int(round(a[i] + (b[i] - a[i]) * t)) for i in range(3)) + (255,)


def dark(c, k):
    return mix(c, (0, 0, 0, 255), k)


def light(c, k):
    return mix(c, (255, 255, 255, 255), k)


class Fish:
    """한 마리. 축 좌표 u(머리 0 → 꼬리 쪽), v(- 등 / + 배)."""

    def __init__(self, head=(2.5, 13.5), tail=(12.0, 4.0)):
        self.im = Image.new('RGBA', (16, 16), (0, 0, 0, 0))
        self.px = self.im.load()
        self.hx, self.hy = head
        dx, dy = tail[0] - head[0], tail[1] - head[1]
        self.L = math.hypot(dx, dy)
        self.d = (dx / self.L, dy / self.L)
        # 등 쪽(왼쪽 위)이 -v
        self.n = (-self.d[1], self.d[0])
        if self.n[0] + self.n[1] < 0:
            self.n = (-self.n[0], -self.n[1])

    def uv(self, x, y):
        px, py = x + 0.5 - self.hx, y + 0.5 - self.hy
        return px * self.d[0] + py * self.d[1], px * self.n[0] + py * self.n[1]

    def each(self):
        for y in range(16):
            for x in range(16):
                u, v = self.uv(x, y)
                yield x, y, u / self.L, v

    def body(self, back, belly, fill):
        """back(t) · belly(t): 축 비율 t(0~1)에서 등 · 배 두께. fill(x, y, t, v, side) → 색(없으면 None)."""
        for x, y, t, v in self.each():
            if 0 <= t <= 1:
                tb, tl = back(t), belly(t)
                if -tb <= v <= tl:
                    side = v / tb if v < 0 else (v / tl if tl > 0 else 0)
                    c = fill(x, y, t, v, side)
                    if c:
                        self.px[x, y] = c

    def put(self, x, y, c):
        if 0 <= x < 16 and 0 <= y < 16 and c:
            self.px[x, y] = c

    def get(self, x, y):
        if 0 <= x < 16 and 0 <= y < 16:
            return self.px[x, y]
        return (0, 0, 0, 0)

    def filled(self, x, y):
        return self.get(x, y)[3] > 0

    def shade_edges(self, k=0.28):
        """바깥 둘레를 조금 어둡게 — 바닐라처럼 검은 테두리 없이 덩어리가 읽히게."""
        edge = []
        for y in range(16):
            for x in range(16):
                if self.filled(x, y) and any(not self.filled(x + a, y + b) for a, b in ((1, 0), (-1, 0), (0, 1), (0, -1))):
                    edge.append((x, y))
        for x, y in edge:
            self.px[x, y] = dark(self.px[x, y], k)

    def save(self, name):
        OUT.mkdir(exist_ok=True)
        self.im.save(OUT / (name + '.png'))
        return self.im


def band(side, back_c, mid_c, belly_c):
    """등 → 옆 → 배 세 색 사이를 side(-1 ~ 1)로."""
    if side < 0:
        return mix(mid_c, back_c, min(1.0, -side * 1.15))
    return mix(mid_c, belly_c, min(1.0, side * 1.1))


def eye(f, x, y, white=None, pupil=(16, 16, 20, 255)):
    if white:
        f.put(x, y, white)
        f.put(x, y + 1, pupil)
    else:
        f.put(x, y, pupil)


# =========================
# 일반 어류 9
# =========================

def crucian():
    """붕어 — 올리브 등, 금빛 배, 통통한 몸, 비늘 무늬."""
    f = Fish(head=(2.6, 13.4), tail=(11.2, 4.8))
    back, mid, belly = hexc('4d5a2c'), hexc('8b8a45'), hexc('e2c878')

    def fill(x, y, t, v, s):
        c = band(s, back, mid, belly)
        if (x + y * 2) % 4 == 0 and -0.6 < s < 0.6:
            c = light(c, 0.18)   # 비늘 반짝임
        return c

    f.body(lambda t: 3.1 * math.sin(math.pi * min(1, t * 1.05)) ** 0.7 + 0.6,
           lambda t: 3.0 * math.sin(math.pi * min(1, t * 1.05)) ** 0.8 + 0.4, fill)
    tail(f, hexc('6b6a34'), hexc('9a9050'), spread=2)
    dorsal(f, 0.35, 0.75, hexc('5a6430'), h=1)
    f.shade_edges()
    eye(f, 3, 11)
    f.put(2, 12, hexc('6a5a30'))
    return f


def mackerel():
    """고등어 — 청록 등의 검은 물결무늬, 은빛 배, 날씬한 몸."""
    f = Fish(head=(2.2, 13.8), tail=(12.0, 4.0))
    back, mid, belly = hexc('245a6c'), hexc('5f97a6'), hexc('e6eef2')

    def fill(x, y, t, v, s):
        c = band(s, back, mid, belly)
        if s < -0.15 and (int(t * 18) + (1 if s < -0.6 else 0)) % 2 == 0:
            c = hexc('14303a')   # 물결 줄무늬
        if 0.05 < s < 0.35:
            c = light(c, 0.25)   # 옆줄 빛
        return c

    f.body(lambda t: 2.2 * math.sin(math.pi * min(1, t * 1.1)) ** 0.6 + 0.3,
           lambda t: 1.9 * math.sin(math.pi * min(1, t * 1.1)) ** 0.7 + 0.3, fill)
    tail(f, hexc('2c5664'), hexc('5e8794'), spread=3, fork=True)
    f.shade_edges(0.22)
    # 꼬리 앞 작은 지느러미(토막 지느러미)
    f.put(10, 7, hexc('d8c860'))
    f.put(11, 8, hexc('d8c860'))
    eye(f, 3, 12, white=hexc('e8eef0'))
    return f


def smelt():
    """빙어 — 작고 투명한 몸, 은빛 옆줄(겨울 물고기)."""
    f = Fish(head=(3.6, 12.4), tail=(11.0, 5.0))
    back, mid, belly = hexc('8fb4c2'), hexc('c4dde6'), hexc('eef7fa')

    def fill(x, y, t, v, s):
        c = band(s, back, mid, belly)
        if -0.2 < s < 0.25:
            c = hexc('dfeef6') if (x + y) % 2 else hexc('a9c9d8')   # 은빛 옆줄
        return c

    f.body(lambda t: 1.6 * math.sin(math.pi * min(1, t * 1.08)) ** 0.6 + 0.3,
           lambda t: 1.5 * math.sin(math.pi * min(1, t * 1.08)) ** 0.7 + 0.3, fill)
    tail(f, hexc('9ec1cf'), hexc('cfe6ee'), spread=2, fork=True)
    f.shade_edges(0.2)
    eye(f, 4, 11)
    return f


def trout():
    """송어(무지개송어) — 올리브 등의 검은 점, 분홍 옆줄, 은빛 배."""
    f = Fish(head=(2.3, 13.7), tail=(11.8, 4.2))
    back, mid, belly = hexc('56653a'), hexc('a3a86e'), hexc('eef0e2')

    def fill(x, y, t, v, s):
        c = band(s, back, mid, belly)
        if -0.15 < s < 0.45:
            c = mix(c, hexc('e2788a'), 0.75)   # 무지개 띠
        if s < 0 and (x * 7 + y * 3) % 5 == 0:
            c = hexc('2a2a1c')                  # 점
        return c

    f.body(lambda t: 2.4 * math.sin(math.pi * min(1, t * 1.08)) ** 0.6 + 0.4,
           lambda t: 2.3 * math.sin(math.pi * min(1, t * 1.08)) ** 0.7 + 0.3, fill)
    tail(f, hexc('5f6a40'), hexc('9aa070'), spread=2)
    dorsal(f, 0.4, 0.62, hexc('4a5530'), h=1)
    f.shade_edges(0.24)
    eye(f, 3, 12, white=hexc('f0e8d0'))
    return f


def sea_bream():
    """참돔 — 분홍빛 붉은 몸, 파란 점, 높은 등지느러미."""
    f = Fish(head=(2.7, 13.3), tail=(11.4, 4.6))
    back, mid, belly = hexc('b33a48'), hexc('e2707a'), hexc('f7d2cf')

    def fill(x, y, t, v, s):
        c = band(s, back, mid, belly)
        if -0.75 < s < -0.05 and (x * 5 + y * 3) % 7 == 0:
            c = hexc('7cd0f0')   # 파란 점
        return c

    f.body(lambda t: 3.3 * math.sin(math.pi * min(1, t * 1.04)) ** 0.65 + 0.5,
           lambda t: 2.9 * math.sin(math.pi * min(1, t * 1.04)) ** 0.8 + 0.4, fill)
    tail(f, hexc('b8404c'), hexc('e88a90'), spread=2, fork=True)
    dorsal(f, 0.22, 0.8, hexc('c8505a'), h=1)
    f.shade_edges(0.24)
    eye(f, 3, 11, white=hexc('f8e0d0'))
    return f


def mandarin():
    """쏘가리 — 노르스름한 바탕에 짙은 표범 무늬, 큰 입, 가시 등지느러미."""
    f = Fish(head=(2.3, 13.7), tail=(11.6, 4.4))
    back, mid, belly = hexc('7a6a30'), hexc('c8a850'), hexc('ecdca0')

    def fill(x, y, t, v, s):
        c = band(s, back, mid, belly)
        h = (x * 13 + y * 7) % 9
        if s < 0.55 and h in (0, 1) and t > 0.12:
            c = hexc('3a2e18')   # 표범 무늬
        return c

    f.body(lambda t: 2.7 * math.sin(math.pi * min(1, t * 1.05)) ** 0.6 + 0.5,
           lambda t: 2.5 * math.sin(math.pi * min(1, t * 1.05)) ** 0.7 + 0.4, fill)
    tail(f, hexc('6a5a28'), hexc('b0944a'), spread=2)
    dorsal(f, 0.18, 0.78, hexc('5a4a20'), h=2, spiky=True)
    f.shade_edges(0.26)
    eye(f, 3, 11, white=hexc('f0d070'))
    f.put(2, 13, hexc('3a2e18'))   # 큰 입
    return f


def hairtail():
    """갈치 — 길고 얇은 은빛 띠, 꼬리지느러미 없이 뾰족, 날카로운 이."""
    f = Fish(head=(1.6, 14.4), tail=(14.6, 1.4))
    back, mid, belly = hexc('8ea2b4'), hexc('dbe6ee'), hexc('f6fbff')

    def fill(x, y, t, v, s):
        c = band(s, back, mid, belly)
        if (x + y) % 3 == 0 and -0.3 < s < 0.3:
            c = hexc('ffffff')   # 은빛
        return c

    f.body(lambda t: 1.25 * (1 - t) ** 0.8 + 0.25, lambda t: 1.15 * (1 - t) ** 0.9 + 0.2, fill)
    f.shade_edges(0.2)
    # 등지느러미 — 투명한 노란 줄
    for i in range(4, 12):
        x, y = i, 14 - i - 2
        if not f.filled(x, y) and f.filled(x + 1, y + 1):
            f.put(x, y, hexc('d8d0a0'))
    eye(f, 2, 12, white=hexc('ffffff'))
    f.put(1, 14, hexc('f0f0f0'))   # 이빨
    return f


def eel():
    """뱀장어 — 물결치듯 긴 몸, 짙은 올리브 등과 누런 배."""
    f = Fish(head=(1.8, 13.6), tail=(14.4, 2.0))
    back, mid, belly = hexc('2e3a1e'), hexc('5d6a34'), hexc('c8b874')
    im = f.im
    px = f.px
    for x, y, t, v in f.each():
        if 0 <= t <= 1:
            wave = 1.0 * math.sin(t * math.pi * 2.0)
            vv = v - wave
            th = 1.45 + 0.45 * (1 - t) - 0.5 * t
            if -th <= vv <= th:
                s = vv / th
                px[x, y] = band(s, back, mid, belly)
    f.shade_edges(0.2)
    # 지느러미 테 — 꼬리 쪽 가장자리
    for x, y in ((13, 2), (14, 3), (12, 4)):
        if f.filled(x, y):
            f.put(x, y, hexc('7a7a40'))
    eye(f, 2, 12, white=hexc('e8d890'))
    return f


def monkfish():
    """아귀 — 넓적한 머리, 이빨 가득한 큰 입, 머리 위 미끼 더듬이."""
    f = Fish(head=(3.0, 13.0), tail=(12.2, 3.8))
    back, mid, belly = hexc('5a4028'), hexc('8a6a44'), hexc('c4a47a')

    def fill(x, y, t, v, s):
        c = band(s, back, mid, belly)
        if (x * 11 + y * 5) % 6 == 0:
            c = dark(c, 0.3)   # 얼룩
        return c

    f.body(lambda t: 3.6 * (1 - t) ** 0.7 + 0.5, lambda t: 3.4 * (1 - t) ** 0.7 + 0.5, fill)
    tail(f, hexc('5a4028'), hexc('8a6a44'), spread=1)
    f.shade_edges(0.26)
    # 입 — 이빨
    for x, y in ((1, 12), (2, 13), (3, 14), (4, 15)):
        f.put(x, y, hexc('2a1810'))
    for x, y in ((1, 11), (2, 12), (3, 13)):
        f.put(x, y, hexc('f2eee0'))
    eye(f, 4, 10, white=hexc('e0d8a0'))
    # 더듬이 · 빛나는 미끼
    for x, y in ((4, 8), (3, 7), (2, 6)):
        f.put(x, y, hexc('6a5030'))
    f.put(1, 5, hexc('fff2a0'))
    f.put(2, 5, hexc('f0d060'))
    f.put(1, 6, hexc('f0d060'))
    return f


# =========================
# 대어 5 — 틀을 꽉 채운다
# =========================

def giant_catfish():
    """왕메기 — 짙은 회녹색 큰 몸, 넓은 머리, 긴 수염 네 가닥, 밝은 배."""
    f = Fish(head=(2.4, 13.6), tail=(13.6, 2.4))
    back, mid, belly = hexc('283026'), hexc('5f6a58'), hexc('cfd2bc')

    def fill(x, y, t, v, s):
        c = band(s, back, mid, belly)
        if (x * 3 + y * 5) % 11 == 0 and s < 0.0:
            c = dark(c, 0.3)
        return c

    f.body(lambda t: 3.2 * (1 - t) ** 0.5 + 0.7, lambda t: 3.3 * (1 - t) ** 0.55 + 0.6, fill)
    tail(f, hexc('2e352c'), hexc('667060'), spread=2)
    f.shade_edges(0.22)
    # 입 — 넓게
    for x, y in ((1, 12), (2, 13), (3, 14)):
        f.put(x, y, hexc('1c1e18'))
    # 수염 — 위 둘은 위로 길게, 아래 둘은 아래로
    for x, y in ((1, 11), (0, 10), (0, 9), (2, 11)):
        f.put(x, y, hexc('d8d4b0') if (x, y) == (0, 9) else hexc('3a3a30'))
    for x, y in ((3, 15), (4, 15), (2, 15)):
        f.put(x, y, hexc('3a3a30'))
    f.put(5, 15, hexc('d8d4b0'))
    eye(f, 4, 11, white=hexc('e8e4c0'))
    return f


def sturgeon():
    """철갑상어 — 회청색 몸, 등 · 옆의 뼈 비늘 줄, 뾰족한 주둥이, 위로 긴 꼬리."""
    f = Fish(head=(1.6, 14.4), tail=(12.2, 3.8))
    back, mid, belly = hexc('3e4c5a'), hexc('7a8a96'), hexc('d8dcd8')

    def fill(x, y, t, v, s):
        c = band(s, back, mid, belly)
        if s < -0.55 and (x + y) % 2 == 0:
            c = hexc('ece6d2')   # 등 뼈 비늘
        if abs(s - 0.05) < 0.25 and (x + y) % 2 == 1:
            c = hexc('d4d6cc')   # 옆 뼈 비늘
        return c

    f.body(lambda t: 2.8 * math.sin(math.pi * min(1, 0.12 + t * 0.88)) ** 0.5 + 0.3,
           lambda t: 2.6 * math.sin(math.pi * min(1, 0.12 + t * 0.88)) ** 0.6 + 0.3, fill)
    # 위로 긴 꼬리(상어처럼) — 갈라진 꼬리에 위 갈래만 한 칸 더
    tail(f, hexc('3a4654'), hexc('6a7a88'), spread=2, fork=True)
    for x, y in ((14, 1), (15, 0)):
        f.put(x, y, hexc('6a7a88'))
    f.shade_edges(0.22)
    f.put(0, 15, hexc('5a6a78'))   # 주둥이 끝
    f.put(1, 15, hexc('3e4c5a'))
    eye(f, 3, 12, white=hexc('e0e0d0'))
    return f


def bluefin():
    """참다랑어 — 짙은 남색 등, 은빛 배, 노란 토막 지느러미, 굵은 어뢰 몸."""
    f = Fish(head=(1.8, 14.2), tail=(13.0, 3.0))
    back, mid, belly = hexc('152450'), hexc('4a6a9a'), hexc('e4eaf0')

    def fill(x, y, t, v, s):
        c = band(s, back, mid, belly)
        if 0.0 < s < 0.3:
            c = light(c, 0.2)
        return c

    f.body(lambda t: 3.5 * math.sin(math.pi * min(1, t * 1.02)) ** 0.55 + 0.5,
           lambda t: 3.3 * math.sin(math.pi * min(1, t * 1.02)) ** 0.65 + 0.4, fill)
    tail(f, hexc('1a2a58'), hexc('3a5288'), spread=3, fork=True)
    f.shade_edges(0.22)
    for x, y in ((10, 4), (11, 5), (11, 8), (12, 7)):
        if f.filled(x, y):
            f.put(x, y, hexc('f2c430'))   # 노란 토막 지느러미
    eye(f, 3, 12, white=hexc('f0f0f0'))
    return f


def marlin():
    """청새치 — 파란 몸의 세로 줄, 긴 창 주둥이, 돛 같은 높은 등지느러미."""
    f = Fish(head=(3.6, 12.4), tail=(13.2, 2.8))
    back, mid, belly = hexc('17346c'), hexc('4a7ac0'), hexc('e4ecf4')

    def fill(x, y, t, v, s):
        c = band(s, back, mid, belly)
        if s < 0.35 and int(t * 11) % 2 == 0 and t > 0.15:
            c = mix(c, hexc('9fd0ff'), 0.5)   # 세로 줄
        return c

    f.body(lambda t: 2.3 * math.sin(math.pi * min(1, t * 1.03)) ** 0.55 + 0.4,
           lambda t: 2.1 * math.sin(math.pi * min(1, t * 1.03)) ** 0.65 + 0.3, fill)
    tail(f, hexc('17306a'), hexc('3c6ab0'), spread=3, fork=True)
    # 돛 — 머리 뒤에서 높게 솟아 꼬리 쪽으로 낮아진다(등 쪽, 줄마다 밝기를 바꿔 지느러미 살처럼)
    for x, y, t, v in f.each():
        if 0.06 <= t <= 0.52 and not f.filled(x, y):
            top = 2.4 + 3.6 * (1 - (t - 0.06) / 0.46) ** 0.8
            if -top <= v < 0:
                f.put(x, y, hexc('3f7fe0') if int(t * 20) % 2 else hexc('2a5cb0'))
    f.shade_edges(0.2)
    # 창 주둥이
    for x, y in ((2, 13), (1, 14), (0, 15)):
        f.put(x, y, hexc('263a5c'))
    eye(f, 4, 11, white=hexc('f0f0f0'))
    return f


def golden_carp():
    """황금 잉어 — 금빛 몸, 주황 지느러미, 수염, 반짝임."""
    f = Fish(head=(2.2, 13.8), tail=(12.4, 3.6))
    back, mid, belly = hexc('c87a10'), hexc('f2b632'), hexc('fff0a8')

    def fill(x, y, t, v, s):
        c = band(s, back, mid, belly)
        if (x * 2 + y) % 4 == 0 and -0.7 < s < 0.7:
            c = light(c, 0.35)   # 금 비늘
        return c

    f.body(lambda t: 3.3 * math.sin(math.pi * min(1, t * 1.04)) ** 0.6 + 0.5,
           lambda t: 3.1 * math.sin(math.pi * min(1, t * 1.04)) ** 0.75 + 0.4, fill)
    tail(f, hexc('e0641a'), hexc('ffa040'), spread=3, fork=True)
    dorsal(f, 0.3, 0.75, hexc('e8701c'), h=1)
    f.shade_edges(0.18)
    for x, y in ((1, 12), (0, 12)):
        f.put(x, y, hexc('c07018'))   # 수염
    eye(f, 3, 12, white=hexc('fff8e0'))
    # 반짝
    for x, y in ((6, 7), (9, 6)):
        if f.filled(x, y):
            f.put(x, y, hexc('ffffff'))
    return f


# =========================
# 지느러미 · 꼬리
# =========================

def tail(f, dark_c, light_c, spread=2, fork=False):
    """몸 끝(축 t=1) 바로 뒤에 꼬리 — 축에 수직으로 벌어진다. 몸에 붙은 쪽은 짙고 끝으로 갈수록 밝다."""
    ex, ey = f.hx + f.d[0] * f.L, f.hy + f.d[1] * f.L
    for x, y in [(x, y) for y in range(16) for x in range(16)]:
        if f.filled(x, y):
            continue
        px, py = x + 0.5 - ex, y + 0.5 - ey
        u = px * f.d[0] + py * f.d[1]
        v = px * f.n[0] + py * f.n[1]
        if -0.8 <= u <= 2.6:
            w = 0.8 + (u + 0.8) / 3.4 * spread
            if abs(v) <= w:
                if fork and u > 1.2 and abs(v) < (u - 1.2) * 1.0:
                    continue
                k = min(1.0, max(0.0, (u + 0.8) / 3.4))
                f.put(x, y, mix(dark_c, light_c, k))


def dorsal(f, t0, t1, c, h=1, spiky=False):
    """등지느러미 — 등 위(-v 쪽)에 한두 줄."""
    for y in range(16):
        for x in range(16):
            if f.filled(x, y):
                continue
            # 등 쪽으로 한 칸 아래(축 기준)가 몸인 자리
            for k in range(1, h + 1):
                bx, by = x + round(f.n[0] * k * 1.414), y + round(f.n[1] * k * 1.414)
                if f.filled(bx, by):
                    u, v = f.uv(x, y)
                    t = u / f.L
                    if t0 <= t <= t1 and v < 0:
                        if spiky and (x + y) % 2 == 1 and k > 1:
                            break
                        f.put(x, y, c if k == 1 else light(c, 0.15))
                    break


FISH = [
    ('crucian_carp', crucian), ('mackerel', mackerel), ('smelt', smelt), ('rainbow_trout', trout),
    ('red_sea_bream', sea_bream), ('mandarin_fish', mandarin), ('hairtail', hairtail), ('eel', eel),
    ('monkfish', monkfish),
    ('giant_catfish', giant_catfish), ('sturgeon', sturgeon), ('bluefin_tuna', bluefin), ('marlin', marlin),
    ('golden_carp', golden_carp),
]


def main():
    ims = [(name, fn().save(name)) for name, fn in FISH]
    scale = 10
    cell = 16 * scale
    cols = 7
    rows = (len(ims) + cols - 1) // cols
    sheet = Image.new('RGBA', (cols * (cell + 8) + 8, rows * (cell + 8) + 8), (54, 58, 66, 255))
    for i, (name, im) in enumerate(ims):
        x, y = 8 + (i % cols) * (cell + 8), 8 + (i // cols) * (cell + 8)
        big = im.resize((cell, cell), Image.NEAREST)
        sheet.paste(big, (x, y), big)
    sheet.save(HERE / 'preview.png')
    if '--install' in sys.argv:
        for name, _ in ims:
            shutil.copy(OUT / (name + '.png'), ASSET / (name + '.png'))
        print('설치', len(ims), '장 →', ASSET)


if __name__ == '__main__':
    main()
