# -*- coding: utf-8 -*-
"""창 꾸미기 — 바닐라 창 그림을 우리 창(LeafUi)과 같은 잎 색으로 다시 칠하고, 그 위에 크리스마스 장식을 얹어 모드 안 리소스팩으로 넣는다.

    python tools/wintergui/draw.py

- 바닐라 그림은 Loom 캐시의 클라이언트 jar 에서, 냄비 창은 Gradle 캐시의 Farmer's Delight jar 에서 바로 읽는다
  (다시 칠한 결과만 넣는다 — 리소스팩이 원래 하는 일).
- 잎 색(10-25 사용자 "다 비슷한 GUI 를 쓰는 거긴 한데 그냥 다 할래" — 상점 · 인벤토리 같은 우리 창과 바닐라 창이 따로 놀았다):
  칸 · 자리(회색 바탕 + 어두운 위 · 왼쪽 선 + 흰 아래 · 오른쪽 선)는 우리 인벤토리 칸과 같은 밝은 칸 + 연두 테두리 + 둥근 모서리,
  나머지 회색(바탕 · 화살표 · 더하기 · 불꽃 자리 …)은 밝기 차이를 살려 진초록 ~ 연두 판 색으로. 색이 있는 것(마법부여 칸 · 지도 ·
  경고 표시 …)은 그대로. 진행 화살표 · 양조 거품이 차오르는 흰색은 초록으로(연두 판 위에서 흰색은 안 보인다).
  칸 위 회색 그림자 그림(투구 · 주괴 …)은 밝아진 칸에 맞춰 연한 초록 회색으로, 마우스를 올린 칸은 흰 빛 대신 초록 빛.
- 겨울 장식(창마다 테두리를 찾아서 같은 장식을 얹는다):
  테두리: 빨강·하양 사탕 지팡이 줄무늬(왼쪽·위는 밝게, 오른쪽·아래는 어둡게 — 바닐라 입체감 그대로), 바깥 선은 진초록.
  바탕: 은은한 눈송이.
  윗변: 눈이 수북이 — 윗선이 한두 픽셀씩 오르내리고 그 아래 흰 눈(아래 가장자리 푸른 그늘). 제목 글자(y 6~) 위까지만.
  오른쪽 위: 호랑가시 잎 둘과 빨간 열매.
  "인벤토리" 글자 오른쪽 빈자리: 늘어진 반짝이 줄에 리본·방울(그 자리가 비어 있는 창만).
  아랫변: 전구 줄 — 늘어진 전선에 빨강·금·초록·파랑 전구, 둘레가 은은하게 빛난다.
- 레시피북 판은 잎 색만(겨울 장식 없음 — 우리 인벤토리 창 옆에 붙는다).
- 인벤토리 그림(container/inventory.png)은 안 넣는다 — 우리 인벤토리 창(InventoryLayout)이 직접 그린다.
- 핫바: 바깥 테두리 한 바퀴만 사탕 줄무늬(눈은 안 덮는다 — 줄무늬가 부스러져 보였다). 창 꾸미기와 따로 떼어
  resourcepacks/winter_hotbar(기본 꺼짐, 11-05 사용자)에 넣는다 — 다시 그릴 때는 hotbar_pack() 만 불러도 된다.
- 처음 판(0.1.19)은 눈·호랑가시·전구만 얹었더니 "GUI 너무 안 꾸민 것 같다, 좀 더 꾸며 줘"(10-07 사용자) → 바탕·테두리까지 바꿨다.
  그때 바탕은 옅은 얼음색이었고, 1.1.0 에 잎 색으로.
- 결과는 src/main/resources/resourcepacks/winter_gui(만들 때마다 assets 를 비우고 새로) — ServerModClient 가 "겨울 창 꾸미기"
  내장 리소스팩(기본 켬)으로 등록한다. 싫은 사람은 리소스팩 목록에서 끈다(바닐라 회색 창으로 돌아간다).
- 미리보기: tools/wintergui/preview_*.png(4배 확대).
"""
import io
import json
import pathlib
import random
import shutil
import zipfile
from collections import deque

from PIL import Image

HERE = pathlib.Path(__file__).resolve().parent
ROOT = HERE.parents[1]
JAR = pathlib.Path.home() / '.gradle' / 'caches' / 'fabric-loom' / '26.2' / 'minecraft-client.jar'
PACK = ROOT / 'src' / 'main' / 'resources' / 'resourcepacks' / 'winter_gui'
HOTBAR_PACK = ROOT / 'src' / 'main' / 'resources' / 'resourcepacks' / 'winter_hotbar'
GUI = 'assets/minecraft/textures/gui/'
FD_GUI = 'assets/farmersdelight/textures/gui/'

# 26.2 리소스팩 형식(클라이언트 jar version.json 의 resource_major)
PACK_FORMAT = 88

VANILLA_OUTLINE = (0, 0, 0, 255)
CLEAR = (0, 0, 0, 0)
VANILLA_PANEL = (198, 198, 198)

# 잎 색 — client/LeafUi 의 C안 색(1.5.0, 11-11 사용자 "C안으로 … 이대로 정해"). 바닐라 그림은 한 장이라 그라데이션 대신
# C안 바탕(짙은 초록 → 노란 갈색)의 가운데 색, 칸은 C안 카드(연한 갈색) + 갈색 테두리. 예전(1.4.x) 연한 잎 색은 git 기록에.
OUTLINE = (47, 74, 34, 255)          # C_OUTLINE
PANEL = (178, 199, 134, 255)         # C_PANEL(0x8FBC6B) ~ C_PANEL_BOTTOM(0xD9D2A4) 가운데
PANEL_LIGHT = (246, 236, 213, 255)   # C_CARD — 칸 바탕
PANEL_SHADE = (140, 172, 104, 255)   # 바탕보다 조금 어둡게
CARD_EDGE = (156, 127, 82, 255)      # C_CARD_EDGE — 칸 테두리
HIGHLIGHT = (232, 236, 204, 255)     # 바닐라 흰 빛 자리
PROGRESS = (82, 162, 60, 255)        # C_BUTTON_HOVER — 진행 화살표 · 거품이 차오르는 색
PROGRESS_SHADE = (59, 133, 41, 255)  # C_BUTTON
HOVER = (255, 244, 214)              # 마우스를 올린 칸의 빛 — 나무 칸 위라 따뜻한 흰색(11-20 전엔 초록 59,133,41)

