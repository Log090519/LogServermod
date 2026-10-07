# -*- coding: utf-8 -*-
"""시즌패스 머리 장식 4종 — 산타 모자 · 방울 털모자 · 루돌프 머리띠 · 눈꽃 왕관. 그림·모델·미리보기.

    cd tools/winterhead
    python draw.py       # textures/, model/, preview_*.png
    python install.py    # src/main/resources 로 복사

좌표 기준은 상점 머리 꾸미기(tools/headwear)와 같다:
  머리 칸 아이템은 모델(0~16)을 0.625배로 줄여 머리 중심에 맞춘다 → 머리는 모델 좌표 1.6~14.4.
  스킨 바깥 레이어는 0.8~15.2 — 여기와 면이 겹치면 깜빡인다. 그래서 전부 그 밖에 놓는다.
  모델 north(-z) 면이 플레이어의 정면, +x 가 오른쪽.

상점 것(왕관·귀 머리띠)과 모양부터 다르게(사용자 취향):
  눈꽃 왕관은 네모난 금관이 아니라 둥근 얼음 고리 + 고드름 + 앞의 큰 눈꽃, 스스로 빛나며 반짝인다.
  루돌프 머리띠는 귀가 아니라 갈래진 뿔, 그리고 코에 빨간 불빛.
좌우 대칭은 assert 로 확인한다(아이콘·모델은 좌우가 맞아야 한다 — 10-05 사용자).

면 하나에 같은 방향 면이 겹치면(같은 좌표) 깜빡이므로 겹치는 상자는 좌표를 조금씩 엇갈린다.
텍스처는 블록과 같은 밀도(모델 1 = 텍셀 1)로 면 크기만큼 잘라 쓴다 — 늘어나 보이지 않게.
"""
import importlib.util
import json
import math
import pathlib
import random

from PIL import Image

HERE = pathlib.Path(__file__).resolve().parent
TEX = HERE / 'textures'
MODEL = HERE / 'model'
TEX.mkdir(exist_ok=True)
MODEL.mkdir(exist_ok=True)

# 상점 머리 꾸미기의 미리보기 렌더러·display 계산을 그대로 쓴다
_spec = importlib.util.spec_from_file_location('headwear_draw', HERE.parent / 'headwear' / 'draw.py')
headwear = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(headwear)

ALL_FACES = ('north', 'east', 'south', 'west', 'up', 'down')
SIDES = ('north', 'east', 'south', 'west')
NS = 'log_servermod:item/'


# ================================================================== 상자
def face_size(face, frm, to):
    dx, dy, dz = (to[i] - frm[i] for i in range(3))
    return {'north': (dx, dy), 'south': (dx, dy), 'east': (dz, dy), 'west': (dz, dy),
            'up': (dx, dz), 'down': (dx, dz)}[face]


def box(frm, to, tex, faces=ALL_FACES, rotation=None, emission=0, shade=True, offset=(0, 0), uv=None):
    """tex 는 텍스처 이름 하나, 또는 {면: 이름}. uv 를 안 주면 면 크기만큼(모델 1 = 텍셀 1) offset 에서 잘라 쓴다."""
    el = {'from': [round(v, 3) for v in frm], 'to': [round(v, 3) for v in to], 'faces': {}}
    for f in faces:
        name = tex[f] if isinstance(tex, dict) else tex
        if uv:
            u = uv
        else:
            w, h = face_size(f, frm, to)
            u0, v0 = offset
            u = [u0, v0, min(16, u0 + w), min(16, v0 + h)]
        el['faces'][f] = {'uv': [round(v, 3) for v in u], 'texture': '#' + name}
    if rotation:
        el['rotation'] = rotation
    if emission:
        el['light_emission'] = emission
    if not shade:
        el['shade'] = False
    return el


