"""어긋난 지역 파일(r.X.Z.mca) 고치기 — 10-15 진짜 서버 백업의 스폰 지역 파일 134청크가 남의 칸을 가리켰다.

    python regfix.py <깨진 mca> <고친 결과 mca> [옛 백업 mca ...]

칸마다:
  1. 헤더가 가리키는 덩어리가 그 칸의 청크면 그대로.
  2. 아니면 파일 전체 4KB 칸을 훑어 그 칸의 청크 덩어리를 찾는다(헤더만 꼬이고 데이터는 남은 경우).
     옛 판이 여럿이면 LastUpdate 가 가장 큰 것.
  3. 그래도 없으면 옛 백업 파일들에서(가장 새 LastUpdate).
  4. 다 없으면 빈 칸(게임이 새로 만든다) — 목록으로 알린다.
결과는 새 파일로 쓴다(원본은 안 건드림). 칸마다 어디서 왔는지 보고.
"""

import struct
import sys
import time
import zlib


def geti(nbt, tag, fmt='>i', n=4, code=b'\x03'):
    k = code + struct.pack('>H', len(tag)) + tag
    j = nbt.find(k)
    return None if j < 0 else struct.unpack(fmt, nbt[j + len(k):j + len(k) + n])[0]


def blob_at(data, sector):
    p = sector * 4096
    if p + 5 > len(data):
        return None
    length = int.from_bytes(data[p:p + 4], 'big')
    if data[p + 4] != 2 or not (5 < length < 1 << 20) or p + 4 + length > len(data):
        return None
    raw = data[p + 5:p + 4 + length]
    try:
        nbt = zlib.decompress(raw)
    except Exception:
        return None
    x, z = geti(nbt, b'xPos'), geti(nbt, b'zPos')
    if x is None:
        return None
    return (x, z), geti(nbt, b'LastUpdate', '>q', 8, b'\x04') or 0, raw


def scan(data):
    """파일 전체에서 청크 덩어리: 위치 → [(LastUpdate, 압축 데이터)]"""
    found = {}
    for s in range(2, len(data) // 4096):
        got = blob_at(data, s)
        if got:
            found.setdefault(got[0], []).append((got[1], got[2]))
    return found


def main():
    src, dst, olds = sys.argv[1], sys.argv[2], sys.argv[3:]
    name = src.replace('\\', '/').rsplit('/', 1)[-1]
    rx, rz = map(int, name.split('.')[1:3])
    data = open(src, 'rb').read()
    inside = scan(data)
    old_found = [scan(open(o, 'rb').read()) for o in olds]

    chunks = {}
    report = {'그대로': 0, '파일 안에서 찾음': 0, '옛 백업에서': 0, '없음': 0}
    lost = []
    for i in range(1024):
        pos = (rx * 32 + i % 32, rz * 32 + i // 32)
        off = int.from_bytes(data[i * 4:i * 4 + 3], 'big')
        cands = inside.get(pos, [])
        if off:
            got = blob_at(data, off)
            if got and got[0] == pos:
                # 헤더가 맞아도 파일 안에 더 새 판(LastUpdate 큰 것)이 있으면 그것 — 헤더가 옛 순간의 것일 수 있다
                best = max(cands) if cands else (got[1], got[2])
                if best[0] > got[1]:
                    chunks[i] = best[1]
                    report.setdefault('헤더는 맞지만 더 새 판으로', 0)
                    report['헤더는 맞지만 더 새 판으로'] += 1
                else:
                    chunks[i] = got[2]
                    report['그대로'] += 1
                continue
        elif not cands:
            continue   # 원래 비어 있던 칸
        if cands:
            chunks[i] = max(cands)[1]
            report['파일 안에서 찾음'] += 1
            continue
        olds_c = [c for f in old_found for c in f.get(pos, [])]
        if olds_c:
            chunks[i] = max(olds_c)[1]
            report['옛 백업에서'] += 1
            continue
        report['없음'] += 1
        lost.append(pos)

    # 새 파일 쓰기: 헤더 8KB + 칸마다 4KB 배수
    header = bytearray(8192)
    body = bytearray()
    sector = 2
    now = int(time.time())
    for i in sorted(chunks):
        raw = chunks[i]
        blob = struct.pack('>I', len(raw) + 1) + b'\x02' + raw
        blob += b'\0' * (-len(blob) % 4096)
        n = len(blob) // 4096
        header[i * 4:i * 4 + 3] = sector.to_bytes(3, 'big')
        header[i * 4 + 3] = n
        header[4096 + i * 4:4096 + i * 4 + 4] = now.to_bytes(4, 'big')
        body += blob
        sector += n
    open(dst, 'wb').write(bytes(header) + bytes(body))
    print(name, report)
    if lost:
        print('되살리지 못한 청크:', lost)


if __name__ == '__main__':
    main()
