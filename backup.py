"""소스를 별도 디스크에 백업한다.

    python backup.py

`git bundle` 로 저장소 전체(모든 브랜치·전체 히스토리)를 파일 하나에 담는다. 복원은
그 파일을 그대로 clone 하면 된다:

    git clone ServerMod_20260920.bundle ServerMod

zip 으로 작업 폴더만 복사하는 것보다 나은 이유는 히스토리가 따라오기 때문이다. 어느
커밋에서 무엇이 왜 바뀌었는지가 남아야 나중에 되짚을 수 있다.

D 드라이브는 물리적으로 분리된 디스크라 C 가 죽어도 남는다. 다만 같은 컴퓨터 안이므로
이것만으로는 부족하다 — 소스는 GitHub 비공개 저장소에도 올려두는 편이 낫다.
"""

import datetime
import pathlib
import subprocess
import sys

DEST = pathlib.Path(r"D:\MinecraftLog_Backups\소스코드")  # 10-15 폴더 정리

REPOS = {
    "ServerMod": pathlib.Path(r"C:\Users\PC\IdeaProjects\ServerMod"),
    "ServerModPack": pathlib.Path(r"C:\Users\PC\IdeaProjects\ServerModPack"),
    # 클라 최적화 모드 — 로컬 git 뿐이라 같이 담는다(10-15)
    "LogPerf": pathlib.Path(r"C:\Users\PC\IdeaProjects\LogPerf"),
}

# 종류별로 남겨둘 개수. 오래된 것부터 지운다.
KEEP = 5


def run(*args, cwd=None):
    return subprocess.run(args, cwd=cwd, check=True,
                          capture_output=True, text=True, encoding="utf-8")


def dirty(repo):
    """커밋 안 된 변경이 있으면 알려준다 — 번들에는 커밋된 것만 들어간다."""
    return bool(run("git", "-C", str(repo), "status", "--porcelain").stdout.strip())


def prune(name):
    bundles = sorted(DEST.glob(name + "_*.bundle"))

    for old in bundles[:-KEEP]:
        old.unlink()
        print("  옛 백업 제거: " + old.name)


def main():

    if not DEST.is_dir():
        sys.exit("백업 디스크를 찾을 수 없습니다: %s" % DEST)

    today = datetime.date.today().strftime("%Y%m%d")

    for name, repo in REPOS.items():

        if not (repo / ".git").is_dir():
            print("%s: git 저장소가 아닙니다. 건너뜁니다." % name)
            continue

        if dirty(repo):
            print("⚠️ %s 에 커밋 안 된 변경이 있습니다. 번들에는 안 들어갑니다." % name)

        target = DEST / ("%s_%s.bundle" % (name, today))

        run("git", "-C", str(repo), "bundle", "create", str(target), "--all")
        run("git", "bundle", "verify", str(target))

        print("%s → %s (%s 바이트)" % (name, target.name,
                                       format(target.stat().st_size, ",")))

        prune(name)

    print()
    print("복원: git clone <파일>.bundle <폴더이름>")


if __name__ == "__main__":
    main()
