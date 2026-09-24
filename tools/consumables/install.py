# -*- coding: utf-8 -*-
"""귀환 주문서 · 경험치 병 리소스를 모드에 설치한다. draw.py 로 그린 뒤 이걸 돌린다."""
import json
import pathlib
import shutil

HERE = pathlib.Path(__file__).resolve().parent
ASSETS = HERE.parents[1] / 'src' / 'main' / 'resources' / 'assets' / 'log_servermod'


def dump(path, obj):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(obj, indent=2, ensure_ascii=False) + '\n',
                    encoding='utf-8', newline='\n')


for name in ('return_scroll', 'exp_bottle'):
    shutil.copyfile(HERE / 'textures' / (name + '.png'), ASSETS / 'textures' / 'item' / (name + '.png'))
    dump(ASSETS / 'models' / 'item' / (name + '.json'), {
        'parent': 'minecraft:item/generated',
        'textures': {'layer0': 'log_servermod:item/' + name},
    })
    dump(ASSETS / 'items' / (name + '.json'), {
        'model': {'type': 'minecraft:model', 'model': 'log_servermod:item/' + name}
    })

print('설치 완료: 귀환 주문서 · 경험치 병 → %s' % ASSETS)
