"""유저에게 나눠줄 Prism Launcher 인스턴스 zip 을 만든다.

    python modpack/tools/instance.py

유저는 Prism 을 깔고 이 zip 을 임포트하기만 하면 된다. 그 뒤로는 게임을 켤 때마다
packwiz 가 팩과 모드를 맞춘다 — 우리가 새 판을 올리면 유저는 아무것도 안 해도 된다.

zip 안에 모드는 한 개도 들어가지 않는다. 들어가는 것은 인스턴스 설정 두 개와
packwiz 부트스트랩뿐이고, 모드는 전부 실행할 때 팩 주소에서 받아간다.

⚠️ zip 엔트리 경로는 반드시 `/` 여야 한다. Windows 기본 도구로 만들면 `\\` 로 들어가고,
그러면 아무 에러 없이 조용히 실패한다. 파이썬 zipfile 은 `/` 로 쓰지만, 만든 뒤
엔트리 이름을 직접 찍어 확인한다.
"""

import io
import os
import pathlib
import re
import sys
import zipfile

ROOT = pathlib.Path(__file__).resolve().parent.parent
PRISM = ROOT / "prism"
OUT = ROOT / "dist"

INSTANCE_NAME = "Log Server"

# packwiz 부트스트랩은 외부에서 받아온 파일이라 저장소에 두지 않는다.
BOOTSTRAP_CANDIDATES = [
    pathlib.Path(os.path.expanduser("~")) / "Downloads" / "packwiz-installer-bootstrap.jar",
    ROOT / "packwiz-installer-bootstrap.jar",
]


def bootstrap():
    for path in BOOTSTRAP_CANDIDATES:
        if path.is_file():
            return path

    sys.exit("packwiz-installer-bootstrap.jar 을 찾지 못했습니다. 찾아본 곳:\n  "
             + "\n  ".join(str(p) for p in BOOTSTRAP_CANDIDATES))


def pack_url():
    """instance.cfg 에 박아둔 팩 주소를 그대로 쓴다 — 두 군데서 따로 관리하지 않는다."""

    text = (PRISM / "instance.cfg").read_text(encoding="utf-8")
    match = re.search(r"packwiz-installer-bootstrap\.jar\s+(?:-\S+\s+)*(\S+pack\.toml)", text)

    if not match:
        sys.exit("instance.cfg 에서 팩 주소를 찾지 못했습니다. PACK_URL 을 채웠는지 보세요.")

    return match.group(1)


def main():

    url = pack_url()
    jar = bootstrap()

    OUT.mkdir(exist_ok=True)
    target = OUT / (INSTANCE_NAME.replace(" ", "_") + ".zip")

    # 압축 안에 들어갈 경로 → 실제 파일
    entries = {
        "instance.cfg": PRISM / "instance.cfg",
        "mmc-pack.json": PRISM / "mmc-pack.json",
        ".minecraft/packwiz-installer-bootstrap.jar": jar,
    }

    for path in entries.values():
        if not path.is_file():
            sys.exit("파일이 없습니다: %s" % path)

    with zipfile.ZipFile(target, "w", zipfile.ZIP_DEFLATED) as zf:
        for name, path in entries.items():
            zf.write(path, name)

    # 엔트리 이름을 직접 확인한다. 풀어서 보면 Windows 가 정규화해버려 못 잡는다.
    with zipfile.ZipFile(target) as zf:
        names = zf.namelist()

    print("만들었습니다: %s (%d 바이트)" % (target, target.stat().st_size))
    print("팩 주소: %s" % url)
    print("엔트리:")

    for name in names:
        mark = "OK " if "\\" not in name else "경로구분자 오류 "
        print("  %s%s" % (mark, name))

    if any("\\" in name for name in names):
        sys.exit("zip 엔트리에 역슬래시가 있습니다. 이대로는 동작하지 않습니다.")


if __name__ == "__main__":
    main()
