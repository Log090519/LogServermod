# -*- coding: utf-8 -*-
"""프로펠러 모자 리소스를 모드에 설치한다. draw.py 로 그린 뒤 이걸 돌린다.

    cd tools/hat
    python draw.py
    python install.py

화면 속(gui)에서는 평면 아이콘을 쓴다 — 3D 모자는 납작해서 아이콘으로 작게 보이면
알아보기 어렵다. 바람개비처럼 핫바에서 선택하거나 마우스로 집으면 아이콘 프로펠러도 돈다.
머리·손·바닥·액자는 3D 모델이고 프로펠러가 늘 돈다.
"""
import json
import pathlib
import shutil

HERE = pathlib.Path(__file__).resolve().parent
ASSETS = HERE.parents[1] / 'src' / 'main' / 'resources' / 'assets' / 'log_servermod'

# 날개: 180도 8프레임 × 1틱 = 한 바퀴 0.8초. 아이콘도 같은 박자.
MCMETA = {'animation': {'frametime': 1}}


def dump(path, obj):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(obj, indent=2, ensure_ascii=False) + '\n',
                    encoding='utf-8', newline='\n')


def model(ref):
    return {'type': 'minecraft:model', 'model': ref}


tex = ASSETS / 'textures' / 'item'
tex.mkdir(parents=True, exist_ok=True)
for name in ('propeller_hat', 'propeller_hat_blades', 'propeller_hat_icon', 'propeller_hat_icon_spin'):
    shutil.copyfile(HERE / 'textures' / (name + '.png'), tex / (name + '.png'))
for name in ('propeller_hat_blades', 'propeller_hat_icon_spin'):
    dump(tex / (name + '.png.mcmeta'), MCMETA)

for name in ('propeller_hat', 'propeller_hat_icon', 'propeller_hat_icon_spin'):
    shutil.copyfile(HERE / 'model' / (name + '.json'), ASSETS / 'models' / 'item' / (name + '.json'))

icon = model('log_servermod:item/propeller_hat_icon')
icon_spin = model('log_servermod:item/propeller_hat_icon_spin')

dump(ASSETS / 'items' / 'propeller_hat.json', {
    'model': {
        'type': 'minecraft:select',
        'property': 'minecraft:display_context',
        'cases': [{
            'when': ['gui'],
            'model': {
                'type': 'minecraft:condition',
                'property': 'minecraft:selected',
                'on_true': icon_spin,
                'on_false': {
                    'type': 'minecraft:condition',
                    'property': 'minecraft:carried',
                    'on_true': icon_spin,
                    'on_false': icon,
                },
            },
        }],
        'fallback': model('log_servermod:item/propeller_hat'),
    }
})

print('설치 완료: 프로펠러 모자 → %s' % ASSETS)
