"""프롤로그 첫 장면(10-30 사용자 "난파선 발견은 아예 딴 얼음 지형에서")에 쓸 얼음 바다 후보를 찾는다.

설산 후보 검색기(snowy_candidate_scan.py)와 같은 방식 — 작업 폴더 C:\\MinecraftLog_ServerMod_Work 의 바닐라 26.2 서버를 로컬 전용으로 띄워
임의 시드에서 `/locate biome minecraft:frozen_ocean` → 둘레 512×512 를 만들고 저장된 청크를 검사한다. 백업 · Prism 은 건드리지 않는다.

통과 조건(기본값):
  - 얼음 바다(frozen_ocean · deep_frozen_ocean) 청크 30% 이상
  - 빙산(얼음 바다인데 지표가 y 70 이상) 400칸 이상
  - 난파선 놓을 깊은 곳(물 깊이 15 이상, 빙산 아님) 1,500칸 이상
  - 눈 덮인 뭍(지표 y 64 이상 · 눈 생물 군계) 1,500칸 이상
  - 프롤로그 마을 땅(x -752..-241, z -1184..-673)과 안 겹침 — 한 원본 땅에 같은 좌표로 같이 넣는다

    python tools/world/frozen_sea_scan.py --max-attempts 20
통과한 후보는 C:\\MinecraftLog_ServerMod_Work\\frozen_candidates\\<이름> 에 월드 · candidate.json · 미리보기 그림으로 남는다.
"""
from __future__ import annotations

import argparse
import json
import math
import random
import shutil
import sys
import time
from collections import Counter
from pathlib import Path

sys.path.insert(0, str(Path(__file__).parent))
import snowy_candidate_scan as base  # noqa: E402

WORK = Path(r"C:\MinecraftLog_ServerMod_Work")
VILLAGE = (-752, -1184, -241, -673)
SEA_LEVEL = 62


def overlaps(x0, z0, x1, z1):
    vx0, vz0, vx1, vz1 = VILLAGE
    return not (x1 < vx0 - 64 or x0 > vx1 + 64 or z1 < vz0 - 64 or z0 > vz1 + 64)


def surface_biome(chunk, y):
    sections = chunk.get("sections", [])
    sec = next((s for s in sections if s.get("Y") == y >> 4), None)
    if not sec or "biomes" not in sec:
        return "?"
    pal = sec["biomes"]["palette"]
    if len(pal) == 1:
        return pal[0]
    bits = max(1, math.ceil(math.log2(len(pal))))
    idx = base.unpack_padded(sec["biomes"]["data"], bits, 64)
    return pal[Counter(idx).most_common(1)[0][0]]


def scan(world: Path, center):
    cx, cz = center[0] >> 4, center[1] >> 4
    regions = {}
    region_dir = base.region_dir_for(world)
    stats = Counter()
    deep = []
    chunks = 0
    for x in range(cx - 16, cx + 16):
        for z in range(cz - 16, cz + 16):
            key = (x >> 5, z >> 5)
            if key not in regions:
                p = region_dir / f"r.{key[0]}.{key[1]}.mca"
                regions[key] = p.read_bytes() if p.exists() else None
            if regions[key] is None:
                continue
            c = base.read_chunk(regions[key], x, z)
            if not c:
                continue
            hm = c.get("Heightmaps", {})
            if "WORLD_SURFACE" not in hm or "OCEAN_FLOOR" not in hm:
                continue
            chunks += 1
            biome = surface_biome(c, SEA_LEVEL).replace("minecraft:", "")
            frozen = "frozen_ocean" in biome
            snowy = "snowy" in biome or "frozen" in biome or "ice" in biome or "grove" in biome
            if frozen:
                stats["frozen_chunks"] += 1
            top = base.unpack_padded(hm["WORLD_SURFACE"], 9, 256)
            floor = base.unpack_padded(hm["OCEAN_FLOOR"], 9, 256)
            for i in range(256):
                t = top[i] + base.MIN_BUILD_Y - 1
                f = floor[i] + base.MIN_BUILD_Y - 1
                if frozen and t >= 70:
                    stats["iceberg"] += 1
                elif t <= SEA_LEVEL + 1 and SEA_LEVEL - f >= 15:
                    stats["deep"] += 1
                    deep.append((x * 16 + i % 16, z * 16 + i // 16))
                elif t >= 64 and snowy and not frozen:
                    stats["snowy_land"] += 1
    stats["chunks"] = chunks
    return stats, deep


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--max-attempts", type=int, default=20)
    parser.add_argument("--min-frozen", type=float, default=0.30)
    parser.add_argument("--min-iceberg", type=int, default=400)
    parser.add_argument("--min-deep", type=int, default=1500)
    parser.add_argument("--min-land", type=int, default=1500)
    parser.add_argument("--java", default="java")
    args = parser.parse_args()

    runtime = WORK / "scanner_runtime"
    out_root = WORK / "frozen_candidates"
    out_root.mkdir(exist_ok=True)
    base.prepare_runtime(WORK / "server_backup", runtime)
    java = shutil.which(args.java) or args.java
    base.LOCATE_COMMAND = "locate biome minecraft:frozen_ocean"
    history = WORK / "frozen_scan_history.jsonl"

    for attempt in range(1, args.max_attempts + 1):
        seed = random.randrange(-2 ** 63, 2 ** 63)
        log_path = WORK / f"frozen_scan_{attempt:04d}.log"
        print(f"[{attempt}] 시드 {seed}")
        result = {"attempt": attempt, "seed": seed}
        try:
            center = base.run_candidate(runtime, java, seed, attempt, log_path)
            if center is None:
                result["result"] = "no_frozen_ocean"
                continue
            x0, z0 = ((center[0] >> 4) - 16) * 16, ((center[1] >> 4) - 16) * 16
            x1, z1 = x0 + 511, z0 + 511
            result.update(center={"x": center[0], "z": center[1]}, bounds=[x0, z0, x1, z1])
            if overlaps(x0, z0, x1, z1):
                result["result"] = "overlaps_village"
                print("  마을 땅과 겹침 — 다음")
                continue
            stats, deep = scan(runtime / "world", center)
            result["stats"] = dict(stats)
            frozen_share = stats["frozen_chunks"] / max(1, stats["chunks"])
            ok = (frozen_share >= args.min_frozen and stats["iceberg"] >= args.min_iceberg
                  and stats["deep"] >= args.min_deep and stats["snowy_land"] >= args.min_land)
            print(f"  얼음 바다 {frozen_share:.0%} · 빙산 {stats['iceberg']} · 깊은 곳 {stats['deep']} · 눈 뭍 {stats['snowy_land']}"
                  f" → {'통과' if ok else '탈락'}")
            if not ok:
                result["result"] = "fail"
                continue
            if deep:
                dx = sum(p[0] for p in deep) // len(deep)
                dz = sum(p[1] for p in deep) // len(deep)
                result["deep_center"] = {"x": dx, "z": dz}
            result["result"] = "pass"
            name = f"얼음바다_후보{attempt:02d}_빙산{stats['iceberg']}_X{center[0]}_Z{center[1]}"
            dst = out_root / name
            shutil.move(str(runtime / "world"), str(dst))
            (dst / "candidate.json").write_text(json.dumps(result, ensure_ascii=False, indent=2), encoding="utf-8")
            print(f"  → 남김: {dst}")
        finally:
            with history.open("a", encoding="utf-8") as f:
                f.write(json.dumps(result, ensure_ascii=False) + "\n")
            if (runtime / "world").exists():
                shutil.rmtree(runtime / "world", ignore_errors=True)
            time.sleep(1)


if __name__ == "__main__":
    main()
