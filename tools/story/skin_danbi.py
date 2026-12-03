# -*- coding: utf-8 -*-
"""
3장 「그믐」 단비 스킨(64x64 플레이어 스킨, 12-03) — 박사의 제자인 어린 별지기.

    python tools/story/skin_danbi.py            # 스킨 + 앞 · 뒤 미리보기
    python tools/story/skin_danbi.py --preview  # 미리보기만 다시

스킨: src/main/resources/assets/log_servermod/textures/entity/story/danbi.png
(장 파일 주민 칸 "skin": "log_servermod:entity/story/danbi" → kr.servermod.story.StoryFigure 가 마네킹에 입힌다)
미리보기: run/screenshots/danbi_preview.png (git 밖)

옷차림: 뒤로 넘긴 남색 두건 · 은색 별을 수놓은 남색 망토(별지기) · 목에 건 쇠고리(별우물 문의 첫째 고리) ·
갈색 머리를 하나로 땋음 · 회색 안옷 · 가죽 허리띠 · 짙은 바지 · 갈색 장화 · 왼쪽 발목에 감은 흰 천(다친 발 — 3장 처음).
한겨울 스킨(skins.py)과 같은 자리 · 같은 그리기 도구를 쓴다.
"""
import os
import random
import sys

from PIL import Image

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
OUT = os.path.join(ROOT, 'src/main/resources/assets/log_servermod/textures/entity/story/danbi.png')
PREVIEW = os.path.join(ROOT, 'run/screenshots/danbi_preview.png')

rnd = random.Random(1203)

SKIN = (222, 178, 146)
SKIN_D = (196, 150, 118)
SKIN_L = (234, 194, 162)
CHEEK = (228, 160, 140)
HAIR = (86, 58, 40)
HAIR_D = (64, 42, 28)
HAIR_L = (108, 76, 52)
EYE_W = (232, 228, 220)
EYE = (52, 62, 96)
CLOAK = (34, 46, 92)
CLOAK_D = (24, 32, 68)
CLOAK_L = (48, 62, 116)
STAR = (214, 222, 236)
STAR_D = (170, 180, 200)
TUNIC = (132, 136, 142)
TUNIC_D = (106, 110, 116)
BELT = (96, 64, 40)
BUCKLE = (196, 196, 204)
RING = (176, 180, 188)
CORD = (120, 90, 60)
PANTS = (58, 56, 64)
PANTS_D = (44, 42, 50)
BOOT = (112, 76, 48)
BOOT_D = (86, 56, 34)
SOLE = (44, 34, 26)
BANDAGE = (232, 228, 214)
BANDAGE_D = (204, 198, 182)
GLOVE = (92, 64, 44)

img = Image.new('RGBA', (64, 64), (0, 0, 0, 0))


def jitter(c, amount=5):
    d = rnd.randint(-amount, amount)
    return tuple(max(0, min(255, v + d)) for v in c[:3]) + (255,)


def put(x, y, c, amount=5):
    img.putpixel((x, y), jitter(c, amount) if c is not None else (0, 0, 0, 0))


def fill(x0, y0, w, h, color_at):
    """color_at(col, row, w, h) → 색 또는 None(투명)."""
    for r in range(h):
        for c in range(w):
            put(x0 + c, y0 + r, color_at(c, r, w, h))


def star_at(c, r, seed):
    """망토에 흩뿌린 별 — 늘 같은 자리(seed 마다 다름)."""
    return (c * 7 + r * 13 + seed * 5) % 23 == 0


def cloak(c, r, seed=0, edge=False):
    if star_at(c, r, seed):
        return STAR if (c + r) % 2 else STAR_D
    if edge:
        return CLOAK_D
    return CLOAK_L if r == 0 else CLOAK


# ---------------------------------------------------------------- 머리 (기본 겹) — 갈색 머리 · 앞머리 · 땋은 머리(뒤)
def head_front(c, r, w, h):
    if r == 0:
        return HAIR
    if r == 1:
        return HAIR if c in (0, 1, 2, 5, 6, 7) else HAIR_L     # 앞머리
    if r == 2:
        return HAIR if c in (0, 7) else SKIN_L
    if r == 3 and c in (1, 2, 5, 6):
        return SKIN_D if c in (1, 6) else SKIN                  # 가는 눈썹 그늘
    if r == 4:
        return {0: HAIR, 1: EYE_W, 2: EYE, 5: EYE, 6: EYE_W, 7: HAIR}.get(c, SKIN)
    if r == 5:
        return {0: HAIR, 1: CHEEK, 6: CHEEK, 7: HAIR}.get(c, SKIN_D if c in (3, 4) else SKIN)
    if r == 6 and c in (3, 4):
        return SKIN_D                                           # 다문 입
    return SKIN


