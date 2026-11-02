# -*- coding: utf-8 -*-
"""인벤토리 화면의 배낭 단추 그림(20 × 18) + 상점에 보이는 배낭 아이템 그림(16 × 16) — 11-03.

    cd tools/backpackbutton
    python draw.py      # 모드 리소스에 바로 쓰고 preview_button.png 를 만든다

틀은 발자국 단추(tools/footstepbutton)와 같다 — 바닐라 레시피북 단추의 테두리 · 바탕을 쓰고 안쪽만 바꾼다.
안쪽은 가죽 배낭 하나(손잡이 · 덮개 · 금 버클 · 앞주머니). 왼쪽 절반만 그리고 거울로 붙여 좌우 대칭.
바깥 테두리(빈칸과 닿는 몸통)는 어둡게 칠해 바탕에서 떨어져 보이게 한다.
"""
import pathlib
import zipfile
from io import BytesIO

from PIL import Image

HERE = pathlib.Path(__file__).resolve().parent
ASSETS = HERE.parents[1] / 'src' / 'main' / 'resources' / 'assets' / 'log_servermod'
OUT = ASSETS / 'textures' / 'gui' / 'sprites' / 'backpack'
ITEM = ASSETS / 'textures' / 'item' / 'backpack.png'
CLIENT_JAR = pathlib.Path.home() / '.gradle' / 'caches' / 'fabric-loom' / '26.2' / 'minecraft-client.jar'

# 안쪽 16 × 14 의 왼쪽 절반. K 손잡이 · B 몸통 · L 덮개 · G 버클 · P 앞주머니
LEFT = [
    "........",
    ".....KKK",
    "....K...",
    "...BBBBB",
    "..BLLLLL",
    "..BLLLLL",
    "..BLLLLG",
    "..BBBBBG",
    "..BBPPPP",
    "..BBPPPP",
    "..BBPPPP",
    "..BBBBBB",
    "..BBBBBB",
    "...BBBBB",
]

COLORS = {
    'K': (92, 58, 32),
    'B': (150, 98, 54),
    'L': (186, 128, 74),
    'G': (240, 200, 80),
    'P': (124, 80, 44),
    'E': (78, 48, 26),      # 테두리
}


def icon():
    rows = [left + left[::-1] for left in LEFT]
    h, w = len(rows), len(rows[0])
    out = []
    for y, row in enumerate(rows):
        line = []
        for x, ch in enumerate(row):
            if ch == '.':
                line.append(None)
                continue
            edge = ch in 'BL' and any(
                not (0 <= y + dy < h and 0 <= x + dx < w) or rows[y + dy][x + dx] == '.'
                for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)))
            line.append(COLORS['E'] if edge else COLORS[ch])
        out.append(line)
    return out


def vanilla(name):
    with zipfile.ZipFile(CLIENT_JAR) as jar:
        data = jar.read('assets/minecraft/textures/gui/sprites/recipe_book/%s.png' % name)
    return Image.open(BytesIO(data)).convert('RGBA')


def button(name):
    im = vanilla(name)
    background = im.getpixel((3, 2))
    for y in range(2, 16):
        for x in range(2, 18):
            im.putpixel((x, y), background)
    for y, row in enumerate(icon()):
        for x, color in enumerate(row):
            if color is not None:
                im.putpixel((x + 2, y + 2), color + (255,))
    return im


def item():
    im = Image.new('RGBA', (16, 16), (0, 0, 0, 0))
    for y, row in enumerate(icon()):
        for x, color in enumerate(row):
            if color is not None:
                im.putpixel((x, y + 1), color + (255,))
    return im


def main():
    for row in LEFT:
        assert len(row) == 8, row
    OUT.mkdir(parents=True, exist_ok=True)
    button('button').save(OUT / 'button.png')
    button('button_highlighted').save(OUT / 'button_highlighted.png')
    item().save(ITEM)

    # 미리보기: 시즌패스 · 발자국 · 배낭 단추 + 아이템을 나란히, 10배
    z = 10
    sprites = OUT.parent
    sheet = Image.new('RGBA', (4 * 22 * z + 20, 2 * (18 * z) + 30), (198, 198, 198, 255))
    for r, state in enumerate(('button', 'button_highlighted')):
        row = [Image.open(sprites / 'season_pass' / (state + '.png')).convert('RGBA'),
               Image.open(sprites / 'footstep' / (state + '.png')).convert('RGBA'),
               button(state)]
        for c, im in enumerate(row):
            sheet.alpha_composite(im.resize((20 * z, 18 * z), Image.NEAREST), (10 + c * 22 * z, 10 + r * (18 * z + 10)))
    sheet.alpha_composite(item().resize((16 * z, 16 * z), Image.NEAREST), (10 + 3 * 22 * z, 10))
    sheet.save(HERE / 'preview_button.png')
    print('그림 저장:', OUT, ITEM)


if __name__ == '__main__':
    main()
