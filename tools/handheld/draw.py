# -*- coding: utf-8 -*-
"""손에 드는 코스메틱 — 우산, 깃발 8종. 텍스처·모델 생성 + 미리보기.

    cd tools/handheld
    python draw.py       # textures/, model/, preview_*.png 생성
    python install.py    # src/main/resources 로 복사

보이는 방식:
  - 3인칭(남이 볼 때): 3D 모델. 우산은 머리 위로 펼쳐지고, 깃발은 머리 위에서 펄럭인다.
  - 1인칭·인벤토리·바닥·액자: 평면 그림(16x16). 1인칭에서 3D 로 들면 화면을 다 가린다.

3인칭 배치 (바닐라 item/generated 기준):
  회전 [0,0,0] 이면 모델 +y 가 위를 향한다(사과를 들면 똑바로 서 있는 것과 같다).
  손 위치는 모델 중심(8,8,8)에서 translation 만큼 옮긴 곳. 그래서 "손잡이 y" 를 손에 맞추려면
  translation_y = 8 - 손잡이 y. 우산 천은 손에서 22픽셀(1.4칸) 위 — 서 있을 때 머리 위 반 칸쯤.
  게임에서 보고 높이가 어긋나면 GRIP_Y / 각 모델의 THIRD_PERSON 값만 고치면 된다.
"""
import json
import math
import pathlib

from PIL import Image, ImageDraw

HERE = pathlib.Path(__file__).resolve().parent
TEX = HERE / 'textures'
MODEL = HERE / 'model'
TEX.mkdir(exist_ok=True)
MODEL.mkdir(exist_ok=True)

ALL_FACES = ('north', 'east', 'south', 'west', 'up', 'down')
S = 16      # 아이콘 슈퍼샘플


def rgba(c, a=255):
    return tuple(c) + (a,)


def shade(c, k):
    return tuple(max(0, min(255, int(v * k))) for v in c)


def downsample(big, size=16, threshold=0.45):
    """슈퍼샘플 캔버스 → 칸마다 가장 넓은 색(충분히 덮였을 때만)."""
    out = Image.new('RGBA', (size, size), (0, 0, 0, 0))
    bp = big.load()
    k = big.size[0] // size
    for y in range(size):
        for x in range(size):
            counts = {}
            for yy in range(y * k, (y + 1) * k):
                for xx in range(x * k, (x + 1) * k):
                    c = bp[xx, yy]
                    if c[3]:
                        counts[c] = counts.get(c, 0) + 1
            if counts and sum(counts.values()) >= k * k * threshold:
                out.putpixel((x, y), max(counts.items(), key=lambda t: t[1])[0])
    return out


def box(frm, to, uvs, texture='#tex', faces=ALL_FACES):
    """uvs: 면 이름 → uv, 또는 모든 면에 같은 uv."""
    return {
        'from': [round(v, 3) for v in frm],
        'to': [round(v, 3) for v in to],
        'faces': {f: {'uv': uvs[f] if isinstance(uvs, dict) else uvs, 'texture': texture}
                  for f in faces if not isinstance(uvs, dict) or f in uvs},
    }


# ================================================================== 공통 3인칭 display
def third_person(translation_y, scale=1.0, forward=0.0):
    right = {'rotation': [0, 0, 0], 'translation': [0, translation_y, forward], 'scale': [scale] * 3}
    left = {'rotation': [0, 0, 0], 'translation': [0, translation_y, forward], 'scale': [scale] * 3}
    return {'thirdperson_righthand': right, 'thirdperson_lefthand': left}


# ================================================================== 우산
# 빨강·하양 네 조각 파라솔. 천은 네모 층 네 개를 계단처럼 쌓은 돔(마인크래프트다운 둥근 모양).
# 앞뒤(north·south)가 빨강, 좌우가 하양 — 위에서 보면 X 자로 나뉜다. 처음엔 여덟 조각이었는데
# 네모 층 위에서 대각선 경계가 계단처럼 깨져 체크무늬로 어지럽게 보였다.
UMB_A = (214, 44, 52)       # 빨강
UMB_B = (244, 240, 232)     # 하양
UMB_WOOD = (122, 84, 46)
UMB_METAL = (190, 190, 198)
GRIP_Y = 2.0                # 손이 쥐는 높이(모델 좌표)
CANOPY = [                  # (반폭, 아래, 위)
    (14.0, 24.0, 25.2),
    (11.5, 25.2, 26.6),
    (8.5, 26.6, 28.0),
    (5.0, 28.0, 29.2),
]


