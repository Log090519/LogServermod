"""무기 겉모습(10-24, PVP 코인 해금형) — 검 · 활 그림과 움직이는 프레임, 아이템 모델을 만들어 모드 자원에 넣는다.

- 검: 16x16 손그림(칼날 모양부터 테마마다 다르게 — 색만 바꾼 건 값어치가 없다).
- 활: 바닐라 활 네 장(쉬는 그림 + 당기는 그림 3장)에서 활대 · 손잡이 · 시위 · 화살을 갈라 활대는 테마 색과 무늬로,
  화살은 바닐라 그대로(쏘는 사람 화살이라).
- 움직이는 그림: 서리 · 벚꽃 · 해골은 빛이 손잡이에서 끝으로 흐르고, 용암은 금이 일렁인다(.mcmeta 애니메이션).

python tools/weaponskins/draw.py            → src/main/resources/assets/log_servermod/{textures,models,items}/.../skin/
python tools/weaponskins/draw.py --preview  → tools/weaponskins/preview_*.png (첫 프레임 크게)
"""
import json, os, sys, zipfile, io
from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
ASSETS = os.path.join(HERE, '..', '..', 'src', 'main', 'resources', 'assets', 'log_servermod')
CLIENT_JAR = os.path.expanduser('~/.gradle/caches/fabric-loom/26.2/minecraft-client.jar')

THEMES = ['frost', 'cherry', 'lava', 'bone']

# =========================
# 검(손그림)
# =========================

SWORDS = {
    # 서리 — 칼날 양옆에 얼음 조각 가시, 눈 결정 코등이
    'frost': ({
        'O': (24, 52, 98), 'o': (12, 28, 60), 'W': (238, 252, 255), 'L': (172, 226, 252), 'M': (108, 182, 238),
        'D': (60, 116, 196), 'S': (222, 228, 240), 's': (150, 160, 182), 'B': (88, 148, 222), 'b': (44, 86, 156),
    }, [
        "..............OO",
        ".............OWo",
        "........O...OWWo",
        ".........L.OWLMo",
        "..........OWLMo.",
        ".......O.OWLMDoL",
        "........LOWLMDo.",
        "..OO...OWLMDo.L.",
        ".OWLO.OWLMDo...o",
        "..OLWOWLMDo.....",
        "...OLWMDo.......",
        "...ObSDo........",
        "..ObBoOLo.......",
        ".ObBs..oWo......",
        "OObs....oo......",
        "OWo.............",
    ]),
    # 벚꽃 — 곧은 칼날, 분홍 벚꽃 코등이, 감은 손잡이 · 꽃 손잡이 끝
    'cherry': ({
        'O': (60, 40, 52), 'o': (34, 22, 30), 'W': (250, 246, 250), 'L': (214, 210, 222), 'M': (160, 156, 172),
        'P': (255, 182, 214), 'p': (232, 120, 168), 'q': (176, 66, 116), 'R': (120, 38, 60), 'r': (74, 22, 38),
        'Y': (255, 226, 120),
    }, [
        "..............OO",
        ".............OWo",
        "............OWLo",
        "...........OWLMo",
        "..........OWLMo.",
        ".........OWLMo..",
        "........OWLMo...",
        "....p.qOWLMo....",
        "...pPpPYMMo.....",
        "....qPYPpo......",
        "....pYPPq.......",
        "...rRqpPp.......",
        "..rRr.q.........",
        ".rRr............",
        "pPp.............",
        "qpq.............",
    ]),
    # 용암 — 흑요석 칼날에 용암 금, 검붉은 코등이
    'lava': ({
        'O': (20, 12, 30), 'o': (8, 4, 14), 'K': (58, 36, 82), 'k': (36, 22, 54), 'Y': (255, 230, 90),
        'F': (255, 150, 30), 'f': (214, 70, 16), 'R': (140, 28, 18), 'r': (78, 16, 12), 'G': (96, 92, 104),
    }, [
        ".............OOO",
        "............OKFO",
        "...........OKYKo",
        "..........OKFkKo",
        ".........OKkFko.",
        "........OKFkko..",
        "..OO...OKkYko...",
        "..ORO.OKFkko....",
        "...OROfkKko.....",
        "...ORRFko.......",
        "....ORfo........",
        "...GkrOro.......",
        "..GkG..oro......",
        "OOkG....oo......",
        "OFo.............",
        "ooo.............",
    ]),
    # 해골 — 뼈를 깎은 칼, 아랫날에 톱니 이빨, 뼈마디 코등이
    'bone': ({
        'O': (70, 62, 50), 'o': (40, 34, 26), 'W': (252, 250, 238), 'L': (226, 220, 196), 'M': (186, 178, 150),
        'D': (140, 132, 108), 'k': (24, 20, 16),
    }, [
        "..............OO",
        ".............OWO",
        "............OWLo",
        "...........OWLMo",
        "..........OWLMoW",
        ".........OWLMo.o",
        "........OWLMDoW.",
        ".......OWLMDo.o.",
        "..OO..OWLMDoW...",
        ".OWLO.OLMDo.o...",
        ".OLWLOLDo.......",
        "..OLMWDo........",
        "...OoDOo........",
        "..OMo.OWO.......",
        "OOMo...O........",
        "WkW.............",
    ]),
}


