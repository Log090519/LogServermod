# -*- coding: utf-8 -*-
"""바람개비 16x16 픽셀아트 — 회전 프레임 생성 + 미리보기.

큰 캔버스(16배)에 다각형으로 그린 뒤, 16x16 칸마다 가장 많이 칠해진 색을 고른다.
평균을 내면 경계가 흐려지는데, 다수결이라 팔레트 색만 남아 픽셀아트처럼 떨어진다.
"""
import math
import pathlib
from collections import Counter

from PIL import Image, ImageDraw

OUT = pathlib.Path(__file__).parent
S = 16                      # 슈퍼샘플 배율
SIZE = 16                   # 최종 텍스처 크기
# 360도를 다 그린다. 처음엔 "날개 네 개라 90도마다 같은 모양"이라며 90도만 그렸는데,
# 무지개는 날개 색이 전부 달라서 90도 돌고 원래 자리로 튀어 돌아갔다.
FRAMES = 32                 # 11.25도씩. 1틱씩 넘기면 한 바퀴 1.6초

# 바퀴 중심 — 처음(0.10.0) 그림 그대로. 0.10.1 에서 90도 회전이 격자에 딱 맞게 픽셀 한가운데(9.5, 6.5)로
# 옮겼더니 날개가 돌면서 커졌다 작아졌다 했다(날개 칸 37~53) — 10-10 사용자 "처음 것보다 어색하다".
# 360도를 다 그리면 마지막 장 다음이 첫 장이라 중심이 격자에 맞을 필요가 없다.
CENTER = (10.0, 5.5)
RADIUS = 5.6
BLADE_SPAN = 56      # 날개 하나가 차지하는 각도. 90 에 가까우면 틈이 없어져 돌 때 뭉개진다
EDGE = 0.72
FILL = 0.45          # 막대: 이만큼 칠해진 칸만 칠한다
# 날개는 장마다 똑같이 이 칸 수만 칠한다(많이 덮인 칸부터) — 문턱 하나로 자르면 각도에 따라 칸 수가
# 들쭉날쭉해 돌 때 숨 쉬듯 보인다. 42 는 처음 그림 여덟 장의 평균
BLADE_PIXELS = 42

STICK = {'dark': (74, 53, 23), 'mid': (107, 78, 40), 'light': (140, 106, 55)}
PIN = (250, 236, 180)

# (이름, 한글, 날개 네 개의 (진한색, 밝은색))
def solid(base, light):
    return [(base, light)] * 4

VARIANTS = [
    ('red',    '빨강', solid((200, 38, 52),  (255, 112, 112))),
    ('orange', '주황', solid((232, 112, 22), (255, 176, 96))),
    ('yellow', '노랑', solid((226, 178, 20), (255, 236, 120))),
    ('green',  '초록', solid((64, 160, 44),  (150, 226, 104))),
    ('blue',   '파랑', solid((40, 120, 220), (124, 194, 255))),
    ('indigo', '남색', solid((56, 66, 168),  (124, 132, 226))),
    ('purple', '보라', solid((136, 50, 184), (196, 124, 236))),
    ('rainbow', '무지개', [((200, 38, 52), (255, 112, 112)),
                           ((226, 178, 20), (255, 236, 120)),
                           ((64, 160, 44), (150, 226, 104)),
                           ((40, 120, 220), (124, 194, 255))]),
]


def draw_stick(d):
    """막대: 왼쪽 아래에서 바퀴 중심까지. 바닐라 막대처럼 두 줄로 음영을 준다."""
    x0, y0 = 1.5, 14.5
    x1, y1 = CENTER
    w = 1.15 * S
    d.line([(x0 * S, y0 * S), (x1 * S, y1 * S)], fill=STICK['mid'], width=int(w))
    # 아래쪽 그림자 한 줄
    d.line([((x0 + 0.45) * S, (y0 + 0.45) * S), ((x1 + 0.45) * S, (y1 + 0.45) * S)],
           fill=STICK['dark'], width=int(0.45 * S))


def blade(theta, k):
    """날개 하나: 중심 → 바깥 끝 → 말린 모서리. 앞쪽 절반은 밝은색(접힌 종이 안쪽)."""
    a = theta + k * math.pi / 2
    cx, cy = CENTER
    tip = (cx + RADIUS * math.cos(a), cy + RADIUS * math.sin(a))
    curl = a + math.radians(BLADE_SPAN)
    edge = (cx + RADIUS * EDGE * math.cos(curl), cy + RADIUS * EDGE * math.sin(curl))
    mid = ((tip[0] + edge[0]) / 2, (tip[1] + edge[1]) / 2)
    front = [(cx, cy), tip, mid]
    back = [(cx, cy), mid, edge]
    return front, back


