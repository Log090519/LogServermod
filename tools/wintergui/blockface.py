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


# 게임 화면에서 잰 제목 글자 범위(GUI 픽셀 — x0, y0, x1, y1, 끝은 안 포함). 11-17 · 한국어 · 26.2.
# 한글은 반 픽셀 글꼴이라 GUI 크기마다 끝이 반 픽셀씩 달라진다(크기 1 은 획이 빠지거나 한 칸 넓어짐) —
# 크기 1 · 2 · 3 · 4 에서 잰 범위를 모두 합친 것. 이름판은 이 범위에 좌우 · 위아래 여백을 같게 맞춘다(plaque_box)
TITLE_BOX = {
    'crafting_table': (29.0, 7.0, 45.0, 14.0), 'furnace': (79.0, 7.0, 95.0, 14.0),
    'blast_furnace': (75.0, 7.0, 99.5, 14.0), 'smoker': (75.0, 7.0, 99.0, 14.0),
    'enchanting_table': (8.0, 7.0, 44.0, 14.0), 'anvil': (60.0, 7.0, 138.0, 14.0),
    'grindstone': (8.0, 7.0, 78.0, 14.0), 'smithing': (44.0, 16.0, 81.0, 23.0),
    'brewing_stand': (75.0, 7.0, 99.0, 14.0),
}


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
        emblem='furnace_front_on', extra='firebox', mouth='furnace_front', frame_tex='cobblestone', embers=True),
    'blast_furnace': dict(
        name='용광로', title='container.blast_furnace', title_at='center',
        bg='blast_furnace_top', tint=0xE6E8EC, wash=0.55,
        frame=(0x26282C, 0xB4B8C0, 0x50545C), edge=0x6A6E78,
        emblem='blast_furnace_front_on', extra='firebox', mouth='blast_furnace_front', rivets=0xD8DCE2,
        grille=0x9A9EA8, embers=True),
    'smoker': dict(
        name='훈연기', title='container.smoker', title_at='center',
        bg='smoker_side', tint=0xEDE3CF, wash=0.68,
        frame=(0x2E2418, 0xB59A6E, 0x5E4A30), edge=0x7E6440,
        emblem='smoker_front_on', extra='firebox', mouth='smoker_front', lintel=0x6E5636, embers=True),
    'enchanting_table': dict(
        name='마법 부여대', title='container.enchant', title_at=(8, 6),
        bg='obsidian', tint=0xE4DCF2, wash=0.72,
        frame=(0x140E1E, 0x5A3C7E, 0x24183A), edge=0x5A3C7E,
        emblem=None, extra='carpet', studs='enchanting_table_top', sparkle=True,
        book=(14, 14, 56, 44)),   # 게임이 펼친 책을 그리는 자리(11-17 게임 화면) — 상징 · 반짝임을 피한다
    'anvil': dict(
        name='모루', title='container.repair', title_at=(60, 6),
        bg='anvil', tint=0xE4E6EA, wash=0.7,
        frame=(0x1E1E22, 0x8C8E96, 0x3A3C42), edge=0x5C5E66,
        emblem=None, rivets=0xC8CBD2, field=(59, 20, 110, 16), strip='anvil', strip_wash=0.38),
    'grindstone': dict(
        name='숫돌', title='container.grindstone_title', title_at=(8, 6),
        bg='smooth_stone', tint=0xF0EEEA, wash=0.45,
        frame=(0x3A2814, 0xA88454, 0x5E4224), edge=0x7E7A74,
        emblem='grindstone_side'),
    'smithing': dict(
        name='대장장이 작업대', title='container.upgrade', title_at=(44, 15),
        bg='smithing_table_bottom', tint=0xF2E4DE, wash=0.74,
        frame=(0x1A1A20, 0x6A6C78, 0x2C2E36), edge=0x6E3A2E,
        emblem='smithing_table_front', rivets=0xB8BAC4, strip='smithing_table_top'),
    'brewing_stand': dict(
        name='양조기', title='container.brewing', title_at='center',   # 게임 화면에서 가운데(11-17 확인)
        bg='brewing_stand_base', tint=0xEEEAE6, wash=0.55,
        frame=(0x3A3430, 0xB0A8A2, 0x6A5E56), edge=0x8A7E76,
        emblem='brewing_stand', emblem_kind='item', accent=(0xFFD45A, 0xE08A1E)),
}


# 오른쪽 위 블록 그림(상징)은 뺀다(11-17 사용자 "오른쪽 위 아이콘 제거"). 시안 비교용으로만 켤 수 있게 남겨 둔다
EMBLEM = False
# 제목 이름판도 뺀다(11-17 사용자 게임 화면 보고 "이름 밖의 칸 전부 없애도 될 듯"). 다시 켜려면 True
PLAQUE = False

