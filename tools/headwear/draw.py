# -*- coding: utf-8 -*-
"""머리 코스메틱 — 천사 고리, 왕관, 동물 귀 머리띠 3종. 텍스처·모델 생성 + 미리보기.

    cd tools/headwear
    python draw.py       # textures/, model/, preview_*.png 생성
    python install.py    # src/main/resources 로 복사

좌표 기준은 프로펠러 모자(tools/hat)와 같다:
  머리 칸 아이템은 모델(0~16)을 0.625배로 줄여 머리 중심에 맞춘다 → 머리는 모델 좌표 1.6~14.4.
  스킨 바깥 레이어는 0.8~15.2 — 여기와 면이 겹치면 깜빡인다(모자에서 겪음). 그래서 전부
  머리 위(y > 15.2)나 바깥 레이어 밖에 놓는다. 모델 north 면이 플레이어의 정면, +x 가 오른쪽.

26.2 모델 요소는 자유 각도 회전과 발광(light_emission)을 지원한다(javap 로 확인:
CuboidModelElement 의 light_emission, 회전 각도 제한 문자열 없음). 천사 고리는 이 둘을 쓴다.

손·바닥·액자·인벤토리 칸에서는 모델이 머리 위에 떠 있어서(y 15 이상) 그대로면 한쪽으로
치우쳐 보인다. 상황마다 모델 중심을 가운데로 옮기고 크기를 맞추는 display 값을 계산해 넣는다.
머리(head)에는 display 를 두지 않는다 — 기본값이어야 머리에 제대로 씌워진다.
"""
import json
import math
import pathlib

from PIL import Image, ImageDraw

HERE = pathlib.Path(__file__).resolve().parent
TEX = HERE / 'textures'
MODEL = HERE / 'model'
TEX.mkdir(exist_ok=True)
MODEL.mkdir(exist_ok=True)

ALL_FACES = ('north', 'east', 'south', 'west', 'up', 'down')


# ================================================================== 공통: 팔레트 텍스처
# 16x16 텍스처를 4x4 칸 16개로 나눠 칸마다 한 색. 면은 칸 안쪽 UV 를 써서 한 색으로 칠해진다.
# 음영은 게임이 면 방향마다 알아서 넣는다(윗면 밝게, 옆면 어둡게).
def palette_texture(colors):
    im = Image.new('RGBA', (16, 16), (0, 0, 0, 0))
    d = ImageDraw.Draw(im)
    for i, c in enumerate(colors):
        col, row = i % 4, i // 4
        d.rectangle([col * 4, row * 4, col * 4 + 3, row * 4 + 3], fill=c + (255,))
    return im


def swatch(i):
    col, row = i % 4, i // 4
    return [col * 4 + 1, row * 4 + 1, col * 4 + 3, row * 4 + 3]    # 칸 안쪽 — 이웃 색이 번지지 않게


def box(frm, to, color, faces=ALL_FACES, rotation=None, emission=0, shade=True, texture='#tex', uv=None):
    el = {
        'from': [round(v, 3) for v in frm],
        'to': [round(v, 3) for v in to],
        'faces': {f: {'uv': uv if uv else swatch(color), 'texture': texture} for f in faces},
    }
    if rotation:
        el['rotation'] = rotation
    if emission:
        el['light_emission'] = emission
    if not shade:
        el['shade'] = False
    return el


# ================================================================== 천사 고리
# 머리 꼭대기(14.4)에서 5칸(3픽셀) 위에 뜬 금빛 고리. 12조각을 30도씩 돌려 원을 만든다.
# 회전 각은 -30/0/30 만 쓴다 — 동서남북 네 조각을 기준으로 좌우로 30도씩.
# 스스로 빛나고(light_emission 15, 음영 없음) 밝기가 천천히 오르내린다(애니메이션 텍스처).
HALO_Y = (19.2, 20.0)
HALO_R = 5.2            # 고리 반지름 (머리 반폭 6.4 보다 조금 작게)
HALO_T = 1.0            # 고리 굵기
HALO_L = 2 * math.pi * HALO_R / 12 + 0.35     # 조각 길이 — 살짝 겹쳐 틈이 안 보이게
HALO_FRAMES = 8