# 아이템 칸(11-20 사용자 "인벤토리 GUI 시인성" → A안 나무 갈색) — 크림색 칸(PANEL_LIGHT)에선 흰 개수 글씨와 밝은 아이템이
# 묻혔다. client/LeafUi.slotStyle("wood") 와 같은 색: 바탕(위 → 아래) · 테두리 · 안쪽 위왼쪽 그늘 · 아래오른쪽 빛.
SLOT_FILL = (138, 110, 75, 255)
SLOT_FILL_BOTTOM = (123, 97, 66, 255)
SLOT_EDGE = (74, 53, 25, 255)
SLOT_SHADOW = (94, 74, 46, 255)
SLOT_SHINE = (181, 152, 114, 255)

PANEL_FLAKE = (192, 211, 152, 255)

SNOW = (255, 255, 255, 255)
SNOW_SHADE = (222, 234, 247, 255)
SNOW_DEEP = (194, 212, 233, 255)

# 사탕 지팡이 줄무늬 — 밝은 쪽(왼쪽·위)과 어두운 쪽(오른쪽·아래)
STRIPE_LIGHT = ((224, 50, 58, 255), (255, 255, 255, 255))
STRIPE_DARK = ((168, 28, 38, 255), (210, 216, 228, 255))

BULBS = [(236, 52, 52), (252, 198, 56), (62, 192, 86), (74, 146, 246)]
WIRE = (34, 70, 40, 255)

TINSEL = [(26, 100, 46, 255), (50, 146, 68, 255), (36, 124, 56, 255)]
TINSEL_SPARK = (252, 216, 92, 255)
BAUBLES = [(214, 36, 44), (240, 186, 50), (60, 120, 220), (200, 210, 224)]
RIBBON = (214, 34, 42, 255)
RIBBON_KNOT = (146, 18, 26, 255)

# 호랑가시 — 좌우 대칭(아래 assert). o 테두리, L 잎, l 밝은 잎, R 열매, r 열매 빛, d 열매 그늘
HOLLY = [
    '.....oRo.oRo.....',
    '.oo.oRrRoRrRo.oo.',
    'oLLooRRdodRRooLLo',
    'oLlLLoddRddoLLlLo',
    '.oLlLLLoRoLLLlLo.',
    '..oLLlLLoLLlLLo..',
    '...ooLLo.oLLoo...',
    '.....oo...oo.....',
]
HOLLY_COLORS = {
    'o': (18, 64, 30, 255), 'L': (44, 138, 62, 255), 'l': (96, 190, 102, 255),
    'R': (214, 34, 42, 255), 'r': (255, 140, 140, 255), 'd': (140, 18, 26, 255),
}

# 눈송이 5x5(바탕보다 조금 밝게)
FLAKE = [
    '..#..',
    '#.#.#',
    '.###.',
    '#.#.#',
    '..#..',
]

# 반짝이 줄 고리마다 리본(좌우 대칭)
BOW = [
    'RR.RR',
    'RRKRR',
    '.R.R.',
]

# 잎 색으로 다시 칠할 작은 그림(sprites/container/ 아래) — 나머지(마법부여 칸 · 지도 · 꾸러미 · 창작 탭 …)는 바닐라 그대로
SPRITES = [
    'container/slot.png', 'container/horse/chest_slots.png', 'container/crafter/disabled_slot.png',
    'container/furnace/lit_progress.png', 'container/blast_furnace/lit_progress.png', 'container/smoker/lit_progress.png',
    'container/anvil/error.png', 'container/cartography_table/error.png', 'container/grindstone/error.png',
    'container/smithing/error.png', 'container/villager/out_of_stock.png', 'container/villager/trade_arrow.png',
    'container/villager/trade_arrow_out_of_stock.png',
    'container/beacon/button.png', 'container/beacon/button_selected.png', 'container/beacon/button_disabled.png',
    'container/loom/scroller.png', 'container/loom/scroller_disabled.png',
    'container/stonecutter/scroller.png', 'container/stonecutter/scroller_disabled.png',
    'container/villager/scroller.png', 'container/villager/scroller_disabled.png',
    'recipe_book/tab.png', 'recipe_book/tab_selected.png', 'recipe_book/slot_craftable.png',
    'recipe_book/slot_many_craftable.png', 'recipe_book/slot_uncraftable.png', 'recipe_book/slot_many_uncraftable.png',
    'recipe_book/filter_disabled.png', 'recipe_book/filter_disabled_highlighted.png',
]
# 흰색이 차오르는 진행 그림 — 흰색을 초록으로
PROGRESS_SPRITES = [
    'container/furnace/burn_progress.png', 'container/blast_furnace/burn_progress.png', 'container/smoker/burn_progress.png',
    'container/brewing_stand/brew_progress.png', 'container/brewing_stand/bubbles.png',
]
HOVER_SPRITES = ['container/slot_highlight_back.png', 'container/slot_highlight_front.png']
# 제작기 화살표 — 바닐라는 점점이 찍힌 레드스톤 가루 그림(전원 없음 회색 · 있음 빨강)이라 "픽셀 깨진 것마냥" 보였다.
# 다른 창 화살표와 같은 꽉 찬 단색 화살표를 빨강으로(10-25 사용자 "단색이면 좋겠다" · "레드스톤 화살표인 거를 유지" ·
# "빨간색이 안 보인다") — 전원 없음 진한 빨강, 전원 있음 밝은 빨강
ARROW_SPRITES = {
    'container/crafter/unpowered_redstone.png': (150, 36, 40),
    'container/crafter/powered_redstone.png': (236, 52, 52),
}


