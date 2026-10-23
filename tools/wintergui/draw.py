# -*- coding: utf-8 -*-
"""겨울 창 꾸미기(아이디어 3) — 바닐라 창 그림을 크리스마스 모양으로 다시 칠해 모드 안 리소스팩으로 넣는다.

    python tools/wintergui/draw.py

- 바닐라 그림은 Loom 캐시의 클라이언트 jar 에서 바로 읽는다(바닐라 그림 위에 장식을 얹은 결과만 넣는다 —
  리소스팩이 원래 하는 일).
- 창마다 테두리(검은 선·흰 빛·회색 바탕)를 찾아서 같은 장식을 얹는다:
  바탕: 회색 → 옅은 얼음색, 빈 곳에 은은한 눈송이.
  테두리: 빨강·하양 사탕 지팡이 줄무늬(왼쪽·위는 밝게, 오른쪽·아래는 어둡게 — 바닐라 입체감 그대로).
  윗변: 눈이 수북이 — 윗선이 한두 픽셀씩 오르내리고 그 아래 흰 눈(아래 가장자리 푸른 그늘). 제목 글자(y 6~) 위까지만.
  오른쪽 위: 호랑가시 잎 둘과 빨간 열매.
  "인벤토리" 글자 오른쪽 빈자리: 늘어진 반짝이 줄에 리본·방울(그 자리가 비어 있는 창만).
  아랫변: 전구 줄 — 늘어진 전선에 빨강·금·초록·파랑 전구, 둘레가 은은하게 빛난다.
- 핫바: 바깥 테두리 한 바퀴만 사탕 줄무늬(눈은 안 덮는다 — 줄무늬가 부스러져 보였다).
- 처음 판(0.1.19)은 눈·호랑가시·전구만 얹었더니 "GUI 너무 안 꾸민 것 같다, 좀 더 꾸며 줘"(10-07 사용자) → 바탕·테두리까지 바꿨다.
- 결과는 src/main/resources/resourcepacks/winter_gui — ServerModClient 가 "겨울 창 꾸미기" 내장 리소스팩(기본 켬)으로 등록한다.
  싫은 사람은 리소스팩 목록에서 끈다. 시즌이 끝나면 등록 한 줄을 지운다.
- 미리보기: tools/wintergui/preview_*.png(4배 확대).
"""
import io
import json
import pathlib
import random
import zipfile

from PIL import Image

HERE = pathlib.Path(__file__).resolve().parent
ROOT = HERE.parents[1]
JAR = pathlib.Path.home() / '.gradle' / 'caches' / 'fabric-loom' / '26.2' / 'minecraft-client.jar'
PACK = ROOT / 'src' / 'main' / 'resources' / 'resourcepacks' / 'winter_gui'
GUI = 'assets/minecraft/textures/gui/'

# 26.2 리소스팩 형식(클라이언트 jar version.json 의 resource_major)
PACK_FORMAT = 88

OUTLINE = (0, 0, 0, 255)
CLEAR = (0, 0, 0, 0)
VANILLA_PANEL = (198, 198, 198)

PANEL = (210, 223, 237, 255)
PANEL_FLAKE = (229, 238, 248, 255)
PANEL_SHADOW = (186, 201, 219, 255)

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


def is_outline(c):
    return c[3] == 255 and c[:3] == (0, 0, 0)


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


