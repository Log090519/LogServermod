"""원정 판 땅(10-29) — 후보 월드의 땅 한 덩어리를 서버 월드의 원정 원본 폴더 dimensions/log_servermod/<이름> 으로 옮겨 심는다.

설산(expedition_transplant.py)과 같은 방식 — 좌표는 후보 월드 그대로, 다 만들어진(full) 청크만, 정한 네모(블록 좌표) 안의 청크만.
장 파일의 "land": {"template": "<이름>", "border": [가운데 x, 가운데 z, 크기]} 가 이 폴더를 판 원본으로 쓴다(Expedition.Land).

    python tools/world/land_transplant.py <후보 월드 폴더> <서버 world 폴더> <이름> <x 최소> <z 최소> <x 최대> <z 최대>
    예) 프롤로그 바닷가 마을(수변참고02, 시드 5374201922598595858):
        python tools/world/land_transplant.py ".../saves/평원_수변참고02_..." run/world prologue -752 -1184 -241 -673

후보 월드는 읽기만 한다. 서버 world 쪽은 그 이름 폴더만 새로 쓴다(이미 있으면 멈춘다).
끝에 --merge 를 붙이면 이미 있는 원본에 다른 땅을 보탠다(좌표가 떨어져 있어 지역 파일이 안 겹칠 때만 — 프롤로그 얼음 바다).
"""
import pathlib
import sys

sys.path.insert(0, str(pathlib.Path(__file__).parent))
from expedition_transplant import copy_region, full_chunks  # noqa: E402


def main(candidate, world, name, x0, z0, x1, z1, merge=False):
    src = pathlib.Path(candidate) / 'dimensions/minecraft/overworld'
    dst = pathlib.Path(world) / 'dimensions/log_servermod' / name
    if dst.exists() and not merge:
        sys.exit(f'이미 있음: {dst} — 지우고 다시 하거나 그대로 쓸 것(다른 땅을 같은 원본에 보태려면 --merge)')
    if merge:
        # 한 원본에 떨어진 두 땅(프롤로그: 마을 + 얼음 바다, 10-30) — 지역 파일이 겹치면 섞이니 멈춘다
        cx0, cz0, cx1, cz1 = x0 >> 4, z0 >> 4, x1 >> 4, z1 >> 4
        for rx in range(cx0 >> 5, (cx1 >> 5) + 1):
            for rz in range(cz0 >> 5, (cz1 >> 5) + 1):
                if (dst / 'region' / f'r.{rx}.{rz}.mca').exists():
                    sys.exit(f'이미 있는 지역 파일과 겹침: r.{rx}.{rz}.mca — 다른 자리의 땅을 고를 것')

    cx0, cz0, cx1, cz1 = x0 >> 4, z0 >> 4, x1 >> 4, z1 >> 4
    total = {'region': 0, 'entities': 0, 'poi': 0}
    for rx in range(cx0 >> 5, (cx1 >> 5) + 1):
        for rz in range(cz0 >> 5, (cz1 >> 5) + 1):
            file = f'r.{rx}.{rz}.mca'
            region = src / 'region' / file
            if not region.exists() or region.stat().st_size < 8192:
                continue
            inside = {i for i in full_chunks(region)
                      if cx0 <= rx * 32 + i % 32 <= cx1 and cz0 <= rz * 32 + i // 32 <= cz1}
            for kind in total:
                f = src / kind / file
                if f.exists() and f.stat().st_size >= 8192:
                    total[kind] += copy_region(f, dst / kind / file, inside)
    print('옮긴 청크 — 땅', total['region'], '· 몹', total['entities'], '· 마을 자리(poi)', total['poi'])
    print('->', dst)


if __name__ == '__main__':
    a = [x for x in sys.argv if x != '--merge']
    main(a[1], a[2], a[3], int(a[4]), int(a[5]), int(a[6]), int(a[7]), merge='--merge' in sys.argv)
