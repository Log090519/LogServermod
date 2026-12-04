# -*- coding: utf-8 -*-
"""
6장 「별우물」 북극성호 선장 스킨(64x64 플레이어 스킨, 12-04) — 별우물 문 옆에 얼어 앉은 선장.

    python tools/story/skin_captain.py            # 스킨 + 앞 · 뒤 미리보기
    python tools/story/skin_captain.py --preview  # 미리보기만 다시

스킨: src/main/resources/assets/log_servermod/textures/entity/story/captain.png
(장 파일 주민 칸 "skin": "log_servermod:entity/story/captain" → kr.servermod.story.StoryFigure 가 마네킹에 입힌다)
미리보기: run/screenshots/captain_preview.png (git 밖)

옷차림: 금줄 두른 남색 선장 모자 · 금단추 두 줄 남색 외투 · 서리 앉은 흰 수염 · 핏기 없는 얼굴(감은 눈) ·
어깨와 모자 위에 쌓인 눈 · 짙은 바지 · 검은 장화. 단비 스킨(skin_danbi.py)과 같은 자리 · 같은 그리기 도구.
"""
import os
import random
import sys

from PIL import Image

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
OUT = os.path.join(ROOT, 'src/main/resources/assets/log_servermod/textures/entity/story/captain.png')
PREVIEW = os.path.join(ROOT, 'run/screenshots/captain_preview.png')

rnd = random.Random(1204)

SKIN = (198, 196, 204)        # 얼어 핏기 없는 얼굴
SKIN_D = (168, 168, 182)
SKIN_L = (214, 214, 222)
BEARD = (226, 230, 236)
BEARD_D = (190, 196, 208)
FROST = (240, 246, 252)
CAP = (30, 38, 70)
CAP_D = (20, 26, 50)
CAP_L = (44, 54, 92)
VISOR = (24, 22, 26)
GOLD = (206, 168, 72)
GOLD_D = (160, 124, 48)
COAT = (36, 46, 82)
COAT_D = (24, 32, 60)
COAT_L = (52, 64, 104)
SHIRT = (214, 214, 220)
PANTS = (40, 40, 48)
PANTS_D = (30, 30, 36)
BOOT = (30, 28, 30)
BOOT_D = (20, 18, 20)
SOLE = (14, 12, 14)
GLOVE = (60, 48, 40)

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


def frosty(c, r, seed, base, light=None, dark=None):
    """눈 · 서리가 군데군데(늘 같은 자리)."""
    if (c * 5 + r * 11 + seed * 7) % 29 == 0:
        return FROST
    return base


# ---------------------------------------------------------------- 머리 (기본 겹) — 감은 눈 · 흰 수염 · 짧은 흰 머리
def head_front(c, r, w, h):
    if r <= 2:
        return BEARD_D                                             # 모자 밑(가려짐)
    if r == 3:
        return BEARD if c in (1, 2, 5, 6) else SKIN_L              # 서리 앉은 흰 눈썹
    if r == 4:
        return SKIN_D if c in (1, 2, 5, 6) else SKIN               # 감은 눈(그늘 한 줄)
    if r == 5:
        return BEARD if c in (1, 2, 5, 6) else (SKIN_D if c in (3, 4) else SKIN)   # 콧수염 · 코
    return BEARD if (c + r) % 3 else BEARD_D                       # 수염


def head_side(front_edge_right):
    def f(c, r, w, h):
        near_front = (c >= 5) if front_edge_right else (c <= 2)
        if r >= 5 and near_front:
            return BEARD if (c + r) % 3 else BEARD_D
        if r <= 2:
            return BEARD_D
        return SKIN_D if c in (3, 4) and r == 3 else SKIN
    return f


fill(8, 8, 8, 8, head_front)
fill(0, 8, 8, 8, head_side(True))
fill(16, 8, 8, 8, head_side(False))
fill(24, 8, 8, 8, lambda c, r, w, h: BEARD_D if r <= 4 else SKIN_D)
fill(8, 0, 8, 8, lambda c, r, w, h: BEARD_D)
fill(16, 0, 8, 8, lambda c, r, w, h: BEARD if 2 <= c <= 5 and r >= 3 else SKIN_D)