def head_side(front_edge_right):
    def f(c, r, w, h):
        near_front = (c >= 6) if front_edge_right else (c <= 1)
        if r <= 1 or not near_front and r <= 6:
            return HAIR if (c + r) % 4 else HAIR_D
        return SKIN_D if c in (3, 4) and r == 4 else SKIN       # 귀
    return f


def head_back(c, r, w, h):
    if c in (3, 4) and r >= 3:
        return HAIR_D if r % 2 else HAIR_L                      # 땋은 머리
    return HAIR if (c + r) % 5 else HAIR_D


fill(8, 8, 8, 8, head_front)
fill(0, 8, 8, 8, head_side(True))
fill(16, 8, 8, 8, head_side(False))
fill(24, 8, 8, 8, head_back)
fill(8, 0, 8, 8, lambda c, r, w, h: HAIR if (c + r) % 3 else HAIR_L)
fill(16, 0, 8, 8, lambda c, r, w, h: SKIN_D if 2 <= c <= 5 and r >= 4 else HAIR)


# ---------------------------------------------------------------- 두건 (바깥 겹) — 뒤로 넘긴 남색 두건(앞은 비움)
def hood_side(c, r, w, h):
    if r <= 1:
        return CLOAK_L
    if r <= 3 and (c <= 1 or c >= 6):
        return CLOAK
    return None


def hood_back(c, r, w, h):
    if r <= 6:
        return cloak(c, r, seed=3, edge=r == 6)
    return None


fill(40, 8, 8, 8, lambda c, r, w, h: CLOAK_L if r == 0 else None)
fill(32, 8, 8, 8, hood_side)
fill(48, 8, 8, 8, hood_side)
fill(56, 8, 8, 8, hood_back)
fill(40, 0, 8, 8, lambda c, r, w, h: CLOAK_L if r >= 3 else None)
fill(48, 0, 8, 8, lambda c, r, w, h: None)


# ---------------------------------------------------------------- 몸 (기본 겹) — 회색 안옷 · 허리띠 · 목에 건 쇠고리
def body_front(c, r, w, h):
    if r == 0:
        return CLOAK_D                                          # 망토 깃
    if r in (1, 2) and c in (3, 4):
        return CORD                                             # 고리 끈
    if r == 3 and c in (3, 4):
        return RING                                             # 첫째 고리
    if r == 4 and c in (3, 4):
        return RING if c == 3 else STAR_D
    if r == 7:
        return BUCKLE if c in (3, 4) else BELT
    if r >= 10:
        return TUNIC_D
    return TUNIC


def body_back(c, r, w, h):
    return cloak(c, r, seed=1, edge=r >= 10)


fill(20, 20, 8, 12, body_front)
fill(16, 20, 4, 12, lambda c, r, w, h: cloak(c, r, seed=2, edge=r >= 10))
fill(28, 20, 4, 12, lambda c, r, w, h: cloak(c, r, seed=4, edge=r >= 10))
fill(32, 20, 8, 12, body_back)
fill(20, 16, 8, 4, lambda c, r, w, h: CLOAK_L)
fill(28, 16, 8, 4, lambda c, r, w, h: CLOAK_D)


# ---------------------------------------------------------------- 몸 (바깥 겹) — 망토 자락(앞은 양 끝만 · 옆 · 뒤 전부)
def cloak_front(c, r, w, h):
    if c in (0, 7):
        return cloak(c, r, seed=5, edge=r >= 10)
    return None


fill(20, 36, 8, 12, cloak_front)
fill(16, 36, 4, 12, lambda c, r, w, h: cloak(c, r, seed=6, edge=r >= 10))
fill(28, 36, 4, 12, lambda c, r, w, h: cloak(c, r, seed=7, edge=r >= 10))
fill(32, 36, 8, 12, lambda c, r, w, h: cloak(c, r, seed=8, edge=r >= 10))
fill(20, 32, 8, 4, lambda c, r, w, h: CLOAK_L if c in (0, 7) or r == 3 else None)
fill(28, 32, 8, 4, lambda c, r, w, h: None)


