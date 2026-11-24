"""/selftest storybox 로 뽑은 상자 파일 여러 개를 한 격자로 읽는다(2장 자리 고르기, 11-24).

    from boxes import Grid
    g = Grid('run/story_box_hill.txt', 'run/story_box_ridge_tent.txt')
    g.top(x, z) · g.stand((x, y, z)) · g.reach(start, carve=set()) · g.name((x, y, z))
걷기 규칙은 box_path.py 와 같다(한 칸 오르기 · 세 칸까지 내려가기 · 머리 위 두 칸).
"""
import collections
import pathlib

PASS = {'air', 'snow', 'glow_lichen', 'cave_air', 'short_grass', 'fern', 'dead_bush', 'tall_grass'}
BAD = {'pointed_dripstone', 'water', 'lava', 'powder_snow'}


class Grid:
    def __init__(self, *files):
        self.g = {}
        self.boxes = []
        for f in files:
            self._load(pathlib.Path(f))
        self.carved = set()   # 판 채우기로 비울 칸(시험해 보기)
        self.filled = {}      # 판 채우기로 채울 칸 → 이름

    def _load(self, path):
        lines = path.read_text(encoding='utf-8').splitlines()
        pal = {}
        for item in lines[-1].split()[1:]:
            c, n = item.split('=', 1)
            pal[c] = n
        i = 0
        while i < len(lines) and lines[i].startswith('box '):
            x0, y0, z0, x1, y1, z1 = map(int, lines[i].split()[1:])
            self.boxes.append((x0, y0, z0, x1, y1, z1))
            i += 1
            for y in range(y0, y1 + 1):
                assert lines[i] == f'y {y}', (path, lines[i])
                i += 1
                for z in range(z0, z1 + 1):
                    row = lines[i]
                    i += 1
                    for x in range(x0, x1 + 1):
                        self.g[(x, y, z)] = pal[row[x - x0]]

    def name(self, p):
        if p in self.filled:
            return self.filled[p]
        if p in self.carved:
            return 'air'
        return self.g.get(p, '?')

    def known(self, p):
        return p in self.g

    def passable(self, p):
        return self.name(p) in PASS

    def solid(self, p):
        n = self.name(p)
        return n not in PASS and n not in BAD and n != '?'

    def stand(self, p):
        x, y, z = p
        return self.passable(p) and self.passable((x, y + 1, z)) and self.solid((x, y - 1, z))

    def top(self, x, z, hi=320):
        """맨 위 단단한 칸 y(눈 한 겹 · 풀은 건너뜀). 모르면 None."""
        ys = [p[1] for p in self.g if p[0] == x and p[2] == z]
        if not ys:
            return None
        for y in range(min(hi, max(ys)), min(ys) - 1, -1):
            if not self.passable((x, y, z)) and self.name((x, y, z)) != '?':
                return y
        return None

    def sky(self, p):
        x, y, z = p
        yy = y
        while (x, yy, z) in self.g or (x, yy, z) in self.carved:
            if not self.passable((x, yy, z)):
                return False
            yy += 1
        return True

    def reach(self, start, limit=200000):
        seen = {start}
        q = collections.deque([start])
        while q and len(seen) < limit:
            x, y, z = q.popleft()
            for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1)):
                for dy in (1, 0, -1, -2, -3):
                    n = (x + dx, y + dy, z + dz)
                    if n in seen or not self.stand(n):
                        continue
                    if dy == 1 and not self.passable((x, y + 2, z)):
                        continue
                    if dy < 0 and not all(self.passable((x + dx, y + k, z + dz)) for k in range(dy + 1, 2)):
                        continue
                    seen.add(n)
                    q.append(n)
                    break
        return seen

    def path(self, start, goal_test, limit=300000):
        """start 에서 goal_test(칸) 를 만족하는 첫 칸까지 걷는 길(칸 목록). 없으면 None."""
        prev = {start: None}
        q = collections.deque([start])
        while q and len(prev) < limit:
            c = q.popleft()
            if goal_test(c):
                out = []
                while c is not None:
                    out.append(c)
                    c = prev[c]
                return out[::-1]
            x, y, z = c
            for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1)):
                for dy in (1, 0, -1, -2, -3):
                    n = (x + dx, y + dy, z + dz)
                    if n in prev or not self.stand(n):
                        continue
                    if dy == 1 and not self.passable((x, y + 2, z)):
                        continue
                    if dy < 0 and not all(self.passable((x + dx, y + k, z + dz)) for k in range(dy + 1, 2)):
                        continue
                    prev[n] = c
                    q.append(n)
                    break
        return None

    def nearest_stand(self, x, y, z, span=6):
        for dy in range(0, span):
            for s in (1, -1):
                p = (x, y + s * dy, z)
                if self.stand(p):
                    return p
        return None
