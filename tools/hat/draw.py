# -*- coding: utf-8 -*-
"""프로펠러 모자 — 텍스처·모델 생성 + 머리에 씌운 모습 미리보기.

    cd tools/hat
    python draw.py       # textures/, model/, preview_*.gif 생성
    python install.py    # src/main/resources 로 복사

좌표 기준 (javap 로 확인한 CustomHeadLayer 동작):
  머리 칸 아이템은 모델(0~16)을 0.625배로 줄여 머리 중심에 맞춘다. 머리는 8픽셀이니
  모델 좌표로 12.8칸 → 1.6~14.4 를 차지한다. 모자는 그 바로 바깥에 붙인다.
  모델 north 면이 플레이어의 정면이다 (조각한 호박과 같은 규칙).

프로펠러를 도는 모습으로 보이게 하는 법:
  아이템 모델은 부품을 돌릴 수 없어서 텍스처 애니메이션으로 흉내 낸다.
  - 가로 판 하나: 위에서 본 날개가 돈다
  - 세로 판 둘(x 방향, z 방향): 옆에서 본 날개 — 돌면서 길이가 늘었다 줄었다 한다
  셋이 같은 텍스처의 다른 구역을 쓰므로 프레임이 저절로 맞는다.
  날개 두 장을 같은 색으로 해서 180도마다 같은 모양 → 180도를 8프레임으로.
"""
import json
import math
import pathlib
from collections import Counter

from PIL import Image, ImageDraw

HERE = pathlib.Path(__file__).resolve().parent
TEX = HERE / 'textures'
MODEL = HERE / 'model'
TEX.mkdir(exist_ok=True)
MODEL.mkdir(exist_ok=True)

# ------------------------------------------------------------------ 색
RED = ((200, 40, 52), (255, 112, 112), (140, 24, 34))       # (본색, 밝은색, 어두운색)
YELLOW = ((228, 182, 24), (255, 236, 120), (164, 124, 14))
BLUE = ((40, 110, 215), (124, 188, 255), (24, 66, 150))
GREEN = ((60, 160, 45), (150, 226, 104), (34, 108, 24))
STEM = ((214, 214, 220), (250, 250, 255), (140, 140, 150))
BLADE = RED
HUB = YELLOW

SIDES = {'north': RED, 'east': YELLOW, 'south': BLUE, 'west': GREEN}   # north = 정면

BLADE_FRAMES = 8            # 180도를 8칸으로 (1틱씩 → 한 바퀴 0.8초)

# 모자 전체를 머리 중심(8,8,8)에서 이만큼 키운다.
# 처음엔 머리(1.6~14.4)보다 0.5픽셀(0.8칸) 바깥에 붙였는데, 그 자리가 정확히 스킨의
# 바깥 레이어(모자 레이어, 머리보다 0.5픽셀 큼)와 겹쳤다. 두 면이 같은 자리에 있으면
# 번갈아 보이며 깜빡인다(z-fighting). 바닐라 투구는 1픽셀 바깥에 그린다 — 그보다 조금 더
# 크게 잡아 바깥 레이어와 확실히 떨어뜨린다. 1.15 면 몸통 옆면이 -0.28~16.28 로 바깥
# 레이어(0.8~15.2)보다 약 0.7픽셀 바깥이다.
HAT_SCALE = 1.15
ICON_FRAMES = 8


def rgba(c, a=255):
    return c + (a,)