def ring(x0, x1, z0, z1, y0, y1, thick, tex, **kw):
    """사각 고리(앞·뒤·왼·오른 판) — 바깥 x0~x1, z0~z1, 두께 thick."""
    return [
        box([x0, y0, z0], [x1, y1, z0 + thick], tex, **kw),
        box([x0, y0, z1 - thick], [x1, y1, z1], tex, **kw),
        box([x0, y0, z0 + thick], [x0 + thick, y1, z1 - thick], tex, **kw),
        box([x1 - thick, y0, z0 + thick], [x1, y1, z1 - thick], tex, **kw),
    ]


def segment(p, q, width, depth, tex, **kw):
    """xy 평면의 선분 p→q 를 굵기 width·깊이 depth(z) 의 상자로 — p 를 축으로 z 회전."""
    dx, dy = q[0] - p[0], q[1] - p[1]
    length = math.hypot(dx, dy)
    angle = math.degrees(math.atan2(-dx, dy))
    z0, z1 = depth
    rot = {'origin': [round(p[0], 3), round(p[1], 3), 8], 'axis': 'z', 'angle': round(angle, 3)}
    return box([p[0] - width / 2, p[1], z0], [p[0] + width / 2, p[1] + length, z1], tex, rotation=rot, **kw)


# ================================================================== 좌우 대칭 검사
def mirror(el):
    a, b = el['from'], el['to']
    out = {'from': [round(16 - b[0], 3), a[1], a[2]], 'to': [round(16 - a[0], 3), b[1], b[2]]}
    rot = el.get('rotation')
    if rot:
        angle = rot['angle'] if rot['axis'] == 'x' else -rot['angle']
        out['rotation'] = (round(16 - rot['origin'][0], 3), rot['origin'][1], rot['origin'][2], rot['axis'], round(angle, 3))
    return out


def shape_key(el):
    rot = el.get('rotation')
    key_rot = (rot['origin'][0], rot['origin'][1], rot['origin'][2], rot['axis'], round(rot['angle'], 3)) if rot else None
    return tuple(el['from']), tuple(el['to']), key_rot


def mirror_key(el):
    m = mirror(el)
    return tuple(m['from']), tuple(m['to']), m.get('rotation')


def assert_symmetric(name, elements):
    keys = sorted(map(repr, (shape_key(e) for e in elements)))
    mirrored = sorted(map(repr, (mirror_key(e) for e in elements)))
    assert keys == mirrored, name + ' 모델이 좌우 대칭이 아닙니다'


def check_range(name, elements):
    for el in elements:
        for v in el['from'] + el['to']:
            assert -16 <= v <= 32, '%s: 좌표 %s 가 -16~32 밖' % (name, v)


# ================================================================== 그림
def rgb(c, d=0):
    return tuple(max(0, min(255, v + d)) for v in c) + (255,)


def noise(base, var, seed, size=16):
    rng = random.Random(seed)
    im = Image.new('RGBA', (size, size))
    px = im.load()
    for y in range(size):
        for x in range(size):
            px[x, y] = rgb(base, rng.randint(-var, var))
    return im


def felt(base, seed):
    """펠트 — 고른 바탕에 조금 어두운 결."""
    im = noise(base, 7, seed)
    px = im.load()
    rng = random.Random(seed + 1)
    for _ in range(18):
        x, y = rng.randrange(16), rng.randrange(16)
        px[x, y] = rgb(base, -22)
    return im


def fur(seed, base=(246, 246, 242)):
    """털 — 흰 바탕에 덩어리진 그늘과 밝은 털끝."""
    rng = random.Random(seed)
    im = noise(base, 4, seed)
    px = im.load()
    for _ in range(14):
        cx, cy, r = rng.randrange(16), rng.randrange(16), rng.choice([1, 1, 2])
        shade = rng.choice([-16, -24, -10])
        for dx in range(-r, r + 1):
            for dy in range(-r, r + 1):
                if dx * dx + dy * dy <= r * r:
                    px[(cx + dx) % 16, (cy + dy) % 16] = rgb((222, 228, 236), shade + 16)
    for _ in range(16):
        px[rng.randrange(16), rng.randrange(16)] = (255, 255, 255, 255)
    return im


