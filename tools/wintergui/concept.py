"""콘셉트 창 — 작업대마다 다른 색 · 무늬(설계: docs/콘셉트_GUI_설계.md, 1.6.0 묶음 2번).

draw.py 가 그린 「Log Server 창 꾸미기」 팩 위에 아홉 창 + 그 창의 작은 그림만 덮어쓴다(다른 파일은 안 건드린다).
그래서 이것만 따로 돌려도 되고(`python tools/wintergui/concept.py`), draw.py 를 통째로 돌리면 끝에서 이것도 부른다.

칠하는 방법은 draw.py 의 leaf() 를 그대로 쓴다 — 색 상수(PANEL · OUTLINE …)를 콘셉트 색으로 잠깐 바꿔 부른다.
- 위쪽 작업 구역(y < 높이 - 96)은 콘셉트 색, 아래 가방 구역은 잎색 그대로.
- 바깥 테두리 세 줄은 창 전체를 콘셉트 색으로(위 · 아래가 한 틀로 보이게).
- 겨울 장식은 없다. 판 무늬는 판 색 그대로인 픽셀에만 놓는다(칸 · 화살표 · 글자 자리를 안 덮는다).
"""
import io
import random
import zipfile
from contextlib import contextmanager

from PIL import Image

import draw

GUI = draw.GUI
SPRITE = GUI + 'sprites/container/'


def rgba(c):
    return tuple(c) + (255,)


def theme(panel, pattern, frame, slot, progress, outline, dot=None, dot_step=0, highlight=None):
    """콘셉트 색 묶음. frame = (밝은 쪽 줄, 어두운 쪽 줄), slot = (칸 바탕, 칸 테두리)."""
    return {
        'panel': rgba(panel), 'pattern': rgba(pattern), 'frame': (rgba(frame[0]), rgba(frame[1])),
        'slot': (rgba(slot[0]), rgba(slot[1])), 'progress': rgba(progress), 'outline': rgba(outline),
        'dot': rgba(dot) if dot else None, 'dot_step': dot_step,
        'highlight': rgba(highlight or draw.mix(panel + (255,), (255, 255, 255, 255), 0.6)[:3]),
    }


GOLD = (232, 196, 92)
EMBER = (236, 136, 40)
EMBER_LIGHT = (250, 206, 96)

NIGHT_LIBRARY = theme((200, 188, 228), (214, 204, 238), ((70, 50, 120), (48, 34, 92)), ((240, 234, 248), (122, 98, 172)),
                      (155, 89, 208), (30, 20, 56), dot=GOLD, dot_step=8)
STONE_OVEN = theme((212, 204, 194), (196, 187, 176), ((128, 122, 116), (92, 88, 84)), ((244, 238, 228), (140, 120, 100)),
                   EMBER, (44, 40, 38), dot=(70, 66, 62), dot_step=6)
IRON_OVEN = theme((198, 204, 212), (182, 189, 198), ((96, 104, 116), (62, 68, 78)), ((236, 240, 244), (110, 120, 134)),
                  EMBER, (28, 32, 38))
SMOKEHOUSE = theme((206, 186, 158), (190, 168, 138), ((110, 78, 48), (80, 56, 34)), ((244, 236, 222), (140, 108, 72)),
                   EMBER, (44, 30, 18))
WORKBENCH = theme((222, 192, 146), (204, 172, 126), ((156, 112, 62), (118, 82, 44)), ((248, 240, 224), (156, 120, 76)),
                  (82, 162, 60), (58, 38, 18))
SMITHY = theme((200, 204, 210), (200, 204, 210), ((72, 76, 84), (46, 48, 54)), ((236, 240, 244), (110, 116, 128)),
               (82, 162, 60), (22, 24, 28))
ALCHEMY = theme((190, 216, 208), (204, 228, 220), ((176, 108, 66), (132, 76, 44)), ((236, 246, 242), (96, 140, 128)),
                (224, 96, 160), (60, 34, 20))

