# -*- coding: utf-8 -*-
"""모드 아이콘(10-25 사용자 "모드 이미지 나오는 게 없더라, 잎이든 뭐든") — 런처 · 모드 목록에 뜨는 128x128 그림.

    python tools/leaf/icon.py

잎 아이콘(tools/leaf/draw.py 의 14x15)을 한 픽셀 = 7x7 로 그대로 키워(뭉개지지 않게) 우리 창과 같은 연두 판(LeafUi 의 판 · 테두리 색)
가운데에 얹는다. 결과: src/main/resources/assets/log_servermod/icon.png (fabric.mod.json 의 "icon").
"""
import pathlib

from PIL import Image, ImageDraw

HERE = pathlib.Path(__file__).resolve().parent
RES = HERE.parents[1] / 'src' / 'main' / 'resources' / 'assets' / 'log_servermod'
LEAF = RES / 'textures' / 'gui' / 'sprites' / 'coins' / 'leaf.png'

SIZE = 128
SCALE = 7
PANEL = (231, 239, 217, 255)       # LeafUi C_PANEL
LIGHT = (244, 248, 236, 255)       # C_PANEL_LIGHT
OUTLINE = (59, 90, 43, 255)        # C_OUTLINE

leaf = Image.open(LEAF).convert('RGBA')
big = leaf.resize((leaf.width * SCALE, leaf.height * SCALE), Image.NEAREST)

icon = Image.new('RGBA', (SIZE, SIZE), (0, 0, 0, 0))
draw = ImageDraw.Draw(icon)
draw.rounded_rectangle([0, 0, SIZE - 1, SIZE - 1], radius=22, fill=OUTLINE)
draw.rounded_rectangle([5, 5, SIZE - 6, SIZE - 6], radius=18, fill=PANEL)
draw.rounded_rectangle([9, 9, SIZE - 10, 40], radius=14, fill=LIGHT)   # 위쪽 빛
draw.rounded_rectangle([9, 28, SIZE - 10, SIZE - 10], radius=14, fill=PANEL)

icon.alpha_composite(big, ((SIZE - big.width) // 2, (SIZE - big.height) // 2))
icon.save(RES / 'icon.png')
icon.resize((SIZE * 2, SIZE * 2), Image.NEAREST).save(HERE / 'preview_icon.png')
print('icon.png', icon.size)
