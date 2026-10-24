"""지역 파일에서 상자 범위 블록을 읽는다: blocks[(x,y,z)] = (이름, 속성 dict)."""
import sys, math, zlib, pathlib
sys.path.insert(0, r'C:\Users\PC\IdeaProjects\ServerMod\tools\world\lobby')
import topmap as T

def load(region_dir, X0, X1, Y0, Y1, Z0, Z1):
    out = {}
    files = {}
    for cx in range(X0 >> 4, (X1 >> 4) + 1):
        for cz in range(Z0 >> 4, (Z1 >> 4) + 1):
            rx, rz = cx >> 5, cz >> 5
            if (rx, rz) not in files:
                p = pathlib.Path(region_dir) / f'r.{rx}.{rz}.mca'
                files[(rx, rz)] = p.read_bytes() if p.exists() else b''
            data = files[(rx, rz)]
            if not data:
                continue
            i = (cx & 31) + (cz & 31) * 32
            off = int.from_bytes(data[i*4:i*4+3], 'big')
            if not off:
                continue
            p = off * 4096; ln = int.from_bytes(data[p:p+4], 'big')
            ch = T.nbt(zlib.decompress(data[p+5:p+4+ln]))
            for s in ch.get('sections', []):
                if 'block_states' not in s:
                    continue
                sy = s['Y']
                if (sy + 1) * 16 <= Y0 or sy * 16 > Y1:
                    continue
                pal = s['block_states']['palette']
                idx = None
                if len(pal) > 1:
                    idx = T.unpack(s['block_states']['data'], max(4, math.ceil(math.log2(len(pal)))), 4096)
                for ly in range(16):
                    y = sy * 16 + ly
                    if y < Y0 or y > Y1:
                        continue
                    for lz in range(16):
                        z = cz * 16 + lz
                        if z < Z0 or z > Z1:
                            continue
                        for lx in range(16):
                            x = cx * 16 + lx
                            if x < X0 or x > X1:
                                continue
                            e = pal[0] if idx is None else pal[idx[(ly*16+lz)*16+lx]]
                            out[(x, y, z)] = (e['Name'].split(':')[-1], e.get('Properties', {}))
    return out
