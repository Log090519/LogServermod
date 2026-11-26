# -*- coding: utf-8 -*-
"""한겨울이 걸어갈 길 찾기(11-26 사용자 "한겨울이 직접 걸으면서 이동하고, 유저가 그걸 따라가는 식으로").

run/story_box.txt(/selftest storybox — 2장 판을 열어 동굴 · 소품까지 들어간 땅)에서 발 자리끼리 A* 로 길을 찾고,
곧게 걸어도 되는 곳은 줄여 꺾이는 점만 남긴다. 결과는 장 파일 주민 칸 "walk": {"path": [...]} 에 넣는다.

    python tools/story/walk_path.py            # 2장 구간 전부 → run/walk_paths.json + 그림 run/screenshots/walk_paths.png

걷기 규칙(플레이어도 따라올 수 있게): 옆 칸으로 한 칸 오르기 · 같은 높이 · 두 칸까지 내리기, 머리 위 두 칸이 비어야 함,
대각선은 양옆 칸도 지나갈 수 있어야 함. 가루눈 · 물 · 용암 · 보이지 않는 벽(구조물) 위는 안 밟는다.
"""
import heapq
import json
import math
import pathlib

ROOT = pathlib.Path(__file__).resolve().parents[2]

# 2장 구간: 이름, 출발 발 자리, 도착 발 자리(장 파일 주민 자리와 같게)
SEGMENTS = [
    ("tent_to_flag", (-1624.5, 163, 1873.5), (-1620.5, 164, 1788.5)),
    ("flag_to_trail", (-1620.5, 164, 1788.5), (-1637.5, 165, 1762.5)),
    ("trail_to_front", (-1637.5, 165, 1762.5), (-1640.5, 158, 1747.5)),
    ("front_to_cave", (-1640.5, 158, 1747.5), (-1656.5, 160, 1741.5)),
    ("cave_to_camp3", (-1656.5, 160, 1741.5), (-1713.5, 183, 1702.5)),  # 능선 — 잠든 몹 곁(SLEEPERS)
    ("cave_to_descent", (-1656.5, 160, 1741.5), (-1631.5, 164, 1773.5)),
]

# 2장 11단계 잠든 몹(장 파일 sleepers) — 능선 길은 이 몹들을 잇는 선을 따라가되 몸 가까이는 안 간다(웅크려 지나가면 안 깨는 거리 2.5칸보다 넉넉히)
SLEEPERS = [(-1650.5, 158, 1701.5), (-1669.5, 160, 1692.5), (-1675.5, 164, 1682.5), (-1688.5, 174, 1691.5),
            (-1702.5, 173, 1689.5), (-1707.5, 181, 1694.5)]
SLEEPER_KEEP = 4.2   # 이보다 가까이는 안 감
RIDGE_NEAR = 7.0     # 능선 선에서 이만큼 넘게 벗어나면 비싸게
RIDGE = [(-1643.5, 1744.5)] + [(s[0], s[2]) for s in SLEEPERS] + [(-1713.5, 1702.5)]

PASS = {'air', 'snow', 'glow_lichen', 'cave_air', 'short_grass', 'fern', 'dead_bush', 'black_carpet'}
NOT_GROUND = {'powder_snow', 'water', 'lava', 'barrier', 'iron_chain', 'spruce_fence', 'lantern', 'campfire', 'chest',
              'powder_snow_cauldron', 'barrel', 'pointed_dripstone'}


def load():
    lines = (ROOT / 'run' / 'story_box.txt').read_text(encoding='utf-8').splitlines()
    x0, y0, z0, x1, y1, z1 = map(int, lines[0].split()[1:])
    palette = dict(item.split('=', 1) for item in lines[-1].split()[1:])
    grid = {}
    i = 1
    for y in range(y0, y1 + 1):
        assert lines[i] == f'y {y}', lines[i]
        i += 1
        for z in range(z0, z1 + 1):
            row = lines[i]
            i += 1
            for x in range(x0, x1 + 1):
                grid[(x, y, z)] = palette[row[x - x0]]
    return grid, (x0, y0, z0, x1, y1, z1)


GRID, BOX = load()


def name(p):
    return GRID.get(p, 'stone')


def passable(p):
    return name(p) in PASS


