# -*- coding: utf-8 -*-
"""블록 면 창 — 시안(11-17 사용자 "제작대 등의 디자인만 다시, 각 블록의 평면 사진을 GUI 에 맞게 변경해서 넣는 식으로").

    python tools/wintergui/blockface.py <바닐라 텍스처 폴더> <글꼴.ttf> [ko_kr.json]

- 디자인 시안만 만든다(팩 그림은 안 건드린다). 결과는 tools/wintergui/blockface/ 에 창 하나씩 + 모아 보기 한 장.
- <바닐라 텍스처 폴더> = 26.2 클라이언트 jar 를 푼 곳(assets/minecraft/textures/... 가 들어 있는 폴더).
- 설계는 docs/콘셉트_GUI_블록면_시안.md. 짜는 쪽(update/1.6.0 의 concept.py)은 이 파일의 BLOCKS 표와 함수를 옮겨 쓰면 된다.

방식(창 하나):
1. 위쪽 작업 구역 바탕 = 그 블록의 면 텍스처를 1:1(블록 한 칸 = 16 픽셀)로 깔고, 밝은 색 쪽으로 씻어 낸다(wash).
   바닐라가 제목 글자를 진회색(0x404040)으로 고정해서 그리므로 판은 밝아야 한다.
2. 테두리 = 그 블록의 가장자리 색(바깥 선 · 밝은 쪽 · 어두운 쪽). 철 블록은 모서리 리벳, 마법 부여대는 다이아 모서리.
3. 아래 보관함 구역은 지금 잎색 그대로(다른 창과 우리 창이 같은 느낌을 유지). 경계에 블록 색 선반 줄 한 줄.
4. 칸 = 우리 칸 모양(밝은 카드 + 둥근 모서리), 테두리 색만 블록 색.
5. 상징 = 그 블록의 대표 면 16x16 을 빈자리에 한 장(바닐라 창에서 18x18 이 통째로 빈 곳을 찾아서).
6. 블록마다 한 가지 — 제작대: 3x3 칸이 제작대 윗면 위에 놓임 / 화로 셋: 재료 · 연료 칸 사이가 그 블록의 불구멍 /
   마법 부여대: 책 칸 아래 붉은 천 · 다이아 모서리 / 양조기: 블레이즈 막대 금색 윗줄.
"""
import json
import pathlib
import random
import sys

from PIL import Image, ImageDraw, ImageFont

HERE = pathlib.Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
import draw  # noqa: E402  — 잎 색 · 칸 찾기를 그대로 쓴다

OUT = HERE / 'blockface'
TITLE_COLOR = (64, 64, 64, 255)


def rgb(h):
    return ((h >> 16) & 255, (h >> 8) & 255, h & 255, 255)


