# -*- coding: utf-8 -*-
"""시즌패스 손에 드는 것 — 사탕 지팡이 · 눈꽃 바람개비 · 눈사람 지팡이, 그리고 눈사람 모형.

    cd tools/held
    python draw.py       # textures/, preview_held.png, preview_spin.gif
    python install.py    # src/main/resources 로 복사 + 모델 생성

사탕 지팡이와 눈사람 지팡이는 손에 들면 두께 2 짜리 입체가 된다(install.py 가 그림의 픽셀을 그대로
블록 모델로 쌓는다). 그래서 굵기 2 픽셀로 그린 사탕 지팡이는 손에서 진짜 막대처럼 보인다.
눈꽃 바람개비는 상점 바람개비와 모양부터 다르게 — 날개 넷이 아니라 가지 여섯 달린 눈꽃이
32 × 32 로 돈다(상점 것은 16 × 16).
"""
import math
import pathlib
from collections import Counter

from PIL import Image, ImageDraw

HERE = pathlib.Path(__file__).resolve().parent
TEX = HERE / 'textures'
TEX.mkdir(exist_ok=True)


def rgba(rgb, a=255):
    return tuple(rgb) + (a,)


# =========================
# 사탕 지팡이 (16 × 16)
#
# 곧은 쪽 끝을 쥐고, 위에서 휘어 넘어간 갈고리 끝으로 도끼처럼 내려찍는다(10-11 사용자: "도끼는 날카로운 곳으로 찍잖아,
# 그거처럼 사탕 휜 부분 끝으로 때린다"). 10-05 의 "뒤집어서 뾰족한 부분으로 공격"을 갈고리를 쥐고 곧은 끝으로 찌르는 것으로
# 잘못 알아들어 거꾸로 그렸었다(갈고리가 왼쪽 아래 손, 곧은 끝이 오른쪽 위).
# 그래서 바닐라 괭이·도끼처럼 손잡이가 왼쪽 아래, 갈고리가 오른쪽 위에서 왼쪽으로 넘어가 끝이 아래를 향한다(괭이 날·도끼날
# 자리 — 손에 들면 그쪽이 앞이다). 예전 그림을 대각선(x↔y)으로 뒤집은 모양 그대로라 굵기·줄무늬·그늘이 다 같다.
# 모양(CANE)은 손으로 찍었다 — 계산으로 그린 곡선은 갈고리가 군데군데 1 픽셀로 가늘어졌다.
# 줄무늬는 갈고리 끝에서 모양을 따라 잰 거리로 빨강·하양을 번갈아 칠한다. 굵기 2 의 두 픽셀이
# 거리가 조금씩 달라 줄이 비스듬히 끊겨 꽈배기처럼 보인다. 오른쪽·아래가 빈 픽셀은 한 단계 어둡게.
# =========================

CANE = [
    "..........##....",
    ".........####...",
    ".........#..##..",
    ".............##.",
    ".............##.",
    "............##..",
    "...........##...",
    "..........##....",
    ".........##.....",
    "........##......",
    ".......##.......",
    "......##........",
    ".....##.........",
    "....##..........",
    "...##...........",
    "..##............",
]

CANE_RED = (214, 38, 48)
CANE_RED_DARK = (160, 22, 34)
CANE_WHITE = (250, 250, 248)
CANE_WHITE_DARK = (206, 212, 224)

STRIPE = 2.0          # 줄 하나 길이(픽셀)