# ------------------------------------------------------------------ 모자 텍스처 (32x32)
# 모델 UV 는 0~16 이고 32 텍스처라 UV 1칸 = 2텍셀. UV 폭을 면 크기의 절반으로 잡으면
# 모델 1칸 = 1텍셀이 되어 조각한 호박을 썼을 때와 같은 밀도가 된다.
def cap_texture():
    im = Image.new('RGBA', (32, 32), (0, 0, 0, 0))
    px = im.load()

    # 윗면 15x15 (0,0): 네 조각이 가운데서 만난다. 위 = north, 오른쪽 = east
    n = 15
    c = (n - 1) / 2
    for y in range(n):
        for x in range(n):
            dx, dy = x - c, y - c
            if abs(dy) >= abs(dx):
                side = 'north' if dy < 0 else 'south'
            else:
                side = 'east' if dx > 0 else 'west'
            base, light, dark = SIDES[side]
            color = base
            if abs(abs(dx) - abs(dy)) < 0.6:           # 이음매
                color = dark
            elif max(abs(dx), abs(dy)) >= c - 0.1:      # 바깥 테두리는 밝게 (옆면 윗단과 이어진다)
                color = light
            px[x, y] = rgba(color)
    # 가운데 단추
    for y in (6, 7, 8):
        for x in (6, 7, 8):
            px[x, y] = rgba(STEM[1] if (x, y) == (7, 7) else STEM[0])

    # 옆면 15x5 네 장 (16, 0/5/10/15): 윗단 밝게, 아랫단은 짠 테처럼 어둡게
    for i, side in enumerate(['north', 'east', 'south', 'west']):
        base, light, dark = SIDES[side]
        ox, oy = 16, i * 5
        for y in range(5):
            for x in range(15):
                if y == 0:
                    color = light
                elif y == 4:
                    color = dark if x % 2 == 0 else base
                else:
                    color = base
                px[ox + x, oy + y] = rgba(color)

    # 축 (0,16) 4x4: 밝은 회색
    for y in range(4):
        for x in range(4):
            px[x, 16 + y] = rgba(STEM[1] if x == 0 else STEM[0] if x < 3 else STEM[2])

    # 가운데 뭉치 (4,16) 4x4: 노랑
    for y in range(4):
        for x in range(4):
            px[4 + x, 16 + y] = rgba(HUB[1] if y == 0 else HUB[0] if y < 3 else HUB[2])
    return im


# ------------------------------------------------------------------ 날개 애니메이션 (16x16 x N)
S = 16      # 슈퍼샘플


def blade_frame(theta):
    """위에서 본 날개(0~11행) + 옆에서 본 날개 x방향(13행), z방향(15행)."""
    big = Image.new('RGBA', (16 * S, 12 * S), (0, 0, 0, 0))
    d = ImageDraw.Draw(big)
    cx, cy = 8.0, 6.0           # 픽셀 모서리 → 180도 회전이 격자를 그대로 옮긴다
    r, w = 5.9, 1.55
    base, light, dark = BLADE
    for k in (0, 1):
        a = theta + k * math.pi
        ux, uy = math.cos(a), math.sin(a)
        vx, vy = -uy, ux
        tip = (cx + r * ux, cy + r * uy)
        mid = (cx + r * 0.55 * ux, cy + r * 0.55 * uy)
        left = (mid[0] + w * vx, mid[1] + w * vy)
        right = (mid[0] - w * vx, mid[1] - w * vy)
        inner = (cx + 0.6 * ux, cy + 0.6 * uy)
        d.polygon([(p[0] * S, p[1] * S) for p in (inner, left, tip, right)], fill=rgba(base))
        # 날개 앞쪽 절반은 밝게 — 비틀린 날개처럼 보이게
        d.polygon([(p[0] * S, p[1] * S) for p in (inner, left, tip)], fill=rgba(light))

    frame = Image.new('RGBA', (16, 16), (0, 0, 0, 0))
    bp = big.load()
    for y in range(12):
        for x in range(16):
            cnt = Counter(bp[xx, yy] for yy in range(y * S, (y + 1) * S) for xx in range(x * S, (x + 1) * S))
            opaque = [(c, k) for c, k in cnt.items() if c[3]]
            if sum(k for _, k in opaque) >= S * S * 0.45:
                frame.putpixel((x, y), max(opaque, key=lambda t: t[1])[0])

    # 옆모습: 날개 끝이 보이는 범위 = 반지름 × |cos| (x 방향), |sin| (z 방향)
    for row, extent in ((13, abs(math.cos(theta))), (15, abs(math.sin(theta)))):
        half = max(1, round(r * extent + 0.3))
        for x in range(8 - half, 8 + half):
            edge = x in (8 - half, 8 + half - 1)
            frame.putpixel((x, row), rgba(light if edge else base))
    return frame


