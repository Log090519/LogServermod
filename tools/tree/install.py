"""크리스마스 트리 모델 6단계 — 기부가 쌓일수록 장식이 늘어난다(아이디어 7, 10-07 사용자: "손 좀 많이 봐 줘").

    python tools/tree/draw.py      # 그림
    python tools/tree/install.py   # 그림을 리소스로 옮기고 모델 6개를 만든다

단계(앞 단계 것을 다 갖고 하나씩 더한다):
  0 트리     — 7층 원뿔. 층마다 같은 정사각형 셋을 0·30·60도로 겹쳐 가지 끝이 12갈래로 뻗는다.
               옆은 바늘잎, 윗면은 눈 쌓인 잎, 아랫면은 그늘진 잎. 줄기·붉은 트리 치마(흰 털 테)
  1 전구     — 가지 끝마다 작은 전구(다섯 빛깔, 스스로 빛남)
  2 방울     — 층 아래쪽에 빨강·금·은 방울
  3 구슬 줄  — 가지 끝 사이를 금빛 구슬 줄이 처지며 잇는다
  4 선물     — 트리 치마 위 선물 상자 다섯(리본·매듭)
  5 별       — 꼭대기에 빛나는 별(앞뒤·옆 두 장을 엇갈려 어느 쪽에서도 별 모양)

모델 단위: 8 = 1칸(아이템 표시에 2배로 씌울 때). 바닥 y -16, 가운데 x = z = 8, 앞은 +z.
그림 한 장(16px)이 한 칸에 맞게 상자를 8 단위 칸마다 잘라 붙인다. 앞에서 볼 때 좌우 대칭이다(assert).
"""

import json
import math
import pathlib
import shutil

HERE = pathlib.Path(__file__).resolve().parent
ASSETS = HERE.parents[1] / 'src' / 'main' / 'resources' / 'assets' / 'log_servermod'
NS = 'log_servermod'
TILE = 8

# 층: (아랫면 y, 윗면 y, 정사각형 한 변). 아래층 윗면보다 1 낮게 다음 층을 얹어 층마다 처마가 생긴다.
# 처음 7층·맨 아래 30 은 키와 너비가 비슷해 넓적했다(10-07 미리보기) — 8층으로 늘리고 폭을 줄여 늘씬하게
TIERS = [
    (-10.0, -4.6, 26.0),
    (-5.6, -0.2, 22.5),
    (-1.2, 4.2, 19.0),
    (3.2, 8.6, 15.5),
    (7.6, 13.0, 12.0),
    (12.0, 17.4, 9.0),
    (16.4, 21.8, 6.5),
    (20.8, 25.6, 4.0),
]
COPIES = (0.0, 30.0, 60.0)
CENTER = 8.0

# 층 아래쪽을 두르는 가지 끝 — 몸통보다 넓고 얇게. 없으면 층이 상자를 쌓은 것처럼 납작했다(10-07)
FLARE = 3.5
FLARE_HEIGHT = 1.5
BODY_LIFT = 1.0


def dump(path, obj):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(obj, indent=1, ensure_ascii=False) + '\n', encoding='utf-8', newline='\n')


def cuts(lo, hi):
    points = [lo]
    edge = (math.floor(lo / TILE) + 1) * TILE
    while edge < hi - 1e-9:
        points.append(edge)
        edge += TILE
    points.append(hi)
    return list(zip(points, points[1:]))


def local(a, b):
    base = math.floor(a / TILE + 1e-9) * TILE
    return round((a - base) * 2, 4), round((b - base) * 2, 4)


def r4(v):
    return round(v, 4)


