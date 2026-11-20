# -*- coding: utf-8 -*-
"""귀환 주문서 · 경험치 구슬 아이콘 (16x16). 픽셀을 직접 찍는다.

    cd tools/consumables
    python draw.py       # textures/, preview_consumables.png
    python install.py    # src/main/resources 로 복사

경험치 구슬은 4장짜리 움직이는 그림이다(파일 이름은 아이템 번호 exp_bottle 그대로). 11-20 전엔 코르크 마개 플라스크 병이었다.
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

# 경험치 구슬(11-20 사용자 "경험치 병 -> 경험치 구슬로") — 왼쪽 위에서 빛 받는 초록 유리 구슬, 가운데 십자 빛이
# 맥박처럼 커졌다 작아지고 둘레에 별이 번갈아 반짝인다. 4장 띠(16x64) + mcmeta. 아이템 번호는 exp_bottle 그대로.
ORB_RIM = (40, 104, 22, 255)
ORB_DARK = (74, 158, 30, 255)
ORB_MID = (124, 214, 52, 255)
ORB_LIGHT = (196, 248, 96, 255)
ORB_CORE = (240, 255, 170, 255)
ORB_WHITE = (255, 255, 240, 255)
ORB_SPARK = (230, 255, 150, 255)
ORB_SPARK_DIM = (170, 230, 90, 200)
ORB_FRAMES = 4
ORB_FRAMETIME = 4


def lerp(a, b, t):
    return tuple(int(round(a[i] + (b[i] - a[i]) * t)) for i in range(len(a)))


def orb(frame):
    import math
    cx, cy, r = 7.5, 8.0, 6.2
    pulse = [0.0, 0.55, 1.0, 0.55][frame]
    im = Image.new('RGBA', (16, 16), (0, 0, 0, 0))
    for y in range(16):
        for x in range(16):
            d = math.hypot(x - cx, y + 0.5 - cy)
            if d > r:
                continue
            if d > r - 1.05:
                im.putpixel((x, y), ORB_RIM)
                continue
            col = lerp(ORB_LIGHT, ORB_DARK, min(1, math.hypot(x - 4.6, y - 5.0) / (r * 1.6)))
            c = math.hypot(x - cx, y + 0.2 - cy)
            core_r = 2.2 + 0.9 * pulse
            if c < core_r:
                col = lerp(col, ORB_CORE, min(1, 0.45 + 0.55 * (1 - c / core_r)))
            im.putpixel((x, y), col)
    arm = 1 if pulse < 0.5 else 2
    im.putpixel((8, 8), ORB_WHITE)
    for k in range(1, arm + 1):
        for dx, dy in ((k, 0), (-k, 0), (0, k), (0, -k)):
            im.putpixel((8 + dx, 8 + dy), lerp(ORB_CORE, ORB_WHITE, 0.5 if k == 1 else 0.0))
    for p in ((11, 12), (12, 11)):
        im.putpixel(p, ORB_MID)
    for p in ((4, 4), (5, 4), (4, 5)):
        im.putpixel(p, ORB_WHITE)

    def star(sx, sy, big):
        im.putpixel((sx, sy), ORB_SPARK)
        if big:
            for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)):
                im.putpixel((sx + dx, sy + dy), ORB_SPARK_DIM)

    if frame in (0, 1):
        star(14, 1, frame == 1)
    else:
        star(1, 14, frame == 3)
    return im


def main():
    scroll = paint(SCROLL, SCROLL_PALETTE)
    frames = [orb(i) for i in range(ORB_FRAMES)]
    strip = Image.new('RGBA', (16, 16 * ORB_FRAMES), (0, 0, 0, 0))
    for i, f in enumerate(frames):
        strip.paste(f, (0, i * 16))
    scroll.save(TEX / 'return_scroll.png')
    strip.save(TEX / 'exp_bottle.png')
    bottle = frames[2]

    sheet = Image.new('RGBA', (2 * 200 + 30, 220), (54, 57, 63, 255))
    for i, im in enumerate((scroll, bottle)):
        sheet.alpha_composite(im.resize((192, 192), Image.NEAREST), (14 + i * 208, 14))
    sheet.convert('RGB').save(HERE / 'preview_consumables.png')
    print('그림 완료: textures/, preview_consumables.png')


if __name__ == '__main__':
    main()
