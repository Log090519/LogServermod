# -*- coding: utf-8 -*-
"""인벤토리 화면의 발자국 단추 그림(20 × 18) — 시즌패스 단추 바로 옆에 붙는다(10-11).
상점에 보이는 발자국 아이템 그림(16 × 16)도 같은 발자국으로 같이 뽑는다(10-11 사용자: 부적 그림 대신 "아이콘도 바꿔").

    cd tools/footstepbutton
    python draw.py      # 모드 리소스에 바로 쓰고 preview_button.png 를 만든다

틀은 시즌패스 단추(tools/passbutton)와 같다 — 바닐라 레시피북 단추의 테두리·바탕을 그대로 쓰고 안쪽만 바꾼다.
안쪽은 맨발 발자국 한 쌍. 왼발만 그리고 거울로 오른발을 만들어 반드시 좌우 대칭이 되게 한다
(시즌패스 단추 때 "대칭이 안 맞는다"는 말을 들었다, 10-05). 바닥 쪽 테두리는 어둡게 — 찍힌 자국처럼.
"""
import pathlib
import sys
import zipfile
from io import BytesIO

from PIL import Image

HERE = pathlib.Path(__file__).resolve().parent
OUT = HERE.parents[1] / 'src' / 'main' / 'resources' / 'assets' / 'log_servermod' / 'textures' / 'gui' / 'sprites' / 'footstep'
ITEM = HERE.parents[1] / 'src' / 'main' / 'resources' / 'assets' / 'log_servermod' / 'textures' / 'item' / 'footstep_charm.png'
CLIENT_JAR = pathlib.Path.home() / '.gradle' / 'caches' / 'fabric-loom' / '26.2' / 'minecraft-client.jar'

# 안쪽 16 × 14 의 왼쪽 절반(8칸). 오른쪽은 이걸 뒤집어 붙인다. 엄지발가락이 안쪽(가운데)으로.
LEFT = [
    "........",
    "...F.FF.",
    ".F...FF.",
    "........",
    ".FFFFFF.",
    ".FFFFFF.",
    ".FFFFFF.",
    ".FFFFF..",
    ".FFFF...",
    ".FFFF...",
    ".FFFFF..",
    ".FFFFF..",
    "..FFF...",
    "........",
]

COLORS = {
    'gold': {'F': (242, 208, 96), 'E': (196, 152, 52)},     # 부적 아이템 그림의 금색
    'brown': {'F': (150, 100, 62), 'E': (104, 66, 40)},     # 흙에 찍힌 자국
}
CHOICE = 'brown'


def icon(colors):
    rows = [left + left[::-1] for left in LEFT]
    out = []
    for y, row in enumerate(rows):
        line = []
        for x, ch in enumerate(row):
            if ch == '.':
                line.append(None)
                continue
            below = rows[y + 1][x] if y + 1 < len(rows) else '.'
            line.append(colors['E'] if below == '.' else colors['F'])
        out.append(line)
    return out


def vanilla(name):
    with zipfile.ZipFile(CLIENT_JAR) as jar:
        data = jar.read('assets/minecraft/textures/gui/sprites/recipe_book/%s.png' % name)
    return Image.open(BytesIO(data)).convert('RGBA')


def button(name, colors):
    im = vanilla(name)
    background = im.getpixel((3, 2))          # 안쪽 바탕색(책이 닿지 않는 자리)
    for y in range(2, 16):
        for x in range(2, 18):
            im.putpixel((x, y), background)
    for y, row in enumerate(icon(colors)):
        for x, color in enumerate(row):
            if color is not None:
                im.putpixel((x + 2, y + 2), color + (255,))
    return im


def item(colors):
    """상점 아이템 그림 — 단추 안쪽 16 × 14 그대로를 16 × 16 가운데(위아래 한 칸씩)에."""
    im = Image.new('RGBA', (16, 16), (0, 0, 0, 0))
    for y, row in enumerate(icon(colors)):
        for x, color in enumerate(row):
            if color is not None:
                im.putpixel((x, y + 1), color + (255,))
    return im


def main():
    for row in LEFT:
        assert len(row) == 8, row
    choice = sys.argv[1] if len(sys.argv) > 1 else CHOICE
    OUT.mkdir(parents=True, exist_ok=True)
    normal = button('button', COLORS[choice])
    highlighted = button('button_highlighted', COLORS[choice])
    normal.save(OUT / 'button.png')
    highlighted.save(OUT / 'button_highlighted.png')
    item(COLORS[choice]).save(ITEM)

    # 미리보기: 레시피북 · 시즌패스 · 발자국(색마다) 단추를 나란히, 10배
    pass_dir = OUT.parent / 'season_pass'
    z = 10
    sheet_rows = []
    for state in ('button', 'button_highlighted'):
        row = [vanilla(state), Image.open(pass_dir / (state + '.png')).convert('RGBA')]
        row += [button(state, COLORS[name]) for name in COLORS]
        sheet_rows.append(row)
    cols = len(sheet_rows[0])
    sheet = Image.new('RGBA', (cols * 22 * z + 20, 2 * (18 * z) + 30), (198, 198, 198, 255))
    for r, row in enumerate(sheet_rows):
        for c, im in enumerate(row):
            sheet.alpha_composite(im.resize((20 * z, 18 * z), Image.NEAREST), (10 + c * 22 * z, 10 + r * (18 * z + 10)))
    sheet.save(HERE / 'preview_button.png')
    print('그림 저장:', OUT, choice)


if __name__ == '__main__':
    main()
