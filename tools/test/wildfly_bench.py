"""생야생 비행 미니맵 비교 — ServerMod 개발 클라이언트(DevPreview wildfly)를 팩과 같은 모드 묶음으로 띄워 판마다 잰다.

    python tools/test/wildfly_bench.py nomap jmap xmap xmap jmap nomap   (게임 창이 뜬다 — 사용자가 PC 를 안 쓸 때만)

판마다: run/mods 를 새로 채움(팩의 Sodium · LogPerf · 최적화 모드 + 미니맵) → 미니맵 지도 저장분 지움 → 월드를 wingtest 에서 새로 복사
(x 50000 쪽은 한 번도 안 만든 땅이라 매번 똑같이 새로 생긴다) → 게임 옵션을 LogPerf 벤치와 같게 → 띄우고 기다림 → RESULT 줄을 모음.
끝나면 run/mods · options.txt · 시험 월드 · 지도 저장분을 원래대로.
"""
import pathlib
import shutil
import subprocess
import sys
import zipfile

ROOT = pathlib.Path(r"C:\Users\PC\IdeaProjects\ServerMod")
RUN = ROOT / "run"
HERE = pathlib.Path(__file__).resolve().parent
MAP_JARS = RUN / "minimap-jars"   # 미니맵 jar(모드린스에서 받아 지문 확인한 것) — run/ 이라 git 밖
PACK_ZIP = ROOT / "modpack" / "dist" / "Log_Server_mods.zip"
LOGS = RUN / "testlogs"

# 개발 환경이 이미 넣는 것(fabric-api · FD · ServerMod 본체)과 음성 채팅은 뺀다
SKIP = ("fabric-api-", "farmers-delight-", "Log_ServerMod-", "voicechat-")
MAPS = {
    "nomap": [],
    "jmap": ["journeymap-fabric-26.2-6.0.10.jar"],
    "xmap": ["xaerominimap-fabric-26.2-26.6.1.jar", "xaeroworldmap-fabric-26.2-1.47.1.jar"],
}
MAP_DATA = ["journeymap", "xaero", "XaeroWaypoints", "XaeroWorldMap"]
OPTIONS = {
    "graphicsPreset": '"custom"', "enableVsync": "false", "maxFps": "260", "fullscreen": "true",
    "pauseOnLostFocus": "false", "inactivityFpsLimit": '"minimized"', "renderDistance": "12", "simulationDistance": "12",
}
JAVA_HOME = r"C:\Program Files\Java\latest\jdk-25"


def fill_mods(config):
    mods = RUN / "mods"
    if mods.exists():
        shutil.rmtree(mods)
    mods.mkdir()
    with zipfile.ZipFile(PACK_ZIP) as pack:
        for name in pack.namelist():
            base = name.split("/")[-1]
            if base.endswith(".jar") and not base.startswith(SKIP):
                (mods / base).write_bytes(pack.read(name))
    for jar in MAPS[config]:
        shutil.copy2(MAP_JARS / jar, mods)
    return sorted(p.name for p in mods.iterdir())


def clear_map_data():
    for name in MAP_DATA:
        shutil.rmtree(RUN / name, ignore_errors=True)


def reset_world():
    world = RUN / "saves" / "wildfly"
    shutil.rmtree(world, ignore_errors=True)
    shutil.copytree(RUN / "saves" / "wingtest", world, ignore=shutil.ignore_patterns("session.lock"))


def set_options():
    path = RUN / "options.txt"
    lines = path.read_text(encoding="utf-8").splitlines()
    seen = set()
    for i, line in enumerate(lines):
        key = line.split(":", 1)[0]
        if key in OPTIONS:
            lines[i] = key + ":" + OPTIONS[key]
            seen.add(key)
    lines += [k + ":" + v for k, v in OPTIONS.items() if k not in seen]
    path.write_text("\n".join(lines) + "\n", encoding="utf-8")


def run(label, index):
    log = LOGS / ("wildfly-%02d-%s.log" % (index, label))
    env = dict(__import__("os").environ, JAVA_HOME=JAVA_HOME,
               JAVA_TOOL_OPTIONS="-Dservermod.preview=wildfly -Dservermod.benchlabel=" + label)
    with open(log, "w", encoding="utf-8", errors="replace") as out:
        process = subprocess.Popen([str(ROOT / "gradlew.bat"), "runClient", "--console=plain",
                                    "--args=--quickPlaySingleplayer wildfly"], cwd=ROOT, env=env, stdout=out,
                                   stderr=subprocess.STDOUT)
        try:
            process.wait(timeout=900)
        except subprocess.TimeoutExpired:
            process.kill()
            print("  15분 넘어 멈춤", flush=True)
    text = log.read_text(encoding="utf-8", errors="replace")
    results = [line[line.index("RESULT"):] for line in text.splitlines() if "[wildfly] RESULT" in line]
    closed = [line[line.index("[wildfly]"):] for line in text.splitlines() if "[wildfly] 열린 창" in line]
    return results, closed


def main():
    order = sys.argv[1:] or ["nomap", "jmap", "xmap", "xmap", "jmap", "nomap"]
    LOGS.mkdir(parents=True, exist_ok=True)
    options_backup = (RUN / "options.txt").read_text(encoding="utf-8")
    had_mods = (RUN / "mods").exists() and any((RUN / "mods").iterdir())
    summary = []
    try:
        for index, label in enumerate(order, 1):
            print("▶", index, label, flush=True)
            mods = fill_mods(label)
            print("  모드:", ", ".join(mods), flush=True)
            clear_map_data()
            reset_world()
            set_options()
            results, closed = run(label, index)
            for line in closed:
                print("  ", line, flush=True)
            if not results:
                print("  결과 없음 — 로그를 볼 것", flush=True)
            for line in results:
                print("  ", line, flush=True)
                summary.append(line)
    finally:
        (RUN / "options.txt").write_text(options_backup, encoding="utf-8")
        if not had_mods:
            shutil.rmtree(RUN / "mods", ignore_errors=True)
        shutil.rmtree(RUN / "saves" / "wildfly", ignore_errors=True)
        clear_map_data()
    print("\n== 요약")
    for line in summary:
        print(line)


if __name__ == "__main__":
    main()
