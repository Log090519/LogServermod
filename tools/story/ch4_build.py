# -*- coding: utf-8 -*-
"""4장 「끊어진 다리」 장 파일을 만든다(12-03). 땅 위 길은 2장 장 파일의 확인된 길, 새 무대는 모두 땅속에 판다(채우기).

  python tools/story/ch4_build.py     # → src/main/resources/log_servermod/story/chapter_04.json
  python tools/story/dialog_doc.py 4  # → docs/story/4장_전체대사.md

땅속 무대(2장 동굴 서쪽 벽 x -1664 에서 서쪽으로) — 방마다 돌 껍데기를 먼저 채우고 안을 판다(둘레 땅 모양 · 물 · 자연 동굴과 상관없이 닫힌 방):
  별지기 문(x -1664) → 굴(바닥 159) → 내리막 계단 20칸 → 땅속 골짜기 동쪽 턱(바닥 139, 끊어진 밧줄 다리)
  → (쇠사슬로 내려감) 골짜기 바닥 얼음 굴(바닥 112, 벽에 「얼음 속의 눈」) → 오르막 계단 12칸 → 선발대 은신처(바닥 124)
  → 북쪽 바위 틈 오르막 14칸(무너지는 곳) → 밖(깃발 캠프로 옮김)
"""
import json
import math
import os

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', '..')
STORY = os.path.join(ROOT, 'src', 'main', 'resources', 'log_servermod', 'story')
c2 = json.load(open(os.path.join(STORY, 'chapter_02.json'), encoding='utf-8'))
npc2 = {n['id']: n for n in c2['npcs']}

W = 'expedition'
HW = '원정대장 한겨울'
HW_SKIN = 'log_servermod:entity/story/han_gyeoul'
DANBI = '단비'
DANBI_SKIN = 'log_servermod:entity/story/danbi'
SLED = '썰매꾼'
HOOD = '검은 두건'
ME = '나'


def line(who, text):
    return [who, text]


def spot(pos, yaw):
    return {'world': W, 'pos': pos, 'yaw': yaw}


def near(p, c, r):
    return math.dist((p[0], p[2]), (c[0], c[2])) <= r


# ================================================================ 땅속 무대(채우기)
fills = []


def fill(a, b, block):
    fills.append({'world': W, 'from': list(a), 'to': list(b), 'block': block})


# 2장 동굴(굴길 · 방) — 2장 장 파일 그대로, 용암 무대는 뺌
fills += [f for f in c2['fills'] if f['from'][1] >= 159]

DOOR_X = -1664
Z0, Z1 = 1743, 1745                      # 굴 · 계단 · 오르막 너비(z)
STAIR1 = [(-1677 - i, 158 - i) for i in range(20)]   # (x, 바닥) — 내리막
STAIR2 = [(-1746 - i, 113 + i) for i in range(12)]   # (x, 바닥) — 얼음 굴 끝에서 은신처로 오르막
CREVICE = [(1736 - j, 125 + j) for j in range(14)]   # (z, 바닥) — 은신처 북쪽 바위 틈 오르막
CX0, CX1 = -1766, -1764                  # 바위 틈 너비(x)

def hollow(a, b, block):
    """a ~ b 상자의 여섯 면(속은 그대로) — 방 껍데기."""
    (x0, y0, z0), (x1, y1, z1) = a, b
    fill((x0, y0, z0), (x0, y1, z1), block)
    fill((x1, y0, z0), (x1, y1, z1), block)
    fill((x0, y0, z0), (x1, y1, z0), block)
    fill((x0, y0, z1), (x1, y1, z1), block)
    fill((x0, y0, z0), (x1, y0, z1), block)
    fill((x0, y1, z0), (x1, y1, z1), block)


# 1) 껍데기(돌) — 방은 여섯 면, 계단 · 바위 틈은 칸마다 얇게
fill((-1676, 158, Z0 - 1), (-1665, 164, Z1 + 1), 'stone')                 # 굴
for x, floor in STAIR1:
    fill((x, floor - 1, Z0 - 1), (x, floor + 5, Z1 + 1), 'stone')          # 내리막
hollow((-1725, 118, 1735), (-1696, 148, 1753), 'stone')                  # 땅속 골짜기(바닥 118)
for x, floor in STAIR2:
    fill((x, floor - 1, Z0 - 1), (x, floor + 5, Z1 + 1), 'stone')          # 오르막
hollow((-1772, 124, 1736), (-1757, 131, 1752), 'stone')                  # 은신처
for z, floor in CREVICE:
    fill((CX0 - 1, floor - 1, z), (CX1 + 1, floor + 5, z), 'stone')        # 바위 틈