def knit(base, seed):
    """뜨개 — 두 칸 폭 코 줄(왼쪽 밝고 오른쪽 어둡게), 두 줄마다 살짝 어두운 이음 줄."""
    rng = random.Random(seed)
    im = Image.new('RGBA', (16, 16))
    px = im.load()
    for y in range(16):
        for x in range(16):
            d = 10 if x % 2 == 0 else -6
            if y % 2 == 1:
                d -= 8
            px[x, y] = rgb(base, d + rng.randint(-3, 3))
    return im


def rib(base, seed):
    """접어 올린 단의 고무뜨개 — 세로 골이 뚜렷하게."""
    rng = random.Random(seed)
    im = Image.new('RGBA', (16, 16))
    px = im.load()
    for y in range(16):
        for x in range(16):
            px[x, y] = rgb(base, (10 if x % 2 == 0 else -16) + rng.randint(-3, 3))
    return im


def nordic(base, pattern, seed):
    """털모자 가운데 띠 — 위아래 한 줄 테두리 사이에 다이아몬드·점 무늬(4칸마다, 좌우가 이어진다)."""
    im = knit(base, seed)
    px = im.load()
    white = rgb(pattern)
    # 0: 테두리, 1: 점, 2~4: 다이아몬드, 5: 점, 6: 테두리 — 띠 높이 7 텍셀
    motif = [
        '####',
        '.#..',
        '..#.',
        '.###',
        '..#.',
        '.#..',
        '####',
    ]
    for y, row in enumerate(motif):
        for x in range(16):
            if row[x % 4] == '#':
                px[x, y] = white
    return im


def bark(base, seed):
    """뿔 — 세로 결."""
    rng = random.Random(seed)
    im = Image.new('RGBA', (16, 16))
    px = im.load()
    cols = [rng.randint(-12, 12) for _ in range(16)]
    for y in range(16):
        for x in range(16):
            px[x, y] = rgb(base, cols[x] + rng.randint(-4, 4))
    return im


def solid(color):
    return Image.new('RGBA', (16, 16), rgb(color))


def sparkle_strip(base, glints, frames=8, seed=0):
    """얼음 — 몇 칸이 차례로 반짝인다(애니메이션 띠). 첫 장은 미리보기용."""
    rng = random.Random(seed)
    points = [(rng.randrange(16), rng.randrange(16)) for _ in range(glints)]
    still = noise(base, 6, seed)
    strip = Image.new('RGBA', (16, 16 * frames))
    for f in range(frames):
        im = still.copy()
        px = im.load()
        for i, (x, y) in enumerate(points):
            phase = (i * 3 + f) % frames
            if phase == 0:
                px[x, y] = (255, 255, 255, 255)
                for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)):
                    px[(x + dx) % 16, (y + dy) % 16] = rgb(base, 40)
            elif phase == 1:
                px[x, y] = rgb(base, 50)
        strip.paste(im, (0, 16 * f))
    return strip, still


# ================================================================== 산타 모자
# 흰 털 테가 머리를 두르고, 빨간 고깔이 층층이 좁아지며 뒤로 기운다. 끝은 뒤로 꺾여 늘어지고 흰 방울.
# 처지는 쪽을 옆이 아니라 뒤로 둔 건 좌우 대칭을 지키려고.
SANTA_LAYERS = 8
SANTA_STEP = 1.5


def segment_yz(p, q, width, depth, tex, **kw):
    """yz 평면(옆에서 보이는 면)의 선분 p→q(각각 (y, z))를 x 폭 width·두께 depth 상자로 — p 를 축으로 x 회전."""
    dy, dz = q[0] - p[0], q[1] - p[1]
    length = math.hypot(dy, dz)
    angle = math.degrees(math.atan2(dz, dy))
    rot = {'origin': [8, round(p[0], 3), round(p[1], 3)], 'axis': 'x', 'angle': round(angle, 3)}
    return box([8 - width / 2, p[0], p[1] - depth / 2], [8 + width / 2, p[0] + length, p[1] + depth / 2], tex,
               rotation=rot, **kw)