def is_outline(c):
    return c[3] == 255 and c[:3] in (VANILLA_OUTLINE[:3], OUTLINE[:3])


def is_vanilla_panel(c):
    return c[3] == 255 and c[:3] == VANILLA_PANEL


def panel_rect(im):
    """왼쪽 위에 바닐라 창 테두리(..K / .KW / KWW)가 있으면 (너비, 높이). 없으면 None."""
    px = im.load()
    w, h = im.size
    try:
        corner = (px[0, 0][3] == 0 and px[1, 0][3] == 0 and is_outline(px[2, 0])
                  and is_outline(px[0, 2]) and px[1, 2][:3] == (255, 255, 255))
    except IndexError:
        return None
    if not corner:
        return None
    width = next((x + 1 for x in range(w - 1, 2, -1) if is_outline(px[x, 3])), None)
    height = None
    for y in range(4, h):
        if is_outline(px[3, y]) and (y + 1 >= h or px[3, y + 1][3] == 0):
            height = y + 1
            break
    if not width or not height or width < 60 or height < 60:
        return None
    return width, height


def wave(length, seed, values, run=(4, 10)):
    """길이만큼, 값들 사이를 오가는 덩어리진 물결(같은 값이 run 픽셀씩 이어진다)."""
    rng = random.Random(seed)
    out = []
    while len(out) < length:
        out += [rng.choice(values)] * rng.randint(*run)
    return out[:length]


def mix(a, b, k):
    return tuple(int(a[i] * (1 - k) + b[i] * k) for i in range(3)) + (255,)


# ================================================================== 잎 색
def neutral(c):
    return c[3] > 0 and c[0] == c[1] == c[2]


def tone(v, alpha=255):
    """바닐라 회색 밝기 → 잎 색. 0(검은 선) = 진초록 테두리, 198(바탕) = 연두 판, 255(흰 빛) = 거의 흰색.
    가운데는 조금 어둡게 당겨(1.3 제곱) 화살표 · 더하기가 판 위에서 바닐라만큼 보이게."""
    if v <= 198:
        c = mix(OUTLINE, PANEL, (v / 198) ** 1.3)
    else:
        c = mix(PANEL, HIGHLIGHT, (v - 198) / 57)
    return c[:3] + (alpha,)


FILL_GRAYS = (139, 173)   # 칸 바탕(제작기 칸은 173)
DARK_GRAYS = (55, 56)     # 칸 위 · 왼쪽 선(제작기는 56)


def insets(im, x0, y0, x1, y1):
    """칸 · 자리 — 회색 바탕 덩어리가 어두운 선(위 · 왼쪽)과 흰 선(아래 · 오른쪽)으로 둘린 것.
    (wells, fills, edges): 꽉 찬 네모인 칸은 바깥 네모 (x, y, 너비, 높이)로 — 둥근 칸으로 다시 그린다.
    네모가 아닌 것(양조대처럼 칸끼리 관으로 이어진 것 · 거래 목록)은 바탕 점 · 테두리 점으로 — 색만 칸과 같게.
    화살표 · 더하기처럼 판(198) 위에 그냥 놓인 회색은 안 걸린다."""
    px = im.load()
    seen = set()
    wells, fills, edges = [], set(), set()

    def value(x, y):
        if not (x0 <= x < x1 and y0 <= y < y1):
            return None
        c = px[x, y]
        return c[0] if c[3] == 255 and c[0] == c[1] == c[2] else None

    for y in range(y0, y1):
        for x in range(x0, x1):
            v = value(x, y)
            if (x, y) in seen or v not in FILL_GRAYS:
                continue
            blob = []
            todo = deque([(x, y)])
            seen.add((x, y))
            while todo:
                cx, cy = todo.popleft()
                blob.append((cx, cy))
                for nx, ny in ((cx + 1, cy), (cx - 1, cy), (cx, cy + 1), (cx, cy - 1)):
                    if (nx, ny) not in seen and value(nx, ny) == v:
                        seen.add((nx, ny))
                        todo.append((nx, ny))
            inside = set(blob)
            around = {(nx, ny) for cx, cy in blob for nx, ny in ((cx + 1, cy), (cx - 1, cy), (cx, cy + 1), (cx, cy - 1))
                      if (nx, ny) not in inside}
            ax = min(p[0] for p in blob)
            bx = max(p[0] for p in blob)
            ay = min(p[1] for p in blob)
            by = max(p[1] for p in blob)
            square = len(blob) == (bx - ax + 1) * (by - ay + 1)
            lines = {p for p in around if value(*p) in DARK_GRAYS + (255,)}
            # 회색 한 줄 테두리만 있는 네모(제작기 결과 칸) — 안이 바탕(198)이면 칸으로
            perimeter = {(i, j) for i in range(ax, bx + 1) for j in range(ay, by + 1) if i in (ax, bx) or j in (ay, by)}
            if (inside == perimeter and bx - ax >= 15 and by - ay >= 15
                    and all(value(i, j) == 198 for i in range(ax + 1, bx) for j in range(ay + 1, by))):
                wells.append((ax, ay, bx - ax + 1, by - ay + 1))
                continue
            if len(blob) == 1:
                # 칸 모서리의 회색 한 점(어두운 선과 흰 선이 만나는 곳) — 테두리로
                if len(lines) >= 2:
                    edges |= inside
                continue
            if len(lines) < 0.75 * len(around):
                continue
            top = all(value(i, ay - 1) in DARK_GRAYS for i in range(ax - 1, bx + 1))
            left = all(value(ax - 1, j) in DARK_GRAYS for j in range(ay - 1, by + 1))
            bottom = all(value(i, by + 1) == 255 for i in range(ax, bx + 2))
            right = all(value(bx + 1, j) == 255 for j in range(ay, by + 2))
            if square and top and left and bottom and right:
                wells.append((ax - 1, ay - 1, bx - ax + 3, by - ay + 3))
            else:
                fills |= inside
                edges |= lines

    # 바깥 테두리로 찾는 18x18 칸 — 제작기 칸은 안에 한 겹(밝은 위 · 왼쪽, 어두운 아래 · 오른쪽)이 더 있어 덩어리로는 안 걸린다
    for y in range(y0, y1 - 17):
        for x in range(x0, x1 - 17):
            if (x, y, 18, 18) in wells or value(x, y) not in DARK_GRAYS or value(x + 1, y + 1) in DARK_GRAYS:
                continue
            if (all(value(x + i, y) in DARK_GRAYS and value(x, y + i) in DARK_GRAYS for i in range(17))
                    and all(value(x + i, y + 17) == 255 and value(x + 17, y + i) == 255 for i in range(1, 18))):
                wells.append((x, y, 18, 18))
    return wells, fills, edges