fill((CX0 - 1, 137, 1722), (CX1 + 1, 144, 1722), 'stone')                # 바위 틈 끝 막음
# 2) 골짜기 — 위쪽을 비우고 양쪽 턱(바닥 139)을 다시 채움, 가운데(x -1717..-1701)가 골
fill((-1724, 119, 1736), (-1697, 147, 1752), 'air')
fill((-1700, 119, 1736), (-1697, 139, 1752), 'stone')     # 동쪽 턱
fill((-1724, 119, 1736), (-1718, 139, 1752), 'stone')     # 서쪽 턱
# 3) 얼음 굴 — 얼음 띠(한 겹 벽 · 바닥 · 천장)를 채우고 굴을 판 뒤, 골 밑에서는 천장을 터서 위로 트이게
fill((-1746, 112, 1740), (-1697, 119, 1748), 'packed_ice')
fill((-1745, 113, 1741), (-1698, 118, 1747), 'air')
fill((-1717, 119, 1741), (-1701, 119, 1747), 'air')
# 4) 굴 · 계단 · 은신처 · 바위 틈 파기
fill((-1676, 160, Z0), (-1665, 163, Z1), 'air')
for x, floor in STAIR1:
    fill((x, floor + 1, Z0), (x, floor + 4, Z1), 'air')
for x, floor in STAIR2:
    fill((x, floor + 1, Z0), (x, floor + 4, Z1), 'air')
fill((-1771, 125, 1737), (-1758, 130, 1751), 'air')
for z, floor in CREVICE:
    fill((CX0, floor + 1, z), (CX1, floor + 4, z), 'air')

# 얼음 속의 눈 — 얼음 굴 북쪽 벽(z 1740), 서쪽 턱 밑. 감긴 모양은 가운데 줄만 짙은 얼음(가는 틈)
EYE_X = list(range(-1726, -1719))        # -1726 .. -1720
EYE_Z = 1740
OPEN = {
    116: ['packed_ice', 'sea_lantern', 'sea_lantern', 'black_concrete', 'sea_lantern', 'sea_lantern', 'packed_ice'],
    115: ['sea_lantern', 'sea_lantern', 'light_blue_concrete', 'black_concrete', 'light_blue_concrete', 'sea_lantern', 'sea_lantern'],
    114: ['packed_ice', 'sea_lantern', 'sea_lantern', 'black_concrete', 'sea_lantern', 'sea_lantern', 'packed_ice'],
}
eye_open, eye_closed = [], []
for y, row in OPEN.items():
    for x, block in zip(EYE_X, row):
        eye_open.append({'pos': [x, y, EYE_Z], 'block': block})
        closed = 'blue_ice' if y == 115 else 'packed_ice'
        eye_closed.append({'pos': [x, y, EYE_Z], 'block': closed})
        fill((x, y, EYE_Z), (x, y, EYE_Z), closed)

# 별지기 문 — 판돌 3×3, 가운데 별(바다 랜턴). 누르면 통째로 열린다(살펴보기 becomes air)
DOOR = [[DOOR_X, y, z] for y in (160, 161, 162) for z in (Z0, 1744, Z1)]
for x, y, z in DOOR:
    fill((x, y, z), (x, y, z), 'sea_lantern' if (y, z) == (161, 1744) else 'chiseled_stone_bricks')

# ================================================================ 소품
props = []


def prop(pos, block):
    props.append({'world': W, 'pos': list(pos), 'block': block})


# 굴 · 계단 등불(천장에 매단 등)
prop((-1668, 163, 1744), 'lantern[hanging=true]')
prop((-1674, 163, 1744), 'lantern[hanging=true]')
for i in (5, 12, 18):
    x, floor = STAIR1[i]
    prop((x, floor + 4, 1744), 'lantern[hanging=true]')
# 골짜기 동쪽 턱 — 난간(울타리), 다리 기둥 둘(밧줄이 잘린 자리), 기둥 사이는 안 보이는 벽
for z in list(range(1736, 1743)) + list(range(1746, 1753)):
    prop((-1700, 140, z), 'spruce_fence')
for z in (1743, 1745):
    prop((-1700, 140, z), 'spruce_fence')
    prop((-1700, 141, z), 'spruce_fence')
prop((-1700, 140, 1744), 'barrier')
prop((-1700, 141, 1744), 'barrier')
# 끊어진 다리 — 양쪽 턱에서 골로 판자 세 장씩, 끝에 늘어진 쇠사슬(밧줄 자리)
for x in (-1701, -1702, -1703):
    prop((x, 139, 1744), 'spruce_slab[type=top]')
for y in range(134, 139):
    prop((-1703, y, 1743), 'iron_chain')
    prop((-1703, y, 1745), 'iron_chain')
for x in (-1715, -1716, -1717):
    prop((x, 139, 1744), 'spruce_slab[type=top]')
for y in range(132, 139):
    prop((-1715, y, 1745), 'iron_chain')
for z in (1743, 1745):
    prop((-1718, 140, z), 'spruce_fence')
    prop((-1718, 141, z), 'spruce_fence')
# 골 아래로 늘어뜨린 쇠사슬(동쪽 턱 남쪽) — 잡고 내려간다
CHAIN_TOP = (-1701, 140, 1750)
for y in range(120, 141):
    prop((-1701, y, 1750), 'iron_chain')
