# -*- coding: utf-8 -*-
"""바람개비 리소스를 모드에 설치한다. draw.py 로 그린 뒤 이걸 돌린다.

    cd tools/pinwheel
    python draw.py       # textures/ 와 preview_*.png/gif 생성
    python install.py    # src/main/resources 로 복사 + 모델 정의 생성

손에 들었을 때만 돌게 하는 방법은 바닐라 삼지창과 같다: display_context 가
gui/ground/fixed/on_shelf 이면 멈춘 모델, 나머지(손·머리 등)는 도는 모델.
"""
import json
import pathlib
import shutil

HERE = pathlib.Path(__file__).resolve().parent

# tools/pinwheel/ 에서 저장소 뿌리로 두 칸 올라간다
ASSETS = HERE.parents[1] / 'src' / 'main' / 'resources' / 'assets' / 'log_servermod'

COLORS = ['red', 'orange', 'yellow', 'green', 'blue', 'indigo', 'purple', 'rainbow']

# 8프레임 × 1틱 = 90도에 0.4초. 날개가 네 개라 90도마다 같은 모양이니 한 바퀴 1.6초.
MCMETA = {'animation': {'frametime': 1}}


def dump(path, obj):
    path.parent.mkdir(parents=True, exist_ok=True)
    # 윈도우에서도 LF 로 쓴다 — 안 그러면 다시 뽑을 때마다 git 이 줄바꿈 경고를 낸다
    path.write_text(json.dumps(obj, indent=2, ensure_ascii=False) + '\n',
                    encoding='utf-8', newline='\n')


for color in COLORS:
    name = 'pinwheel_' + color

    # 텍스처
    tex = ASSETS / 'textures' / 'item'
    tex.mkdir(parents=True, exist_ok=True)
    shutil.copyfile(HERE / 'textures' / (name + '.png'), tex / (name + '.png'))
    shutil.copyfile(HERE / 'textures' / (name + '_spin.png'), tex / (name + '_spin.png'))
    dump(tex / (name + '_spin.png.mcmeta'), MCMETA)

    # 모델 — handheld 라 손에 막대처럼 비스듬히 쥔다
    for suffix in ('', '_spin'):
        dump(ASSETS / 'models' / 'item' / (name + suffix + '.json'), {
            'parent': 'minecraft:item/handheld',
            'textures': {'layer0': 'log_servermod:item/' + name + suffix},
        })

    # 아이템 모델 정의 — 들고 있을 때만 도는 모델
    dump(ASSETS / 'items' / (name + '.json'), {
        'model': {
            'type': 'minecraft:select',
            'property': 'minecraft:display_context',
            'cases': [{
                'when': ['gui', 'ground', 'fixed', 'on_shelf'],
                'model': {'type': 'minecraft:model', 'model': 'log_servermod:item/' + name},
            }],
            'fallback': {'type': 'minecraft:model', 'model': 'log_servermod:item/' + name + '_spin'},
        }
    })

print('설치 완료: %d종 → %s' % (len(COLORS), ASSETS))