def umbrella_texture():
    """32x32. (0,0)~(16,16) 윗면 X 네 조각 / (16,0) 빨강 / (16,4) 하양 / (16,8) 나무 / (16,12) 쇠."""
    im = Image.new('RGBA', (32, 32), (0, 0, 0, 0))
    px = im.load()
    for y in range(16):
        for x in range(16):
            dx, dz = x + 0.5 - 8, y + 0.5 - 8
            px[x, y] = rgba(UMB_A if abs(dz) >= abs(dx) else UMB_B)
    for x in range(16):
        for y in range(4):
            px[16 + x, y] = rgba(UMB_A)
            px[16 + x, 4 + y] = rgba(UMB_B)
            px[16 + x, 8 + y] = rgba(UMB_WOOD)
            px[16 + x, 12 + y] = rgba(UMB_METAL)
    return im


def umbrella_elements():
    top = [0, 0, 8, 8]                       # 32 텍스처라 uv 는 절반
    red, white = [8.5, 0.5, 15.5, 1.5], [8.5, 2.5, 15.5, 3.5]
    wood = [8.5, 4.5, 15.5, 5.5]
    metal = [8.5, 6.5, 15.5, 7.5]
    els = []
    for half, lo, hi in CANOPY:
        uvs = {'north': red, 'south': red, 'east': white, 'west': white, 'up': top, 'down': top}
        els.append(box([8 - half, lo, 8 - half], [8 + half, hi, 8 + half], uvs))
    # 꼭지 · 대 · 갈고리 손잡이
    els.append(box([7.5, 29.2, 7.5], [8.5, 30.6, 8.5], metal))
    els.append(box([7.5, GRIP_Y - 1, 7.5], [8.5, 24.0, 8.5], metal))
    els.append(box([7.4, GRIP_Y - 3, 7.4], [8.6, GRIP_Y + 3, 8.6], wood))          # 손잡이
    els.append(box([8.6, GRIP_Y - 3, 7.4], [11.0, GRIP_Y - 1.8, 8.6], wood))       # 갈고리 가로
    els.append(box([9.8, GRIP_Y - 1.8, 7.4], [11.0, GRIP_Y + 0.2, 8.6], wood))     # 갈고리 끝
    return els


def umbrella_icon():
    """픽셀을 직접 찍는다 — 슈퍼샘플로 줄이면 갈고리가 뭉개졌다."""
    im = Image.new('RGBA', (16, 16), (0, 0, 0, 0))
    px = im.load()
    # 천: 반원 돔 (가로 1~14, 세로 1~6). 네 줄 번갈아, 맨 아랫줄은 물결 모양 끝단.
    for y in range(1, 8):
        for x in range(16):
            dx, dy = (x + 0.5 - 8) / 7.2, (y + 0.5 - 7.2) / 6.2
            if dy > 0 or dx * dx + dy * dy > 1:
                continue
            band = 0 if x < 4 else 1 if x < 8 else 2 if x < 12 else 3
            color = UMB_A if band % 2 == 0 else UMB_B
            if y == 6:
                if x % 4 == 3:            # 조각 사이 끝단이 살짝 올라간다
                    continue
                color = shade(color, 0.8)
            elif x in (4, 8, 12) and y > 2:
                color = shade(color, 0.9)
            px[x, y] = rgba(color)
    px[7, 0] = rgba(UMB_METAL)
    px[8, 0] = rgba(shade(UMB_METAL, 0.8))
    # 대
    for y in range(7, 13):
        px[7, y] = rgba(UMB_METAL)
        px[8, y] = rgba(shade(UMB_METAL, 0.75))
    # 갈고리 손잡이
    for x, y in ((7, 13), (8, 13), (7, 14), (8, 14), (9, 15), (10, 15), (11, 14), (11, 13)):
        px[x, y] = rgba(UMB_WOOD if (x, y) not in ((8, 13), (8, 14)) else shade(UMB_WOOD, 0.8))
    px[8, 15] = rgba(shade(UMB_WOOD, 0.8))
    return im


