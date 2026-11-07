# -*- coding: utf-8 -*-
"""시즌패스 겉날개 스킨 네 장(64 x 32)을 그린다. 그린 뒤 install.py 로 모드에 넣는다.

    cd tools/wings
    python draw.py
    python install.py

11-08 사용자 "날개 스킨을 겉날개 착용할 때의 스킨으로" — 등에 달던 판 날개를 없애고 바닐라 겉날개 모델에 입힌다.
모양은 바닐라 겉날개 그대로다: 바닐라 elytra.png 의 칠해진 칸을 틀로 쓰고 색만 다시 칠한다(그래서 UV 를 어림할 일이 없다).

ElytraModel 이 쓰는 자리(texOffs 22,0 · 상자 10 x 20 x 2):
  (36,2) 10 x 20  바깥면 — 왼쪽 열이 어깨 경첩 쪽, 위가 어깨, 아래가 날개 끝
  (24,2) 10 x 20  안쪽면 — 바닐라도 투명
  그 밖에 칠해진 칸은 두께(위 · 옆면)라 테두리색으로 칠한다. 오른쪽 날개는 모델이 같은 그림을 거울로 쓴다.

preview_wings.png 는 네 장을 등 뒤에서 본 모양(왼쪽 날개 + 오른쪽 날개)으로 크게 늘린 것.
"""
import io
import pathlib
import zipfile

from PIL import Image

HERE = pathlib.Path(__file__).resolve().parent
OUT = HERE / 'textures'
JAR = pathlib.Path.home() / '.gradle' / 'caches' / 'fabric-loom' / '26.2' / 'minecraft-client.jar'
VANILLA = 'assets/minecraft/textures/entity/equipment/wings/elytra.png'

FACE_X, FACE_Y, W, H = 36, 2, 10, 20


def in_face(x, y):
    return FACE_X <= x < FACE_X + W and FACE_Y <= y < FACE_Y + H


def lerp(a, b, t):
    return tuple(round(a[i] + (b[i] - a[i]) * t) for i in range(3)) + (255,)


class Pixel:
    """바깥면 한 칸. col · row 는 면 안의 자리, along 은 어깨(0)에서 날개 끝(1)까지."""

    def __init__(self, col, row, is_edge, covert, line, tip, highlight):
        self.col = col
        self.row = row
        self.along = row / (H - 1)
        self.is_edge = is_edge
        self.covert = covert      # 어깨 쪽 짧은 깃(덮깃)
        self.line = line          # 긴 깃 사이의 줄
        self.tip = tip            # 깃 끝
        self.highlight = highlight


def frost(p):
    if p.is_edge:
        return (150, 190, 230, 255)
    if (p.col, p.row) in {(4, 4), (6, 8), (3, 7), (7, 13), (5, 16)}:
        return (255, 255, 255, 255)                    # 반짝
    if p.highlight:
        return (255, 255, 255, 255)
    if p.tip:
        return (182, 216, 246, 255)
    if p.line:
        return (205, 228, 248, 255)
    return lerp((248, 252, 255), (226, 240, 252), p.along)


def owl(p):
    if p.is_edge:
        return (150, 144, 134, 255)
    if not p.covert and (p.col * 7 + p.row * 3) % 11 == 0:
        return (72, 64, 56, 255)                       # 흰올빼미 얼룩
    if p.covert and (p.col * 5 + p.row) % 9 == 0:
        return (110, 100, 90, 255)
    if p.highlight:
        return (255, 255, 250, 255)
    if p.tip:
        return (214, 208, 198, 255)
    if p.line:
        return (206, 200, 190, 255)
    return (242, 240, 232, 255)


def ice(p):
    if p.is_edge:
        return (40, 108, 200, 255)
    if (p.col - p.row) % 7 == 0 and not p.covert:
        return (236, 252, 255, 255)                    # 금 간 빛
    if p.highlight:
        return (240, 255, 255, 255)
    if p.line:
        return lerp((128, 196, 242), (62, 132, 222), p.along)
    if p.tip:
        return lerp((150, 214, 250), (72, 150, 236), p.along)
    return lerp((200, 244, 255), (92, 170, 244), p.along)


BIG_STARS = {(3, 3), (6, 6), (4, 9), (7, 12), (6, 16)}
SMALL_STARS = {(5, 2), (2, 5), (8, 8), (5, 12), (8, 15), (7, 18), (6, 10)}


def night_sky(p):
    if p.is_edge:
        return (18, 22, 56, 255)
    if (p.col, p.row) in BIG_STARS:
        return (255, 238, 150, 255)
    if (p.col, p.row) in SMALL_STARS:
        return (200, 220, 255, 255)
    if p.line:
        return lerp((30, 38, 92), (52, 32, 102), p.along)
    if p.tip:
        return lerp((34, 44, 104), (62, 38, 118), p.along)
    return lerp((42, 54, 124), (72, 44, 134), p.along)


STYLES = {'frost': frost, 'owl': owl, 'ice': ice, 'night_sky': night_sky}


def paint(style, vanilla):
    """바닐라에서 칠해진 칸만 다시 칠한다. 바깥면은 깃털 무늬, 나머지(두께)는 테두리색."""
    src = vanilla.load()
    img = Image.new('RGBA', vanilla.size, (0, 0, 0, 0))
    px = img.load()

    def filled(x, y):
        return in_face(x, y) and src[x, y][3] > 0

    rows_by_col = {}
    for x in range(FACE_X, FACE_X + W):
        rows = [y for y in range(FACE_Y, FACE_Y + H) if filled(x, y)]
        if rows:
            rows_by_col[x] = (rows[0], rows[-1])

    rim = style(Pixel(0, 0, True, False, False, False, False))

    for y in range(vanilla.height):
        for x in range(vanilla.width):
            if src[x, y][3] == 0:
                continue
            if not in_face(x, y):
                px[x, y] = rim
                continue
            top, low = rows_by_col[x]
            col, row = x - FACE_X, y - FACE_Y
            is_edge = any(not filled(x + dx, y + dy) for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)))
            covert = y <= top + 3
            px[x, y] = style(Pixel(col, row, is_edge, covert, not covert and col % 2 == 1,
                                   y >= low - 1, y == top + 1))

    return img


def main():
    OUT.mkdir(exist_ok=True)
    with zipfile.ZipFile(JAR) as jar:
        vanilla = Image.open(io.BytesIO(jar.read(VANILLA))).convert('RGBA')

    scale = 12
    preview = Image.new('RGBA', (len(STYLES) * (2 * W + 4) * scale, (H + 2) * scale), (90, 90, 90, 255))

    for i, (name, style) in enumerate(STYLES.items()):
        sheet = paint(style, vanilla)
        sheet.save(OUT / (name + '.png'))

        # 등 뒤에서 본 모양: 왼쪽 날개(경첩이 바깥) + 오른쪽 날개(거울)
        face = sheet.crop((FACE_X, FACE_Y, FACE_X + W, FACE_Y + H))
        pair = Image.new('RGBA', (2 * W, H), (0, 0, 0, 0))
        pair.paste(face, (0, 0))
        pair.paste(face.transpose(Image.FLIP_LEFT_RIGHT), (W, 0))
        big = pair.resize((2 * W * scale, H * scale), Image.NEAREST)
        preview.alpha_composite(big, (i * (2 * W + 4) * scale + 2 * scale, scale))

    preview.save(HERE / 'preview_wings.png')
    print('그림 완료:', ', '.join(STYLES))


if __name__ == '__main__':
    main()
