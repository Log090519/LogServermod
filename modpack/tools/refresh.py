"""packwiz refresh 를 대신한다.

packwiz 바이너리(Go) 를 깔지 않아도 팩을 갱신할 수 있게 해시 재계산만 직접 한다.
하는 일은 packwiz refresh 와 같다:

  1. pack/ 아래 모든 파일(pack.toml·index.toml 제외)의 sha256 을 구해 index.toml 을 다시 쓴다
  2. 그 index.toml 의 sha256 을 pack.toml 의 [index] hash 에 박는다

packwiz-installer 는 이 두 해시만 보고 무엇이 바뀌었는지 판단하므로, 파일을 넣거나
빼거나 고쳤으면 **반드시** 이걸 돌려야 한다. 안 돌리면 유저 쪽에서 갱신이 안 된다.

    python tools/refresh.py
"""

import hashlib
import pathlib
import re
import sys

ROOT = pathlib.Path(__file__).resolve().parent.parent
PACK = ROOT / "pack"

# 팩 자신을 설명하는 파일이라 색인에는 들어가지 않는다
EXCLUDED = {"pack.toml", "index.toml"}


def sha256(path):
    digest = hashlib.sha256()

    with open(path, "rb") as handle:
        for chunk in iter(lambda: handle.read(1 << 20), b""):
            digest.update(chunk)

    return digest.hexdigest()


def collect():
    """색인에 들어갈 파일 목록. 경로는 pack/ 기준 슬래시 표기."""

    entries = []

    for path in sorted(PACK.rglob("*")):

        if not path.is_file():
            continue

        relative = path.relative_to(PACK).as_posix()

        if relative in EXCLUDED:
            continue

        entries.append((relative, sha256(path), relative.endswith(".pw.toml")))

    return entries


def write_index(entries):

    lines = ['hash-format = "sha256"', ""]

    for relative, digest, is_metafile in entries:
        lines.append("[[files]]")
        lines.append('file = "%s"' % relative)
        lines.append('hash = "%s"' % digest)

        if is_metafile:
            lines.append("metafile = true")

        lines.append("")

    index = PACK / "index.toml"
    index.write_text("\n".join(lines), encoding="utf-8", newline="\n")

    return index


def write_pack_hash(index_path):
    """pack.toml 의 [index] 블록 안에 있는 hash 만 갈아끼운다."""

    pack = PACK / "pack.toml"
    text = pack.read_text(encoding="utf-8")

    pattern = re.compile(r'(\[index\](?:[^\[]*?)hash = ")[0-9a-f]*(")', re.S)
    text, count = pattern.subn(r"\g<1>%s\g<2>" % sha256(index_path), text)

    if count != 1:
        sys.exit("pack.toml 의 [index] hash 를 찾지 못했습니다.")

    pack.write_text(text, encoding="utf-8", newline="\n")


def main():

    if not PACK.is_dir():
        sys.exit("pack/ 폴더가 없습니다: %s" % PACK)

    entries = collect()

    if not entries:
        sys.exit("색인할 파일이 없습니다.")

    index_path = write_index(entries)
    write_pack_hash(index_path)

    print("index.toml 갱신 — 파일 %d개" % len(entries))

    for relative, _, _ in entries:
        print("  " + relative)


if __name__ == "__main__":
    main()
