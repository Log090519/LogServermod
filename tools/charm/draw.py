# -*- coding: utf-8 -*-
"""발자국 부적 — 노란 종이 부적에 붉은 足(발 족)자. 16x16.

    cd tools/charm
    python draw.py       # textures/footstep_charm.png, preview_charm.png
    python install.py    # src/main/resources 로 복사

켜졌는지는 텍스처가 아니라 인챈트 반짝임(ENCHANTMENT_GLINT_OVERRIDE)으로 보여준다.
"""
import json
import pathlib
from PIL import Image, ImageDraw

HERE = pathlib.Path(__file__).resolve().parent
TEX = HERE / 'textures'
TEX.mkdir(exist_ok=True)

PAPER = (242, 208, 96)
PAPER_LIGHT = (255, 232, 150)
PAPER_DARK = (196, 152, 52)
INK = (196, 28, 36)


# 도장 자리: 종이 여백 1칸을 두고 x5~10 · y4~11 (6x8). 픽셀을 직접 찍는다.
# 처음엔 발바닥+발가락을 크게 그려 줄였는데, 16픽셀에선 발가락이 뭉쳐 "古"자처럼 됐다.
# 발 모양 세 가지(맨발·두 발자국·동물 발바닥)도 이 크기에선 얼굴·화살표·클로버로 보였다.
# 足(발 족)은 또렷하게 읽히고, 부적은 원래 한자를 쓰니 그쪽이 더 부적답다.
GLYPH = [   # 足: 위 口 + 아래 止
    ".####.",
    ".#..#.",
    ".####.",
    "...#..",
    ".#.###",
    ".#.#..",
    ".#.#..",
    "######",
]


def charm():
    im = Image.new('RGBA', (16, 16), (0, 0, 0, 0))
    px = im.load()

    # 종이: 세로로 긴 직사각형. 왼쪽·위는 밝게, 오른쪽·아래는 어둡게 (살짝 두께감)
    x0, x1, y0, y1 = 3, 12, 1, 14
    for y in range(y0, y1 + 1):
        for x in range(x0, x1 + 1):
            color = PAPER
            if x == x1 or y == y1:
                color = PAPER_DARK
            elif x == x0 or y == y0:
                color = PAPER_LIGHT
            px[x, y] = color + (255,)

    # 위아래 붉은 획. 세로 테두리는 넣지 않는다 — 넣으면 글자에 붙어 뭉개진다.
    for x in range(x0 + 1, x1):
        px[x, y0 + 1] = INK + (255,)
        px[x, y1 - 1] = INK + (255,)

    for j, row in enumerate(GLYPH):
        for i, ch in enumerate(row):
            if ch == '#':
                px[5 + i, 4 + j] = INK + (255,)
    return im


def main():
    icon = charm()
    icon.save(TEX / 'footstep_charm.png')

    # 미리보기: 꺼진 것 / 켜진 것(반짝임 흉내) — 12배
    Z = 12
    sheet = Image.new('RGBA', (16 * Z * 2 + 60, 16 * Z + 40), (54, 57, 63, 255))
    sheet.alpha_composite(icon.resize((16 * Z, 16 * Z), Image.NEAREST), (20, 20))
    glint = icon.resize((16 * Z, 16 * Z), Image.NEAREST)
    overlay = Image.new('RGBA', glint.size, (0, 0, 0, 0))
    od = ImageDraw.Draw(overlay)
    for i in range(-16 * Z, 16 * Z * 2, 36):
        od.line([(i, 0), (i + 16 * Z, 16 * Z)], fill=(190, 120, 255, 90), width=14)
    masked = Image.composite(overlay, Image.new('RGBA', glint.size, (0, 0, 0, 0)), glint.split()[3])
    glint.alpha_composite(masked)
    sheet.alpha_composite(glint, (16 * Z + 40, 20))
    sheet.save(HERE / 'preview_charm.png')
    print('생성: textures/footstep_charm.png, preview_charm.png')


if __name__ == '__main__':
    main()
