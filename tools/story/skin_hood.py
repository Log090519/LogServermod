# -*- coding: utf-8 -*-
"""
검은 두건 스킨(64x64 플레이어 스킨) — 11-26 사용자 "검은 두건의 얼굴이 제대로 가려지지 않았고".
전에는 기본 몸에 검은 가죽 모자 · 갑옷을 입혀 얼굴이 그대로 보였다. 이제 얼굴은 두건 그늘로 덮인 어둠, 겉 층(모자 층)이
두건 테두리를 0.5픽셀 앞으로 내밀어 얼굴이 안쪽으로 꺼져 보이게 한다.

    python tools/story/skin_hood.py      # 스킨 + 앞 · 옆 · 뒤 미리보기

스킨: src/main/resources/assets/log_servermod/textures/entity/story/hood.png
(kr.servermod.story.StoryManager#makeWatcher — 프롤로그 창밖 사람 · 2장 용암 무대의 검은 두건)
미리보기: run/screenshots/hood_preview.png (git 밖)
"""
import os
import random

from PIL import Image

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
OUT = os.path.join(ROOT, 'src/main/resources/assets/log_servermod/textures/entity/story/hood.png')
PREVIEW = os.path.join(ROOT, 'run/screenshots/hood_preview.png')

rnd = random.Random(1126)

VOID = (8, 8, 10)          # 두건 안 그늘 — 얼굴 자리
VOID_L = (16, 15, 18)
CLOTH = (30, 29, 33)       # 검은 천
CLOTH_D = (20, 19, 23)
CLOTH_L = (44, 42, 48)     # 접힌 곳 빛
TRIM = (52, 48, 46)        # 두건 · 망토 가장자리 바느질
LEATHER = (46, 34, 26)
LEATHER_D = (34, 24, 18)
CLASP = (112, 104, 92)     # 망토 걸쇠(빛바랜 쇠)
GLOVE = (26, 22, 20)
BOOT = (24, 20, 18)
SOLE = (12, 10, 10)

img = Image.new('RGBA', (64, 64), (0, 0, 0, 0))


def jitter(c, amount=3):
    d = rnd.randint(-amount, amount)
    return tuple(max(0, min(255, v + d)) for v in c)


def fill(x0, y0, w, h, color_at):
    for r in range(h):
        for c in range(w):
            color = color_at(c, r, w, h)
            if color is not None:
                img.putpixel((x0 + c, y0 + r), color if len(color) == 4 else color + (255,))


def cloth(c, r, w, h):
    # 세로 주름 — 두 칸마다 조금 밝게 · 어둡게
    base = CLOTH_L if c % 3 == 1 and r % 4 != 0 else CLOTH_D if c % 3 == 2 else CLOTH
    return jitter(base)


# ---------------- 머리 (안쪽 층)
# 얼굴: 두건 그늘 — 가운데가 가장 어둡고 가장자리만 아주 조금 밝다. 눈 · 입 없음
def face(c, r, w, h):
    edge = c in (0, w - 1) or r == 0
    return jitter(VOID_L if edge else VOID, 1)


fill(8, 8, 8, 8, face)                 # 앞
fill(0, 8, 8, 8, cloth)                # 오른쪽
fill(16, 8, 8, 8, cloth)               # 왼쪽
fill(24, 8, 8, 8, cloth)               # 뒤
fill(8, 0, 8, 8, cloth)                # 위
fill(16, 0, 8, 8, lambda c, r, w, h: jitter(VOID))  # 아래(턱 밑 그늘)


# ---------------- 머리 (겉 층 = 두건)
def hood_front(c, r, w, h):
    # 테두리만: 위 두 줄 · 양옆 한 줄, 아래는 열림 — 가운데는 비워서 안쪽 그늘이 보인다
    if r <= 1:
        return jitter(TRIM if r == 1 else CLOTH)
    if c == 0 or c == w - 1:
        return jitter(TRIM)
    if r == 2 and c in (1, w - 2):
        return jitter(CLOTH)  # 이마 쪽 모서리 처짐
    return None


def hood_side(c, r, w, h):
    return jitter(CLOTH_L if r % 3 == 0 and c > 1 else CLOTH)


def hood_back(c, r, w, h):
    # 뒤로 늘어진 끝 — 가운데 접힘
    return jitter(CLOTH_D if c in (3, 4) else CLOTH)


fill(40, 8, 8, 8, hood_front)
fill(32, 8, 8, 8, hood_side)
fill(48, 8, 8, 8, hood_side)
fill(56, 8, 8, 8, hood_back)
fill(40, 0, 8, 8, lambda c, r, w, h: jitter(CLOTH if (c + r) % 4 else CLOTH_L))
# 겉 층 아래(턱 밑)는 비움 — 목 둘레로 그늘이 보이게


# ---------------- 몸 (안쪽 층 — 검은 옷 · 가죽 띠)
def body_front(c, r, w, h):
    if r == 7:
        return jitter(LEATHER)                # 허리띠
    if r == 7 and c in (3, 4):
        return jitter(CLASP)
    return jitter(CLOTH_D if c in (3, 4) else CLOTH)


