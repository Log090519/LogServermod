"""설산 원정 월드(10-28) — 설산 후보 01 월드의 땅을 서버 월드의 새 차원 log_servermod:expedition 으로 옮겨 심는다.

서버 시드는 하나뿐이라 후보 월드(시드 2531820822585202914)에서 미리 만들어 둔 청크를 그대로 복사한다. 좌표는 후보 월드와 같다
(사용자가 고른 자리 (-1683, 286, 1939) 그대로). 다 만들어진(full) 청크만 옮기고 덜 만들어진 청크는 뺀다 — 새 차원은 빈 하늘(void)
생성기라 뺀 자리는 빈 공간이 되고, 월드 경계(Expedition.java)가 그보다 안쪽을 막는다.

    python tools/world/expedition_transplant.py <후보 월드 폴더> <서버 world 폴더>

원본 두 월드는 읽기만 한다 — 서버 world 쪽엔 dimensions/log_servermod/expedition/ 만 새로 쓴다(이미 있으면 멈춘다).
"""
import pathlib, sys, zlib, struct

# 옮길 지역 파일(512칸 단위) — 설산 덩어리 청크 x -132..-77, z 84..153 를 덮는 범위
REGIONS_X = range(-5, -2)
REGIONS_Z = range(2, 5)


def status(nbt):
    key = b'\x08' + struct.pack('>H', 6) + b'Status'
    j = nbt.find(key)
    if j < 0:
        return '?'
    n = struct.unpack('>H', nbt[j + len(key):j + len(key) + 2])[0]
    return nbt[j + len(key) + 2:j + len(key) + 2 + n].decode()


def full_chunks(region_file):
    """이 지역 파일에서 다 만들어진 청크 칸 번호(0..1023)."""
    data = region_file.read_bytes()
    out = set()
    for i in range(1024):
        off = int.from_bytes(data[i * 4:i * 4 + 3], 'big')
        if off == 0:
            continue
        p = off * 4096
        length = int.from_bytes(data[p:p + 4], 'big')
        kind = data[p + 4]
        raw = data[p + 5:p + 4 + length]
        nbt = zlib.decompress(raw) if kind == 2 else raw
        if status(nbt).endswith('full'):
            out.add(i)
    return out


def copy_region(src, dst, keep):
    """keep 에 든 칸만 남긴 지역 파일을 새로 쓴다(헤더 + 4KiB 단위 청크). 남긴 청크 수."""
    data = src.read_bytes()
    out = bytearray(8192)
    kept = 0
    for i in sorted(keep):
        off = int.from_bytes(data[i * 4:i * 4 + 3], 'big')
        sectors = data[i * 4 + 3]
        if off == 0:
            continue
        chunk = data[off * 4096:(off + sectors) * 4096]
        at = len(out) // 4096
        out[i * 4:i * 4 + 3] = at.to_bytes(3, 'big')
        out[i * 4 + 3] = sectors
        out[4096 + i * 4:4096 + i * 4 + 4] = data[4096 + i * 4:4096 + i * 4 + 4]  # 시각
        out += chunk
        kept += 1
    if kept:
        dst.parent.mkdir(parents=True, exist_ok=True)
        dst.write_bytes(bytes(out))
    return kept


def main(candidate, world):
    src = pathlib.Path(candidate) / 'dimensions/minecraft/overworld'
    dst = pathlib.Path(world) / 'dimensions/log_servermod/expedition'
    if dst.exists():
        sys.exit(f'이미 있음: {dst} — 지우고 다시 하거나 그대로 쓸 것')

    total = {'region': 0, 'entities': 0, 'poi': 0}
    for rx in REGIONS_X:
        for rz in REGIONS_Z:
            name = f'r.{rx}.{rz}.mca'
            region = src / 'region' / name
            if not region.exists() or region.stat().st_size < 8192:
                continue
            keep = full_chunks(region)
            for kind in total:
                f = src / kind / name
                if f.exists() and f.stat().st_size >= 8192:
                    total[kind] += copy_region(f, dst / kind / name, keep)
    print('옮긴 청크 — 땅', total['region'], '· 몹', total['entities'], '· 마을 자리(poi)', total['poi'])
    print('->', dst)


if __name__ == '__main__':
    main(sys.argv[1], sys.argv[2])
