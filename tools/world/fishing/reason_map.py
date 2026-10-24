import sys, math, pickle, collections
sys.path.insert(0, r'C:\Users\PC\IdeaProjects\ServerMod\tools\world\lobby')
from topmap import color
from PIL import Image, ImageDraw, ImageFont
res, surface = pickle.load(open(sys.argv[1], 'rb'))
dots = pickle.load(open(sys.argv[1] + '.dots', 'rb'))
OUT = sys.argv[2]
X0, X1, Z0, Z1 = -240, -192, 182, 230
# 실패한 층: -1 = 찌 아래 칸이 물이 아님(얕음 또는 바닥 블록) · 0 = 수면 층 5x5 에 물 아닌 것(물가 · 다리 · 기둥) · 1,2 = 위 두 칸에 블록
COL = {None: (40, 150, 235), 'shallow': (150, 40, 40), 'near': (240, 120, 40), 'above': (240, 200, 60)}
def zone(z):
    return '다리 북쪽' if z < 206 else ('다리 밑' if z <= 211 else '다리 남쪽')
stat = collections.defaultdict(collections.Counter)
for (x, z), (ok, dy) in res.items():
    if X0 <= x <= X1 and Z0 <= z <= Z1:
        stat[zone(z)]['open' if ok else dy] += 1
for k, c in stat.items():
    n = sum(c.values()); print(k, n, '트인 물 %d%%' % (100*c['open']//n), '얕음 %d%%' % (100*c['shallow']//n), '가까운 블록 %d%%' % (100*c['near']//n), '위 블록 %d%%' % (100*c['above']//n))
PX = 15
W, H = X1 - X0 + 1, Z1 - Z0 + 1
img = Image.new('RGB', (W * PX, H * PX + 96), (24, 24, 28))
d = ImageDraw.Draw(img)
for x in range(X0, X1 + 1):
    for z in range(Z0, Z1 + 1):
        px, pz = (x - X0) * PX, (z - Z0) * PX
        if (x, z) in res:
            ok, dy = res[(x, z)]
            c = COL[None if ok else dy]
        elif surface.get((x, z)):
            r, g, b = color(surface[(x, z)][1]); c = (int(r * .7), int(g * .7), int(b * .7))
        else:
            c = (24, 24, 28)
        d.rectangle([px, pz, px + PX - 1, pz + PX - 1], fill=c)
for (cx, cz), r in dots:
    px, pz = (cx - X0) * PX + PX // 2, (cz - Z0) * PX + PX // 2
    d.ellipse([px - 3, pz - 3, px + 3, pz + 3], fill=(255, 255, 255) if r == 'open' else (0, 0, 0))
small = ImageFont.truetype('C:/Windows/Fonts/malgun.ttf', 13)
font = ImageFont.truetype('C:/Windows/Fonts/malgunbd.ttf', 15)
for x in range((X0 // 10 + 1) * 10, X1 + 1, 10):
    d.line([((x - X0) * PX, 0), ((x - X0) * PX, H * PX)], fill=(200, 200, 200), width=1)
    d.text(((x - X0) * PX + 2, 2), str(x), fill=(255, 255, 255), font=small, stroke_width=2, stroke_fill=(0, 0, 0))
for z in range((Z0 // 10 + 1) * 10, Z1 + 1, 10):
    d.line([(0, (z - Z0) * PX), (W * PX, (z - Z0) * PX)], fill=(200, 200, 200), width=1)
    d.text((2, (z - Z0) * PX + 2), str(z), fill=(255, 255, 255), font=small, stroke_width=2, stroke_fill=(0, 0, 0))
def label(text, x, z):
    d.text(((x - X0) * PX, (z - Z0) * PX), text, fill=(255, 255, 255), font=font, stroke_width=3, stroke_fill=(0, 0, 0))
label('발판', -216, 202.3); label('다리', -215, 207.8); label('낚시꾼 방 입구', -235, 216.5)
y0 = H * PX + 8
items = [((40, 150, 235), '트인 물 (보물 낚임)'), ((150, 40, 40), '2칸 안에 1칸 깊이인 곳(얕음)'), ((240, 120, 40), '2칸 안에 다리 · 기둥 · 물가'), ((240, 200, 60), '위 2칸에 블록')]
for i, (c, t) in enumerate(items):
    x = 10 + (i % 2) * 330; y = y0 + (i // 2) * 24
    d.rectangle([x, y, x + 16, y + 16], fill=c); d.text((x + 22, y - 2), t, fill=(255, 255, 255), font=font)
d.ellipse([12, y0 + 54, 22, y0 + 64], fill=(255, 255, 255))
d.text((28, y0 + 49), '발판에서 북쪽으로 던진 찌 — 트인 물', fill=(220, 220, 220), font=small)
d.ellipse([272, y0 + 54, 282, y0 + 64], fill=(0, 0, 0), outline=(200, 200, 200))
d.text((288, y0 + 49), '트인 물 아님', fill=(220, 220, 220), font=small)
d.text((12, y0 + 70), '위 = 북쪽 · 1칸 = 블록 1개 · 10-24 11:55 서버 백업 기준', fill=(170, 170, 170), font=small)
img.save(OUT); print('saved', img.size)
