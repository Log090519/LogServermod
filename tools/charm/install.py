# -*- coding: utf-8 -*-
"""발자국 부적 리소스를 모드에 설치한다. draw.py 로 그린 뒤 이걸 돌린다.

    cd tools/charm
    python draw.py
    python install.py

모델은 평범한 평면 아이템이다. 켜졌는지는 인챈트 반짝임(코드에서 켠다)으로 보여준다.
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
shutil.copyfile(HERE / 'textures' / 'footstep_charm.png',
                ASSETS / 'textures' / 'item' / 'footstep_charm.png')

dump(ASSETS / 'models' / 'item' / 'footstep_charm.json', {
    'parent': 'minecraft:item/generated',
    'textures': {'layer0': 'log_servermod:item/footstep_charm'},
})

dump(ASSETS / 'items' / 'footstep_charm.json', {
    'model': {'type': 'minecraft:model', 'model': 'log_servermod:item/footstep_charm'}
})

print('설치 완료: 발자국 부적 → %s' % ASSETS)