def blades_texture():
    frames = [blade_frame(i * math.pi / BLADE_FRAMES) for i in range(BLADE_FRAMES)]
    strip = Image.new('RGBA', (16, 16 * BLADE_FRAMES))
    for i, f in enumerate(frames):
        strip.paste(f, (0, 16 * i))
    return strip, frames


# ------------------------------------------------------------------ 아이콘 (16x16)
def icon_frame(extent):
    """정면에서 살짝 비껴 본 모자. 3D 모델처럼 계단식이다. extent = 프로펠러가 보이는 비율(0~1)."""
    im = Image.new('RGBA', (16, 16), (0, 0, 0, 0))
    px = im.load()

    def paint(x0, x1, y0, y1, side_w, top_light=True, band=False):
        for y in range(y0, y1 + 1):
            for x in range(x0, x1 + 1):
                if x < x0 + side_w:
                    base, light, dark = GREEN        # 왼쪽 옆면 (살짝 보인다)
                elif x > x1 - side_w:
                    base, light, dark = YELLOW       # 오른쪽 옆면
                else:
                    base, light, dark = RED          # 정면
                color = base
                if band and y == y1:
                    color = dark if x % 2 == 0 else base
                elif top_light and y == y0:
                    color = light
                elif x in (x0 + side_w - 1, x1 - side_w + 1):
                    color = dark                     # 모서리 그늘
                px[x, y] = rgba(color)

    paint(2, 13, 9, 13, 2, band=True)     # 아래층 (몸통 + 짠 테)
    paint(4, 11, 7, 8, 1)                 # 돔
    for y in (5, 6):                      # 축
        px[7, y] = rgba(STEM[0])
        px[8, y] = rgba(STEM[2])
    half = max(1, round(6.0 * extent + 0.3))
    for x in range(8 - half, 8 + half):   # 프로펠러 (옆모습)
        edge = x in (8 - half, 8 + half - 1)
        px[x, 4] = rgba(BLADE[1] if edge else BLADE[0])
    px[7, 4] = rgba(HUB[0])
    px[8, 4] = rgba(HUB[2])
    return im


def icon_textures():
    still = icon_frame(1.0)
    frames = [icon_frame(abs(math.cos(i * math.pi / ICON_FRAMES))) for i in range(ICON_FRAMES)]
    strip = Image.new('RGBA', (16, 16 * ICON_FRAMES))
    for i, f in enumerate(frames):
        strip.paste(f, (0, 16 * i))
    return still, strip


# ------------------------------------------------------------------ 모델
def uv32(x0, y0, x1, y1):
    """32 텍스처의 텍셀 좌표 → 모델 UV(0~16)."""
    return [x0 / 2, y0 / 2, x1 / 2, y1 / 2]


def cap_elements():
    return [scaled(el) for el in _cap_elements()]


def scaled(el):
    """머리 중심(8,8,8)을 기준으로 HAT_SCALE 배. 가운데 세로 판(x=8, z=8)은 제자리다."""
    out = dict(el)
    out['from'] = [round(8 + (c - 8) * HAT_SCALE, 3) for c in el['from']]
    out['to'] = [round(8 + (c - 8) * HAT_SCALE, 3) for c in el['to']]
    return out


