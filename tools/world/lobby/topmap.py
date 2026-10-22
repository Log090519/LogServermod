"""월드 위에서 내려다본 지도 + 스폰 보호 구역 · 주민 자리 겹쳐 그리기.

    python topmap.py <r.-1.0.mca> <out.png>
"""
import math
import struct
import sys
import zlib
import hashlib

from PIL import Image, ImageDraw, ImageFont

X0, X1, Z0, Z1 = -205, -25, 80, 225   # 그릴 범위(블록)
PX = 5                                # 블록당 픽셀
SPAWN = (-109, 154)
R = 29
MIN_Y = -64


def nbt(d):
    p = [0]

    def rd(n):
        v = d[p[0]:p[0] + n]
        p[0] += n
        return v

    def name():
        return rd(struct.unpack('>H', rd(2))[0]).decode('utf-8', 'replace')

    def pl(t):
        if t == 1: return struct.unpack('>b', rd(1))[0]
        if t == 2: return struct.unpack('>h', rd(2))[0]
        if t == 3: return struct.unpack('>i', rd(4))[0]
        if t == 4: return struct.unpack('>q', rd(8))[0]
        if t == 5: return struct.unpack('>f', rd(4))[0]
        if t == 6: return struct.unpack('>d', rd(8))[0]
        if t == 7:
            n = struct.unpack('>i', rd(4))[0]; rd(n); return None
        if t == 8: return name()
        if t == 9:
            et = rd(1)[0]; n = struct.unpack('>i', rd(4))[0]
            return [pl(et) for _ in range(n)]
        if t == 10:
            o = {}
            while True:
                tt = rd(1)[0]
                if tt == 0: return o
                k = name(); o[k] = pl(tt)
        if t == 11:
            n = struct.unpack('>i', rd(4))[0]; return struct.unpack('>%di' % n, rd(4 * n))
        if t == 12:
            n = struct.unpack('>i', rd(4))[0]; return struct.unpack('>%dq' % n, rd(8 * n))

    t = rd(1)[0]; name()
    return pl(t)