# 화로 · 훈연기 다시 짜기(11-17 사용자 "화로, 훈연기의 GUI만 재설계하자 눈아프겠다") —
# 조약돌 얼룩 · 훈연기 옆면 줄무늬가 16픽셀마다 반복돼 창 전체가 어지러웠다. 무늬 대비를 줄이고(calm),
# 블록 느낌은 한곳에만 모은다. BLOCKS 의 그 창 값 위에 덮어쓴다
VARIANTS = {
    'furnace': {
        'A': dict(about='잔잔한 돌 — 바탕은 결이 고운 돌, 조약돌은 테두리에만',
                  bg='stone', calm=0.4, tint=0xE6E4E0, frame_tex='cobblestone'),
        'B': dict(about='결 고운 조약돌 — 조약돌 그대로, 명암만 아주 약하게',
                  bg='furnace_top', calm=0.28, tint=0xE6E4E0, frame_tex='cobblestone'),
        'C': dict(about='들보 — 잔잔한 돌 바탕, 제목 줄에 조약돌 들보 한 줄',
                  bg='stone', calm=0.4, tint=0xE6E4E0, frame_tex='cobblestone',
                  beam=dict(tex='cobblestone', calm=0.7, wash=0.12)),
    },
    'smoker': {
        'A': dict(about='잔잔한 돌 — 바탕은 따뜻한 빛의 고운 돌, 통나무는 테두리에만',
                  bg='stone', calm=0.4, tint=0xEDE2CC, frame_tex='spruce_log'),
        'B': dict(about='결 고운 판자 — 가문비 판자, 명암만 아주 약하게',
                  bg='spruce_planks', calm=0.35, tint=0xEFE2CC, frame_tex='spruce_log'),
        'C': dict(about='들보 — 따뜻한 돌 바탕, 제목 줄에 통나무 들보 한 줄',
                  bg='stone', calm=0.4, tint=0xEDE2CC, frame_tex='spruce_log',
                  beam=dict(tex='spruce_log', calm=0.8, wash=0.18, turn=True)),
    },
}


# 정한 안(11-17 사용자 "각각 B, A") — 화로는 B(결 고운 조약돌), 훈연기는 A(잔잔한 돌). 용광로는 그대로
CHOSEN = {'furnace': 'B', 'smoker': 'A'}


def calmed(tex, k):
    """무늬 대비를 k 배로(평균 색은 그대로) — 1 이면 그대로, 0 이면 한 색."""
    if k >= 1:
        return tex
    out = tex.copy()
    px = out.load()
    cols = [px[x, y] for y in range(16) for x in range(16)]
    mean = tuple(sum(c[i] for c in cols) / len(cols) for i in range(3))
    for y in range(16):
        for x in range(16):
            c = px[x, y]
            px[x, y] = tuple(int(round(mean[i] + (c[i] - mean[i]) * k)) for i in range(3)) + (255,)
    return out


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
    'D2': dict(name='D 새김 · 디테일', frame='color', upper='tile', lower='tile', slots='carved', detail=True,
               about='D 에 이름판 · 새긴 그림 · 더 깊은 칸 · 턱 · 블록마다 장식, 무늬는 덜 씻어 블록 색을 살림'),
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


def carve(im, x, y, w, h, deep, fine=False):
    """블록 표면에 판 칸 — 안은 밑무늬를 어둡게, 위 · 왼쪽 선은 더 어둡게, 아래 · 오른쪽 선은 밝게(바닐라 칸과 같은 입체)."""
    px = im.load()
    for j in range(h):
        for i in range(w):
            c = px[x + i, y + j]
            if i == 0 or j == 0:
                px[x + i, y + j] = mix(c, deep, 0.7)
            elif i == w - 1 or j == h - 1:
                px[x + i, y + j] = mix(c, (255, 255, 255), 0.45)
            elif fine and i == 1 and j == 1:
                px[x + i, y + j] = mix(c, deep, 0.6)     # 안쪽 모서리가 가장 깊다
            elif i == 1 or j == 1:
                px[x + i, y + j] = mix(c, deep, 0.42)    # 안쪽 그늘 한 줄
            elif fine and (i == 2 or j == 2):
                px[x + i, y + j] = mix(c, deep, 0.34)    # 그늘이 한 줄 더 번진다
            elif fine and (i == w - 2 or j == h - 2):
                px[x + i, y + j] = mix(c, deep, 0.18)    # 바닥 끝은 살짝 밝게(빛이 닿는 쪽)
            else:
                px[x + i, y + j] = mix(c, deep, 0.28)


