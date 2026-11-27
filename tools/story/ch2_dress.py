# -*- coding: utf-8 -*-
"""2장 길가 · 캠프 꾸미기(11-26 사용자 "스토리에 따라서 필요한 연출을 위해 전처럼 부서진 썰매 등을 표현하는 게 좋아보임,
너무 아무것도 없어 볼 게 없는 느낌이 강함") — 3D 구조물(models)과 소품 블록(props)을 장 파일에 넣는다.

    python tools/story/ch2_dress.py          # 바닥 높이를 run/story_box.txt(2장 판 땅)에서 재서 chapter_02.json 에 넣는다

자리는 장면마다 손으로 고르고(아래 MODELS · POSTS), 높이만 땅에서 잰다. 한겨울 걷는 길(장 파일 주민 walk)에서 1.5칸 안이면
멈추고 알린다(소품 블록은 부딪히니까). 다시 돌려도 같은 결과 — 이 스크립트가 넣은 것("dress": true)만 지우고 다시 넣는다.
"""
import io
import json
import math
import pathlib
import sys

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))
import walk_path as W  # noqa: E402  (story_box.txt 를 읽는다)

ROOT = pathlib.Path(__file__).resolve().parents[2]
CHAPTER = ROOT / 'src/main/resources/log_servermod/story/chapter_02.json'

# (장면, 모델, x, z, 대략 높이, yaw, 배율)
MODELS = [
    # 산 중턱 텐트 — 쉬어 갈 자리: 장작 · 짐 · 잠자리
    ("텐트", "firewood", -1623.4, 1867.6, 162, 30, 0.9),
    ("텐트", "crates", -1628.4, 1877.6, 160, 10, 1.0),
    ("텐트", "backpack", -1627.0, 1873.6, 163, -60, 1.0),
    ("텐트", "bedroll", -1626.4, 1874.8, 163, 80, 1.0),
    ("텐트", "rope_coil", -1631.0, 1879.0, 162, 0, 1.0),
    # 깃발 캠프 위 — 등불 말뚝이 끊긴 자리
    ("깃발 캠프", "stake_broken", -1617.4, 1783.2, 163, 40, 1.4),
    # 서쪽 비탈 — 앞서간 썰매가 미끄러져 부서진 자리
    ("비탈", "sled_broken", -1632.6, 1778.6, 163, 115, 1.1),
    ("비탈", "crate_broken", -1627.4, 1771.2, 165, 20, 1.0),
    ("비탈", "rope_coil", -1638.7, 1768.4, 167, 40, 1.0),
    ("비탈", "stake_broken", -1640.6, 1761.0, 166, -20, 1.4),
    # 동굴 입구 — 불을 끄고 들어갔다
    ("동굴 입구", "torch_down", -1636.0, 1747.6, 156, 15, 1.0),
    ("동굴 입구", "torch_down", -1638.6, 1750.6, 159, -30, 1.0),
    # 동굴 안 — 여럿이 자고 먹은 자리
    ("동굴 안", "bedroll_open", -1655.8, 1747.4, 160, 0, 1.0),
    ("동굴 안", "bedroll_open", -1661.2, 1741.6, 160, 85, 1.0),
    ("동굴 안", "bedroll", -1654.6, 1739.9, 160, 10, 1.0),
    ("동굴 안", "bones", -1658.2, 1742.2, 160, 30, 1.0),
    ("동굴 안", "crate_ajar", -1655.6, 1748.6, 160, 20, 0.9),
    # 3번 캠프 — 오래 비운 캠프, 그런데 텐트 천엔 눈이 없다. 선발대의 붉은 깃발이 아직 걸려 있다
    ("3번 캠프", "flag", -1717.6, 1703.6, 183, 0, 1.0),
    ("3번 캠프", "tent", -1727.4, 1704.2, 183, 20, 1.4),
    ("3번 캠프", "sled", -1727.4, 1707.6, 183, 80, 1.0),
    ("3번 캠프", "crates", -1720.4, 1699.6, 183, -15, 0.9),
    ("3번 캠프", "crate_ajar", -1721.6, 1698.4, 183, 40, 0.8),
    ("3번 캠프", "firewood", -1716.6, 1702.6, 183, -20, 0.8),
    ("3번 캠프", "footprints", -1715.4, 1701.0, 183, 100, 1.0),
    # 하산길 — 내려가는 쪽에도 찍힌 그 발자국
    ("하산길", "footprints", -1641.6, 1754.6, 165, 110, 1.0),
    ("하산길", "footprints", -1636.6, 1762.4, 165, 130, 1.0),
    ("하산길", "footprints", -1632.0, 1768.6, 164, 100, 1.0),
    # 용암 무대 — 두건의 바위턱
    ("용암 무대", "bones", -1652.8, 1728.6, 147, 0, 0.9),
]

