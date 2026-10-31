"""팩을 GitHub Pages 저장소로 내보낸다.

    ./gradlew build
    python modpack/tools/release.py     # 팩 갱신
    python modpack/tools/publish.py     # Pages 저장소로 복사 + 커밋

기본 대상은 ServerMod 옆의 `ServerModPack` 폴더다. 다른 데 뒀으면 인자로 준다.

    python modpack/tools/publish.py D:/어딘가/pages-repo

push 는 하지 않는다. 내용을 확인하고 직접 `git push` 할 것.
`--push` 를 붙이면 커밋까지 하고 푸시도 한다.

Pages 저장소를 모드 소스와 따로 두는 이유: 우리 jar 이 14MB 라 판올림마다 히스토리에
쌓인다. 섞어두면 소스 저장소가 금방 무거워진다.
"""

import pathlib
import re
import shutil
import subprocess
import sys

ROOT = pathlib.Path(__file__).resolve().parent.parent
PACK = ROOT / "pack"
# Log Perf 를 뺀 팩 — Pages 의 nolp/ 로 (variants.py, 10-15)
NOLP = ROOT / "pack-nolp"
DEFAULT_TARGET = ROOT.parent.parent / "ServerModPack"

# Pages 저장소에만 있고 팩에는 없는 것들 — 동기화할 때 지우면 안 된다
KEEP = {".git", ".nojekyll", "README.md", "download", "trailer"}  # download/ = 베타 프리즘 배포본(10-15), trailer/ = 예고편 사진(11-01)


def git(target, *args, check=True):
    return subprocess.run(
        ["git", "-C", str(target), *args],
        check=check, capture_output=True, text=True, encoding="utf-8")


def mirror(target):
    """pack/ 내용을 target 으로 복사하고, 팩에서 빠진 파일은 지운다."""

    wanted = set()

    for root, prefix in ((PACK, ""), (NOLP, "nolp/")):

        for source in root.rglob("*"):

            if not source.is_file():
                continue

            relative = pathlib.PurePosixPath(prefix + source.relative_to(root).as_posix())
            wanted.add(relative.as_posix())

            destination = target / relative
            destination.parent.mkdir(parents=True, exist_ok=True)
            shutil.copy2(source, destination)

    removed = []

    for existing in sorted(target.rglob("*")):

        if not existing.is_file():
            continue

        relative = existing.relative_to(target)

        if relative.parts[0] in KEEP or relative.as_posix() in wanted:
            continue

        existing.unlink()
        removed.append(relative.as_posix())

    return sorted(wanted), removed


def pack_version():

    text = (PACK / "pack.toml").read_text(encoding="utf-8")
    match = re.search(r'^version = "(.*)"$', text, re.M)

    return match.group(1) if match else "unknown"


def pages_url(target):
    """remote 주소에서 Pages 주소를 유추한다. 못 하면 None."""

    result = git(target, "remote", "get-url", "origin", check=False)

    if result.returncode != 0:
        return None

    match = re.search(r"github\.com[:/]([^/]+)/(.+?)(?:\.git)?$",
                      result.stdout.strip())

    if not match:
        return None

    return "https://%s.github.io/%s/pack.toml" % (match.group(1), match.group(2))


def main():

    arguments = [a for a in sys.argv[1:] if a != "--push"]
    push = "--push" in sys.argv[1:]

    target = pathlib.Path(arguments[0]).resolve() if arguments else DEFAULT_TARGET

    if not (target / ".git").is_dir():
        sys.exit("git 저장소가 아닙니다: %s\nREADME 의 '처음 한 번' 절을 보세요." % target)

    copied, removed = mirror(target)

    print("복사 %d개" % len(copied))

    for relative in copied:
        print("  " + relative)

    for relative in removed:
        print("  제거 " + relative)

    version = pack_version()

    git(target, "add", "-A")

    status = git(target, "status", "--porcelain")

    if not status.stdout.strip():
        print("\n바뀐 것이 없습니다.")
        return

    git(target, "commit", "-m", version)
    print("\n커밋: " + version)

    if push:
        git(target, "push")
        print("push 완료")
    else:
        print("push 는 직접 하세요:  git -C %s push" % target)

    url = pages_url(target)

    if url:
        print("\n팩 주소: " + url)


if __name__ == "__main__":
    main()