def render(tex, key, spec, font, lang, style='A', mock=True, variant=None):
    """mock=True: 시안 그림(창 크기로 잘라 글자까지). mock=False: 팩에 넣을 256x256 그림(글자 · 모루 글칸 칠하기 없이)."""
    st = STYLES[style]
    # variant: None = 정한 안(CHOSEN), '' = 다시 짜기 전 그대로, 'A' · 'B' · 'C' = 그 안
    if variant is None:
        variant = CHOSEN.get(key)
    if variant:
        spec = {**spec, **VARIANTS[key][variant]}
    base = tex.gui(key)
    width, height = draw.panel_rect(base)
    im = base.copy()
    px = im.load()
    vpx = base.load()
    outline, light, dark = (rgb(c) for c in spec['frame'])
    edge = rgb(spec['edge'])
    tint = rgb(spec['tint'])
    raw = calmed(tex.block(spec['bg']), spec.get('calm', 1.0))
    fine = st.get('detail', False)
    if fine:
        up_bg = washed_to(raw, tint, max(0.2, spec['wash'] - 0.32), min_lum=136)
        low_bg = washed_to(raw, tint, max(0.28, spec['wash'] - 0.22), min_lum=150)
    elif st['slots'] == 'carved':
        up_bg = washed_to(raw, tint, max(0.3, spec['wash'] - 0.2))
        low_bg = washed(raw, tint, min(0.88, spec['wash'] + 0.1))
    else:
        up_bg = washed(raw, tint, spec['wash'])
        low_bg = washed(raw, tint, min(0.88, spec['wash'] + 0.16))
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
    icons = set()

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
            elif draw.neutral(c) and fine:
                px[x, y] = bgpx[(x - 3) % 16, (y - 3) % 16]
                icons.add((x, y))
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

    if spec.get('beam'):
        beam(im, tex, spec['beam'], tint, deep, upper, in_well, width)
    if fine:
        # 위에서 오는 빛 — 구역마다 위는 조금 밝게, 아래는 조금 어둡게
        for region, top, bottom in ((upper, 3, split), (lower, split, height - 3)):
            for (x, y) in region:
                k = (y - top) / max(1, bottom - top)
                c = px[x, y]
                px[x, y] = mix(c, (255, 255, 255), 0.08 * (1 - k)) if k < 0.5 else mix(c, deep, 0.12 * (k - 0.5) * 2)
        # 핫바 받침 — 맨 아래 칸 줄 밑을 한 단 낮게(위 · 왼쪽 그늘, 아래 · 오른쪽 빛)
        if lower_wells:
            hy = max(w[1] for w in lower_wells)
            bar = [w for w in lower_wells if w[1] == hy]
            bx0, by0 = min(w[0] for w in bar) - 2, hy - 2
            bx1, by1 = max(w[0] + w[2] for w in bar) + 2, hy + bar[0][3] + 2
            for y in range(by0, by1):
                for x in range(bx0, bx1):
                    c = px[x, y]
                    if x == bx0 or y == by0:
                        px[x, y] = mix(c, deep, 0.45)
                    elif x == bx1 - 1 or y == by1 - 1:
                        px[x, y] = mix(c, (255, 255, 255), 0.4)
                    else:
                        px[x, y] = mix(c, deep, 0.14)
        for (x, y) in upper | lower:
            if x == 3 or y == 3:
                px[x, y] = mix(px[x, y], (255, 255, 255), 0.28)
            elif x == width - 4 or y == height - 4:
                px[x, y] = mix(px[x, y], deep, 0.3)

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
                elif thin and fine:
                    # 블록 텍스처를 테두리 색으로 물들여 결이 보이게 — 맨 안쪽 한 줄은 빛 · 그늘을 더 세게
                    t = frame_tex[x % 16, y % 16]
                    is_light = y <= 2 or (x <= 2 and y < height - 3)
                    innermost = x == 2 or y == 2 or x == width - 3 or y == height - 3
                    if is_light:
                        px[x, y] = mix(mix(t, light, 0.55), (255, 255, 255), 0.22 if innermost else 0.05)
                    else:
                        px[x, y] = mix(mix(t, dark, 0.6), (0, 0, 0), 0.2 if innermost else 0.0)
                elif thin:
                    is_light = y <= 2 or (x <= 2 and y < height - 3)
                    px[x, y] = light if is_light else dark

    avoid = []
    title = lang.get(spec['title'], spec['title'])
    tw = int(font.getlength(title))
    tx, ty = ((width - tw) // 2, 6) if spec['title_at'] == 'center' else spec['title_at']
    avoid.append(plaque_box(TITLE_BOX[key]) if key in TITLE_BOX else (tx - 2, ty - 2, tx + tw + 2, ty + 10))

    # 3) 블록마다 한 가지(칸을 그리기 전에 밑판부터)
    extra = spec.get('extra')
    firebox_rect = None
    plate_rect = None
    if extra == 'craft_top':
        plate_rect = craft_top(im, tex, upper_wells, split, fine)
        avoid.append(plate_rect)
    elif extra == 'firebox':
        firebox_rect = firebox(im, base, tex, spec, upper_wells, fine)
        avoid.append(firebox_rect)
    elif extra == 'carpet':
        avoid.append(carpet(im, tex, upper_wells, width, fine))
    if fine and spec.get('strip'):
        avoid.append(strip(im, tex, spec, upper_wells, deep, tint))
    if fine:
        if firebox_rect:
            fx0, fy0, fx1, fy1 = firebox_rect
            icons = {(x, y) for (x, y) in icons if not (fx0 <= x < fx1 and fy0 <= y < fy1)}
        engrave(im, icons, (upper | lower) - in_well, deep)

    # 4) 칸 — 밝은 카드 또는 파낸 칸
    for box in upper_wells + lower_wells:
        if st['slots'] == 'carved':
            carve(im, *box, deep, fine)
        elif box in upper_wells or st['lower'] != 'leaf':
            card(im, *box, edge if box in upper_wells or st['lower'] != 'leaf' else draw.CARD_EDGE)
        avoid.append((box[0], box[1], box[0] + box[2], box[1] + box[3]))

    # 제작대 + 새김 — 칸 사이 맞닿은 두 줄을 윗면의 진갈색 # 줄로 되살린다(파낸 칸의 빛 줄이 덮어서)
    if extra == 'craft_top' and st['slots'] == 'carved':
        top = tex.block('crafting_table_top').load()
        groove = min((top[x, y] for y in range(3, 13) for x in range(3, 13)), key=luminance)
        grid = [w for w in upper_wells if w[2] == 18]
        cells = {(w[0], w[1]) for w in grid}
        for wx, wy, ww, wh in grid:
            # 9칸 모두 오른쪽 · 아래 둘레도 # 줄로 — 바깥 칸만 빛 줄이 남으면 판 안이 비대칭으로 보였다(11-17)
            for y in range(wy, wy + wh):
                px[wx + 17, y] = groove
            for x in range(wx, wx + ww):
                px[x, wy + 17] = groove

    # 5) 위 · 아래가 다르면 맞닿은 곳에 선반 줄(어두운 줄 + 가운데 색 줄)
    if fine:
        def in_plate(x, y):
            return plate_rect and plate_rect[0] <= x < plate_rect[2] and plate_rect[1] <= y < plate_rect[3]
        lip = [(x, y) for (x, y) in upper if (x, y + 1) in lower and not in_plate(x, y)]
        for (x, y) in lip:
            px[x, y] = mix(px[x, y], (255, 255, 255), 0.35)
        for (x, y) in lower:
            for k, amount in ((1, None), (2, 0.45), (3, 0.18)):
                if any(p in upper for p in ((x, y - k), (x - k, y), (x + k, y))):
                    px[x, y] = dark if amount is None else mix(px[x, y], deep, amount)
                    break
    elif st['upper'] != 'leaf':
        shelf = mix(dark, light, 0.5)
        for (x, y) in lower:
            near1 = any(p in upper for p in ((x, y - 1), (x - 1, y), (x + 1, y)))
            near2 = any(p in upper for p in ((x, y - 2), (x - 2, y), (x + 2, y), (x - 1, y - 1), (x + 1, y - 1)))
            if near1:
                px[x, y] = dark
            elif near2:
                px[x, y] = shelf

    if extra == 'craft_top':
        craft_top(im, tex, upper_wells, split, fine, rim_only=True)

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
    if spec.get('field') and mock:
        # 시안에서만 — 바닐라 그림의 빨간 자리는 게임이 글칸 그림으로 덮는다
        fx, fy, fw, fh = spec['field']
        ImageDraw.Draw(im).rectangle((fx, fy, fx + fw - 1, fy + fh - 1), fill=(24, 24, 24, 255), outline=(160, 160, 160, 255))

    if spec.get('book'):
        avoid.append(spec['book'])
    if fine and spec.get('sparkle'):
        sparkles(im, base, upper, avoid, width, split)

    title = lang.get(spec['title'], spec['title'])
    label = lang.get('container.inventory', '보관함')
    if fine and PLAQUE:
        # 이름판 — 제목만(보관함 글자는 턱 바로 아래라 판을 두면 턱에 걸쳐 튀어나온다 · 11-17 게임 화면)
        face = washed(raw, tint, 0.86)
        box = TITLE_BOX.get(key) or (tx, ty + 1, tx + tw - 1, ty + 8)
        plaque(im, *plaque_box(box), face, deep)

    # 7) 상징 — 블록 대표 면 16x16 + 바깥 선 · 그늘
    if EMBLEM and spec.get('emblem'):
        face = tex.item(spec['emblem']) if spec.get('emblem_kind') == 'item' else tex.block(spec['emblem'])
        spot = spec.get('emblem_at') or free_spot(base, 6, 6, width - 6, split - 1, avoid)
        if spot:
            ex, ey = spot
            d = ImageDraw.Draw(im)
            if spec.get('emblem_kind') != 'item':
                d.rectangle((ex + 2, ey + 2, ex + 17, ey + 17), fill=mix(dark, tint, 0.3)[:3] + (255,))
                d.rectangle((ex, ey, ex + 17, ey + 17), outline=outline)
            im.alpha_composite(face, (ex + 1, ey + 1))

    if not mock:
        return im

    # 8) 글자(시안 확인용 — 게임에선 바닐라가 그린다)
    d = ImageDraw.Draw(im)
    d.text((tx, ty - 1), title, font=font, fill=TITLE_COLOR)
    d.text((8, height - 94 - 1), label, font=font, fill=TITLE_COLOR)
    return im.crop((0, 0, width, height))


def craft_top(im, tex, wells, limit, fine=False, rim_only=False):
    """3x3 칸이 제작대 윗면 위에 놓인 것처럼 — 칸 안은 윗면의 주황 칸, 칸 사이와 둘레는 진갈색 # 줄,
    맨 바깥 한 줄은 윗면 가장자리색. 테는 사방 2픽셀로 같게(11-17 "대칭이 안 맞는 곳" — 위 2 · 옆 3 · 아래 잘림이었다).
    아래 테는 보관함 턱(limit) 줄과 겹치므로 rim_only=True 로 턱을 그린 뒤 한 번 더 그린다."""
    grid = [w for w in wells if w[2] == 18]
    x0 = min(w[0] for w in grid) - 2
    y0 = min(w[1] for w in grid) - 2
    x1 = max(w[0] + w[2] for w in grid) + 2
    y1 = max(w[1] + w[3] for w in grid) + 2
    top = tex.block('crafting_table_top')
    tpx = top.load()
    orange = [tpx[x, y] for y in range(16) for x in range(16) if tpx[x, y][0] > 150 and tpx[x, y][1] < 140]
    line = min((tpx[x, y] for y in range(3, 13) for x in range(3, 13)), key=luminance)
    rim = tpx[0, 8]
    rng = random.Random(7)
    px = im.load()
    for y in range(y0, y1):
        for x in range(x0, x1):
            outer = x in (x0, x1 - 1) or y in (y0, y1 - 1)
            inner = x in (x0 + 1, x1 - 2) or y in (y0 + 1, y1 - 2)
            if rim_only and not (outer or inner):
                continue
            if outer and (x in (x0, x1 - 1)) and (y in (y0, y1 - 1)):
                continue                              # 바깥 모서리는 깎는다
            if outer:
                px[x, y] = rim
            elif inner:
                px[x, y] = line
            elif any(wx + 1 <= x < wx + 17 and wy + 1 <= y < wy + 17 for wx, wy, _, _ in grid):
                px[x, y] = rng.choice(orange)       # 칸 자리 = 윗면의 주황 칸(새김 안에서 보인다)
            else:
                px[x, y] = line                     # 칸 사이 = 윗면의 # 줄
    if fine:
        # 테 네 모서리에 못(1픽셀 — 2픽셀 테 안쪽 줄 모서리)
        for nx, ny in ((x0 + 1, y0 + 1), (x1 - 2, y0 + 1), (x0 + 1, y1 - 2), (x1 - 2, y1 - 2)):
            px[nx, ny] = (214, 214, 206, 255)
    return (x0, y0, x1, y1)


def firebox(im, base, tex, spec, wells, fine=False):
    """재료 칸과 연료 칸 사이(바닐라 불꽃 자리)를 그 블록 앞면의 불구멍으로 — 불이 붙으면 게임이 그 위에 불꽃을 그린다."""
    col = sorted((w for w in wells if w[2] == 18 and w[0] < 80), key=lambda w: w[1])
    top, bottom = col[0], col[-1]
    x0, x1 = top[0] - 1, top[0] + top[2] + 1
    y0, y1 = top[1] + top[3], bottom[1]
    mouth = tex.block(spec['mouth'])
    mpx = mouth.load()
    dark = [mpx[x, y] for y in range(16) for x in range(16) if luminance(mpx[x, y]) < 45] or [(20, 20, 20, 255)]
    lintel = rgb(spec['lintel']) if spec.get('lintel') else sorted((mpx[x, 2] for x in range(16)), key=luminance)[-3]
    rng = random.Random(3)
    px = im.load()
    vpx = base.load()
    # 불꽃 맞춤(11-17 사용자 "불 대칭이 칸에 안 맞는 것 같은데") — 게임은 불꽃(14x14)을 x 56 에 그려 칸 가운데보다
    # 1픽셀 왼쪽이다(구멍 안 왼쪽 여백 1 · 오른쪽 3). 불꽃 그림을 1픽셀 오른쪽으로 옮기고(blockface_install.lit_flames),
    # 구멍 안 오른쪽 한 줄을 안벽 그늘로 칠해 구멍 안을 x0+1 ~ x1-3(17칸)으로 — 불꽃 양옆 여백 2 · 2.
    # 빈 불꽃(바닐라 회색 그림)도 같이 1픽셀 오른쪽에서 읽는다
    shade = mix(lintel, (0, 0, 0), 0.45)
    for y in range(y0, y1):
        for x in range(x0, x1):
            c = vpx[x - 1, y]
            if y in (y0, y1 - 1) or x in (x0, x1 - 1):
                px[x, y] = lintel          # 구멍 둘레 돌(위 · 아래 받침 · 양옆)
            elif x == x1 - 2:
                px[x, y] = shade           # 오른쪽 안벽 그늘
            elif draw.neutral(c) and not draw.is_vanilla_panel(c):
                # 바닐라 빈 불꽃(회색 그림) — 어두운 구멍 위에서 보이게 잿빛으로
                px[x, y] = mix((60, 56, 52), (150, 144, 138), (c[0] - 55) / 143)
            else:
                px[x, y] = rng.choice(dark)
    if fine:
        # 아치 — 구멍 위 두 모서리를 둘레 돌로
        for x in (x0 + 1, x1 - 3):
            px[x, y0 + 1] = lintel
        # 쇠창살(용광로) — 빈 불꽃은 피해서
        if spec.get('grille'):
            bar = rgb(spec['grille'])
            for y in range(y0 + 1, y1 - 1):
                for x in range(x0 + 2, x1 - 3):
                    c = vpx[x - 1, y]
                    if (x - x0) % 4 == 3 and not (draw.neutral(c) and not draw.is_vanilla_panel(c)):
                        px[x, y] = bar if (y - y0) % 5 else mix(bar, (255, 255, 255), 0.35)
        # 꺼진 불씨 — 바닥 한 줄에 드문드문
        if spec.get('embers'):
            embers = [(150, 44, 22, 255), (196, 84, 28, 255), (98, 30, 18, 255)]
            for x in range(x0 + 1, x1 - 2):
                if rng.random() < 0.55:
                    px[x, y1 - 2] = rng.choice(embers)
    return (x0, y0, x1, y1)


def carpet(im, tex, wells, width, fine=False):
    """마법 부여대 — 책 · 청금석 칸 밑에 윗면의 붉은 천."""
    left = [w for w in wells if w[0] < 60 and w[2] == 18]
    m = 3   # 사방 같은 여백(11-17 — 왼쪽 5 · 오른쪽은 목록에 붙고 · 아래는 턱에 닿았다)
    x0 = min(w[0] for w in left) - m
    y0 = min(w[1] for w in left) - m
    x1 = max(w[0] + w[2] for w in left) + m
    y1 = max(w[1] + w[3] for w in left) + m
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
    if fine:
        # 윗면처럼 — 안쪽 진홍 테 한 줄 + 네 모서리 다이아(2x2)
        trim = mix(rim, (0, 0, 0), 0.2)
        for x in range(x0 + 2, x1 - 2):
            px[x, y0 + 2] = trim
            px[x, y1 - 3] = trim
        for y in range(y0 + 2, y1 - 2):
            px[x0 + 2, y] = trim
            px[x1 - 3, y] = trim
        gem, gem_hi = tpx[1, 1], tpx[0, 0]
        for gx, gy in ((x0 + 1, y0 + 1), (x1 - 3, y0 + 1), (x0 + 1, y1 - 3), (x1 - 3, y1 - 3)):
            px[gx, gy], px[gx + 1, gy], px[gx, gy + 1], px[gx + 1, gy + 1] = gem_hi, gem, gem, mix(gem, (0, 0, 0), 0.3)
    return (x0, y0, x1, y1)


def beam(im, tex, b, tint, deep, upper, in_well, width, y0=3, y1=16):
    """제목 줄 들보 — 위 작업 구역 맨 위(3~15줄)를 블록 재료로 한 줄. 아래 끝은 그늘, 그 밑 한 줄에 옅은 그림자.
    turn=True 면 텍스처를 눕혀(통나무 결을 가로로) 깐다."""
    t = calmed(tex.block(b['tex']), b.get('calm', 1.0))
    if b.get('turn'):
        t = t.transpose(Image.Transpose.ROTATE_90)
    face = washed(t, tint, b.get('wash', 0.3)).load()
    px = im.load()
    for y in range(y0, y1 + 1):
        for x in range(3, width - 3):
            if (x, y) not in upper or (x, y) in in_well:
                continue
            if y == y1:
                px[x, y] = mix(px[x, y], deep, 0.3)        # 들보 밑 그림자
                continue
            c = face[(x - 3) % 16, (y - y0) % 16]
            if y == y0:
                c = mix(c, (255, 255, 255), 0.25)          # 윗면에 빛
            elif y == y1 - 1:
                c = mix(c, deep, 0.45)                     # 아래 모서리
            px[x, y] = c


def engrave(im, icons, allowed, deep):
    """바닐라 회색 그림(화살표 · 더하기 · 빈 불꽃 · 거품 …)을 표면에 새긴다 — 그림은 어둡게 파이고, 오른쪽 · 아래 가장자리에 빛."""
    px = im.load()
    for p in icons:
        px[p] = mix(px[p], deep, 0.6)
    glow = {(x + dx, y + dy) for (x, y) in icons for dx, dy in ((1, 0), (0, 1), (1, 1))} - icons
    for q in glow & allowed:
        px[q] = mix(px[q], (255, 255, 255), 0.38)


def strip(im, tex, spec, wells, deep, tint):
    """모루 · 대장장이 작업대 — 칸 한 줄 밑에 쇠 작업 판(튀어나온 판: 위 · 왼쪽 빛, 아래 · 오른쪽 그늘)."""
    row = [w for w in wells if w[2] == 18]
    m = min(4, min(w[0] for w in row) - 4)   # 사방 같은 여백 — 창 안쪽(4)에 막히면 다 같이 줄인다
    x0 = min(w[0] for w in row) - m
    y0 = min(w[1] for w in row) - m
    x1 = max(w[0] + w[2] for w in row) + m
    y1 = max(w[1] + w[3] for w in row) + m
    face = washed(tex.block(spec['strip']), tint, spec.get('strip_wash', 0.45)).load()
    px = im.load()
    for y in range(y0, y1):
        for x in range(x0, x1):
            if (x in (x0, x1 - 1)) and (y in (y0, y1 - 1)):
                continue
            c = face[(x - x0) % 16, (y - y0) % 16]
            if x in (x0, x1 - 1) or y in (y0, y1 - 1):
                px[x, y] = deep
            elif x == x0 + 1 or y == y0 + 1:
                px[x, y] = mix(c, (255, 255, 255), 0.4)
            elif x == x1 - 2 or y == y1 - 2:
                px[x, y] = mix(c, deep, 0.45)
            else:
                px[x, y] = c
    return (x0, y0, x1, y1)


def sparkles(im, base, upper, avoid, width, split, count=7):
    """마법 부여대 — 빈 바탕에 작은 반짝임(가운데 흰 점 + 연보라 네 팔)."""
    rng = random.Random(11)
    px = im.load()
    vpx = base.load()
    placed = []
    tries = 0
    while len(placed) < count and tries < 4000:
        tries += 1
        x, y = rng.randrange(8, width - 8), rng.randrange(8, split - 6)
        box = (x - 3, y - 3, x + 4, y + 4)
        if any(not (box[2] <= a[0] or box[0] >= a[2] or box[3] <= a[1] or box[1] >= a[3]) for a in avoid):
            continue
        if any(abs(x - a) + abs(y - b) < 18 for a, b in placed):
            continue
        if not all(draw.is_vanilla_panel(vpx[i, j]) and (i, j) in upper for j in range(y - 3, y + 4) for i in range(x - 3, x + 4)):
            continue
        placed.append((x, y))
        big = rng.random() < 0.5
        px[x, y] = (255, 250, 255, 255)
        for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)):
            px[x + dx, y + dy] = mix(px[x + dx, y + dy], (206, 184, 255), 0.85)
            if big:
                px[x + 2 * dx, y + 2 * dy] = mix(px[x + 2 * dx, y + 2 * dy], (170, 150, 230), 0.5)


