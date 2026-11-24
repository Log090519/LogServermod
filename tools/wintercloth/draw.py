# -*- coding: utf-8 -*-
"""시즌패스 겨울 옷 10종(1.7.0, 11-24 사용자 "이번에 추가할거 10개만") — 갑옷 겹 그림 · 아이콘 · 미리보기.

    python tools/wintercloth/draw.py            # tools/wintercloth/out/ 에 그림 · preview.png
    python tools/wintercloth/draw.py --install  # 모드 자원(assets/log_servermod)에 넣기

장식품 칸(몸통 · 다리 · 발)에 넣으면 갑옷 대신 보이는 "갑옷 모양" 장식품이다. 갑옷 그림(64x32)은 바닐라와 같은 칸 배치:
  다리 (0,16)  4x12x4  — 신발이 쓴다(아래쪽만 칠함). 왼다리는 같은 칸을 좌우로 뒤집어 쓴다
  몸통 (16,16) 8x12x4  — 윗옷 · 바지(허리만)
  팔   (40,16) 4x12x4  — 윗옷 소매. 왼팔은 뒤집어 쓴다
  윗옷 · 신발은 humanoid 겹(바깥, 조금 큼), 바지는 humanoid_leggings 겹(안쪽).
상자 칸 하나의 면: 위 (u+d, v) · 아래 (u+d+w, v) · 바깥 옆 (u, v+d) · 앞 (u+d, v+d) · 안쪽 옆 (u+d+w, v+d) · 뒤 (u+2d+w, v+d).
몸통의 "바깥 옆"은 오른쪽 옆구리, "안쪽 옆"은 왼쪽 옆구리다.

세트: 산타(코트 · 바지 · 부츠, 산타 모자와), 니트(방울 털모자와), 서리 조끼 · 스케이트(눈꽃 왕관 · 얼음 날개와),
사탕 레깅스(사탕 지팡이와), 순록 부츠(루돌프 머리띠 · 순록 발굽 발자국과), 방울 털부츠(눈 장화 자국과), 스키 바지.
"""
import json
import pathlib
import shutil
import sys

from PIL import Image

HERE = pathlib.Path(__file__).resolve().parent
ROOT = HERE.parents[1]
OUT = HERE / 'out'
ASSETS = ROOT / 'src/main/resources/assets/log_servermod'
NS = 'log_servermod'


def c(hexs, a=255):
    hexs = hexs.lstrip('#')
    return (int(hexs[0:2], 16), int(hexs[2:4], 16), int(hexs[4:6], 16), a)


def shade(col, k):
    return tuple(max(0, min(255, int(v * k))) for v in col[:3]) + (col[3],)


# =========================
# 갑옷 그림 — 상자 면 칠하기
# =========================

BOX = {
    'leg': (0, 16, 4, 12, 4),
    'body': (16, 16, 8, 12, 4),
    'arm': (40, 16, 4, 12, 4),
}


def faces(part):
    u, v, w, h, d = BOX[part]
    return {
        'top': (u + d, v, w, d),
        'bottom': (u + d + w, v, w, d),
        'out': (u, v + d, d, h),
        'front': (u + d, v + d, w, h),
        'in': (u + d + w, v + d, d, h),
        'back': (u + 2 * d + w, v + d, w, h),
    }


SIDES = ('out', 'front', 'in', 'back')


class Sheet:
    def __init__(self):
        self.im = Image.new('RGBA', (64, 32), (0, 0, 0, 0))
        self.px = self.im.load()

    def put(self, part, face, x, y, col):
        fu, fv, fw, fh = faces(part)[face]
        if 0 <= x < fw and 0 <= y < fh and col is not None:
            self.px[fu + x, fv + y] = col

    def paint(self, part, face, fn):
        """fn(x, y, w, h) → 색(또는 None) — 면 안의 칸마다."""
        fu, fv, fw, fh = faces(part)[face]
        for y in range(fh):
            for x in range(fw):
                col = fn(x, y, fw, fh)
                if col is not None:
                    self.px[fu + x, fv + y] = col

    def around(self, part, fn, faces_=SIDES):
        """옆면 넷을 한 바퀴로 이어 칠한다 — fn(i, y, n, h, face): i 는 앞면 왼쪽 끝부터 둘레를 따라 센 자리."""
        u, v, w, h, d = BOX[part]
        widths = {'out': d, 'front': w, 'in': d, 'back': w}
        start = {'front': 0, 'in': w, 'back': w + d, 'out': w + d + w}
        n = 2 * (w + d)
        for face in faces_:
            for y in range(h):
                for x in range(widths[face]):
                    col = fn((start[face] + x) % n, y, n, h, face)
                    if col is not None:
                        self.put(part, face, x, y, col)


