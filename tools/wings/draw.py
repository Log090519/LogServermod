# -*- coding: utf-8 -*-
"""시즌패스 등 날개 그림 네 장(64 x 32)을 그린다. 그린 뒤 install.py 로 모드에 넣는다.

    cd tools/wings
    python draw.py
    python install.py

모델(WingsModel)이 쓰는 자리:
  (0,0)  16 x 20  앞면 — 왼쪽 열이 등뼈, 오른쪽 열이 날개 끝, 위가 어깨
  (16,0) 16 x 20  뒷면 — 앞면을 좌우로 뒤집은 것(뒤에서 볼 때 날개 끝이 바깥으로 오게)
오른쪽 날개는 모델이 같은 그림을 거울로 쓴다. 나머지는 투명.

preview_wings.png 는 네 장을 등 뒤에서 본 모양(왼쪽 날개 + 오른쪽 날개)으로 크게 늘린 것.
"""
import pathlib

from PIL import Image

HERE = pathlib.Path(__file__).resolve().parent
OUT = HERE / 'textures'

W, H = 16, 20

# 열마다 날개가 차지하는 줄(위, 아래). 등뼈 쪽은 짧고, 바깥으로 갈수록 윗선이 솟아 "손목"(10~12열)에서
# 가장 높다. 긴 깃(칼깃)은 바깥 아래로 늘어져 아랫선이 바깥으로 갈수록 길다. 처음엔 가운데가 가장 길어서
# 하트처럼 보였다(10-05).
SHAPE = [
    (6, 10), (5, 11), (4, 12), (3, 13), (2, 14), (2, 15), (1, 15), (1, 16),
    (0, 17), (0, 17), (0, 18), (0, 19), (0, 19), (1, 18), (2, 16), (4, 12),
]


def bottom(col):
    """아랫단을 톱니처럼 — 깃털 끝이 한 장씩 보이게 홀수 열을 한 칸 짧게."""
    top, low = SHAPE[col]
    return low - 1 if col >= 4 and col % 2 == 1 else low


def inside(col, row):
    return 0 <= col < W and SHAPE[col][0] <= row <= bottom(col)


def edge(col, row):
    if not inside(col, row):
        return False
    return any(not inside(col + dc, row + dr) for dc, dr in ((1, 0), (-1, 0), (0, 1), (0, -1)))


def lerp(a, b, t):
    return tuple(round(a[i] + (b[i] - a[i]) * t) for i in range(3)) + (255,)


def paint(style):
    """앞면 한 장(16 x 20)을 그린다. style 은 (열, 줄) → 색 함수를 고른다."""
    img = Image.new('RGBA', (W, H), (0, 0, 0, 0))
    px = img.load()

    for col in range(W):
        top = SHAPE[col][0]
        low = bottom(col)
        for row in range(top, low + 1):
            covert = row <= top + 4                    # 위쪽 짧은 깃(덮깃)
            line = not covert and col % 2 == 1         # 긴 깃 사이의 줄
            tip = row >= low - 2                       # 깃 끝
            px[col, row] = style(col, row, edge(col, row), covert, line, tip, row == top + 1)

    return img


def frost(col, row, is_edge, covert, line, tip, highlight):
    if is_edge:
        return (150, 190, 230, 255)
    if (col, row) in {(9, 6), (12, 4), (6, 11), (10, 13), (4, 8)}:
        return (255, 255, 255, 255)                    # 반짝
    if highlight:
        return (255, 255, 255, 255)
    if tip:
        return (182, 216, 246, 255)
    if line:
        return (205, 228, 248, 255)
    return (240, 248, 255, 255)


def owl(col, row, is_edge, covert, line, tip, highlight):
    if is_edge:
        return (150, 144, 134, 255)
    if not covert and (col * 7 + row * 3) % 11 == 0:
        return (72, 64, 56, 255)                       # 흰올빼미 얼룩
    if covert and (col * 5 + row) % 9 == 0:
        return (110, 100, 90, 255)
    if highlight:
        return (255, 255, 250, 255)
    if tip:
        return (214, 208, 198, 255)
    if line:
        return (206, 200, 190, 255)
    return (242, 240, 232, 255)


def ice(col, row, is_edge, covert, line, tip, highlight):
    t = col / (W - 1)
    if is_edge:
        return (40, 108, 200, 255)
    if (col - row) % 7 == 0 and not covert:
        return (236, 252, 255, 255)                    # 금 간 빛
    if highlight:
        return (240, 255, 255, 255)
    if line:
        return lerp((128, 196, 242), (62, 132, 222), t)
    if tip:
        return lerp((150, 214, 250), (72, 150, 236), t)
    return lerp((200, 244, 255), (92, 170, 244), t)


STARS = {(3, 9): 'big', (7, 4): 'big', (11, 9): 'big', (9, 15): 'big', (13, 5): 'small',
         (5, 13): 'small', (2, 6): 'small', (8, 10): 'small', (12, 13): 'small', (6, 1): 'small'}


def night_sky(col, row, is_edge, covert, line, tip, highlight):
    t = col / (W - 1)
    if is_edge:
        return (18, 22, 56, 255)
    star = STARS.get((col, row))
    if star == 'big':
        return (255, 238, 150, 255)
    if star == 'small':
        return (200, 220, 255, 255)
    if line:
        return lerp((30, 38, 92), (52, 32, 102), t)
    if tip:
        return lerp((34, 44, 104), (62, 38, 118), t)
    return lerp((42, 54, 124), (72, 44, 134), t)


STYLES = {'frost': frost, 'owl': owl, 'ice': ice, 'night_sky': night_sky}


def sheet(front):
    out = Image.new('RGBA', (64, 32), (0, 0, 0, 0))
    out.paste(front, (0, 0))
    out.paste(front.transpose(Image.FLIP_LEFT_RIGHT), (16, 0))
    return out


def main():
    OUT.mkdir(exist_ok=True)
    scale = 12
    preview = Image.new('RGBA', (len(STYLES) * (2 * W + 4) * scale, (H + 2) * scale), (90, 90, 90, 255))

    for i, (name, style) in enumerate(STYLES.items()):
        front = paint(style)
        sheet(front).save(OUT / (name + '.png'))

        # 등 뒤에서 본 모양: 왼쪽 날개(바깥 끝이 왼쪽) + 오른쪽 날개
        pair = Image.new('RGBA', (2 * W, H), (0, 0, 0, 0))
        pair.paste(front.transpose(Image.FLIP_LEFT_RIGHT), (0, 0))
        pair.paste(front, (W, 0))
        big = pair.resize((2 * W * scale, H * scale), Image.NEAREST)
        preview.alpha_composite(big, (i * (2 * W + 4) * scale + 2 * scale, scale))

    preview.save(HERE / 'preview_wings.png')
    print('그림 완료:', ', '.join(STYLES))


if __name__ == '__main__':
    main()
