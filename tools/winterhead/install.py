# -*- coding: utf-8 -*-
"""시즌패스 머리 장식 리소스를 모드에 설치한다. draw.py 로 그린 뒤 이걸 돌린다.

    cd tools/winterhead
    python draw.py
    python install.py

- 넷 다 상점 머리 꾸미기처럼 인벤토리 칸에서도 3D 모델을 그대로 쓴다(모델마다 display 값이 들어 있다).
- 루돌프 머리띠는 머리에 쓸 때만 코가 있는 모델 — 손·화면 속·바닥에서는 머리가 없어 코만 허공에 뜨니까 코 없는 모델.
- 눈꽃 왕관의 얼음은 몇 칸이 차례로 반짝인다(애니메이션 띠, 보간 없이 톡톡 튀게).
"""
import json
import pathlib
import shutil

HERE = pathlib.Path(__file__).resolve().parent
ASSETS = HERE.parents[1] / 'src' / 'main' / 'resources' / 'assets' / 'log_servermod'
NS = 'log_servermod:item/'

NAMES = ('santa_hat', 'pompom_beanie', 'reindeer_headband', 'snowflake_crown')
SPARKLE = ('winter_ice', 'winter_ice_light', 'winter_ice_core')


def dump(path, obj):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(obj, indent=2, ensure_ascii=False) + '\n', encoding='utf-8', newline='\n')


def model(name):
    return {'type': 'minecraft:model', 'model': NS + name}


tex = ASSETS / 'textures' / 'item'
tex.mkdir(parents=True, exist_ok=True)

for png in sorted((HERE / 'textures').glob('winter_*.png')):
    shutil.copyfile(png, tex / png.name)

for name in SPARKLE:
    dump(tex / (name + '.png.mcmeta'), {'animation': {'frametime': 3}})

for name in NAMES + ('reindeer_headband_icon',):
    shutil.copyfile(HERE / 'model' / (name + '.json'), ASSETS / 'models' / 'item' / (name + '.json'))

for name in ('santa_hat', 'pompom_beanie', 'snowflake_crown'):
    dump(ASSETS / 'items' / (name + '.json'), {'model': model(name)})

dump(ASSETS / 'items' / 'reindeer_headband.json', {
    'model': {
        'type': 'minecraft:select',
        'property': 'minecraft:display_context',
        'cases': [{'when': ['head'], 'model': model('reindeer_headband')}],
        'fallback': model('reindeer_headband_icon'),
    }
})

print('설치 완료: 머리 장식 %d종 → %s' % (len(NAMES), ASSETS))
