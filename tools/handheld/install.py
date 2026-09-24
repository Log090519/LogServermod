# -*- coding: utf-8 -*-
"""우산·깃발 리소스를 모드에 설치한다. draw.py 로 그린 뒤 이걸 돌린다.

    cd tools/handheld
    python draw.py
    python install.py

3인칭(남이 볼 때)만 3D 모델이고, 1인칭·인벤토리·바닥·액자는 평면 그림이다.
1인칭에서 3D 우산을 들면 화면이 천으로 다 가려진다.
"""
import json
import pathlib
import shutil

HERE = pathlib.Path(__file__).resolve().parent
ASSETS = HERE.parents[1] / 'src' / 'main' / 'resources' / 'assets' / 'log_servermod'

FLAGS = ('red', 'orange', 'yellow', 'green', 'blue', 'indigo', 'purple', 'rainbow')
THIRD_PERSON = ['thirdperson_righthand', 'thirdperson_lefthand']


def dump(path, obj):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(obj, indent=2, ensure_ascii=False) + '\n',
                    encoding='utf-8', newline='\n')


def model(ref):
    return {'type': 'minecraft:model', 'model': ref}


def split(flat, solid):
    """3인칭이면 3D, 나머지는 평면."""
    return {'model': {
        'type': 'minecraft:select',
        'property': 'minecraft:display_context',
        'cases': [{'when': THIRD_PERSON, 'model': model(solid)}],
        'fallback': model(flat),
    }}


tex = ASSETS / 'textures' / 'item'
models = ASSETS / 'models' / 'item'
tex.mkdir(parents=True, exist_ok=True)
models.mkdir(parents=True, exist_ok=True)


def copy_texture(name):
    shutil.copyfile(HERE / 'textures' / (name + '.png'), tex / (name + '.png'))


def copy_model(name):
    shutil.copyfile(HERE / 'model' / (name + '.json'), models / (name + '.json'))


# 우산
for name in ('umbrella', 'umbrella_icon'):
    copy_texture(name)
    copy_model(name)
dump(ASSETS / 'items' / 'umbrella.json',
     split('log_servermod:item/umbrella_icon', 'log_servermod:item/umbrella'))

# 깃발 — 천은 8프레임 × 2틱(0.8초에 한 번 펄럭)
copy_texture('flag_parts')
for key in FLAGS:
    name = 'flag_' + key
    copy_texture(name)
    copy_texture(name + '_cloth')
    dump(tex / (name + '_cloth.png.mcmeta'), {'animation': {'frametime': 2}})
    copy_model(name)
    copy_model(name + '_3d')
    dump(ASSETS / 'items' / (name + '.json'),
         split('log_servermod:item/' + name, 'log_servermod:item/' + name + '_3d'))

print('설치 완료: 우산, 깃발 %d종 → %s' % (len(FLAGS), ASSETS))
