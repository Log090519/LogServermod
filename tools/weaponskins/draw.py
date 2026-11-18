"""무기 겉모습(10-24, PVP 코인 해금형) — 검 · 활 그림과 움직이는 프레임, 아이템 모델을 만들어 모드 자원에 넣는다.

- 검: 16x16 손그림(칼날 모양부터 테마마다 다르게 — 색만 바꾼 건 값어치가 없다).
- 활: 바닐라 활 네 장(쉬는 그림 + 당기는 그림 3장)에서 활대 · 손잡이 · 시위 · 화살을 갈라 활대는 테마 색과 무늬로,
  화살은 바닐라 그대로(쏘는 사람 화살이라).
- 움직이는 그림: 서리 · 벚꽃 · 해골은 빛이 손잡이에서 끝으로 흐르고(해골은 하늘색 영혼불 빛), 용암은 밝은 물결이 흐른다(.mcmeta 애니메이션).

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

# 11-18 사용자 "검이 자꾸 한쪽으로 치우쳐 보인다 · 다이아 검보다 조금 커 보인다": 넷 다 다시 그림.
# 바닐라 검처럼 칼날 축(x + y = 15, 왼쪽 아래 → 오른쪽 위) 기준 좌우 대칭 모양, 바닐라보다 한 칸 짧게 15x15(x 0~14 · y 1~15) 안에.
# 색은 바닐라처럼 왼쪽 위가 밝고 오른쪽 아래가 어둡다(모양만 대칭). sword() 가 대칭 · 칸을 검사한다.
# 설계 도우미(축 좌표로 그려 대칭을 보장): 처음엔 (u = x - y, v = x + y - 15) 로 그려 16줄로 옮겼다.
SWORDS = {
    # 서리 — 얼음 칼날 양옆에 끝 쪽으로 뻗은 얼음 가시 두 쌍, 눈송이 코등이(팔 끝이 갈라짐), 얼음 결정 손잡이 끝
    'frost': ({
        'O': (24, 52, 98), 'o': (12, 28, 60), 'W': (238, 252, 255), 'L': (172, 226, 252), 'M': (108, 182, 238),
        'D': (60, 116, 196), 'B': (88, 148, 222), 'b': (44, 86, 156), 'S': (222, 228, 240), 's': (150, 160, 182),
    }, [
        "................",
        "............OWW.",
        ".........W.OWLM.",
        ".........LOWLMo.",
        ".......W.OWLMo..",
        ".......LOWLMo...",
        "...L...OWDMoML..",
        "..LWO.OWDMo.....",
        "...OLOWDMoML....",
        "....OSDMo.......",
        "....BSso........",
        "...BBboMo.......",
        "..BDb..oLM......",
        "OOBb....M.......",
        "LWo.............",
        "OMo.............",
    ]),
    # 벚꽃 — 곧은 칼날, 다섯 잎 벚꽃 코등이(노란 술), 감은 손잡이, 꽃봉오리 손잡이 끝
    'cherry': ({
        'O': (60, 40, 52), 'o': (34, 22, 30), 'W': (250, 246, 250), 'L': (214, 210, 222), 'M': (160, 156, 172),
        'P': (255, 182, 214), 'p': (232, 120, 168), 'q': (176, 66, 116), 'R': (120, 38, 60), 'r': (74, 22, 38),
        'Y': (255, 226, 120),
    }, [
        "................",
        "............OWW.",
        "...........OWLM.",
        "..........OWLMo.",
        ".........OWLMo..",
        "........OWLMo...",
        ".......OWLMo....",
        "......OWLMo.....",
        "...pPqWLMo......",
        "...pPPYMo.......",
        "....PYpq........",
        "...rqppp........",
        "..rqr.qq........",
        "qpRr............",
        "PPq.............",
        "qpq.............",
    ]),
    # 용암(11-18 다시 그림 — "수요가 없다") — 녹은 용암 칼날(가운데 노랑 → 주황 → 붉은 테), 양날에 불꽃 혀, 흑요석 코등이에 흘러내린 용암, 용암 구슬 손잡이 끝
    'lava': ({
        'O': (36, 14, 20), 'o': (18, 6, 12), 'Y': (255, 236, 120), 'F': (255, 160, 32), 'f': (232, 92, 20), 'R': (176, 36, 18),
        'r': (110, 20, 14), 'K': (66, 40, 92), 'k': (36, 22, 54), 'G': (96, 92, 104),
    }, [
        "................",
        "............RFY.",
        "..........fRFYf.",
        "........F.RFYfr.",
        "........fRFYfr..",
        "......F.RFYfrR..",
        "......fRFYfr....",
        "...OO.RFYfrRf...",
        "...fKKFYfr......",
        "....KKFfrRf.....",
        "....Kfkk........",
        "...KRkkko.......",
        "..KRk..Ro.......",
        "OORk............",
        "FYo.............",
        "Rfo.............",
    ]),
    # 해골(11-18 다시 그림 — "수요가 없다") — 양 끝이 뼈 혹 두 개인 뼈 칼, 코등이 가운데 해골(눈은 영혼불), 양옆 갈비뼈
    'bone': ({
        'O': (70, 62, 50), 'o': (40, 34, 26), 'W': (252, 250, 238), 'L': (226, 220, 196), 'M': (186, 178, 150),
        'D': (140, 132, 108), 'k': (24, 20, 16), 'C': (96, 236, 244), 'c': (40, 150, 170),
    }, [
        "................",
        "...........WW...",
        "...........LL...",
        "..........OW.MM.",
        ".........OWLMDM.",
        "........OWDMo...",
        "....L..OWLMo....",
        "....W.OWDMo.....",
        "...LLOWLMo......",
        "...MWWLMo.......",
        "....CLCo........",
        "...DLkMMMD......",
        "WWDMo.DM........",
        "LLMo............",
        "..DM............",
        "..MM............",
    ]),
}


def sword(theme):
    pal, rows = SWORDS[theme]
    assert len(rows) == 16 and all(len(r) == 16 for r in rows), (theme, [len(r) for r in rows])
    filled = {(x, y) for y, row in enumerate(rows) for x, ch in enumerate(row) if ch != '.'}
    # 축 대칭((x, y) ↔ (15 - y, 15 - x)) · 15x15 안(맨 오른쪽 줄 · 맨 윗줄은 비움) — 치우쳐 보이지 않게(11-18)
    assert all((15 - y, 15 - x) in filled for (x, y) in filled), (theme, '축 대칭이 아님')
    assert all(x <= 14 and y >= 1 for (x, y) in filled), (theme, '15x15 밖')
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
    # 용암 · 해골은 11-18 새 검에 맞춤 — 용암은 녹은 활대, 해골은 뼈 활대에 영혼불 손잡이
    'lava': {'out': (36, 14, 20), 'light': (255, 160, 32), 'mid': (232, 92, 20), 'dark': (110, 20, 14),
             'grip': (66, 40, 92), 'grip2': (36, 22, 54), 'string': (255, 200, 60),
             'accent': (255, 236, 120), 'every': 3},
    'bone': {'out': (70, 62, 50), 'light': (252, 250, 238), 'mid': (214, 206, 180), 'dark': (40, 34, 26),
             'grip': (24, 20, 16), 'grip2': (96, 236, 244), 'string': (104, 96, 82),
             'accent': (186, 178, 150), 'every': 3},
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
                if role in ('light', 'mid'):
                    glow.add((x, y))
            elif role in ('light', 'mid', 'grip', 'grip2'):
                glow.add((x, y))
    return im, glow


# =========================
# 움직이는 그림
# =========================

SHINE = {'frost': (255, 255, 255), 'cherry': (255, 236, 246), 'bone': (150, 245, 255)}  # 해골은 영혼불 빛(11-18)
# 용암 물결 — 양수는 하얗게 달아오름, 음수는 식어 검붉게(한 바퀴 10프레임)
LAVA_WAVE = [0.0, 0.25, 0.5, 0.25, 0.0, -0.15, -0.3, -0.35, -0.3, -0.15]
LAVA_HOT = (255, 250, 210)
LAVA_DIM = (120, 24, 12)


def mix(a, b, t):
    return tuple(int(a[i] + (b[i] - a[i]) * t) for i in range(3))


def animate(theme, im, glow):
    """프레임을 세로로 쌓은 그림과 프레임 길이(틱)."""
    frames = []
    if theme == 'lava':
        # 밝은 물결이 칼날을 따라(x - y) 손잡이 → 끝으로 흐른다. 칸마다 제 색(가운데 노랑 · 주황 · 붉은 테)을 지킨 채
        # 밝아졌다 어두워진다(11-18 — 예전엔 한 줄을 한 색으로 칠해 층이 지워졌다)
        for f in range(len(LAVA_WAVE)):
            fr = im.copy()
            for (x, y) in glow:
                t = LAVA_WAVE[((x - y) - f) % len(LAVA_WAVE)]
                base = im.getpixel((x, y))[:3]
                fr.putpixel((x, y), (mix(base, LAVA_HOT, t) if t >= 0 else mix(base, LAVA_DIM, -t)) + (255,))
            frames.append(fr)
        frametime = 2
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