# 능선 — 한겨울 길(cave_to_camp3)의 n 번째 점 옆 2칸에: 거꾸로 꽂은 횃불(단서 5) · 옛 돌무더기
BESIDE = [
    ("능선", "torch_down", 'hw_camp3', 10, 1, 15),
    ("능선", "torch_down", 'hw_camp3', 16, -1, 20),
    ("능선", "torch_down", 'hw_camp3', 21, 1, -15),
    ("능선", "cairn", 'hw_camp3', 4, -1, 10),
    ("능선", "cairn", 'hw_camp3', 24, -1, -20),
]

# 등불 말뚝(소품 블록): 가문비 울타리 두 칸 + 등불 — 텐트에서 깃발 캠프까지(단계 2 「한겨울을 따라 깃발 캠프까지」)
POSTS = [(-1623, 1858, 164), (-1623, 1840, 168), (-1623, 1822, 163), (-1619, 1805, 161)]
# 3번 캠프 등불 기둥 — 꺼진 채(등불 대신 쇠사슬만)
DEAD_POSTS = [(-1719, 1703, 183)]

PATH_KEEP = 1.5


def ground(x, z, ref):
    """(x, z) 에서 ref 둘레로 설 수 있는 발 높이(블록 칸 y)와 그 칸의 눈 한 겹 여부."""
    bx, bz = math.floor(x), math.floor(z)
    for d in (0, 1, -1, 2, -2, 3, -3, -4, -5, -6):  # 적어 둔 높이에 가장 가까운 바닥
        y = ref + d
        if W.stand(bx, y, bz):
            return y, W.name((bx, y, bz)) == 'snow'
        if W.name((bx, y, bz)) == 'snow' and W.passable((bx, y + 1, bz)) and W.name((bx, y - 1, bz)) not in W.PASS:
            return y, True
    raise SystemExit(f'바닥 없음: {x} {z} {ref}')


def prints(x, y, z, yaw, scale):
    """발자국 한 줄(모델 footprints 와 같은 자리) → 하나씩 7개(model footprint, "snap" — 서버가 진짜 땅 높이에 붙인다).
    11-27 사용자 "발자국이 위에 떠있는 현상이 2개 있음" — 한 줄짜리는 2.5칸이라 비탈 턱에서 한쪽이 떴다."""
    out = []
    t = math.radians(yaw)
    for i in range(7):
        lx = (-12 + i * 6 + 1.75 - 8) / 16
        lz = ((5 if i % 2 == 0 else 10) + 0.9 - 8) / 16
        # 표시 엔티티의 rotateY(yaw) — x' = x cos + z sin, z' = -x sin + z cos
        wx = x + (lx * math.cos(t) + lz * math.sin(t)) * scale
        wz = z + (-lx * math.sin(t) + lz * math.cos(t)) * scale
        out.append({"world": "expedition", "pos": [round(wx, 2), y, round(wz, 2)], "model": "footprint", "yaw": yaw,
                    "scale": scale, "snap": True})
    return out


def near_path(x, z, paths):
    best = 1e9
    for pts in paths:
        for a, b in zip(pts, pts[1:]):
            best = min(best, W.seg_dist((x, z), (a[0], a[2]), (b[0], b[2])))
    return best