def _cap_elements():
    side_uv = {s: uv32(16, i * 5, 31, i * 5 + 5) for i, s in enumerate(['north', 'east', 'south', 'west'])}
    stem_uv = uv32(0, 16, 4, 20)
    hub_uv = uv32(4, 16, 8, 20)
    return [
        {   # 모자 몸통 — 머리(1.6~14.4)보다 0.8칸(0.5픽셀) 바깥
            'name': 'cap', 'from': [0.8, 10.4, 0.8], 'to': [15.2, 15.2, 15.2],
            'faces': {
                'north': {'uv': side_uv['north'], 'texture': '#cap'},
                'east': {'uv': side_uv['east'], 'texture': '#cap'},
                'south': {'uv': side_uv['south'], 'texture': '#cap'},
                'west': {'uv': side_uv['west'], 'texture': '#cap'},
                'up': {'uv': uv32(0, 0, 15, 15), 'texture': '#cap'},
            },
        },
        {   # 돔 — 한 층 작게 얹어서 상자가 아니라 둥근 모자처럼 보이게 한다.
            # 아래층이 머리 꼭대기(14.4)보다 높이 올라가 있어야 머리 모서리가 삐져나오지 않는다.
            'name': 'dome', 'from': [2.8, 15.2, 2.8], 'to': [13.2, 16.4, 13.2],
            'faces': {
                'north': {'uv': uv32(16, 0, 26, 2), 'texture': '#cap'},
                'east': {'uv': uv32(16, 5, 26, 7), 'texture': '#cap'},
                'south': {'uv': uv32(16, 10, 26, 12), 'texture': '#cap'},
                'west': {'uv': uv32(16, 15, 26, 17), 'texture': '#cap'},
                'up': {'uv': uv32(0, 0, 15, 15), 'texture': '#cap'},
            },
        },
        {   # 축
            'name': 'stem', 'from': [7.4, 16.4, 7.4], 'to': [8.6, 17.4, 8.6],
            'faces': {f: {'uv': stem_uv, 'texture': '#cap'} for f in ('north', 'east', 'south', 'west')},
        },
        {   # 가운데 뭉치 — 세 판이 교차하는 자리를 가린다
            'name': 'hub', 'from': [7.1, 17.2, 7.1], 'to': [8.9, 18.2, 8.9],
            'faces': {f: {'uv': hub_uv, 'texture': '#cap'}
                      for f in ('north', 'east', 'south', 'west', 'up', 'down')},
        },
        {   # 위에서 본 날개 (두께 0 가로 판)
            'name': 'blades_top', 'from': [2, 17.7, 2], 'to': [14, 17.7, 14],
            'faces': {'up': {'uv': [2, 0, 14, 12], 'texture': '#blades'},
                      'down': {'uv': [2, 0, 14, 12], 'texture': '#blades'}},
        },
        {   # 옆에서 본 날개 — x 방향 (north/south 에서 보인다)
            'name': 'blades_x', 'from': [2, 17.3, 8], 'to': [14, 18.1, 8],
            'faces': {'north': {'uv': [2, 13, 14, 14], 'texture': '#blades'},
                      'south': {'uv': [2, 13, 14, 14], 'texture': '#blades'}},
        },
        {   # 옆에서 본 날개 — z 방향 (east/west 에서 보인다)
            'name': 'blades_z', 'from': [8, 17.3, 2], 'to': [8, 18.1, 14],
            'faces': {'east': {'uv': [2, 15, 14, 16], 'texture': '#blades'},
                      'west': {'uv': [2, 15, 14, 16], 'texture': '#blades'}},
        },
    ]


def write_models():
    hat = {
        # block 을 부모로 두면 손·바닥·액자 크기를 블록처럼 물려받는다. 머리(head)는
        # block 에 정의가 없어 기본값 그대로다 — 호박과 같은 크기로 씌워진다.
        'parent': 'minecraft:block/block',
        'textures': {'cap': 'log_servermod:item/propeller_hat',
                     'blades': 'log_servermod:item/propeller_hat_blades',
                     'particle': 'log_servermod:item/propeller_hat'},
        'elements': cap_elements(),
    }
    (MODEL / 'propeller_hat.json').write_text(json.dumps(hat, indent=2) + '\n', encoding='utf-8', newline='\n')
    for suffix in ('icon', 'icon_spin'):
        (MODEL / ('propeller_hat_%s.json' % suffix)).write_text(json.dumps({
            'parent': 'minecraft:item/generated',
            'textures': {'layer0': 'log_servermod:item/propeller_hat_' + suffix},
        }, indent=2) + '\n', encoding='utf-8', newline='\n')