# 무늬 · 장식 이름은 아래 PATTERNS · DECOR
CONCEPTS = {
    'container/enchanting_table.png': (NIGHT_LIBRARY, 'stars', 'studs'),
    'container/furnace.png': (STONE_OVEN, 'bricks', 'embers'),
    'container/blast_furnace.png': (IRON_OVEN, 'bricks', 'embers_rivets'),
    'container/smoker.png': (SMOKEHOUSE, 'planks_v', 'smoke'),
    'container/crafting_table.png': (WORKBENCH, 'planks_h', 'nails'),
    'container/anvil.png': (SMITHY, None, 'rivets'),
    'container/grindstone.png': (SMITHY, None, 'rivets'),
    'container/smithing.png': (SMITHY, None, 'rivets'),
    'container/brewing_stand.png': (ALCHEMY, 'drops', None),
}

# 그 창의 작은 그림 — (그림, 콘셉트, 흰색을 진행 색으로 칠할지)
CONCEPT_SPRITES = [
    ('furnace/burn_progress.png', STONE_OVEN, True),
    ('furnace/lit_progress.png', STONE_OVEN, False),
    ('blast_furnace/burn_progress.png', IRON_OVEN, True),
    ('blast_furnace/lit_progress.png', IRON_OVEN, False),
    ('smoker/burn_progress.png', SMOKEHOUSE, True),
    ('smoker/lit_progress.png', SMOKEHOUSE, False),
    ('brewing_stand/brew_progress.png', ALCHEMY, True),
    ('brewing_stand/bubbles.png', ALCHEMY, True),
    ('anvil/error.png', SMITHY, False),
    ('grindstone/error.png', SMITHY, False),
    ('smithing/error.png', SMITHY, False),
]


@contextmanager
def painted(t):
    """draw.py 의 색 상수를 잠깐 콘셉트 색으로 — leaf() · tone() · slot_box() 가 그 색으로 칠한다."""
    names = ('PANEL', 'OUTLINE', 'PANEL_LIGHT', 'CARD_EDGE', 'HIGHLIGHT', 'PROGRESS_SHADE')
    saved = {n: getattr(draw, n) for n in names}
    draw.PANEL = t['panel']
    draw.OUTLINE = t['frame'][1]
    draw.PANEL_LIGHT, draw.CARD_EDGE = t['slot']
    draw.HIGHLIGHT = t['highlight']
    draw.PROGRESS_SHADE = draw.mix(t['progress'], (0, 0, 0, 255), 0.25)
    try:
        yield
    finally:
        for n, v in saved.items():
            setattr(draw, n, v)


# ================================================================== 테두리
def frame(im, van, width, height, t):
    """바깥 검은 선 + 안쪽 두 줄(바닐라 흰 빛 · 그늘 자리)을 콘셉트 색으로, 창 전체 한 바퀴."""
    px, vp = im.load(), van.load()
    light, dark = t['frame']
    for y in range(height):
        for x in range(width):
            c = vp[x, y]
            if c[3] == 0 or not (x <= 2 or y <= 2 or x >= width - 3 or y >= height - 3):
                continue
            if c[:3] == (0, 0, 0):
                px[x, y] = t['outline']
                continue
            is_light = y <= 2 or (x <= 2 and y < height - 3)
            px[x, y] = light if is_light else dark
            inner = x == 1 or y == 1 or x == width - 2 or y == height - 2
            if t['dot'] and inner and (x + y) % t['dot_step'] == 0:
                px[x, y] = t['dot']


# ================================================================== 판 무늬
STAR = ['..#..', '..#..', '##.##', '..#..', '..#..']
DROP = ['..#..', '.###.', '#####', '#####', '.###.']


def free(px, x0, y0, w, h, color):
    return all(px[x0 + i, y0 + j] == color for i in range(w) for j in range(h))


def sprinkle(im, top, bottom, width, t, shape, seed):
    """빈 판(7x7 이 통째로 판 색)에 모양을 띄엄띄엄 — draw.snowflakes 와 같은 방식."""
    px = im.load()
    rng = random.Random(seed)
    for gy in range(top, bottom - 7, 12):
        for gx in range(6, width - 10, 12):
            x0, y0 = gx + rng.randint(-2, 2), gy + rng.randint(-2, 2)
            if x0 < 4 or y0 < top or x0 + 7 > width - 4 or y0 + 7 > bottom:
                continue
            if not free(px, x0, y0, 7, 7, t['panel']):
                continue
            for dy, row in enumerate(shape):
                for dx, ch in enumerate(row):
                    if ch == '#':
                        px[x0 + 1 + dx, y0 + 1 + dy] = t['pattern']