# 블록마다: 바탕 텍스처 · 씻을 색 · 씻는 정도 · 테두리(바깥, 밝은, 어두운) · 칸 테두리 · 상징 · 덧붙임 · 제목 자리
BLOCKS = {
    'crafting_table': dict(
        name='제작대', title='container.crafting', title_at=(29, 6),
        bg='oak_planks', tint=0xF2E2C2, wash=0.58,
        frame=(0x3B2A16, 0xC9A56A, 0x6B4A26), edge=0x8A6236,
        emblem='crafting_table_front', extra='craft_top', frame_tex='crafting_table_side'),
    'furnace': dict(
        name='화로', title='container.furnace', title_at='center',
        bg='furnace_top', tint=0xE8E6E2, wash=0.55,
        frame=(0x2A2A2A, 0xB8B8B8, 0x5A5A5A), edge=0x6E6E6E,
        emblem='furnace_front_on', extra='firebox', mouth='furnace_front', frame_tex='cobblestone'),
    'blast_furnace': dict(
        name='용광로', title='container.blast_furnace', title_at='center',
        bg='blast_furnace_top', tint=0xE6E8EC, wash=0.55,
        frame=(0x26282C, 0xB4B8C0, 0x50545C), edge=0x6A6E78,
        emblem='blast_furnace_front_on', extra='firebox', mouth='blast_furnace_front', rivets=0xD8DCE2),
    'smoker': dict(
        name='훈연기', title='container.smoker', title_at='center',
        bg='smoker_side', tint=0xEDE3CF, wash=0.68,
        frame=(0x2E2418, 0xB59A6E, 0x5E4A30), edge=0x7E6440,
        emblem='smoker_front_on', extra='firebox', mouth='smoker_front'),
    'enchanting_table': dict(
        name='마법 부여대', title='container.enchant', title_at=(12, 5),
        bg='obsidian', tint=0xE4DCF2, wash=0.72,
        frame=(0x140E1E, 0x5A3C7E, 0x24183A), edge=0x5A3C7E,
        emblem='enchanting_table_side', emblem_at=(26, 19), extra='carpet', studs='enchanting_table_top'),
    'anvil': dict(
        name='모루', title='container.repair', title_at=(60, 6),
        bg='anvil', tint=0xE4E6EA, wash=0.7,
        frame=(0x1E1E22, 0x8C8E96, 0x3A3C42), edge=0x5C5E66,
        emblem=None, rivets=0xC8CBD2, field=(59, 20, 110, 16)),
    'grindstone': dict(
        name='숫돌', title='container.grindstone_title', title_at=(8, 6),
        bg='smooth_stone', tint=0xF0EEEA, wash=0.45,
        frame=(0x3A2814, 0xA88454, 0x5E4224), edge=0x7E7A74,
        emblem='grindstone_side'),
    'smithing': dict(
        name='대장장이 작업대', title='container.upgrade', title_at=(44, 15),
        bg='smithing_table_bottom', tint=0xF2E4DE, wash=0.74,
        frame=(0x1A1A20, 0x6A6C78, 0x2C2E36), edge=0x6E3A2E,
        emblem='smithing_table_front', rivets=0xB8BAC4),
    'brewing_stand': dict(
        name='양조기', title='container.brewing', title_at=(8, 6),
        bg='brewing_stand_base', tint=0xEEEAE6, wash=0.55,
        frame=(0x3A3430, 0xB0A8A2, 0x6A5E56), edge=0x8A7E76,
        emblem='brewing_stand', emblem_kind='item', accent=(0xFFD45A, 0xE08A1E)),
}


class Tex:
    def __init__(self, root):
        self.root = pathlib.Path(root) / 'assets' / 'minecraft' / 'textures'

    def block(self, name):
        im = Image.open(self.root / 'block' / (name + '.png')).convert('RGBA')
        return im.crop((0, 0, 16, 16))   # 움직이는 그림(_on)은 첫 장만

    def item(self, name):
        return Image.open(self.root / 'item' / (name + '.png')).convert('RGBA').crop((0, 0, 16, 16))

    def gui(self, name):
        return Image.open(self.root / 'gui' / 'container' / (name + '.png')).convert('RGBA')


def mix(a, b, k):
    return tuple(int(round(a[i] * (1 - k) + b[i] * k)) for i in range(3)) + (255,)


def washed(tex, tint, k):
    out = tex.copy()
    px = out.load()
    for y in range(16):
        for x in range(16):
            c = px[x, y]
            px[x, y] = mix(c, tint, k) if c[3] else tint
    return out


def luminance(c):
    return 0.299 * c[0] + 0.587 * c[1] + 0.114 * c[2]


def card(im, x, y, w, h, edge):
    """우리 칸 모양(draw.slot_box)과 같지만, 깎인 모서리는 밑그림을 그대로 둔다(무늬 바탕 위라서)."""
    px = im.load()
    for j in range(h):
        for i in range(w):
            edge_row = j in (0, h - 1)
            near_row = j in (1, h - 2)
            if edge_row and (i < 2 or i >= w - 2) or near_row and (i < 1 or i >= w - 1):
                continue
            if edge_row or near_row and i in (1, w - 2) or i in (0, w - 1):
                px[x + i, y + j] = edge
            else:
                px[x + i, y + j] = draw.PANEL_LIGHT