def slot_box(im, x, y, w, h, corner):
    """우리 인벤토리 칸과 같은 모양(LeafUi.slot 반지름 2) — 짙은 갈색 테두리 · 나무 바탕(아래로 조금 어둡게) ·
    안쪽 위왼쪽 그늘 · 아래오른쪽 빛 · 깎은 모서리(corner 색)."""
    px = im.load()
    for j in range(h):
        for i in range(w):
            edge_row = j in (0, h - 1)
            near_row = j in (1, h - 2)
            if edge_row and (i < 2 or i >= w - 2) or near_row and (i < 1 or i >= w - 1):
                px[x + i, y + j] = corner
            elif edge_row or near_row and i in (1, w - 2) or i in (0, w - 1):
                px[x + i, y + j] = SLOT_EDGE
            elif j == 1 or i == 1:
                px[x + i, y + j] = SLOT_SHADOW
            elif j == h - 2 or i == w - 2:
                px[x + i, y + j] = SLOT_SHINE
            else:
                px[x + i, y + j] = mix(SLOT_FILL, SLOT_FILL_BOTTOM, (j - 2) / max(1, h - 5))


def leaf(im, x0, y0, x1, y1, corner=PANEL, white=None):
    """한 구역을 잎 색으로 — 칸 · 자리는 우리 칸 모양, 나머지 회색은 밝기대로. white 를 주면 흰색(255)만 그 색으로."""
    wells, fills, edges = insets(im, x0, y0, x1, y1)
    px = im.load()
    for y in range(y0, y1):
        for x in range(x0, x1):
            c = px[x, y]
            if not neutral(c):
                continue
            if (x, y) in fills:
                px[x, y] = SLOT_FILL
            elif (x, y) in edges:
                px[x, y] = SLOT_EDGE
            elif white and c[0] == 255:
                px[x, y] = white[:3] + (c[3],)
            elif white and c[0] == 104:   # 진행 화살표의 그늘
                px[x, y] = PROGRESS_SHADE[:3] + (c[3],)
            else:
                px[x, y] = tone(c[0], c[3])
    for box in wells:
        slot_box(im, *box, corner)
    return len(wells)


# 석재 절단기 · 베틀 — 갈색 목록 · 단추를 초록으로(마법부여대는 갈색 그대로: 연두 위에서 비용 숫자(밝은 초록)가 안 보인다)
LIST_DARK = {(81, 73, 58): (52, 80, 40), (107, 97, 76): (74, 108, 58), (33, 29, 23): (30, 48, 22)}
CARD = {(160, 145, 114): (195, 213, 170), (224, 202, 159): (244, 248, 236), (84, 76, 59): (120, 150, 96)}
CARD_HOVER = {(182, 136, 174): (176, 220, 150), (250, 185, 239): (225, 245, 210), (101, 76, 97): (78, 154, 55)}
CARD_SELECTED = {(81, 73, 58): (78, 154, 55), (33, 29, 23): (45, 102, 32), (107, 97, 76): (108, 192, 79)}
BROWN = {
    'container/stonecutter.png': LIST_DARK,
    'container/loom.png': LIST_DARK,
    'container/stonecutter/recipe.png': {**LIST_DARK, **CARD},
    'container/stonecutter/recipe_highlighted.png': {**LIST_DARK, **CARD_HOVER},
    'container/stonecutter/recipe_selected.png': CARD_SELECTED,
    'container/loom/pattern.png': {**LIST_DARK, **CARD},
    'container/loom/pattern_highlighted.png': {**LIST_DARK, **CARD_HOVER},
    'container/loom/pattern_selected.png': CARD_SELECTED,
}


def recolor(im, table):
    px = im.load()
    for y in range(im.height):
        for x in range(im.width):
            c = px[x, y]
            if c[3] and c[:3] in table:
                px[x, y] = table[c[:3]] + (c[3],)


def ghost(im):
    """칸 위 그림자 그림(투구 · 주괴 …) — 바닐라는 회색 칸(139)보다 어두운 회색. 나무 칸에서도 같은 만큼 진하게 보이게."""
    px = im.load()
    for y in range(im.height):
        for x in range(im.width):
            c = px[x, y]
            if neutral(c):
                k = max(0.25, min(0.7, (139 - c[0]) / 139))
                px[x, y] = mix(SLOT_FILL, (40, 28, 12), k)[:3] + (c[3],)


def solid_arrow(color):
    """16x16 단색 화살표 — 바닐라 제작대 화살표와 같은 꼴(굵기 3 자루, 한 칸에 한 줄씩 좁아지는 머리), 가운데 줄 7."""
    im = Image.new('RGBA', (16, 16), CLEAR)
    px = im.load()
    for x in range(1, 9):
        for y in range(6, 9):
            px[x, y] = color
    for k in range(7):
        for y in range(1 + k, 14 - k):
            px[9 + k, y] = color
    return im


