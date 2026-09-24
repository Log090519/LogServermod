# -*- coding: utf-8 -*-
"""폭죽 지팡이 · 비눗방울 막대 리소스를 모드에 설치한다. draw.py 로 그린 뒤 이걸 돌린다.

    cd tools/wands
    python draw.py
    python install.py

비눗방울 파티클(log_servermod:soap_bubble)의 그림은 바닐라 bubble 을 그대로 빌린다.
색은 파티클 코드가 연한 무지갯빛으로 물들인다.
"""
import json
import pathlib
import shutil

HERE = pathlib.Path(__file__).resolve().parent
ASSETS = HERE.parents[1] / 'src' / 'main' / 'resources' / 'assets' / 'log_servermod'


def dump(path, obj):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(obj, indent=2, ensure_ascii=False) + '\n',
                    encoding='utf-8', newline='\n')


(ASSETS / 'textures' / 'item').mkdir(parents=True, exist_ok=True)

for name in ('firework_wand', 'bubble_wand'):
    shutil.copyfile(HERE / 'textures' / (name + '.png'), ASSETS / 'textures' / 'item' / (name + '.png'))
    dump(ASSETS / 'models' / 'item' / (name + '.json'), {
        'parent': 'minecraft:item/handheld',
        'textures': {'layer0': 'log_servermod:item/' + name},
    })
    dump(ASSETS / 'items' / (name + '.json'), {
        'model': {'type': 'minecraft:model', 'model': 'log_servermod:item/' + name}
    })

dump(ASSETS / 'particles' / 'soap_bubble.json', {'textures': ['minecraft:bubble']})

print('설치 완료: 지팡이 2종 + 비눗방울 파티클 → %s' % ASSETS)