def stand(x, y, z):
    """발이 (x, y, z) 칸에 설 수 있나 — 발 · 머리 칸이 비고, 아래가 밟을 수 있는 블록."""
    below = name((x, y - 1, z))
    return passable((x, y, z)) and passable((x, y + 1, z)) and below not in PASS and below not in NOT_GROUND


def neighbours(p):
    x, y, z = p
    for dx in (-1, 0, 1):
        for dz in (-1, 0, 1):
            if dx == 0 and dz == 0:
                continue
            for dy in (0, 1, -1, -2):
                nx, ny, nz = x + dx, y + dy, z + dz
                if not stand(nx, ny, nz):
                    continue
                if dy == 1 and not passable((x, y + 2, z)):
                    continue  # 오를 때 머리 위
                if dx and dz:
                    # 모서리 깎기 금지 — 양옆 칸도 지나갈 수 있어야
                    top = max(y, ny)
                    if not (passable((x + dx, top, z)) and passable((x + dx, top + 1, z))
                            and passable((x, top, z + dz)) and passable((x, top + 1, z + dz))):
                        continue
                cost = (1.414 if dx and dz else 1.0) + (0.6 if dy == 1 else 0.25 * -dy if dy < 0 else 0)
                # 가장자리(옆이 낭떠러지) 피하기 — 둘레에 설 곳이 적으면 조금 비싸게
                edge = sum(1 for ex, ez in ((1, 0), (-1, 0), (0, 1), (0, -1))
                           if not any(stand(nx + ex, ny + d, nz + ez) for d in (1, 0, -1, -2)))
                yield (nx, ny, nz), cost + 0.4 * edge
                break


def feet(at):
    x, y, z = math.floor(at[0]), int(round(at[1])), math.floor(at[2])
    for d in (0, 1, -1, 2, -2):
        if stand(x, y + d, z):
            return x, y + d, z
    raise SystemExit(f'설 수 없는 자리: {at}')


def seg_dist(p, a, b):
    ax, az = a
    bx, bz = b
    vx, vz = bx - ax, bz - az
    t = max(0.0, min(1.0, ((p[0] - ax) * vx + (p[1] - az) * vz) / (vx * vx + vz * vz or 1)))
    return math.dist(p, (ax + vx * t, az + vz * t))


def ridge_cost(p):
    """능선 구간 — 잠든 몹에 너무 가까우면 못 감(None), 능선 선에서 멀면 비싸게."""
    for sx, sy, sz in SLEEPERS:
        if abs(p[1] - sy) <= 4 and math.dist((p[0] + 0.5, p[2] + 0.5), (sx, sz)) < SLEEPER_KEEP:
            return None
    off = min(seg_dist((p[0] + 0.5, p[2] + 0.5), RIDGE[k], RIDGE[k + 1]) for k in range(len(RIDGE) - 1))
    return 0.6 * max(0.0, off - RIDGE_NEAR)


def astar(a, b, ridge=False):
    start, goal = feet(a), feet(b)
    frontier = [(0, start)]
    came = {start: None}
    cost = {start: 0}
    while frontier:
        _, cur = heapq.heappop(frontier)
        if cur == goal:
            break
        for nxt, step in neighbours(cur):
            if ridge:
                extra = ridge_cost(nxt)
                if extra is None:
                    continue
                step += extra
            c = cost[cur] + step
            if c < cost.get(nxt, 1e9):
                cost[nxt] = c
                came[nxt] = cur
                h = math.dist((nxt[0], nxt[2]), (goal[0], goal[2])) + abs(nxt[1] - goal[1]) * 0.5
                heapq.heappush(frontier, (c + h, nxt))
    if goal not in came:
        raise SystemExit(f'길 없음: {a} → {b}')
    out = [goal]
    while came[out[-1]] is not None:
        out.append(came[out[-1]])
    return out[::-1]