def main():
    d = json.load(io.open(CHAPTER, encoding='utf-8'))
    paths = [n['walk']['path'] for n in d['npcs'] if n.get('walk')]
    d['models'] = [m for m in d['models'] if not m.get('dress')]
    d['props'] = [p for p in d['props'] if not p.get('dress')]
    for scene, model, x, z, ref, yaw, scale in MODELS:
        y, snow = ground(x, z, ref)
        top = y + (0.13 if snow else 0)
        gap = near_path(x, z, paths)
        under = W.name((math.floor(x), y - 1, math.floor(z)))
        print(f'{scene:6} {model:13} ({x}, {top:.2f}, {z})  적은 높이와 {y - ref:+d} · 밑 {under} · 길까지 {gap:.1f}')
        if model == "footprints":
            for each in prints(x, round(top, 2), z, yaw, scale):
                d['models'].append(dict(each, dress=True))
            continue
        d['models'].append({"world": "expedition", "pos": [x, round(top, 2), z], "model": model, "yaw": yaw, "scale": scale, "dress": True})
    # 손으로 넣은 발자국 줄(동굴 앞 넷)도 하나씩으로 — 다시 돌려도 이미 바뀐 건 그대로
    kept = []
    for m in d['models']:
        if m['model'] == 'footprints' and not m.get('dress'):
            kept.extend(prints(m['pos'][0], m['pos'][1], m['pos'][2], m['yaw'], m.get('scale', 1.0)))
        else:
            kept.append(m)
    d['models'] = kept
    walkers = {n['id']: n['walk']['path'] for n in d['npcs'] if n.get('walk')}
    for scene, model, npc, k0, side0, yaw in BESIDE:
        placed = None
        for k in (k0, k0 + 1, k0 - 1, k0 + 2):
            for side in (side0, -side0):
                a, b = walkers[npc][k], walkers[npc][k + 1]
                dx, dz = b[0] - a[0], b[2] - a[2]
                length = math.hypot(dx, dz) or 1
                for dist in (2.0, 2.5, 3.0, 1.6, 3.5):
                    x = round(a[0] + (-dz / length) * side * dist, 1)
                    z = round(a[2] + (dx / length) * side * dist, 1)
                    for dy in (0, 1, -1):
                        if W.stand(math.floor(x), int(a[1]) + dy, math.floor(z)) and near_path(x, z, paths) >= 1.4:
                            placed = (x, int(a[1]) + dy, z)
                            break
                    if placed:
                        break
                if placed:
                    break
            if placed:
                break
        if not placed:
            raise SystemExit(f'옆자리 없음: {npc} {k0}')
        x, y, z = placed
        snow = W.name((math.floor(x), y, math.floor(z))) == 'snow'
        top = y + (0.13 if snow else 0)
        print(f'{scene:6} {model:13} ({x}, {top:.2f}, {z})  길 점 {k0} 둘레 · 길까지 {near_path(x, z, paths):.1f}')
        d['models'].append({"world": "expedition", "pos": [x, round(top, 2), z], "model": model, "yaw": yaw, "scale": 1.0, "dress": True})
    for posts, top_block in ((POSTS, "lantern"), (DEAD_POSTS, "iron_chain")):
        for x, z, ref in posts:
            y, _ = ground(x + 0.5, z + 0.5, ref)
            gap = near_path(x + 0.5, z + 0.5, paths)
            if gap < PATH_KEEP:
                raise SystemExit(f'등불 말뚝이 길 위: {x} {z} ({gap:.1f})')
            print(f'말뚝 ({x}, {y}, {z}) 길까지 {gap:.1f}')
            for k, block in enumerate(("spruce_fence", "spruce_fence", top_block)):
                d['props'].append({"world": "expedition", "pos": [x, y + k, z], "block": block, "dress": True})
    io.open(CHAPTER, 'w', encoding='utf-8', newline='\n').write(json.dumps(d, ensure_ascii=False, indent=2) + '\n')
    print('models', len(d['models']), 'props', len(d['props']))


if __name__ == '__main__':
    main()
