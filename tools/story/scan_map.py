"""설산 훑기(run/story_scan.csv, /selftest storyscan) → 높이 지도 그림. 동굴은 빨강, 1장 자리 · 고른 자리 표시.

사용: python tools/story/scan_map.py [출력.png]
"""
import csv
import pathlib
import sys

from PIL import Image, ImageDraw

ROOT = pathlib.Path(__file__).resolve().parents[2]
rows = list(csv.DictReader(open(ROOT / 'run' / 'story_scan.csv', encoding='utf-8')))
xs = sorted({int(r['x']) for r in rows})
zs = sorted({int(r['z']) for r in rows})
step = xs[1] - xs[0]
S = 3  # 한 칸 = 3픽셀
W, H = len(xs) * S, len(zs) * S
lo = min(int(r['top']) for r in rows)
hi = max(int(r['top']) for r in rows)
img = Image.new('RGB', (W + 160, H), (20, 20, 24))
d = ImageDraw.Draw(img)


def px(x, z):
    return (x - xs[0]) // step * S, (z - zs[0]) // step * S


for r in rows:
    x, z, top = int(r['x']), int(r['z']), int(r['top'])
    t = (top - lo) / max(1, hi - lo)
    g = int(40 + 200 * t)
    color = (g, g, g)
    if 'water' in r['block'] or 'ice' in r['block']:
        color = (60, 90, 160)
    if 'lava' in r['block']:
        color = (230, 90, 20)
    cells = int(r['cave_cells'])
    if int(r['cave_top']):
        depth = top - int(r['cave_top'])
        k = min(1.0, cells / 30)
        color = (min(255, 120 + int(135 * k)), int(g * 0.35), int(g * 0.35)) if depth < 25 else (130, 60, 120)
    X, Z = px(x, z)
    d.rectangle([X, Z, X + S - 1, Z + S - 1], fill=color)

# 높이 선(10칸마다)
for r in rows:
    x, z, top = int(r['x']), int(r['z']), int(r['top'])
    if top % 10 == 0:
        X, Z = px(x, z)
        d.point((X + 1, Z + 1), fill=(255, 230, 120))

MARKS = [
    ('썰매 캠프', -1690, 1978, (120, 220, 255)),
    ('능선 중턱', -1628, 1921, (120, 220, 255)),
    ('마지막 캠프', -1620, 1788, (255, 80, 80)),
    ('남의 불', -1582, 1790, (255, 160, 60)),
]
extra = pathlib.Path(ROOT / 'run' / 'story_marks.txt')
if extra.exists():
    for line in extra.read_text(encoding='utf-8').splitlines():
        p = line.split()
        if len(p) >= 3:
            MARKS.append((p[0], int(p[1]), int(p[2]), (120, 255, 120)))
for name, x, z, c in MARKS:
    X, Z = px(x, z)
    d.ellipse([X - 4, Z - 4, X + 4, Z + 4], outline=c, width=2)
    d.text((X + 6, Z - 6), name.encode('ascii', 'ignore').decode() or '*', fill=c)

# 눈금: x · z 50칸마다
for x in range(xs[0] - xs[0] % 50, xs[-1], 50):
    X, _ = px(max(x, xs[0]), zs[0])
    d.line([X, 0, X, H], fill=(70, 70, 90))
    d.text((X + 2, 2), str(x), fill=(180, 180, 200))
for z in range(zs[0] - zs[0] % 50, zs[-1], 50):
    _, Z = px(xs[0], max(z, zs[0]))
    d.line([0, Z, W, Z], fill=(70, 70, 90))
    d.text((2, Z + 2), str(z), fill=(180, 180, 200))
d.text((W + 8, 10), f'height {lo}..{hi}', fill=(220, 220, 220))
d.text((W + 8, 30), 'red = cave <25 deep', fill=(255, 120, 120))
d.text((W + 8, 50), 'purple = deep cave', fill=(200, 120, 200))
d.text((W + 8, 70), 'blue = water/ice', fill=(120, 150, 255))
out = sys.argv[1] if len(sys.argv) > 1 else str(ROOT / 'run' / 'story_scan.png')
img.save(out)
print(out, img.size)