def plaque_box(box):
    """글자 범위(반 픽셀 끝)를 감싸는 이름판 (x0, y0, x1, y1) — 바깥 선 1 + 안 여백. 좌우 여백 차이가 가장 작게."""
    tx0, ty0, tx1, ty1 = box
    import math
    best = None
    for left in range(math.floor(tx0) - 2, math.floor(tx0) + 1):
        for right in range(math.ceil(tx1), math.ceil(tx1) + 3):
            gl, gr = tx0 - left, right - tx1
            if gl < 0.6 or gr < 0.6:
                continue
            key = (round(abs(gl - gr), 2), gl + gr)
            if best is None or key < best[0]:
                best = (key, left, right)
    _, left, right = best
    top, bottom = math.floor(ty0) - 1, math.ceil(ty1) + 1
    return left - 1, top - 1, right + 1, bottom + 1


def plaque(im, x0, y0, x1, y1, face, deep):
    """이름판 — 밝은 판에 둘레 선 · 위 · 왼쪽 빛 · 아래 · 오른쪽 그늘. 글자(0x404040)가 무늬 위에서도 또렷하게."""
    px = im.load()
    fpx = face.load()
    for y in range(y0, y1):
        for x in range(x0, x1):
            if (x in (x0, x1 - 1)) and (y in (y0, y1 - 1)):
                continue
            c = fpx[x % 16, y % 16]
            if x in (x0, x1 - 1) or y in (y0, y1 - 1):
                px[x, y] = mix(px[x, y], deep, 0.7)
            elif y == y0 + 1 or (x == x0 + 1 and y < y1 - 2):
                px[x, y] = mix(c, (255, 255, 255), 0.45)   # 여백 위 · 왼쪽 — 빛
            elif y == y1 - 2 or x == x1 - 2:
                px[x, y] = mix(c, deep, 0.22)               # 여백 아래 · 오른쪽 — 그늘
            else:
                px[x, y] = c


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