def lines(im, top, bottom, width, t, horizontal, step, stagger=0):
    """널판 · 벽돌 줄눈 — 판 색 픽셀에만. stagger 를 주면 가로줄 사이 세로 줄눈(엇갈림)."""
    px = im.load()
    for y in range(top, bottom):
        for x in range(3, width - 3):
            if px[x, y] != t['panel']:
                continue
            row = (y - top) % step == step - 1
            if horizontal and row:
                px[x, y] = t['pattern']
            elif stagger:
                course = (y - top) // step
                if (x + (stagger if course % 2 else 0)) % (stagger * 2) == 0:
                    px[x, y] = t['pattern']
            elif not horizontal and (x - 3) % step == step - 1:
                px[x, y] = t['pattern']


def pattern(im, name, top, bottom, width, t, seed):
    if name == 'stars':
        sprinkle(im, top, bottom, width, t, STAR, seed)
    elif name == 'drops':
        sprinkle(im, top, bottom, width, t, DROP, seed)
    elif name == 'bricks':
        lines(im, top, bottom, width, t, True, 8, stagger=8)
    elif name == 'planks_h':
        lines(im, top, bottom, width, t, True, 12)
        knots(im, top, bottom, width, t, seed)
    elif name == 'planks_v':
        lines(im, top, bottom, width, t, False, 12)


def knots(im, top, bottom, width, t, seed):
    """참나무 옹이 — 2x1 진한 점, 드문드문."""
    px = im.load()
    rng = random.Random(seed)
    dark = draw.mix(t['pattern'], (0, 0, 0, 255), 0.15)
    for _ in range(10):
        x, y = rng.randint(6, width - 9), rng.randint(top + 2, bottom - 3)
        if free(px, x - 1, y - 1, 4, 3, t['panel']):
            px[x, y] = px[x + 1, y] = dark


# ================================================================== 장식
def corners(width, height, size, inset=4):
    return [(inset, inset), (width - inset - size, inset), (inset, height - inset - size), (width - inset - size, height - inset - size)]


def stamp(im, x, y, size, color, shine=None):
    px = im.load()
    for j in range(size):
        for i in range(size):
            px[x + i, y + j] = shine if shine and (i, j) == (0, 0) else color


def studs(im, width, height):
    """마법 부여대 — 네 모서리 금 징 3x3(왼쪽 위가 반짝)."""
    for x, y in corners(width, height, 3):
        stamp(im, x, y, 3, rgba(GOLD), rgba((255, 238, 170)))


def rivets(im, width, height, t):
    """대장간 · 용광로 — 네 모서리 리벳 2x2."""
    face = draw.mix(t['frame'][0], (255, 255, 255, 255), 0.55)
    for x, y in corners(width, height, 2):
        stamp(im, x, y, 2, face, rgba((240, 244, 250)))


def nails(im, width, height):
    """제작대 — 네 모서리 못 2x2."""
    for x, y in corners(width, height, 2):
        stamp(im, x, y, 2, rgba((70, 70, 74)), rgba((140, 140, 148)))


def embers(im, bottom, width, t, seed):
    """화로 — 작업 구역 맨 아래 3줄 잔불 그라데이션(판 색 픽셀만), 위로 불티 점 몇 개."""
    px = im.load()
    for k, y in enumerate(range(bottom - 3, bottom)):
        color = draw.mix(rgba(EMBER_LIGHT), rgba(EMBER), k / 2)
        for x in range(3, width - 3):
            if px[x, y] in (t['panel'], t['pattern']):
                px[x, y] = draw.mix(px[x, y], color, 0.45 + 0.2 * k)
    rng = random.Random(seed)
    for _ in range(9):
        x, y = rng.randint(5, width - 6), rng.randint(bottom - 12, bottom - 5)
        if px[x, y] in (t['panel'], t['pattern']) and px[x, y + 1] in (t['panel'], t['pattern']):
            px[x, y] = rgba(EMBER_LIGHT)


