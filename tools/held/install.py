# -*- coding: utf-8 -*-
"""시즌패스 손에 드는 것 리소스를 모드에 설치한다. draw.py 로 그린 뒤 이걸 돌린다.

    cd tools/held
    python draw.py
    python install.py

- 사탕 지팡이 · 눈사람 지팡이: 그림의 픽셀을 가로 줄 단위로 묶어 블록 모델 상자로 쌓는다(thick).
  바닐라 손 아이템은 두께가 1 픽셀인데, 이건 2(눈사람 머리는 4)라 손에 들면 입체로 보인다.
  화면 속 아이콘은 같은 모델을 정면에서 보는 것이라 그림과 똑같다.
- 눈꽃 바람개비: 상점 바람개비와 같은 장치 — 화면·바닥·액자에서는 멈춘 그림, 손에서는 도는 그림.
- 눈사람 모형: 지팡이가 불러내는 눈사람. 아이템 표시 엔티티가 이 모델을 그린다(SnowmanWand).
"""
import json
import pathlib
import shutil

from PIL import Image

HERE = pathlib.Path(__file__).resolve().parent
ASSETS = HERE.parents[1] / 'src' / 'main' / 'resources' / 'assets' / 'log_servermod'
NS = 'log_servermod'

import draw  # noqa: E402  (같은 폴더 — 두께 표를 같이 쓴다)

# 바닐라 item/generated + item/handheld 의 display 를 합친 것
HANDHELD = {
    'thirdperson_righthand': {'rotation': [0, -90, 55], 'translation': [0, 4.0, 0.5], 'scale': [0.85, 0.85, 0.85]},
    'thirdperson_lefthand': {'rotation': [0, 90, -55], 'translation': [0, 4.0, 0.5], 'scale': [0.85, 0.85, 0.85]},
    'firstperson_righthand': {'rotation': [0, -90, 25], 'translation': [1.13, 3.2, 1.13], 'scale': [0.68, 0.68, 0.68]},
    'firstperson_lefthand': {'rotation': [0, 90, -25], 'translation': [1.13, 3.2, 1.13], 'scale': [0.68, 0.68, 0.68]},
    'ground': {'rotation': [0, 0, 0], 'translation': [0, 2, 0], 'scale': [0.5, 0.5, 0.5]},
    'head': {'rotation': [0, 180, 0], 'translation': [0, 13, 7], 'scale': [1, 1, 1]},
    'fixed': {'rotation': [0, 180, 0], 'scale': [1, 1, 1]},
}

# 바람개비와 같은 크기 키움(상점 것 HELD_SCALE) — 막대 크기로는 머리가 작아 보인다
PINWHEEL_SCALE = 1.25

# 1인칭에서 바닐라(칼처럼 옆으로 세움)대로 들면 눈꽃이 옆면만 보여 회색 덩어리가 된다(10-05 스크린샷).
# 눈꽃이 나를 보도록 돌려 든다. 크기는 바닐라 1인칭(0.68) 그대로 — 정면을 보면 옆으로 세운 것보다 커 보인다.
#
# 왼손(firstperson_lefthand)은 적지 않는다. 게임이 왼손일 때 위치 x · 회전 y · z 를 뒤집어 쓰는데
# (ItemTransform.apply), 왼손 값을 따로 주면 그 값을 또 뒤집는다. 직접 거울상을 적었더니 두 번 뒤집혀
# 눈꽃이 화면 가운데를 가렸다(10-05 사용자 스크린샷). 안 적으면 오른손 값을 한 번만 뒤집어 정확한 거울상이 된다.
PINWHEEL_FIRST = {
    'firstperson_righthand': {'rotation': [0, -25, 15], 'translation': [-0.6, 4.2, 1.13],
                              'scale': [0.68, 0.68, 0.68]},
}


def dump(path, obj):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(obj, indent=2, ensure_ascii=False) + '\n', encoding='utf-8', newline='\n')


def model(ref):
    return {'type': 'minecraft:model', 'model': ref}