def halo_elements():
    y0, y1 = HALO_Y
    r, t, half = HALO_R, HALO_T, HALO_L / 2
    bases = {
        'south': ([8 - half, y0, 8 + r - t / 2], [8 + half, y1, 8 + r + t / 2]),
        'north': ([8 - half, y0, 8 - r - t / 2], [8 + half, y1, 8 - r + t / 2]),
        'east': ([8 + r - t / 2, y0, 8 - half], [8 + r + t / 2, y1, 8 + half]),
        'west': ([8 - r - t / 2, y0, 8 - half], [8 - r + t / 2, y1, 8 + half]),
    }
    elements = []
    for frm, to in bases.values():
        for angle in (-30, 0, 30):
            rotation = {'origin': [8, y0, 8], 'axis': 'y', 'angle': angle} if angle else None
            elements.append(box(frm, to, 0, rotation=rotation, emission=15, shade=False,
                                uv=[0, 0, 16, 16]))
    return elements


def halo_texture():
    """밝기만 다른 프레임 여러 장. 게임이 사이를 보간해 부드럽게 숨 쉬듯 빛난다."""
    frames = []
    for i in range(HALO_FRAMES):
        k = 0.5 + 0.5 * math.cos(2 * math.pi * i / HALO_FRAMES)       # 1 → 0 → 1
        base = (255, 206 + int(30 * k), 70 + int(120 * k))
        im = Image.new('RGBA', (16, 16), base + (255,))
        frames.append(im)
    strip = Image.new('RGBA', (16, 16 * HALO_FRAMES))
    for i, f in enumerate(frames):
        strip.paste(f, (0, 16 * i))
    return strip, frames[0]


# ================================================================== 왕관
# 머리 위에 얹는 작은 금관. 머리보다 좁게(2.4~13.6) 앉혀서 바깥 레이어와 만나지 않는다.
GOLD, GOLD_LIGHT, GOLD_DARK, RUBY, SAPPHIRE, EMERALD, PEARL = range(7)
CROWN_COLORS = [(236, 178, 36), (255, 224, 96), (176, 118, 18),
                (214, 34, 48), (48, 96, 224), (40, 176, 76), (250, 246, 236)]


def crown_elements():
    y0, y1 = 15.4, 17.8             # 띠
    a, b, w = 2.4, 13.6, 0.8        # 바깥 모서리, 벽 두께
    els = [
        box([a, y0, a], [b, y1, a + w], GOLD),              # 앞 (north)
        box([a, y0, b - w], [b, y1, b], GOLD),              # 뒤
        box([a, y0, a + w], [a + w, y1, b - w], GOLD),      # 왼쪽 (west)
        box([b - w, y0, a + w], [b, y1, b - w], GOLD),      # 오른쪽
        # 아래 테 — 한 칸 넓고 어둡게, 띠가 머리에 얹힌 받침처럼
        box([a - 0.2, y0, a - 0.2], [b + 0.2, y0 + 0.6, a + w], GOLD_DARK),
        box([a - 0.2, y0, b - w], [b + 0.2, y0 + 0.6, b + 0.2], GOLD_DARK),
        box([a - 0.2, y0, a + w], [a + w, y0 + 0.6, b - w], GOLD_DARK),
        box([b - w, y0, a + w], [b + 0.2, y0 + 0.6, b - w], GOLD_DARK),
    ]
    # 뾰족한 끝: 네 모서리 + 네 변 가운데(조금 더 높게). 끝마다 작은 구슬.
    tips = []
    for x0, z0 in ((a, a), (b - 1.6, a), (a, b - 1.6), (b - 1.6, b - 1.6)):
        tips.append((x0, z0, 1.6, 1.6, 20.2))
    tips += [(7.2, a, 1.6, w, 20.8), (7.2, b - w, 1.6, w, 20.8),
             (a, 7.2, w, 1.6, 20.8), (b - w, 7.2, w, 1.6, 20.8)]
    for x0, z0, dx, dz, top in tips:
        els.append(box([x0, y1, z0], [x0 + dx, top, z0 + dz], GOLD_LIGHT))
        cx, cz = x0 + dx / 2, z0 + dz / 2
        els.append(box([cx - 0.5, top, cz - 0.5], [cx + 0.5, top + 0.8, cz + 0.5], PEARL))
    # 보석: 앞 루비, 옆 사파이어, 뒤 에메랄드 — 띠에서 살짝 튀어나오게
    els += [
        box([7.0, 16.0, a - 0.4], [9.0, 17.4, a], RUBY),
        box([a - 0.4, 16.2, 7.3], [a, 17.2, 8.7], SAPPHIRE),
        box([b, 16.2, 7.3], [b + 0.4, 17.2, 8.7], SAPPHIRE),
        box([7.3, 16.2, b], [8.7, 17.2, b + 0.4], EMERALD),
    ]
    return els