def coverage(big):
    """칸마다 (칠해진 비율, 가장 많이 칠해진 색)."""
    px = big.load()
    cells = {}
    for y in range(SIZE):
        for x in range(SIZE):
            counts = Counter()
            for yy in range(y * S, (y + 1) * S):
                for xx in range(x * S, (x + 1) * S):
                    if px[xx, yy][3] > 0:
                        counts[px[xx, yy]] += 1
            if counts:
                cells[(x, y)] = (sum(counts.values()) / (S * S), counts.most_common(1)[0][0])
    return cells


def render(theta, colors):
    stick = Image.new('RGBA', (SIZE * S, SIZE * S), (0, 0, 0, 0))
    draw_stick(ImageDraw.Draw(stick))

    blades = Image.new('RGBA', (SIZE * S, SIZE * S), (0, 0, 0, 0))
    d = ImageDraw.Draw(blades)
    for k in range(4):
        base, light = colors[k]
        front, back = blade(theta, k)
        d.polygon([(x * S, y * S) for x, y in back], fill=base + (255,))
        d.polygon([(x * S, y * S) for x, y in front], fill=light + (255,))

    small = Image.new('RGBA', (SIZE, SIZE), (0, 0, 0, 0))
    for at, (filled, color) in coverage(stick).items():
        if filled >= FILL:
            small.putpixel(at, color)
    # 날개는 막대 위에 — 많이 덮인 칸부터 BLADE_PIXELS 칸
    cells = sorted(coverage(blades).items(), key=lambda t: -t[1][0])
    for at, (_, color) in cells[:BLADE_PIXELS]:
        small.putpixel(at, color)

    # 가운데 핀
    small.putpixel((int(CENTER[0]), int(CENTER[1])), PIN + (255,))
    return small


def main():
    strips = {}
    for name, _, colors in VARIANTS:
        frames = [render(i * (2 * math.pi) / FRAMES, colors) for i in range(FRAMES)]
        strips[name] = frames

        # 실제 텍스처: 세로로 이어 붙인 띠 + 멈춘 한 장
        strip = Image.new('RGBA', (SIZE, SIZE * FRAMES))
        for i, f in enumerate(frames):
            strip.paste(f, (0, i * SIZE))
        (OUT / 'textures').mkdir(exist_ok=True)
        strip.save(OUT / 'textures' / ('pinwheel_%s_spin.png' % name))
        frames[0].save(OUT / 'textures' / ('pinwheel_%s.png' % name))

    # ---- 미리보기: 줄 = 색, 칸 = 프레임, 8배 확대, 체크 무늬 배경
    Z = 8
    cell = SIZE * Z + 8
    shown = list(range(0, FRAMES, FRAMES // 8))      # 45도마다
    sheet = Image.new('RGBA', (cell * len(shown) + 8, cell * len(VARIANTS) + 8), (40, 40, 44, 255))
    checker = Image.new('RGBA', (SIZE * Z, SIZE * Z))
    cd = ImageDraw.Draw(checker)
    for yy in range(0, SIZE * Z, Z * 2):
        for xx in range(0, SIZE * Z, Z * 2):
            cd.rectangle([xx, yy, xx + Z - 1, yy + Z - 1], fill=(196, 196, 196, 255))
            cd.rectangle([xx + Z, yy, xx + 2 * Z - 1, yy + Z - 1], fill=(170, 170, 170, 255))
            cd.rectangle([xx, yy + Z, xx + Z - 1, yy + 2 * Z - 1], fill=(170, 170, 170, 255))
            cd.rectangle([xx + Z, yy + Z, xx + 2 * Z - 1, yy + 2 * Z - 1], fill=(196, 196, 196, 255))
    for r, (name, _, _) in enumerate(VARIANTS):
        for c, f in enumerate(strips[name][i] for i in shown):
            tile = checker.copy()
            tile.alpha_composite(f.resize((SIZE * Z, SIZE * Z), Image.NEAREST))
            sheet.paste(tile, (8 + c * cell, 8 + r * cell))
    sheet.save(OUT / 'preview_frames.png')

    # ---- 돌아가는 모습: 여덟 가지를 한 줄로, 10배 확대 GIF
    Z = 10
    gif_frames = []
    for i in range(FRAMES):
        canvas = Image.new('RGBA', (len(VARIANTS) * (SIZE * Z + 12) + 12, SIZE * Z + 24), (54, 57, 63, 255))
        for c, (name, _, _) in enumerate(VARIANTS):
            f = strips[name][i].resize((SIZE * Z, SIZE * Z), Image.NEAREST)
            canvas.alpha_composite(f, (12 + c * (SIZE * Z + 12), 12))
        gif_frames.append(canvas.convert('RGB'))
    gif_frames[0].save(OUT / 'preview_spin.gif', save_all=True, append_images=gif_frames[1:],
                       duration=50, loop=0)
    print('생성:', ', '.join(p.name for p in OUT.glob('preview_*')))


if __name__ == '__main__':
    main()