def unpack(longs, bits, count):
    vpl = 64 // bits
    mask = (1 << bits) - 1
    out = []
    for i in range(count):
        v = longs[i // vpl] & 0xFFFFFFFFFFFFFFFF
        out.append((v >> ((i % vpl) * bits)) & mask)
    return out


COLORS = {
    'grass_block': (110, 160, 70), 'dirt': (134, 96, 67), 'dirt_path': (148, 122, 65), 'sand': (219, 207, 163),
    'water': (60, 100, 200), 'stone': (125, 125, 125), 'cobblestone': (110, 110, 110), 'gravel': (130, 124, 120),
    'oak_leaves': (60, 120, 40), 'birch_leaves': (90, 130, 60), 'spruce_leaves': (50, 90, 50), 'jungle_leaves': (50, 130, 30),
    'cherry_leaves': (235, 170, 200), 'azalea_leaves': (90, 120, 45), 'dark_oak_leaves': (45, 90, 30), 'mangrove_leaves': (70, 120, 40),
    'short_grass': (110, 160, 70), 'tall_grass': (110, 160, 70), 'snow': (240, 240, 250), 'farmland': (110, 75, 45),
    'red_concrete': (160, 40, 35), 'white_concrete': (210, 215, 215), 'deepslate': (80, 80, 85),
}


def color(name):
    n = name.split(':', 1)[-1]
    if n in COLORS:
        return COLORS[n]
    for key, c in (('leaves', (70, 120, 45)), ('log', (100, 80, 50)), ('planks', (165, 130, 80)), ('wool', (200, 200, 200)),
                   ('glass', (190, 220, 230)), ('stairs', (150, 120, 90)), ('slab', (150, 130, 100)), ('brick', (150, 80, 60)),
                   ('terracotta', (160, 90, 70)), ('concrete', (150, 150, 150)), ('flower', (200, 160, 60)), ('lantern', (230, 190, 90))):
        if key in n:
            return c
    h = hashlib.md5(n.encode()).digest()
    return (90 + h[0] % 120, 90 + h[1] % 120, 90 + h[2] % 120)


def main():
    data = open(sys.argv[1], 'rb').read()
    W, H = (X1 - X0 + 1), (Z1 - Z0 + 1)
    top = {}
    for cx in range(X0 >> 4, (X1 >> 4) + 1):
        for cz in range(Z0 >> 4, (Z1 >> 4) + 1):
            i = (cx & 31) + (cz & 31) * 32
            off = int.from_bytes(data[i * 4:i * 4 + 3], 'big')
            if not off:
                continue
            p = off * 4096
            ln = int.from_bytes(data[p:p + 4], 'big')
            chunk = nbt(zlib.decompress(data[p + 5:p + 4 + ln]))
            hm = chunk.get('Heightmaps', {}).get('WORLD_SURFACE')
            if not hm:
                continue
            heights = unpack(hm, 9, 256)
            sections = {s['Y']: s for s in chunk.get('sections', []) if 'block_states' in s}
            cache = {}
            for lz in range(16):
                for lx in range(16):
                    y = heights[lz * 16 + lx] + MIN_Y - 1
                    sy = y >> 4
                    sec = sections.get(sy)
                    name = 'minecraft:air'
                    if sec:
                        bs = sec['block_states']
                        pal = bs['palette']
                        if len(pal) == 1:
                            name = pal[0]['Name']
                        else:
                            if sy not in cache:
                                bits = max(4, math.ceil(math.log2(len(pal))))
                                cache[sy] = unpack(bs['data'], bits, 4096)
                            name = pal[cache[sy][((y & 15) * 16 + lz) * 16 + lx]]['Name']
                    top[(cx * 16 + lx, cz * 16 + lz)] = (y, name)

    img = Image.new('RGB', (W * PX, H * PX), (30, 30, 30))
    d = ImageDraw.Draw(img)
    for (x, z), (y, name) in top.items():
        if not (X0 <= x <= X1 and Z0 <= z <= Z1):
            continue
        r, g, b = color(name)
        north = top.get((x, z - 1), (y, ''))[0]
        shade = 1.0 + max(-0.25, min(0.25, (y - north) * 0.08))
        c = tuple(max(0, min(255, int(v * shade))) for v in (r, g, b))
        px, pz = (x - X0) * PX, (z - Z0) * PX
        d.rectangle([px, pz, px + PX - 1, pz + PX - 1], fill=c)

    font = ImageFont.truetype('C:/Windows/Fonts/malgunbd.ttf', 15)
    small = ImageFont.truetype('C:/Windows/Fonts/malgun.ttf', 13)

    def box(x0, z0, x1, z1, col, width=3):
        d.rectangle([(x0 - X0) * PX, (z0 - Z0) * PX, (x1 - X0 + 1) * PX - 1, (z1 - Z0 + 1) * PX - 1], outline=col, width=width)

    def mark(x, z, label, col):
        px, pz = (x - X0) * PX, (z - Z0) * PX
        d.ellipse([px - 6, pz - 6, px + 6, pz + 6], fill=col, outline=(0, 0, 0), width=2)
        d.text((px + 9, pz - 9), label, fill=(255, 255, 255), font=small, stroke_width=3, stroke_fill=(0, 0, 0))

    # 본 월드 부지(32칸) 범위
    box(-80, 118, -44, 190, (80, 160, 255))
    d.text(((-79 - X0) * PX, (191 - Z0) * PX + 2), '부지 32칸 (보호 안 해야 함)', fill=(140, 200, 255), font=font,
           stroke_width=3, stroke_fill=(0, 0, 0))
    # 스폰 보호
    box(SPAWN[0] - R, SPAWN[1] - R, SPAWN[0] + R, SPAWN[1] + R, (255, 60, 60), 4)
    d.text(((SPAWN[0] - R - X0) * PX + 4, (SPAWN[1] - R - Z0) * PX + 4), '지금 스폰 보호 (반지름 29)', fill=(255, 120, 120),
           font=font, stroke_width=3, stroke_fill=(0, 0, 0))
    mark(*SPAWN, '월드 스폰', (255, 60, 60))

    inside = lambda x, z: abs(x - SPAWN[0]) <= R and abs(z - SPAWN[1]) <= R
    for label, x, z in [('상점', -136.5, 151.5), ('퀘스트', -106.5, 115.5), ('부지', -145.5, 156.5), ('부지 이동', -111.5, 158.5),
                        ('대결장 관리인', -84.5, 119.5), ('트리', -100.5, 146.5), ('잎 순위판', -105.5, 151.5),
                        ('시즌 순위판', -95.5, 181.5)]:
        ok = inside(int(math.floor(x)), int(math.floor(z)))
        mark(x, z, label + ('' if ok else ' (보호 밖)'), (90, 220, 90) if ok else (255, 200, 0))

    # 축 눈금
    for x in range((X0 // 20 + 1) * 20, X1 + 1, 20):
        d.text(((x - X0) * PX + 2, 2), str(x), fill=(255, 255, 255), font=small, stroke_width=2, stroke_fill=(0, 0, 0))
    for z in range((Z0 // 20 + 1) * 20, Z1 + 1, 20):
        d.text((2, (z - Z0) * PX + 2), str(z), fill=(255, 255, 255), font=small, stroke_width=2, stroke_fill=(0, 0, 0))
    d.text((W * PX - 210, H * PX - 24), '위 = 북쪽(z 작음) · 오른쪽 = 동쪽', fill=(255, 255, 255), font=small,
           stroke_width=2, stroke_fill=(0, 0, 0))

    img.save(sys.argv[2])
    print('saved', img.size)


if __name__ == '__main__':
    main()
