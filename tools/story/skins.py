# -*- coding: utf-8 -*-
"""
이야기 인물 스킨(64x64 플레이어 스킨) — 1.6.0 원정대장 한겨울(11-19 사용자 "주민이 아닌 유저의 옷차림같이").

    python tools/story/skins.py            # 스킨 + 앞 · 뒤 미리보기
    python tools/story/skins.py --preview  # 미리보기만 다시

스킨: src/main/resources/assets/log_servermod/textures/entity/story/han_gyeoul.png
(장 파일 주민 칸 "skin": "log_servermod:entity/story/han_gyeoul" → kr.servermod.story.StoryFigure 가 마네킹에 입힌다)
미리보기: run/screenshots/han_gyeoul_preview.png (git 밖)

옷차림: 털 귀마개 모자 · 짙은 청록 방한 외투 + 털 깃 · 빨간 목도리 · 어깨에 멘 밧줄(매듭을 고쳐 매는 사람) ·
등에 짐 꾸러미 + 말아 둔 담요 · 가죽 장갑 · 회색 바지 · 털 단 장화. 희끗한 짧은 수염.
"""
import os
import random
import sys

from PIL import Image

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
OUT = os.path.join(ROOT, 'src/main/resources/assets/log_servermod/textures/entity/story/han_gyeoul.png')
PREVIEW = os.path.join(ROOT, 'run/screenshots/han_gyeoul_preview.png')

rnd = random.Random(1119)

SKIN = (196, 148, 110)
SKIN_D = (168, 120, 86)
SKIN_L = (212, 166, 128)
HAIR = (66, 58, 52)
GREY = (134, 128, 120)
EYE_W = (226, 222, 214)
EYE = (44, 46, 58)
LEATHER = (98, 66, 42)
LEATHER_D = (74, 48, 30)
FUR = (214, 204, 184)
FUR_D = (184, 172, 150)
COAT = (40, 66, 78)
COAT_D = (30, 50, 60)
COAT_L = (54, 84, 98)
SCARF = (158, 42, 36)
SCARF_D = (124, 30, 26)
ROPE = (184, 152, 100)
ROPE_D = (146, 116, 72)
BELT = (90, 60, 38)
BUCKLE = (186, 164, 92)
GLOVE = (72, 48, 32)
GLOVE_D = (56, 36, 24)
PANTS = (90, 90, 96)
PANTS_D = (72, 72, 78)
BOOT = (84, 58, 38)
BOOT_D = (62, 42, 28)
SOLE = (40, 32, 26)
PACK = (122, 104, 70)
PACK_D = (98, 82, 54)
BLANKET = (128, 40, 34)

img = Image.new('RGBA', (64, 64), (0, 0, 0, 0))


def jitter(c, amount=5):
    """한 색만 쓰면 밋밋하다 — 점마다 아주 조금씩 다르게(늘 같은 결과)."""
    d = rnd.randint(-amount, amount)
    return tuple(max(0, min(255, v + d)) for v in c[:3]) + (255,)


def fur():
    """털 — 두 색을 번갈아 칠하면 바둑판처럼 보여서 흩뿌린다."""
    return FUR if rnd.random() < 0.7 else FUR_D


def put(x, y, c, amount=5):
    img.putpixel((x, y), jitter(c, amount) if c is not None else (0, 0, 0, 0))


def fill(x0, y0, w, h, color_at):
    """color_at(col, row, w, h) → 색 또는 None(투명)."""
    for r in range(h):
        for c in range(w):
            put(x0 + c, y0 + r, color_at(c, r, w, h))


# ---------------------------------------------------------------- 머리 (기본 겹)
def head_front(c, r, w, h):
    if r == 0:
        return HAIR
    if r == 3 and c in (1, 2, 5, 6):
        return HAIR                       # 짙은 눈썹
    if r == 4:
        return {1: EYE_W, 2: EYE, 5: EYE, 6: EYE_W}.get(c, SKIN)
    if r == 5 and c in (3, 4):
        return SKIN_D                     # 코 그늘
    if r == 6:
        return {0: HAIR, 7: HAIR, 2: HAIR, 3: GREY, 4: HAIR, 5: HAIR}.get(c, SKIN_D)  # 콧수염
    if r == 7:
        return GREY if c in (2, 5) else HAIR   # 희끗한 턱수염
    return SKIN_L if r == 1 else SKIN


def head_side(front_edge_right):
    def f(c, r, w, h):
        near_front = (c >= 6) if front_edge_right else (c <= 1)
        if r <= 2 or not near_front and r <= 5:
            return HAIR
        if r >= 6:
            return HAIR if near_front or r == 7 else (GREY if c % 3 == 0 else HAIR)
        return SKIN_D if c in (3, 4) and r == 4 else SKIN  # 귀
    return f


