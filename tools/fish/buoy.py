"""낚시 스팟 부표(1.7.0) — 아이템 표시 엔티티로 물 위에 띄우는 모델과 그림.

    python tools/fish/buoy.py

빨강 · 흰 줄 둥근 몸통(물에 반쯤 잠김) · 빨간 뚜껑 · 검은 기둥 · 노란 물고기 깃발 · 불 켜진 꼭대기(밤 여행에도 보이게 빛남).
그림 한 장(16x16)에 칸을 나눠 쓰고, 모델은 요소 여섯 개. 결과:
  assets/log_servermod/textures/item/fishing_buoy.png
  assets/log_servermod/models/item/fishing_buoy.json · items/fishing_buoy.json
"""
import json
import pathlib

from PIL import Image

ROOT = pathlib.Path(__file__).resolve().parents[2]
A = ROOT / 'src/main/resources/assets/log_servermod'

RED = (214, 58, 52, 255)
RED_D = (160, 36, 34, 255)
WHITE = (240, 240, 232, 255)
WHITE_D = (200, 200, 192, 255)
POLE = (52, 50, 56, 255)
POLE_L = (84, 82, 90, 255)
FLAG = (255, 204, 64, 255)
FLAG_D = (222, 160, 30, 255)
FISH = (40, 92, 140, 255)
LAMP = (255, 246, 190, 255)
LAMP_D = (255, 214, 110, 255)


def texture():
    im = Image.new('RGBA', (16, 16), (0, 0, 0, 0))
    px = im.load()
    # 0~7 x 0~7: 몸통 옆면 — 위에서부터 빨강 2 · 흰 2 · 빨강 2 · 흰 2(물에 잠기는 아래)
    for y in range(8):
        for x in range(8):
            band = y // 2
            c = RED if band % 2 == 0 else WHITE
            if x in (0, 7):
                c = RED_D if band % 2 == 0 else WHITE_D
            px[x, y] = c
    # 8~15 x 0~7: 몸통 · 뚜껑 윗면(빨강, 가장자리 짙게)
    for y in range(8):
        for x in range(8, 16):
            px[x, y] = RED_D if x in (8, 15) or y in (0, 7) else RED
    # 0~1 x 8~15: 기둥
    for y in range(8, 16):
        px[0, y] = POLE
        px[1, y] = POLE_L
    # 2~7 x 8~11: 꼭대기 등(빛)
    for y in range(8, 12):
        for x in range(2, 8):
            px[x, y] = LAMP if 3 <= x <= 6 and 9 <= y <= 10 else LAMP_D
    # 8~15 x 8~13: 깃발 — 노란 바탕에 파란 물고기
    for y in range(8, 14):
        for x in range(8, 16):
            px[x, y] = FLAG_D if y in (8, 13) else FLAG
    for x, y in ((10, 10), (11, 10), (12, 10), (11, 11), (12, 11), (13, 11), (10, 11), (9, 10), (9, 11), (14, 10), (14, 12)):
        px[x, y] = FISH
    px[11, 10] = (230, 240, 250, 255)   # 물고기 눈
    return im


def face(u0, v0, u1, v1):
    return {'uv': [u0, v0, u1, v1], 'texture': '#t'}


def model():
    side = face(0, 0, 8, 8)
    top = face(8, 0, 16, 8)
    pole = face(0, 8, 2, 16)
    lamp = face(2, 8, 8, 12)
    flag = face(8, 8, 16, 14)
    elements = [
        # 몸통 — 6x6x6, 아래 절반은 물에 잠긴다(표시 엔티티를 물 위 높이에 둔다)
        {'from': [5, 0, 5], 'to': [11, 6, 11],
         'faces': {d: side for d in ('north', 'south', 'east', 'west')} | {'up': top, 'down': top}},
        # 뚜껑
        {'from': [6, 6, 6], 'to': [10, 7.5, 10],
         'faces': {d: face(0, 0, 8, 2) for d in ('north', 'south', 'east', 'west')} | {'up': top}},
        # 기둥
        {'from': [7.5, 7.5, 7.5], 'to': [8.5, 15, 8.5],
         'faces': {d: pole for d in ('north', 'south', 'east', 'west')}},
        # 꼭대기 등 — 빛남
        {'from': [7, 15, 7], 'to': [9, 17, 9], 'light_emission': 15,
         'faces': {d: lamp for d in ('north', 'south', 'east', 'west', 'up', 'down')}},
        # 깃발 — 앞뒤 두 면
        {'from': [8.5, 10.5, 7.9], 'to': [14, 14.5, 8.1],
         'faces': {'north': flag, 'south': flag, 'up': face(8, 8, 16, 9), 'down': face(8, 13, 16, 14),
                   'east': face(15, 8, 16, 14)}},
    ]
    return {
        'textures': {'t': 'log_servermod:item/fishing_buoy', 'particle': 'log_servermod:item/fishing_buoy'},
        'elements': elements,
    }


def main():
    texture().save(A / 'textures/item/fishing_buoy.png')
    (A / 'models/item/fishing_buoy.json').write_text(json.dumps(model(), indent=2) + '\n')
    (A / 'items/fishing_buoy.json').write_text(json.dumps(
        {'model': {'type': 'minecraft:model', 'model': 'log_servermod:item/fishing_buoy'}}, indent=2) + '\n')
    print('부표 모델 · 그림 저장')


if __name__ == '__main__':
    main()