def straight(a, b):
    """a → b 를 곧게 걸어도 되나 — 지나는 칸마다 설 곳이 있고 높이가 한 번에 한 칸까지만 바뀐다."""
    n = int(max(abs(b[0] - a[0]), abs(b[2] - a[2])) * 3) + 1
    y = a[1]
    for i in range(1, n + 1):
        t = i / n
        x = a[0] + 0.5 + (b[0] - a[0]) * t
        z = a[2] + 0.5 + (b[2] - a[2]) * t
        cx, cz = math.floor(x), math.floor(z)
        for d in (0, 1, -1, -2):
            if stand(cx, y + d, cz) and (d != 1 or passable((cx, y + 2, cz))):
                y += d
                break
        else:
            return False
        # 옆으로 0.3칸 비켜서도 설 곳이 있어야(몸 너비)
        for ox, oz in ((0.3, 0), (-0.3, 0), (0, 0.3), (0, -0.3)):
            sx, sz = math.floor(x + ox), math.floor(z + oz)
            if not any(stand(sx, y + d, sz) for d in (0, 1, -1)):
                return False
    return abs(y - b[1]) <= 1


def near_sleeper(a, b):
    n = int(math.dist((a[0], a[2]), (b[0], b[2])) * 3) + 1
    for i in range(n + 1):
        t = i / n
        x, z = a[0] + 0.5 + (b[0] - a[0]) * t, a[2] + 0.5 + (b[2] - a[2]) * t
        for sx, sy, sz in SLEEPERS:
            if abs(a[1] - sy) <= 5 and math.dist((x, z), (sx, sz)) < SLEEPER_KEEP:
                return True
    return False


def simplify(cells, longest=9):
    out = [cells[0]]
    i = 0
    while i < len(cells) - 1:
        j = len(cells) - 1
        while j > i + 1 and (math.dist((cells[i][0], cells[i][2]), (cells[j][0], cells[j][2])) > longest
                             or not straight(cells[i], cells[j]) or near_sleeper(cells[i], cells[j])):
            j -= 1
        out.append(cells[j])
        i = j
    return out


def main():
    result = {}
    for label, a, b in SEGMENTS:
        cells = astar(a, b, ridge=label == 'cave_to_camp3')
        points = simplify(cells)
        result[label] = [[p[0] + 0.5, p[1], p[2] + 0.5] for p in points]
        length = sum(math.dist(cells[k], cells[k + 1]) for k in range(len(cells) - 1))
        near = min(math.dist((c[0] + 0.5, c[2] + 0.5), (sx, sz)) for c in cells for sx, sy, sz in SLEEPERS)
        print(f'{label}: 칸 {len(cells)} · 길이 {length:.0f} · 점 {len(points)} · 잠든 몹과 가장 가까이 {near:.1f}')
    (ROOT / 'run' / 'walk_paths.json').write_text(json.dumps(result, ensure_ascii=False, indent=1), encoding='utf-8')
    draw(result)


def draw(result):
    try:
        from PIL import Image, ImageDraw
    except ImportError:
        return
    x0, y0, z0, x1, y1, z1 = BOX
    scale = 4
    img = Image.new('RGB', ((x1 - x0 + 1) * scale, (z1 - z0 + 1) * scale), (0, 0, 0))
    px = img.load()
    for x in range(x0, x1 + 1):
        for z in range(z0, z1 + 1):
            top = None
            for y in range(y1, y0 - 1, -1):
                if name((x, y, z)) not in PASS:
                    top = y
                    break
            shade = 0 if top is None else int(60 + 190 * (top - y0) / (y1 - y0))
            block = name((x, top, z)) if top is not None else 'air'
            color = (shade, shade, min(255, shade + 30)) if block in ('snow_block', 'snow', 'powder_snow') \
                else (shade // 2 + 40, shade, shade // 2 + 40) if 'spruce' in block else (shade, shade // 2 + 30, shade // 3)
            if block == 'powder_snow':
                color = (200, 120, 200)
            for dx in range(scale):
                for dy in range(scale):
                    px[(x - x0) * scale + dx, (z - z0) * scale + dy] = color
    d = ImageDraw.Draw(img)
    colors = [(255, 60, 60), (255, 160, 40), (255, 240, 60), (60, 220, 90), (60, 180, 255), (210, 90, 255)]
    for k, (label, pts) in enumerate(result.items()):
        xy = [((p[0] - x0) * scale, (p[2] - z0) * scale) for p in pts]
        d.line(xy, fill=colors[k % len(colors)], width=2)
        for p in xy:
            d.ellipse((p[0] - 2, p[1] - 2, p[0] + 2, p[1] + 2), fill=colors[k % len(colors)])
    out = ROOT / 'run' / 'screenshots' / 'walk_paths.png'
    out.parent.mkdir(parents=True, exist_ok=True)
    img.save(out)


if __name__ == '__main__':
    main()
