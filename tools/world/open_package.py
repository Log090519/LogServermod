"""오픈(11-01)용 서버 파일 묶음 — 베타 서버 전체 백업(tar.gz)에서 베타 플레이어 흔적과 쓰레기만 빼고 그대로 옮겨 담는다.
월드(건물 · 주민 · 부지 경계) · 설정 · 모드 · 서버 jar 는 그대로. 원본 백업은 건드리지 않는다.

뺀다:
  world/players/                       플레이어 가방 · 발전 과제 · 통계(26.2 는 playerdata 가 아니라 여기)
  world/data/shulkerboxtooltip_*       클라이언트 모드가 남긴 플레이어 엔더 상자 미리보기
  log_servermod/data.db(-wal, -shm)    DB — 잎 · 부지 주인 · 퀘스트 · 시즌패스 · PVP 코인 · 칭호(켜면 빈 DB 를 새로 만든다)
  logs/ · crash-reports/ · fabricloader.log
  config/*.old-*                       값 표를 바꿀 때 남긴 예전 판
  world/session.lock                   켤 때 새로 생긴다
  versions/26.3/                       안 쓰는 옛 서버 jar(서버는 minecraft-server.jar = 26.2)
  world/dimensions/*/*/paper-world.yml · data/paper/   Paper 시절에 남은 파일(Fabric 은 안 읽는다)

python tools/world/open_package.py <베타 백업.tar.gz> <오픈용.tar.gz>
"""
import fnmatch, sys, tarfile

DROP = [
    'world/players/*',
    'world/data/shulkerboxtooltip_*',
    'log_servermod/data.db', 'log_servermod/data.db-wal', 'log_servermod/data.db-shm',
    'logs/*', 'crash-reports/*', 'fabricloader.log',
    'config/*.old-*',
    'world/session.lock',
    'versions/26.3/*',
    'world/dimensions/*/*/paper-world.yml', 'world/dimensions/*/*/data/paper/*',
]


def dropped(name):
    name = name.lstrip('./')
    return any(fnmatch.fnmatch(name, pattern) or name == pattern.rstrip('/*') for pattern in DROP)


def main(src, dst):
    kept = removed = 0
    gone = []
    with tarfile.open(src, 'r:gz') as tin, tarfile.open(dst, 'w:gz') as tout:
        for member in tin:
            if dropped(member.name):
                removed += 1
                gone.append(member.name)
                continue
            tout.addfile(member, tin.extractfile(member) if member.isfile() else None)
            kept += 1
    print(f'담음 {kept} · 뺌 {removed}')
    for name in gone:
        print('  -', name)


if __name__ == '__main__':
    main(sys.argv[1], sys.argv[2])