def thick(texture_name, depth_of):
    """그림 픽셀을 가로로 이어진 줄(두께가 같은 것끼리)마다 상자 하나로.

    depth_of(x, y) → 그 픽셀의 두께(픽셀). 앞면(south)은 그림 그대로, 뒷면(north)은 좌우를 뒤집은 uv —
    바닐라 손 아이템처럼 뒤에서 보면 거울상이다. 모델 y 는 위로 자라고 그림 y 는 아래로 자라서 뒤집는다.
    """
    im = Image.open(HERE / 'textures' / (texture_name + '.png')).convert('RGBA')
    px = im.load()
    elements = []
    tex = '#layer'

    for y in range(16):
        x = 0
        while x < 16:
            if px[x, y][3] == 0:
                x += 1
                continue
            d = depth_of(x, y)
            x1 = x
            while x1 + 1 < 16 and px[x1 + 1, y][3] > 0 and depth_of(x1 + 1, y) == d:
                x1 += 1
            z0, z1 = 8 - d / 2, 8 + d / 2
            top, bottom = 16 - y, 15 - y
            row = [x, y, x1 + 1, y + 1]
            elements.append({
                'from': [x, bottom, z0],
                'to': [x1 + 1, top, z1],
                'faces': {
                    'south': {'uv': row, 'texture': tex},
                    'north': {'uv': [x1 + 1, y, x, y + 1], 'texture': tex},
                    'up': {'uv': row, 'texture': tex},
                    'down': {'uv': row, 'texture': tex},
                    'west': {'uv': [x, y, x + 1, y + 1], 'texture': tex},
                    'east': {'uv': [x1, y, x1 + 1, y + 1], 'texture': tex},
                },
            })
            x = x1 + 1

    ref = NS + ':item/' + texture_name
    return {
        'gui_light': 'front',
        'textures': {'layer': ref, 'particle': ref},
        'elements': elements,
        'display': HANDHELD,
    }


def wand_depth(x, y):
    return draw.WAND_DEPTH.get(draw.WAND[y][x], 2)


def scaled(display, factor, contexts):
    out = json.loads(json.dumps(display))
    for c in contexts:
        out[c]['scale'] = [round(v * factor, 4) for v in out[c]['scale']]
    return out


# =========================
# 눈사람 모형 — 바닥이 y=0, 가운데가 (8, 8). 얼굴은 south(+z) 쪽.
# =========================

def box(frm, to, faces, rotation=None):
    e = {'from': frm, 'to': to, 'faces': faces}
    if rotation:
        e['rotation'] = rotation
    return e


def snow_faces(w, h, d, front=None, front_uv=None):
    """눈 덩어리 하나. front 를 주면 south 면만 그 텍스처(얼굴·단추)."""
    faces = {
        'north': {'uv': [0, 0, w, h], 'texture': '#snow'},
        'south': {'uv': [0, 0, w, h], 'texture': '#snow'},
        'east': {'uv': [0, 0, d, h], 'texture': '#snow'},
        'west': {'uv': [0, 0, d, h], 'texture': '#snow'},
        'up': {'uv': [0, 0, w, d], 'texture': '#snow'},
        'down': {'uv': [0, 0, w, d], 'texture': '#snow'},
    }
    if front:
        faces['south'] = {'uv': front_uv, 'texture': front}
    return faces


def all_faces(texture, w, h, d):
    return {
        'north': {'uv': [0, 0, w, h], 'texture': texture},
        'south': {'uv': [0, 0, w, h], 'texture': texture},
        'east': {'uv': [0, 0, d, h], 'texture': texture},
        'west': {'uv': [0, 0, d, h], 'texture': texture},
        'up': {'uv': [0, 4, w, 4 + d], 'texture': texture},
        'down': {'uv': [0, 4, w, 4 + d], 'texture': texture},
    }