def free_spot(base, x0, y0, x1, y1, avoid, size=18):
    """바닐라 창에서 size x size 가 통째로 빈 바탕(198)인 곳 — 오른쪽 위부터."""
    px = base.load()
    for y in range(y0, y1 - size + 1):
        for x in range(x1 - size, x0 - 1, -1):
            box = (x, y, x + size, y + size)
            if any(not (box[2] <= a[0] or box[0] >= a[2] or box[3] <= a[1] or box[1] >= a[3]) for a in avoid):
                continue
            if all(draw.is_vanilla_panel(px[x + i, y + j]) for j in range(size) for i in range(size)):
                return x, y
    return None


# 여러 안(11-17 사용자 "여러 안을 제시해줘도 돼") — 블록 텍스처를 어디에 · 어떻게 쓰느냐가 다르다
STYLES = {
    'A': dict(name='A 판 깔기', frame='color', upper='tile', lower='leaf', slots='card',
              about='위 작업 구역만 블록 무늬, 아래 보관함은 지금 잎색'),
    'B': dict(name='B 통째로', frame='color', upper='tile', lower='tile', slots='card',
              about='창 전체가 블록 무늬(아래는 더 옅게), 칸은 밝은 카드'),
    'C': dict(name='C 창틀', frame='texture', upper='leaf', lower='leaf', slots='card',
              about='바탕은 지금 잎색 그대로, 두꺼운 테두리만 진짜 블록 텍스처'),
    'D': dict(name='D 새김', frame='color', upper='tile', lower='tile', slots='carved',
              about='블록 표면에 칸을 파낸 모양(바닐라처럼 오목한 칸), 무늬를 덜 씻어 블록 색이 진함'),
}


def washed_to(tex, tint, k, min_lum=168):
    """씻은 무늬의 평균 밝기가 min_lum 보다 어두우면 더 씻는다(제목 글자 0x404040 이 읽히게)."""
    while True:
        out = washed(tex, tint, k)
        mean = sum(luminance(out.getpixel((x, y))) for y in range(16) for x in range(16)) / 256
        if mean >= min_lum or k >= 0.95:
            return out
        k += 0.03


def carve(im, x, y, w, h, deep):
    """블록 표면에 판 칸 — 안은 밑무늬를 어둡게, 위 · 왼쪽 선은 더 어둡게, 아래 · 오른쪽 선은 밝게(바닐라 칸과 같은 입체)."""
    px = im.load()
    for j in range(h):
        for i in range(w):
            c = px[x + i, y + j]
            if i == 0 or j == 0:
                px[x + i, y + j] = mix(c, deep, 0.7)
            elif i == w - 1 or j == h - 1:
                px[x + i, y + j] = mix(c, (255, 255, 255), 0.45)
            elif i == 1 or j == 1:
                px[x + i, y + j] = mix(c, deep, 0.42)    # 안쪽 그늘 한 줄
            else:
                px[x + i, y + j] = mix(c, deep, 0.28)


