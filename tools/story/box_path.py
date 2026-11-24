"""run/story_box.txt(/selftest storybox) 에서 걸어갈 수 있는 칸 찾기 — 모험 모드라 블록을 못 놓으니 길이 이어지는지 본다.

사용: python tools/story/box_path.py x y z      (출발 칸 = 발이 있는 칸)
  → 닿는 칸 수, 하늘이 막힌(동굴 안) 닿는 칸, 층별 닿는 칸 그림(run/story_reach.txt)
걷기: 옆 칸으로 한 칸 오르기 · 같은 높이 · 세 칸까지 내려가기. 머리 위 두 칸이 비어야 함.
"""
import collections
import pathlib
import sys

ROOT = pathlib.Path(__file__).resolve().parents[2]
lines = (ROOT / 'run' / 'story_box.txt').read_text(encoding='utf-8').splitlines()
box = list(map(int, lines[0].split()[1:]))
x0, y0, z0, x1, y1, z1 = box
nx, nz = x1 - x0 + 1, z1 - z0 + 1
palette = {}
for item in lines[-1].split()[1:]:
    c, name = item.split('=', 1)
    palette[c] = name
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

PASS = {'air', 'snow', 'glow_lichen', 'cave_air', 'short_grass', 'fern', 'dead_bush'}


def passable(p):
    return grid.get(p, 'stone') in PASS


def solid(p):
    n = grid.get(p, 'stone')
    return n not in PASS and n not in ('pointed_dripstone', 'water', 'lava', 'powder_snow')


def stand(p):
    x, y, z = p
    return passable(p) and passable((x, y + 1, z)) and solid((x, y - 1, z))


def sky(p):
    x, y, z = p
    return all(passable((x, yy, z)) for yy in range(y, y1 + 1))


start = tuple(map(int, sys.argv[1:4]))
if not stand(start):
    # 가까운 설 수 있는 칸으로
    for dy in range(-4, 5):
        if stand((start[0], start[1] + dy, start[2])):
            start = (start[0], start[1] + dy, start[2])
            break
print('출발', start, '설 수 있음' if stand(start) else '못 섬')
seen = {start}
q = collections.deque([start])
while q:
    x, y, z = q.popleft()
    for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1)):
        for dy in (1, 0, -1, -2, -3):
            n = (x + dx, y + dy, z + dz)
            if n in seen or not stand(n):
                continue
            if dy == 1 and not passable((x, y + 2, z)):
                continue
            if dy < 0 and not all(passable((x + dx, y + k, z + dz)) for k in range(dy + 1, 2)):
                continue
            seen.add(n)
            q.append(n)
            break
cave = [p for p in seen if not sky(p)]
print('닿는 칸', len(seen), '· 하늘이 막힌 칸', len(cave))
if cave:
    ys = collections.Counter(p[1] for p in cave)
    print('동굴 안 닿는 칸 높이별', sorted(ys.items()))
    low = min(cave, key=lambda p: p[1])
    print('가장 낮은 동굴 칸', low)
out = []
for y in range(y1, y0 - 1, -1):
    cells = [p for p in seen if p[1] == y]
    if not cells:
        continue
    out.append(f'y {y} ({len(cells)})')
    for z in range(z0, z1 + 1):
        row = ''
        for x in range(x0, x1 + 1):
            p = (x, y, z)
            row += ('#' if not sky(p) else 'o') if p in seen else ('.' if passable(p) else ' ')
        out.append(f'{z:5} {row}')
(ROOT / 'run' / 'story_reach.txt').write_text('\n'.join(out), encoding='utf-8')