def knit(col, x, y):
    """니트 결 — 세로 V 무늬처럼 한 칸 건너 살짝 어둡게."""
    return shade(col, 0.9) if (x + (y // 2)) % 2 == 0 else col


def edge(col, x, w, k=0.82):
    return shade(col, k) if x == 0 or x == w - 1 else col


# ---- 색 ----
RED = c('c8282c')
RED_D = c('9c1c22')
RED_L = c('e04848')
FUR = c('f4f4ee')
FUR_D = c('d4d6d6')
BLACK = c('242226')
BLACK_L = c('3e3c44')
GOLD = c('f0c43c')
GOLD_D = c('b48c1e')
GREEN = c('2e7840')
GREEN_D = c('225c30')
WHITE = c('f0f0eb')
ICE = c('96c8eb')
ICE_D = c('6496c8')
ICE_E = c('466eaa')
SPARK = c('ffffff')
NAVY = c('283460')
NAVY_D = c('1c2446')
NAVY_L = c('46548a')
GRAY = c('a0a4ac')
TAN = c('c8a06e')
TAN_D = c('a07c50')
CREAM = c('f2ead6')
POM = c('8fb0ff')
POM_D = c('6c8ce0')
CREAM_D = c('d8ccb0')
BROWN = c('7a5032')
BROWN_D = c('583a24')
HOOF = c('32241c')
SKATE = c('f0f0ee')
SKATE_D = c('cdd0d4')
LACE = c('9096a0')
BLADE = c('c4ccd6')
BLADE_L = c('eef2f6')


# =========================
# 윗옷 (humanoid 겹 — 몸통 · 팔)
# =========================

def santa_coat():
    s = Sheet()

    def body(i, y, n, h, face):
        if y >= 10:                              # 흰 털 밑단
            return FUR_D if y == 11 else FUR
        if y in (7, 8):                          # 검은 허리띠
            if face == 'front' and 3 <= i <= 4:  # 금 버클
                return GOLD if y == 7 else GOLD_D
            if face == 'front' and i in (2, 5):
                return GOLD_D
            return BLACK if y == 8 else BLACK_L
        if face == 'front' and 3 <= i <= 4:      # 앞섶 흰 털
            return FUR if i == 3 else FUR_D
        if face == 'front' and y == 0 and i not in (3, 4):
            return FUR                           # 깃
        return RED_D if (face in ('out', 'in')) else (RED_L if y == 1 and face == 'front' else RED)

    s.around('body', body)
    s.paint('body', 'top', lambda x, y, w, h: FUR if y == 0 or (3 <= x <= 4) else RED)
    s.paint('body', 'bottom', lambda x, y, w, h: RED_D)

    def arm(i, y, n, h, face):
        if y >= 10:                              # 소매 끝 털
            return FUR_D if y == 11 else FUR
        return RED_D if face == 'in' else (RED_L if y == 0 else RED)

    s.around('arm', arm)
    s.paint('arm', 'top', lambda x, y, w, h: RED_L)
    s.paint('arm', 'bottom', lambda x, y, w, h: FUR_D)
    return s


def christmas_sweater():
    s = Sheet()
    snow = {(1, 3), (0, 4), (1, 4), (2, 4), (1, 5)}   # 작은 눈꽃(가로 2칸마다 되풀이)

    def body(i, y, n, h, face):
        if y >= 10:                              # 밑단 빨강 · 흰 지그재그
            return RED if (i + y) % 2 == 0 else WHITE
        if 2 <= y <= 6:                          # 가슴 빨간 띠에 흰 눈꽃
            if y in (2, 6):
                return WHITE if i % 2 == 0 else RED
            if ((i % 4), y) in {(1, 3), (0, 4), (1, 4), (2, 4), (1, 5)}:
                return WHITE
            return RED
        if y == 0 and face == 'front':          # 목둘레
            return GREEN_D
        return knit(GREEN, i, y)

    s.around('body', body)
    s.paint('body', 'top', lambda x, y, w, h: GREEN_D if y == 0 else knit(GREEN, x, y))
    s.paint('body', 'bottom', lambda x, y, w, h: RED)

    def arm(i, y, n, h, face):
        if y >= 10:
            return RED if (i + y) % 2 == 0 else WHITE
        if y in (3, 4):                          # 소매 빨간 줄
            return RED if y == 3 else WHITE
        return knit(GREEN, i, y)

    s.around('arm', arm)
    s.paint('arm', 'top', lambda x, y, w, h: knit(GREEN, x, y))
    s.paint('arm', 'bottom', lambda x, y, w, h: RED)
    return s


def frost_vest():
    """소매 없는 조끼 — 팔은 비워 둬서 내 팔(스킨)이 그대로 보인다."""
    s = Sheet()
    crystal = {(2, 3), (1, 4), (2, 4), (3, 4), (2, 5), (6, 7), (5, 8), (6, 8), (7, 8), (6, 9)}

    def body(i, y, n, h, face):
        if y == 0:                               # 흰 털 깃
            return FUR if face in ('front', 'back') else FUR_D
        if y == 11:                              # 짙은 파랑 밑단
            return ICE_E
        if face == 'front' and i in (3, 4):      # 앞섶
            return ICE_E if i == 3 else ICE_D
        if face == 'front' and (i, y) in crystal:
            return SPARK if (i + y) % 3 == 0 else WHITE
        if face == 'back' and ((i - 8 + 12) % 8, y) in {(3, 4), (2, 5), (3, 5), (4, 5), (3, 6), (3, 8), (4, 8)}:
            return WHITE
        if face in ('out', 'in'):
            return ICE_D
        return SPARK if (i * 7 + y * 3) % 23 == 0 else ICE

    s.around('body', body)
    s.paint('body', 'top', lambda x, y, w, h: FUR if y <= 1 else ICE)
    s.paint('body', 'bottom', lambda x, y, w, h: ICE_E)
    return s


# =========================
# 바지 (humanoid_leggings 겹 — 몸통 허리 · 다리)
# =========================

def legs_and_waist(s, leg_fn, waist_fn):
    s.around('leg', leg_fn)
    s.paint('leg', 'top', lambda x, y, w, h: leg_fn(x, 0, 16, 12, 'front'))
    s.paint('leg', 'bottom', lambda x, y, w, h: None)
    # 허리 — 몸통 아래 다섯 줄만
    s.around('body', lambda i, y, n, h, face: waist_fn(i, y, n, h, face) if y >= 7 else None)
    s.paint('body', 'bottom', lambda x, y, w, h: waist_fn(x, 11, 8, 12, 'front'))


def santa_pants():
    s = Sheet()
    legs_and_waist(s,
                   lambda i, y, n, h, face: (FUR_D if y == 11 else FUR) if y >= 9
                   else (RED_D if face in ('in', 'back') else (RED_L if y == 0 else RED)),
                   lambda i, y, n, h, face: RED_D if y == 7 else RED)
    return s


def candy_leggings():
    s = Sheet()

    def leg(i, y, n, h, face):
        return RED if ((i + y) // 2) % 2 == 0 else WHITE

    legs_and_waist(s, leg, lambda i, y, n, h, face: WHITE if y in (7, 8) else leg(i, y, n, h, face))
    return s


def ski_pants():
    s = Sheet()

    def leg(i, y, n, h, face):
        if face == 'out' and i % 4 in (1, 2):    # 바깥 옆 흰 줄
            return WHITE
        if face == 'front' and 4 <= y <= 6:      # 무릎 덧댐
            return NAVY_L if y != 6 else shade(NAVY_L, 0.85)
        if y == 11:
            return NAVY_D
        return NAVY_D if face in ('in', 'back') and y % 3 == 0 else NAVY

    legs_and_waist(s, leg, lambda i, y, n, h, face: GRAY if y == 7 else (NAVY_D if face == 'front' and i == 3 else NAVY))
    return s


# =========================
# 신발 (humanoid 겹 — 다리 아래쪽만)
# =========================

def boots(rows, fn, sole):
    """아래에서 rows 줄만 칠한다. fn(i, k, n, face): k 는 신발 꼭대기부터 0."""
    s = Sheet()
    top = 12 - rows
    s.around('leg', lambda i, y, n, h, face: fn(i, y - top, n, face) if y >= top else None)
    s.paint('leg', 'bottom', lambda x, y, w, h: sole)
    return s


def santa_boots():
    def fn(i, k, n, face):
        if k <= 1:
            return FUR if k == 0 else FUR_D
        if k == 5:
            return c('141416')
        return BLACK_L if face == 'front' and k == 2 else BLACK
    return boots(6, fn, c('141416'))


def pompom_boots():
    def fn(i, k, n, face):
        if k <= 1:                               # 흰 털 테두리
            if face == 'front' and i in (1, 2):   # 앞 방울 — 방울 털모자와 같은 하늘색
                return POM if k == 0 else POM_D
            return CREAM if k == 0 else CREAM_D
        if k == 6:
            return TAN_D
        return knit(TAN, i, k)
    return boots(7, fn, TAN_D)


def reindeer_boots():
    def fn(i, k, n, face):
        if k <= 1:
            return CREAM if k == 0 else CREAM_D
        if face == 'front' and k >= 5:           # 발굽 앞코 — 가운데 갈라짐
            return BROWN_D if i in (1, 2) and k == 5 else HOOF
        if k == 6:
            return HOOF
        return BROWN_D if face in ('in', 'back') and k % 2 == 0 else BROWN
    return boots(7, fn, HOOF)


def ice_skates():
    def fn(i, k, n, face):
        if k == 6:                               # 은빛 날
            return BLADE_L if face in ('out', 'in') else BLADE
        if face == 'front' and 1 <= k <= 4:      # 끈 엇갈림
            return LACE if (i + k) % 2 == 0 and i in (1, 2) else SKATE
        if k == 0:
            return SKATE_D
        return SKATE_D if face in ('in', 'back') else SKATE
    return boots(7, fn, BLADE)


# =========================
# 아이콘 (16x16) — 모양은 글자 그림, 색은 아이템마다
# =========================

TOP_SHAPE = [
    "................",
    "....##....##....",
    "...####..####...",
    "..############..",
    ".##############.",
    "###.########.###",
    "###.########.###",
    "###.########.###",
    "....########....",
    "....########....",
    "....########....",
    "....########....",
    "....########....",
    "....########....",
    "................",
    "................",
]

VEST_SHAPE = [
    "................",
    "....##....##....",
    "...###....###...",
    "...####..####...",
    "...##########...",
    "...##########...",
    "...##########...",
    "...##########...",
    "...##########...",
    "...##########...",
    "...##########...",
    "...##########...",
    "...##########...",
    "...##########...",
    "................",
    "................",
]

PANTS_SHAPE = [
    "................",
    "...##########...",
    "...##########...",
    "...##########...",
    "...####..####...",
    "...####..####...",
    "...####..####...",
    "...####..####...",
    "...####..####...",
    "...####..####...",
    "...####..####...",
    "...####..####...",
    "...####..####...",
    "...####..####...",
    "................",
    "................",
]

BOOT_SHAPE = [
    "................",
    "................",
    ".####....####...",
    ".####....####...",
    ".####....####...",
    ".####....####...",
    ".####....####...",
    ".####....####...",
    ".####....####...",
    ".######..######.",
    ".######..######.",
    ".######..######.",
    "................",
    "................",
    "................",
    "................",
]


def icon(shape, fn):
    """fn(x, y, top, bottom) → 색. 모양 테두리는 한 단계 어둡게."""
    im = Image.new('RGBA', (16, 16), (0, 0, 0, 0))
    px = im.load()
    cells = {(x, y) for y, row in enumerate(shape) for x, ch in enumerate(row) if ch == '#'}
    ys = [y for _, y in cells]
    for (x, y) in cells:
        col = fn(x, y, min(ys), max(ys))
        outline = any((x + dx, y + dy) not in cells for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)))
        px[x, y] = shade(col, 0.8) if outline else col
    return im


def icon_santa_coat(x, y, t, b):
    if y >= b - 1 or (y >= 5 and y <= 7 and x in (0, 1, 2, 13, 14, 15) and y == 7):
        return FUR
    if y == 9 or y == 10:
        return GOLD if x in (7, 8) else BLACK
    if x in (7, 8) and y >= 3:
        return FUR
    return RED_L if y <= 3 else RED


def icon_sweater(x, y, t, b):
    if y >= b - 1:
        return RED if x % 2 == 0 else WHITE
    if 5 <= y <= 7 and 4 <= x <= 11:
        return WHITE if (x + y) % 2 == 0 else RED
    return GREEN if (x + y) % 3 else GREEN_D


def icon_vest(x, y, t, b):
    if y <= 2:
        return FUR
    if x in (7, 8):
        return ICE_E
    if (x, y) in {(5, 6), (4, 7), (5, 7), (6, 7), (5, 8), (10, 9), (9, 10), (10, 10), (11, 10), (10, 11)}:
        return WHITE
    return ICE


def icon_santa_pants(x, y, t, b):
    if y >= b - 1:
        return FUR
    return RED_D if y <= 2 else RED


def icon_candy(x, y, t, b):
    if y <= 2:
        return WHITE
    return RED if ((x + y) // 2) % 2 == 0 else WHITE


def icon_ski(x, y, t, b):
    if y <= 1:
        return GRAY
    if x in (3, 12) and y >= 3:
        return WHITE
    if 7 <= y <= 9:
        return NAVY_L
    return NAVY


def icon_santa_boots(x, y, t, b):
    return FUR if y <= t + 1 else (c('141416') if y == b else BLACK)


def icon_pompom(x, y, t, b):
    if y <= t + 1:
        return POM if x in (2, 3, 10, 11) else CREAM
    return TAN_D if y == b else TAN


def icon_reindeer(x, y, t, b):
    if y <= t + 1:
        return CREAM
    if y >= b - 1 and (x in (5, 6) or x in (13, 14)):
        return HOOF
    return BROWN


def icon_skate(x, y, t, b):
    if y == b:
        return BLADE_L
    if y in (4, 6, 8) and x in (2, 3, 10, 11) and (x + y) % 2 == 0:
        return LACE
    return SKATE


# =========================
# 목록
# =========================

# id, 이름, 부위, 겹, 그림, 아이콘(모양, 색)
CLOTHES = [
    ('santa_coat', '산타 코트', 'chest', 'humanoid', santa_coat, TOP_SHAPE, icon_santa_coat),
    ('christmas_sweater', '크리스마스 니트', 'chest', 'humanoid', christmas_sweater, TOP_SHAPE, icon_sweater),
    ('frost_vest', '서리 조끼', 'chest', 'humanoid', frost_vest, VEST_SHAPE, icon_vest),
    ('santa_pants', '산타 바지', 'legs', 'humanoid_leggings', santa_pants, PANTS_SHAPE, icon_santa_pants),
    ('candy_leggings', '사탕 줄무늬 레깅스', 'legs', 'humanoid_leggings', candy_leggings, PANTS_SHAPE, icon_candy),
    ('ski_pants', '스키 바지', 'legs', 'humanoid_leggings', ski_pants, PANTS_SHAPE, icon_ski),
    ('santa_boots', '산타 부츠', 'feet', 'humanoid', santa_boots, BOOT_SHAPE, icon_santa_boots),
    ('pompom_boots', '방울 털부츠', 'feet', 'humanoid', pompom_boots, BOOT_SHAPE, icon_pompom),
    ('reindeer_boots', '순록 부츠', 'feet', 'humanoid', reindeer_boots, BOOT_SHAPE, icon_reindeer),
    ('ice_skates', '스케이트', 'feet', 'humanoid', ice_skates, BOOT_SHAPE, icon_skate),
]


def flat_front(sheets):
    """미리보기 — 바닐라 사람 모양 앞 · 뒤를 펼쳐 겹을 차례로 얹는다(다리 겹 → 신발 → 윗옷)."""
    out = Image.new('RGBA', (34, 34), (0, 0, 0, 0))
    for back in (False, True):
        ox = 17 if back else 0
        for s in sheets:
            f = 'back' if back else 'front'
            parts = [('body', 4, 2), ('arm', 0, 2), ('arm', 12, 2), ('leg', 4, 14), ('leg', 8, 14)]
            for part, x0, y0 in parts:
                fu, fv, fw, fh = faces(part)[f]
                region = s.im.crop((fu, fv, fu + fw, fv + fh))
                if (part, x0) in (('arm', 12), ('leg', 8)):
                    region = region.transpose(Image.FLIP_LEFT_RIGHT)
                out.alpha_composite(region, (ox + x0, y0))
    return out


def main():
    OUT.mkdir(exist_ok=True)
    tiles = []
    for cid, name, part, layer, draw, shape, icon_fn in CLOTHES:
        sheet = draw()
        sheet.im.save(OUT / f'{cid}.png')
        ic = icon(shape, icon_fn)
        ic.save(OUT / f'{cid}_icon.png')
        tiles.append((cid, sheet, ic))

    # 미리보기: 아이콘 · 펼친 앞뒤 · 갑옷 그림
    scale = 8
    tile_w = 16 * scale + 34 * scale + 64 * scale // 2 + 40
    out = Image.new('RGBA', (tile_w, len(tiles) * (34 * scale + 10)), (200, 214, 230, 255))
    for row, (cid, sheet, ic) in enumerate(tiles):
        y = row * (34 * scale + 10)
        out.alpha_composite(ic.resize((16 * scale, 16 * scale), Image.NEAREST), (0, y))
        skin = Image.new('RGBA', (34, 34), (0, 0, 0, 0))
        out.alpha_composite(flat_front([sheet]).resize((34 * scale, 34 * scale), Image.NEAREST), (16 * scale + 20, y))
        out.alpha_composite(sheet.im.resize((64 * scale // 2, 32 * scale // 2), Image.NEAREST),
                            (16 * scale + 34 * scale + 40, y))
    out.save(HERE / 'preview.png')
    print('그림', len(tiles), '벌 · 미리보기', HERE / 'preview.png')

    if '--install' in sys.argv:
        for cid, name, part, layer, *_ in CLOTHES:
            dst = ASSETS / f'textures/entity/equipment/{layer}'
            dst.mkdir(parents=True, exist_ok=True)
            shutil.copy(OUT / f'{cid}.png', dst / f'{cid}.png')
            shutil.copy(OUT / f'{cid}_icon.png', ASSETS / f'textures/item/{cid}.png')
            (ASSETS / 'equipment').mkdir(exist_ok=True)
            (ASSETS / f'equipment/{cid}.json').write_text(json.dumps(
                {'layers': {layer: [{'texture': f'{NS}:{cid}'}]}}, indent=2) + '\n')
            (ASSETS / f'models/item/{cid}.json').write_text(json.dumps(
                {'parent': 'minecraft:item/generated', 'textures': {'layer0': f'{NS}:item/{cid}'}}, indent=2) + '\n')
            (ASSETS / f'items/{cid}.json').write_text(json.dumps(
                {'model': {'type': 'minecraft:model', 'model': f'{NS}:item/{cid}'}}, indent=2) + '\n')
        print('모드 자원에 넣음')


if __name__ == '__main__':
    main()