# ---------------------------------------------------------------- 팔 — 망토 소매 · 가죽 장갑
def sleeve(c, r, w, h):
    if r >= 10:
        return GLOVE
    if star_at(c, r, 9):
        return STAR_D
    return CLOAK_L if r == 0 else (CLOAK if r < 8 else CLOAK_D)


def arm(x, y):
    fill(x, y, 4, 4, lambda c, r, w, h: CLOAK_L)
    fill(x + 4, y, 4, 4, lambda c, r, w, h: GLOVE)
    for face in range(4):
        fill(x - 4 + face * 4, y + 4, 4, 12, sleeve)


arm(44, 16)
arm(36, 48)


# ---------------------------------------------------------------- 다리 — 바지 · 장화 · 왼쪽 발목에 감은 천
def leg(c, r, w, h):
    if r == 11:
        return SOLE
    if r >= 7:
        return BOOT if r < 10 else BOOT_D
    return PANTS if r < 6 else PANTS_D


def legs(x, y):
    fill(x, y, 4, 4, lambda c, r, w, h: PANTS)
    fill(x + 4, y, 4, 4, lambda c, r, w, h: SOLE)
    for face in range(4):
        fill(x - 4 + face * 4, y + 4, 4, 12, leg)


legs(4, 16)
legs(20, 48)


def bandage(c, r, w, h):
    """왼쪽 발목 — 장화 위로 감은 흰 천(바깥 겹, 7~9줄)."""
    if 6 <= r <= 9:
        return BANDAGE if (c + r) % 3 else BANDAGE_D
    return None


# 왼다리 바깥 겹(위 면 4, 48 · 네 옆면 x 0~15, y 52~63)
for face in range(4):
    fill(0 + face * 4, 52, 4, 12, bandage)


# ---------------------------------------------------------------- 미리보기(앞 · 뒤)
def preview(skin):
    def part(box):
        return skin.crop(box)

    def layer(canvas, base, over, at):
        canvas.alpha_composite(part(base), at)
        canvas.alpha_composite(part(over), at)

    front = Image.new('RGBA', (16, 32), (0, 0, 0, 0))
    layer(front, (8, 8, 16, 16), (40, 8, 48, 16), (4, 0))
    layer(front, (20, 20, 28, 32), (20, 36, 28, 48), (4, 8))
    layer(front, (44, 20, 48, 32), (44, 36, 48, 48), (0, 8))
    layer(front, (36, 52, 40, 64), (52, 52, 56, 64), (12, 8))
    layer(front, (4, 20, 8, 32), (4, 36, 8, 48), (4, 20))
    layer(front, (20, 52, 24, 64), (4, 52, 8, 64), (8, 20))

    back = Image.new('RGBA', (16, 32), (0, 0, 0, 0))
    layer(back, (24, 8, 32, 16), (56, 8, 64, 16), (4, 0))
    layer(back, (32, 20, 40, 32), (32, 36, 40, 48), (4, 8))
    layer(back, (44, 52, 48, 64), (60, 52, 64, 64), (0, 8))
    layer(back, (52, 20, 56, 32), (52, 36, 56, 48), (12, 8))
    layer(back, (28, 52, 32, 64), (12, 52, 16, 64), (4, 20))
    layer(back, (12, 20, 16, 32), (12, 36, 16, 48), (8, 20))

    s = 12
    sheet = Image.new('RGBA', (16 * s * 2 + 4 * s * 3, 32 * s + 4 * s * 2), (54, 62, 58, 255))
    sheet.alpha_composite(front.resize((16 * s, 32 * s), Image.NEAREST), (4 * s, 4 * s))
    sheet.alpha_composite(back.resize((16 * s, 32 * s), Image.NEAREST), (16 * s + 8 * s, 4 * s))
    os.makedirs(os.path.dirname(PREVIEW), exist_ok=True)
    sheet.save(PREVIEW)
    print('미리보기', PREVIEW)


if __name__ == '__main__':
    if '--preview' not in sys.argv:
        os.makedirs(os.path.dirname(OUT), exist_ok=True)
        img.save(OUT)
        print('스킨', OUT)
    preview(Image.open(OUT).convert('RGBA'))