def tiled(fr, to, tex, rotation=None):
    """상자를 칸마다 잘라 붙인다. tex = {'side', 'up', 'down'}. 바깥에 드러나는 면만."""
    els = []
    for x0, x1 in cuts(fr[0], to[0]):
        for y0, y1 in cuts(fr[1], to[1]):
            for z0, z1 in cuts(fr[2], to[2]):
                ux0, ux1 = local(x0, x1)
                uy0, uy1 = local(y0, y1)
                uz0, uz1 = local(z0, z1)
                faces = {}
                if z1 == to[2]:
                    faces['south'] = {'uv': [ux0, 16 - uy1, ux1, 16 - uy0], 'texture': tex['side']}
                if z0 == fr[2]:
                    faces['north'] = {'uv': [16 - ux1, 16 - uy1, 16 - ux0, 16 - uy0], 'texture': tex['side']}
                if x1 == to[0]:
                    faces['east'] = {'uv': [16 - uz1, 16 - uy1, 16 - uz0, 16 - uy0], 'texture': tex['side']}
                if x0 == fr[0]:
                    faces['west'] = {'uv': [uz0, 16 - uy1, uz1, 16 - uy0], 'texture': tex['side']}
                if y1 == to[1]:
                    faces['up'] = {'uv': [ux0, uz0, ux1, uz1], 'texture': tex['up']}
                if y0 == fr[1]:
                    faces['down'] = {'uv': [ux0, 16 - uz1, ux1, 16 - uz0], 'texture': tex['down']}
                if not faces:
                    continue
                el = {'from': [r4(x0), r4(y0), r4(z0)], 'to': [r4(x1), r4(y1), r4(z1)], 'faces': faces}
                if rotation:
                    el['rotation'] = rotation
                els.append(el)
    return els


def cube(cx, cy, cz, size, texture, glow=False, height=None):
    """작은 장식 하나 — 칸으로 자르지 않고 그림 한 장을 통째로."""
    h = size if height is None else height
    fr = [r4(cx - size / 2), r4(cy - h / 2), r4(cz - size / 2)]
    to = [r4(cx + size / 2), r4(cy + h / 2), r4(cz + size / 2)]
    faces = {d: {'uv': [0, 0, 16, 16], 'texture': texture} for d in ('north', 'south', 'east', 'west', 'up', 'down')}
    el = {'from': fr, 'to': to, 'faces': faces}
    if glow:
        el['light_emission'] = 15
        el['shade'] = False
    return el


def outline(theta_deg, half):
    """층 겉면까지의 거리 — 0·30·60도로 돌린 정사각형 셋을 합친 모양에서, 가운데로부터 그 방향으로."""
    best = 0.0
    for copy in COPIES:
        a = math.radians(theta_deg - copy)
        c, s = abs(math.cos(a)), abs(math.sin(a))
        best = max(best, half / max(c, s))
    return best


def at(theta_deg, radius):
    a = math.radians(theta_deg)
    return CENTER + radius * math.cos(a), CENTER + radius * math.sin(a)


TIPS = [15.0 + 30.0 * k for k in range(12)]


def mirrored_key(theta):
    """앞에서 볼 때 좌우로 짝인 두 방향(x 가 뒤집힌 것)이 같은 값을 받게."""
    m = (180.0 - theta) % 360.0
    return min(theta % 360.0, m)


# =========================
# 단계별 부품
# =========================

def tree():
    els = []
    needles = {'side': '#needles', 'up': '#snow', 'down': '#under'}
    for i, (y0, y1, side) in enumerate(TIERS):
        for k, copy in enumerate(COPIES):
            # 돌린 것끼리 윗면·아랫면이 같은 높이면 겹쳐 깜빡인다 — 조금씩 어긋나게
            lift = 0.12 * k
            rotation = {'origin': [CENTER, (y0 + y1) / 2, CENTER], 'axis': 'y', 'angle': copy, 'rescale': False} if copy else None
            # 몸통
            half = side / 2
            els += tiled([CENTER - half, y0 + BODY_LIFT + lift, CENTER - half], [CENTER + half, y1 - lift, CENTER + half],
                         needles, rotation)
            # 아래쪽 가지 끝 — 윗면은 눈 쌓인 처마가 된다
            flare = (side + FLARE) / 2
            els += tiled([CENTER - flare, y0 + lift, CENTER - flare],
                         [CENTER + flare, y0 + FLARE_HEIGHT - lift, CENTER + flare], needles, rotation)
    # 줄기
    els += tiled([6.0, -15.5, 6.0], [10.0, -10.0, 10.0], {'side': '#trunk', 'up': '#trunk_top', 'down': '#trunk_top'})
    # 트리 치마 — 붉은 벨벳, 테두리는 흰 털(옆면). 트리와 같은 셋을 겹쳐 둥글게
    skirt = {'side': '#fur', 'up': '#skirt', 'down': '#skirt'}
    for k, copy in enumerate(COPIES):
        rotation = {'origin': [CENTER, -15.5, CENTER], 'axis': 'y', 'angle': copy, 'rescale': False} if copy else None
        els += tiled([CENTER - 13, -16, CENTER - 13], [CENTER + 13, -15.4 + 0.03 * k, CENTER + 13], skirt, rotation)
    return els


