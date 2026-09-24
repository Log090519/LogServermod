# -*- coding: utf-8 -*-
"""귀환 주문서 · 경험치 병 아이콘 (16x16). 픽셀을 직접 찍는다.

    cd tools/consumables
    python draw.py       # textures/, preview_consumables.png
    python install.py    # src/main/resources 로 복사

경험치 병은 바닐라 경험치 병과 헷갈리지 않게 둥근 플라스크에 코르크 마개, 연두 물약으로 그렸다.
"""
import pathlib

from PIL import Image

HERE = pathlib.Path(__file__).resolve().parent
TEX = HERE / 'textures'
TEX.mkdir(exist_ok=True)


def paint(rows, palette):
    assert len(rows) == 16 and all(len(r) == 16 for r in rows), [len(r) for r in rows]
    im = Image.new('RGBA', (16, 16), (0, 0, 0, 0))
    for y, row in enumerate(rows):
        for x, ch in enumerate(row):
            if ch != '.':
                im.putpixel((x, y), palette[ch])
    return im


# 귀환 주문서 — 위아래가 말린 양피지 가운데에 푸른 귀환 문양(빛나는 고리).
SCROLL = [
    "................",
    "..DDDDDDDDDDDD..",
    ".DLLLLLLLLLLLLD.",
    "..DDDDDDDDDDDD..",
    "...PPPPPPPPPp...",
    "...PPPPbbPPPp...",
    "...PPPbccbPPp...",
    "...PPbcWWcbPp...",
    "...PPbcWWcbPp...",
    "...PPPbccbPPp...",
    "...PPPPbbPPPp...",
    "...PqqqPqqqPp...",
    "...PPPPPPPPPp...",
    "..DDDDDDDDDDDD..",
    ".DLLLLLLLLLLLLD.",
    "..DDDDDDDDDDDD..",
]
SCROLL_PALETTE = {
    'D': (122, 84, 50, 255), 'L': (196, 150, 98, 255),
    'P': (240, 224, 186, 255), 'p': (206, 184, 140, 255), 'q': (170, 150, 120, 255),
    'b': (84, 104, 226, 255), 'c': (140, 170, 255, 255), 'W': (228, 240, 255, 255),
}

# 경험치 병 — 코르크 마개 둥근 플라스크, 연두 물약에 반짝임 하나.
BOTTLE = [
    "................",
    ".....kkkkkk.....",
    ".....kKKKKk.....",
    "......geeg......",
    "......geeg......",
    ".....geeeeg.....",
    "....geeeeeeg....",
    "...geLLLLLLeg...",
    "..gLLLLLLLLLLg..",
    "..gLLLyLLLLLLg..",
    "..gLLyWyLLLLlg..",
    "..gLLLyLLLLLlg..",
    "..gLLLLLLLLllg..",
    "...gLLLLLLllg...",
    "....gggggggg....",
    "................",
]
BOTTLE_PALETTE = {
    'k': (112, 74, 42, 255), 'K': (164, 114, 68, 255),
    'g': (170, 214, 234, 255), 'e': (214, 238, 255, 90),
    'L': (124, 222, 64, 255), 'l': (80, 168, 40, 255), 'y': (204, 255, 116, 255),
    'W': (255, 255, 232, 255),
}


def main():
    scroll = paint(SCROLL, SCROLL_PALETTE)
    bottle = paint(BOTTLE, BOTTLE_PALETTE)
    scroll.save(TEX / 'return_scroll.png')
    bottle.save(TEX / 'exp_bottle.png')

    sheet = Image.new('RGBA', (2 * 200 + 30, 220), (54, 57, 63, 255))
    for i, im in enumerate((scroll, bottle)):
        sheet.alpha_composite(im.resize((192, 192), Image.NEAREST), (14 + i * 208, 14))
    sheet.convert('RGB').save(HERE / 'preview_consumables.png')
    print('그림 완료: textures/, preview_consumables.png')


if __name__ == '__main__':
    main()