def pompom(cx, cy, cz, r, tex):
    """털 방울 — 가운데 정육면체에 세 방향 판을 덧대 팔각으로 둥글게. 같은 면이 겹치지 않게 크기를 엇갈린다."""
    core, flat = r * 0.78, r * 0.52
    return [
        box([cx - core, cy - core, cz - core], [cx + core, cy + core, cz + core], tex),
        box([cx - r, cy - flat, cz - flat], [cx + r, cy + flat, cz + flat], tex, offset=(3, 2)),
        box([cx - flat, cy - r, cz - flat * 0.98], [cx + flat, cy + r, cz + flat * 0.98], tex, offset=(5, 4)),
        box([cx - flat * 0.96, cy - flat * 0.96, cz - r], [cx + flat * 0.96, cy + flat * 0.96, cz + r], tex, offset=(7, 6)),
    ]


def santa_elements():
    els = ring(-0.4, 16.4, -0.4, 16.4, 12.6, 15.8, 0.8, 'fur')
    top = 15.8
    for i in range(SANTA_LAYERS):
        hw = 7.4 - i * 0.78
        cz = 8 + i * 0.62
        y0, y1 = top + i * SANTA_STEP, top + (i + 1) * SANTA_STEP
        els.append(box([8 - hw, y0, cz - hw], [8 + hw, y1, cz + hw], 'santa_red',
                       faces=('north', 'east', 'south', 'west', 'up'), offset=(i, i * 2 % 7)))
    peak = (top + SANTA_LAYERS * SANTA_STEP, 8 + (SANTA_LAYERS - 1) * 0.62)     # 고깔 꼭대기 (y, z)
    bend = (peak[0] - 0.4, peak[1] + 3.6)
    drop = (bend[0] - 3.4, bend[1] + 2.0)
    els.append(segment_yz((peak[0] - 1.4, peak[1] - 0.6), bend, 3.0, 3.0, 'santa_red'))
    els.append(segment_yz(bend, drop, 2.4, 2.4, 'santa_red'))
    els += pompom(8, drop[0] - 1.0, drop[1] + 0.4, 2.4, 'fur')
    return els


# ================================================================== 방울 털모자
# 두툼하게 접어 올린 고무뜨개 단 + 다이아몬드 무늬 띠 + 둥근 정수리 + 커다란 털 방울.
def beanie_elements():
    els = ring(-0.6, 16.6, -0.6, 16.6, 10.8, 14.4, 1.0, 'beanie_rib')
    # 무늬 띠 — 옆면에만 무늬, 윗면은 그냥 뜨개
    band = {f: 'beanie_band' for f in SIDES}
    band['up'] = 'beanie_knit'
    els.append(box([0.2, 14.4, 0.2], [15.8, 17.6, 15.8], band, faces=('north', 'east', 'south', 'west', 'up')))
    for x0, y0, y1 in ((1.0, 17.6, 19.2), (2.4, 19.2, 20.4), (4.3, 20.4, 21.0)):
        els.append(box([x0, y0, x0], [16 - x0, y1, 16 - x0], 'beanie_knit',
                       faces=('north', 'east', 'south', 'west', 'up')))
    els += pompom(8, 23.8, 8, 3.4, 'pompom')
    return els


