# -*- coding: utf-8 -*-
"""잎 아이콘 — 인벤토리 위 "내 잎" 칸에 숫자와 함께 그린다(10-07 사용자: "마인크래프트 느낌의 잎 사진").

    python tools/leaf/draw.py

마인크래프트 아이템처럼 한 픽셀 = 화면 한 칸(1:1)으로 그리는 14x15 그림. 글자(8칸)보다 조금 크다.
처음엔 똑바로 선 잎(좌우 대칭)이었는데 "잎을 조금 오른쪽으로 기울여 줄래"(10-07 사용자) → 끝이 오른쪽 위, 꼭지가 왼쪽 아래로
30도쯤 기울였다. 이 크기에서 그림을 돌리거나 식으로 깎으면 뭉개지거나 끝이 뭉툭해져서, 줄마다 잎이 차지하는 칸(SPANS)을
손으로 정하고 테두리·빛·잎맥·그늘은 규칙으로 칠한다.
결과: src/main/resources/assets/log_servermod/textures/gui/sprites/coins/leaf.png (+ 미리보기 preview_leaf.png 8배).
"""
import pathlib

from PIL import Image

HERE = pathlib.Path(__file__).resolve().parent
OUT = HERE.parents[1] / 'src' / 'main' / 'resources' / 'assets' / 'log_servermod' / 'textures' / 'gui' / 'sprites' / 'coins'

WIDTH, HEIGHT = 14, 15

# 줄(y)마다 잎이 차지하는 칸 (왼쪽 x, 오른쪽 x)
SPANS = {0: (10, 10), 1: (9, 11), 2: (7, 12), 3: (6, 12), 4: (5, 13), 5: (4, 13),
         6: (3, 13), 7: (2, 12), 8: (1, 12), 9: (1, 11), 10: (1, 10), 11: (2, 8), 12: (3, 5)}
# 꼭지 — 밑동에서 잎맥 방향 그대로 왼쪽 아래로
STEM = [(3, 13), (2, 14)]

COLORS = {
    'o': (22, 68, 28, 255),       # 테두리
    'L': (66, 158, 58, 255),      # 잎
    'l': (108, 196, 84, 255),     # 밝은 잎(잎맥 왼쪽 위)
    'h': (168, 230, 124, 255),    # 빛(왼쪽 위 가장자리 안쪽)
    'v': (36, 104, 40, 255),      # 잎맥
    'd': (44, 118, 44, 255),      # 그늘(오른쪽 아래 가장자리 안쪽)
    's': (112, 82, 40, 255),      # 꼭지
}


def vein_x(y):
    """잎맥 — 밑동(3.6, 12)에서 끝(10.2, 1)까지 곧게."""
    return 3.6 + (12 - y) * (10.2 - 3.6) / 11


def main():
    inside = {(x, y) for y, (a, b) in SPANS.items() for x in range(a, b + 1)}
    grid = {}
    for (x, y) in inside:
        a, b = SPANS[y]
        vx = vein_x(y)
        if any((x + dx, y + dy) not in inside for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1))):
            ch = 'o'
        elif round(vx) == x and 1 < y < 12:
            ch = 'v'
        elif x < vx:
            ch = 'h' if x == a + 1 and 2 <= y <= 7 else 'l'
        else:
            ch = 'd' if x == b - 1 and y >= 6 else 'L'
        grid[(x, y)] = ch
    for point in STEM:
        grid[point] = 's'

    im = Image.new('RGBA', (WIDTH, HEIGHT), (0, 0, 0, 0))
    px = im.load()
    for (x, y), ch in grid.items():
        px[x, y] = COLORS[ch]

    OUT.mkdir(parents=True, exist_ok=True)
    im.save(OUT / 'leaf.png')
    im.resize((WIDTH * 8, HEIGHT * 8), Image.NEAREST).save(HERE / 'preview_leaf.png')
    print('잎 %dx%d → %s' % (WIDTH, HEIGHT, OUT / 'leaf.png'))


if __name__ == '__main__':
    main()
