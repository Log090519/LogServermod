"""콘셉트 창 — 작업대마다 그 블록의 생김새를 창에 옮긴다(설계: docs/콘셉트_GUI_설계.md, 1.6.0 묶음 2번).

draw.py 가 그린 「Log Server 창 꾸미기」 팩 위에 아홉 창 + 그 창의 작은 그림만 덮어쓴다(다른 파일은 안 건드린다).
그래서 이것만 따로 돌려도 되고(`python tools/wintergui/concept.py`), draw.py 를 통째로 돌리면 끝에서 이것도 부른다.

- 칠하기는 draw.py 의 leaf() 그대로 — 색 상수(PANEL · OUTLINE …)를 콘셉트 색으로 잠깐 바꿔 부른다.
- 위쪽 작업 구역(y < 높이 - 96)은 콘셉트, 아래 가방 구역은 잎색 그대로. 바깥 테두리는 창 전체 콘셉트 색.
- 판 무늬 = 그 블록의 진짜 텍스처(바닐라 jar)를 판 색에 옅게 얹은 것(밝기 차이만 옮겨 제목 글자가 읽힌다).
- 블록마다 특징 하나씩(11-17 사용자 "각 블록의 특이성을 GUI에도"):
  마법 부여대 = 빨간 천 · 다이아몬드 모서리, 화로 셋 = 불꽃 자리의 아궁이(용광로는 쇠창살 · 훈연기는 통나무 들보 · 연기),
  제작대 = 3x3 칸 둘레의 작업판 · 걸린 연장, 대장장이 작업대 = 붉은 나무 몸통 띠, 모루 = 리벳.
- 판 무늬 · 장식은 판 픽셀에만 놓는다(칸 · 화살표 · 글자 자리를 안 덮는다). 겨울 장식은 없다.
"""
import io
import math
import random
import zipfile
from contextlib import contextmanager

from PIL import Image

import draw

GUI = draw.GUI
SPRITE = GUI + 'sprites/container/'
BLOCK = 'assets/minecraft/textures/block/'


def rgba(c):
    return tuple(c[:3]) + (255,)


def theme(panel, frame, slot, progress, outline, texture, strength):
    """콘셉트 색 묶음. frame = (밝은 쪽 줄, 어두운 쪽 줄), slot = (칸 바탕, 칸 테두리),
    texture = 판에 옅게 얹을 블록 텍스처, strength = 얼마나 진하게(텍스처 밝기 차이에 곱한다)."""
    return {
        'panel': rgba(panel), 'frame': (rgba(frame[0]), rgba(frame[1])), 'slot': (rgba(slot[0]), rgba(slot[1])),
        'progress': rgba(progress), 'outline': rgba(outline), 'texture': texture, 'strength': strength,
        'highlight': draw.mix(rgba(panel), (255, 255, 255, 255), 0.6),
    }


EMBER = (236, 136, 40)
GREEN = (82, 162, 60)

LIBRARY = theme((200, 188, 228), ((58, 40, 92), (34, 22, 56)), ((240, 234, 248), (122, 98, 172)), (155, 89, 208),
                (14, 8, 24), 'obsidian', 0.6)
STONE_OVEN = theme((212, 204, 194), ((128, 122, 116), (92, 88, 84)), ((244, 238, 228), (140, 120, 100)), EMBER,
                   (44, 40, 38), 'furnace_top', 0.45)
IRON_OVEN = theme((198, 204, 212), ((96, 104, 116), (62, 68, 78)), ((236, 240, 244), (110, 120, 134)), EMBER,
                  (28, 32, 38), 'blast_furnace_top', 0.5)
SMOKEHOUSE = theme((206, 196, 182), ((120, 86, 52), (84, 58, 34)), ((244, 236, 222), (140, 108, 72)), EMBER,
                   (44, 30, 18), 'smoker_bottom', 0.45)
WORKBENCH = theme((222, 192, 146), ((156, 112, 62), (118, 82, 44)), ((248, 240, 224), (156, 120, 76)), GREEN,
                  (58, 38, 18), 'oak_planks', 0.5)
ANVIL = theme((200, 204, 210), ((72, 76, 84), (46, 48, 54)), ((236, 240, 244), (110, 116, 128)), GREEN,
              (22, 24, 28), 'anvil', 0.9)