def smoke(im, top, width, t):
    """훈연기 — 위쪽 판 위로 흐르는 연기 곡선 두 줄(판보다 밝게, 판 색 픽셀만)."""
    import math
    px = im.load()
    light = draw.mix(t['panel'], (255, 255, 255, 255), 0.35)
    for base, phase in ((top + 4, 0.0), (top + 10, 2.0)):
        for x in range(5, width - 5):
            y = base + round(2 * math.sin(x / 9 + phase))
            if px[x, y] == t['panel']:
                px[x, y] = light


def decor(im, name, top, bottom, width, height, t, seed):
    if name == 'studs':
        studs(im, width, height)
    elif name == 'rivets':
        rivets(im, width, height, t)
    elif name == 'nails':
        nails(im, width, height)
    elif name == 'embers':
        embers(im, bottom, width, t, seed)
    elif name == 'embers_rivets':
        embers(im, bottom, width, t, seed)
        rivets(im, width, height, t)
    elif name == 'smoke':
        smoke(im, top, width, t)


# ================================================================== 창 하나
def decorate_concept(im, width, height, t, pattern_name, decor_name, seed):
    """위 구역은 콘셉트, 아래 가방 구역은 잎색. (위 칸 수, 아래 칸 수)"""
    van = im.copy()
    split = height - 96                 # "보관함" 글자 줄(height - 94) 바로 위
    with painted(t):
        upper = draw.leaf(im, 0, 0, width, split, corner=t['panel'])   # 기본값은 정의 때 잎색으로 굳어 있다
        if im.width > width:            # 창 밖에 붙은 조각(진행 그림 등)
            draw.leaf(im, width, 0, im.width, im.height, corner=draw.CLEAR, white=t['progress'])
    lower = draw.leaf(im, 0, split, width, height)
    frame(im, van, width, height, t)
    if pattern_name:
        pattern(im, pattern_name, 16, split - 2, width, t, seed)
    if decor_name:
        decor(im, decor_name, 16, split - 1, width, height, t, seed)
    return upper, lower


def concept_pack(jar=None, preview=True):
    """아홉 창 + 작은 그림만 팩에 덮어쓴다. 미리보기 한 장 → tools/wintergui/preview_concept.png"""
    jar = jar or zipfile.ZipFile(draw.JAR)
    out = draw.PACK / 'assets' / 'minecraft' / 'textures' / 'gui'
    shots = []
    for i, (name, (t, pat, dec)) in enumerate(CONCEPTS.items()):
        im = Image.open(io.BytesIO(jar.read(GUI + name))).convert('RGBA')
        width, height = draw.panel_rect(im)
        upper, lower = decorate_concept(im, width, height, t, pat, dec, seed=300 + i)
        draw.save(im, out / name)
        shots.append((name, im.crop((0, 0, width, height))))
        print('%-36s %dx%d  위 칸 %d · 아래 칸 %d' % (name, width, height, upper, lower))

    for path, t, white in CONCEPT_SPRITES:
        im = Image.open(io.BytesIO(jar.read(SPRITE + path))).convert('RGBA')
        with painted(t):
            draw.leaf(im, 0, 0, im.width, im.height, corner=draw.CLEAR, white=t['progress'] if white else None)
        draw.save(im, draw.PACK / (SPRITE + path))
    print('작은 그림 %d개' % len(CONCEPT_SPRITES))

    if preview:
        scale, gap, cols = 2, 8, 3
        cw = max(s.width for _, s in shots) * scale
        ch = max(s.height for _, s in shots) * scale
        rows = (len(shots) + cols - 1) // cols
        sheet = Image.new('RGBA', (cols * (cw + gap) + gap, rows * (ch + gap) + gap), (40, 40, 44, 255))
        for k, (_, shot) in enumerate(shots):
            big = shot.resize((shot.width * scale, shot.height * scale), Image.NEAREST)
            sheet.alpha_composite(big, (gap + (k % cols) * (cw + gap), gap + (k // cols) * (ch + gap)))
        sheet.save(draw.HERE / 'preview_concept.png')


if __name__ == '__main__':
    concept_pack()