# ================================================================== 루돌프 머리띠
# 빨간 띠 위에 갈래진 갈색 뿔 둘(밑동에 금방울), 그리고 코끝에 빨간 불빛.
# 뿔은 앞에서 보이는 평면(xy)에 그린 선분들 — 왼쪽을 그리고 오른쪽은 거울로.
ANTLER_DEPTH = (7.2, 8.8)
TINE_DEPTH = (7.35, 8.65)
LEFT_ANTLER = [
    # (시작, 끝, 굵기, 깊이)
    ((4.4, 16.0), (3.0, 19.8), 1.7, ANTLER_DEPTH),
    ((3.0, 19.8), (1.6, 23.4), 1.4, (7.25, 8.75)),
    ((1.6, 23.4), (2.0, 26.4), 1.1, TINE_DEPTH),
    ((3.0, 19.8), (5.6, 22.6), 1.1, (7.3, 8.7)),        # 안쪽 갈래(아래)
    ((1.9, 22.6), (4.2, 25.6), 1.0, (7.4, 8.6)),      # 안쪽 갈래(위)
    ((2.6, 18.4), (0.2, 20.2), 1.0, (7.45, 8.55)),      # 바깥 갈래
]
NOSE = 'nose'


def antler_elements(nose=True):
    els = [
        box([-0.2, 15.4, 7.2], [16.2, 16.2, 8.8], 'band'),                       # 위
        box([-0.2, 10.6, 7.2], [0.6, 15.4, 8.8], 'band', faces=('north', 'west', 'south', 'down')),
        box([15.4, 10.6, 7.2], [16.2, 15.4, 8.8], 'band', faces=('north', 'east', 'south', 'down')),
    ]
    for p, q, width, depth in LEFT_ANTLER:
        els.append(segment(p, q, width, depth, 'antler'))
        els.append(segment((16 - p[0], p[1]), (16 - q[0], q[1]), width, depth, 'antler'))
    # 마디 — 꺾이는 곳의 틈을 메운다
    for x, y, s in ((3.0, 19.8, 0.9), (1.6, 23.4, 0.75)):
        els.append(box([x - s, y - s, 7.15], [x + s, y + s, 8.85], 'antler'))
        els.append(box([16 - x - s, y - s, 7.15], [16 - x + s, y + s, 8.85], 'antler'))
    # 금방울 — 뿔 밑동 앞
    for x in (4.4, 11.6):
        els += [
            box([x - 1.1, 14.6, 5.6], [x + 1.1, 16.8, 7.2], 'bell'),
            box([x - 0.5, 16.8, 6.1], [x + 0.5, 17.3, 6.7], 'bell_dark'),
            box([x - 1.25, 14.6, 5.45], [x + 1.25, 15.0, 7.25], 'bell_dark'),
        ]
    if nose:
        # 코 — 얼굴 가운데(눈 아래 줄). 스스로 빛난다. 바깥 레이어 면(z 0.8)과 같은 면이 없게 앞뒤로 걸친다
        els += [
            box([6.8, 4.8, -0.6], [9.2, 6.6, 1.5], NOSE, emission=15, shade=False),
            box([7.2, 4.4, -0.4], [8.8, 7.0, 1.5], NOSE, emission=15, shade=False, offset=(2, 2)),
            box([7.2, 4.9, -0.9], [8.8, 6.5, 1.5], NOSE, emission=15, shade=False, offset=(4, 4)),
        ]
    return els


# ================================================================== 눈꽃 왕관
# 둥근 얼음 고리(12조각) 둘레에 고드름 12개(앞쪽일수록 길게), 앞에는 큰 여섯 갈래 눈꽃.
# 얼음은 스스로 빛나고 몇 칸이 차례로 반짝인다(애니메이션).
CROWN_R = 6.6
CROWN_Y = (15.3, 16.9)