def hover(im):
    """마우스를 올린 칸의 빛 — 나무 칸 위의 따뜻한 흰색(투명도는 바닐라보다 조금 낮게). 11-20 전엔 초록."""
    px = im.load()
    for y in range(im.height):
        for x in range(im.width):
            c = px[x, y]
            if c[3]:
                px[x, y] = HOVER + (max(18, c[3] * 3 // 4),)


# ================================================================== 겨울 장식
def candy_frame(im, width, height):
    """테두리 안쪽 두 줄(바닐라의 흰 빛·그늘 자리)을 사탕 줄무늬로."""
    px = im.load()
    for y in range(height):
        for x in range(width):
            c = px[x, y]
            if c[3] == 0 or is_outline(c):
                continue
            if not (x <= 2 or y <= 2 or x >= width - 3 or y >= height - 3):
                continue
            light = y <= 2 or (x <= 2 and y < height - 3)
            colors = STRIPE_LIGHT if light else STRIPE_DARK
            px[x, y] = colors[((x + y) // 2) % 2]


def label_free(im, width, height):
    """반짝이 줄을 걸 자리가 비어 있는지 — "인벤토리" 글자 바로 위 두 줄(왼쪽 테두리부터)과,
    글자 오른쪽의 늘어진 줄·방울 자리가 통째로 빈 회색이어야 한다(바닐라 그림에서 본다)."""
    px = im.load()
    top = height - 96
    if top < 20:
        return False
    above = all(is_vanilla_panel(px[x, y]) for y in (top, top + 1) for x in range(3, 62))
    right = all(is_vanilla_panel(px[x, y]) for y in range(top, height - 84) for x in range(62, width - 3))
    return above and right


# 창 그림은 비어 있어도 게임이 그 위에 작은 그림을 따로 그리는 자리 — 눈송이를 안 놓는다(틈으로 비쳐 지저분했다)
# (x, y, 너비, 높이). 제작기 레드스톤 화살표: CrafterScreen 이 화면 가운데 +9, -48 에 16x16.
# 화살표 그림은 ARROW_SPRITES(단색 빨강)
KEEP_CLEAR = {
    'container/crafter.png': [(95, 33, 20, 20)],
}


def snowflakes(im, width, height, seed, garland, clear=()):
    """빈 바탕(7x7 이 통째로 바탕색)에 눈송이를 띄엄띄엄. 제목 줄·글자 줄 · clear 자리는 비운다."""
    px = im.load()
    rng = random.Random(seed)
    for gy in range(18, height - 10, 12):
        for gx in range(6, width - 10, 12):
            x0, y0 = gx + rng.randint(-2, 2), gy + rng.randint(-2, 2)
            if height - 98 <= y0 + 6 and y0 <= height - 84:
                continue
            if x0 < 4 or y0 < 16 or x0 + 7 > width - 4 or y0 + 7 > height - 9:
                continue
            if any(x0 < cx + cw and cx < x0 + 7 and y0 < cy + ch and cy < y0 + 7 for cx, cy, cw, ch in clear):
                continue
            if not all(px[x0 + dx, y0 + dy] == PANEL for dx in range(7) for dy in range(7)):
                continue
            for dy, row in enumerate(FLAKE):
                for dx, ch in enumerate(row):
                    if ch == '#':
                        px[x0 + 1 + dx, y0 + 1 + dy] = PANEL_FLAKE


def snow_top(im, width, seed):
    """윗변에 쌓인 눈. 모서리 둥근 곳(양끝 3픽셀)은 바닐라 그대로 두고 그 안쪽만."""
    px = im.load()
    tops = wave(width, seed, [0, 0, 1])
    depths = wave(width, seed + 1, [4, 4, 5, 5, 5], run=(3, 7))
    for x in range(1, width - 1):
        top = tops[x] if 3 <= x < width - 3 else 0
        depth = depths[x]
        if top == 1:
            px[x, 0] = CLEAR
            px[x, 1] = OUTLINE
        for y in range(top + 1, depth + 1):
            if is_outline(px[x, y]) or px[x, y][3] == 0:
                continue
            px[x, y] = SNOW_DEEP if y == depth else SNOW_SHADE if y == depth - 1 else SNOW
        if px[x, depth + 1] == PANEL:
            px[x, depth + 1] = PANEL_SHADE


def holly(im, width):
    """오른쪽 위 모서리에 호랑가시(테두리 안쪽, 위에서 1픽셀 아래)."""
    px = im.load()
    x0 = width - len(HOLLY[0]) - 3
    for dy, row in enumerate(HOLLY):
        for dx, ch in enumerate(row):
            if ch != '.':
                px[x0 + dx, 1 + dy] = HOLLY_COLORS[ch]


def garland(im, width, height):
    """반짝이 줄 — 왼쪽 테두리에서 오른쪽 테두리까지 이어진다(양 끝을 리본으로 묶음).
    처음엔 글자 오른쪽에서만 시작해서 "중간에서 끊겨 있다"(10-07 사용자) — 이제 글자 위로는 곧게 지나가고,
    글자 오른쪽부터 고리마다 리본, 늘어진 가운데마다 방울."""
    px = im.load()
    y0 = height - 96             # 글자(height - 94 부터) 바로 위 두 줄
    sag = 3
    left, start, end = 3, 62, width - 4
    count = max(2, round((end - start) / 24))
    hooks = [start + round(i * (end - start) / count) for i in range(count + 1)]

    def tinsel(x, y):
        for k in (0, 1):
            color = TINSEL[(x + k) % len(TINSEL)]
            if (x * 7 + k * 3) % 11 == 0:
                color = TINSEL_SPARK
            px[x, y + k] = color

    for x in range(left, start):
        tinsel(x, y0)
    for i in range(count):
        a, b = hooks[i], hooks[i + 1]
        for x in range(a, b + 1):
            t = (x - a) / (b - a)
            tinsel(x, y0 + round(sag * 4 * t * (1 - t)))
        cx = (a + b) // 2
        ball = BAUBLES[i % len(BAUBLES)]
        cap = y0 + sag + 2
        px[cx, cap] = (190, 160, 70, 255)
        for dy in range(3):
            for dx in range(-1, 2):
                c = ball
                if (dx, dy) == (-1, 0):
                    c = tuple(min(255, v + 80) for v in ball)
                elif dx == 1 or dy == 2:
                    c = tuple(int(v * 0.68) for v in ball)
                px[cx + dx, cap + 1 + dy] = c + (255,)
    # 리본 — 양 끝(테두리에 묶은 자리)과 고리마다. 양 끝 리본은 테두리 안쪽에 딱 붙게
    for hx in [left + 2] + hooks[:-1] + [end - 2]:
        for dy, row in enumerate(BOW):
            for dx, ch in enumerate(row):
                if ch != '.':
                    px[hx - 2 + dx, y0 + dy] = RIBBON_KNOT if ch == 'K' else RIBBON


def lights(im, width, height):
    """아랫변 전구 줄. 전선은 전구 사이에서 한 픽셀 늘어지고, 전구는 2x3(아래 한 줄은 테두리에 걸친다), 둘레가 은은히 빛난다."""
    px = im.load()
    wire_y = height - 7
    gap = 9
    bulbs = list(range(7, width - 6, gap))
    for x in range(4, width - 4):
        near = min(abs(x - b) for b in bulbs)
        y = wire_y + (1 if near >= 3 else 0)
        if px[x, y][3] == 255 and not is_outline(px[x, y]):
            px[x, y] = WIRE
    for i, bx in enumerate(bulbs):
        color = BULBS[i % len(BULBS)]
        light = tuple(min(255, c + 80) for c in color) + (255,)
        dark = tuple(int(c * 0.66) for c in color) + (255,)
        # 은은한 빛 — 전구 양옆 바탕에 색을 조금
        for gx, gy in ((bx - 1, wire_y + 2), (bx - 1, wire_y + 3), (bx + 2, wire_y + 2), (bx + 2, wire_y + 3)):
            if px[gx, gy] == PANEL:
                px[gx, gy] = mix(PANEL, color, 0.35)
        px[bx, wire_y + 1] = (70, 70, 70, 255)
        px[bx + 1, wire_y + 1] = (70, 70, 70, 255)
        px[bx, wire_y + 2] = light
        px[bx + 1, wire_y + 2] = color + (255,)
        px[bx, wire_y + 3] = color + (255,)
        px[bx + 1, wire_y + 3] = color + (255,)
        px[bx, wire_y + 4] = color + (255,)
        px[bx + 1, wire_y + 4] = dark


def decorate(im, width, height, seed, winter=True, clear=()):
    """창 하나 — 잎 색으로 칠하고(창 밖에 붙은 조각 그림은 흰색을 진행 초록으로) 겨울 장식을 얹는다. (칸 수, 반짝이 줄)
    clear: 게임이 위에 따로 그림을 그려 눈송이를 놓지 않을 자리(KEEP_CLEAR)."""
    has_garland = winter and label_free(im, width, height)
    slots = leaf(im, 0, 0, width, height)
    if im.width > width:
        leaf(im, width, 0, im.width, im.height, corner=CLEAR, white=PROGRESS)
    if im.height > height:
        leaf(im, 0, height, width, im.height, corner=CLEAR, white=PROGRESS)
    if not winter:
        return slots, False
    candy_frame(im, width, height)
    snowflakes(im, width, height, seed, has_garland, clear)
    snow_top(im, width, seed)
    holly(im, width)
    if has_garland:
        garland(im, width, height)
    lights(im, width, height)
    return slots, has_garland


# ================================================================== 핫바
def hotbar(im):
    """바깥 테두리 두 줄만 한 바퀴 고르게 사탕 줄무늬로(위·왼쪽 밝게, 아래·오른쪽 어둡게 — 창 테두리와 같다).
    칸 사이 칸막이는 바닐라 그대로 — 게임 내내 눈앞이 줄무늬투성이가 안 되게.
    처음엔 테두리 밝기를 따라 밝은 줄·어두운 줄을 섞고 윗변을 눈으로 덮었더니 줄무늬가 군데군데만 남아
    "뭔가 깨져 보인다"(10-07 사용자) → 눈을 빼고 띠 하나로."""
    px = im.load()
    w, h = im.size
    for y in range(h):
        for x in range(w):
            c = px[x, y]
            if c[3] != 255 or is_outline(c):
                continue
            if 3 <= x < w - 3 and 3 <= y < h - 3:
                continue
            light = y <= 2 or (x <= 2 and y < h - 3)
            colors = STRIPE_LIGHT if light else STRIPE_DARK
            px[x, y] = colors[((x + y) // 2) % 2]


def hotbar_pack(jar):
    """겨울 핫바만 든 팩 — 기본 꺼짐(11-05 사용자 "그거만 따로 빼서 기본 미적용"). 창 꾸미기 팩과 따로 켜고 끈다."""
    vanilla = Image.open(io.BytesIO(jar.read(GUI + 'sprites/hud/hotbar.png'))).convert('RGBA')
    im = vanilla.copy()
    hotbar(im)
    # 핫바는 우리 이름표로 — 켬/끔 키(client/WinterHotbar)가 바닐라 그림 대신 이걸 그린다(10-23)
    save(im, HOTBAR_PACK / 'assets' / 'log_servermod' / 'textures' / 'gui' / 'sprites' / 'hud' / 'winter_hotbar.png')
    im.resize((im.width * 4, im.height * 4), Image.NEAREST).save(HERE / 'preview_hotbar.png')

    # 리소스팩 목록 그림 — 핫바 양 끝을 붙인 칸 하나에 같은 줄무늬 + 사탕 지팡이
    tile = Image.new('RGBA', (22, 22), CLEAR)
    tile.paste(vanilla.crop((0, 0, 11, 22)), (0, 0))
    tile.paste(vanilla.crop((vanilla.width - 11, 0, vanilla.width, 22)), (11, 0))
    hotbar(tile)
    tile.alpha_composite(Image.open(RES / 'item' / 'candy_cane.png').convert('RGBA'), (3, 3))
    tile.resize((132, 132), Image.NEAREST).save(HOTBAR_PACK / 'pack.png')

    # 이름 "Log Server 겨울 핫바"는 ServerModClient 가 등록할 때 붙인다
    (HOTBAR_PACK / 'pack.mcmeta').write_text(json.dumps({
        'pack': {
            'description': '사탕 줄무늬 핫바 — 끄면 바닐라',
            'min_format': PACK_FORMAT,
            'max_format': PACK_FORMAT,
        }
    }, ensure_ascii=False, indent=2) + '\n', encoding='utf-8', newline='\n')


# ================================================================== 팩 그림
ICON = 64
RES = ROOT / 'src' / 'main' / 'resources' / 'assets' / 'log_servermod' / 'textures'


def vanilla_frame(w, h):
    """바닐라 창과 같은 모양의 빈 판(검은 선 · 흰 빛 · 회색 그늘 · 회색 바탕) — 창과 똑같이 칠하고 장식하려고."""
    im = Image.new('RGBA', (w, h), CLEAR)
    px = im.load()
    inset = {0: 2, 1: 1, h - 2: 1, h - 1: 2}
    for y in range(h):
        a = inset.get(y, 0)
        for x in range(a, w - a):
            px[x, y] = (VANILLA_PANEL + (255,))
    for y in range(h):
        for x in range(w):
            if px[x, y][3] == 0:
                continue
            edge = any(not (0 <= x + dx < w and 0 <= y + dy < h) or px[x + dx, y + dy][3] == 0
                       for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)))
            if edge:
                px[x, y] = VANILLA_OUTLINE
    for y in range(1, h - 1):
        for x in range(1, w - 1):
            if px[x, y][:3] != VANILLA_PANEL:
                continue
            if x <= 2 or y <= 2:
                px[x, y] = (255, 255, 255, 255)
            elif x >= w - 3 or y >= h - 3:
                px[x, y] = (85, 85, 85, 255)
    return im


def vanilla_slot(im, x, y):
    """바닐라 칸(18x18) — 어두운 위 · 왼쪽 선, 흰 아래 · 오른쪽 선, 회색 바탕."""
    px = im.load()
    for j in range(18):
        for i in range(18):
            if (i == 0 and j < 17) or (j == 0 and i < 17):
                c = 55
            elif i == 17 or j == 17:
                c = 255 if (i, j) not in ((17, 0), (0, 17)) else 139
            else:
                c = 139
            px[x + i, y + j] = (c, c, c, 255)


def pack_icon(jar):
    """리소스팩 목록에 뜨는 그림 — 창 꾸미기를 그대로 줄인 작은 창(우리 칸 넷에 잎 · 사탕 지팡이 · 눈덩이 · 가문비나무 묘목, 줄무늬 · 눈 · 호랑가시 · 전구)."""
    im = vanilla_frame(ICON, ICON)
    left, top = (ICON - 36) // 2, 15
    for i in range(2):
        for j in range(2):
            vanilla_slot(im, left + i * 18, top + j * 18)
    decorate(im, ICON, ICON, seed=7)
    items = [
        Image.open(RES / 'gui' / 'sprites' / 'coins' / 'leaf.png').convert('RGBA'),
        Image.open(RES / 'item' / 'candy_cane.png').convert('RGBA'),
        Image.open(io.BytesIO(jar.read('assets/minecraft/textures/item/snowball.png'))).convert('RGBA'),
        Image.open(io.BytesIO(jar.read('assets/minecraft/textures/block/spruce_sapling.png'))).convert('RGBA'),
    ]
    for k, item in enumerate(items):
        x = left + (k % 2) * 18 + 1 + (16 - item.width) // 2
        y = top + (k // 2) * 18 + 1 + (16 - item.height) // 2
        im.alpha_composite(item, (x, y))
    big = im.resize((ICON * 2, ICON * 2), Image.NEAREST)
    big.save(PACK / 'pack.png')
    big.resize((ICON * 4, ICON * 4), Image.NEAREST).save(HERE / 'preview_pack.png')


def symmetric(rows):
    return all(row == row[::-1] for row in rows)


def fd_jar():
    """gradle.properties 의 farmers_delight_version 과 같은 Farmer's Delight jar(Gradle 캐시)."""
    props = dict(line.split('=', 1) for line in (ROOT / 'gradle.properties').read_text(encoding='utf-8').splitlines()
                 if '=' in line and not line.startswith('#'))
    version = props['farmers_delight_version'].strip()
    cache = pathlib.Path.home() / '.gradle' / 'caches' / 'modules-2' / 'files-2.1' / 'maven.modrinth' / 'farmers-delight-refabricated'
    jars = sorted((cache / version).glob('*/farmers-delight-refabricated-' + version + '.jar'))
    assert jars, "Farmer's Delight jar 가 Gradle 캐시에 없습니다(./gradlew build 먼저): " + str(cache / version)
    return zipfile.ZipFile(jars[0])


def save(im, path):
    path.parent.mkdir(parents=True, exist_ok=True)
    im.save(path)


def preview(im, width, height, name):
    im.crop((0, 0, width, height)).resize((width * 4, height * 4), Image.NEAREST).save(HERE / ('preview_' + name + '.png'))


def main():
    for name, rows in (('호랑가시', HOLLY), ('눈송이', FLAKE), ('리본', BOW)):
        assert symmetric(rows), name + '가 좌우 대칭이 아닙니다'

    jar = zipfile.ZipFile(JAR)
    if (PACK / 'assets').exists():
        shutil.rmtree(PACK / 'assets')
    out_root = PACK / 'assets' / 'minecraft' / 'textures' / 'gui'
    done = []

    # 창 — 인벤토리는 우리 창이 직접 그려서 뺀다
    containers = sorted(n for n in jar.namelist()
                        if n.startswith(GUI + 'container/') and n.endswith('.png') and n.count('/') == 5
                        and not n.endswith('/inventory.png'))
    for i, name in enumerate(containers):
        im = Image.open(io.BytesIO(jar.read(name))).convert('RGBA')
        rect = panel_rect(im)
        if not rect:
            continue
        width, height = rect
        slots, has_garland = decorate(im, width, height, seed=100 + i, clear=KEEP_CLEAR.get(name[len(GUI):], ()))
        recolor(im, BROWN.get(name[len(GUI):], {}))
        save(im, out_root / name[len(GUI):])
        done.append((name[len(GUI):], width, height, slots, has_garland))
        if name.endswith(('generic_54.png', 'furnace.png', 'crafting_table.png', 'villager.png', 'brewing_stand.png')):
            preview(im, width, height, pathlib.Path(name).stem)

    # 레시피북 판 — 잎 색만(바닐라 판이 (1, 1)에서 시작해 테두리 찾기가 안 맞는다 — 그림 전체를 칠한다)
    name = GUI + 'recipe_book.png'
    im = Image.open(io.BytesIO(jar.read(name))).convert('RGBA')
    slots = leaf(im, 0, 0, im.width, im.height)
    save(im, out_root / 'recipe_book.png')
    box = im.getbbox()
    done.append(('recipe_book.png', box[2] - box[0], box[3] - box[1], slots, False))

    # Farmer's Delight 냄비 창 — 바닐라 모양 판(오른쪽에 불꽃 · 진행 화살표 · 레시피북 단추 조각)
    fd = fd_jar()
    name = FD_GUI + 'cooking_pot.png'
    im = Image.open(io.BytesIO(fd.read(name))).convert('RGBA')
    width, height = panel_rect(im)
    slots, has_garland = decorate(im, width, height, seed=99)
    save(im, PACK / name)
    done.append(('farmersdelight:cooking_pot.png', width, height, slots, has_garland))
    preview(im, im.width if width < 200 else width, height, 'cooking_pot')

    # 작은 그림 — mcmeta(9조각 늘이기)가 있으면 같이 넣는다(리소스팩은 그림과 같은 팩의 mcmeta 를 읽는다)
    def sprite(source, path, work):
        im = Image.open(io.BytesIO(source.read(path))).convert('RGBA')
        work(im)
        target = PACK / path
        save(im, target)
        if path + '.mcmeta' in source.namelist():
            target.with_name(target.name + '.mcmeta').write_bytes(source.read(path + '.mcmeta'))

    for path in SPRITES:
        sprite(jar, GUI + 'sprites/' + path, lambda im: leaf(im, 0, 0, im.width, im.height, corner=CLEAR))
    for path in PROGRESS_SPRITES:
        sprite(jar, GUI + 'sprites/' + path, lambda im: leaf(im, 0, 0, im.width, im.height, corner=CLEAR, white=PROGRESS))
    for path in HOVER_SPRITES:
        sprite(jar, GUI + 'sprites/' + path, hover)
    for path, color in ARROW_SPRITES.items():
        save(solid_arrow(color + (255,)), PACK / (GUI + 'sprites/' + path))
    browns = [path for path in BROWN if path.count('/') == 2]
    for path in browns:
        sprite(jar, GUI + 'sprites/' + path, lambda im, table=BROWN[path]: recolor(im, table))
    ghosts = sorted(n for n in jar.namelist() if n.startswith(GUI + 'sprites/container/slot/') and n.endswith('.png'))
    for path in ghosts:
        sprite(jar, path, ghost)
    sprite(fd, FD_GUI + 'sprites/container/slot/bowl.png', ghost)
    sprites = len(SPRITES) + len(PROGRESS_SPRITES) + len(HOVER_SPRITES) + len(ARROW_SPRITES) + len(browns) + len(ghosts) + 1

    hotbar_pack(jar)

    pack_icon(jar)
    # 리소스팩 목록의 설명 — 짧게(10-25 사용자 "그냥 간단하게 '전용 창 리소스팩'"). 두 줄까지만 보이고 끝에 게임이 " (내장)"을 붙인다.
    # 이름 "겨울 창 꾸미기"는 ServerModClient 가 등록할 때 붙인다. 끄면 바닐라 회색 창으로 돌아간다
    (PACK / 'pack.mcmeta').write_text(json.dumps({
        'pack': {
            'description': '전용 창 리소스팩',
            'min_format': PACK_FORMAT,
            'max_format': PACK_FORMAT,
        }
    }, ensure_ascii=False, indent=2) + '\n', encoding='utf-8', newline='\n')

    for name, w, h, slots, g in done:
        print('%-40s %dx%d  칸 %d%s' % (name, w, h, slots, '  반짝이 줄' if g else ''))
    print('창 %d개 + 작은 그림 %d개 → %s · 핫바 → %s' % (len(done), sprites, PACK, HOTBAR_PACK))

    # 작업대 창 아홉 개는 블록 면 디자인(D2, 1.6.0) — 위에서 잎색으로 다시 그려졌으니 반드시 다시 넣을 것:
    #   python tools/wintergui/blockface_install.py
    print('※ 작업대 창 9개가 잎색으로 돌아갔습니다 — python tools/wintergui/blockface_install.py 를 돌리세요')


if __name__ == '__main__':
    main()