# ================================================================== 깃발
# 대를 들고 머리 위에서 천이 펄럭인다. 천은 얇은 판 하나에 애니메이션 텍스처 — 물결 음영이
# 흘러가고 끝자락이 출렁인다. 색은 바람개비와 같은 빨주노초파남보 + 무지개(줄무늬).
FLAG_COLORS = {
    'red': ('빨간 깃발', (230, 64, 64)),
    'orange': ('주황 깃발', (240, 150, 50)),
    'yellow': ('노란 깃발', (240, 214, 60)),
    'green': ('초록 깃발', (110, 200, 70)),
    'blue': ('파란 깃발', (80, 150, 240)),
    'indigo': ('남색 깃발', (90, 100, 210)),
    'purple': ('보라 깃발', (170, 90, 220)),
}
RAINBOW = [(230, 64, 64), (240, 150, 50), (240, 214, 60), (110, 200, 70),
           (80, 150, 240), (90, 100, 210), (170, 90, 220)]
FLAG_FRAMES = 8
POLE = (150, 110, 64)
FINIAL = (240, 200, 70)
CLOTH_W, CLOTH_H = 16, 10          # 모델 좌표 — 대 옆으로 1칸, 아래로 0.6칸
POLE_TOP = 30.0


def cloth_color(key, x, y):
    if key == 'rainbow':
        return RAINBOW[min(6, int(y / (CLOTH_H / 7)))]
    return FLAG_COLORS[key][1]


def flag_frames(key):
    """16x16 프레임들. 윗부분 10줄이 천이다. 물결 = 밝기 줄무늬가 오른쪽으로 흐르고 끝이 출렁인다."""
    frames = []
    for f in range(FLAG_FRAMES):
        phase = 2 * math.pi * f / FLAG_FRAMES
        im = Image.new('RGBA', (16, 16), (0, 0, 0, 0))
        px = im.load()
        for x in range(16):
            amp = x / 15.0                                    # 대 쪽은 고정, 끝으로 갈수록 크게
            wave = math.sin(x * 0.75 - phase)
            k = 1.0 + 0.16 * wave * (0.3 + amp)
            sag = amp * 1.2 * (0.5 + 0.5 * math.sin(x * 0.75 - phase + 1.2))
            for y in range(CLOTH_H):
                # 끝자락은 위아래로 출렁여서 모서리 몇 칸이 비어 보인다
                if x >= 12 and (y < sag - 0.3 or y > CLOTH_H - 1 - (1.2 * amp - sag) + 0.3):
                    continue
                px[x, y] = rgba(shade(cloth_color(key, x, y), k))
        frames.append(im)
    strip = Image.new('RGBA', (16, 16 * FLAG_FRAMES))
    for i, fr in enumerate(frames):
        strip.paste(fr, (0, 16 * i))
    return strip, frames


def flag_parts_texture():
    """대·꼭지 색 (16x16)."""
    im = Image.new('RGBA', (16, 16), (0, 0, 0, 0))
    ImageDraw.Draw(im).rectangle([0, 0, 7, 15], fill=rgba(POLE))
    ImageDraw.Draw(im).rectangle([8, 0, 15, 15], fill=rgba(FINIAL))
    return im


def flag_elements():
    pole_uv, finial_uv = [1, 1, 6, 15], [9, 1, 14, 15]
    cloth_uv = [0, 0, 16, CLOTH_H]
    els = [
        box([7.5, GRIP_Y - 2, 7.5], [8.5, POLE_TOP, 8.5], pole_uv, texture='#parts'),
        box([7.2, POLE_TOP, 7.2], [8.8, POLE_TOP + 1.6, 8.8], finial_uv, texture='#parts'),
        # 천: 두께 없는 판 — 앞뒤 두 면만. 대 바로 옆에서 +x 로 뻗는다.
        box([8.5, POLE_TOP - CLOTH_H, 8.0], [8.5 + CLOTH_W, POLE_TOP, 8.0],
            {'north': cloth_uv, 'south': [16, 0, 0, CLOTH_H]}, texture='#cloth'),
    ]
    return els