def lights():
    """가지 끝마다 전구. 빛깔은 층마다 한 칸씩 돌고, 좌우 짝은 같은 빛깔."""
    palette = ['#bulb_warm', '#bulb_red', '#bulb_green', '#bulb_blue', '#bulb_gold']
    els = []
    for i, (y0, y1, side) in enumerate(TIERS[:-1]):
        flare = (side + FLARE) / 2
        for theta in TIPS:
            # 처마 끝 위에 얹는다 — 가지 끝에 매단 전구처럼
            x, z = at(theta, outline(theta, flare) - 0.6)
            color = palette[(int(mirrored_key(theta) // 30) + i) % len(palette)]
            els.append(cube(x, y0 + FLARE_HEIGHT + 0.6, z, 1.1, color, glow=True, height=1.2))
    return els


def baubles():
    """구슬 줄이 없는 층(첫째·셋째·다섯째·일곱째)의 아래쪽 겉면, 가지 끝 사이에 방울. 위에 금빛 고리.
    처음엔 2 단위로 모든 층에 달았더니 잎에 묻혀 안 보였다(10-07)."""
    palette = ['#bauble_red', '#bauble_gold', '#bauble_silver']
    els = []
    for i in (0, 2, 4, 6):
        y0, y1, side = TIERS[i]
        half = side / 2
        start = 0.0 if (i // 2) % 2 == 0 else 30.0
        size = 2.6 if i < 4 else 2.0
        for k in range(6):
            theta = start + 60.0 * k
            x, z = at(theta, outline(theta, half) + size * 0.25)
            color = palette[(int(mirrored_key(theta) // 30) + i // 2) % len(palette)]
            cy = y0 + FLARE_HEIGHT + size * 0.5 + 0.2
            els.append(cube(x, cy, z, size, color))
            els.append(cube(x, cy + size * 0.5 + 0.3, z, 0.7, '#bead'))
    return els


def garland():
    """가지 끝 사이를 처지며 잇는 금빛 줄 — 둘째·넷째·여섯째 층. 짧은 막대를 이어 붙여 한 줄로 보이게
    (처음엔 구슬을 띄엄띄엄 놓았더니 멀리서 노란 점이 흩뿌려진 것처럼 지저분했다, 10-07).
    막대는 y 축으로만 돌린다 — 처지는 높이는 막대마다 조금씩 낮춰 계단처럼 잇는다."""
    els = []
    pieces = 6
    for i in (1, 3, 5):
        y0, y1, side = TIERS[i]
        half = side / 2
        top = y1 - 1.6
        dip = 1.6 if i < 5 else 1.1
        for theta in TIPS:
            points = []
            for step in range(pieces + 1):
                t = step / pieces
                ang = theta + 30.0 * t
                x, z = at(ang, outline(ang, half) + 0.35)
                points.append((x, top - dip * math.sin(math.pi * t), z))
            for (ax, ay, az), (bx, by, bz) in zip(points, points[1:]):
                cx, cy, cz = (ax + bx) / 2, (ay + by) / 2, (az + bz) / 2
                length = math.hypot(bx - ax, bz - az) + 0.35
                # 모델의 y 축 회전은 +x 를 -z 쪽으로 돌린다 — 막대(x 방향)를 이 마디 방향으로
                angle = -math.degrees(math.atan2(bz - az, bx - ax))
                el = cube(cx, cy, cz, 0.45, '#bead')
                el['from'][0], el['to'][0] = r4(cx - length / 2), r4(cx + length / 2)
                el['rotation'] = {'origin': [r4(cx), r4(cy), r4(cz)], 'axis': 'y', 'angle': r4(angle), 'rescale': False}
                els.append(el)
    return els


def presents():
    """트리 치마 위 선물 다섯 — 앞 좌우 한 쌍, 앞 가운데 하나, 뒤 좌우 한 쌍(좌우 대칭)."""
    spec = [
        # (가운데 x, z, 너비, 높이, 상자, 리본)
        # 첫 층 처마 끝에 걸치게 — 너무 안쪽이면 처마에 가려 매듭이 잎 속에 묻힌다
        (2.0, 20.5, 6.0, 5.0, '#present_red', '#ribbon_gold'),
        (14.0, 20.5, 6.0, 5.0, '#present_red', '#ribbon_gold'),
        (8.0, 22.5, 4.0, 3.5, '#present_green', '#ribbon_red'),
        (-4.0, 5.0, 5.0, 4.5, '#present_blue', '#ribbon_white'),
        (20.0, 5.0, 5.0, 4.5, '#present_blue', '#ribbon_white'),
    ]
    els = []
    floor = -15.4
    for cx, cz, w, h, box, ribbon in spec:
        fr = [r4(cx - w / 2), floor, r4(cz - w / 2)]
        to = [r4(cx + w / 2), r4(floor + h), r4(cz + w / 2)]
        faces = {d: {'uv': [0, 0, 16, 16], 'texture': box} for d in ('north', 'south', 'east', 'west', 'up', 'down')}
        els.append({'from': fr, 'to': to, 'faces': faces})
        # 매듭 — 리본 두 장을 엇갈려
        top = floor + h
        for axis_x in (True, False):
            if axis_x:
                bow_fr = [r4(cx - 1.5), r4(top), r4(cz)]
                bow_to = [r4(cx + 1.5), r4(top + 1.6), r4(cz)]
                bow_faces = {'north': {'uv': [0, 0, 16, 16], 'texture': ribbon},
                             'south': {'uv': [0, 0, 16, 16], 'texture': ribbon}}
            else:
                bow_fr = [r4(cx), r4(top), r4(cz - 1.5)]
                bow_to = [r4(cx), r4(top + 1.6), r4(cz + 1.5)]
                bow_faces = {'east': {'uv': [0, 0, 16, 16], 'texture': ribbon},
                             'west': {'uv': [0, 0, 16, 16], 'texture': ribbon}}
            els.append({'from': bow_fr, 'to': bow_to, 'faces': bow_faces})
    return els


def star():
    """꼭대기 별 — 앞뒤 한 장, 옆 한 장. 스스로 빛난다."""
    els = []
    y0, y1 = 24.0, 32.0
    plane = {'uv': [0, 0, 16, 16], 'texture': '#star'}
    for along_x in (True, False):
        if along_x:
            fr, to, faces = [4.0, y0, CENTER], [12.0, y1, CENTER], {'north': plane, 'south': plane}
        else:
            fr, to, faces = [CENTER, y0, 4.0], [CENTER, y1, 12.0], {'east': plane, 'west': plane}
        els.append({'from': fr, 'to': to, 'faces': faces, 'light_emission': 15, 'shade': False})
    els.append(cube(CENTER, 27.4, CENTER, 1.4, '#bulb_gold', glow=True))
    return els


TEXTURES = {
    'needles': NS + ':block/tree_needles',
    'snow': NS + ':block/tree_needles_snow',
    'under': NS + ':block/tree_needles_under',
    'trunk': 'minecraft:block/spruce_log',
    'trunk_top': 'minecraft:block/spruce_log_top',
    'skirt': NS + ':block/tree_skirt',
    'fur': NS + ':block/tree_skirt_fur',
    'bulb_warm': NS + ':block/tree_bulb_warm',
    'bulb_red': NS + ':block/tree_bulb_red',
    'bulb_green': NS + ':block/tree_bulb_green',
    'bulb_blue': NS + ':block/tree_bulb_blue',
    'bulb_gold': NS + ':block/tree_bulb_gold',
    'bauble_red': NS + ':block/tree_bauble_red',
    'bauble_gold': NS + ':block/tree_bauble_gold',
    'bauble_silver': NS + ':block/tree_bauble_silver',
    'bead': NS + ':block/tree_bead',
    'present_red': NS + ':block/tree_present_red',
    'present_green': NS + ':block/tree_present_green',
    'present_blue': NS + ':block/tree_present_blue',
    'ribbon_gold': NS + ':block/tree_ribbon_gold',
    'ribbon_red': NS + ':block/tree_ribbon_red',
    'ribbon_white': NS + ':block/tree_ribbon_white',
    'star': NS + ':block/tree_star',
    'particle': NS + ':block/tree_needles',
}

STAGES = [tree, lights, baubles, garland, presents, star]


def check_symmetric(els):
    """앞에서 볼 때 좌우 대칭 — 돌리지 않은 것은 x 를 뒤집어 짝이 있어야 한다(돌린 층·치마는 0·30·60 셋이 스스로 대칭)."""
    plain = [e for e in els if 'rotation' not in e]
    keys = sorted((tuple(e['from'][1:]), tuple(e['to'][1:]), r4(e['from'][0]), r4(e['to'][0]),
                   json.dumps(e['faces'], sort_keys=True)) for e in plain)
    mirrored = []
    for e in plain:
        faces = dict(e['faces'])
        # 거울에 비추면 동쪽 면과 서쪽 면이 바뀐다
        if 'east' in faces or 'west' in faces:
            faces['east'], faces['west'] = e['faces'].get('west'), e['faces'].get('east')
            faces = {k: v for k, v in faces.items() if v is not None}
        mirrored.append((tuple(e['from'][1:]), tuple(e['to'][1:]), r4(16 - e['to'][0]), r4(16 - e['from'][0]),
                         json.dumps(faces, sort_keys=True)))
    # 무늬(uv)는 칸마다 달라서 위치·크기·그림 이름만 맞춘다
    def shape(k):
        return (k[0], k[1], k[2], k[3], sorted(set(json.loads(k[4])[d]['texture'] for d in json.loads(k[4]))))
    assert sorted(map(shape, keys)) == sorted(map(shape, mirrored)), '트리가 좌우 대칭이 아니다'


def main():
    # 블록 그림 묶음(atlas)에 넣는다 — 26.x 는 한 모델이 아이템 그림과 블록 그림(줄기의 가문비나무 원목)을
    # 섞어 쓰면 "Multiple atlases used in model" 으로 모델을 못 불러온다(10-07)
    tex_dir = ASSETS / 'textures' / 'block'
    tex_dir.mkdir(parents=True, exist_ok=True)
    for png in (HERE / 'textures').glob('*.png'):
        shutil.copyfile(png, tex_dir / png.name)
        stale = ASSETS / 'textures' / 'item' / png.name
        if stale.exists():
            stale.unlink()

    els = []
    for n, part in enumerate(STAGES):
        els += part()
        check_symmetric(els)
        dump(ASSETS / 'models' / 'item' / ('christmas_tree_%d.json' % n), {'textures': TEXTURES, 'elements': els})
        dump(ASSETS / 'items' / ('christmas_tree_%d.json' % n),
             {'model': {'type': 'minecraft:model', 'model': NS + ':item/christmas_tree_%d' % n}})
        print('%d단계 %-8s 상자 %d개' % (n, part.__name__, len(els)))


if __name__ == '__main__':
    main()