# 빛(안 보이는 빛 블록) — 턱 · 얼음 굴 · 은신처
# (12-04 미리보기 사진 — 5 ~ 7 은 거의 까맣고 어두운 구석엔 몹이 생겨서 9 ~ 12 로. 눈 둘레는 눈빛이 돋보이게 비움)
for pos, level in [((-1698, 143, 1739), 12), ((-1698, 143, 1749), 12), ((-1721, 143, 1744), 11), ((-1709, 146, 1744), 10),
                   ((-1700, 117, 1744), 9), ((-1707, 117, 1744), 9), ((-1714, 117, 1744), 9), ((-1730, 117, 1744), 9),
                   ((-1737, 117, 1744), 9), ((-1742, 117, 1744), 9),
                   ((-1752, 121, 1744), 10), ((-1764, 129, 1744), 12), ((-1768, 129, 1740), 11), ((-1768, 129, 1748), 11),
                   ((-1760, 129, 1740), 10), ((-1760, 129, 1748), 10), ((-1765, 135, 1729), 10), ((-1765, 139, 1725), 10)]:
    prop(pos, 'light[level=%d]' % level)
# 은신처 — 대장 수첩(독서대) · 얼어붙은 짐(상자) · 벽의 칼자국 · 꺼진 모닥불
LECTERN = (-1770, 125, 1744)
PACK = (-1769, 125, 1739)
MARKS = (-1772, 126, 1747)
prop(LECTERN, 'lectern[facing=east,has_book=true]')
prop(PACK, 'chest[facing=south]')
prop((-1769, 126, 1739), 'snow[layers=2]')
prop(MARKS, 'chiseled_stone_bricks')
prop((-1765, 125, 1745), 'campfire[lit=false]')

# ================================================================ 3D 구조물 — 땅 위 길은 2장 것, 은신처는 새로
models = []
ROUTE = [(-1625, 1872), (-1620, 1788), (-1636, 1764), (-1658, 1744)]
for m in c2['models']:
    if m['model'] in ('footprint', 'banner_black'):
        continue
    if any(near(m['pos'], (c[0], 0, c[1]), 14) for c in ROUTE):
        models.append(m)


def model(name, pos, yaw, scale=1.0):
    models.append({'world': W, 'model': name, 'pos': list(pos), 'yaw': yaw, 'scale': scale, 'dress': True})


model('bedroll', (-1768.2, 125, 1749.0), 80)
model('bedroll_open', (-1764.6, 125, 1749.6), 95)
model('backpack', (-1770.4, 125, 1741.2), -30)
model('crate_ajar', (-1760.6, 125, 1738.4), 20, 0.9)
model('crates', (-1759.6, 125, 1750.0), -10, 0.9)
model('rope_coil', (-1767.0, 125, 1738.0), 0)
model('firewood', (-1763.8, 125, 1746.2), 30, 0.8)
model('bones', (-1724.2, 113, 1746.4), 40, 0.9)     # 눈 앞 — 먼저 지나간 무엇

# ================================================================ 길(걷는 사람)
last2 = npc2['hw_last2']['walk']['path']   # 텐트 → 깃발 캠프
trail = npc2['hw_trail']['walk']['path']   # 깃발 캠프 → 비탈
front = npc2['hw_front']['walk']['path']   # 비탈 → 굴 앞
cave = npc2['hw_cave']['walk']['path']     # 굴 앞 → 굴 안


def walk(start, path, speed, wait, behind=False, end=None):
    pts = [start] + [p for p in path if p != start]
    if end is not None and pts[-1] != end:
        pts.append(end)
    w = {'path': pts, 'speed': speed, 'wait': wait}
    if behind:
        w['behind'] = True
    return w


TENT_DANBI = [-1624.5, 163, 1873.5]
TENT_HW = [-1625.5, 163, 1871.5]
FLAG_DANBI = [-1621.5, 163, 1790.5]
FLAG_HW = [-1621.5, 162, 1799.5]
CAVE_DANBI = [-1662.5, 160, 1742.5]
CAVE_HW = [-1657.5, 160, 1747.5]
LEDGE_DANBI = [-1698.5, 140, 1740.5]
LEDGE_HW = [-1698.5, 140, 1748.5]
GAL_START = [-1700.5, 113, 1744.5]
GAL_HW = [-1700.5, 113, 1746.5]
GAL_DANBI = [-1743.5, 113, 1743.5]
GAL_END_HW = [-1740.5, 113, 1746.5]
HIDE_DANBI = [-1768.5, 125, 1742.5]
HIDE_HW = [-1766.5, 125, 1747.5]
CREV_DANBI = [-1765.5, 139, 1723.5]
OUT = [-1621.5, 162, 1799.5]
OUT_DANBI = [-1621.5, 163, 1790.5]

TUNNEL = [[-1662.5, 160, 1744.5], [-1665.5, 160, 1744.5], [-1676.5, 160, 1744.5], [-1696.5, 140, 1744.5]]
UP_STAIRS = [[-1745.5, 113, 1744.5], [-1757.5, 125, 1744.5]]
CREVICE_PATH = [[-1765.5, 125, 1738.5], [-1765.5, 125, 1737.5], [-1765.5, 126, 1736.5], [-1765.5, 139, 1723.5]]