fill(8, 8, 8, 8, head_front)                       # 앞
fill(0, 8, 8, 8, head_side(True))                  # 오른쪽(앞이 이 면의 오른쪽 끝)
fill(16, 8, 8, 8, head_side(False))                # 왼쪽(앞이 이 면의 왼쪽 끝)
fill(24, 8, 8, 8, lambda c, r, w, h: GREY if (r == 7 and c % 3 == 1) else HAIR)  # 뒤
fill(8, 0, 8, 8, lambda c, r, w, h: HAIR)          # 위
fill(16, 0, 8, 8, lambda c, r, w, h: HAIR if r < 2 or r > 5 else SKIN_D)  # 아래(턱)

# ---------------------------------------------------------------- 모자 (바깥 겹) — 털 귀마개 모자
def hat_front(c, r, w, h):
    if r <= 1:
        return LEATHER if (c + r) % 4 else LEATHER_D
    if r == 2:
        return fur()
    if c in (0, 7) and r <= 6:
        return fur()                              # 귀마개 앞 끝
    return None


def hat_side(c, r, w, h):
    if r <= 1:
        return LEATHER if (c + r) % 3 else LEATHER_D
    if r <= 6 and 1 <= c <= 6:
        return fur()       # 늘어진 귀마개
    if r == 2:
        return FUR_D
    return None


def hat_back(c, r, w, h):
    if r <= 2:
        return LEATHER if (c + r) % 4 else LEATHER_D
    if r == 3:
        return fur()
    return None


fill(40, 8, 8, 8, hat_front)
fill(32, 8, 8, 8, hat_side)
fill(48, 8, 8, 8, hat_side)
fill(56, 8, 8, 8, hat_back)
fill(40, 0, 8, 8, lambda c, r, w, h: LEATHER_D if c in (3, 4) else LEATHER)  # 위 — 가운데 솔기
fill(48, 0, 8, 8, lambda c, r, w, h: None)


# ---------------------------------------------------------------- 몸 (기본 겹) — 외투
def coat(c, r, w, h, center=None):
    if r == 0:
        return SCARF if c % 3 else SCARF_D           # 목도리
    if r == 7:
        if center is not None and c in (center - 1, center):
            return BUCKLE
        return BELT
    if center is not None and c == center and 1 <= r <= 11 and r != 7:
        return COAT_D                                # 여밈 솔기
    if r >= 10:
        return COAT_D
    return COAT_L if r == 1 else COAT


fill(20, 20, 8, 12, lambda c, r, w, h: (SCARF_D if c in (2, 3) else None) if r in (1, 2) and c in (2, 3) else coat(c, r, w, h, center=4))
fill(16, 20, 4, 12, coat)                          # 오른쪽 옆
fill(28, 20, 4, 12, coat)                          # 왼쪽 옆
fill(32, 20, 8, 12, coat)                          # 뒤
fill(20, 16, 8, 4, lambda c, r, w, h: SCARF if r in (1, 2) else COAT)   # 위(어깨)
fill(28, 16, 8, 4, lambda c, r, w, h: COAT_D)      # 아래


# 목도리 끝이 앞으로 늘어진 것(기본 겹 위에 다시 칠함) — 앞면 x 2~3, 1~3줄
for r in (1, 2, 3):
    put(20 + 2, 20 + r, SCARF if r != 3 else SCARF_D)
    put(20 + 3, 20 + r, SCARF_D)

# ---------------------------------------------------------------- 몸 (바깥 겹) — 털 깃 · 밧줄 · 짐 꾸러미
def jacket_front(c, r, w, h):
    if r == 0:
        return fur()               # 털 깃
    # 어깨에 멘 밧줄 — 왼어깨(그림 오른쪽 위)에서 오른허리(그림 왼쪽 아래)로
    k = 7 - c
    if 1 <= r <= 7 and (r == k or r == k + 1):
        return ROPE if (r + c) % 2 else ROPE_D
    return None


def jacket_side(left):
    def f(c, r, w, h):
        if r == 0:
            return fur()
        if left and r == 1 and c == 1:
            return ROPE_D                            # 밧줄이 어깨를 넘어감
        return None
    return f


def jacket_back(c, r, w, h):
    if r == 0:
        return fur()
    if r in (1, 2) and 1 <= c <= 6:
        return BLANKET if (c + r) % 3 else SCARF_D   # 말아 둔 담요
    if 3 <= r <= 9 and 1 <= c <= 6:
        if r == 3 or c in (1, 6):
            return PACK_D
        if r == 5 and c in (3, 4):
            return LEATHER                           # 덮개 끈
        return PACK
    if r == 1 and c == 1:
        return ROPE_D
    return None


fill(20, 36, 8, 12, jacket_front)
fill(16, 36, 4, 12, jacket_side(False))
fill(28, 36, 4, 12, jacket_side(True))
fill(32, 36, 8, 12, jacket_back)
fill(20, 32, 8, 4, lambda c, r, w, h: fur() if r in (0, 3) or c in (0, 7) else None)
fill(28, 32, 8, 4, lambda c, r, w, h: None)


