"""바닐라 FishingHook.calculateOpenWater 를 월드 파일 위에서 그대로 흉내 낸다(26.2 javap 로 확인한 판정).
찌가 뜬 칸(수면 물 칸) 둘레 5x5 를 아래 1칸 ~ 위 2칸, 넷 층으로 본다:
  층마다 전부 같은 종류여야 하고(공기·연잎 = ABOVE, 원천 물·빈 충돌 = INSIDE, 그 밖 = INVALID),
  처음 층은 INSIDE, INSIDE 다음엔 INSIDE 나 ABOVE, ABOVE 다음엔 ABOVE 만.
python openwater.py <region 폴더> tools/world/fishing X0 X1 Z0 Z1 Y0 Y1 <그림.png> [표시 이름...]"""
import sys, math
sys.path.insert(0, sys.argv[2])
import world3d
sys.path.insert(0, r'C:\Users\PC\IdeaProjects\ServerMod\tools\world\lobby')
from topmap import color
from PIL import Image, ImageDraw, ImageFont

X0, X1, Z0, Z1, Y0, Y1 = map(int, sys.argv[3:9])
OUT = sys.argv[9]
B = world3d.load(sys.argv[1], X0 - 3, X1 + 3, Y0, Y1, Z0 - 3, Z1 + 3)
AIR = {'air', 'cave_air', 'void_air'}
ALWAYS_WATER = {'seagrass', 'tall_seagrass', 'kelp', 'kelp_plant', 'bubble_column'}
EMPTY_WL = ('sign', 'coral_fan', 'coral_wall_fan', 'glow_lichen', 'light', 'rail', 'sculk_vein', 'hanging_roots',
            'big_dripleaf_stem', 'mangrove_propagule', 'small_dripleaf')
CORALS = {'tube_coral', 'brain_coral', 'bubble_coral', 'fire_coral', 'horn_coral'}

def kind(p):
    n, pr = B.get(p, ('air', {}))
    if n in AIR or n == 'lily_pad':
        return 'A'
    if n == 'water':
        return 'W' if pr.get('level', '0') == '0' else 'X'
    if n in ALWAYS_WATER:
        return 'W'
    if pr.get('waterlogged') == 'true' and (n.replace('dead_', '') in CORALS or any(k in n for k in EMPTY_WL)):
        return 'W'
    return 'X'

def area(x, y, z):
    ks = {kind((x + dx, y, z + dz)) for dx in range(-2, 3) for dz in range(-2, 3)}
    return ks.pop() if len(ks) == 1 else 'X'

def layer_kinds(x, y, z):
    return {kind((x + dx, y, z + dz)) for dx in range(-2, 3) for dz in range(-2, 3)}

def reason(x, y, z):
    if 'X' in layer_kinds(x, y, z):
        return 'near'
    if layer_kinds(x, y - 1, z) != {'W'}:
        return 'shallow'
    return 'above'

def open_water(x, y, z):
    ok, dy = open_water0(x, y, z)
    return ok, (None if ok else reason(x, y, z))

def open_water0(x, y, z):
    prev = 'X'
    for dy in range(-1, 3):
        layer = area(x, y + dy, z)
        if layer == 'X':
            return False, dy
        if layer == 'A' and prev == 'X':
            return False, dy
        if layer == 'W' and prev == 'A':
            return False, dy
        prev = layer
    return True, None

surface = {}
for x in range(X0, X1 + 1):
    for z in range(Z0, Z1 + 1):
        top = None
        for y in range(Y1, Y0 - 1, -1):
            n = B.get((x, y, z), ('air', {}))[0]
            if n in AIR:
                continue
            top = (y, n)
            break
        surface[(x, z)] = top

res = {}
for (x, z), top in surface.items():
    if top and kind((x, top[0], z)) == 'W' and kind((x, top[0] + 1, z)) == 'A':
        res[(x, z)] = open_water(x, top[0], z)

ok = sum(1 for v in res.values() if v[0]); print('수면 칸', len(res), '트인 물', ok, '아님', len(res) - ok)

PX = 12
W, H = X1 - X0 + 1, Z1 - Z0 + 1
img = Image.new('RGB', (W * PX, H * PX + 70), (24, 24, 28))
d = ImageDraw.Draw(img)
for (x, z), top in surface.items():
    px, pz = (x - X0) * PX, (z - Z0) * PX
    if (x, z) in res:
        c = (40, 150, 235) if res[(x, z)][0] else (235, 80, 60)
    elif top:
        r, g, b = color(top[1])
        c = (int(r * 0.75), int(g * 0.75), int(b * 0.75))
    else:
        c = (24, 24, 28)
    d.rectangle([px, pz, px + PX - 1, pz + PX - 1], fill=c)
small = ImageFont.truetype('C:/Windows/Fonts/malgun.ttf', 13)
font = ImageFont.truetype('C:/Windows/Fonts/malgunbd.ttf', 15)
for x in range((X0 // 10 + 1) * 10, X1 + 1, 10):
    d.line([((x - X0) * PX, 0), ((x - X0) * PX, H * PX)], fill=(255, 255, 255, 60), width=1)
    d.text(((x - X0) * PX + 2, 2), str(x), fill=(255, 255, 255), font=small, stroke_width=2, stroke_fill=(0, 0, 0))
for z in range((Z0 // 10 + 1) * 10, Z1 + 1, 10):
    d.line([(0, (z - Z0) * PX), (W * PX, (z - Z0) * PX)], fill=(255, 255, 255), width=1)
    d.text((2, (z - Z0) * PX + 2), str(z), fill=(255, 255, 255), font=small, stroke_width=2, stroke_fill=(0, 0, 0))
for label in sys.argv[10:]:
    name, x, z = label.rsplit(',', 2); x, z = float(x), float(z)
    px, pz = (x - X0) * PX, (z - Z0) * PX
    d.ellipse([px - 6, pz - 6, px + 6, pz + 6], fill=(255, 220, 60), outline=(0, 0, 0), width=2)
    d.text((px + 9, pz - 10), name, fill=(255, 255, 255), font=font, stroke_width=3, stroke_fill=(0, 0, 0))
y0 = H * PX + 8
d.rectangle([10, y0, 26, y0 + 16], fill=(40, 150, 235)); d.text((32, y0 - 2), '트인 물 (보물 낚임)', fill=(255, 255, 255), font=font)
d.rectangle([220, y0, 236, y0 + 16], fill=(235, 80, 60)); d.text((242, y0 - 2), '트인 물 아님 (보물 안 낚임)', fill=(255, 255, 255), font=font)
d.text((10, y0 + 26), '찌가 그 칸에 떴을 때 기준 · 위 = 북쪽 · 1칸 = 블록 1개', fill=(200, 200, 200), font=small)
img.save(OUT); print('saved', OUT, img.size)
import pickle; pickle.dump((res, surface), open(OUT + '.pkl', 'wb'))