# ================================================================== 동물 귀 머리띠
# 머리 위를 가로지르는 띠 + 양옆으로 내려오는 띠 + 귀 두 개.
#
# 처음 판(0.14.0)은 게임에서 보니 살짝 컸다(사용자). 띠를 얇게(0.8 → 0.6) 머리에 바짝 붙이고
# (옆 띠 바깥면 -0.4 → 0.0), 귀는 밑동을 기준으로 EAR_SCALE 배 줄였다.
# 옆 띠 안쪽 면은 0.6 / 15.4 — 바깥 레이어(0.8~15.2)와 0.2 떨어져 있어 겹치지 않는다.
FUR, INNER, TIP, BAND = range(4)
BAND_TOP = 16.0         # 띠 윗면 = 귀가 서는 자리
EAR_SCALE = 0.88


def band_elements():
    return [
        box([0.0, 15.4, 7.4], [16.0, BAND_TOP, 8.6], BAND),     # 위
        box([0.0, 11.2, 7.4], [0.6, 15.4, 8.6], BAND),          # 왼쪽
        box([15.4, 11.2, 7.4], [16.0, 15.4, 8.6], BAND),        # 오른쪽
    ]


def shrink(elements, cx, base=16.2):
    """귀 요소들을 밑동 가운데(cx, base, 8)를 기준으로 EAR_SCALE 배 줄여 띠 위(BAND_TOP)에 세운다."""
    def move(p):
        return [round(cx + (p[0] - cx) * EAR_SCALE, 3),
                round(BAND_TOP + (p[1] - base) * EAR_SCALE, 3),
                round(8 + (p[2] - 8) * EAR_SCALE, 3)]

    out = []
    for el in elements:
        el = dict(el, **{'from': move(el['from']), 'to': move(el['to'])})
        if 'rotation' in el:
            el['rotation'] = dict(el['rotation'], origin=move(el['rotation']['origin']))
        out.append(el)
    return out


def stepped_ear(cx, rows, inner_rows, tip=None, z=(7.4, 8.6)):
    """계단식 삼각형 귀. rows = [(폭, 아래, 위)], 앞면(north)에 안쪽 색 판을 덧댄다."""
    els = []
    for width, lo, hi in rows:
        els.append(box([cx - width / 2, lo, z[0]], [cx + width / 2, hi, z[1]], FUR))
    for width, lo, hi in inner_rows:
        els.append(box([cx - width / 2, lo, z[0] - 0.1], [cx + width / 2, hi, z[0]], INNER,
                       faces=('north',)))
    if tip:
        width, lo, hi = tip
        els.append(box([cx - width / 2, lo, z[0]], [cx + width / 2, hi, z[1]], TIP))
    return els


def cat_elements():
    rows = [(4.0, 16.2, 17.4), (2.8, 17.4, 18.6), (1.6, 18.6, 19.8)]
    inner = [(2.4, 16.2, 17.4), (1.2, 17.4, 18.4)]
    return (band_elements()
            + shrink(stepped_ear(4.4, rows, inner), 4.4)
            + shrink(stepped_ear(11.6, rows, inner), 11.6))


def fox_elements():
    rows = [(4.8, 16.2, 17.6), (3.6, 17.6, 19.0), (2.2, 19.0, 20.4)]
    inner = [(3.0, 16.2, 17.6), (1.8, 17.6, 18.8)]
    tip = (1.0, 20.4, 21.4)
    return (band_elements()
            + shrink(stepped_ear(4.2, rows, inner, tip), 4.2)
            + shrink(stepped_ear(11.8, rows, inner, tip), 11.8))


def rabbit_elements():
    """길쭉한 귀 두 개. 바깥쪽으로 12도 벌린다(+x 가 오른쪽이므로 왼귀 +, 오른귀 -)."""
    els = band_elements()
    for cx, angle in ((4.8, 12), (11.2, -12)):
        rot = {'origin': [cx, 16.2, 8], 'axis': 'z', 'angle': angle}
        els += shrink([
            box([cx - 1.1, 16.2, 7.3], [cx + 1.1, 23.2, 8.7], FUR, rotation=rot),
            box([cx - 0.7, 23.2, 7.3], [cx + 0.7, 24.0, 8.7], FUR, rotation=rot),
            box([cx - 0.5, 17.0, 7.2], [cx + 0.5, 22.4, 7.3], INNER, faces=('north',), rotation=rot),
        ], cx)
    return els


EARS = {
    'cat_ears': ('고양이', cat_elements,
                 [(44, 42, 52), (244, 150, 172), (44, 42, 52), (30, 28, 36)]),
    'rabbit_ears': ('토끼', rabbit_elements,
                    [(242, 240, 238), (250, 172, 192), (242, 240, 238), (230, 226, 222)]),
    'fox_ears': ('여우', fox_elements,
                 [(234, 118, 38), (248, 240, 228), (40, 30, 30), (200, 90, 30)]),
}