npcs = [
    {'id': 'sled_tent', 'name': SLED, 'profession': 'leatherworker', 'world': W, 'pos': [-1630.5, 160, 1874.5], 'yaw': -90, 'role': 'exit'},
    {'id': 'danbi_tent', 'name': DANBI, 'skin': DANBI_SKIN, 'look_at_player': True, 'profession': 'cleric', 'world': W,
     'pos': TENT_DANBI, 'yaw': -70, 'to_step': 0},
    {'id': 'hw_tent', 'name': HW, 'skin': HW_SKIN, 'look_at_player': True, 'profession': 'cartographer', 'world': W,
     'pos': TENT_HW, 'yaw': -60, 'to_step': 0},
    {'id': 'danbi_flag', 'name': DANBI, 'skin': DANBI_SKIN, 'look_at_player': True, 'profession': 'cleric', 'world': W,
     'pos': FLAG_DANBI, 'yaw': 180, 'from_step': 1, 'to_step': 1,
     'walk': walk(TENT_DANBI, last2[:last2.index(FLAG_DANBI) + 1], 0.16, 8)},
    {'id': 'hw_flag', 'name': HW, 'skin': HW_SKIN, 'look_at_player': True, 'profession': 'cartographer', 'world': W,
     'pos': FLAG_HW, 'yaw': 180, 'from_step': 1, 'to_step': 1,
     'walk': walk(TENT_HW, last2[1:last2.index(FLAG_HW) + 1], 0.16, 6, behind=True)},
    {'id': 'danbi_cave', 'name': DANBI, 'skin': DANBI_SKIN, 'look_at_player': True, 'profession': 'cleric', 'world': W,
     'pos': CAVE_DANBI, 'yaw': -90, 'from_step': 2, 'to_step': 3,
     'walk': walk(FLAG_DANBI, trail + front[1:] + cave[1:3] + [[-1656.5, 160, 1746.5], [-1661.5, 160, 1746.5]], 0.16, 8, end=CAVE_DANBI)},
    {'id': 'hw_cave4', 'name': HW, 'skin': HW_SKIN, 'look_at_player': True, 'profession': 'cartographer', 'world': W,
     'pos': CAVE_HW, 'yaw': 120, 'from_step': 2, 'to_step': 3,
     'walk': walk(FLAG_HW, trail + front[1:] + cave[1:3], 0.16, 6, behind=True, end=CAVE_HW)},
    {'id': 'danbi_ledge', 'name': DANBI, 'skin': DANBI_SKIN, 'look_at_player': True, 'profession': 'cleric', 'world': W,
     'pos': LEDGE_DANBI, 'yaw': 90, 'from_step': 4, 'to_step': 6,
     'walk': walk(CAVE_DANBI, TUNNEL, 0.14, 8, end=LEDGE_DANBI)},
    {'id': 'hw_ledge', 'name': HW, 'skin': HW_SKIN, 'look_at_player': True, 'profession': 'cartographer', 'world': W,
     'pos': LEDGE_HW, 'yaw': 90, 'from_step': 4, 'to_step': 6,
     'walk': walk(CAVE_HW, [[-1661.5, 160, 1746.5], [-1663.5, 160, 1744.5]] + TUNNEL[2:], 0.14, 6, behind=True, end=LEDGE_HW)},
    # 얼음 굴 — 단비는 눈이 감긴 사이 먼저 건너 끝에서 기다린다. 한겨울은 맨 뒤
    {'id': 'danbi_gallery', 'name': DANBI, 'skin': DANBI_SKIN, 'look_at_player': True, 'profession': 'cleric', 'world': W,
     'pos': GAL_DANBI, 'yaw': -90, 'from_step': 7, 'to_step': 8},
    {'id': 'hw_gallery', 'name': HW, 'skin': HW_SKIN, 'look_at_player': True, 'profession': 'cartographer', 'world': W,
     'pos': GAL_HW, 'yaw': 90, 'from_step': 7, 'to_step': 7},
    {'id': 'hw_cross', 'name': HW, 'skin': HW_SKIN, 'look_at_player': True, 'profession': 'cartographer', 'world': W,
     'pos': GAL_END_HW, 'yaw': -90, 'from_step': 8, 'to_step': 8,
     'walk': walk(GAL_HW, [], 0.2, 80, end=GAL_END_HW)},
    {'id': 'danbi_hide', 'name': DANBI, 'skin': DANBI_SKIN, 'look_at_player': True, 'profession': 'cleric', 'world': W,
     'pos': HIDE_DANBI, 'yaw': -90, 'from_step': 9, 'to_step': 12,
     'walk': walk(GAL_DANBI, UP_STAIRS, 0.14, 8, end=HIDE_DANBI)},
    {'id': 'hw_hide', 'name': HW, 'skin': HW_SKIN, 'look_at_player': True, 'profession': 'cartographer', 'world': W,
     'pos': HIDE_HW, 'yaw': -60, 'from_step': 9, 'to_step': 14,
     'walk': walk(GAL_END_HW, UP_STAIRS, 0.14, 6, behind=True, end=HIDE_HW)},
    {'id': 'danbi_run', 'name': DANBI, 'skin': DANBI_SKIN, 'look_at_player': True, 'profession': 'cleric', 'world': W,
     'pos': CREV_DANBI, 'yaw': 0, 'from_step': 13, 'to_step': 14,
     'walk': walk(HIDE_DANBI, CREVICE_PATH, 0.18, 6, end=CREV_DANBI)},
    {'id': 'danbi_out', 'name': DANBI, 'skin': DANBI_SKIN, 'look_at_player': True, 'profession': 'cleric', 'world': W,
     'pos': OUT_DANBI, 'yaw': 0, 'from_step': 15},
]