# ------------------------------------------------------------------ 미리보기 렌더러
# 아주 작은 소프트웨어 렌더러: 직교 투영, 면마다 텍스처를 평행사변형으로 붙이고
# 먼 면부터 칠한다. 게임 화면과 완전히 같지는 않지만 모양·색·크기 감을 보기엔 충분하다.
FACE_CORNERS = {    # 면을 바깥에서 봤을 때 (왼쪽 위, 오른쪽 위, 왼쪽 아래) — 마인크래프트 UV 규칙
    'north': lambda a, b: ((b[0], b[1], a[2]), (a[0], b[1], a[2]), (b[0], a[1], a[2])),
    'south': lambda a, b: ((a[0], b[1], b[2]), (b[0], b[1], b[2]), (a[0], a[1], b[2])),
    'west': lambda a, b: ((a[0], b[1], a[2]), (a[0], b[1], b[2]), (a[0], a[1], a[2])),
    'east': lambda a, b: ((b[0], b[1], b[2]), (b[0], b[1], a[2]), (b[0], a[1], b[2])),
    'up': lambda a, b: ((a[0], b[1], a[2]), (b[0], b[1], a[2]), (a[0], b[1], b[2])),
    'down': lambda a, b: ((a[0], a[1], b[2]), (b[0], a[1], b[2]), (a[0], a[1], a[2])),
}
NORMALS = {'north': (0, 0, -1), 'south': (0, 0, 1), 'west': (-1, 0, 0),
           'east': (1, 0, 0), 'up': (0, 1, 0), 'down': (0, -1, 0)}
SHADE = {'up': 1.0, 'down': 0.5, 'north': 0.8, 'south': 0.8, 'east': 0.6, 'west': 0.6}


def render(elements, textures, yaw, pitch, size=320, zoom=11.5, center=(8, 11, 8)):
    cy_, sy_ = math.cos(math.radians(yaw)), math.sin(math.radians(yaw))
    cp, sp = math.cos(math.radians(pitch)), math.sin(math.radians(pitch))

    def rotate(v):
        x, y, z = v
        x, z = x * cy_ - z * sy_, x * sy_ + z * cy_          # 좌우 회전
        # 위에서 내려다보게: 윗면(0,1,0)이 보는 사람 쪽(-z)으로 기울어야 한다
        y, z = y * cp + z * sp, -y * sp + z * cp
        return x, y, z

    def cam(p):
        return rotate((p[0] - center[0], p[1] - center[1], p[2] - center[2]))

    def screen(p):
        x, y, z = cam(p)
        # -z 에서 +z 를 보면 오른손이 -x(서쪽)다. 그래서 x 를 뒤집어야 거울상이 안 된다
        return (size / 2 - x * zoom, size / 2 - y * zoom, z)

    # 픽셀마다 가장 가까운 면을 고른다(z-버퍼). 면 단위로 "평균 거리" 정렬을 하면
    # 큰 윗면이 작은 날개 판을 덮거나 그 반대가 되어 게임 화면과 달라 보인다.
    canvas = Image.new('RGBA', (size, size), (0, 0, 0, 0))
    out = canvas.load()
    zbuf = [[float('inf')] * size for _ in range(size)]

    for el in elements:
        a, b = el['from'], el['to']
        for name, face in el['faces'].items():
            # 보는 사람은 -z 쪽에서 +z 쪽을 본다 — 뒤돌아선 면은 안 그린다.
            # 면의 방향은 위치가 아니라 방향이라 옮기지 않고 돌리기만 한다.
            if rotate(NORMALS[name])[2] > 1e-6:
                continue
            p0, p1, p3 = FACE_CORNERS[name](a, b)
            s0, s1, s3 = screen(p0), screen(p1), screen(p3)

            tex = textures[face['texture']]
            tpx = tex.load()
            k = tex.size[0] / 16.0
            u0, v0, u1, v1 = [c * k for c in face['uv']]

            # 화면 (X,Y) = s0 + a*(s1-s0) + b*(s3-s0),  a,b ∈ [0,1]
            ex, ey = s1[0] - s0[0], s1[1] - s0[1]
            fx, fy = s3[0] - s0[0], s3[1] - s0[1]
            det = ex * fy - ey * fx
            if abs(det) < 1e-6:
                continue
            xs = [s0[0], s1[0], s3[0], s1[0] + s3[0] - s0[0]]
            ys = [s0[1], s1[1], s3[1], s1[1] + s3[1] - s0[1]]
            shade = SHADE[name]
            for Y in range(max(0, int(min(ys))), min(size, int(max(ys)) + 1)):
                for X in range(max(0, int(min(xs))), min(size, int(max(xs)) + 1)):
                    dx, dy = X + 0.5 - s0[0], Y + 0.5 - s0[1]
                    fa = (dx * fy - dy * fx) / det
                    fb = (ex * dy - ey * dx) / det
                    if not (0 <= fa <= 1 and 0 <= fb <= 1):
                        continue
                    depth = s0[2] + fa * (s1[2] - s0[2]) + fb * (s3[2] - s0[2])
                    if depth >= zbuf[Y][X]:
                        continue
                    tu = u0 + fa * (u1 - u0)
                    tv = v0 + fb * (v1 - v0)
                    tu = min(max(int(tu - 1e-6 if u1 > u0 else tu), 0), tex.size[0] - 1)
                    tv = min(max(int(tv - 1e-6 if v1 > v0 else tv), 0), tex.size[1] - 1)
                    r, g, bl, al = tpx[tu, tv]
                    if al < 128:
                        continue
                    zbuf[Y][X] = depth
                    out[X, Y] = (int(r * shade), int(g * shade), int(bl * shade), 255)
    return canvas


