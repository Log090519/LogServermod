"""월드 폴더의 지역 파일(region/r.*.mca)마다 칸과 청크 위치(xPos·zPos)가 맞는지 검사한다(10-15 진짜 서버 백업에서 스폰 파일 134청크 어긋남).

    python regcheck.py <world 폴더>
"""
import sys, zlib, struct, pathlib, collections
root = pathlib.Path(sys.argv[1])
total = bad = 0
badfiles = collections.Counter()
examples = []
for region in sorted(root.rglob('region/r.*.mca')):
    rx, rz = map(int, region.name.split('.')[1:3])
    data = region.read_bytes()
    if len(data) < 8192:
        continue
    for i in range(1024):
        off = int.from_bytes(data[i*4:i*4+3], 'big'); cnt = data[i*4+3]
        if off == 0:
            continue
        p = off * 4096
        if p + 5 > len(data):
            bad += 1; badfiles[str(region.relative_to(root))] += 1; continue
        length = int.from_bytes(data[p:p+4], 'big'); kind = data[p+4]
        try:
            raw = data[p+5:p+4+length]
            nbt = zlib.decompress(raw) if kind == 2 else (raw if kind == 3 else None)
        except Exception:
            nbt = None
        total += 1
        cx, cz = rx*32 + (i % 32), rz*32 + (i // 32)
        if nbt is None:
            bad += 1; badfiles[str(region.relative_to(root))] += 1
            examples.append((str(region.name), cx, cz, 'decode-fail kind=%d' % kind)); continue
        def geti(tag):
            k = b'\x03' + struct.pack('>H', len(tag)) + tag
            j = nbt.find(k)
            return None if j < 0 else struct.unpack('>i', nbt[j+len(k):j+len(k)+4])[0]
        x, z = geti(b'xPos'), geti(b'zPos')
        if (x, z) != (cx, cz):
            bad += 1; badfiles[str(region.relative_to(root))] += 1
            if len(examples) < 12: examples.append((str(region.name), cx, cz, (x, z)))
print('청크', total, '어긋남', bad)
for f, n in badfiles.most_common(): print(' ', n, f)
for e in examples: print('  예', e)