def compare(tex, font, label_font, lang, keys=('crafting_table', 'furnace', 'enchanting_table'), scale=2,
            styles=('A', 'B', 'C', 'D'), crop=120):
    """안(줄) x 창(칸) 비교 한 장 — 창은 위 100픽셀만(보관함 아래쪽은 안마다 같은 칸 반복이라)."""
    pad, head = 12, 22
    cw, ch = 176 * scale, crop * scale
    out = Image.new('RGBA', (pad + len(keys) * (cw + pad), pad + len(styles) * (ch + head + pad)), (32, 34, 38, 255))
    d = ImageDraw.Draw(out)
    for r, style in enumerate(styles):
        st = STYLES[style]
        y = pad + r * (ch + head + pad)
        d.text((pad, y), st['name'] + ' — ' + st['about'], font=label_font, fill=(240, 240, 240, 255))
        for c, key in enumerate(keys):
            im = render(tex, key, BLOCKS[key], font, lang, style).crop((0, 0, 176, crop))
            im.save(OUT / ('%s_%s.png' % (style, key)))
            out.alpha_composite(im.resize((cw, ch), Image.NEAREST), (pad + c * (cw + pad), y + head))
    return out


def install(tex, font, lang, style, variants=None):
    """게임 화면 확인용 — 고른 안으로 창 9개를 winter_gui 팩에 덮어쓴다(다른 창 · 작은 그림은 그대로).
    되돌리기: git checkout src/main/resources/resourcepacks/winter_gui"""
    target = draw.PACK / 'assets' / 'minecraft' / 'textures' / 'gui' / 'container'
    if style.startswith('D'):
        # 진행 그림(화로 셋 화살표 · 양조 막대 · 거품)은 바닐라 흰색으로 — 잎 팩의 초록이 블록 표면 위에서 따로 놀았다(11-17 게임 화면).
        # 이 그림들은 이 창들에서만 쓴다
        for sprite in draw.PROGRESS_SPRITES:
            Image.open(tex.root / 'gui' / 'sprites' / sprite).save(target.parent / 'sprites' / sprite)
        print('팩에 넣음: 진행 그림 %d개 바닐라 흰색' % len(draw.PROGRESS_SPRITES))
    for key, spec in BLOCKS.items():
        im = render(tex, key, spec, font, lang, style, mock=False, variant=(variants or {}).get(key))
        im.save(target / (key + '.png'))
        print('팩에 넣음:', key, style)


