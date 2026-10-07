# -*- coding: utf-8 -*-
"""잎 아이콘 — 인벤토리 위 "내 잎" 칸에 숫자와 함께 그린다(10-07 사용자: "마인크래프트 느낌의 잎 사진").

    python tools/leaf/draw.py

마인크래프트 아이템처럼 한 픽셀 = 화면 한 칸(1:1)으로 그리는 13x14 그림. 글자(8칸)보다 조금 크다.
위로 선 잎 한 장 — 가운데 잎맥, 양옆 잔맥, 아래 꼭지. 좌우 대칭(assert, 아이콘은 좌우가 맞아야 한다 — 사용자).
결과: src/main/resources/assets/log_servermod/textures/gui/sprites/coins/leaf.png (+ 미리보기 preview_leaf.png 8배).
"""
import pathlib

from PIL import Image

HERE = pathlib.Path(__file__).resolve().parent
OUT = HERE.parents[1] / 'src' / 'main' / 'resources' / 'assets' / 'log_servermod' / 'textures' / 'gui' / 'sprites' / 'coins'

# 왼쪽 반(가운데 열 포함)만 적고 오른쪽은 거울로 — 좌우가 어긋날 수 없다.
# o 테두리 · L 잎 · l 밝은 잎 · h 빛 · v 잎맥 · d 그늘 · s 꼭지
HALF = [
    '......o',
    '.....oh',
    '....ohv',
    '...ohlv',
    '..ohlLv',
    '.ohlLLv',
    '.olLvLv',
    'olLLLvv',
    '.oLLLLv',
    '.odLLLv',
    '..odLLv',
    '...oodv',
    '.....os',
    '......s',
]
LEAF = [half + half[:-1][::-1] for half in HALF]

COLORS = {
    'o': (22, 68, 28, 255),
    'L': (66, 158, 58, 255),
    'l': (108, 196, 84, 255),
    'h': (168, 230, 124, 255),
    'v': (36, 104, 40, 255),
    'd': (44, 118, 44, 255),
    's': (112, 82, 40, 255),
}


def main():
    width = max(len(row) for row in LEAF)
    rows = [row.ljust(width, '.') for row in LEAF]
    assert all(row == row[::-1] for row in rows), '잎이 좌우 대칭이 아닙니다'

    im = Image.new('RGBA', (width, len(rows)), (0, 0, 0, 0))
    px = im.load()
    for y, row in enumerate(rows):
        for x, ch in enumerate(row):
            if ch != '.':
                px[x, y] = COLORS[ch]

    OUT.mkdir(parents=True, exist_ok=True)
    im.save(OUT / 'leaf.png')
    im.resize((width * 8, len(rows) * 8), Image.NEAREST).save(HERE / 'preview_leaf.png')
    print('잎 %dx%d → %s' % (width, len(rows), OUT / 'leaf.png'))


if __name__ == '__main__':
    main()
