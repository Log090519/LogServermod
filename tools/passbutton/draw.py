# -*- coding: utf-8 -*-
"""인벤토리 화면의 시즌패스 단추 그림(20 × 18) — 레시피북 단추 바로 옆에 붙는다.

    cd tools/passbutton
    python draw.py      # 모드 리소스에 바로 쓰고 preview_button.png 를 만든다

테두리·바탕은 바닐라 레시피북 단추(recipe_book/button*.png)를 그대로 가져와 나란히 놓였을 때 같은 식구로 보이게 하고,
안쪽 그림만 바꾼다 — 금색 리본을 묶은 빨간 선물 상자. 바닐라 그림은 Loom 캐시의 클라이언트 jar 에서 읽는다.
"""
import pathlib
import zipfile
from io import BytesIO

from PIL import Image

HERE = pathlib.Path(__file__).resolve().parent
OUT = HERE.parents[1] / 'src' / 'main' / 'resources' / 'assets' / 'log_servermod' / 'textures' / 'gui' / 'sprites' / 'season_pass'
CLIENT_JAR = pathlib.Path.home() / '.gradle' / 'caches' / 'fabric-loom' / '26.2' / 'minecraft-client.jar'

# 안쪽 16 × 14 (단추 좌표 x 2~17, y 2~15). 선물 상자 — 빨간 상자에 금색 리본과 나비 매듭(시즌 보상 · 겨울).
# 반드시 좌우 대칭(x 와 15-x 가 같은 색). 처음엔 표(티켓)에 별을 그렸는데 폭이 홀수라 한 칸 치우쳐
# "대칭이 안 맞고 디자인이 구리다"는 말을 들었다(10-05) — main() 이 대칭을 검사한다.
ICON = [
    "................",
    "..GGG......GGG..",
    ".GYYYG....GYYYG.",
    ".GYYYYG..GYYYYG.",
    "..GGYYYGGYYYGG..",
    "HHHHHHHYYHHHHHHH",
    "LLLLLLLYYLLLLLLL",
    "MMMMMMMGGMMMMMMM",
    ".rRRRRRYYRRRRRr.",
    ".rRRRRRYYRRRRRr.",
    ".rRRRRRYYRRRRRr.",
    ".rRRRRRYYRRRRRr.",
    ".rRRRRRYYRRRRRr.",
    ".rrrrrrGGrrrrrr.",
]
PALETTE = {
    'H': (246, 108, 112), 'L': (226, 58, 68), 'M': (128, 20, 32),
    'R': (204, 40, 52), 'r': (150, 24, 38),
    'Y': (255, 214, 64), 'G': (196, 136, 28),
}


def vanilla(name):
    with zipfile.ZipFile(CLIENT_JAR) as jar:
        data = jar.read('assets/minecraft/textures/gui/sprites/recipe_book/%s.png' % name)
    return Image.open(BytesIO(data)).convert('RGBA')


def button(name):
    im = vanilla(name)
    background = im.getpixel((3, 2))          # 안쪽 바탕색(책이 닿지 않는 자리)
    for y in range(2, 16):
        for x in range(2, 18):
            im.putpixel((x, y), background)
    for y, row in enumerate(ICON):
        for x, ch in enumerate(row):
            if ch != '.':
                im.putpixel((x + 2, y + 2), PALETTE[ch] + (255,))
    return im


def main():
    for row in ICON:
        assert len(row) == 16 and row == row[::-1], '좌우 대칭이 아님: ' + row
    OUT.mkdir(parents=True, exist_ok=True)
    normal = button('button')
    highlighted = button('button_highlighted')
    normal.save(OUT / 'button.png')
    highlighted.save(OUT / 'button_highlighted.png')

    # 미리보기: 바닐라 레시피북 단추와 나란히, 10배
    z = 10
    pairs = [(vanilla('button'), normal), (vanilla('button_highlighted'), highlighted)]
    sheet = Image.new('RGBA', (2 * (20 * z + 2 * z) + 20, 2 * (18 * z) + 30), (198, 198, 198, 255))
    for row, (book, ours) in enumerate(pairs):
        sheet.alpha_composite(book.resize((20 * z, 18 * z), Image.NEAREST), (10, 10 + row * (18 * z + 10)))
        sheet.alpha_composite(ours.resize((20 * z, 18 * z), Image.NEAREST), (10 + 22 * z, 10 + row * (18 * z + 10)))
    sheet.save(HERE / 'preview_button.png')
    print('그림 저장:', OUT)


if __name__ == '__main__':
    main()
