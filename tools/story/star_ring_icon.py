# -*- coding: utf-8 -*-
"""6장 「별우물」 별지기 고리 아이콘(16x16, 12-04) — 안쪽에 별 하나가 새겨진 쇠고리(4장 「고리 안쪽에 별 하나」).

    python tools/story/star_ring_icon.py   # → src/main/resources/assets/log_servermod/textures/item/star_ring.png
"""
import math
import os

from PIL import Image

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
OUT = os.path.join(ROOT, 'src/main/resources/assets/log_servermod/textures/item/star_ring.png')

DARK = (58, 60, 70, 255)
IRON = (150, 154, 166, 255)
IRON_L = (204, 208, 218, 255)
IRON_D = (104, 108, 120, 255)
STAR = (236, 244, 255, 255)
STAR_D = (150, 196, 236, 255)

img = Image.new('RGBA', (16, 16), (0, 0, 0, 0))
px = img.load()
cx, cy = 7.5, 7.5
for y in range(16):
    for x in range(16):
        d = math.hypot(x - cx, y - cy)
        if 4.6 <= d < 7.2:
            # 빛은 왼쪽 위에서 — 바깥 테두리는 어둡게, 고리 몸은 각도에 따라 밝기
            if d >= 6.4 or d < 5.0:
                px[x, y] = DARK
            else:
                light = math.cos(math.atan2(y - cy, x - cx) + math.pi * 0.75)
                px[x, y] = IRON_L if light > 0.45 else IRON if light > -0.35 else IRON_D
# 안쪽 별(네 갈래)
for x, y in [(7, 7), (8, 7), (7, 8), (8, 8)]:
    px[x, y] = STAR
for x, y in [(7, 5), (8, 6), (7, 6), (10, 7), (9, 8), (9, 7), (8, 10), (7, 9), (8, 9), (5, 8), (6, 7), (6, 8)]:
    px[x, y] = STAR_D
img.save(OUT)
print(OUT)