def crown_elements():
    y0, y1 = CROWN_Y
    r, t = CROWN_R, 1.1
    half = 2 * math.pi * r / 24 + 0.2
    els = []
    # 고리 — 동서남북 네 조각을 기준으로 -30·0·30 도
    bases = {
        'north': ([8 - half, y0, 8 - r - t / 2], [8 + half, y1, 8 - r + t / 2]),
        'south': ([8 - half, y0, 8 + r - t / 2], [8 + half, y1, 8 + r + t / 2]),
        'east': ([8 + r - t / 2, y0, 8 - half], [8 + r + t / 2, y1, 8 + half]),
        'west': ([8 - r - t / 2, y0, 8 - half], [8 - r + t / 2, y1, 8 + half]),
    }
    for frm, to in bases.values():
        for angle in (-30, 0, 30):
            rot = {'origin': [8, y0, 8], 'axis': 'y', 'angle': angle} if angle else None
            els.append(box(frm, to, 'ice', rotation=rot, emission=9))
    # 고드름 — 북쪽(앞)을 기준으로 둘레 30 도마다. 앞 가운데는 눈꽃이 서서 건너뛴다.
    # 높이: 앞에서 뒤로 갈수록 낮게(왕관 앞이 높은 모양). 각도 0 이 앞, ±180 이 뒤.
    for base, step in (('north', 0), ('east', -90), ('south', 180), ('west', 90)):
        for angle in (-30, 0, 30):
            around = (step + angle) % 360
            if around > 180:
                around -= 360
            if around == 0:
                continue
            k = abs(around) / 180                         # 0 앞 → 1 뒤
            top = y1 + 5.2 - 3.4 * k
            el_frm, el_to = spire(base, top)
            for frm, to in zip(el_frm, el_to):
                rot = {'origin': [8, y0, 8], 'axis': 'y', 'angle': angle} if angle else None
                els.append(box(frm, to, 'ice_light', rotation=rot, emission=12))
    els += snowflake()
    return els


def spire(base, top):
    """한 방향(base)의 고드름 두 마디 — 아래 굵게, 끝은 가늘게."""
    y1 = CROWN_Y[1]
    r = CROWN_R
    mid = y1 + (top - y1) * 0.6
    sizes = ((0.6, y1, mid), (0.32, mid, top))
    frm, to = [], []
    for s, lo, hi in sizes:
        if base == 'north':
            frm.append([8 - s, lo, 8 - r - s]); to.append([8 + s, hi, 8 - r + s])
        elif base == 'south':
            frm.append([8 - s, lo, 8 + r - s]); to.append([8 + s, hi, 8 + r + s])
        elif base == 'east':
            frm.append([8 + r - s, lo, 8 - s]); to.append([8 + r + s, hi, 8 + s])
        else:
            frm.append([8 - r - s, lo, 8 - s]); to.append([8 - r + s, hi, 8 + s])
    return frm, to


def snowflake():
    """앞 가운데의 여섯 갈래 눈꽃 — 앞에서 보이는 평면(xy). 세로 막대와 비스듬한 막대의 깊이를 엇갈려
    가운데에서 깜빡이지 않게 한다(비스듬한 둘이 겹치는 곳은 가운데 보석이 앞뒤로 덮는다)."""
    cx, cy = 8.0, 21.8
    arm, w = 3.9, 1.0
    zc = 8 - CROWN_R
    els = []
    for angle in (0, 60, -60):
        dz = 0.4 if angle == 0 else 0.45
        rot = {'origin': [cx, cy, zc], 'axis': 'z', 'angle': angle} if angle else None
        els.append(box([cx - w / 2, cy - arm, zc - dz], [cx + w / 2, cy + arm, zc + dz], 'ice_light',
                       rotation=rot, emission=14))
    # 갈래 끝마다 작은 가지 둘(팔 방향 ±55 도)
    for direction in (0, 60, 120, 180, 240, 300):
        a = math.radians(direction)
        bx, by = cx - math.sin(a) * arm * 0.62, cy + math.cos(a) * arm * 0.62
        for spread in (55, -55):
            angle = direction + spread
            angle = (angle + 180) % 360 - 180
            rot = {'origin': [round(bx, 3), round(by, 3), zc], 'axis': 'z', 'angle': round(angle, 3)}
            els.append(box([bx - 0.32, by, zc - 0.36], [bx + 0.32, by + 1.6, zc + 0.36], 'ice_light',
                           rotation=rot, emission=14))
    # 가운데 보석
    els.append(box([cx - 1.0, cy - 1.0, zc - 0.6], [cx + 1.0, cy + 1.0, zc + 0.6], 'ice_core', emission=15))
    return els