def head_element():
    """비교용 머리 (스티브 비슷한 색). 모델 좌표 1.6~14.4."""
    return {'from': [1.6, 1.6, 1.6], 'to': [14.4, 14.4, 14.4],
            'faces': {f: {'uv': [0, 0, 16, 16], 'texture': '#face' if f == 'north' else '#skin'}
                      for f in ('north', 'east', 'south', 'west', 'up', 'down')}}


def head_textures():
    skin = Image.new('RGBA', (16, 16), (100, 72, 48, 255))
    sd = ImageDraw.Draw(skin)
    sd.rectangle([0, 0, 15, 5], fill=(60, 40, 26, 255))              # 머리카락
    face = Image.new('RGBA', (16, 16), (196, 146, 110, 255))
    fd = ImageDraw.Draw(face)
    fd.rectangle([0, 0, 15, 3], fill=(60, 40, 26, 255))
    fd.rectangle([3, 8, 5, 9], fill=(255, 255, 255, 255))
    fd.rectangle([4, 8, 5, 9], fill=(60, 60, 150, 255))
    fd.rectangle([10, 8, 12, 9], fill=(255, 255, 255, 255))
    fd.rectangle([10, 8, 11, 9], fill=(60, 60, 150, 255))
    fd.rectangle([6, 12, 9, 12], fill=(120, 70, 50, 255))
    return skin, face


def main():
    cap = cap_texture()
    blades, blade_frames = blades_texture()
    icon, icon_strip = icon_textures()
    cap.save(TEX / 'propeller_hat.png')
    blades.save(TEX / 'propeller_hat_blades.png')
    icon.save(TEX / 'propeller_hat_icon.png')
    icon_strip.save(TEX / 'propeller_hat_icon_spin.png')
    write_models()

    # ---- 미리보기: 대각선 위에서 / 눈높이 정면 / 옆 — 날개 한 바퀴
    skin, face = head_textures()
    elements = [head_element()] + cap_elements()
    views = [(-35, 28, '위에서'), (0, 4, '정면 눈높이'), (-90, 8, '옆')]
    gif = []
    for i in range(BLADE_FRAMES * 2):
        tex = {'#cap': cap, '#blades': blade_frames[i % BLADE_FRAMES], '#skin': skin, '#face': face}
        row = Image.new('RGBA', (320 * len(views) + 40 + 160, 340), (54, 57, 63, 255))
        for j, (yaw, pitch, _) in enumerate(views):
            row.alpha_composite(render(elements, tex, yaw, pitch), (10 + j * 330, 10))
        # 아이콘 (10배)
        ic = icon_strip.crop((0, 16 * (i % ICON_FRAMES), 16, 16 * (i % ICON_FRAMES) + 16))
        row.alpha_composite(ic.resize((160, 160), Image.NEAREST), (320 * len(views) + 30, 90))
        gif.append(row.convert('RGB'))
    gif[0].save(HERE / 'preview_hat.gif', save_all=True, append_images=gif[1:], duration=50, loop=0)
    gif[3].save(HERE / 'preview_hat.png')
    print('생성: textures/ model/ preview_hat.gif')


if __name__ == '__main__':
    main()
