"""크리스마스 트리 그림(16x16) — 잎·눈 덮인 잎·잎 아랫면·트리 치마·전구·방울·구슬 줄·선물·별.

    python tools/tree/draw.py

textures/ 에 쓴다(install.py 가 리소스로 옮긴다). 무늬는 씨앗을 고정해 다시 그려도 같다.
별·선물·방울은 좌우 대칭으로 그리고 assert 로 확인한다.
"""

import pathlib
import random

from PIL import Image

HERE = pathlib.Path(__file__).resolve().parent
OUT = HERE / 'textures'

# 잎 — 짙은 바늘잎. 어두운 바탕에 밝은 바늘이 비스듬히
NEEDLE_DARK = (20, 58, 31)
NEEDLE_MID = (31, 84, 42)
NEEDLE_LIGHT = (46, 112, 55)
NEEDLE_TIP = (70, 140, 70)

SNOW = (241, 246, 252)
SNOW_SHADE = (205, 219, 234)


def save(img, name):
    OUT.mkdir(parents=True, exist_ok=True)
    img.save(OUT / (name + '.png'))


def symmetric(img):
    w, h = img.size
    px = img.load()
    return all(px[x, y] == px[w - 1 - x, y] for x in range(w) for y in range(h))


def needles(seed, base, light, tip, dark):
    """바늘잎 — 칸마다 짧은 사선 바늘(ㅅ 모양)을 흩뿌린다. 이어 붙여도 이음매가 안 보이게 가장자리를 감싼다."""
    rng = random.Random(seed)
    img = Image.new('RGBA', (16, 16), base + (255,))
    px = img.load()
    for _ in range(70):
        x, y = rng.randrange(16), rng.randrange(16)
        px[x, y] = dark + (255,)
    for _ in range(26):
        x, y = rng.randrange(16), rng.randrange(16)
        color = light if rng.random() < 0.7 else tip
        # ㅅ 모양 바늘 — 가운데에서 아래 양쪽으로
        px[x, y] = color + (255,)
        px[(x - 1) % 16, (y + 1) % 16] = color + (255,)
        px[(x + 1) % 16, (y + 1) % 16] = color + (255,)
    return img


def snow_top(seed):
    """윗면 — 잎 위에 눈이 반쯤 쌓였다. 덩어리지게(이웃 칸을 같이)."""
    rng = random.Random(seed)
    img = needles(seed + 1, NEEDLE_MID, NEEDLE_LIGHT, NEEDLE_TIP, NEEDLE_DARK)
    px = img.load()
    covered = set()
    for _ in range(9):
        cx, cy = rng.randrange(16), rng.randrange(16)
        r = rng.choice([2, 2, 3])
        for dx in range(-r, r + 1):
            for dy in range(-r, r + 1):
                if dx * dx + dy * dy <= r * r + rng.randrange(2):
                    covered.add(((cx + dx) % 16, (cy + dy) % 16))
    for (x, y) in covered:
        px[x, y] = (SNOW if rng.random() < 0.8 else SNOW_SHADE) + (255,)
    return img


def solid(color, noise=0, seed=0, highlight=None):
    rng = random.Random(seed)
    img = Image.new('RGBA', (16, 16), color + (255,))
    px = img.load()
    if noise:
        for x in range(16):
            for y in range(16):
                d = rng.randint(-noise, noise)
                px[x, y] = tuple(max(0, min(255, c + d)) for c in color) + (255,)
    if highlight:
        for (x, y) in highlight:
            px[x, y] = (255, 255, 255, 255)
    return img


def mirror_noise(color, noise, seed):
    """왼쪽 반을 그리고 오른쪽에 그대로 비춘다 — 좌우 대칭 무늬."""
    rng = random.Random(seed)
    img = Image.new('RGBA', (16, 16), color + (255,))
    px = img.load()
    for y in range(16):
        for x in range(8):
            d = rng.randint(-noise, noise)
            c = tuple(max(0, min(255, v + d)) for v in color) + (255,)
            px[x, y] = c
            px[15 - x, y] = c
    return img


def bauble(color, shine, dark):
    """둥근 방울 — 테두리는 어둡고 가운데 위쪽에 빛 한 점(좌우 대칭이게 가운데 두 칸)."""
    img = Image.new('RGBA', (16, 16), color + (255,))
    px = img.load()
    for x in range(16):
        for y in range(16):
            dx, dy = x - 7.5, y - 7.5
            if dx * dx + dy * dy > 7.5 * 7.5 - 6:
                px[x, y] = dark + (255,)
    for (x, y) in [(7, 3), (8, 3), (6, 4), (7, 4), (8, 4), (9, 4), (7, 5), (8, 5)]:
        px[x, y] = shine + (255,)
    assert symmetric(img)
    return img