# ================================================================== 만들기
def write_model(name, elements, textures, display_from=None):
    model = {
        'textures': dict({k: NS + v for k, v in textures.items()}, particle=NS + next(iter(textures.values()))),
        'elements': elements,
        'display': headwear.display_for(display_from or elements),
    }
    (MODEL / (name + '.json')).write_text(json.dumps(model, indent=2) + '\n', encoding='utf-8', newline='\n')


def preview(name, elements, images):
    head, head_tex = headwear.head_preview_parts()
    tex = dict(head_tex, **{'#' + k: v for k, v in images.items()})
    views = [(-35, 25), (0, 4), (-90, 6), (145, 20)]
    row = Image.new('RGBA', (330 * len(views) + 10, 380), (54, 57, 63, 255))
    for j, (yaw, pitch) in enumerate(views):
        row.alpha_composite(headwear.render([head] + elements, tex, yaw, pitch, size=360, zoom=10.5,
                                            center=(8, 13, 8)), (j * 330 - 5, 10))
    row.convert('RGB').save(HERE / ('preview_%s.png' % name))


def main():
    images = {
        'santa_red': felt((190, 28, 40), 11),
        'fur': fur(12),
        'pompom': fur(13, base=(250, 250, 248)),
        'beanie_knit': knit((38, 60, 118), 21),
        'beanie_band': nordic((38, 60, 118), (240, 242, 246), 22),
        'beanie_rib': rib((232, 228, 218), 23),
        'band': felt((176, 26, 36), 31),
        'antler': bark((128, 88, 54), 32),
        'bell': noise((238, 188, 52), 8, 33),
        'bell_dark': solid((170, 120, 22)),
        'nose': noise((255, 46, 46), 6, 34),
    }
    ice_strip, ice = sparkle_strip((196, 226, 246), 6, seed=41)
    light_strip, light = sparkle_strip((226, 244, 255), 5, seed=42)
    core_strip, core = sparkle_strip((150, 214, 255), 3, seed=43)
    images.update({'ice': ice, 'ice_light': light, 'ice_core': core})

    strips = {'ice': ice_strip, 'ice_light': light_strip, 'ice_core': core_strip}
    for key, im in images.items():
        (strips.get(key) or im).save(TEX / ('winter_' + key + '.png'))

    def textures(keys):
        return {k: 'winter_' + k for k in keys}

    santa = santa_elements()
    beanie = beanie_elements()
    antlers = antler_elements(nose=True)
    antlers_icon = antler_elements(nose=False)
    crown = crown_elements()

    for name, els in (('santa_hat', santa), ('pompom_beanie', beanie), ('reindeer_headband', antlers),
                      ('snowflake_crown', crown)):
        assert_symmetric(name, els)
        check_range(name, els)

    write_model('santa_hat', santa, textures(['santa_red', 'fur']))
    write_model('pompom_beanie', beanie, textures(['beanie_knit', 'beanie_band', 'beanie_rib', 'pompom']))
    antler_tex = textures(['band', 'antler', 'bell', 'bell_dark', 'nose'])
    write_model('reindeer_headband', antlers, antler_tex, display_from=antlers_icon)
    # 손·화면 속·바닥에서는 코 없이(머리가 없으면 코만 허공에 뜬다) — install.py 가 고른다
    write_model('reindeer_headband_icon', antlers_icon, textures(['band', 'antler', 'bell', 'bell_dark']))
    write_model('snowflake_crown', crown, textures(['ice', 'ice_light', 'ice_core']))

    preview('santa_hat', santa, images)
    preview('pompom_beanie', beanie, images)
    preview('reindeer_headband', antlers, images)
    preview('snowflake_crown', crown, images)

    print('생성: textures/ model/ preview_*.png — 요소 수', {n: len(e) for n, e in (
        ('santa_hat', santa), ('pompom_beanie', beanie), ('reindeer_headband', antlers), ('snowflake_crown', crown))})


if __name__ == '__main__':
    main()