def sword(theme):
    pal, rows = SWORDS[theme]
    assert len(rows) == 16 and all(len(r) == 16 for r in rows), (theme, [len(r) for r in rows])
    im = Image.new('RGBA', (16, 16), (0, 0, 0, 0))
    glow = set()
    for y, row in enumerate(rows):
        for x, ch in enumerate(row):
            if ch == '.':
                continue
            im.putpixel((x, y), pal[ch] + (255,))
            # 빛이 지나갈 칸 = 테두리(O · o · k) 말고 전부 / 용암은 금(Y · F · f)만 일렁인다
            if theme == 'lava':
                if ch in 'YFf':
                    glow.add((x, y))
            elif ch not in 'Ook':
                glow.add((x, y))
    return im, glow


# =========================
# 활(바닐라에서)
# =========================

BOW_FRAMES = ['bow', 'bow_pulling_0', 'bow_pulling_1', 'bow_pulling_2']
# 당기는 그림의 화살대 — (k,k) · (k+1,k) 가 k 범위만큼(바닐라 그림을 칸별로 읽어 정함)
SHAFT = {'bow': range(0), 'bow_pulling_0': range(2, 10), 'bow_pulling_1': range(3, 11), 'bow_pulling_2': range(4, 12)}
ARROW_HEAD = {(255, 255, 255), (177, 177, 177), (216, 216, 216)}
ROLE = {(73, 54, 21): 'out', (137, 103, 39): 'light', (104, 78, 30): 'mid', (40, 30, 11): 'dark',
        (107, 107, 107): 'grip', (150, 150, 150): 'grip2', (68, 68, 68): 'string'}
BOWS = {
    'frost': {'out': (24, 52, 98), 'light': (190, 236, 255), 'mid': (110, 182, 238), 'dark': (14, 30, 64),
              'grip': (238, 252, 255), 'grip2': (150, 214, 250), 'string': (96, 140, 186),
              'accent': (255, 255, 255), 'every': 3},
    'cherry': {'out': (74, 30, 44), 'light': (176, 96, 112), 'mid': (130, 62, 80), 'dark': (46, 18, 28),
               'grip': (255, 182, 214), 'grip2': (255, 226, 120), 'string': (170, 110, 140),
               'accent': (255, 170, 205), 'every': 4},
    'lava': {'out': (20, 12, 30), 'light': (70, 44, 96), 'mid': (46, 28, 66), 'dark': (8, 4, 14),
             'grip': (214, 70, 16), 'grip2': (255, 200, 60), 'string': (176, 70, 22),
             'accent': (255, 150, 30), 'every': 3},
    'bone': {'out': (70, 62, 50), 'light': (250, 248, 234), 'mid': (214, 206, 180), 'dark': (40, 34, 26),
             'grip': (140, 132, 108), 'grip2': (24, 20, 16), 'string': (104, 96, 82),
             'accent': (170, 160, 132), 'every': 3},
}


def vanilla(name):
    with zipfile.ZipFile(CLIENT_JAR) as jar:
        return Image.open(io.BytesIO(jar.read(f'assets/minecraft/textures/item/{name}.png'))).convert('RGBA')


def bow(theme, frame):
    src = vanilla(frame)
    im = src.copy()
    shaft = {(k, k) for k in SHAFT[frame]} | {(k + 1, k) for k in SHAFT[frame]}
    t = BOWS[theme]
    glow = set()
    for y in range(16):
        for x in range(16):
            p = src.getpixel((x, y))
            if p[3] == 0 or p[:3] in ARROW_HEAD or (x, y) in shaft:
                continue
            role = ROLE.get(p[:3])
            if role is None:
                continue
            color = t[role]
            accent = role in ('light', 'mid') and (x + y) % t['every'] == 0
            if accent:
                color = t['accent']
            im.putpixel((x, y), color + (255,))
            if theme == 'lava':
                if accent or role in ('grip', 'grip2'):
                    glow.add((x, y))
            elif role in ('light', 'mid', 'grip', 'grip2'):
                glow.add((x, y))
    return im, glow


# =========================
# 움직이는 그림
# =========================

SHINE = {'frost': (255, 255, 255), 'cherry': (255, 236, 246), 'bone': (255, 255, 250)}
LAVA_CYCLE = [(255, 236, 120), (255, 196, 60), (255, 150, 30), (230, 96, 20), (196, 60, 16), (230, 96, 20), (255, 150, 30),
              (255, 196, 60)]


def mix(a, b, t):
    return tuple(int(a[i] + (b[i] - a[i]) * t) for i in range(3))