# ---------------------------------------------------------------- 팔 — 소매 · 장갑
def sleeve(c, r, w, h):
    if r >= 10:
        return GLOVE if r == 10 else GLOVE_D
    if r == 0:
        return COAT_L
    return COAT if r < 8 else COAT_D


def arm(x, y):
    """x, y = 그 팔의 위 면 왼쪽 위(오른팔 44,16 · 왼팔 36,48) — 위 · 아래 4x4, 옆 네 면 4x12."""
    fill(x, y, 4, 4, lambda c, r, w, h: COAT_L)              # 위
    fill(x + 4, y, 4, 4, lambda c, r, w, h: GLOVE_D)         # 아래(손)
    for face in range(4):
        fill(x - 4 + face * 4, y + 4, 4, 12, sleeve)


def cuff(x, y):
    """소매 바깥 겹 — 털 소매 끝(9줄)."""
    for face in range(4):
        fill(x - 4 + face * 4, y + 4, 4, 12, lambda c, r, w, h: fur() if r == 9 else None)


arm(44, 16)
arm(36, 48)
cuff(44, 32)
cuff(52, 48)


# ---------------------------------------------------------------- 다리 — 바지 · 장화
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


def boot_cuff(x, y):
    for face in range(4):
        fill(x - 4 + face * 4, y + 4, 4, 12, lambda c, r, w, h: fur() if r == 7 else None)


legs(4, 16)
legs(20, 48)
boot_cuff(4, 32)
boot_cuff(4, 48)


# ---------------------------------------------------------------- 미리보기(앞 · 뒤, 바깥 겹을 위에 겹쳐 평평하게)
def preview(skin):
    def part(box):
        return skin.crop(box)

    def layer(canvas, base, over, at):
        canvas.alpha_composite(part(base), at)
        canvas.alpha_composite(part(over), at)

    front = Image.new('RGBA', (16, 32), (0, 0, 0, 0))
    layer(front, (8, 8, 16, 16), (40, 8, 48, 16), (4, 0))
    layer(front, (20, 20, 28, 32), (20, 36, 28, 48), (4, 8))
    layer(front, (44, 20, 48, 32), (44, 36, 48, 48), (0, 8))     # 오른팔(그림 왼쪽)
    layer(front, (36, 52, 40, 64), (52, 52, 56, 64), (12, 8))    # 왼팔
    layer(front, (4, 20, 8, 32), (4, 36, 8, 48), (4, 20))        # 오른다리
    layer(front, (20, 52, 24, 64), (4, 52, 8, 64), (8, 20))      # 왼다리

    back = Image.new('RGBA', (16, 32), (0, 0, 0, 0))
    layer(back, (24, 8, 32, 16), (56, 8, 64, 16), (4, 0))
    layer(back, (32, 20, 40, 32), (32, 36, 40, 48), (4, 8))
    layer(back, (44, 52, 48, 64), (60, 52, 64, 64), (0, 8))      # 왼팔(뒤에서 보면 그림 왼쪽)
    layer(back, (52, 20, 56, 32), (52, 36, 56, 48), (12, 8))     # 오른팔
    layer(back, (28, 52, 32, 64), (12, 52, 16, 64), (4, 20))     # 왼다리
    layer(back, (12, 20, 16, 32), (12, 36, 16, 48), (8, 20))     # 오른다리

    side = Image.new('RGBA', (8, 32), (0, 0, 0, 0))              # 왼쪽 옆(앞이 그림 오른쪽 아님 — 몸 왼쪽 면)
    layer(side, (16, 8, 24, 16), (48, 8, 56, 16), (0, 0))
    layer(side, (40, 52, 44, 64), (56, 52, 60, 64), (2, 8))
    layer(side, (24, 52, 28, 64), (8, 52, 12, 64), (2, 20))

    s = 12
    sheet = Image.new('RGBA', (16 * s * 2 + 8 * s + 4 * s * 4, 32 * s + 4 * s * 2), (54, 62, 58, 255))
    sheet.alpha_composite(front.resize((16 * s, 32 * s), Image.NEAREST), (4 * s, 4 * s))
    sheet.alpha_composite(back.resize((16 * s, 32 * s), Image.NEAREST), (16 * s + 8 * s, 4 * s))
    sheet.alpha_composite(side.resize((8 * s, 32 * s), Image.NEAREST), (32 * s + 12 * s, 4 * s))
    os.makedirs(os.path.dirname(PREVIEW), exist_ok=True)
    sheet.save(PREVIEW)
    print('미리보기', PREVIEW)


if __name__ == '__main__':
    if '--preview' not in sys.argv:
        os.makedirs(os.path.dirname(OUT), exist_ok=True)
        img.save(OUT)
        print('스킨', OUT)
    preview(Image.open(OUT).convert('RGBA'))
