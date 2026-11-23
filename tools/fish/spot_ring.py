"""낚시 스팟 둘레 원(1.7.0, 11-23 사용자 "낚시 스팟을 약간 희미하게 원형으로 알려줬으면") — 물 위에 눕혀 띄우는 판 하나.

    python tools/fish/spot_ring.py

반투명한 하늘빛 흰 고리(가운데 줄이 가장 진하고 안팎으로 옅어짐). 그림 128x128, 고리 가운데 줄은 반지름 RING_PX.
모델은 두께 없는 판 하나(위 · 아래 면) — 아이템 표시 엔티티를 물 위에 두고 {@code FishingSpots} 가 크기를 맞춘다
(판 한 변 = 스팟 지름 x 64 / RING_PX). 결과:
  assets/log_servermod/textures/item/fishing_spot_ring.png
  assets/log_servermod/models/item/fishing_spot_ring.json · items/fishing_spot_ring.json
"""
import json
import math
import pathlib

from PIL import Image

ROOT = pathlib.Path(__file__).resolve().parents[2]
A = ROOT / 'src/main/resources/assets/log_servermod'

SIZE = 128
RING_PX = 60          # 고리 가운데 줄의 반지름(그림 반 폭 64 중) — FishingSpots.RING_FILL 과 맞출 것
HALF_BAND = 2.6       # 가장 진한 띠 반 폭(px)
FADE = 2.2            # 그 밖으로 옅어지는 폭(px)
PEAK_ALPHA = 220      # 가장 진한 곳(0~255) — 물 밑에 두어 물이 덮으니 진하게(그래도 물 너머로 희미하게 보인다)
COLOR = (235, 250, 255)


def texture():
    im = Image.new('RGBA', (SIZE, SIZE), (0, 0, 0, 0))
    px = im.load()
    c = SIZE / 2
    for y in range(SIZE):
        for x in range(SIZE):
            # 픽셀 가운데에서 잰 거리 — 4x4 로 나눠 평균(가장자리 매끈하게)
            total = 0.0
            for sy in range(4):
                for sx in range(4):
                    d = math.hypot(x + (sx + 0.5) / 4 - c, y + (sy + 0.5) / 4 - c)
                    off = abs(d - RING_PX)
                    if off <= HALF_BAND:
                        total += 1.0
                    elif off <= HALF_BAND + FADE:
                        total += 1.0 - (off - HALF_BAND) / FADE
            a = round(PEAK_ALPHA * total / 16)
            # 0.1 아래 알파는 그리는 쪽에서 버려진다 — 남기지 않는다
            if a >= 26:
                px[x, y] = COLOR + (a,)
    return im


def model():
    face = {'uv': [0, 0, 16, 16], 'texture': '#t'}
    return {
        'textures': {'t': 'log_servermod:item/fishing_spot_ring', 'particle': 'log_servermod:item/fishing_spot_ring'},
        'elements': [{
            'from': [0, 8, 0],
            'to': [16, 8, 16],
            'shade': False,
            'faces': {'up': dict(face), 'down': dict(face)},
        }],
    }


def main():
    texture().save(A / 'textures/item/fishing_spot_ring.png')
    (A / 'models/item/fishing_spot_ring.json').write_text(json.dumps(model(), indent=2) + '\n', encoding='utf-8')
    (A / 'items/fishing_spot_ring.json').write_text(json.dumps(
        {'model': {'type': 'minecraft:model', 'model': 'log_servermod:item/fishing_spot_ring'}}, indent=2) + '\n',
        encoding='utf-8')
    print('ok')


if __name__ == '__main__':
    main()
