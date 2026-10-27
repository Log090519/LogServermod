# -*- coding: utf-8 -*-
"""도전 공원(파쿠르) 예시안 생성기 — 10-27. 옛 부지 자리(x -80..-44, z 118..190, 땅 y69)에 쉬움 · 보통 · 어려움 세 코스.

    python tools/parkour/generate.py [시험 월드 폴더]

- 세 코스는 남북으로 나눈 세 띠에 하나씩. 광장 쪽(서쪽, x -79)에서 출발해 동쪽으로 가다 유턴, 더 높은 줄로 돌아와 광장 쪽에서 끝난다.
- 점프는 널리 알려진 자바판 한계 안에서만 고른다(달리기 점프: 평지 3칸 틈 · 1칸 위 2칸 틈 · 1칸 아래 3칸 틈).
  3칸 틈(4b)은 같은 방향으로 이어 뛴 다음(가속이 붙은 상태)에만, 방향을 튼 직후엔 2칸까지.
- 검사: 이어지지 않는 발판끼리(3칸 이상 건너뜀, 다른 줄 · 다른 코스) 닿을 수 있으면 실패로 보고한다.
- 결과: 시험 월드의 데이터팩 function parkour:build(블록), run/parkour/cameras.json(DevPreview parkour 촬영 자리).
  원본 월드는 건드리지 않는다 — 인자로 준 복사본(기본 run/saves/parkourtest)에만 쓴다.
"""
import json
import math
import pathlib
import random
import sys

ROOT = pathlib.Path(__file__).resolve().parents[2]
WORLD = pathlib.Path(sys.argv[1]) if len(sys.argv) > 1 else ROOT / 'run' / 'saves' / 'parkourtest'

X0, X1, Z0, Z1, GROUND = -80, -44, 118, 190, 69

# 난이도별 점프 표 — (높이 차, 틈) 후보와 가중치, 발판 크기, 체크포인트 간격, 높이 상한
TIERS = {
    'easy': {
        'name': '쉬움', 'pads': [2, 3], 'every': 7, 'top': 77, 'color': 'lime',
        'jumps': [((0, 1), 3), ((0, 2), 3), ((1, 1), 3), ((-1, 2), 1)],
        'block': 'lime_concrete', 'alt': 'green_concrete',
    },
    'normal': {
        'name': '보통', 'pads': [1, 1, 2], 'every': 6, 'top': 84, 'color': 'red',
        'jumps': [((0, 2), 3), ((0, 3), 2), ((1, 1), 2), ((1, 2), 2), ((-1, 3), 1), ((0.5, 2), 2)],
        'block': 'red_concrete', 'alt': 'white_concrete',
    },
    'hard': {
        'name': '어려움', 'pads': [1], 'every': 5, 'top': 90, 'color': 'yellow',
        'jumps': [((0, 3), 4), ((1, 2), 3), ((-1, 3), 1), ((0.5, 2), 2), ((0, 2), 1)],
        'block': 'white_concrete', 'alt': 'light_blue_concrete',
    },
}

# 띠: (난이도, 가는 줄 z, 돌아오는 줄 z, 시작 높이)
LANES = [('easy', 123, 133, 70), ('normal', 147, 159, 71), ('hard', 171, 185, 72)]


class Pad:
    def __init__(self, x, y, z, size, kind):
        self.x, self.y, self.z, self.size, self.kind = x, y, z, size, kind  # x, z = 작은 쪽 모서리, y = 윗면 블록

    def top(self):
        return self.y + (0.5 if self.kind in ('fence',) else 1.0)  # 서는 높이(울타리는 1.5칸)

    def cells(self):
        return [(self.x + i, self.z + j) for i in range(self.size) for j in range(self.size)]


def edge_gap(a, b):
    """두 발판 사이 수평 틈(블록 수) — 가까운 모서리끼리, 대각선이면 유클리드."""
    dx = max(0, max(a.x, b.x) - min(a.x + a.size, b.x + b.size))
    dz = max(0, max(a.z, b.z) - min(a.z + a.size, b.z + b.size))
    return math.hypot(dx, dz)


def reachable(a, b):
    """한계 점프로 a 에서 b 로 갈 수 있나(넉넉하게 — 검사용)."""
    dy = b.top() - a.top()
    gap = edge_gap(a, b)
    if dy > 1.25:
        return False
    if dy > 0.5:
        return gap <= 2.6
    if dy > -0.5:
        return gap <= 3.6
    return gap <= 3.6 + min(2, -dy) * 0.8