def render(tex, key, spec, font, lang, style='A'):
    st = STYLES[style]
    base = tex.gui(key)
    width, height = draw.panel_rect(base)
    im = base.copy()
    px = im.load()
    vpx = base.load()
    outline, light, dark = (rgb(c) for c in spec['frame'])
    edge = rgb(spec['edge'])
    tint = rgb(spec['tint'])
    raw = tex.block(spec['bg'])
    if st['slots'] == 'carved':
        up_bg = washed_to(raw, tint, max(0.3, spec['wash'] - 0.2))
    else:
        up_bg = washed(raw, tint, spec['wash'])
    low_bg = washed(raw, tint, min(0.88, spec['wash'] + (0.1 if st['slots'] == 'carved' else 0.16)))
    split = height - 96   # 아래 보관함 구역 시작(글자 줄 위)
    deep = mix(outline, dark, 0.5)

    # 칸 찾기는 바닐라 그림으로. 위쪽 칸 = 윗변이 split 위에 있는 칸(아래로 튀어나와도)
    all_wells, all_fills, all_edges = draw.insets(base, 3, 3, width - 3, height - 3)
    upper_wells = [w for w in all_wells if w[1] < split]
    lower_wells = [w for w in all_wells if w[1] >= split]
    upper = set()
    for y in range(3, split):
        for x in range(3, width - 3):
            upper.add((x, y))
    for wx, wy, ww, wh in upper_wells:
        if wy + wh > split:
            for y in range(split, wy + wh + 2):
                for x in range(wx - 2, wx + ww + 2):
                    upper.add((x, y))
    # 관으로 이어진 칸(양조기 병 셋)은 네모 칸으로 안 잡힌다 — 글자 줄 높이까지 내려온 칸 바탕도 위쪽으로
    sticking = [p for p in all_fills | all_edges if split <= p[1] < height - 86]
    if sticking:
        ax, bx = min(p[0] for p in sticking) - 2, max(p[0] for p in sticking) + 3
        by = max(p[1] for p in sticking) + 3
        for y in range(split, by):
            for x in range(ax, bx):
                upper.add((x, y))
    lower = {(x, y) for y in range(split, height - 3) for x in range(3, width - 3)} - upper

    # 1) 바탕 — 블록 무늬(tile) 또는 지금 잎색(leaf)
    leafed = base.crop((0, 0, width, height))
    draw.leaf(leafed, 3, 3, width - 3, height - 3)
    lfpx = leafed.load()

    in_well = {(x, y) for wx, wy, ww, wh in all_wells for y in range(wy, wy + wh) for x in range(wx, wx + ww)}

    def paint(region, bg):
        bgpx = bg.load()
        for (x, y) in region:
            c = vpx[x, y]
            if c[3] == 0:
                continue
            if draw.is_vanilla_panel(c) or (x, y) in in_well:   # 칸 안의 바닐라 빈칸 그림은 게임이 따로 그린다
                px[x, y] = bgpx[(x - 3) % 16, (y - 3) % 16]
            elif (x, y) in all_fills:
                px[x, y] = draw.PANEL_LIGHT if st['slots'] == 'card' else mix(bgpx[(x - 3) % 16, (y - 3) % 16], deep, 0.45)
            elif (x, y) in all_edges:
                px[x, y] = edge if st['slots'] == 'card' else mix(bgpx[(x - 3) % 16, (y - 3) % 16], deep, 0.75)
            elif draw.neutral(c):
                v = c[0]
                if v <= 198:
                    px[x, y] = mix(deep, mix(dark, tint, 0.45), (v / 198) ** 1.3)[:3] + (c[3],)
                else:
                    px[x, y] = mix(tint, (255, 255, 255), 0.6)[:3] + (c[3],)

    def leaf_copy(region):
        for (x, y) in region:
            px[x, y] = lfpx[x, y]

    leaf_copy(upper) if st['upper'] == 'leaf' else paint(upper, up_bg)
    leaf_copy(lower) if st['lower'] == 'leaf' else paint(lower, low_bg)

    # 2) 테두리 — 블록 색(바깥 선 · 밝은 쪽 · 어두운 쪽) 또는 두꺼운 진짜 텍스처
    frame_tex = tex.block(spec.get('frame_tex', spec['bg'])).load()
    for y in range(height):
        for x in range(width):
            c = vpx[x, y]
            if c[3] == 0:
                continue
            thin = x <= 2 or y <= 2 or x >= width - 3 or y >= height - 3
            if st['frame'] == 'texture':
                thick = x <= 5 or y <= 4 or x >= width - 6 or y >= height - 6
                inner = not (x <= 4 or y <= 3 or x >= width - 5 or y >= height - 5)
                if draw.is_outline(c) and thin:
                    px[x, y] = outline
                elif thick and inner:
                    px[x, y] = deep           # 창틀 안쪽 그늘 한 줄
                elif thick:
                    t = frame_tex[x % 16, y % 16]
                    lit = y <= 4 or x <= 5
                    px[x, y] = mix(t, (255, 255, 255), 0.12) if lit else mix(t, (0, 0, 0), 0.18)
            else:
                if draw.is_outline(c) and thin:
                    px[x, y] = outline
                elif thin:
                    is_light = y <= 2 or (x <= 2 and y < height - 3)
                    px[x, y] = light if is_light else dark

    avoid = []
    title = lang.get(spec['title'], spec['title'])
    tw = int(font.getlength(title))
    tx, ty = ((width - tw) // 2, 6) if spec['title_at'] == 'center' else spec['title_at']
    avoid.append((tx - 2, ty - 2, tx + tw + 2, ty + 10))

    # 3) 블록마다 한 가지(칸을 그리기 전에 밑판부터)
    extra = spec.get('extra')
    if extra == 'craft_top':
        avoid.append(craft_top(im, tex, upper_wells, split))
    elif extra == 'firebox':
        avoid.append(firebox(im, base, tex, spec, upper_wells))
    elif extra == 'carpet':
        avoid.append(carpet(im, tex, upper_wells, width))

    # 4) 칸 — 밝은 카드 또는 파낸 칸
    for box in upper_wells + lower_wells:
        if st['slots'] == 'carved':
            carve(im, *box, deep)
        elif box in upper_wells or st['lower'] != 'leaf':
            card(im, *box, edge if box in upper_wells or st['lower'] != 'leaf' else draw.CARD_EDGE)
        avoid.append((box[0], box[1], box[0] + box[2], box[1] + box[3]))

    # 5) 위 · 아래가 다르면 맞닿은 곳에 선반 줄(어두운 줄 + 가운데 색 줄)
    if st['upper'] != 'leaf':
        shelf = mix(dark, light, 0.5)
        for (x, y) in lower:
            near1 = any(p in upper for p in ((x, y - 1), (x - 1, y), (x + 1, y)))
            near2 = any(p in upper for p in ((x, y - 2), (x - 2, y), (x + 2, y), (x - 1, y - 1), (x + 1, y - 1)))
            if near1:
                px[x, y] = dark
            elif near2:
                px[x, y] = shelf

    # 6) 모서리 장식
    if spec.get('rivets'):
        rivet = rgb(spec['rivets'])
        for cx, cy in ((4, 4), (width - 6, 4), (4, height - 6), (width - 6, height - 6)):
            for i, j in ((0, 0), (1, 0), (0, 1), (1, 1)):
                px[cx + i, cy + j] = rivet if (i, j) != (1, 1) else dark
    if spec.get('studs'):
        stud = tex.block(spec['studs'])
        for (sx, sy), (dx, dy) in (((0, 0), (1, 1)), ((12, 0), (width - 5, 1)),
                                   ((0, 12), (1, height - 5)), ((12, 12), (width - 5, height - 5))):
            piece = stud.crop((sx, sy, sx + 4, sy + 4))
            im.alpha_composite(piece, (dx, dy))
    if spec.get('accent'):
        hi, lo = (rgb(c) for c in spec['accent'])
        for x in range(3, width - 3):
            px[x, 1] = hi
            px[x, 2] = lo
    if spec.get('field'):
        # 시안에서만 — 바닐라 그림의 빨간 자리는 게임이 글칸 그림으로 덮는다
        fx, fy, fw, fh = spec['field']
        ImageDraw.Draw(im).rectangle((fx, fy, fx + fw - 1, fy + fh - 1), fill=(24, 24, 24, 255), outline=(160, 160, 160, 255))

    # 7) 상징 — 블록 대표 면 16x16 + 바깥 선 · 그늘
    if spec.get('emblem'):
        face = tex.item(spec['emblem']) if spec.get('emblem_kind') == 'item' else tex.block(spec['emblem'])
        spot = spec.get('emblem_at') or free_spot(base, 6, 6, width - 6, split - 1, avoid)
        if spot:
            ex, ey = spot
            d = ImageDraw.Draw(im)
            if spec.get('emblem_kind') != 'item':
                d.rectangle((ex + 2, ey + 2, ex + 17, ey + 17), fill=mix(dark, tint, 0.3)[:3] + (255,))
                d.rectangle((ex, ey, ex + 17, ey + 17), outline=outline)
            im.alpha_composite(face, (ex + 1, ey + 1))

    # 8) 글자(시안 확인용 — 게임에선 바닐라가 그린다)
    d = ImageDraw.Draw(im)
    d.text((tx, ty - 1), title, font=font, fill=TITLE_COLOR)
    d.text((8, height - 94 - 1), lang.get('container.inventory', '보관함'), font=font, fill=TITLE_COLOR)
    return im.crop((0, 0, width, height))


def craft_top(im, tex, wells, limit):
    """3x3 칸이 제작대 윗면 위에 놓인 것처럼 — 바깥 진갈색 테두리 · 주황 나무 고리 · 칸 사이 진갈색 줄."""
    grid = [w for w in wells if w[2] == 18]
    x0 = min(w[0] for w in grid) - 3
    y0 = min(w[1] for w in grid) - 2   # 위는 한 칸 덜 — 바닐라 제목(29, 6)의 글자 아랫줄과 닿지 않게
    x1 = max(w[0] + w[2] for w in grid) + 3
    y1 = min(max(w[1] + w[3] for w in grid) + 3, limit)   # 보관함 글자 줄로는 안 내려간다
    top = tex.block('crafting_table_top')
    tpx = top.load()
    orange = [tpx[x, y] for y in range(16) for x in range(16) if tpx[x, y][0] > 150 and tpx[x, y][1] < 140]
    # 칸 사이 줄 = 윗면 안쪽에서 가장 어두운 갈색(윗면의 # 모양 줄), 바깥 = 윗면 가장자리 색
    line = min((tpx[x, y] for y in range(3, 13) for x in range(3, 13)), key=luminance)
    rim = tpx[0, 8]
    rng = random.Random(7)
    px = im.load()
    for y in range(y0, y1):
        for x in range(x0, x1):
            corner = (x in (x0, x1 - 1)) and (y in (y0, y1 - 1))
            if corner:
                continue
            if x in (x0, x1 - 1) or y in (y0, y1 - 1):
                px[x, y] = rim
            elif x < x0 + 3 or x >= x1 - 3 or y < y0 + 2 or y >= y1 - 3:
                px[x, y] = rng.choice(orange)
            elif any(wx + 1 <= x < wx + 17 and wy + 1 <= y < wy + 17 for wx, wy, _, _ in grid):
                px[x, y] = rng.choice(orange)   # 칸 자리 = 윗면의 주황 칸(새김 안에서 보인다)
            else:
                px[x, y] = line                 # 칸 사이 = 윗면의 # 줄
    return (x0, y0, x1, y1)


def firebox(im, base, tex, spec, wells):
    """재료 칸과 연료 칸 사이(바닐라 불꽃 자리)를 그 블록 앞면의 불구멍으로 — 불이 붙으면 게임이 그 위에 불꽃을 그린다."""
    col = sorted((w for w in wells if w[2] == 18 and w[0] < 80), key=lambda w: w[1])
    top, bottom = col[0], col[-1]
    x0, x1 = top[0] - 1, top[0] + top[2] + 1
    y0, y1 = top[1] + top[3], bottom[1]
    mouth = tex.block(spec['mouth'])
    mpx = mouth.load()
    dark = [mpx[x, y] for y in range(16) for x in range(16) if luminance(mpx[x, y]) < 45] or [(20, 20, 20, 255)]
    lintel = sorted((mpx[x, 2] for x in range(16)), key=luminance)[-3]
    rng = random.Random(3)
    px = im.load()
    vpx = base.load()
    for y in range(y0, y1):
        for x in range(x0, x1):
            c = vpx[x, y]
            if y in (y0, y1 - 1) or x in (x0, x1 - 1):
                px[x, y] = lintel          # 구멍 둘레 돌(위 · 아래 받침 · 양옆)
            elif draw.neutral(c) and not draw.is_vanilla_panel(c):
                # 바닐라 빈 불꽃(회색 그림) — 어두운 구멍 위에서 보이게 잿빛으로
                px[x, y] = mix((60, 56, 52), (150, 144, 138), (c[0] - 55) / 143)
            else:
                px[x, y] = rng.choice(dark)
    return (x0, y0, x1, y1)


def carpet(im, tex, wells, width):
    """마법 부여대 — 책 · 청금석 칸 밑에 윗면의 붉은 천."""
    left = [w for w in wells if w[0] < 60 and w[2] == 18]
    x0 = min(w[0] for w in left) - 5
    y0 = min(w[1] for w in left) - 5
    x1 = max(w[0] + w[2] for w in left) + 5
    y1 = max(w[1] + w[3] for w in left) + 5
    top = tex.block('enchanting_table_top')
    tpx = top.load()
    reds = [tpx[x, y] for y in range(3, 13) for x in range(3, 13) if tpx[x, y][0] > 120]
    rim = tpx[4, 0]
    rng = random.Random(5)
    px = im.load()
    for y in range(y0, y1):
        for x in range(x0, x1):
            if (x in (x0, x1 - 1)) and (y in (y0, y1 - 1)):
                continue
            if x in (x0, x1 - 1) or y in (y0, y1 - 1):
                px[x, y] = rim
            else:
                px[x, y] = rng.choice(reds)
    return (x0, y0, x1, y1)


def sheet(images, font, scale=3, cols=3):
    pad = 14
    label = 18
    cw = max(im.width for _, im in images) * scale
    ch = max(im.height for _, im in images) * scale
    rows = (len(images) + cols - 1) // cols
    out = Image.new('RGBA', (cols * (cw + pad) + pad, rows * (ch + pad + label) + pad), (32, 34, 38, 255))
    d = ImageDraw.Draw(out)
    for i, (name, im) in enumerate(images):
        x = pad + (i % cols) * (cw + pad)
        y = pad + (i // cols) * (ch + pad + label)
        d.text((x, y), name, font=font, fill=(235, 235, 235, 255))
        big = im.resize((im.width * scale, im.height * scale), Image.NEAREST)
        out.alpha_composite(big, (x, y + label))
    return out


def compare(tex, font, label_font, lang, keys=('crafting_table', 'furnace', 'enchanting_table'), scale=2):
    """안(줄) x 창(칸) 비교 한 장 — 창은 위 100픽셀만(보관함 아래쪽은 안마다 같은 칸 반복이라)."""
    pad, head, crop = 12, 22, 120
    cw, ch = 176 * scale, crop * scale
    out = Image.new('RGBA', (pad + len(keys) * (cw + pad), pad + len(STYLES) * (ch + head + pad)), (32, 34, 38, 255))
    d = ImageDraw.Draw(out)
    for r, (style, st) in enumerate(STYLES.items()):
        y = pad + r * (ch + head + pad)
        d.text((pad, y), st['name'] + ' — ' + st['about'], font=label_font, fill=(240, 240, 240, 255))
        for c, key in enumerate(keys):
            im = render(tex, key, BLOCKS[key], font, lang, style).crop((0, 0, 176, crop))
            im.save(OUT / ('%s_%s.png' % (style, key)))
            out.alpha_composite(im.resize((cw, ch), Image.NEAREST), (pad + c * (cw + pad), y + head))
    return out


def main():
    tex = Tex(sys.argv[1])
    font = ImageFont.truetype(sys.argv[2], 8)
    label_font = ImageFont.truetype(sys.argv[2], 16)
    lang = json.loads(pathlib.Path(sys.argv[3]).read_text(encoding='utf-8')) if len(sys.argv) > 3 else {}
    OUT.mkdir(exist_ok=True)
    shots = []
    for key, spec in BLOCKS.items():
        im = render(tex, key, spec, font, lang)
        im.save(OUT / (key + '.png'))
        shots.append((spec['name'], im))
        print('%-18s %s' % (key, im.size))
    sheet(shots, label_font).save(OUT / '모아보기.png')
    compare(tex, font, ImageFont.truetype(sys.argv[2], 16), lang).save(OUT / '여러안_비교.png')
    for style in STYLES:
        if style == 'A':
            continue   # A 는 위의 모아보기
        shots = [(spec['name'], render(tex, key, spec, font, lang, style)) for key, spec in BLOCKS.items()]
        sheet(shots, label_font).save(OUT / ('모아보기_%s.png' % style))


if __name__ == '__main__':
    main()