places = [
    {'id': 'ch4_flag', 'name': '깃발 캠프', 'world': W, 'pos': [-1620.5, 164, 1788.5], 'radius': 4.5},
    {'id': 'ch4_cave_in', 'name': '까마귀 굴 안쪽', 'world': W, 'pos': [-1660.5, 160, 1744.5], 'radius': 3},
    {'id': 'ch4_ledge', 'name': '땅속 골짜기', 'world': W, 'pos': [-1698.5, 140, 1744.5], 'radius': 2.5},
    {'id': 'ch4_gallery', 'name': '얼음 굴', 'world': W, 'pos': [-1721.5, 115, 1744.5], 'radius': 25},
    {'id': 'ch4_gallery_end', 'name': '얼음 굴 끝', 'world': W, 'pos': [-1742.5, 113, 1744.5], 'radius': 2.5},
    {'id': 'ch4_hideout', 'name': '선발대의 은신처', 'world': W, 'pos': [-1764.5, 125, 1744.5], 'radius': 4},
    {'id': 'ch4_crevice', 'name': '북쪽 바위 틈', 'world': W, 'pos': [-1765.0, 134, 1728.5], 'radius': 2.5},
    {'id': 'ch4_crevice_top', 'name': '바위 틈 끝', 'world': W, 'pos': [-1765.0, 139, 1723.5], 'radius': 2},
]

TENT = [-1621.5, 162, 1874.5]
EYE = {'world': W, 'area': 'ch4_gallery', 'open': eye_open, 'closed': eye_closed, 'open_ticks': 60, 'closed_ticks': [50, 110],
       'warn_ticks': 24, 'reset': {'world': W, 'pos': GAL_START, 'yaw': 90}}
COLLAPSE = {'world': W, 'from': [CX0, 125, 1733], 'to': [CX1, 132, 1736], 'block': 'cobblestone', 'ticks': 50,
            'safe': {'world': W, 'pos': [-1765.0, 134, 1728.5], 'yaw': 180}}

