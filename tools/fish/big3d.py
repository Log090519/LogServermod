"""대어 다섯 3D 모델(1.7.0, 11-23 사용자 "대어들은 아예 냅다 모델링을 3D로 크게 해서 ... 대어 3D만 해봐 일단").

    python tools/fish/big3d.py

가방 · 창(gui)에서는 지금 16x16 그림 그대로, 손에 들거나 · 떨어뜨리거나 · 액자에 걸면 크게 입체로 보인다
(아이템 정의의 display_context 고르기). 결과:
  assets/log_servermod/textures/item/<물고기>_3d.png        (64x64 — 옆 · 등 · 배 띠, 지느러미, 눈)
  assets/log_servermod/models/item/<물고기>_3d.json         (상자 쌓기 — 몸통 마디 · 지느러미 · 눈)
  assets/log_servermod/items/<물고기>.json                  (gui 는 평면 그림, 나머지는 3D)

모델 좌표: 머리가 -x(서쪽), 꼬리가 +x, 위가 +y, 몸 가운데 y = 8 · z = 8. 길이는 꼬리까지 40칸 남짓(크기 1 이면 2.5칸).
그림 64x64 = uv 16 칸(1 uv = 4 px):
  옆 띠   uv (0,0)-(16,4)   머리 → 꼬리(가로) · 등 → 배(세로)
  등 띠   uv (0,4)-(16,6)
  배 띠   uv (0,6)-(16,8)
  지느러미 uv (0,8)-(8,12) · 무늬 지느러미 uv (8,8)-(16,12)
  눈 uv (0,12)-(2,14) · 입(어두움) (2,12)-(4,14) · 밝은 점(뼈 비늘 · 수염) (4,12)-(6,14) · 가운데 색 (6,12)-(8,14)
"""
import json
import math
import pathlib

from PIL import Image

ROOT = pathlib.Path(__file__).resolve().parents[2]
A = ROOT / 'src/main/resources/assets/log_servermod'
NS = 'log_servermod'


# =========================
# 색
# =========================

def hexc(s, a=255):
    s = s.lstrip('#')
    return (int(s[0:2], 16), int(s[2:4], 16), int(s[4:6], 16), a)


def mix(a, b, t):
    t = max(0.0, min(1.0, t))
    return tuple(int(round(a[i] + (b[i] - a[i]) * t)) for i in range(3)) + (255,)


def dark(c, k):
    return mix(c, (0, 0, 0, 255), k)


def light(c, k):
    return mix(c, (255, 255, 255, 255), k)


def band(s, back, mid, belly):
    """s: 0(등) → 1(배)."""
    side = s * 2 - 1
    if side < 0:
        return mix(mid, back, -side * 1.15)
    return mix(mid, belly, side * 1.1)


# =========================
# 그림
# =========================

class Sheet:
    def __init__(self):
        self.im = Image.new('RGBA', (64, 64), (0, 0, 0, 0))
        self.px = self.im.load()

    def fill(self, x0, y0, x1, y1, fn):
        for y in range(y0, y1):
            for x in range(x0, x1):
                self.px[x, y] = fn(x - x0, y - y0, x1 - x0, y1 - y0)