def snowman():
    els = [
        # 몸 아래 · 가운데 · 머리
        box([3, 0, 3], [13, 8, 13], snow_faces(10, 8, 10)),
        box([4, 8, 4], [12, 14, 12], snow_faces(8, 6, 8, '#body', [0, 0, 8, 6])),
        box([5, 14, 5], [11, 20, 11], snow_faces(6, 6, 6, '#face', [0, 0, 6, 6])),
        # 당근 코
        box([7.5, 16, 11], [8.5, 17, 13.5], all_faces('#carrot', 1, 1, 2.5)),
        # 목도리 고리와 늘어진 끝
        box([3.5, 13, 3.5], [12.5, 14.5, 12.5], all_faces('#scarf', 9, 1.5, 9)),
        box([9, 9, 12.5], [10.5, 13, 13.5], all_faces('#scarf', 1.5, 4, 1)),
        # 모자 챙 · 몸통
        box([4, 20, 4], [12, 21, 12], all_faces('#hat', 8, 1, 8)),
        box([5.5, 21, 5.5], [10.5, 25, 10.5], {
            'north': {'uv': [0, 0, 5, 4], 'texture': '#hat'},
            'south': {'uv': [0, 0, 5, 4], 'texture': '#hat'},
            'east': {'uv': [0, 0, 5, 4], 'texture': '#hat'},
            'west': {'uv': [0, 0, 5, 4], 'texture': '#hat'},
            'up': {'uv': [0, 5, 5, 10], 'texture': '#hat'},
            'down': {'uv': [0, 5, 5, 10], 'texture': '#hat'},
        }),
        # 나뭇가지 팔 — 바깥으로 갈수록 살짝 올라간다
        box([12, 10.5, 7.5], [17.5, 11.5, 8.5], all_faces('#twig', 5.5, 1, 1),
            {'angle': 22.5, 'axis': 'z', 'origin': [12, 11, 8]}),
        box([-1.5, 10.5, 7.5], [4, 11.5, 8.5], all_faces('#twig', 5.5, 1, 1),
            {'angle': -22.5, 'axis': 'z', 'origin': [4, 11, 8]}),
    ]
    tex = lambda n: NS + ':item/snowman_' + n
    return {
        'textures': {
            'snow': tex('snow'), 'face': tex('face'), 'body': tex('body'), 'hat': tex('hat'),
            'scarf': tex('scarf'), 'carrot': tex('carrot'), 'twig': tex('twig'), 'particle': tex('snow'),
        },
        'elements': els,
    }


def main():
    tex_dir = ASSETS / 'textures' / 'item'
    tex_dir.mkdir(parents=True, exist_ok=True)
    for png in (HERE / 'textures').glob('*.png'):
        shutil.copyfile(png, tex_dir / png.name)
    dump(tex_dir / 'snowflake_pinwheel_spin.png.mcmeta', {'animation': {'frametime': 1}})

    models = ASSETS / 'models' / 'item'
    items = ASSETS / 'items'

    # 사탕 지팡이 — 두께 2
    dump(models / 'candy_cane.json', thick('candy_cane', lambda x, y: 2))
    dump(items / 'candy_cane.json', {'model': model(NS + ':item/candy_cane')})

    # 눈사람 지팡이 — 머리 4, 목도리 3, 나머지 2
    dump(models / 'snowman_wand.json', thick('snowman_wand', wand_depth))
    dump(items / 'snowman_wand.json', {'model': model(NS + ':item/snowman_wand')})

    # 눈꽃 바람개비 — 상점 바람개비와 같은 고르기(손·선택 칸·커서에서만 돈다)
    still = NS + ':item/snowflake_pinwheel'
    spin = NS + ':item/snowflake_pinwheel_spin'
    dump(models / 'snowflake_pinwheel.json', {'parent': 'minecraft:item/handheld', 'textures': {'layer0': still}})
    held = scaled({k: v for k, v in HANDHELD.items() if k.startswith(('third', 'first'))},
                  PINWHEEL_SCALE, ['thirdperson_righthand', 'thirdperson_lefthand',
                                   'firstperson_righthand', 'firstperson_lefthand'])
    for context, change in PINWHEEL_FIRST.items():
        held[context].update(change)
    del held['firstperson_lefthand']
    dump(models / 'snowflake_pinwheel_spin.json', {
        'parent': 'minecraft:item/handheld', 'textures': {'layer0': spin}, 'display': held})
    dump(items / 'snowflake_pinwheel.json', {'model': {
        'type': 'minecraft:select', 'property': 'minecraft:display_context',
        'cases': [
            {'when': ['gui'], 'model': {
                'type': 'minecraft:condition', 'property': 'minecraft:selected',
                'on_true': model(spin),
                'on_false': {'type': 'minecraft:condition', 'property': 'minecraft:carried',
                             'on_true': model(spin), 'on_false': model(still)}}},
            {'when': ['ground', 'fixed', 'on_shelf'], 'model': model(still)},
        ],
        'fallback': model(spin),
    }})

    # 눈사람 모형
    dump(models / 'snowman_figure.json', snowman())
    dump(items / 'snowman_figure.json', {'model': model(NS + ':item/snowman_figure')})

    print('설치 완료:', ASSETS)


if __name__ == '__main__':
    main()
