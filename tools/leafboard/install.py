"""잎 순위판 받침대 모델 — 옆에서 보면 C 자(바닥판 · 뒤판 · 지붕), 앞이 트여 그 안에 순위 글자가 선다(10-07 사용자).

    python tools/leafboard/install.py

아이템 표시 엔티티에 2배로 씌운다(coin/LeafBoard). 모델 8 단위 = 1칸이고, 모델 바닥(y -16)이 땅이다.
바닐라 블록 그림(짙은 참나무 판자·금 블록·진달래 잎)을 그대로 쓴다 — 주변 건물과 질감이 같게,
그림 한 장(16px)이 꼭 한 칸에 맞도록 상자를 8 단위 칸마다 잘라 붙인다(한 장을 늘이면 판자가 두 배로 굵어진다).
좌우 대칭이다(가운데 x = 8).

글자 자리와 맞물리는 값 — 바뀌면 LeafBoard 의 STAND_UP · TEXT_UP · TEXT_BACK 도 고칠 것:
  바닥판 윗면 y -12 (땅 + 0.5칸), 지붕 아랫면 y 17 (땅 + 3.6칸), 뒤판 앞면 z 4, 앞(글자가 보이는 쪽)은 +z.
"""

import json
import math
import pathlib

HERE = pathlib.Path(__file__).resolve().parent
ASSETS = HERE.parents[1] / 'src' / 'main' / 'resources' / 'assets' / 'log_servermod'
NS = 'log_servermod'

TILE = 8  # 모델 단위로 한 칸

PLANKS = '#planks'
GOLD = '#gold'
LEAVES = '#leaves'


def dump(path, obj):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(obj, indent=2, ensure_ascii=False) + '\n', encoding='utf-8', newline='\n')


def cuts(lo, hi):
    """lo~hi 를 8 단위 격자에서 자른 구간들."""
    points = [lo]
    edge = (math.floor(lo / TILE) + 1) * TILE
    while edge < hi:
        points.append(edge)
        edge += TILE
    points.append(hi)
    return list(zip(points, points[1:]))


def local(a, b):
    """한 칸 안의 구간을 그림 픽셀(0~16)로."""
    base = math.floor(a / TILE) * TILE
    return (a - base) * 2, (b - base) * 2


def tiled(fr, to, texture):
    """상자를 칸마다 잘라 붙인다. 바깥에 드러나는 면만 만든다(안쪽 면은 안 보이고 겹쳐 깜빡인다)."""
    els = []
    for x0, x1 in cuts(fr[0], to[0]):
        for y0, y1 in cuts(fr[1], to[1]):
            for z0, z1 in cuts(fr[2], to[2]):
                ux0, ux1 = local(x0, x1)
                uy0, uy1 = local(y0, y1)
                uz0, uz1 = local(z0, z1)
                faces = {}
                if z1 == to[2]:
                    faces['south'] = {'uv': [ux0, 16 - uy1, ux1, 16 - uy0], 'texture': texture}
                if z0 == fr[2]:
                    faces['north'] = {'uv': [16 - ux1, 16 - uy1, 16 - ux0, 16 - uy0], 'texture': texture}
                if x1 == to[0]:
                    faces['east'] = {'uv': [16 - uz1, 16 - uy1, 16 - uz0, 16 - uy0], 'texture': texture}
                if x0 == fr[0]:
                    faces['west'] = {'uv': [uz0, 16 - uy1, uz1, 16 - uy0], 'texture': texture}
                if y1 == to[1]:
                    faces['up'] = {'uv': [ux0, uz0, ux1, uz1], 'texture': texture}
                if y0 == fr[1]:
                    faces['down'] = {'uv': [ux0, 16 - uz1, ux1, 16 - uz0], 'texture': texture}
                els.append({'from': [x0, y0, z0], 'to': [x1, y1, z1], 'faces': faces})
    return els


def stand():
    els = []
    # 바닥판 — 6칸 너비, 1.5칸 깊이, 반 칸 높이
    els += tiled([-16, -16, 2], [32, -12, 14], PLANKS)
    els += tiled([-16, -15, 14], [32, -13, 14.5], GOLD)
    # 뒤판 — 글자의 바탕
    els += tiled([-16, -12, 2], [32, 17, 4], PLANKS)
    # 지붕 — 바닥판과 같은 깊이로 앞으로 나와 C 를 닫는다
    els += tiled([-16, 17, 2], [32, 20, 14], PLANKS)
    els += tiled([-16, 18, 14], [32, 19, 14.5], GOLD)
    # 지붕 위 가운데 잎 무더기 — 처음엔 가운데 하나 + 양끝 둘로 작게 했더니 앞에서 점처럼만 보였다(10-07 미리보기)
    els += tiled([2, 20, 5], [14, 26, 11], LEAVES)

    # 좌우 대칭 확인 — 가운데 x = 8
    def key(e):
        return (e['from'][1], e['from'][2], e['to'][1], e['to'][2])
    spans = sorted((key(e), e['from'][0], e['to'][0]) for e in els)
    mirrored = sorted((key(e), 16 - e['to'][0], 16 - e['from'][0]) for e in els)
    assert spans == mirrored, '받침대가 좌우 대칭이 아니다'

    return {
        'textures': {
            'planks': 'minecraft:block/dark_oak_planks',
            'gold': 'minecraft:block/gold_block',
            'leaves': 'minecraft:block/azalea_leaves',
            'particle': 'minecraft:block/dark_oak_planks',
        },
        'elements': els,
    }


def main():
    model = stand()
    dump(ASSETS / 'models' / 'item' / 'leaf_board_stand.json', model)
    dump(ASSETS / 'items' / 'leaf_board_stand.json',
         {'model': {'type': 'minecraft:model', 'model': NS + ':item/leaf_board_stand'}})
    print('leaf_board_stand: 상자', len(model['elements']), '개')


if __name__ == '__main__':
    main()