def sheet(sp):
    """sp: 물고기 설정 — 색과 무늬 함수."""
    s = Sheet()
    back, mid, belly = sp['back'], sp['mid'], sp['belly']
    pattern = sp.get('pattern')

    def side(x, y, w, h):
        t = x / (w - 1)
        v = y / (h - 1)
        c = band(v, back, mid, belly)
        if pattern:
            c = pattern(c, t, v, x, y)
        # 머리 · 꼬리 끝은 살짝 어둡게(마디 사이가 덜 밋밋하게)
        return c

    s.fill(0, 0, 64, 16, side)
    s.fill(0, 16, 64, 24, lambda x, y, w, h: sp.get('back_fn', lambda c, x, y: c)(dark(back, 0.05 + 0.1 * abs(y - 3.5) / 3.5), x, y))
    s.fill(0, 24, 64, 32, lambda x, y, w, h: light(belly, 0.0) if (x + y) % 5 else dark(belly, 0.06))

    fin, fin_d = sp['fin'], sp['fin_dark']

    def fin_fn(c0, c1):
        def f(x, y, w, h):
            # 지느러미 살 — 세로 줄, 끝으로 갈수록 어둡게
            c = c0 if (x // 2) % 2 == 0 else mix(c0, c1, 0.5)
            return mix(c, c1, y / (h - 1) * 0.5)
        return f

    s.fill(0, 32, 32, 48, fin_fn(fin, fin_d))
    fin2, fin2_d = sp.get('fin2', fin), sp.get('fin2_dark', fin_d)
    s.fill(32, 32, 64, 48, fin_fn(fin2, fin2_d))

    # 눈 8x8 — 테두리 밝게, 가운데 검은 눈동자, 반짝 한 점
    ring, pupil = sp.get('eye', hexc('f0f0e8')), hexc('101014')

    def eye(x, y, w, h):
        d = max(abs(x - 3.5), abs(y - 3.5))
        if d > 3:
            return dark(mid, 0.2)
        if d > 2:
            return ring
        if (x, y) == (3, 3):
            return hexc('ffffff')
        return pupil

    s.fill(0, 48, 8, 56, eye)
    s.fill(8, 48, 16, 56, lambda x, y, w, h: dark(back, 0.55) if (x + y) % 3 else dark(back, 0.4))
    s.fill(16, 48, 24, 56, lambda x, y, w, h: sp.get('accent', hexc('ece6d2')) if (x + y) % 4 else dark(sp.get('accent', hexc('ece6d2')), 0.15))
    s.fill(24, 48, 32, 56, lambda x, y, w, h: mid)
    return s.im


# =========================
# 모델 — 상자
# =========================

SIDE = (0, 0, 16, 4)
BACK = (0, 4, 16, 6)
BELLY = (0, 6, 16, 8)
FIN = (0, 8, 8, 12)
FIN2 = (8, 8, 16, 12)
EYE = (0, 12, 2, 14)
MOUTH = (2, 12, 4, 14)
ACCENT = (4, 12, 6, 14)
MID = (6, 12, 8, 14)


def face(uv):
    return {'uv': [round(v, 4) for v in uv], 'texture': '#t'}


def r(v):
    return round(v, 3)


def box(frm, to, faces, rotation=None):
    e = {'from': [r(v) for v in frm], 'to': [r(v) for v in to], 'faces': faces}
    if rotation:
        e['rotation'] = rotation
    return e


def all_faces(region):
    return {k: face(region) for k in ('north', 'south', 'east', 'west', 'up', 'down')}


class Fish:
    """몸통 = 머리 H → 꼬리 뿌리 T 를 N 마디로. hh(t) · hw(t) = 반 높이 · 반 너비, cy(t) = 가운데 높이."""

    def __init__(self, H, T, hh, hw, n=12, cy=lambda t: 8.0):
        self.H, self.T, self.hh, self.hw, self.n, self.cy = H, T, hh, hw, n, cy
        self.elements = []

    def U(self, x):
        return max(0.0, min(16.0, (x - self.H) / (self.T - self.H) * 16))

    def t_at(self, x):
        return max(0.0, min(1.0, (x - self.H) / (self.T - self.H)))

    def body(self):
        for i in range(self.n):
            x0 = self.H + (self.T - self.H) * i / self.n
            x1 = self.H + (self.T - self.H) * (i + 1) / self.n
            t = (i + 0.5) / self.n
            h, w, c = self.hh(t), self.hw(t), self.cy(t)
            u0, u1 = self.U(x0), self.U(x1)
            faces = {
                'south': face((u0, 0, u1, 4)),
                'north': face((u1, 0, u0, 4)),
                'up': face((u0, 4, u1, 6)),
                'down': face((u0, 6, u1, 8)),
                'west': face((u0, 0, min(16, u0 + 0.25), 4)),
                'east': face((max(0, u1 - 0.25), 0, u1, 4)),
            }
            self.elements.append(box((x0, c - h, 8 - w), (x1, c + h, 8 + w), faces))

    def half_width(self, x):
        return self.hw(self.t_at(x))

    def eyes(self, x, dy, size=1.6):
        """양쪽 눈을 상자 하나로(몸을 뚫고 양옆으로 살짝 나옴)."""
        t = self.t_at(x)
        w = self.hw(t) + 0.3
        y = self.cy(t) + dy
        faces = all_faces(MOUTH)
        faces['north'] = face(EYE)
        faces['south'] = face(EYE)
        self.elements.append(box((x - size / 2, y - size / 2, 8 - w), (x + size / 2, y + size / 2, 8 + w), faces))

    def plate(self, x0, y0, x1, y1, region=FIN, thick=0.5, z=8.0, rotation=None):
        """세로로 선 얇은 판(등 · 뒷 · 꼬리 지느러미)."""
        faces = {
            'south': face(region), 'north': face(region),
            'up': face(region), 'down': face(region), 'east': face(region), 'west': face(region),
        }
        self.elements.append(box((x0, y0, z - thick / 2), (x1, y1, z + thick / 2), faces, rotation))

    def lobe(self, x, y, length, width, angle, region=FIN, taper=0.55):
        """꼬리 갈래 — (x, y)에서 뒤로 length, angle 만큼(z 축) 기운다. 뿌리 쪽 넓고 끝 쪽 좁게 두 판."""
        rot = {'origin': [r(x), r(y), 8], 'axis': 'z', 'angle': angle}
        split = length * 0.6
        self.plate(x, y - width / 2, x + split, y + width / 2, region, rotation=rot)
        self.plate(x + split - 0.5, y - width * taper / 2, x + length, y + width * taper / 2, region, rotation=rot)

    def side_fins(self, x, y, length, out, angle=22.5, region=FIN, thick=0.5):
        """가슴지느러미 — 양옆으로 나와 뒤로 젖힌다(y 축)."""
        t = self.t_at(x)
        w = self.hw(t) - 0.5
        for sign in (1, -1):
            z0 = 8 + sign * w
            z1 = z0 + sign * out
            rot = {'origin': [r(x), r(y), r(z0)], 'axis': 'y', 'angle': -angle * sign}
            self.elements.append(box((x, y - thick / 2, min(z0, z1)), (x + length, y + thick / 2, max(z0, z1)),
                                     all_faces(region), rot))

    def nub(self, x, y, z, size, region=ACCENT, hy=None):
        hy = hy if hy is not None else size
        self.elements.append(box((x - size / 2, y - hy / 2, z - size / 2), (x + size / 2, y + hy / 2, z + size / 2), all_faces(region)))


def torpedo(peak, floor, front=0.1, power=0.55):
    return lambda t: max(floor, peak * math.sin(math.pi * min(1.0, front + t * (1 - front))) ** power)


# =========================
# 다섯 마리
# =========================

def bluefin():
    sp = {
        'back': hexc('152450'), 'mid': hexc('4a6a9a'), 'belly': hexc('e4eaf0'),
        'fin': hexc('1a2a58'), 'fin_dark': hexc('0e1834'),
        'fin2': hexc('f2c430'), 'fin2_dark': hexc('c8961a'),
    }

    def pattern(c, t, v, x, y):
        if 0.5 < v < 0.62:
            c = light(c, 0.22)   # 옆줄 은빛
        if v > 0.6 and (x * 3 + y) % 7 == 0:
            c = light(c, 0.3)    # 배 은빛 반짝
        return c

    sp['pattern'] = pattern
    f = Fish(H=-8, T=22, hh=torpedo(6.2, 0.9, 0.1, 0.55), hw=torpedo(4.6, 0.8, 0.1, 0.6), n=12)
    f.body()
    # 꼬리 — 초승달처럼 크게 갈라짐
    f.lobe(21.5, 8, 10, 3.2, 45)
    f.lobe(21.5, 8, 10, 3.2, -45)
    f.plate(20.5, 7.2, 23, 8.8, FIN, thick=1.2)   # 꼬리 뿌리 용골
    # 등 · 뒷지느러미(앞은 남색, 뒤는 노랑)
    f.plate(1, 13.2, 6, 16.2, FIN)
    f.plate(8, 12.8, 11, 15.8, FIN2)
    f.plate(8, 0.2, 11, 3.2, FIN2)
    # 노란 토막 지느러미 — 등 · 배 쪽 꼬리 앞
    for i, x in enumerate((12.5, 14.5, 16.5, 18.5)):
        h = f.hh(f.t_at(x))
        f.nub(x, 8 + h + 0.6, 8, 1.1, FIN2, hy=1.2)
        f.nub(x, 8 - h - 0.6, 8, 1.1, FIN2, hy=1.2)
    f.side_fins(-1, 6.5, 6, 1.0, 22.5, FIN)
    f.eyes(-5.2, 1.2, 1.8)
    # 입
    f.plate(-8.3, 6.0, -6.5, 7.0, MOUTH, thick=5.0)
    return 'bluefin_tuna', sp, f


def marlin():
    sp = {
        'back': hexc('17346c'), 'mid': hexc('4a7ac0'), 'belly': hexc('e4ecf4'),
        'fin': hexc('3f7fe0'), 'fin_dark': hexc('1f4a9a'),
        'fin2': hexc('17306a'), 'fin2_dark': hexc('0c1a3c'),
    }

    def pattern(c, t, v, x, y):
        if v < 0.62 and t > 0.12 and (x // 3) % 2 == 0:
            c = mix(c, hexc('9fd0ff'), 0.45)   # 세로 줄
        return c

    sp['pattern'] = pattern
    f = Fish(H=-4, T=24, hh=torpedo(4.6, 0.8, 0.12, 0.6), hw=torpedo(3.0, 0.7, 0.12, 0.6), n=12)
    f.body()
    # 창 주둥이 — 굵은 데서 가늘게
    f.elements.append(box((-10, 8.4, 7.2), (-3.5, 9.6, 8.8), all_faces(MOUTH)))
    f.elements.append(box((-16, 8.7, 7.6), (-9.5, 9.3, 8.4), all_faces(MOUTH)))
    f.elements.append(box((-6, 6.8, 7.4), (-3.5, 7.8, 8.6), all_faces(MOUTH)))   # 아래턱
    # 돛 — 머리 뒤에서 높게 솟아 뒤로 낮아진다
    sail = [(-1, 10.5), (1, 11.0), (3, 10.0), (5, 8.5), (7, 6.8), (9, 5.2), (11, 3.8), (13, 2.6), (15, 1.8)]
    for x, height in sail:
        top = 8 + f.hh(f.t_at(x)) - 0.5
        f.plate(x, top, x + 2, top + height, FIN)
    f.plate(14, 0.6, 18, 4.2, FIN2)   # 뒷지느러미
    f.lobe(23.5, 8, 8.5, 2.6, 45, FIN2)
    f.lobe(23.5, 8, 8.5, 2.6, -45, FIN2)
    f.plate(22.5, 7.4, 25, 8.6, FIN2, thick=1.0)
    f.side_fins(0, 6.2, 7, 0.8, 22.5, FIN2)
    f.eyes(-2.2, 1.0, 1.6)
    return 'marlin', sp, f


def giant_catfish():
    sp = {
        'back': hexc('34402f'), 'mid': hexc('76826a'), 'belly': hexc('d6d8c2'),
        'fin': hexc('3a4436'), 'fin_dark': hexc('1e241c'),
        'fin2': hexc('667060'), 'fin2_dark': hexc('3a4236'),
        'accent': hexc('d8d4b0'), 'eye': hexc('e8e4c0'),
    }

    def pattern(c, t, v, x, y):
        if v < 0.55 and (x * 3 + y * 5) % 11 == 0:
            c = dark(c, 0.3)   # 얼룩
        return c

    sp['pattern'] = pattern
    hh = lambda t: 4.6 * math.sin(math.pi * min(1.0, 0.3 + t * 0.7)) ** 0.5 + 0.8
    hw = lambda t: 4.8 * (1 - t) ** 0.7 + 0.8
    cy = lambda t: 7.6 + 0.4 * t   # 배가 평평하게
    f = Fish(H=-8, T=22, hh=hh, hw=hw, n=12, cy=cy)
    f.body()
    # 둥근 꼬리 — 가운데 판에 위아래로 조금 기운 판(부채꼴)
    f.plate(21.5, 5.6, 28.5, 10.8, FIN)
    f.lobe(21.5, 8.4, 6.5, 3.0, 22.5, FIN, taper=0.8)
    f.lobe(21.5, 7.6, 6.5, 3.0, -22.5, FIN, taper=0.8)
    # 작은 등지느러미 · 긴 뒷지느러미
    f.plate(1, 12.6, 4, 15.2, FIN)
    f.plate(6, 2.6, 21, 4.4, FIN2)
    # 넓은 입
    f.plate(-8.4, 5.4, -6.8, 6.6, MOUTH, thick=7.0)
    # 수염 — 위 둘은 길게 앞옆으로, 아래 둘은 짧게
    for sign in (1, -1):
        z = 8 + sign * 3.6
        rot = {'origin': [-7, 7.5, r(z)], 'axis': 'y', 'angle': 22.5 * sign}
        f.elements.append(box((-16, 7.2, z - 0.3), (-7, 7.8, z + 0.3), all_faces(MOUTH), rot))
        z2 = 8 + sign * 2.0
        rot2 = {'origin': [-7, 4.5, r(z2)], 'axis': 'z', 'angle': 22.5}
        f.elements.append(box((-12, 4.2, z2 - 0.25), (-7, 4.7, z2 + 0.25), all_faces(ACCENT), rot2))
    f.side_fins(-3, 5.0, 6, 1.2, 22.5, FIN2)
    f.eyes(-4.5, 2.2, 1.4)
    return 'giant_catfish', sp, f


def sturgeon():
    sp = {
        'back': hexc('3e4c5a'), 'mid': hexc('7a8a96'), 'belly': hexc('d8dcd8'),
        'fin': hexc('3a4654'), 'fin_dark': hexc('222a34'),
        'fin2': hexc('6a7a88'), 'fin2_dark': hexc('4a5864'),
        'accent': hexc('ece6d2'), 'eye': hexc('e0e0d0'),
    }
    sp['pattern'] = lambda c, t, v, x, y: c
    f = Fish(H=-9, T=22, hh=torpedo(4.4, 0.8, 0.14, 0.5), hw=torpedo(4.0, 0.7, 0.14, 0.55), n=12)
    f.body()
    # 뾰족한 주둥이 — 살짝 아래로
    f.elements.append(box((-13, 6.6, 6.6), (-9, 9.0, 9.4), all_faces(MID)))
    f.elements.append(box((-16, 6.9, 7.2), (-12.5, 8.3, 8.8), all_faces(MID)))
    # 수염 넷 — 주둥이 밑에 짧게
    for z in (6.9, 7.7, 8.3, 9.1):
        f.nub(-11, 5.6, z, 0.4, ACCENT, hy=1.8)
    # 뼈 비늘 — 등 한 줄 · 양옆 한 줄
    x = -6.0
    while x < 20:
        t = f.t_at(x)
        h, w = f.hh(t), f.hw(t)
        f.nub(x, 8 + h + 0.3, 8, 1.2, ACCENT, hy=1.0)
        for sign in (1, -1):
            f.nub(x + 1.0, 8.6, 8 + sign * (w + 0.2), 1.0, ACCENT, hy=1.0)
        x += 3.0
    # 위로 긴 꼬리(상어처럼) — 위 갈래 길게, 아래 갈래 짧게
    f.lobe(21.5, 8.4, 10, 2.6, 22.5, FIN)
    f.lobe(21.5, 7.6, 6, 2.4, -45, FIN)
    f.plate(14, 12.2, 17, 14.4, FIN)    # 등지느러미(꼬리 쪽)
    f.plate(14, 1.8, 17, 3.8, FIN2)     # 뒷지느러미
    f.side_fins(-4, 5.4, 6, 1.0, 22.5, FIN2)
    f.eyes(-6.2, 1.4, 1.2)
    return 'sturgeon', sp, f


def golden_carp():
    sp = {
        'back': hexc('c87a10'), 'mid': hexc('f2b632'), 'belly': hexc('fff0a8'),
        'fin': hexc('e0641a'), 'fin_dark': hexc('a8400c'),
        'fin2': hexc('ffa040'), 'fin2_dark': hexc('e0641a'),
        'accent': hexc('c07018'), 'eye': hexc('fff8e0'),
    }

    def pattern(c, t, v, x, y):
        if 0.15 < v < 0.85 and (x * 2 + y) % 4 == 0:
            c = light(c, 0.35)   # 금 비늘
        if (x * 7 + y * 3) % 23 == 0:
            c = hexc('ffffff')   # 반짝
        return c

    sp['pattern'] = pattern
    sp['back_fn'] = lambda c, x, y: light(c, 0.25) if (x + y * 2) % 5 == 0 else c
    f = Fish(H=-6, T=19, hh=torpedo(6.8, 1.1, 0.1, 0.65), hw=torpedo(3.8, 0.8, 0.1, 0.7), n=12)
    f.body()
    # 크게 갈라진 꼬리
    f.lobe(18.5, 8, 10, 4.0, 45, FIN2, taper=0.7)
    f.lobe(18.5, 8, 10, 4.0, -45, FIN2, taper=0.7)
    f.plate(17.5, 7.0, 20, 9.0, FIN, thick=1.2)
    # 긴 등지느러미
    for x in range(1, 14, 2):
        top = 8 + f.hh(f.t_at(x)) - 0.5
        f.plate(x, top, x + 2, top + 3.2 - (x - 1) * 0.08, FIN)
    f.plate(11, 1.0, 15, 3.6, FIN)     # 뒷지느러미
    f.side_fins(-1, 4.5, 5, 1.2, 22.5, FIN2)
    # 수염
    for sign in (1, -1):
        f.nub(-6.4, 6.0, 8 + sign * 1.8, 0.5, ACCENT, hy=2.0)
    f.eyes(-3.6, 1.4, 1.6)
    return 'golden_carp', sp, f


# =========================
# 보이는 크기 · 방향
# =========================

# 손(3인칭): 길이를 몸 옆으로(가로) 세워 든다 — 손 좌표는 x 옆(+ 가 바깥) · y 앞 · z 위라 x 축으로 90도 돌려 등이 위로,
#   몸 앞 가운데로 옮긴다(첫 미리보기: 0.6 은 작고 손 바깥으로 치우침)
# 1인칭: 화면 가운데 아래를 가로질러 옆모습이 보이게 — 양팔은 BigFishHandsMixin 이 그려 아래에서 받친다
# 땅: 1.5칸 남짓 · 액자: 벽에서 앞으로 띄워 트로피처럼(액자 안 z 는 + 가 벽 쪽 — + 로 두면 벽 안에 묻힘)
# 11-23 사용자 "물고기 크기좀 더 키워라" — 3인칭 0.85→1.15 · 1인칭 0.42→0.55 · 땅 0.45→0.6 · 액자 0.9→1.2
# 왼손 값은 안 적는다 — 오른손 값을 좌우로 뒤집어 쓴다
DISPLAY = {
    'thirdperson_righthand': {'rotation': [90, 0, 0], 'translation': [-10.2, 5, 2.5], 'scale': [1.15, 1.15, 1.15]},
    'firstperson_righthand': {'rotation': [8, -12, 0], 'translation': [-10, 3.5, -2], 'scale': [0.55, 0.55, 0.55]},
    'ground': {'rotation': [0, 0, 0], 'translation': [0, 4, 0], 'scale': [0.6, 0.6, 0.6]},
    'fixed': {'rotation': [0, 180, 0], 'translation': [0, 0, -6], 'scale': [1.2, 1.2, 1.2]},
    'head': {'rotation': [0, 0, 0], 'translation': [0, 4, 0], 'scale': [0.5, 0.5, 0.5]},
}


def main():
    for build in (bluefin, marlin, giant_catfish, sturgeon, golden_carp):
        name, sp, f = build()
        sheet(sp).save(A / f'textures/item/{name}_3d.png')
        model = {
            'textures': {'t': f'{NS}:item/{name}_3d', 'particle': f'{NS}:item/{name}'},
            'elements': f.elements,
            'display': DISPLAY,
        }
        (A / f'models/item/{name}_3d.json').write_text(json.dumps(model, indent=1) + '\n', encoding='utf-8', newline='\n')
        item = {'model': {
            'type': 'minecraft:select',
            'property': 'minecraft:display_context',
            'cases': [{'when': 'gui', 'model': {'type': 'minecraft:model', 'model': f'{NS}:item/{name}'}}],
            'fallback': {'type': 'minecraft:model', 'model': f'{NS}:item/{name}_3d'},
        }}
        (A / f'items/{name}.json').write_text(json.dumps(item, indent=2) + '\n', encoding='utf-8', newline='\n')
        xs = [v for e in f.elements for v in (e['from'][0], e['to'][0])]
        ys = [v for e in f.elements for v in (e['from'][1], e['to'][1])]
        print(f'{name}: 상자 {len(f.elements)}개 · x {min(xs)}~{max(xs)} · y {min(ys)}~{max(ys)}')


if __name__ == '__main__':
    main()