steps = [
    # 0 · 산 중턱 텐트 — 두 주 뒤
    {'scenes': [{'at': 0, 'bars': False, 'shots': [{'ms': 4200, 'fade_in': 1500, 'text': '4장', 'title': '끊어진 다리'}]}],
     'spot': spot(TENT, 130),
     'dialog': [
         line('', '두 주가 지났다. 산 중턱 텐트에 다시 불이 피었다.'),
         line(DANBI, '발 다 나았어요. 보세요, 뛰어도 하나도 안 아파요.'),
         line(HW, '뛰지는 마라. 눈 밑이 다 얼음이다.'),
         line(ME, '단비가 웃는다. 그믐 밤 이후 처음 보는 얼굴이다.'),
     ],
     'objective': {'type': 'talk', 'npc': 'danbi_tent', 'text': '단비에게 말 걸기'}},

    # 1 · 길잡이 단비
    {'spot': spot(TENT, 130),
     'dialog': [
         line(DANBI, '박사님이 그러셨죠. 선발대는 다리 건너로 갔다고.'),
         line(DANBI, '그 다리로 가는 길은 별지기만 알아요. 까마귀 굴 안쪽에서 시작해요.'),
         line(HW, '그 굴에서 하룻밤 숨었다. 안쪽엔 벽뿐이었다.'),
         line(DANBI, '벽처럼 보이게 만든 문이에요. 제가 열 수 있어요.'),
         line(HW, '…앞장서라. 이번엔 네가 길잡이다.'),
         line(ME, '한겨울이 남에게 앞자리를 내주는 건 처음 본다.'),
     ],
     'objective': {'type': 'go', 'place': 'ch4_flag', 'text': '단비를 따라 깃발 캠프까지 오르기'}},

    # 2 · 깃발 캠프 — 열일곱 밤 · 할머니
    {'spot': spot([-1620.5, 164, 1788.5], 180),
     'dialog': [
         line('', '빨간 깃발이 바람에 떨고 있다. 텐트 기둥의 칼자국 열일곱 줄도 그대로다.'),
         line(DANBI, '선발대가 열일곱 밤을 버틴 자리죠.'),
         line(DANBI, '열여덟째 밤엔 여기 없었을 거예요. 까마귀가 오면 별지기의 길로 피하라고, 할머니가 늘 그러셨대요.'),
         line(HW, '…할머니?'),
         line(DANBI, '저희 할머니도 별지기였어요. 제가 아주 어릴 때 돌아가셨지만요.'),
         line('', '한겨울이 대답 없이 깃발을 올려다본다.'),
     ],
     'objective': {'type': 'go', 'place': 'ch4_cave_in', 'text': '단비를 따라 까마귀 굴 안쪽으로'}},

    # 3 · 별지기 문
    {'spot': spot([-1658.5, 160, 1745.5], 90),
     'dialog': [
         line('', '굴 안은 차갑다. 바닥에 검은 깃털이 흩어져 있다. 까마귀단이 다녀간 뒤로 아무도 오지 않았다.'),
         line(DANBI, '여기예요. 이 벽.'),
         line('', '서쪽 벽에 결이 다른 판돌이 박혀 있다. 가운데에 작은 별이 희미하게 빛난다.'),
         line(ME, '지난번엔 그냥 지나쳤다. 이렇게 가까이 있었는데.'),
         line(DANBI, '별을 누르면 열려요. 눌러 보세요.'),
     ],
     'objective': {'type': 'inspect_all', 'world': W, 'text': '별지기 문의 별 누르기', 'spots': [
         {'pos': [DOOR_X, 161, 1744], 'also': [c for c in DOOR if c != [DOOR_X, 161, 1744]], 'becomes': 'air', 'dialog': [
             line('', '별을 누르자 돌 안쪽에서 무언가 맞물리는 소리가 난다.'),
             line('', '판돌이 통째로 가라앉고, 차가운 바람이 안쪽에서 불어 나온다.'),
         ]},
     ]}},

    # 4 · 별지기의 길
    {'spot': spot([-1667.5, 160, 1744.5], 90),
     'dialog': [
         line(DANBI, '별지기의 길이에요. 계단이 길어요. 미끄러우니까 벽을 짚으세요.'),
         line(HW, '뒤는 내가 본다.'),
         line(ME, '천장에 매달린 등불이 하나둘 이어진다. 누군가 오래도록 이 길을 돌봐 왔다.'),
     ],
     'objective': {'type': 'go', 'place': 'ch4_ledge', 'text': '단비를 따라 별지기의 길 내려가기'}},

    # 5 · 땅속 골짜기 — 다리가 없다
    {'spot': spot([-1697.5, 140, 1744.5], 90),
     'dialog': [
         line('', '계단 끝에서 갑자기 앞이 트인다. 산속에 이런 골짜기가 숨어 있었다.'),
         line('', '건너편까지는 스무 걸음 남짓. 그 사이를 잇던 밧줄 다리는 없다. 양쪽 끝에 판자 몇 장만 매달려 있다.'),
         line(DANBI, '다리가… 없어요.'),
         line(HW, '기둥을 봐라.'),
     ],
     'objective': {'type': 'inspect', 'world': W, 'pos': [-1700, 141, 1743],
                   'also': [[-1700, 140, 1743], [-1700, 140, 1745], [-1700, 141, 1745]], 'text': '다리 기둥의 밧줄 살펴보기'}},

    # 6 · 끊어진 다리 · 얼음 속의 눈
    {'clue': 8,
     'spot': spot([-1697.5, 140, 1744.5], 90),
     'dialog': [
         line('', '기둥에 감긴 밧줄 끝이 칼로 그은 듯 반듯하다.'),
         line(ME, '1장에서 본 잘린 밧줄과 같다. 누군가 일부러 잘랐다.'),
         line(HW, '선발대가 건넌 뒤에 끊은 거다. 쫓아오지 못하게… 아니면 돌아오지 못하게.'),
         line(HW, '돌아간다.'),
         line(DANBI, '돌아갈 필요 없어요. 아래로 가면 돼요. 골짜기 밑에 얼음 굴이 건너편까지 이어져요.'),
         line(DANBI, '그런데 그 굴엔… 잠든 게 있어요. 별지기들은 「얼음 속의 눈」이라고 불러요.'),
         line(ME, '굴 벽에 그려져 있던 얼음 속의 눈. 그림이 아니었다.'),
         line(DANBI, '눈이 떠 있을 땐 절대 움직이면 안 돼요. 감기면 걷고, 떠지면 멈추고. 그것만 지키면 돼요.'),
         line(HW, '쇠사슬을 타고 내려간다. 단비가 먼저.'),
     ],
     'objective': {'type': 'inspect', 'world': W, 'pos': list(CHAIN_TOP), 'also': [[-1701, 139, 1750]],
                   'text': '골짜기 아래로 늘어뜨린 쇠사슬 잡기'}},

    # 7 · 얼음 굴 — 눈 뜰 때 멈추기
    {'warp': {'world': W, 'pos': GAL_START, 'yaw': 90, 'first': True, 'fade': 700},
     'scenes': [{'at': 0, 'bars': False, 'shots': [{'ms': 1500, 'fade_in': 1500}]}],
     'eye': EYE,
     'dialog': [
         line('', '쇠사슬을 타고 한참을 내려간다. 발밑에 푸른 얼음 굴이 열린다.'),
         line('', '단비는 벌써 굴 저쪽 끝에 닿아 손짓하고 있다. 눈이 감긴 사이에 건넌 것이다.'),
         line(HW, '네 차례다. 나는 맨 뒤에 간다.'),
         line(HW, '숨소리가 들리면 멈춰라. 눈이 감길 때까지 꼼짝 마라.'),
     ],
     'objective': {'type': 'go', 'place': 'ch4_gallery_end', 'text': '눈이 감겼을 때만 걸어서 얼음 굴 끝까지 가기'}},

    # 8 · 굴 끝 — 한겨울이 건너온다
    {'spot': spot([-1741.5, 113, 1744.5], 90),
     'dialog': [
         line('', '굴 끝에 닿자 다리가 풀린다. 단비가 팔을 붙잡아 준다.'),
         line(DANBI, '잘했어요. 저는 처음에 세 번이나 다시 했어요.'),
         line(ME, '그 눈이 아직 등 뒤에 있다. 돌아보지 않기로 한다.'),
         line('', '한겨울이 눈이 감긴 틈을 타 성큼성큼 건너온다.'),
     ],
     'objective': {'type': 'talk', 'npc': 'hw_cross', 'text': '건너온 한겨울에게 말 걸기'}},

    # 9 · 저건 뭐냐
    {'spot': spot([-1741.5, 113, 1744.5], 90),
     'dialog': [
         line(HW, '저게 뭐냐.'),
         line(DANBI, '몰라요. 별지기들도 몰라요. 별불이 타는 동안은 잠들어 있다는 것만 알아요.'),
         line(DANBI, '그런데… 원래는 뒤척이지도 않았대요. 눈을 뜨는 건 처음 봐요.'),
         line(HW, '별불이 약해지고 있다는 거냐.'),
         line('', '단비는 대답하지 않는다.'),
         line(DANBI, '위로 올라가면 선발대가 숨은 데가 있을 거예요.'),
     ],
     'objective': {'type': 'go', 'place': 'ch4_hideout', 'text': '계단을 올라 선발대의 은신처 찾기'}},

    # 10 · 은신처
    {'spot': spot([-1762.5, 125, 1744.5], 90),
     'dialog': [
         line('', '바위 틈 안쪽에 작은 방이 있다. 얼어붙은 침낭 둘, 짐, 불 꺼진 모닥불.'),
         line('', '아무도 없다. 오래전에 떠난 자리다.'),
         line(DANBI, '여기서 지냈나 봐요. 선발대가.'),
     ],
     'objective': {'type': 'inspect_all', 'world': W, 'text': '은신처 둘러보기', 'spots': [
         {'pos': list(LECTERN), 'dialog': [
             line('', '독서대 위에 대장 수첩이 펼쳐져 있다. 얼어서 책장이 붙었다.'),
             line('', '「열여덟째 밤. 까마귀가 왔다. 별지기의 길로 피했다. 다리를 건너자 뒤에서 줄 끊는 소리가 났다.」'),
             line('', '「선장은 끝내 오지 않았다. 고리는 여기 둔다. 우리는 꼭대기로 간다. 돌아오면 가져가겠다.」'),
             line(ME, '돌아오지 않았다. 수첩이 아직 여기 있으니까.'),
         ]},
         {'pos': list(PACK), 'also': [[PACK[0], PACK[1] + 1, PACK[2]]], 'dialog': [
             line('', '얼음에 덮인 짐을 깨 연다. 천에 싸인 작은 쇠고리가 나온다.'),
             line('', '고리 안쪽에 별 하나. 단비의 고리와 똑같다.'),
             line(DANBI, '둘째 고리예요…!'),
         ]},
         {'pos': list(MARKS), 'dialog': [
             line('', '벽에 칼자국이 있다. 열일곱 줄, 그 옆에 한 줄 더.'),
             line(ME, '열여덟째 밤. 그 뒤로는 없다.'),
         ]},
     ]}},

    # 11 · 한겨울의 고백
    {'spot': spot([-1762.5, 125, 1744.5], 90),
     'dialog': [
         line(HW, '…단비라고 했지. 네 할머니 이름이 뭐냐.'),
         line(DANBI, '별님이요. 다들 별님 할머니라고 불렀어요.'),
         line('', '한겨울이 한참 말이 없다.'),
         line(HW, '젊을 때 이 산에 올랐다. 나침반이 미쳐 도는 데까지 갔다.'),
         line(HW, '거기서 아래쪽 불빛을 봤다. 까마귀였다. 같이 오른 별지기가 다쳤고, 나는 그 사람을 업고 내려왔다.'),
         line(HW, '그 사람이 별님이었다.'),
         line(DANBI, '…할머니가 늘 그러셨대요. 산에서 웬 바보가 자기를 업고 내려왔다고. 그 바보 덕에 살았다고.'),
         line(HW, '바보 맞다. 돌아섰으니까.'),
         line(ME, '돌아선 게 아니다. 누군가를 데리고 내려온 거다.'),
     ],
     'objective': {'type': 'talk', 'npc': 'danbi_hide', 'text': '단비에게 말 걸기'}},

    # 12 · 들이닥친 까마귀단
    {'spot': spot([-1762.5, 125, 1744.5], 90),
     'dialog': [
         line(DANBI, '이제 돌아가요. 박사님께 고리를…'),
         line('', '아래쪽 계단에서 발소리가 울린다. 여럿이다.'),
         line(HW, '물러서라!'),
         line('', '검은 두건들이 계단을 올라 은신처로 쏟아져 들어온다. 우리가 지나온 길을 그대로 따라왔다.'),
         line(ME, '눈이 떠 있는 굴을 저렇게 쉽게 건너왔다고?'),
     ],
     'spawn': {'entity': 'pillager', 'pos': [-1761, 125, 1744], 'radius': 3, 'outfit': 'crow', 'cave': True},
     'objective': {'type': 'kill', 'entity': 'pillager', 'count': 6, 'text': '은신처로 들이닥친 까마귀단 쓰러뜨리기'}},

    # 13 · 이번엔 내가 돌아서지 않는다
    {'spot': spot([-1762.5, 125, 1744.5], 90),
     'dialog': [
         line('', '마지막 두건이 쓰러진다. 그런데 계단 아래에서 뿔피리 소리가 길게 울린다.'),
         line(DANBI, '더 와요… 훨씬 많이요.'),
         line(HW, '단비. 북쪽 벽 틈이 위로 이어지냐.'),
         line(DANBI, '네, 밖으로 나가는 틈이에요. 좁아서 한 사람씩밖에…'),
         line(HW, '그럼 가라. 둘 다.'),
         line(HW, '나는 여기서 막는다.'),
         line(DANBI, '안 돼요! 같이 가요!'),
         line(HW, '가라. 이번엔 내가 돌아서지 않는다.'),
     ],
     'objective': {'type': 'go', 'place': 'ch4_crevice', 'text': '단비와 함께 북쪽 바위 틈으로 오르기'}},

    # 14 · 무너지는 틈
    {'spot': spot([-1765.0, 134, 1728.5], 180),
     'collapse': COLLAPSE,
     'dialog': [
         line('', '등 뒤에서 바위가 무너지는 소리가 굴을 흔든다. 지나온 틈이 돌무더기에 막힌다.'),
         line(DANBI, '대장님!'),
         line('', '돌무더기 너머로 칼 부딪치는 소리, 그리고 낮은 웃음소리가 들린다.'),
         line(HOOD, '조금 더 노력하지 그랬어, 늙은이.'),
         line(HOOD, '꼬마한테 전해라. 지도를 가지고 그믐에 꼭대기로 와라. 대장과 바꿔 주지.'),
         line(ME, '까마귀단의 우두머리다. 처음부터 우리 지도를 노렸다.'),
     ],
     'objective': {'type': 'go', 'place': 'ch4_crevice_top', 'text': '바위 틈 끝까지 오르기'}},

    # 15 · 밖 — 장 끝
    {'warp': {'world': W, 'pos': OUT, 'yaw': 180, 'first': True, 'fade': 700},
     'scenes': [{'at': 0, 'bars': False, 'shots': [{'ms': 1500, 'fade_in': 1500}]}],
     'finish': True,
     'dialog': [
         line('', '바위 틈은 한참을 이어졌다. 빠져나오니 깃발 캠프 아래 비탈이다.'),
         line('', '산 위는 조용하다. 바람 소리뿐이다.'),
         line(DANBI, '대장님이… 대장님이 혼자…'),
         line(ME, '단비 손에는 고리 둘이 쥐여 있다. 하나는 단비 것, 하나는 선발대 것.'),
     ],
     'objective': {'type': 'talk', 'npc': 'danbi_out', 'text': '단비에게 말 걸기'}},
]