GRINDSTONE = theme((204, 204, 200), ((96, 70, 46), (66, 46, 30)), ((240, 240, 236), (118, 112, 104)), GREEN,
                   (34, 22, 14), 'grindstone_side', 0.28)
SMITHING = theme((196, 200, 212), ((112, 52, 44), (78, 34, 30)), ((236, 240, 244), (110, 116, 128)), GREEN,
                 (36, 16, 14), 'smithing_table_top', 0.5)
ALCHEMY = theme((190, 216, 208), ((236, 170, 52), (186, 112, 28)), ((236, 246, 242), (96, 140, 128)), (224, 96, 160),
                (82, 46, 12), 'brewing_stand_base', 0.45)

# 창 → (콘셉트, 특징)
CONCEPTS = {
    'container/enchanting_table.png': (LIBRARY, 'cloth'),
    'container/furnace.png': (STONE_OVEN, 'hearth'),
    'container/blast_furnace.png': (IRON_OVEN, 'grate'),
    'container/smoker.png': (SMOKEHOUSE, 'smokehouse'),
    'container/crafting_table.png': (WORKBENCH, 'workbench'),
    'container/anvil.png': (ANVIL, 'rivets'),
    'container/grindstone.png': (GRINDSTONE, None),
    'container/smithing.png': (SMITHING, 'smithing'),
    'container/brewing_stand.png': (ALCHEMY, None),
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
    ('anvil/error.png', ANVIL, False),
    ('grindstone/error.png', GRINDSTONE, False),
    ('smithing/error.png', SMITHING, False),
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


def block(jar, name):
    return Image.open(io.BytesIO(jar.read(BLOCK + name + '.png'))).convert('RGBA').crop((0, 0, 16, 16))


# ================================================================== 테두리 · 판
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
            else:
                px[x, y] = light if y <= 2 or (x <= 2 and y < height - 3) else dark


def texture(im, mask, tex, t):
    """판 픽셀에 블록 텍스처를 옅게 — 텍스처의 (픽셀 - 평균)만 판 색에 더한다. 제목 줄(y < 16)은 절반만."""
    px, tp = im.load(), tex.load()
    mean = [sum(tp[i, j][k] for i in range(16) for j in range(16)) / 256 for k in range(3)]
    for x, y in mask:
        c = tp[x % 16, y % 16]
        s = t['strength'] * (0.5 if y < 16 else 1)
        px[x, y] = tuple(max(0, min(255, round(t['panel'][k] + (c[k] - mean[k]) * s))) for k in range(3)) + (255,)


def put(im, mask, x, y, color):
    if (x, y) in mask:
        im.load()[x, y] = rgba(color)


# ================================================================== 블록 특징
def corners(im, width, height, paint):
    """창 네 모서리(테두리 안쪽) 자리 — 아래 두 모서리는 잎색 가방 구역이라 잎 판 픽셀에만."""
    px = im.load()
    for cx, cy, sx, sy in ((3, 3, 1, 1), (width - 4, 3, -1, 1), (3, height - 4, 1, -1), (width - 4, height - 4, -1, -1)):
        paint(lambda dx, dy, color: px.__setitem__((cx + sx * dx, cy + sy * dy), rgba(color))
              if px[cx + sx * dx, cy + sy * dy][3] and not draw.is_outline(px[cx + sx * dx, cy + sy * dy]) else None)


def rivets(im, width, height):
    """모루 — 네 모서리 리벳 2x2(왼쪽 위가 반짝)."""
    def paint(dot):
        for dx, dy in ((1, 1), (2, 1), (1, 2), (2, 2)):
            dot(dx, dy, (240, 244, 250) if (dx, dy) == (1, 1) else (150, 156, 168))
        dot(3, 3, (90, 94, 104))
    corners(im, width, height, paint)


def brackets(im, width, height):
    """용광로 — 모서리를 감싼 쇠 꺾쇠(ㄱ자, 블록 앞면 네 귀퉁이처럼)."""
    def paint(dot):
        for k in range(6):
            for w in range(2):
                dot(k, w, (84, 90, 100))
                dot(w, k, (84, 90, 100))
        dot(0, 0, (150, 156, 168))
        dot(4, 0, (150, 156, 168))
        dot(0, 4, (150, 156, 168))
    corners(im, width, height, paint)


def cloth(im, mask, width):
    """마법 부여대 — 윗변에 빨간 천(블록 옆면 윗부분), 가운데 늘어진 자락, 두 위 모서리에 다이아몬드."""
    px = im.load()
    light, mid, dark = (196, 44, 56), (160, 28, 42), (108, 14, 28)
    for x in range(3, width - 3):
        for y, color in ((1, light), (2, mid), (3, mid), (4, dark)):
            if y <= 2 or (x, y) in mask:
                px[x, y] = rgba(color)
    # 가운데 자락 — 제목(왼쪽 x 12~50)과 선택지 판(y 14 부터)을 피해 y 5~13
    cx = width // 2
    for y, half in ((5, 14), (6, 13), (7, 11), (8, 9), (9, 7), (10, 5), (11, 3), (12, 2), (13, 1)):
        for x in range(cx - half, cx + half):
            edge = x in (cx - half, cx + half - 1) or y == 13
            put(im, mask, x, y, dark if edge else mid)
    for x0 in (2, width - 7):
        for j in range(5):
            for i in range(5):
                border = i in (0, 4) or j in (0, 4)
                color = (22, 96, 98) if border else (172, 252, 238) if (i, j) == (1, 1) else (76, 222, 206)
                px[x0 + i, 2 + j] = rgba(color)


def hearth(im, mask, rim, grate=False):
    """화로 셋 — 불꽃 자리(위 칸과 연료 칸 사이)를 아궁이로: 위는 그을린 어둠, 아래로 갈수록 불빛.
    불꽃 그림(lit_progress)이 그 위에 그려져 블록 앞면의 불 붙은 아궁이처럼 보인다.
    grate: 용광로 — 위쪽 절반에 쇠창살(블록 앞면의 검은 틈 난 창)."""
    x0, x1, y0, y1 = 53, 74, 35, 50
    for y in range(y0 - 1, y1 + 2):
        for x in range(x0 - 1, x1 + 2):
            inside = x0 <= x <= x1 and y0 <= y <= y1
            if not inside:
                put(im, mask, x, y, rim)
                continue
            # 위 모서리 둥글게
            if y - y0 < 2 and min(x - x0, x1 - x) < 2 - (y - y0):
                put(im, mask, x, y, rim)
                continue
            k = (y - y0) / (y1 - y0)
            color = draw.mix((38, 34, 32, 255), (120, 56, 24, 255), k ** 2)
            if y >= y1 - 1:
                color = (236, 136, 40) if (x + y) % 3 else (250, 206, 96)
            elif grate and k < 0.55 and (x - x0) % 3 == 0:
                color = (128, 134, 146)
            put(im, mask, x, y, color)


def beam(im, mask, width, y0, colors, ends=None):
    """가로 들보 한 줄 — 판 픽셀에만. ends: 양 끝 마구리 색(통나무 단면)."""
    for k, color in enumerate(colors):
        for x in range(3, width - 3):
            put(im, mask, x, y0 + k, color)
    if ends:
        for x0 in (3, width - 3 - len(colors)):
            for j in range(len(colors)):
                for i in range(len(colors)):
                    ring = i in (0, len(colors) - 1) or j in (0, len(colors) - 1)
                    put(im, mask, x0 + i, y0 + j, ends[0] if ring else ends[1])


def smoke(im, mask, width):
    """훈연기 — 위로 흐르는 연기 두 줄."""
    px = im.load()
    for base, phase in ((19, 0.0), (25, 2.0)):
        for x in range(5, width - 5):
            y = base + round(2 * math.sin(x / 9 + phase))
            if (x, y) in mask:
                px[x, y] = draw.mix(px[x, y], (255, 255, 255, 255), 0.45)


def workbench(im, mask, jar):
    """제작대 — 3x3 칸 둘레에 작업판(블록 윗면의 주황 판 · 진한 테), 오른쪽 빈 곳에 블록 앞면의 걸린 연장."""
    px = im.load()
    leaf_panel = draw.PANEL
    ax, ay, bx, by = 29, 16, 82, 69          # 3x3 칸 바깥 네모
    for y in range(ay - 2, by + 3):
        for x in range(ax - 2, bx + 3):
            if ax <= x <= bx and ay <= y <= by:
                continue
            outer = x in (ax - 2, bx + 2) or y in (ay - 2, by + 2)
            color = (110, 64, 34) if outer else (186, 112, 64)
            if (x, y) in mask or px[x, y] == leaf_panel:
                px[x, y] = rgba(color)
    # 걸이 막대 + 톱 · 망치(블록 앞면 · 옆면에 걸린 연장). 텍스처에서 오려 붙였더니 뭉개져 직접 그린다
    for x in range(150, 171):
        put(im, mask, x, 18, (110, 64, 34))
    for rows, x0 in ((SAW, 152), (HAMMER, 163)):
        for j, row in enumerate(rows):
            for i, ch in enumerate(row):
                if ch != '.':
                    put(im, mask, x0 + i, 19 + j, TOOL_COLORS[ch])


SAW = ['.HHH.', '.H.H.', '.HHH.', 'BBBBt', 'BBBB.', 'BBBBt', 'BBBB.', 'BBBBt', 'BBBB.', '.BBBt', '.BBB.', '..BBt', '..BB.']
HAMMER = ['MMMMM', 'MLLLM', 'MMMMM', '..W..', '..W..', '..W..', '..W..', '..W..', '..W..', '..D..']
TOOL_COLORS = {'H': (120, 70, 36), 'B': (226, 230, 236), 't': (150, 156, 168), 'M': (100, 104, 114),
               'L': (170, 176, 186), 'W': (150, 98, 50), 'D': (110, 64, 34)}


def smithing(im, mask, width, split):
    """대장장이 작업대 — 칸 아래에 붉은 나무 몸통 띠, 위에 쇠 테 한 줄(블록 앞면처럼)."""
    beam(im, mask, width, split - 6, [(150, 156, 168), (122, 58, 48), (104, 46, 40), (104, 46, 40), (78, 32, 30)])


def feature(im, name, mask, jar, width, height, split):
    if name == 'cloth':
        cloth(im, mask, width)
    elif name == 'hearth':
        hearth(im, mask, rim=(236, 230, 222))
    elif name == 'grate':
        hearth(im, mask, rim=(150, 156, 168), grate=True)
        brackets(im, width, height)
    elif name == 'smokehouse':
        hearth(im, mask, rim=(150, 144, 136))
        beam(im, mask, width, split - 5, [(150, 108, 64), (120, 84, 48), (100, 70, 40), (70, 48, 28)],
             ends=((92, 64, 36), (186, 148, 98)))
        smoke(im, mask, width)
    elif name == 'workbench':
        workbench(im, mask, jar)
    elif name == 'rivets':
        rivets(im, width, height)
    elif name == 'smithing':
        smithing(im, mask, width, split)


# ================================================================== 창 하나
def decorate_concept(im, jar, width, height, t, feature_name):
    """위 구역은 콘셉트, 아래 가방 구역은 잎색. (위 칸 수, 아래 칸 수)"""
    van = im.copy()
    split = height - 96                 # "보관함" 글자 줄(height - 94) 바로 위
    with painted(t):
        upper = draw.leaf(im, 0, 0, width, split, corner=t['panel'])   # 기본값은 정의 때 잎색으로 굳어 있다
        if im.width > width:            # 창 밖에 붙은 조각(진행 그림 등)
            draw.leaf(im, width, 0, im.width, im.height, corner=draw.CLEAR, white=t['progress'])
    lower = draw.leaf(im, 0, split, width, height)
    frame(im, van, width, height, t)
    px = im.load()
    mask = {(x, y) for y in range(3, split) for x in range(3, width - 3) if px[x, y] == t['panel']}
    texture(im, mask, block(jar, t['texture']), t)
    if feature_name:
        feature(im, feature_name, mask, jar, width, height, split)
    return upper, lower


def concept_pack(jar=None, preview=True):
    """아홉 창 + 작은 그림만 팩에 덮어쓴다. 미리보기 한 장 → tools/wintergui/preview_concept.png"""
    jar = jar or zipfile.ZipFile(draw.JAR)
    out = draw.PACK / 'assets' / 'minecraft' / 'textures' / 'gui'
    shots = []
    for name, (t, feature_name) in CONCEPTS.items():
        im = Image.open(io.BytesIO(jar.read(GUI + name))).convert('RGBA')
        width, height = draw.panel_rect(im)
        upper, lower = decorate_concept(im, jar, width, height, t, feature_name)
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
