"""새로 빌드한 모드 jar 을 팩에 넣고 갱신한다.

    ./gradlew build
    python modpack/tools/release.py

하는 일:
  1. gradle.properties 의 mod_version 을 읽어 build/libs 에서 해당 jar 을 찾는다
  2. pack/mods 의 옛 Log_ServerMod-*.jar 을 지우고 새 것을 넣는다
  3. pack.toml 의 version 을 모드 버전과 맞춘다
  4. refresh.py 를 돌려 해시를 다시 계산한다

우리 모드만 팩에 직접 담는다. Fabric API 와 Farmer's Delight 는 각자의 공식
주소에서 받아가도록 .pw.toml 로만 걸어뒀다 — 남의 모드를 재배포하지 않기 위해서다.
"""

import pathlib
import re
import shutil
import sys

import refresh
import variants

ROOT = pathlib.Path(__file__).resolve().parent.parent
PROJECT = ROOT.parent
MODS = ROOT / "pack" / "mods"

JAR_PREFIX = "Log_ServerMod-"


def mod_version():

    text = (PROJECT / "gradle.properties").read_text(encoding="utf-8")
    match = re.search(r"^mod_version=(.+)$", text, re.M)

    if not match:
        sys.exit("gradle.properties 에서 mod_version 을 찾지 못했습니다.")

    return match.group(1).strip()


def copy_jar(version):

    source = PROJECT / "build" / "libs" / ("%s%s.jar" % (JAR_PREFIX, version))

    if not source.is_file():
        sys.exit("빌드된 jar 이 없습니다: %s\n먼저 ./gradlew build 를 돌리세요." % source)

    for old in MODS.glob(JAR_PREFIX + "*.jar"):
        if old.name != source.name:
            old.unlink()
            print("옛 jar 제거: " + old.name)

    MODS.mkdir(parents=True, exist_ok=True)
    shutil.copy2(source, MODS / source.name)

    print("jar 반영: " + source.name)


def set_pack_version(version):

    pack = ROOT / "pack" / "pack.toml"
    text = pack.read_text(encoding="utf-8")

    text, count = re.subn(r'^version = ".*"$', 'version = "%s"' % version, text, count=1, flags=re.M)

    if count != 1:
        sys.exit("pack.toml 의 version 줄을 찾지 못했습니다.")

    pack.write_text(text, encoding="utf-8", newline="\n")


def main():

    version = mod_version()

    copy_jar(version)
    set_pack_version(version)
    refresh.main()
    # Log Perf 를 뺀 팩도 같이 맞춘다(10-15)
    variants.main()

    print()
    print("팩 버전 %s 준비 완료. pack/ 폴더를 호스팅에 올리면 끝입니다." % version)


if __name__ == "__main__":
    main()