def course(tier, out_z, back_z, y0, rng):
    t = TIERS[tier]
    pads = [Pad(X0 + 1, y0, out_z - 1, 3, 'start')]
    last_dir = None

    def step(direction, dz_limit, allow_long=True):
        nonlocal last_dir
        prev = pads[-1]
        while True:
            (dy, gap), = rng.choices([j for j, _ in t['jumps']], weights=[w for _, w in t['jumps']])
            if gap >= 3 and (not allow_long or last_dir != direction):
                continue
            if prev.top() + dy > t['top'] or (dy < 0 and prev.y + dy < y0):
                continue
            break
        size = rng.choice(t['pads'])
        kind = 'fence' if dy == 0.5 else 'pad'
        if kind == 'fence':
            size = 1
        base_y = prev.y + (0 if dy == 0.5 else int(dy))
        if prev.kind == 'fence':
            base_y = prev.y + (1 if dy >= 0.5 else 0)
        if direction in ('+x', '-x'):
            sign = 1 if direction == '+x' else -1
            nx = prev.x + prev.size + gap if sign > 0 else prev.x - gap - size
            lateral = rng.choice([-1, 0, 0, 1]) if size > 1 or gap <= 2 else 0
            nz = min(max(prev.z + lateral, dz_limit[0]), dz_limit[1] - size + 1)
            pad = Pad(nx, base_y, nz, size, kind)
        else:
            nz = prev.z + prev.size + gap
            nx = prev.x + rng.choice([-1, 0, 0, 1]) if size > 1 else prev.x
            pad = Pad(nx, base_y, nz, size, kind)
        pads.append(pad)
        last_dir = direction
        return pad

    # 가는 줄: 동쪽 끝(x -50 쯤)까지
    while pads[-1].x + pads[-1].size < X1 - 6:
        step('+x', (out_z - 2, out_z + 2))
    # 유턴: 남쪽(+z)으로 돌아오는 줄까지 오르며
    while pads[-1].z + pads[-1].size < back_z - 1:
        step('+z', None, allow_long=False)
    # 돌아오는 줄: 서쪽 끝까지
    while pads[-1].x > X0 + 6:
        step('-x', (back_z - 2, back_z + 2))
    prev = pads[-1]
    pads.append(Pad(X0 + 1, prev.y, back_z - 1, 3, 'finish'))
    for i, p in enumerate(pads[1:-1], 1):
        if i % t['every'] == 0 and p.kind == 'pad':
            p.kind = 'checkpoint'
            p.size = max(p.size, 2)
    return pads


def check(courses):
    problems = []
    flat = [(name, i, p) for name, pads in courses.items() for i, p in enumerate(pads)]
    for name, pads in courses.items():
        for i in range(len(pads) - 1):
            if not reachable(pads[i], pads[i + 1]):
                problems.append(f'{name} {i}->{i + 1} 못 감(틈 {edge_gap(pads[i], pads[i + 1]):.1f}, 높이 {pads[i + 1].top() - pads[i].top():+.1f})')
    for na, i, a in flat:
        for nb, j, b in flat:
            if (na == nb and j - i < 3) or (na != nb and False):
                continue
            if na == nb and j < i:
                continue
            if reachable(a, b):
                problems.append(f'지름길: {na} {i} -> {nb} {j}')
    # 겹침
    seen = {}
    for name, i, p in flat:
        for c in p.cells():
            key = (c[0], p.y, c[1])
            if key in seen:
                problems.append(f'겹침 {name} {i} / {seen[key]}')
            seen[key] = f'{name} {i}'
    return problems


