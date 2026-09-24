# -*- coding: utf-8 -*-
"""폭죽 지팡이 · 비눗방울 막대 아이콘 (16x16). 픽셀을 직접 찍는다.

    cd tools/wands
    python draw.py       # textures/, preview_wands.png
    python install.py    # src/main/resources 로 복사

바닐라 도구처럼 왼쪽 아래 → 오른쪽 위 대각선으로 들고, 끝에 별(폭죽) / 고리(비눗방울)가 달렸다.
비눗방울 자체는 텍스처가 아니라 파티클이다 — 바닐라 bubble 그림을 쓰되 물 밖에서도
떠다니게 만든 우리 파티클(kr.servermod.client.SoapBubbleParticle).
"""
import pathlib

from PIL import Image

HERE = pathlib.Path(__file__).resolve().parent
TEX = HERE / 'textures'
TEX.mkdir(exist_ok=True)


def paint(rows, palette):
    im = Image.new('RGBA', (16, 16), (0, 0, 0, 0))
    for y, row in enumerate(rows):
        for x, ch in enumerate(row):
            if ch != '.':
                im.putpixel((x, y), palette[ch])
    return im


# 폭죽 지팡이 — 어두운 나무 막대 끝에 노란 별, 주변에 반짝이.
FIREWORK = [
    "...........Y....",
    "..........YYY...",
    "...p....YYYWYYY.",
    "..ppp....YYYYY..",
    "...p.....YYyYY..",
    ".........YY.YY..",
    "........bY...Y..",
    ".......bB.......",
    "......bB......c.",
    ".....bB......ccc",
    "....bB........c.",
    "...bB...........",
    "..bB............",
    ".bB.............",
    ".B..............",
    "................",
]
FIREWORK_PALETTE = {
    'Y': (255, 214, 64, 255), 'y': (214, 160, 30, 255), 'W': (255, 250, 214, 255),
    'b': (70, 44, 30, 255), 'B': (120, 82, 52, 255),
    'p': (255, 120, 190, 255), 'c': (110, 220, 255, 255),
}

# 비눗방울 막대 — 연분홍 플라스틱 막대 끝에 고리, 고리 안엔 옅은 비누막. 작은 방울 하나.
BUBBLE = [
    "..........RRR...",
    ".........RfffR..",
    "...o....RffWffR.",
    "..o.o...RfffffR.",
    "...o....RfffffR.",
    ".........RfffR..",
    "........sSRRR...",
    ".......sS.......",
    "......sS........",
    ".....sS.........",
    "....sS..........",
    "...sS...........",
    "..sS............",
    ".sS.............",
    ".S..............",
    "................",
]
BUBBLE_PALETTE = {
    'R': (120, 200, 255, 255), 'f': (190, 235, 255, 110), 'W': (255, 255, 255, 200),
    's': (220, 120, 170, 255), 'S': (255, 170, 210, 255),
    'o': (170, 225, 255, 255),
}


def main():
    firework = paint(FIREWORK, FIREWORK_PALETTE)
    bubble = paint(BUBBLE, BUBBLE_PALETTE)
    firework.save(TEX / 'firework_wand.png')
    bubble.save(TEX / 'bubble_wand.png')

    sheet = Image.new('RGBA', (2 * 200 + 30, 220), (54, 57, 63, 255))
    for i, im in enumerate((firework, bubble)):
        sheet.alpha_composite(im.resize((192, 192), Image.NEAREST), (14 + i * 208, 14))
    sheet.convert('RGB').save(HERE / 'preview_wands.png')
    print('그림 완료: textures/, preview_wands.png')


if __name__ == '__main__':
    main()
