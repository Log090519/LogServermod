# -*- coding: utf-8 -*-
"""강화석 파편 · 강화석 · 가공 강화석 아이콘 (16x16). 픽셀을 직접 찍는다.

    cd tools/stones
    python draw.py       # textures/, preview_stones.png
    python install.py    # src/main/resources 로 복사

예전 그림은 256x256 고해상도라 바닐라 16픽셀 아이템 사이에서 혼자 뭉개져 보였고, 셋 다 같은
보라 수정이라 구분이 안 됐다(사용자 지적). 이름 색(파편 노랑 · 강화석 하늘 · 가공 보라)에 맞추고
모양도 갈랐다 — 파편은 부서진 조각 여럿, 강화석은 원석 하나, 가공 강화석은 금테를 두른 보석.
"""
import pathlib

from PIL import Image

HERE = pathlib.Path(__file__).resolve().parent
TEX = HERE / 'textures'
TEX.mkdir(exist_ok=True)


def stamp(im, rows, ox, oy, palette):
    for y, row in enumerate(rows):
        for x, ch in enumerate(row):
            if ch != '.':
                im.putpixel((ox + x, oy + y), palette[ch])


def canvas():
    return Image.new('RGBA', (16, 16), (0, 0, 0, 0))


# 강화석 파편 — 노란 조각 셋. 큰 조각 하나에 작은 부스러기 둘.
SHARD_BIG = [
    "...O...",
    "..OHO..",
    ".OHLMO.",
    ".OLLMO.",
    "OHLLMDO",
    "OLLMMDO",
    ".OLMDO.",
    ".OMDDO.",
    "..ODO..",
    "...O...",
]
SHARD_SMALL = [
    "..O..",
    ".OHO.",
    "OLMDO",
    ".OMO.",
    "..O..",
]
FRAGMENT_PALETTE = {
    'O': (104, 66, 12, 255), 'D': (196, 128, 22, 255), 'M': (238, 182, 40, 255),
    'L': (255, 224, 100, 255), 'H': (255, 248, 204, 255),
}

# 강화석 — 하늘색 원석 하나, 왼쪽 아래 → 오른쪽 위로 눕힌 길쭉한 마름모 결정.
# 손으로 찍은 막대 모양은 연필처럼 보여서, 꼭짓점 넷을 잡고 면을 계산해 찍는다.
STONE_PALETTE = {
    'O': (18, 58, 92, 255), 'D': (38, 126, 180, 255), 'M': (78, 188, 232, 255),
    'L': (150, 228, 255, 255), 'H': (204, 246, 255, 255), 'W': (255, 255, 255, 255),
}


def draw_stone():
    """길쭉한 마름모 결정. 가운데서 네 꼭짓점으로 면을 나눠 왼쪽 위가 빛을 받게 칠한다."""

    center = (8.0, 8.0)
    top, left, bottom, right = (15.0, 1.0), (5.2, 5.2), (1.0, 15.0), (10.8, 10.8)
    faces = [(top, left, 'H'), (left, bottom, 'L'), (bottom, right, 'D'), (right, top, 'M')]

    def in_triangle(p, a, b, c):
        def side(p1, p2, p3):
            return (p1[0] - p3[0]) * (p2[1] - p3[1]) - (p2[0] - p3[0]) * (p1[1] - p3[1])
        d1, d2, d3 = side(p, a, b), side(p, b, c), side(p, c, a)
        return not ((d1 < 0 or d2 < 0 or d3 < 0) and (d1 > 0 or d2 > 0 or d3 > 0))

    shade_at = {}
    for y in range(16):
        for x in range(16):
            p = (x + 0.5, y + 0.5)
            for a, b, shade in faces:
                if in_triangle(p, center, a, b):
                    shade_at[(x, y)] = shade
                    break

    # 꼭대기 근처 밝은 면에 반짝임 두 점
    for spot in ((12, 3), (11, 4)):
        if shade_at.get(spot) == 'H':
            shade_at[spot] = 'W'

    im = canvas()
    for (x, y), shade in shade_at.items():
        im.putpixel((x, y), STONE_PALETTE[shade])

    for y in range(16):
        for x in range(16):
            if (x, y) not in shade_at and any(
                    (x + dx, y + dy) in shade_at for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1))):
                im.putpixel((x, y), STONE_PALETTE['O'])
    return im


# 가공 강화석 — 금테 안의 보라 보석. 왼쪽 위가 빛을 받고, 오른쪽 위에 반짝임.
PROCESSED = [
    "............S...",
    "...........SWS..",
    "......gggg..S...",
    "....ggGGGGgg....",
    "...gGHWLLLPGg...",
    "..gGHWLLLPPPGg..",
    "..gGLLLLPPPDGg..",
    "..gGLLLPPPDDGg..",
    "..gGPPPPPDDDGg..",
    "..gGPPPDDDDDGg..",
    "...gGPDDDDDGg...",
    "....ggGGGGgg....",
    "......gggg......",
    "................",
    "................",
    "................",
]
PROCESSED_PALETTE = {
    'g': (116, 76, 18, 255), 'G': (240, 190, 60, 255), 'S': (255, 236, 170, 255),
    'W': (255, 246, 255, 255), 'H': (240, 204, 255, 255), 'L': (198, 140, 255, 255),
    'P': (148, 80, 228, 255), 'D': (88, 40, 158, 255),
}


def main():
    for rows in (PROCESSED,):
        assert len(rows) == 16 and all(len(r) == 16 for r in rows), [len(r) for r in rows]

    fragment = canvas()
    stamp(fragment, SHARD_BIG, 5, 2, FRAGMENT_PALETTE)
    stamp(fragment, SHARD_SMALL, 0, 9, FRAGMENT_PALETTE)
    stamp(fragment, SHARD_SMALL, 11, 8, FRAGMENT_PALETTE)

    stone = draw_stone()

    processed = canvas()
    # 한 줄 내려서 가운데 맞춤(위에 반짝임이 있어 위로 쏠려 보인다)
    stamp(processed, PROCESSED, 0, 1, PROCESSED_PALETTE)

    images = {'enchant_stone_fragment': fragment, 'enchant_stone': stone,
              'processed_enchant_stone': processed}

    for name, im in images.items():
        im.save(TEX / (name + '.png'))

    sheet = Image.new('RGBA', (3 * 200 + 30, 220), (54, 57, 63, 255))
    for i, im in enumerate(images.values()):
        sheet.alpha_composite(im.resize((192, 192), Image.NEAREST), (14 + i * 208, 14))
    sheet.convert('RGB').save(HERE / 'preview_stones.png')
    print('그림 완료: textures/, preview_stones.png')


if __name__ == '__main__':
    main()