# ================================================================== display (손·바닥·액자·인벤토리)
# block/block 의 값에서 시작해, 모델 중심을 원점으로 옮기고 크기를 블록만 하게 맞춘다.
# ItemTransform 은 (v - 0.5) 를 크기 → 회전(X·Y·Z 순) → 이동 순으로 옮긴다. 그래서 중심 c 를
# 원점에 두려면 이동 = 기본 이동 - R·S·(c - 8) 이다(픽셀 단위).
BLOCK_DISPLAY = {
    'gui': ([30, 225, 0], [0, 0, 0], 0.625),
    'ground': ([0, 0, 0], [0, 3, 0], 0.25),
    'fixed': ([0, 0, 0], [0, 0, 0], 0.5),
    'thirdperson_righthand': ([75, 45, 0], [0, 2.5, 0], 0.375),
    'firstperson_righthand': ([0, 45, 0], [0, 0, 0], 0.40),
    'firstperson_lefthand': ([0, 225, 0], [0, 0, 0], 0.40),
}


def rot_xyz(rx, ry, rz):
    def rx_(a):
        c, s = math.cos(a), math.sin(a)
        return [[1, 0, 0], [0, c, -s], [0, s, c]]

    def ry_(a):
        c, s = math.cos(a), math.sin(a)
        return [[c, 0, s], [0, 1, 0], [-s, 0, c]]

    def rz_(a):
        c, s = math.cos(a), math.sin(a)
        return [[c, -s, 0], [s, c, 0], [0, 0, 1]]

    def mul(a, b):
        return [[sum(a[i][k] * b[k][j] for k in range(3)) for j in range(3)] for i in range(3)]

    return mul(mul(rx_(math.radians(rx)), ry_(math.radians(ry))), rz_(math.radians(rz)))


def bounds(elements):
    lo = [min(el['from'][i] for el in elements) for i in range(3)]
    hi = [max(el['to'][i] for el in elements) for i in range(3)]
    return lo, hi


def display_for(elements, fill=0.95):
    lo, hi = bounds(elements)
    center = [(lo[i] + hi[i]) / 2 for i in range(3)]
    extent = max(hi[i] - lo[i] for i in range(3))
    grow = min(16 / extent * fill, 4.0 / 0.625)
    out = {}
    for ctx, (rot, trans, scale) in BLOCK_DISPLAY.items():
        s = min(scale * grow, 4.0)
        r = rot_xyz(*rot)
        off = [s * (center[i] - 8) for i in range(3)]
        roff = [sum(r[i][k] * off[k] for k in range(3)) for i in range(3)]
        out[ctx] = {
            'rotation': rot,
            'translation': [round(trans[i] - roff[i], 3) for i in range(3)],
            'scale': [round(s, 3)] * 3,
        }
    return out


def write_model(name, elements, textures):
    model = {
        'textures': dict(textures, particle=next(iter(textures.values()))),
        'elements': elements,
        'display': display_for(elements),
    }
    (MODEL / (name + '.json')).write_text(json.dumps(model, indent=2) + '\n', encoding='utf-8', newline='\n')


