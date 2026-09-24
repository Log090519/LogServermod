# -*- coding: utf-8 -*-
"""강화 망치 — 바닐라 도구처럼 대각선으로 놓인 망치. 16x16.

    cd tools/hammer
    python draw.py       # textures/reinforce_hammer.png, preview_hammer.png
    python install.py    # src/main/resources 로 복사

손잡이는 왼쪽 아래 → 오른쪽 위(바닐라 도구와 같은 방향), 쇠머리는 그와 직각.
16배 캔버스에 그린 뒤 칸마다 가장 넓은 색을 고른다(바람개비와 같은 방식).
"""
import math
import pathlib
from PIL import Image

HERE = pathlib.Path(__file__).resolve().parent
TEX = HERE / 'textures'
TEX.mkdir(exist_ok=True)

SCALE = 16
SIZE = 16
THRESHOLD = 0.42   # 칸의 이 비율 이상을 차지한 색만 찍는다

WOOD = (150, 108, 60)
WOOD_DARK = (96, 66, 34)
IRON = (178, 180, 188)
IRON_LIGHT = (232, 234, 240)
IRON_DARK = (104, 106, 116)
GOLD = (250, 206, 72)
GOLD_DARK = (196, 140, 36)

# 손잡이: 왼쪽 아래 끝 → 쇠머리 가운데. 쇠머리는 손잡이에 직각인 막대.
HANDLE_FROM = (2.0, 14.0)
HEAD_CENTER = (10.0, 6.0)
HANDLE_WIDTH = 1.7
HEAD_LENGTH = 8.4      # 쇠머리 긴 쪽 (오른쪽 아래 ↔ 왼쪽 위)
HEAD_THICK = 5.0       # 쇠머리 두께 (손잡이 방향)
BAND = 1.1             # 쇠머리와 손잡이가 만나는 금색 띠 두께

# 손잡이 방향(오른쪽 위)과 쇠머리 방향(오른쪽 아래)의 단위벡터
_hx, _hy = HEAD_CENTER[0] - HANDLE_FROM[0], HEAD_CENTER[1] - HANDLE_FROM[1]
_hl = math.hypot(_hx, _hy)
ALONG = (_hx / _hl, _hy / _hl)           # 손잡이 → 쇠머리
ACROSS = (-ALONG[1], ALONG[0])           # 쇠머리 긴 쪽 (오른쪽 아래)


def classify(x, y):
    """캔버스 한 점(픽셀 단위 좌표)이 무슨 색인지. 아무것도 아니면 None."""

    # 쇠머리 좌표계: a = 손잡이 방향 성분, b = 쇠머리 긴 쪽 성분
    dx, dy = x - HEAD_CENTER[0], y - HEAD_CENTER[1]
    a = dx * ALONG[0] + dy * ALONG[1]
    b = dx * ACROSS[0] + dy * ACROSS[1]

    if abs(a) <= HEAD_THICK / 2 and abs(b) <= HEAD_LENGTH / 2:
        edge = 0.95
        if a >= HEAD_THICK / 2 - edge:            # 바깥(오른쪽 위) 면 — 빛을 받는다
            return IRON_LIGHT
        if b <= -HEAD_LENGTH / 2 + edge:          # 왼쪽 위 끝
            return IRON_LIGHT
        if a <= -HEAD_THICK / 2 + edge:           # 손잡이 쪽 면 — 그늘
            return IRON_DARK
        if b >= HEAD_LENGTH / 2 - edge:           # 오른쪽 아래 끝
            return IRON_DARK
        return IRON

    # 손잡이: 왼쪽 아래 끝부터 쇠머리까지
    px, py = x - HANDLE_FROM[0], y - HANDLE_FROM[1]
    t = px * ALONG[0] + py * ALONG[1]
    s = px * ACROSS[0] + py * ACROSS[1]

    if -0.6 <= t <= _hl and abs(s) <= HANDLE_WIDTH / 2:
        # 쇠머리 바로 아래 금색 띠 — "강화"용 망치라는 표시
        if _hl - HEAD_THICK / 2 - BAND <= t:
            return GOLD if s < 0 else GOLD_DARK
        return WOOD if s < 0 else WOOD_DARK

    return None


def hammer():

    image = Image.new('RGBA', (SIZE, SIZE), (0, 0, 0, 0))
    pixels = image.load()

    for cy in range(SIZE):
        for cx in range(SIZE):

            counts = {}

            for sy in range(SCALE):
                for sx in range(SCALE):
                    color = classify(cx + (sx + 0.5) / SCALE, cy + (sy + 0.5) / SCALE)
                    if color is not None:
                        counts[color] = counts.get(color, 0) + 1

            if not counts:
                continue

            color, count = max(counts.items(), key=lambda item: item[1])
            total = sum(counts.values())

            # 칸을 충분히 덮었을 때만 찍는다. 색은 그 칸에서 가장 넓은 것.
            if total / (SCALE * SCALE) >= THRESHOLD:
                pixels[cx, cy] = color + (255,)

    trim_spurs(pixels)

    return image


def trim_spurs(pixels):
    """쇠머리 모서리에서 한 칸만 삐죽 나온 픽셀을 지운다.

    45도로 돌린 사각형은 16픽셀에서 꼭짓점이 한 칸짜리 가시로 남아 지저분하다.
    상하좌우 이웃이 하나뿐인 쇠 픽셀이 그 가시다. 손잡이 끝은 원래 가늘어서 건드리지 않는다.
    """

    iron = {IRON + (255,), IRON_LIGHT + (255,), IRON_DARK + (255,)}
    spurs = []

    for y in range(SIZE):
        for x in range(SIZE):

            if pixels[x, y] not in iron:
                continue

            neighbours = sum(
                1 for nx, ny in ((x + 1, y), (x - 1, y), (x, y + 1), (x, y - 1))
                if 0 <= nx < SIZE and 0 <= ny < SIZE and pixels[nx, ny][3] > 0)

            if neighbours <= 1:
                spurs.append((x, y))

    for x, y in spurs:
        pixels[x, y] = (0, 0, 0, 0)


def preview(image, scale=24):
    """확인용 확대본. 체크무늬 바탕에 올린다."""

    big = image.resize((SIZE * scale, SIZE * scale), Image.NEAREST)
    board = Image.new('RGBA', big.size)
    tiles = board.load()

    for y in range(big.size[1]):
        for x in range(big.size[0]):
            light = ((x // scale) + (y // scale)) % 2 == 0
            tiles[x, y] = (70, 70, 70, 255) if light else (55, 55, 55, 255)

    board.alpha_composite(big)
    return board


if __name__ == '__main__':
    icon = hammer()
    icon.save(TEX / 'reinforce_hammer.png')
    preview(icon).save(HERE / 'preview_hammer.png')
    print('그림 완료: textures/reinforce_hammer.png, preview_hammer.png')