chapter = {
    '_설명': '4장 「끊어진 다리」 — 12-03 원정 이야기를 Claude 가 맡음(docs/story/3-6장_설계.md). 1~3장과 같은 설산 땅(story1). '
           '땅 위는 2장 길(산 중턱 텐트 → 깃발 캠프 → 비탈 → 까마귀 굴), 새 무대는 굴 서쪽 땅속에 판다(tools/story/ch4_build.py). '
           '초승달 자정 138000 에 시계를 멈춘다.',
    'chapter': 4,
    'title': '끊어진 다리',
    'night': 138000,
    'summary': '단비의 발이 나았다. 선발대가 건넌 다리를 찾아, 별지기만 아는 길로 산속에 든다.\n\n'
               '다리 건너에는 둘째 고리가 있다. 그리고 얼음 속에서, 무언가 눈을 뜬다.',
    'opens': '2027-01-02',
    'start_npc': 'captain',
    'camp': {'world': W, 'pos': TENT, 'yaw': 130},
    'npcs': npcs,
    'places': places,
    'models': models,
    'props': props,
    'fills': fills,
    'steps': steps,
    'end_dialog': [
        line(DANBI, '박사님께 가요. 셋째 고리가 어디 있는지 알아야 해요.'),
        line(DANBI, '그리고 대장님을 데려와야 해요. 그믐 전에요.'),
        line('', '빨간 깃발 아래, 텐트 기둥의 칼자국 옆에 단비가 칼로 한 줄을 긋는다.'),
        line(ME, '이번엔 열일곱 밤을 기다리지 않는다.'),
    ],
    'end_scenes': [{'at': 'end', 'bars': False, 'hold': True,
                    'shots': [{'ms': 1800, 'fade_out': 1800}, {'ms': 4500, 'solid': True, 'title': 'END'}]}],
    'end_reward': {'leaves': 5000, 'title': 'unturning'},
}

# 주민 id 는 모든 장이 한 목록을 쓴다(같은 id 면 뒤 장이 덮어씀 — 12-04 2 · 3장 인물이 사라질 뻔) — 4장 것은 c4_ 로
for n in npcs:
    n['id'] = 'c4_' + n['id']
for st in steps:
    if st['objective'].get('npc'):
        st['objective']['npc'] = 'c4_' + st['objective']['npc']

out = os.path.join(STORY, 'chapter_04.json')
with open(out, 'w', encoding='utf-8') as f:
    json.dump(chapter, f, ensure_ascii=False, indent=2)
    f.write('\n')
print(os.path.normpath(out), 'steps', len(steps), 'npcs', len(npcs), 'models', len(models), 'props', len(props), 'fills', len(fills),
      'fill blocks', sum((abs(f['to'][0] - f['from'][0]) + 1) * (abs(f['to'][1] - f['from'][1]) + 1) * (abs(f['to'][2] - f['from'][2]) + 1)
                         for f in fills))