# ================================================================== 미리보기 렌더러
# tools/hat 의 z-버퍼 렌더러에 요소 회전(origin·axis·angle)을 더했다.
FACE_CORNERS = {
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


def element_rotate(el):
    rot = el.get('rotation')
    if not rot:
        return lambda p: p, lambda n: n
    o = rot['origin']
    a = math.radians(rot['angle'])
    c, s = math.cos(a), math.sin(a)
    axis = rot['axis']

    def turn(v):
        x, y, z = v
        if axis == 'y':
            return (x * c + z * s, y, -x * s + z * c)
        if axis == 'x':
            return (x, y * c - z * s, y * s + z * c)
        return (x * c - y * s, x * s + y * c, z)

    def point(p):
        q = turn((p[0] - o[0], p[1] - o[1], p[2] - o[2]))
        return (q[0] + o[0], q[1] + o[1], q[2] + o[2])

    return point, turn


def render(elements, textures, yaw, pitch, size=320, zoom=11.5, center=(8, 12, 8)):
    cy_, sy_ = math.cos(math.radians(yaw)), math.sin(math.radians(yaw))
    cp, sp = math.cos(math.radians(pitch)), math.sin(math.radians(pitch))

    def rotate(v):
        x, y, z = v
        x, z = x * cy_ - z * sy_, x * sy_ + z * cy_
        y, z = y * cp + z * sp, -y * sp + z * cp
        return x, y, z

    def screen(p):
        x, y, z = rotate((p[0] - center[0], p[1] - center[1], p[2] - center[2]))
        return (size / 2 - x * zoom, size / 2 - y * zoom, z)

    canvas = Image.new('RGBA', (size, size), (0, 0, 0, 0))
    out = canvas.load()
    zbuf = [[float('inf')] * size for _ in range(size)]

    for el in elements:
        a, b = el['from'], el['to']
        point, turn = element_rotate(el)
        for name, face in el['faces'].items():
            if rotate(turn(NORMALS[name]))[2] > 1e-6:
                continue
            p0, p1, p3 = (point(p) for p in FACE_CORNERS[name](a, b))
            s0, s1, s3 = screen(p0), screen(p1), screen(p3)
            tex = textures[face['texture']]
            tpx = tex.load()
            k = tex.size[0] / 16.0
            u0, v0, u1, v1 = [c * k for c in face['uv']]
            ex, ey = s1[0] - s0[0], s1[1] - s0[1]
            fx, fy = s3[0] - s0[0], s3[1] - s0[1]
            det = ex * fy - ey * fx
            if abs(det) < 1e-6:
                continue
            xs = [s0[0], s1[0], s3[0], s1[0] + s3[0] - s0[0]]
            ys = [s0[1], s1[1], s3[1], s1[1] + s3[1] - s0[1]]
            shade = 1.0 if el.get('shade') is False else SHADE[name]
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
                    tu = min(max(int(u0 + fa * (u1 - u0)), 0), tex.size[0] - 1)
                    tv = min(max(int(v0 + fb * (v1 - v0)), 0), tex.size[1] - 1)
                    r, g, bl, al = tpx[tu, tv]
                    if al < 128:
                        continue
                    zbuf[Y][X] = depth
                    out[X, Y] = (int(r * shade), int(g * shade), int(bl * shade), 255)
    return canvas


def head_preview_parts():
    """비교용 머리 — 모델 좌표 1.6~14.4. 바깥 레이어 자리(0.8~15.2)도 반투명 선으로 가늠한다."""
    skin = Image.new('RGBA', (16, 16), (100, 72, 48, 255))
    ImageDraw.Draw(skin).rectangle([0, 0, 15, 5], fill=(60, 40, 26, 255))
    face = Image.new('RGBA', (16, 16), (196, 146, 110, 255))
    fd = ImageDraw.Draw(face)
    fd.rectangle([0, 0, 15, 3], fill=(60, 40, 26, 255))
    fd.rectangle([3, 8, 5, 9], fill=(255, 255, 255, 255))
    fd.rectangle([4, 8, 5, 9], fill=(60, 60, 150, 255))
    fd.rectangle([10, 8, 12, 9], fill=(255, 255, 255, 255))
    fd.rectangle([10, 8, 11, 9], fill=(60, 60, 150, 255))
    head = {'from': [1.6, 1.6, 1.6], 'to': [14.4, 14.4, 14.4],
            'faces': {f: {'uv': [0, 0, 16, 16], 'texture': '#face' if f == 'north' else '#skin'}
                      for f in ALL_FACES}}
    return head, {'#skin': skin, '#face': face}


def preview(name, elements, textures):
    head, head_tex = head_preview_parts()
    tex = dict(head_tex, **textures)
    views = [(-35, 25), (0, 4), (-90, 6), (145, 20)]
    row = Image.new('RGBA', (330 * len(views) + 10, 340), (54, 57, 63, 255))
    for j, (yaw, pitch) in enumerate(views):
        row.alpha_composite(render([head] + elements, tex, yaw, pitch), (10 + j * 330, 10))
    row.convert('RGB').save(HERE / ('preview_%s.png' % name))


# ================================================================== 만들기
def main():
    halo_strip, halo_still = halo_texture()
    halo_strip.save(TEX / 'halo.png')
    halo = halo_elements()
    write_model('halo', halo, {'tex': 'log_servermod:item/halo'})
    preview('halo', halo, {'#tex': halo_still})

    crown_tex = palette_texture(CROWN_COLORS)
    crown_tex.save(TEX / 'crown.png')
    crown = crown_elements()
    write_model('crown', crown, {'tex': 'log_servermod:item/crown'})
    preview('crown', crown, {'#tex': crown_tex})

    for key, (_, build, colors) in EARS.items():
        tex = palette_texture(colors)
        tex.save(TEX / (key + '.png'))
        els = build()
        write_model(key, els, {'tex': 'log_servermod:item/' + key})
        preview(key, els, {'#tex': tex})

    print('생성: textures/ model/ preview_*.png')


if __name__ == '__main__':
    main()