# ---------------------------------------------------------------- 모자 (바깥 겹) — 남색 선장 모자 · 금줄 · 검은 챙 · 위에 쌓인 눈
def cap_front(c, r, w, h):
    if r == 0:
        return GOLD if c in (3, 4) else CAP_L                      # 모자 표
    if r == 1:
        return GOLD_D if c % 2 else GOLD                           # 금줄
    if r == 2:
        return VISOR                                               # 챙
    return None


def cap_side(c, r, w, h):
    if r == 0:
        return frosty(c, r, 2, CAP_L)
    if r == 1:
        return GOLD_D
    return None


def cap_back(c, r, w, h):
    if r == 0:
        return frosty(c, r, 3, CAP)
    if r == 1:
        return GOLD_D
    return None


fill(40, 8, 8, 8, cap_front)
fill(32, 8, 8, 8, cap_side)
fill(48, 8, 8, 8, cap_side)
fill(56, 8, 8, 8, cap_back)
fill(40, 0, 8, 8, lambda c, r, w, h: FROST if (c + r) % 3 else (232, 238, 246))   # 모자 위 눈
fill(48, 0, 8, 8, lambda c, r, w, h: None)


# ---------------------------------------------------------------- 몸 (기본 겹) — 흰 셔츠 깃 · 금단추 두 줄 외투
def body_front(c, r, w, h):
    if r <= 1 and c in (3, 4):
        return SHIRT                                               # 셔츠 깃
    if r <= 2 and c in (2, 5):
        return BEARD if r == 0 else COAT_L                        # 수염 끝 · 깃
    if c in (2, 5) and r in (3, 5, 7, 9):
        return GOLD                                                # 금단추 두 줄
    if r == 8 and c in (3, 4):
        return COAT_D                                              # 허리 띠 자국
    return frosty(c, r, 1, COAT if r < 10 else COAT_D)


fill(20, 20, 8, 12, body_front)
fill(16, 20, 4, 12, lambda c, r, w, h: frosty(c, r, 2, COAT if r < 10 else COAT_D))
fill(28, 20, 4, 12, lambda c, r, w, h: frosty(c, r, 4, COAT if r < 10 else COAT_D))
fill(32, 20, 8, 12, lambda c, r, w, h: frosty(c, r, 5, COAT if r < 10 else COAT_D))
fill(20, 16, 8, 4, lambda c, r, w, h: FROST if (c + r) % 2 else COAT_L)       # 어깨에 쌓인 눈
fill(28, 16, 8, 4, lambda c, r, w, h: COAT_D)


# ---------------------------------------------------------------- 몸 (바깥 겹) — 외투 자락(무릎까지 처럼 아래쪽만)
fill(20, 36, 8, 12, lambda c, r, w, h: COAT_D if r >= 10 else None)
fill(16, 36, 4, 12, lambda c, r, w, h: COAT_D if r >= 10 else None)
fill(28, 36, 4, 12, lambda c, r, w, h: COAT_D if r >= 10 else None)
fill(32, 36, 8, 12, lambda c, r, w, h: COAT_D if r >= 10 else None)


# ---------------------------------------------------------------- 팔 — 외투 소매(금줄 둘) · 가죽 장갑
def sleeve(c, r, w, h):
    if r >= 10:
        return GLOVE
    if r in (7, 8):
        return GOLD if r == 7 else GOLD_D
    return frosty(c, r, 9, COAT_L if r == 0 else COAT)


def arm(x, y):
    fill(x, y, 4, 4, lambda c, r, w, h: FROST if (c + r) % 2 else COAT_L)
    fill(x + 4, y, 4, 4, lambda c, r, w, h: GLOVE)
    for face in range(4):
        fill(x - 4 + face * 4, y + 4, 4, 12, sleeve)


arm(44, 16)
arm(36, 48)


# ---------------------------------------------------------------- 다리 — 짙은 바지 · 검은 장화
def leg(c, r, w, h):
    if r == 11:
        return SOLE
    if r >= 6:
        return BOOT if r < 10 else BOOT_D
    return PANTS if r < 5 else PANTS_D


def legs(x, y):
    fill(x, y, 4, 4, lambda c, r, w, h: PANTS)
    fill(x + 4, y, 4, 4, lambda c, r, w, h: SOLE)
    for face in range(4):
        fill(x - 4 + face * 4, y + 4, 4, 12, leg)


legs(4, 16)
legs(20, 48)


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
