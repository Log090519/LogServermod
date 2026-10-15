"""팩의 모드 jar 을 한 zip 으로 묶는다 — Prism 을 안 쓰는 베타 유저가 mods 폴더에 바로 넣게(10-15 사용자).

    python modpack/tools/mods_zip.py

dist/Log_Server_mods.zip(Log Perf 포함) · dist/Log_Server_mods_NoLogPerf.zip 두 개.
.pw.toml 로 걸어 둔 모드는 그 주소에서 받아 해시를 확인한다(받은 것은 dist/cache 에 둔다).
자동 갱신이 안 되는 고정본이다 — 판올림하면 다시 만들어 나눠야 한다.
"""

import hashlib
import pathlib
import re
import sys
import urllib.request
import zipfile

ROOT = pathlib.Path(__file__).resolve().parent.parent
MODS = ROOT / "pack" / "mods"
OUT = ROOT / "dist"
CACHE = OUT / "cache"


def field(text, key):
    match = re.search(r'^%s = "(.*)"$' % key, text, re.M)
    if not match:
        sys.exit("%s 를 못 찾음" % key)
    return match.group(1)


def fetch(meta):
    """.pw.toml 하나 → 받은 jar 경로(해시 확인)."""

    text = meta.read_text(encoding="utf-8")
    name = field(text, "filename")
    url = field(text, "url")
    algo = field(text, "hash-format")
    want = field(text, "hash")

    CACHE.mkdir(parents=True, exist_ok=True)
    path = CACHE / name

    if not path.is_file() or hashlib.new(algo, path.read_bytes()).hexdigest() != want:
        print("받는 중: " + name)
        request = urllib.request.Request(url, headers={"User-Agent": "log-servermod-pack"})
        with urllib.request.urlopen(request, timeout=120) as response:
            data = response.read()
        if hashlib.new(algo, data).hexdigest() != want:
            sys.exit("해시가 다름: %s" % name)
        path.write_bytes(data)

    return path


def main():

    jars = []
    for path in sorted(MODS.iterdir()):
        if path.name.endswith(".pw.toml"):
            jars.append(fetch(path))
        elif path.suffix == ".jar":
            jars.append(path)

    for target, keep in ((OUT / "Log_Server_mods.zip", lambda p: True),
                         (OUT / "Log_Server_mods_NoLogPerf.zip", lambda p: not p.name.startswith("Log_Perf-"))):
        chosen = [p for p in jars if keep(p)]
        with zipfile.ZipFile(target, "w", zipfile.ZIP_DEFLATED) as zf:
            for jar in chosen:
                zf.write(jar, "mods/" + jar.name)
        with zipfile.ZipFile(target) as zf:
            names = zf.namelist()
        if any("\\" in n for n in names):
            sys.exit("zip 엔트리에 역슬래시가 있습니다")
        print("만들었습니다: %s (%.1f MB, 모드 %d개)" % (target.name, target.stat().st_size / 1e6, len(names)))
        for n in names:
            print("  " + n)


if __name__ == "__main__":
    main()
