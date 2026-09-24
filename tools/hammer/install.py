# -*- coding: utf-8 -*-
"""강화 망치 리소스를 모드에 설치한다. draw.py 로 그린 뒤 이걸 돌린다.

    cd tools/hammer
    python draw.py
    python install.py

모델은 손에 든 도구 모양(handheld) — 곡괭이처럼 대각선으로 쥔다.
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
shutil.copyfile(HERE / 'textures' / 'reinforce_hammer.png',
                ASSETS / 'textures' / 'item' / 'reinforce_hammer.png')

dump(ASSETS / 'models' / 'item' / 'reinforce_hammer.json', {
    'parent': 'minecraft:item/handheld',
    'textures': {'layer0': 'log_servermod:item/reinforce_hammer'},
})

dump(ASSETS / 'items' / 'reinforce_hammer.json', {
    'model': {'type': 'minecraft:model', 'model': 'log_servermod:item/reinforce_hammer'}
})

print('설치 완료: 강화 망치 → %s' % ASSETS)
