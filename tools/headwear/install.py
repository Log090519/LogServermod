# -*- coding: utf-8 -*-
"""머리 코스메틱 리소스를 모드에 설치한다. draw.py 로 그린 뒤 이걸 돌린다.

    cd tools/headwear
    python draw.py
    python install.py

인벤토리 칸에서도 평면 아이콘 대신 3D 모델을 그대로 쓴다 — 왕관·귀는 블록처럼 비스듬히
보여야 알아보기 쉽다. 모델마다 display 값이 들어 있어서 칸 가운데에 맞춰 보인다.
천사 고리는 밝기가 천천히 오르내린다(프레임 사이 보간).
"""
import json
import pathlib
import shutil

HERE = pathlib.Path(__file__).resolve().parent
ASSETS = HERE.parents[1] / 'src' / 'main' / 'resources' / 'assets' / 'log_servermod'

NAMES = ('halo', 'crown', 'cat_ears', 'rabbit_ears', 'fox_ears')


def dump(path, obj):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(obj, indent=2, ensure_ascii=False) + '\n',
                    encoding='utf-8', newline='\n')


tex = ASSETS / 'textures' / 'item'
tex.mkdir(parents=True, exist_ok=True)

for name in NAMES:
    shutil.copyfile(HERE / 'textures' / (name + '.png'), tex / (name + '.png'))
    shutil.copyfile(HERE / 'model' / (name + '.json'), ASSETS / 'models' / 'item' / (name + '.json'))
    dump(ASSETS / 'items' / (name + '.json'), {
        'model': {'type': 'minecraft:model', 'model': 'log_servermod:item/' + name}
    })

# 8프레임 × 4틱 = 1.6초에 한 번 숨 쉬듯. interpolate 로 프레임 사이를 섞는다.
dump(tex / 'halo.png.mcmeta', {'animation': {'frametime': 4, 'interpolate': True}})

print('설치 완료: 머리 코스메틱 %d종 → %s' % (len(NAMES), ASSETS))
