# -*- coding: utf-8 -*-
"""겨울 창 꾸미기(아이디어 3) — 바닐라 창 그림에 눈·호랑가시·전구를 얹어 모드 안 리소스팩으로 넣는다.

    python tools/wintergui/draw.py

- 바닐라 그림은 Loom 캐시의 클라이언트 jar 에서 바로 읽는다(배포본에 바닐라 그림을 통째로 넣는 게 아니라
  바닐라 그림 위에 장식을 얹은 결과만 넣는다 — 리소스팩이 원래 하는 일).
- 창마다 테두리(검은 선·흰 빛·회색 바탕)를 찾아서 같은 장식을 얹는다:
  윗변: 눈이 수북이 쌓인 것처럼 — 윗선이 한두 픽셀씩 오르내리고, 그 아래 흰 눈(아래 가장자리는 푸른 그늘)이 1~4픽셀.
        제목 글자(y 6~)를 가리지 않게 눈은 y 5 까지만.
  오른쪽 위: 호랑가시 잎 둘과 빨간 열매(좌우 대칭).
  아랫변: 전구 줄 — 늘어진 전선에 빨강·금·초록·파랑 전구가 번갈아.
- 핫바: 칸 사이 테두리 위에 눈이 살짝.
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
SNOW = (255, 255, 255, 255)
SNOW_SHADE = (220, 232, 245, 255)
SNOW_DEEP = (196, 213, 232, 255)
PANEL_SHADOW = (178, 184, 192, 255)

BULBS = [(232, 52, 52), (250, 196, 58), (62, 188, 84), (72, 142, 240)]
WIRE = (38, 74, 44, 255)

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


def same(c, ref):
    return c[3] == ref[3] and (ref[3] == 0 or c[:3] == ref[:3])


def is_outline(c):
    return c[3] == 255 and c[:3] == (0, 0, 0)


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
            # 바닐라 흰 빛(위 두 줄)과 섞이지 않게 아래쪽 두 줄은 푸른 그늘
            px[x, y] = SNOW_DEEP if y == depth else SNOW_SHADE if y == depth - 1 else SNOW
        # 눈 아래 그늘 한 줄 — 회색 바탕에만
        below = px[x, depth + 1]
        if below[3] == 255 and below[:3] == (198, 198, 198):
            px[x, depth + 1] = PANEL_SHADOW
    # 아래로 녹아내린 방울 몇 개(제목 줄 위까지만)
    rng = random.Random(seed + 2)
    for _ in range(width // 22):
        x = rng.randrange(6, width - 6)
        y = depths[x] + 1
        if y <= 5 and not is_outline(px[x, y]):
            px[x, y] = SNOW_DEEP


def holly(im, width):
    """오른쪽 위 모서리에 호랑가시(테두리 안쪽, 위에서 1픽셀 아래)."""
    px = im.load()
    x0 = width - len(HOLLY[0]) - 3
    for dy, row in enumerate(HOLLY):
        for dx, ch in enumerate(row):
            if ch != '.':
                px[x0 + dx, 1 + dy] = HOLLY_COLORS[ch]


def lights(im, width, height):
    """아랫변 안쪽에 전구 줄. 전선은 전구 사이에서 한 픽셀 늘어지고, 전구는 2x2 + 위 꼭지."""
    px = im.load()
    wire_y = height - 7          # 바닥 회색 4줄(h-7 ~ h-4) 안
    gap = 9
    first = 7
    bulbs = list(range(first, width - 6, gap))
    for x in range(4, width - 4):
        # 전구 사이 가운데쯤에서 한 칸 늘어짐
        near = min(abs(x - b) for b in bulbs)
        y = wire_y + (1 if near >= 3 else 0)
        if px[x, y][3] == 255 and not is_outline(px[x, y]):
            px[x, y] = WIRE
    for i, bx in enumerate(bulbs):
        color = BULBS[i % len(BULBS)]
        light = tuple(min(255, c + 70) for c in color) + (255,)
        dark = tuple(int(c * 0.62) for c in color) + (255,)
        px[bx, wire_y + 1] = (60, 60, 60, 255)            # 꼭지
        px[bx + 1, wire_y + 1] = (60, 60, 60, 255)
        px[bx, wire_y + 2] = light
        px[bx + 1, wire_y + 2] = color + (255,)
        px[bx, wire_y + 3] = color + (255,)
        px[bx + 1, wire_y + 3] = dark


def hotbar_snow(im, seed):
    """핫바 윗변 바깥 테두리에 눈이 살짝 — 칸 안(아이템 자리)은 건드리지 않는다."""
    px = im.load()
    w, h = im.size
    depths = wave(w, seed, [0, 1, 1, 2], run=(3, 8))
    for x in range(1, w - 1):
        for y in range(0, depths[x] + 1):
            c = px[x, y]
            if c[3] == 0:
                continue
            px[x, y] = SNOW_SHADE if y == depths[x] else SNOW


def symmetric(rows):
    return all(row == row[::-1] for row in rows)


def main():
    assert symmetric(HOLLY), '호랑가시가 좌우 대칭이 아닙니다'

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
        snow_top(im, width, seed=100 + i)
        holly(im, width)
        lights(im, width, height)
        target = out_root / name[len(GUI):]
        target.parent.mkdir(parents=True, exist_ok=True)
        im.save(target)
        done.append((name[len(GUI):], width, height))
        if name.endswith(('generic_54.png', 'inventory.png', 'furnace.png')):
            im.crop((0, 0, width, height)).resize((width * 4, height * 4), Image.NEAREST).save(
                HERE / ('preview_' + pathlib.Path(name).stem + '.png'))

    hotbar = GUI + 'sprites/hud/hotbar.png'
    im = Image.open(io.BytesIO(jar.read(hotbar))).convert('RGBA')
    hotbar_snow(im, seed=7)
    target = out_root / 'sprites' / 'hud' / 'hotbar.png'
    target.parent.mkdir(parents=True, exist_ok=True)
    im.save(target)
    im.resize((im.width * 4, im.height * 4), Image.NEAREST).save(HERE / 'preview_hotbar.png')

    (PACK / 'pack.mcmeta').write_text(json.dumps({
        'pack': {
            'description': '겨울 창 꾸미기 — 눈 덮인 창 테두리와 전구',
            'min_format': PACK_FORMAT,
            'max_format': PACK_FORMAT,
        }
    }, ensure_ascii=False, indent=2) + '\n', encoding='utf-8', newline='\n')

    for name, w, h in done:
        print('%-40s %dx%d' % (name, w, h))
    print('창 %d개 + 핫바 → %s' % (len(done), PACK))


if __name__ == '__main__':
    main()
