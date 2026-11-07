# -*- coding: utf-8 -*-
"""겉날개 스킨 그림을 모드에 넣는다. draw.py 로 그린 뒤 이걸 돌린다.

    cd tools/wings
    python draw.py
    python install.py

아이템이 아니라 플레이어 몸에 입히는 그림이라 textures/entity/wings 에 그대로 복사만 한다
(모델은 바닐라 겉날개 — kr.servermod.mixin.ElytraSkinMixin 이 그림만 바꾼다).
"""
import pathlib
import shutil

HERE = pathlib.Path(__file__).resolve().parent
TARGET = HERE.parents[1] / 'src' / 'main' / 'resources' / 'assets' / 'log_servermod' / 'textures' / 'entity' / 'wings'

TARGET.mkdir(parents=True, exist_ok=True)

for png in sorted((HERE / 'textures').glob('*.png')):
    shutil.copyfile(png, TARGET / png.name)
    print('설치:', png.name)

print('설치 완료 →', TARGET)