def flag_icon(key):
    big = Image.new('RGBA', (16 * S, 16 * S), (0, 0, 0, 0))
    d = ImageDraw.Draw(big)
    d.rectangle([3 * S, 1.5 * S, 4 * S, 15 * S], fill=rgba(POLE))              # 대
    d.rectangle([2.7 * S, 0.5 * S, 4.3 * S, 1.8 * S], fill=rgba(FINIAL))       # 꼭지
    for X in range(4 * S, 15 * S):
        x = (X / S - 4) / 11 * 15                     # 천 좌표 0~15
        wave = math.sin(x * 0.75)
        top = 2 * S + wave * 0.5 * S * (x / 15)
        bottom = top + 8 * S
        for Y in range(int(top), int(bottom)):
            y = (Y - top) / (8 * S) * CLOTH_H
            k = 1.0 + 0.14 * wave
            big.putpixel((X, Y), rgba(shade(cloth_color(key, x, y), k)))
    return downsample(big)


# ================================================================== 모델 쓰기
def write(name, model):
    (MODEL / (name + '.json')).write_text(json.dumps(model, indent=2) + '\n', encoding='utf-8', newline='\n')


def main():
    # 우산
    umb_tex = umbrella_texture()
    umb_tex.save(TEX / 'umbrella.png')
    umbrella_icon().save(TEX / 'umbrella_icon.png')
    umb = umbrella_elements()
    write('umbrella', {
        'textures': {'tex': 'log_servermod:item/umbrella', 'particle': 'log_servermod:item/umbrella'},
        'elements': umb,
        'display': third_person(8 - GRIP_Y),
    })
    write('umbrella_icon', {'parent': 'minecraft:item/handheld',
                            'textures': {'layer0': 'log_servermod:item/umbrella_icon'}})

    # 깃발
    parts = flag_parts_texture()
    parts.save(TEX / 'flag_parts.png')
    flags = {}
    for key in list(FLAG_COLORS) + ['rainbow']:
        strip, frames = flag_frames(key)
        strip.save(TEX / ('flag_%s_cloth.png' % key))
        flag_icon(key).save(TEX / ('flag_%s.png' % key))
        write('flag_%s_3d' % key, {
            'textures': {'cloth': 'log_servermod:item/flag_%s_cloth' % key,
                         'parts': 'log_servermod:item/flag_parts',
                         'particle': 'log_servermod:item/flag_%s' % key},
            'elements': flag_elements(),
            'display': third_person(8 - GRIP_Y),
        })
        write('flag_%s' % key, {'parent': 'minecraft:item/handheld',
                                'textures': {'layer0': 'log_servermod:item/flag_%s' % key}})
        flags[key] = frames

    # ---- 미리보기
    import importlib.util
    spec = importlib.util.spec_from_file_location('headwear', HERE.parent / 'headwear' / 'draw.py')
    hw = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(hw)

    sheet = Image.new('RGBA', (330 * 3 + 10 + 200, 700), (54, 57, 63, 255))
    views = [(-35, 25), (0, 4), (-90, 10)]
    for j, (yaw, pitch) in enumerate(views):
        sheet.alpha_composite(hw.render(umb, {'#tex': umb_tex}, yaw, pitch, zoom=7, center=(8, 16, 8)),
                              (10 + j * 330, 10))
        sheet.alpha_composite(hw.render(flag_elements(), {'#cloth': flags['rainbow'][2], '#parts': parts},
                                        yaw, pitch, zoom=7, center=(12, 16, 8)), (10 + j * 330, 350))
    sheet.alpha_composite(umbrella_icon().resize((160, 160), Image.NEAREST), (1010, 90))
    sheet.alpha_composite(flag_icon('rainbow').resize((160, 160), Image.NEAREST), (1010, 430))
    sheet.convert('RGB').save(HERE / 'preview_handheld.png')

    icons = Image.new('RGBA', (8 * 90 + 10, 100), (54, 57, 63, 255))
    for i, key in enumerate(list(FLAG_COLORS) + ['rainbow']):
        icons.alpha_composite(flag_icon(key).resize((80, 80), Image.NEAREST), (10 + i * 90, 10))
    icons.convert('RGB').save(HERE / 'preview_flag_icons.png')
    print('생성: textures/ model/ preview_*.png')


if __name__ == '__main__':
    main()