def present(box, ribbon, seed):
    """선물 상자 — 가운데로 리본 십자(2칸 폭)."""
    img = mirror_noise(box, 8, seed)
    px = img.load()
    for i in range(16):
        for w in (7, 8):
            px[w, i] = ribbon + (255,)
            px[i, w] = ribbon + (255,)
    assert symmetric(img)
    return img


def star():
    """다섯 꼭지 별 — 위 꼭지가 가운데. 왼쪽 반을 그리고 비춘다(16칸이라 가운데 두 칸이 꼭지)."""
    gold = (255, 205, 50, 255)
    light = (255, 240, 160, 255)
    edge = (196, 130, 18, 255)
    # 왼쪽 반(x 0~7). '#' 금, '+' 밝은 금, 'o' 테두리
    half = [
        '.......o',
        '......o#',
        '......o#',
        '.....o#+',
        '.....o#+',
        'oooooo#+',
        'o####++#',
        '.o###+++',
        '..o##+++',
        '...o####',
        '...o###o',
        '..o###o.',
        '..o##o..',
        '.o##o...',
        '.o#o....',
        '.oo.....',
    ]
    img = Image.new('RGBA', (16, 16), (0, 0, 0, 0))
    px = img.load()
    colors = {'#': gold, '+': light, 'o': edge}
    for y, row in enumerate(half):
        for x, ch in enumerate(row):
            if ch in colors:
                px[x, y] = colors[ch]
                px[15 - x, y] = colors[ch]
    assert symmetric(img)
    return img


def main():
    save(needles(11, NEEDLE_MID, NEEDLE_LIGHT, NEEDLE_TIP, NEEDLE_DARK), 'tree_needles')
    save(snow_top(21), 'tree_needles_snow')
    save(needles(31, NEEDLE_DARK, NEEDLE_MID, NEEDLE_LIGHT, (14, 42, 23)), 'tree_needles_under')

    # 트리 치마 — 붉은 벨벳 윗면, 흰 털 옆면
    save(mirror_noise((168, 30, 40), 10, 41), 'tree_skirt')
    save(mirror_noise((240, 240, 236), 9, 42), 'tree_skirt_fur')

    # 전구 — 다섯 빛깔, 가운데가 더 밝다
    for name, color in [('warm', (255, 214, 120)), ('red', (255, 84, 84)), ('green', (110, 236, 120)),
                        ('blue', (110, 170, 255)), ('gold', (255, 196, 48))]:
        img = solid(color)
        px = img.load()
        for x in range(5, 11):
            for y in range(5, 11):
                px[x, y] = tuple(min(255, c + 60) for c in color) + (255,)
        assert symmetric(img)
        save(img, 'tree_bulb_' + name)

    save(bauble((200, 28, 36), (255, 220, 220), (120, 12, 20)), 'tree_bauble_red')
    save(bauble((232, 180, 40), (255, 250, 210), (150, 104, 14)), 'tree_bauble_gold')
    # 은 — 처음 (196,206,220) 은 회색으로 칙칙했다(10-07) → 더 밝고 살짝 푸르게
    save(bauble((226, 234, 246), (255, 255, 255), (150, 166, 196)), 'tree_bauble_silver')

    bead = solid((240, 196, 60))
    bpx = bead.load()
    for x in range(6, 10):
        for y in range(4, 8):
            bpx[x, y] = (255, 240, 170, 255)
    assert symmetric(bead)
    save(bead, 'tree_bead')

    save(present((176, 30, 40), (248, 206, 70), 51), 'tree_present_red')
    save(present((36, 120, 62), (214, 40, 48), 52), 'tree_present_green')
    save(present((46, 82, 168), (238, 238, 244), 53), 'tree_present_blue')
    for name, color in [('gold', (248, 206, 70)), ('red', (214, 40, 48)), ('white', (238, 238, 244))]:
        save(mirror_noise(color, 6, 60), 'tree_ribbon_' + name)

    save(star(), 'tree_star')
    print('그림', len(list(OUT.glob('*.png'))), '장')


if __name__ == '__main__':
    main()