# ================================================================== 창
def recolor_panel(im, width, height):
    """회색 바탕 → 얼음색."""
    px = im.load()
    for y in range(height):
        for x in range(width):
            if is_vanilla_panel(px[x, y]):
                px[x, y] = PANEL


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
    글자 오른쪽의 늘어진 줄·방울 자리가 통째로 빈 회색이어야 한다."""
    px = im.load()
    top = height - 96
    if top < 20:
        return False
    above = all(is_vanilla_panel(px[x, y]) for y in (top, top + 1) for x in range(3, 62))
    right = all(is_vanilla_panel(px[x, y]) for y in range(top, height - 84) for x in range(62, width - 3))
    return above and right


def snowflakes(im, width, height, seed, garland):
    """빈 바탕(7x7 이 통째로 바탕색)에 눈송이를 띄엄띄엄. 제목 줄·글자 줄은 비운다."""
    px = im.load()
    rng = random.Random(seed)
    for gy in range(18, height - 10, 12):
        for gx in range(6, width - 10, 12):
            x0, y0 = gx + rng.randint(-2, 2), gy + rng.randint(-2, 2)
            if height - 98 <= y0 + 6 and y0 <= height - 84:
                continue
            if x0 < 4 or y0 < 16 or x0 + 7 > width - 4 or y0 + 7 > height - 9:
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
            px[x, depth + 1] = PANEL_SHADOW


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


def decorate(im, width, height, seed):
    has_garland = label_free(im, width, height)
    recolor_panel(im, width, height)
    candy_frame(im, width, height)
    snowflakes(im, width, height, seed, has_garland)
    snow_top(im, width, seed)
    holly(im, width)
    if has_garland:
        garland(im, width, height)
    lights(im, width, height)
    return has_garland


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


def symmetric(rows):
    return all(row == row[::-1] for row in rows)


def main():
    for name, rows in (('호랑가시', HOLLY), ('눈송이', FLAKE), ('리본', BOW)):
        assert symmetric(rows), name + '가 좌우 대칭이 아닙니다'

    jar = zipfile.ZipFile(JAR)
    out_root = PACK / 'assets' / 'minecraft' / 'textures' / 'gui'
    done = []

    containers = sorted(n for n in jar.namelist()
                        if n.startswith(GUI + 'container/') and n.endswith('.png') and n.count('/') == 5)
    for i, name in enumerate(containers):
        im = Image.open(io.BytesIO(jar.read(name))).convert('RGBA')
        rect = panel_rect(im)
        if not rect:
            continue
        width, height = rect
        has_garland = decorate(im, width, height, seed=100 + i)
        target = out_root / name[len(GUI):]
        target.parent.mkdir(parents=True, exist_ok=True)
        im.save(target)
        done.append((name[len(GUI):], width, height, has_garland))
        if name.endswith(('generic_54.png', 'inventory.png', 'furnace.png')):
            im.crop((0, 0, width, height)).resize((width * 4, height * 4), Image.NEAREST).save(
                HERE / ('preview_' + pathlib.Path(name).stem + '.png'))

    name = GUI + 'sprites/hud/hotbar.png'
    im = Image.open(io.BytesIO(jar.read(name))).convert('RGBA')
    hotbar(im)
    # 핫바는 우리 이름표로 — 켬/끔 키(client/WinterHotbar)가 바닐라 그림 대신 이걸 그린다(10-23)
    target = PACK / 'assets' / 'log_servermod' / 'textures' / 'gui' / 'sprites' / 'hud' / 'winter_hotbar.png'
    target.parent.mkdir(parents=True, exist_ok=True)
    im.save(target)
    im.resize((im.width * 4, im.height * 4), Image.NEAREST).save(HERE / 'preview_hotbar.png')

    (PACK / 'pack.mcmeta').write_text(json.dumps({
        'pack': {
            'description': '겨울 창 꾸미기 — 사탕 줄무늬 테두리, 눈, 호랑가시, 반짝이 줄, 전구',
            'min_format': PACK_FORMAT,
            'max_format': PACK_FORMAT,
        }
    }, ensure_ascii=False, indent=2) + '\n', encoding='utf-8', newline='\n')

    for name, w, h, g in done:
        print('%-40s %dx%d%s' % (name, w, h, '  반짝이 줄' if g else ''))
    print('창 %d개 + 핫바 → %s' % (len(done), PACK))


if __name__ == '__main__':
    main()
