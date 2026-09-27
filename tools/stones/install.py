# -*- coding: utf-8 -*-
"""강화석 세 종 텍스처를 모드에 설치한다. draw.py 로 그린 뒤 이걸 돌린다. 모델 파일은 그대로 쓴다."""
import pathlib
import shutil

HERE = pathlib.Path(__file__).resolve().parent
TEXTURES = HERE.parents[1] / 'src' / 'main' / 'resources' / 'assets' / 'log_servermod' / 'textures' / 'item'

for name in ('enchant_stone_fragment', 'enchant_stone', 'processed_enchant_stone'):
    shutil.copyfile(HERE / 'textures' / (name + '.png'), TEXTURES / (name + '.png'))

print('설치 완료: 강화석 3종 → %s' % TEXTURES)