def build(courses):
    out = []
    # 부지 경계 · 빛 블록 치우고 눈 한 겹
    out.append(f'fill {X0} {GROUND} {Z0} {X1} {GROUND} {Z1} grass_block replace smooth_stone')
    out.append(f'fill {X0} {GROUND + 1} {Z0} {X1} {GROUND + 3} {Z1} air replace light')
    for y in range(GROUND + 1, 96):
        out.append(f'fill {X0} {y} {Z0} {X1} {y} {Z1} air')
    out.append(f'fill {X0} {GROUND + 1} {Z0} {X1} {GROUND + 1} {Z1} snow[layers=1] replace air')
    for name, pads in courses.items():
        t = TIERS[name]
        for i, p in enumerate(pads):
            if p.kind == 'start':
                block = 'emerald_block'
            elif p.kind == 'finish':
                block = 'gold_block'
            elif p.kind == 'checkpoint':
                block = 'glowstone'
            elif p.kind == 'fence':
                block = 'spruce_fence'
            else:
                block = t['block'] if i % 2 else t['alt']
            for (x, z) in p.cells():
                out.append(f'setblock {x} {p.y} {z} {block}')
            if p.kind in ('start', 'finish'):
                # 사탕 지팡이 기둥 둘 + 위 가로대(코스 색)
                for (x, z) in [(p.x - 1, p.z - 1), (p.x - 1, p.z + p.size)]:
                    for h in range(1, 5):
                        out.append(f'setblock {x} {p.y + h} {z} {"red_concrete" if h % 2 else "white_concrete"}')
                for z in range(p.z - 1, p.z + p.size + 1):
                    out.append(f'setblock {p.x - 1} {p.y + 5} {z} {t["color"]}_wool')
                out.append(f'setblock {p.x - 1} {p.y + 6} {p.z + 1} lantern')
            elif p.y > GROUND + 1:
                # 떠 있는 발판 아래 가문비 울타리 기둥(땅까지) — 어디가 길인지 멀리서도 보이게
                for y in range(GROUND + 1, p.y):
                    out.append(f'setblock {p.x} {y} {p.z} spruce_fence')
    return out


def cameras(courses):
    mid_x, mid_z = (X0 + X1) / 2, (Z0 + Z1) / 2
    shots = [
        {'shot': 'pk_1_plaza.png', 'x': X0 - 14, 'y': 82, 'z': mid_z, 'yaw': -90, 'pitch': 18},
        {'shot': 'pk_2_top.png', 'x': mid_x, 'y': 150, 'z': mid_z, 'yaw': 180, 'pitch': 90, 'ticks': 80},
        {'shot': 'pk_3_north_hill.png', 'x': mid_x, 'y': 88, 'z': Z0 - 12, 'yaw': 0, 'pitch': 25},
        {'shot': 'pk_4_east_hill.png', 'x': X1 + 10, 'y': 86, 'z': mid_z, 'yaw': 90, 'pitch': 18},
    ]
    for name, pads in courses.items():
        s = pads[0]
        shots.append({'shot': f'pk_start_{name}.png', 'x': s.x + 1.5, 'y': s.y + 2.62, 'z': s.z + 1.5, 'yaw': -90, 'pitch': 12})
        u = max(pads, key=lambda p: p.x)
        shots.append({'shot': f'pk_turn_{name}.png', 'x': u.x - 6, 'y': u.y + 6, 'z': u.z - 5, 'yaw': -45, 'pitch': 30})
    return shots


def main():
    rng = random.Random(1027)
    for attempt in range(200):
        courses = {name: course(name, oz, bz, y0, rng) for name, oz, bz, y0 in LANES}
        problems = check(courses)
        if not problems:
            break
    for name, pads in courses.items():
        jumps = len(pads) - 1
        cps = sum(p.kind == 'checkpoint' for p in pads)
        print(f'{TIERS[name]["name"]}: 점프 {jumps} · 체크포인트 {cps} · 높이 {min(p.y for p in pads)}~{max(p.y for p in pads)}')
    print('시도', attempt + 1, '· 문제', len(problems))
    for p in problems[:20]:
        print(' ', p)
    pack = WORLD / 'datapacks' / 'parkour'
    (pack / 'data' / 'parkour' / 'function').mkdir(parents=True, exist_ok=True)
    (pack / 'pack.mcmeta').write_text(json.dumps({'pack': {'description': '도전 공원 예시안', 'min_format': 107, 'max_format': 107}}), encoding='utf-8')
    lines = build(courses)
    (pack / 'data' / 'parkour' / 'function' / 'build.mcfunction').write_text('\n'.join(lines) + '\n', encoding='utf-8')
    cam = ROOT / 'run' / 'parkour'
    cam.mkdir(parents=True, exist_ok=True)
    (cam / 'cameras.json').write_text(json.dumps(cameras(courses), ensure_ascii=False, indent=1), encoding='utf-8')
    print('명령', len(lines), '줄 →', pack)


if __name__ == '__main__':
    main()