def fire_variants(tex, font, label_font, lang, scale=3):
    """화로 · 훈연기 — 지금(D2) 과 안 A · B · C 를 줄마다(창 전체, 3배)."""
    rows = [('전', '')] + [(v, v) for v in VARIANTS['furnace']]
    pad, head = 12, 22
    cw, ch = 176 * scale, 166 * scale
    out = Image.new('RGBA', (pad + 2 * (cw + pad), pad + len(rows) * (ch + head + pad)), (32, 34, 38, 255))
    d = ImageDraw.Draw(out)
    for r, (name, v) in enumerate(rows):
        y = pad + r * (ch + head + pad)
        for c, key in enumerate(('furnace', 'smoker')):
            x = pad + c * (cw + pad)
            about = VARIANTS[key][v]['about'] + (' ← 정함' if CHOSEN.get(key) == v else '') if v else '다시 짜기 전(D2) — 조약돌 얼룩 · 옆면 줄무늬'
            d.text((x, y), '%s · %s — %s' % (name, BLOCKS[key]['name'], about), font=label_font, fill=(240, 240, 240, 255))
            im = render(tex, key, BLOCKS[key], font, lang, 'D2', variant=v)
            out.alpha_composite(im.resize((cw, ch), Image.NEAREST), (x, y + head))
    return out


def main():
    variants = {}
    if '--variant' in sys.argv:
        # 예: --variant furnace=C,smoker=C
        i = sys.argv.index('--variant')
        variants = dict(pair.split('=') for pair in sys.argv[i + 1].split(','))
        del sys.argv[i:i + 2]
    if '--install' in sys.argv:
        i = sys.argv.index('--install')
        style = sys.argv[i + 1]
        del sys.argv[i:i + 2]
        tex = Tex(sys.argv[1])
        lang = json.loads(pathlib.Path(sys.argv[3]).read_text(encoding='utf-8')) if len(sys.argv) > 3 else {}
        install(tex, ImageFont.truetype(sys.argv[2], 8), lang, style, variants)
        return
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
    big = ImageFont.truetype(sys.argv[2], 16)
    compare(tex, font, big, lang, styles=('D', 'D2'), scale=3, crop=166).save(OUT / 'D_디테일_비교.png')
    compare(tex, font, big, lang, keys=('crafting_table', 'enchanting_table'), styles=('D2',), scale=4, crop=90).save(OUT / 'D_디테일_가까이.png')
    fire_variants(tex, font, big, lang).save(OUT / '화로_훈연기_다시짜기.png')


if __name__ == '__main__':
    main()