def animate(theme, im, glow):
    """프레임을 세로로 쌓은 그림과 프레임 길이(틱)."""
    frames = []
    if theme == 'lava':
        # 칼날을 따라(x - y) 색이 한 칸씩 밀려 흐르는 것처럼
        for f in range(len(LAVA_CYCLE)):
            fr = im.copy()
            for (x, y) in glow:
                fr.putpixel((x, y), LAVA_CYCLE[(x - y + f) % len(LAVA_CYCLE)] + (255,))
            frames.append(fr)
        frametime = 3
    else:
        # 빛 한 줄기가 손잡이(x - y 작음)에서 끝(큼)으로 지나가고 한동안 쉰다
        if not glow:
            return im, None
        s = [x - y for (x, y) in glow]
        lo, hi = min(s) - 2, max(s) + 2
        moving = 10
        for f in range(moving):
            c = lo + (hi - lo) * f / (moving - 1)
            fr = im.copy()
            for (x, y) in glow:
                d = abs((x - y) - c)
                t = 0.7 if d <= 0.6 else 0.35 if d <= 1.6 else 0
                if t:
                    fr.putpixel((x, y), mix(im.getpixel((x, y))[:3], SHINE[theme], t) + (255,))
            frames.append(fr)
        frames += [im.copy() for _ in range(22)]
        frametime = 2
    sheet = Image.new('RGBA', (16, 16 * len(frames)), (0, 0, 0, 0))
    for i, fr in enumerate(frames):
        sheet.paste(fr, (0, 16 * i))
    return sheet, frametime


# =========================
# 모델 · 아이템 정의
# =========================

def write_json(path, data):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, 'w', encoding='utf-8', newline='\n') as f:
        json.dump(data, f, indent=2)
        f.write('\n')


def write_texture(name, sheet, frametime):
    path = os.path.join(ASSETS, 'textures', 'item', 'skin', name + '.png')
    os.makedirs(os.path.dirname(path), exist_ok=True)
    sheet.save(path)
    meta = path + '.mcmeta'
    if frametime:
        write_json(meta, {'animation': {'frametime': frametime}})
    elif os.path.exists(meta):
        os.remove(meta)


def install():
    for theme in THEMES:
        im, glow = sword(theme)
        write_texture(f'{theme}_sword', *animate(theme, im, glow))
        write_json(os.path.join(ASSETS, 'models', 'item', 'skin', f'{theme}_sword.json'),
                   {'parent': 'minecraft:item/handheld', 'textures': {'layer0': f'log_servermod:item/skin/{theme}_sword'}})
        write_json(os.path.join(ASSETS, 'items', 'skin', f'{theme}_sword.json'),
                   {'model': {'type': 'minecraft:model', 'model': f'log_servermod:item/skin/{theme}_sword'}})

        for frame in BOW_FRAMES:
            name = f'{theme}_{frame}'
            im, glow = bow(theme, frame)
            write_texture(name, *animate(theme, im, glow))
            write_json(os.path.join(ASSETS, 'models', 'item', 'skin', name + '.json'),
                       {'parent': 'minecraft:item/' + frame, 'textures': {'layer0': f'log_servermod:item/skin/{name}'}})
        # 바닐라 활과 같은 당기기 조건(쓰는 중이면 당긴 정도로 0 · 1 · 2)
        model = lambda frame: {'type': 'minecraft:model', 'model': f'log_servermod:item/skin/{theme}_{frame}'}
        write_json(os.path.join(ASSETS, 'items', 'skin', f'{theme}_bow.json'), {'model': {
            'type': 'minecraft:condition', 'property': 'minecraft:using_item',
            'on_false': model('bow'),
            'on_true': {'type': 'minecraft:range_dispatch', 'property': 'minecraft:use_duration', 'scale': 0.05,
                        'entries': [{'threshold': 0.65, 'model': model('bow_pulling_1')},
                                    {'threshold': 0.9, 'model': model('bow_pulling_2')}],
                        'fallback': model('bow_pulling_0')},
        }})
    print('설치:', os.path.normpath(ASSETS))


def preview():
    BIG = 16
    rows = [[sword(t)[0] for t in THEMES]] + [[bow(t, f)[0] for t in THEMES] for f in ('bow', 'bow_pulling_2')]
    sheet = Image.new('RGBA', (len(THEMES) * (16 * BIG + 20) + 20, len(rows) * (16 * BIG + 20) + 20), (40, 42, 48, 255))
    for r, row in enumerate(rows):
        for c, im in enumerate(row):
            sheet.paste(im.resize((16 * BIG, 16 * BIG), Image.NEAREST), (20 + c * (16 * BIG + 20), 20 + r * (16 * BIG + 20)),
                        im.resize((16 * BIG, 16 * BIG), Image.NEAREST))
    sheet.save(os.path.join(HERE, 'preview_skins.png'))
    print('미리보기:', os.path.join(HERE, 'preview_skins.png'))


if __name__ == '__main__':
    preview() if '--preview' in sys.argv else install()