fill(20, 20, 8, 12, body_front)
fill(16, 20, 4, 12, cloth)
fill(28, 20, 4, 12, cloth)
fill(32, 20, 8, 12, cloth)
fill(20, 16, 8, 4, cloth)
fill(28, 16, 8, 4, cloth)
img.putpixel((23, 27), CLASP + (255,))
img.putpixel((24, 27), CLASP + (255,))


# ---------------- 몸 (겉 층 — 망토: 앞은 가운데가 갈라져 열리고, 뒤는 통째로 덮는다)
def cloak_front(c, r, w, h):
    if r == 0:
        return jitter(TRIM) if c not in (3, 4) else None  # 목 둘레 깃
    if r == 1 and c in (2, 5):
        return CLASP + (255,)                             # 걸쇠
    if c <= 1 or c >= w - 2:
        return jitter(CLOTH if c in (0, w - 1) else CLOTH_L)
    return None


def cloak_back(c, r, w, h):
    return jitter(TRIM if r == h - 1 else CLOTH_D if c % 3 == 0 else CLOTH)


fill(20, 36, 8, 12, cloak_front)
fill(16, 36, 4, 12, lambda c, r, w, h: jitter(CLOTH))
fill(28, 36, 4, 12, lambda c, r, w, h: jitter(CLOTH))
fill(32, 36, 8, 12, cloak_back)
fill(20, 32, 8, 4, lambda c, r, w, h: jitter(CLOTH))      # 어깨 위


# ---------------- 팔 — 검은 소매 · 장갑
def sleeve(c, r, w, h):
    if r >= h - 3:
        return jitter(GLOVE)
    return jitter(CLOTH_L if r % 4 == 1 else CLOTH)


for x0, y0 in ((40, 16), (32, 48)):                       # 오른팔 · 왼팔(안쪽 층)
    fill(x0 + 4, y0, 4, 4, lambda c, r, w, h: jitter(CLOTH))   # 위
    fill(x0 + 8, y0, 4, 4, lambda c, r, w, h: jitter(GLOVE))   # 아래(손)
    for side in range(4):
        fill(x0 + side * 4, y0 + 4, 4, 12, sleeve)
for x0, y0 in ((40, 32), (48, 48)):                       # 소매 겉 층 — 넓은 소맷부리
    for side in range(4):
        fill(x0 + side * 4, y0 + 4, 4, 12, lambda c, r, w, h: jitter(CLOTH) if 5 <= r <= 8 else None)


# ---------------- 다리 — 검은 바지 · 장화, 겉 층은 망토 자락
def leg(c, r, w, h):
    if r >= h - 1:
        return jitter(SOLE)
    if r >= h - 4:
        return jitter(BOOT)
    return jitter(CLOTH_D if c == 1 else CLOTH)


for x0, y0 in ((0, 16), (16, 48)):
    fill(x0 + 4, y0, 4, 4, lambda c, r, w, h: jitter(CLOTH))
    fill(x0 + 8, y0, 4, 4, lambda c, r, w, h: jitter(SOLE))
    for side in range(4):
        fill(x0 + side * 4, y0 + 4, 4, 12, leg)
for x0, y0 in ((0, 32), (0, 48)):                        # 망토 자락 — 무릎 위까지, 끝은 바느질
    for side in range(4):
        fill(x0 + side * 4, y0 + 4, 4, 12,
             lambda c, r, w, h: (jitter(TRIM) if r == 5 else jitter(CLOTH)) if r <= 5 else None)


def preview():
    def part(box):
        return img.crop(box).resize(((box[2] - box[0]) * 8, (box[3] - box[1]) * 8), Image.NEAREST)

    sheet = Image.new('RGBA', (3 * 18 * 8, 34 * 8), (180, 190, 200, 255))

    def figure(ox, head, hat, body, jacket, arm_r, arm_l, leg_r, leg_l):
        def paste(box, at, over=None):
            p = part(box)
            sheet.alpha_composite(p, at)
            if over:
                sheet.alpha_composite(part(over), at)
        paste(head, (ox + 4 * 8, 0), hat)
        paste(body, (ox + 4 * 8, 8 * 8), jacket)
        paste(arm_r, (ox + 0, 8 * 8))
        paste(arm_l, (ox + 12 * 8, 8 * 8))
        paste(leg_r, (ox + 4 * 8, 20 * 8))
        paste(leg_l, (ox + 8 * 8, 20 * 8))

    figure(0, (8, 8, 16, 16), (40, 8, 48, 16), (20, 20, 28, 32), (20, 36, 28, 48),
           (44, 20, 48, 32), (36, 52, 40, 64), (4, 20, 8, 32), (20, 52, 24, 64))
    figure(18 * 8, (0, 8, 8, 16), (32, 8, 40, 16), (16, 20, 20, 32), (16, 36, 20, 48),
           (40, 20, 44, 32), (40, 20, 44, 32), (0, 20, 4, 32), (0, 20, 4, 32))
    figure(36 * 8, (24, 8, 32, 16), (56, 8, 64, 16), (32, 20, 40, 32), (32, 36, 40, 48),
           (52, 20, 56, 32), (44, 52, 48, 64), (12, 20, 16, 32), (28, 52, 32, 64))
    os.makedirs(os.path.dirname(PREVIEW), exist_ok=True)
    sheet.save(PREVIEW)


if __name__ == '__main__':
    os.makedirs(os.path.dirname(OUT), exist_ok=True)
    img.save(OUT)
    preview()
    print(OUT)
