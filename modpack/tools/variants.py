"""Log Perf 를 뺀 팩(pack-nolp/)을 만든다 — 베타 유저가 Log Perf 없이 받고 싶을 때(10-15 사용자).

    python modpack/tools/variants.py      (release.py 가 마지막에 부른다)

Pages 에서는 원래 팩 옆 `nolp/` 에 올라간다(publish.py):
    https://log090519.github.io/Log-servermodpack/nolp/pack.toml

우리 jar 은 두 번 올리지 않는다 — 원래 팩의 jar 주소를 가리키는 .pw.toml 을 만든다(해시까지).
다른 모드 .pw.toml 은 그대로 복사, Log Perf 만 뺀다. 원래 팩을 바꾸면 반드시 다시 돌릴 것.
"""

import hashlib
import pathlib
import shutil
import urllib.parse

import refresh

ROOT = pathlib.Path(__file__).resolve().parent.parent
PACK = ROOT / "pack"
OUT = ROOT / "pack-nolp"

PAGES = "https://log090519.github.io/Log-servermodpack/"
NAME = "Log Server (Log Perf 없음)"
SKIP_PREFIX = "Log_Perf-"


def sha512(path):
    digest = hashlib.sha512()
    with open(path, "rb") as handle:
        for chunk in iter(lambda: handle.read(1 << 20), b""):
            digest.update(chunk)
    return digest.hexdigest()


def main():

    if OUT.exists():
        shutil.rmtree(OUT)
    (OUT / "mods").mkdir(parents=True)

    for source in sorted((PACK / "mods").iterdir()):

        if source.name.startswith(SKIP_PREFIX):
            continue

        if source.name.endswith(".pw.toml"):
            shutil.copy2(source, OUT / "mods" / source.name)
            continue

        if source.suffix == ".jar":
            # 원래 팩에 담긴 우리 jar — 그 주소에서 받게 한다
            url = PAGES + "mods/" + urllib.parse.quote(source.name)
            meta = "\n".join([
                'name = "%s"' % source.name.rsplit("-", 1)[0],
                'filename = "%s"' % source.name,
                'side = "both"',
                "",
                "[download]",
                'url = "%s"' % url,
                'hash-format = "sha512"',
                'hash = "%s"' % sha512(source),
                "",
            ])
            (OUT / "mods" / (source.stem + ".pw.toml")).write_text(meta, encoding="utf-8", newline="\n")

    text = (PACK / "pack.toml").read_text(encoding="utf-8")
    first, rest = text.split("\n", 1)
    assert first.startswith("name = ")
    (OUT / "pack.toml").write_text('name = "%s"\n' % NAME + rest, encoding="utf-8", newline="\n")

    # refresh 의 색인 · 해시 계산을 이 폴더에 그대로 쓴다
    saved = refresh.PACK
    refresh.PACK = OUT
    try:
        refresh.main()
    finally:
        refresh.PACK = saved

    print("Log Perf 없는 팩 준비 완료: %s" % OUT)


if __name__ == "__main__":
    main()
