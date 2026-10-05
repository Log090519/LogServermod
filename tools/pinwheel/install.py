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

# 32프레임 × 1틱 = 한 바퀴 1.6초 (draw.py 가 360도를 그린다)
MCMETA = {'animation': {'frametime': 1}}

# 손에 들었을 때 크기. 바닐라 handheld(3인칭 0.85, 1인칭 0.68)의 몇 배인지.
# 막대기 크기로는 바람개비 바퀴가 작아 보였다.
HELD_SCALE = 1.25

HANDHELD = {  # 바닐라 models/item/handheld.json 의 display 그대로
    'thirdperson_righthand': {'rotation': [0, -90, 55], 'translation': [0, 4.0, 0.5], 'scale': 0.85},
    'thirdperson_lefthand': {'rotation': [0, 90, -55], 'translation': [0, 4.0, 0.5], 'scale': 0.85},
    'firstperson_righthand': {'rotation': [0, -90, 25], 'translation': [1.13, 3.2, 1.13], 'scale': 0.68},
    'firstperson_lefthand': {'rotation': [0, 90, -25], 'translation': [1.13, 3.2, 1.13], 'scale': 0.68},
}


def held_display():
    display = {}
    for context, t in HANDHELD.items():
        s = round(t['scale'] * HELD_SCALE, 4)
        display[context] = {'rotation': t['rotation'], 'translation': t['translation'],
                            'scale': [s, s, s]}
    return display


def model(ref):
    return {'type': 'minecraft:model', 'model': ref}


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

    # 모델 — handheld 라 손에 막대처럼 비스듬히 쥔다.
    # 멈춘 모델은 화면 속·바닥·액자에서만 쓰여 손 크기가 상관없다. 도는 모델만 키운다.
    dump(ASSETS / 'models' / 'item' / (name + '.json'), {
        'parent': 'minecraft:item/handheld',
        'textures': {'layer0': 'log_servermod:item/' + name},
    })
    dump(ASSETS / 'models' / 'item' / (name + '_spin.json'), {
        'parent': 'minecraft:item/handheld',
        'textures': {'layer0': 'log_servermod:item/' + name + '_spin'},
        'display': held_display(),
    })

    static = model('log_servermod:item/' + name)
    spin = model('log_servermod:item/' + name + '_spin')

    # 아이템 모델 정의
    #   손·머리 등(fallback) → 돈다
    #   바닥·액자·선반        → 멈춘다
    #   화면 속(gui)          → 늘 돈다. 처음엔 핫바에서 고른 칸(selected)·커서에 든 것(carried)만 돌렸는데,
    #                           보조 손(왼손)에 든 것은 둘 다 아니라 인벤토리에서 멈춰 있었다(10-05 사용자).
    #                           아이템 모델 조건에 "보조 손" 이 없어서 화면 속에선 늘 돌린다.
    dump(ASSETS / 'items' / (name + '.json'), {
        'model': {
            'type': 'minecraft:select',
            'property': 'minecraft:display_context',
            'cases': [
                {'when': ['gui'], 'model': spin},
                {'when': ['ground', 'fixed', 'on_shelf'], 'model': static},
            ],
            'fallback': spin,
        }
    })

print('설치 완료: %d종 → %s' % (len(COLORS), ASSETS))