def draw_cane():
    import heapq
    cells = {(x, y) for y, row in enumerate(CANE) for x, ch in enumerate(row) if ch == '#'}
    start = (9, 1)        # 갈고리 끝 — 줄무늬를 여기서부터 잰다
    dist = {start: 0.0}
    queue = [(0.0, start)]
    while queue:
        d, (x, y) = heapq.heappop(queue)
        if d > dist[(x, y)]:
            continue
        for dx in (-1, 0, 1):
            for dy in (-1, 0, 1):
                nxt = (x + dx, y + dy)
                if nxt == (x, y) or nxt not in cells:
                    continue
                nd = d + (1.4142 if dx and dy else 1.0)
                if nd < dist.get(nxt, 1e9):
                    dist[nxt] = nd
                    heapq.heappush(queue, (nd, nxt))

    im = Image.new('RGBA', (16, 16), (0, 0, 0, 0))
    for (x, y) in cells:
        red = int(dist[(x, y)] // STRIPE) % 2 == 0
        shade = (x + 1, y) not in cells and (x, y + 1) not in cells
        if red:
            color = CANE_RED_DARK if shade else CANE_RED
        else:
            color = CANE_WHITE_DARK if shade else CANE_WHITE
        im.putpixel((x, y), rgba(color))
    return im


# =========================
# 눈사람 지팡이 (16 × 16)
#
# 눈사람 팔처럼 생긴 나뭇가지 끝에 작은 눈사람 머리(숯 눈 · 당근 코), 그 밑에 빨간 목도리.
# install.py 가 머리 부분은 두께 4, 나머지는 두께 2 로 쌓는다(DEPTH).
# =========================

WAND = [
    "................",
    "..........wWWw..",
    ".........wWWWWw.",
    ".........WkWWkW.",
    ".........WWWWooO",
    ".........wWWWWw.",
    "..........rRRr..",
    ".........rRRRr..",
    "........bB..Rr..",
    ".......bB...rR..",
    "..t...bB........",
    "...t.bB.........",
    "....bB..........",
    "...bB...........",
    "..bB............",
    "..B.............",
]
WAND_PALETTE = {
    'W': (250, 252, 255), 'w': (206, 222, 238), 'k': (40, 40, 48),
    'o': (255, 140, 40), 'O': (220, 100, 24),
    'R': (220, 40, 50), 'r': (160, 24, 36),
    'b': (78, 52, 30), 'B': (124, 86, 52), 't': (100, 70, 42),
}
# 두께(픽셀). 없는 글자는 2.
WAND_DEPTH = {'W': 4, 'w': 4, 'k': 4, 'o': 2, 'O': 2, 'R': 3, 'r': 3}


def paint(rows, palette):
    im = Image.new('RGBA', (16, 16), (0, 0, 0, 0))
    for y, row in enumerate(rows):
        for x, ch in enumerate(row):
            if ch != '.':
                im.putpixel((x, y), rgba(palette[ch]))
    return im


# =========================
# 눈꽃 바람개비 (32 × 32, 돌아가는 띠)
#
# 막대 끝에 가지 여섯 달린 눈꽃. 60도마다 같은 모양이라 60도만 그려 돌린다(FLAKE_FRAMES 장).
# 바퀴 중심은 픽셀 한가운데(x.5, y.5) — 상점 바람개비에서 배운 것.
# =========================

FLAKE_SIZE = 32
FLAKE_CENTER = (19.5, 12.5)
FLAKE_R = 11.0
FLAKE_FRAMES = 10     # 6도씩, 1틱씩 넘기면 한 바퀴 3초 — 눈송이라 바람개비보다 천천히
FS = 8                # 슈퍼샘플

ICE_WHITE = (250, 253, 255)
ICE_LIGHT = (196, 230, 255)
ICE_MID = (120, 186, 240)
ICE_DEEP = (70, 130, 210)
STICK_LIGHT = (176, 196, 214)
STICK_DARK = (112, 132, 156)
FLAKE_PIN = (255, 255, 255)


def flake_segments(theta):
    """눈꽃을 이루는 선분들 (x0, y0, x1, y1, 굵기, 색)."""
    cx, cy = FLAKE_CENTER
    segs = []
    for k in range(6):
        a = theta + k * math.pi / 3
        ux, uy = math.cos(a), math.sin(a)
        tip = (cx + ux * FLAKE_R, cy + uy * FLAKE_R)
        segs.append((cx, cy, tip[0], tip[1], 2.2, ICE_LIGHT))
        # 곁가지 두 쌍 — 바깥으로 갈수록 짧다
        for at, length in ((0.42, 3.8), (0.70, 2.8)):
            bx, by = cx + ux * FLAKE_R * at, cy + uy * FLAKE_R * at
            for side in (-1, 1):
                b = a + side * math.radians(55)
                segs.append((bx, by, bx + math.cos(b) * length, by + math.sin(b) * length, 1.6, ICE_LIGHT))
    return segs


def seg_dist(px, py, x0, y0, x1, y1):
    vx, vy = x1 - x0, y1 - y0
    t = max(0.0, min(1.0, ((px - x0) * vx + (py - y0) * vy) / (vx * vx + vy * vy)))
    return math.hypot(px - (x0 + vx * t), py - (y0 + vy * t))


def draw_flake(theta):
    n = FLAKE_SIZE
    im = Image.new('RGBA', (n, n), (0, 0, 0, 0))
    cx, cy = FLAKE_CENTER
    segs = flake_segments(theta)
    stick = (3.0, 29.0, cx, cy)
    for py in range(n):
        for px in range(n):
            votes = Counter()
            for sy in range(FS):
                for sx in range(FS):
                    x = px + (sx + 0.5) / FS
                    y = py + (sy + 0.5) / FS
                    color = None
                    # 막대(뒤) — 얼음빛 은색, 아래쪽 반은 어둡게
                    d = seg_dist(x, y, *stick)
                    if d < 1.4:
                        # 막대 중심선에서 오른쪽·아래로 치우친 쪽
                        vx, vy = cx - stick[0], cy - stick[1]
                        side = ((x - stick[0]) * -vy + (y - stick[1]) * vx)
                        color = STICK_DARK if side < 0 else STICK_LIGHT
                    # 눈꽃(앞)
                    for x0, y0, x1, y1, w, c in segs:
                        if seg_dist(x, y, x0, y0, x1, y1) < w / 2:
                            color = c
                            break
                    # 가운데 육각 판
                    r = math.hypot(x - cx, y - cy)
                    if r < 3.1:
                        color = ICE_WHITE if r < 1.9 else ICE_MID
                    if color is not None:
                        votes[color] += 1
            total = FS * FS
            filled = sum(votes.values())
            if filled >= total * 0.42:
                im.putpixel((px, py), rgba(votes.most_common(1)[0][0]))

    # 가지 테두리: 칠한 픽셀 중 오른쪽·아래가 비면 한 단계 짙게 — 흰 바탕에서도 모양이 읽힌다
    px_ = im.load()
    out = im.copy()
    for y in range(n):
        for x in range(n):
            c = px_[x, y]
            if c[3] == 0 or c[:3] not in (ICE_LIGHT,):
                continue
            right = px_[x + 1, y] if x + 1 < n else (0, 0, 0, 0)
            down = px_[x, y + 1] if y + 1 < n else (0, 0, 0, 0)
            left = px_[x - 1, y] if x > 0 else (0, 0, 0, 0)
            up = px_[x, y - 1] if y > 0 else (0, 0, 0, 0)
            if right[3] == 0 or down[3] == 0:
                out.putpixel((x, y), rgba(ICE_MID))
            elif left[3] == 0 or up[3] == 0:
                out.putpixel((x, y), rgba(ICE_WHITE))
    out.putpixel((int(cx), int(cy)), rgba(FLAKE_PIN))
    return out


# =========================
# 눈사람 모형 텍스처 (각 16 × 16) — 지팡이로 불러내는 눈사람(install.py 의 SNOWMAN 모델)
# =========================

def snow(seed):
    """눈 표면 — 거의 흰색에 옅은 푸른 얼룩."""
    import random
    rnd = random.Random(seed)
    im = Image.new('RGBA', (16, 16))
    for y in range(16):
        for x in range(16):
            v = rnd.random()
            if v < 0.12:
                c = (222, 234, 246)
            elif v < 0.30:
                c = (238, 244, 252)
            else:
                c = (250, 252, 255)
            im.putpixel((x, y), rgba(c))
    return im


def snowman_textures():
    tex = {}
    tex['snowman_snow'] = snow(1)

    face = snow(2)
    coal = rgba((34, 34, 40))
    for p in [(1, 1), (4, 1), (1, 2), (4, 2),          # 눈(2 × 1 씩 세로로)
              (1, 4), (2, 5), (3, 5), (4, 4)]:          # 웃는 입
        face.putpixel(p, coal)
    tex['snowman_face'] = face

    body = snow(3)
    for y in (1, 3, 5):                                 # 단추 셋 — 앞면 8 × 6 의 가운데
        body.putpixel((3, y), coal)
        body.putpixel((4, y), coal)
    tex['snowman_body'] = body

    hat = Image.new('RGBA', (16, 16), rgba((36, 36, 44)))
    hd = ImageDraw.Draw(hat)
    hd.rectangle([0, 3, 15, 3], fill=rgba((24, 24, 30)))
    hd.rectangle([0, 0, 15, 0], fill=rgba((58, 58, 70)))
    # 모자 띠(맨 아래 한 줄) — 모델이 모자 옆면 아래쪽에 이 줄이 오도록 uv 를 잡는다
    hd.rectangle([0, 3, 15, 3], fill=rgba((200, 36, 46)))
    tex['snowman_hat'] = hat

    scarf = Image.new('RGBA', (16, 16), rgba((214, 40, 50)))
    for x in range(0, 16, 3):
        for y in range(16):
            scarf.putpixel((x, y), rgba((176, 26, 38)))
    tex['snowman_scarf'] = scarf

    carrot = Image.new('RGBA', (16, 16), rgba((250, 136, 36)))
    for x in range(0, 16, 2):
        carrot.putpixel((x, 0), rgba((214, 104, 22)))
    tex['snowman_carrot'] = carrot

    twig = Image.new('RGBA', (16, 16), rgba((112, 78, 46)))
    for x in range(0, 16, 3):
        twig.putpixel((x, 0), rgba((84, 56, 32)))
    tex['snowman_twig'] = twig
    return tex


def checker(w, h, z):
    im = Image.new('RGBA', (w * z, h * z))
    d = ImageDraw.Draw(im)
    for yy in range(0, h * z, z):
        for xx in range(0, w * z, z):
            light = ((xx // z) + (yy // z)) % 2 == 0
            d.rectangle([xx, yy, xx + z - 1, yy + z - 1], fill=(196, 196, 196, 255) if light else (170, 170, 170, 255))
    return im


def main():
    cane = draw_cane()
    cane.save(TEX / 'candy_cane.png')

    wand = paint(WAND, WAND_PALETTE)
    wand.save(TEX / 'snowman_wand.png')

    frames = [draw_flake(i * (math.pi / 3) / FLAKE_FRAMES) for i in range(FLAKE_FRAMES)]
    strip = Image.new('RGBA', (FLAKE_SIZE, FLAKE_SIZE * FLAKE_FRAMES))
    for i, f in enumerate(frames):
        strip.paste(f, (0, i * FLAKE_SIZE))
    strip.save(TEX / 'snowflake_pinwheel_spin.png')
    frames[0].save(TEX / 'snowflake_pinwheel.png')

    for name, im in snowman_textures().items():
        im.save(TEX / (name + '.png'))

    # ---- 미리보기: 세 아이콘을 같은 크기(한 칸 = 128 픽셀)로
    cell = 256
    sheet = Image.new('RGBA', (cell * 3 + 40, cell + 20), (54, 57, 63, 255))
    for i, im in enumerate([cane, frames[0], wand]):
        tile = checker(16, 16, 16)
        tile.alpha_composite(im.resize((cell, cell), Image.NEAREST))
        sheet.paste(tile, (10 + i * (cell + 10), 10))
    sheet.save(HERE / 'preview_held.png')

    gif = []
    for f in frames * 3:
        canvas = Image.new('RGBA', (FLAKE_SIZE * 6, FLAKE_SIZE * 6), (54, 57, 63, 255))
        canvas.alpha_composite(f.resize((FLAKE_SIZE * 6, FLAKE_SIZE * 6), Image.NEAREST))
        gif.append(canvas.convert('RGB'))
    gif[0].save(HERE / 'preview_spin.gif', save_all=True, append_images=gif[1:], duration=50, loop=0)


if __name__ == '__main__':
    main()
