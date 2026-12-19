# -*- coding: utf-8 -*-
"""6장 「별우물」(마지막 장) 장 파일을 만든다(12-04). 설산 땅(story1).

  python tools/story/ch6_build.py     # → src/main/resources/log_servermod/story/chapter_06.json
  python tools/story/dialog_doc.py 6  # → docs/story/6장_전체대사.md

땅 아래쪽 길은 2 · 3장에서 확인된 길(깃발 캠프 → 비탈 → 굴 앞 → 능선)을 그대로 쓴다.
꼭대기(별우물)는 구름 위 하늘(바닥 y 250)에 채우기로 짓는다 — 클라우드엔 설산 땅이 없어 꼭대기 지형을 모르고,
땅 모양과 상관없이 늘 같은 무대가 되게. 능선에서 「별지기의 마지막 길」로 한나절 올라 닿는다(옮김).

  꼭대기 판(가운데 C, 반지름 30, 위 y 250 · 눈) — 아래로 열 겹 좁아지는 바위(구름 위에 뜬 봉우리 끝)
  남쪽 턱: 도착 자리 · 바위(숨는 곳) · 까마귀단 진(모닥불 · 짐) · 말뚝에 묶인 한겨울
  북쪽 별우물: 둥근 둑(반지름 13.5 ~ 15.5, 높이 6) 안이 움푹 꺼진 얼음 바닥(y 249). 남쪽 둑에 별지기 문(3 × 3 · 두 겹)
    가운데 받침(조각된 석재 벽돌) 위에 꺼져 가는 별불(영혼 모닥불), 받침 아래 쇠 받침 3 × 3(좋은 결말에 받침이 신호기로 → 빛기둥)
    별불 북쪽 얼음 아래 「그 눈」(7 × 3, 반쯤 뜸 → 좋은 결말 감김 · 나쁜 결말 떠짐)
"""
import json
import math
import os

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', '..')
STORY = os.path.join(ROOT, 'src', 'main', 'resources', 'log_servermod', 'story')
c2 = json.load(open(os.path.join(STORY, 'chapter_02.json'), encoding='utf-8'))
c3 = json.load(open(os.path.join(STORY, 'chapter_03.json'), encoding='utf-8'))
npc2 = {n['id']: n for n in c2['npcs']}
npc3 = {n['id']: n for n in c3['npcs']}

W = 'expedition'
HW = '원정대장 한겨울'
HW_SKIN = 'log_servermod:entity/story/han_gyeoul'
DANBI = '단비'
DANBI_SKIN = 'log_servermod:entity/story/danbi'
CAPTAIN_SKIN = 'log_servermod:entity/story/captain'
DOC = '별지기 박사'
SLED = '썰매꾼'
CROW = '까마귀'
HOOD = '검은 두건'
ME = '나'


def line(who, text):
    return [who, text]


def spot(pos, yaw):
    return {'world': W, 'pos': pos, 'yaw': yaw}


# ================================================================ 꼭대기(채우기)
CX, CZ = -1680, 1640          # 판 가운데
FLOOR = 250                   # 판 위(서는 높이 251)
R = 30
KX, KZ = -1680, 1630          # 별우물 가운데
RIM_IN, RIM_OUT = 13.5, 15.5
RIM_TOP = 256

fills = []


def fill(a, b, block):
    fills.append({'world': W, 'from': list(a), 'to': list(b), 'block': block})


def dfill(cx, cz, y0, y1, radius, block, inner=0.0):
    """둥근 채우기(장 파일 "disc") — 가운데(cx, cz)에서 거리 inner ~ radius 인 칸만, y0 ~ y1."""
    fills.append({'world': W, 'from': [int(math.floor(cx - radius)), y0, int(math.floor(cz - radius))],
                  'to': [int(math.ceil(cx + radius)), y1, int(math.ceil(cz + radius))], 'block': block,
                  'disc': {'center': [cx, cz], 'radius': round(radius, 2), 'inner': round(inner, 2)}})


def covers(f, x, z):
    d = f.get('disc')
    if not d:
        return True
    dist = math.hypot(x - d['center'][0], z - d['center'][1])
    return d['inner'] <= dist <= d['radius']


# 1) 판 · 아래로 천천히, 울퉁불퉁 좁아지는 봉우리(겉 두 칸 반만 — 속은 비어도 안 보인다)
dfill(CX, CZ, FLOOR, FLOOR, R + 0.5, 'snow_block')
LAYERS = 24
for k in range(1, LAYERS + 1):
    r = R + 0.5 - 1.15 * k + 1.2 * math.sin(k * 1.3)
    block = 'packed_ice' if k % 5 == 0 else 'andesite' if k % 3 == 0 else 'stone'
    dfill(CX, CZ, FLOOR - k, FLOOR - k, r, block, 0 if k <= 2 else max(0.0, r - 2.5))
# 혹 — 봉우리 옆구리에 덧붙은 바위(멀리서 봤을 때 원판이 아니라 바위 끝으로 보이게)
for n, k in enumerate((3, 6, 9, 12, 15, 18)):
    rk = R + 0.5 - 1.15 * (k + 2)
    for j in range(3):
        a = math.radians(n * 47 + j * 120)
        lr = max(2.5, rk * 0.45)
        dfill(round(CX + rk * 0.6 * math.cos(a), 1), round(CZ + rk * 0.6 * math.sin(a), 1), FLOOR - k - 4, FLOOR - k,
              lr, 'cobblestone' if (n + j) % 2 else 'stone', max(0.0, lr - 2.2))
# 1-1) 가장자리 보이지 않는 벽(두 칸) — 구름 아래로 떨어지면 하드코어는 장이 처음으로 돌아간다. 몹도 못 떨어지게
dfill(CX, CZ, FLOOR + 1, FLOOR + 2, R + 0.99, 'barrier', R - 0.5)
# 2) 별우물 — 둑 안을 한 칸 파고 얼음 바닥
dfill(KX, KZ, FLOOR, FLOOR, RIM_IN - 0.01, 'air')
dfill(KX, KZ, FLOOR - 1, FLOOR - 1, RIM_IN - 0.01, 'packed_ice')
# 3) 둑 — 겹마다 다른 돌, 위에 눈. 둑 위로 솟은 바위 봉우리 아홉(문 위는 비움)
dfill(KX, KZ, FLOOR + 1, FLOOR + 1, RIM_OUT - 0.01, 'cobblestone', RIM_IN)
dfill(KX, KZ, FLOOR + 2, FLOOR + 3, RIM_OUT - 0.01, 'stone', RIM_IN)
dfill(KX, KZ, FLOOR + 4, FLOOR + 4, RIM_OUT - 0.01, 'andesite', RIM_IN)
dfill(KX, KZ, FLOOR + 5, FLOOR + 5, RIM_OUT - 0.01, 'snow_block', RIM_IN)
for n in range(9):
    deg = 90 + 40 + n * 32          # 문(남쪽 = 90도)에서 40도 떨어져 시작해 한 바퀴
    if abs(((deg - 90) + 180) % 360 - 180) < 35:
        continue
    a = math.radians(deg)
    cr = 2.2 + (n % 3) * 0.4
    top = FLOOR + 6 + (n * 5) % 3
    x, z = round(KX + 14.5 * math.cos(a), 1), round(KZ + 14.5 * math.sin(a), 1)
    dfill(x, z, FLOOR + 5, top, cr, 'stone' if n % 2 else 'andesite')
    dfill(x, z, top + 1, top + 1, cr - 0.7, 'snow_block')
DOOR_CELLS = [(KX + dx, y, KZ + dz) for dx in (-1, 0, 1) for y in (FLOOR + 1, FLOOR + 2, FLOOR + 3)
              for dz in range(13, 17) if RIM_IN <= math.hypot(dx, dz) < RIM_OUT]
# 4) 별지기 문 — 바깥 면은 조각된 석재 벽돌(가운데 별 = 바다 랜턴), 안쪽 면은 돌
DOOR_OUT_Z = max(z for _, _, z in DOOR_CELLS)
DOOR_STAR = (KX, FLOOR + 2, DOOR_OUT_Z)
for cell in DOOR_CELLS:
    block = 'sea_lantern' if cell == DOOR_STAR else 'chiseled_stone_bricks' if cell[2] == DOOR_OUT_Z else 'stone'
    fill(cell, cell, block)
# 5) 별불 — 쇠 받침 3 × 3(얼음 바닥 자리) · 받침 · 꺼져 가는 영혼 모닥불
fill((KX - 1, FLOOR - 1, KZ - 1), (KX + 1, FLOOR - 1, KZ + 1), 'iron_block')
PEDESTAL = (KX, FLOOR, KZ)
STAR_FIRE = (KX, FLOOR + 1, KZ)
fill(PEDESTAL, PEDESTAL, 'chiseled_stone_bricks')
fill(STAR_FIRE, STAR_FIRE, 'soul_campfire[lit=true]')
# 6) 얼음 아래 그 눈 — 별불 북쪽 바닥(y 249), 가로 7 × 세로 3
EYE_X = list(range(KX - 3, KX + 4))
EYE_Z = [KZ - 7, KZ - 6, KZ - 5]
OPEN = {
    0: ['packed_ice', 'sea_lantern', 'sea_lantern', 'black_concrete', 'sea_lantern', 'sea_lantern', 'packed_ice'],
    1: ['sea_lantern', 'sea_lantern', 'light_blue_concrete', 'black_concrete', 'light_blue_concrete', 'sea_lantern', 'sea_lantern'],
    2: ['packed_ice', 'sea_lantern', 'sea_lantern', 'black_concrete', 'sea_lantern', 'sea_lantern', 'packed_ice'],
}
HALF = {1: ['blue_ice', 'blue_ice', 'light_blue_concrete', 'black_concrete', 'light_blue_concrete', 'blue_ice', 'blue_ice']}
eye_open, eye_half, eye_closed = [], [], []
for row, z in enumerate(EYE_Z):
    for col, x in enumerate(EYE_X):
        pos = [x, FLOOR - 1, z]
        eye_open.append({'pos': pos, 'block': OPEN[row][col]})
        eye_half.append({'pos': pos, 'block': HALF[row][col] if row in HALF else 'packed_ice'})
        eye_closed.append({'pos': pos, 'block': 'blue_ice' if row == 1 else 'packed_ice'})
for c in eye_half:
    fill(c['pos'], c['pos'], c['block'])

# ================================================================ 소품 · 구조물
props = []


def prop(pos, block):
    props.append({'world': W, 'pos': list(pos), 'block': block})


S = FLOOR + 1   # 서는 높이
# 까마귀단 진 — 모닥불(단비가 끈다) · 검은 깃발 둘(문 양쪽)
CROW_FIRE = (KX + 6, S, KZ + 22)
fill(CROW_FIRE, CROW_FIRE, 'campfire[lit=true]')    # 채우기 — 끄면(단계 set) 그대로 꺼져 있게(소품은 블록 종류만 지켜도 상태를 되돌리진 않지만, 한 번만 놓는 게 확실)
for x in (KX - 5, KX + 5):
    prop((x, S, DOOR_OUT_Z + 1), 'black_banner[rotation=0]')
# 말뚝 · 쇠사슬 — 한겨울이 묶인 자리
POST = (KX - 9, S, KZ + 21)
prop(POST, 'spruce_fence')
prop((POST[0], S + 1, POST[2]), 'spruce_fence')
prop((POST[0] + 1, S + 1, POST[2]), 'iron_chain[axis=x]')
# 숨는 바위(도착 자리 북서쪽) · 판 둘레에 흩어진 바위
dfill(KX - 4, KZ + 30, S, S, 1.6, 'cobblestone')
dfill(KX - 4, KZ + 30, S + 1, S + 1, 1.0, 'stone')
for dx, dz, r in [(-24, 4, 1.8), (-20, -14, 2.2), (22, -10, 2.0), (25, 6, 1.6), (13, 23, 1.5), (-14, 21, 1.4), (8, -24, 1.9)]:
    dfill(CX + dx, CZ + dz, S, S, r, 'cobblestone')
    dfill(CX + dx, CZ + dz, S + 1, S + 1, r - 0.8, 'stone')
    dfill(CX + dx, CZ + dz, S + 2, S + 2, max(0.5, r - 1.4), 'snow[layers=3]')
# 빛 — 판 둘레 · 별우물 안(그믐 밤이라 어둡다. 별불이 다시 붙으면 더 밝아진다)
for pos, level in [((KX - 12, S + 3, KZ + 24), 9), ((KX + 12, S + 3, KZ + 24), 9), ((KX, S + 3, KZ + 28), 8),
                   ((KX - 18, S + 3, KZ + 10), 8), ((KX + 18, S + 3, KZ + 10), 8),
                   ((KX - 7, FLOOR + 3, KZ), 7), ((KX + 7, FLOOR + 3, KZ), 7), ((KX, FLOOR + 3, KZ + 8), 7)]:
    prop(pos, 'light[level=%d]' % level)

models = []


def model(name, pos, yaw, scale=1.0):
    models.append({'world': W, 'model': name, 'pos': list(pos), 'yaw': yaw, 'scale': scale, 'dress': True})


model('crates', (KX + 9.5, S, KZ + 19.5), -20, 0.9)
model('bedroll', (KX + 10.2, S, KZ + 24.0), 80)
model('backpack', (KX + 3.4, S, KZ + 24.6), 30)

# ================================================================ 길 · 자리
trail = npc2['hw_trail']['walk']['path']          # 깃발 캠프 → 비탈
front = npc2['hw_front']['walk']['path']          # 비탈 → 굴 앞
mouth = npc3['danbi_mouth']['walk']['path']       # 능선 → 굴 앞(3장) — 거꾸로
TO_RIDGE = trail + front[1:] + list(reversed(mouth))[1:]

CAMP = [-1620.5, 164, 1788.5]
FLAG_DANBI = [-1621.5, 163, 1790.5]
FLAG_DOC = [-1621.5, 162, 1799.5]
RIDGE = [-1675.5, 164, 1687.5]
ARRIVE = [KX + 0.5, S, KZ + 34.5]
HIDE = [KX - 3.5, S, KZ + 32.5]
HW_BOUND = [POST[0] + 0.5, S, POST[2] + 1.5]
HW_FREE = [KX - 6.5, S, KZ + 31.5]
DANBI_HIDE = [KX - 1.5, S, KZ + 33.5]
LEADER = [KX + 0.5, S, DOOR_OUT_Z + 2.5]
CROWS = [[CROW_FIRE[0] - 1.5, S, CROW_FIRE[2] - 1.5], [CROW_FIRE[0] + 2.5, S, CROW_FIRE[2] + 0.5], [CROW_FIRE[0] - 1.5, S, CROW_FIRE[2] + 2.5]]
CAPTAIN = [KX + 3.5, S, DOOR_OUT_Z + 1.5]
HW_DOOR = [KX + 2.5, S, DOOR_OUT_Z + 3.5]
DANBI_DOOR = [KX - 2.5, S, DOOR_OUT_Z + 3.5]
WELL = [KX + 0.5, FLOOR, KZ + 4.5]
HW_WELL = [KX + 3.5, FLOOR, KZ + 5.5]
DANBI_WELL = [KX - 2.5, FLOOR, KZ + 3.5]
SUMMIT_BORDER = [CX, CZ, 72]

npcs = [
    {'id': 'sled_tent', 'name': SLED, 'profession': 'leatherworker', 'world': W, 'pos': [-1630.5, 160, 1874.5], 'yaw': -90, 'role': 'exit'},
    {'id': 'doctor', 'name': DOC, 'profession': 'librarian', 'look_at_player': True, 'world': W, 'pos': FLAG_DOC, 'yaw': 180,
     'to_step': 3},
    {'id': 'danbi_flag', 'name': DANBI, 'skin': DANBI_SKIN, 'look_at_player': True, 'profession': 'cleric', 'world': W,
     'pos': FLAG_DANBI, 'yaw': 180, 'to_step': 1},
    {'id': 'danbi_ridge', 'name': DANBI, 'skin': DANBI_SKIN, 'look_at_player': True, 'profession': 'cleric', 'world': W,
     'pos': RIDGE, 'yaw': 0, 'from_step': 2, 'to_step': 3, 'walk': {'path': [FLAG_DANBI] + TO_RIDGE, 'speed': 0.16, 'wait': 8}},
    # 꼭대기 — 숨는 바위 · 묶인 한겨울 · 까마귀단(싸움 전까지는 서 있는 사람)
    {'id': 'danbi_hide', 'name': DANBI, 'skin': DANBI_SKIN, 'look_at_player': True, 'profession': 'cleric', 'world': W,
     'pos': DANBI_HIDE, 'yaw': 180, 'from_step': 4, 'to_step': 7},
    {'id': 'hw_bound', 'name': HW, 'skin': HW_SKIN, 'look_at_player': False, 'profession': 'cartographer', 'world': W,
     'pos': HW_BOUND, 'yaw': 180, 'pitch': 30, 'from_step': 4, 'to_step': 5},
    {'id': 'hw_free', 'name': HW, 'skin': HW_SKIN, 'look_at_player': True, 'profession': 'cartographer', 'world': W,
     'pos': HW_FREE, 'yaw': 160, 'from_step': 6, 'to_step': 6},
    {'id': 'crow_leader', 'name': CROW, 'skin': 'hood', 'world': W, 'pos': LEADER, 'yaw': 0, 'from_step': 4, 'to_step': 5},
    {'id': 'crow_1', 'name': '', 'skin': 'hood', 'world': W, 'pos': CROWS[0], 'yaw': -45, 'from_step': 4, 'to_step': 5},
    {'id': 'crow_2', 'name': '', 'skin': 'hood', 'world': W, 'pos': CROWS[1], 'yaw': 90, 'from_step': 4, 'to_step': 5},
    {'id': 'crow_3', 'name': '', 'skin': 'hood', 'world': W, 'pos': CROWS[2], 'yaw': -135, 'from_step': 4, 'to_step': 5},
    # 문 앞 — 얼어 앉은 선장
    {'id': 'captain', 'name': '북극성호 선장', 'skin': CAPTAIN_SKIN, 'look_at_player': False, 'profession': 'none', 'world': W,
     'pos': CAPTAIN, 'yaw': 200, 'pitch': 35, 'from_step': 4},
    {'id': 'hw_door', 'name': HW, 'skin': HW_SKIN, 'look_at_player': True, 'profession': 'cartographer', 'world': W,
     'pos': HW_DOOR, 'yaw': 160, 'from_step': 7, 'to_step': 8, 'walk': {'path': [HW_FREE, [KX - 7.5, S, KZ + 25.5], HW_DOOR], 'speed': 0.14, 'wait': 8}},
    {'id': 'danbi_door', 'name': DANBI, 'skin': DANBI_SKIN, 'look_at_player': True, 'profession': 'cleric', 'world': W,
     'pos': DANBI_DOOR, 'yaw': 180, 'from_step': 8, 'to_step': 8, 'walk': {'path': [DANBI_HIDE, [KX - 1.5, S, KZ + 26.5], DANBI_DOOR], 'speed': 0.16, 'wait': 8}},
    # 별우물 안
    {'id': 'hw_well', 'name': HW, 'skin': HW_SKIN, 'look_at_player': True, 'profession': 'cartographer', 'world': W,
     'pos': HW_WELL, 'yaw': 160, 'from_step': 9, 'walk': {'path': [HW_DOOR, [KX + 0.5, S, KZ + 17.5], [KX + 0.5, FLOOR, KZ + 12.5], HW_WELL],
                                                           'speed': 0.14, 'wait': 8, 'behind': True}},
    {'id': 'danbi_well', 'name': DANBI, 'skin': DANBI_SKIN, 'look_at_player': True, 'profession': 'cleric', 'world': W,
     'pos': DANBI_WELL, 'yaw': 200, 'from_step': 9, 'walk': {'path': [DANBI_DOOR, [KX - 0.5, S, KZ + 17.5], [KX - 0.5, FLOOR, KZ + 12.5],
                                                                    DANBI_WELL], 'speed': 0.16, 'wait': 8}},
]

places = [
    {'id': 'ch6_ridge', 'name': '능선 끝', 'world': W, 'pos': RIDGE, 'radius': 4.5},
    {'id': 'ch6_hide', 'name': '숨는 바위', 'world': W, 'pos': HIDE, 'radius': 2.5},
    {'id': 'ch6_well', 'name': '별우물', 'world': W, 'pos': [KX + 0.5, FLOOR, KZ + 3.5], 'radius': 4},
]

FIRE_LIT = [{'pos': list(STAR_FIRE), 'block': 'soul_campfire[lit=true]'}, {'pos': list(PEDESTAL), 'block': 'chiseled_stone_bricks'}]
DOOR_OPEN = [{'pos': list(c), 'block': 'air'} for c in DOOR_CELLS]

steps = [
    # 0 · 깃발 캠프 — 그믐 밤
    {'scenes': [{'at': 0, 'bars': False, 'shots': [{'ms': 4200, 'fade_in': 1500, 'text': '6장', 'title': '별우물'}]}],
     'spot': spot(CAMP, 180),
     'dialog': [
         line('', '그믐 밤. 달이 없다. 빨간 깃발만 바람에 떨고 있다.'),
         line(DOC, '이 늙은이는 여기까지일세. 꼭대기까지 오를 다리가 못 되네.'),
         line(DANBI, '박사님은 여기서 불을 지켜 주세요. 저희가 대장님을 데려올게요.'),
         line(ME, '단비의 목소리가 떨리지 않는다. 그믐 밤 망루에서 혼자 울던 아이가 아니다.'),
     ],
     'objective': {'type': 'talk', 'npc': 'doctor', 'text': '박사에게 말 걸기'},
     'reward': {'items': [{'item': 'log_servermod:lamp_oil', 'count': 1}]}},

    # 1 · 등불 기름 · 고리 둘
    {'spot': spot(CAMP, 180),
     'dialog': [
         line(DOC, '이걸 가져가게. 마을 창고에 남아 있던 마지막 등불 기름일세.'),
         line(DOC, '별불이 꺼져 가거든 이걸 부어 주게. 별지기가 해 온 일이 그것뿐이네.'),
         line(DANBI, '그리고 이건 당신이 가지고 있어요. 제 고리랑 선발대의 고리요.'),
         line(DANBI, '저는 위에서 할 일이 따로 있거든요.'),
     ],
     'objective': {'type': 'talk', 'npc': 'danbi_flag', 'text': '단비에게 고리 받기'},
     'reward': {'items': [{'item': 'log_servermod:star_ring', 'count': 2}]}},

    # 2 · 능선으로
    {'spot': spot(CAMP, 180),
     'dialog': [
         line(DANBI, '별지기의 마지막 길은 능선 끝에서 시작해요. 따라오세요.'),
         line(DOC, '불 꺼뜨리지 말게.'),
     ],
     'objective': {'type': 'go', 'place': 'ch6_ridge', 'text': '단비를 따라 능선 끝까지'}},

    # 3 · 능선 끝 — 마지막 길
    {'spot': spot(RIDGE, 0),
     'dialog': [
         line('', '능선 끝. 눈 속에 얼음 계단이 하늘로 이어진다. 끝이 보이지 않는다.'),
         line(DANBI, '여기서부터 한나절이에요. 쉬지 않고 올라야 해요.'),
         line(ME, '나침반 바늘이 처음으로 한 곳을 가리킨다. 위쪽이다.'),
     ],
     'objective': {'type': 'talk', 'npc': 'danbi_ridge', 'text': '단비와 함께 마지막 길 오르기'}},

    # 4 · 구름 위 — 까마귀단의 진
    {'warp': {'world': W, 'pos': ARRIVE, 'yaw': 180, 'border': SUMMIT_BORDER, 'first': True, 'fade': 1200},
     'scenes': [{'at': 0, 'bars': False, 'shots': [{'ms': 2200, 'fade_in': 2000, 'text': '한나절 뒤', 'title': '구름 위'}]}],
     'dialog': [
         line('', '구름이 발밑에 깔렸다. 별이 손에 닿을 듯 가깝다.'),
         line('', '꼭대기 둘레에 검은 깃발. 까마귀단이 둥근 둑 앞에 진을 쳤다.'),
         line('', '말뚝에 묶인 사람이 고개를 떨구고 있다. 한겨울이다.'),
         line(DANBI, '…대장님.'),
         line(DANBI, '저 바위 뒤로요. 들키면 안 돼요.'),
     ],
     'objective': {'type': 'go', 'place': 'ch6_hide', 'text': '바위 뒤에 숨기'}},

    # 5 · 불을 끈 사이 — 시간 안에
    {'spot': spot(HIDE, 180),
     'set': [{'pos': list(CROW_FIRE), 'block': 'campfire[lit=false]'}],
     'timer': {'seconds': 20,
               'fail': [line('', '두건 하나가 횃불을 들고 이쪽으로 온다. 서둘러 바위 뒤로 물러난다.'),
                        line(DANBI, '다시 해요. 이번엔 곧장 말뚝으로요.')],
               'reset': spot(HIDE, 180)},
     'dialog': [
         line(DANBI, '제가 저 불을 끌게요. 불이 꺼지면 스물을 세세요.'),
         line(DANBI, '그 안에 대장님 밧줄을 끊어요. 어두우면 저 사람들도 못 봐요.'),
         line('', '단비가 눈 한 줌을 모닥불에 던진다. 불이 치익 소리를 내며 꺼진다.'),
     ],
     'objective': {'type': 'inspect', 'world': W, 'pos': [POST[0], S + 1, POST[2]],
                   'also': [list(POST), [POST[0] + 1, S + 1, POST[2]]],
                   'text': '어둠 속에서 한겨울의 밧줄 끊기'}},

    # 6 · 우두머리 「까마귀」
    {'spot': spot(HIDE, 180),
     'set': [{'pos': list(CROW_FIRE), 'block': 'campfire[lit=true]'}],
     'dialog': [
         line(HW, '…늦었구나.'),
         line(ME, '조금 더 노력했다. 그래서 왔다.'),
         line('', '모닥불이 다시 타오른다. 문 앞의 두건이 천천히 일어난다.'),
         line(CROW, '불을 끈다고 끝날 일이었으면 별지기들이 진작 끝냈겠지.'),
         line(CROW, '지도도, 고리도 여기 다 모였군. 수고를 덜어 줘서 고맙다.'),
     ],
     'spawn': {'entity': 'vindicator', 'pos': [KX, S, KZ + 22], 'radius': 4, 'outfit': 'crow',
               'boss': {'name': CROW, 'health': 80}},
     'objective': {'type': 'kill', 'entity': 'vindicator', 'count': 4, 'text': '우두머리 까마귀와 무리 쓰러뜨리기'},
     'reward': {'items': [{'item': 'log_servermod:star_ring', 'count': 1}]}},

    # 7 · 셋째 고리
    {'spot': spot(HIDE, 180),
     'dialog': [
         line('', '우두머리가 무릎을 꿇는다. 품에서 쇠고리 하나가 굴러 나온다.'),
         line(ME, '셋째 고리. 선장이 품고 떠난 고리다.'),
         line(CROW, '…조금만 더 버텼으면 됐는데.'),
         line(ME, '조금 더 노력하지 그랬어.'),
         line('', '두건은 대답 없이 눈 위에 쓰러진다.'),
     ],
     'objective': {'type': 'talk', 'npc': 'hw_door', 'text': '문 앞의 한겨울에게 가기'}},

    # 8 · 문 앞의 선장
    {'spot': spot([KX + 0.5, S, DOOR_OUT_Z + 4.5], 180),
     'dialog': [
         line('', '문 옆에 눈에 반쯤 묻힌 사람이 앉아 있다. 금줄 두른 모자.'),
         line(HW, '북극성호 선장이다.'),
         line('', '한겨울이 모자를 벗는다.'),
         line(HW, '열이틀째 밤에 떠났다더니. 여기까지는 왔었군.'),
         line(DANBI, '선발대도, 선장님도… 다들 이 문 앞까지는 왔네요.'),
         line(ME, '고리 셋이 한자리에 모인 적이 없었다. 오늘이 처음이다.'),
     ],
     'objective': {'type': 'inspect', 'world': W, 'pos': list(DOOR_STAR), 'item': 'log_servermod:star_ring', 'count': 3,
                   'also': [list(c) for c in DOOR_CELLS if c[2] == DOOR_OUT_Z and c != DOOR_STAR],
                   'text': '별지기 문에 고리 셋 걸기'}},

    # 9 · 별우물 — 단서 12
    {'clue': 12,
     'set': DOOR_OPEN,
     'spot': spot([KX + 0.5, S, DOOR_OUT_Z + 3.5], 180),
     'dialog': [
         line('', '고리 셋이 맞물리자 문이 소리 없이 안으로 가라앉는다.'),
         line('', '꼭대기가 움푹 꺼진 자리. 가운데에서 푸른 불 하나가 꺼질 듯 깜빡인다.'),
         line(DANBI, '별불이에요. 별우물의.'),
         line('', '불 너머 얼음 아래에서 커다란 눈이 반쯤 떠 있다.'),
     ],
     'objective': {'type': 'go', 'place': 'ch6_well', 'text': '별우물 안으로 들어가기'}},

    # 10 · 고르기
    {'spot': spot([KX + 0.5, FLOOR, KZ + 4.5], 180),
     'set': FIRE_LIT + eye_half,
     'dialog': [
         line(DANBI, '기름을 부으면 불이 다시 살아나요. 그러면 저 눈도 다시 잠들 거예요.'),
         line(DANBI, '아니면… 까마귀들이 바란 것처럼 별 조각을 가져갈 수도 있어요.'),
         line(DANBI, '그걸 가지면 무엇이든 찾을 수 있대요. 지도에 없는 곳까지요.'),
         line(HW, '네가 정해라. 여기까지 데려온 건 너다.'),
     ],
     'objective': {'type': 'talk', 'npc': 'danbi_well', 'text': '단비에게 대답하기',
                   'ask': {'dialog': [line(DANBI, '어떻게 할 거예요?')], 'yes': '불을 다시 붙인다', 'no': '별 조각을 가진다',
                           'no_goto': 13}}},

    # 11 · 불을 다시 붙인다
    {'spot': spot([KX + 0.5, FLOOR, KZ + 4.5], 180),
     'dialog': [
         line(ME, '기름병 마개를 연다. 박사의 손때가 묻어 있다.'),
     ],
     'objective': {'type': 'inspect', 'world': W, 'pos': list(STAR_FIRE), 'also': [list(PEDESTAL)], 'item': 'log_servermod:lamp_oil',
                   'count': 1, 'text': '별불에 등불 기름 붓기'}},

    # 12 · 좋은 결말 — 빛기둥
    {'spot': spot([KX + 0.5, FLOOR, KZ + 4.5], 180),
     'set': [{'pos': list(PEDESTAL), 'block': 'beacon'}, {'pos': list(STAR_FIRE), 'block': 'campfire[lit=true]'}] + eye_closed,
     'glow': {'pos': [KX, FLOOR + 1, KZ], 'ticks': 900},
     'finish': True,
     'dialog': [
         line('', '기름이 닿자 푸른 불이 하얗게 타오른다.'),
         line('', '빛기둥이 하늘로 솟고, 북쪽 하늘에 초록 빛 물결이 번진다.'),
         line('', '얼음 아래의 눈이 천천히 감긴다.'),
         line(HW, '…닿았다.'),
         line(DANBI, '할머니, 보고 계세요? 불이 다시 붙었어요.'),
     ],
     'objective': {'type': 'talk', 'npc': 'hw_well', 'text': '한겨울에게 말 걸기'}},

    # 13 · 나쁜 결말 — 별 조각을 가진다(보상 없이 고르기로)
    {'set': [{'pos': list(STAR_FIRE), 'block': 'soul_campfire[lit=false]'}] + eye_open,
     'scenes': [{'at': 'end', 'bars': False, 'hold': True, 'shots': [{'ms': 2500, 'fade_out': 2500}, {'ms': 1200, 'solid': True}]}],
     'dialog': [
         line('', '불 속에 손을 넣어 별 조각을 집어 든다. 뜨겁지 않다. 차갑다.'),
         line('', '불이 꺼진다. 얼음 아래의 눈이 번쩍 떠진다.'),
         line('', '발밑에서 얼음 갈라지는 소리. 사방에서 날갯짓 소리가 몰려온다.'),
         line(ME, '…이게 아니다.'),
     ],
     'back_to': 10, 'retry': True, 'back_warp': spot([KX + 0.5, FLOOR, KZ + 4.5], 180),
     'objective': {'type': 'none', 'text': ''}},
]

chapter = {
    '_설명': '6장 「별우물」(마지막 장) — 12-04 원정 이야기를 Claude 가 맡음(docs/story/3-6장_설계.md). 설산 땅(story1). '
           '아래쪽은 2 · 3장 길(깃발 캠프 → 능선), 꼭대기는 구름 위 하늘에 짓는다(tools/story/ch6_build.py). 그믐 자정 114000.',
    'chapter': 6,
    'title': '별우물',
    'night': 114000,
    'summary': '그믐 밤. 까마귀단은 꼭대기에서 지도와 고리를 기다린다.\n\n'
               '한겨울을 되찾고, 고리 셋으로 별우물 문을 연다. 꺼져 가는 별불 앞에서, 마지막으로 고른다.',
    'opens': '2027-01-30',
    'start_npc': 'captain',
    'camp': {'world': W, 'pos': CAMP, 'yaw': 180},
    'npcs': npcs,
    'places': places,
    'models': models,
    'props': props,
    'fills': fills,
    'steps': steps,
    'farewells': {
        'rumor': '북쪽 하늘에 밤마다 빛기둥이 서. 자네가 한 일이지? 그 얼음 밑 배 이야기가 이렇게 끝날 줄이야.',
        'sled_base': '요즘은 썰매가 한가해. 그래도 꼭대기에 갈 일 있으면 불러. 이번엔 끈 안 끊기게 지킬게.',
        'captain': '불은 잘 타고 있다. 단비가 지키고 있지. …고맙다, 대원.',
    },
    'end_dialog': [
        line(DANBI, '저는 여기 남을게요. 불을 지키는 게 별지기니까요.'),
        line(HW, '그럼 나는 가끔 올라오마. 이번엔 돌아서지 않고.'),
        line('', '구름 아래 어딘가에서, 누군가 이 빛을 올려다볼 것이다.'),
        line(DANBI, '불 꺼뜨리지 말게. 할머니가 늘 하던 인사예요. 이제 당신도 별지기니까요.'),
        line(ME, '불 꺼뜨리지 말게.'),
    ],
    'end_scenes': [{'at': 'end', 'bars': False, 'hold': True,
                    'shots': [{'ms': 2500, 'fade_out': 2500}, {'ms': 6000, 'solid': True, 'title': '원정 끝'}]}],
    'end_reward': {'leaves': 7000, 'title': 'star_keeper'},
}

# 주민 id 는 모든 장이 한 목록을 쓴다 — 6장 것은 c6_
for n in npcs:
    n['id'] = 'c6_' + n['id']
for st in steps:
    if st['objective'].get('npc'):
        st['objective']['npc'] = 'c6_' + st['objective']['npc']

out = os.path.join(STORY, 'chapter_06.json')
with open(out, 'w', encoding='utf-8') as f:
    json.dump(chapter, f, ensure_ascii=False, indent=2)
    f.write('\n')
blocks = sum((f['to'][1] - f['from'][1] + 1) * sum(1 for x in range(f['from'][0], f['to'][0] + 1)
                                                   for z in range(f['from'][2], f['to'][2] + 1) if covers(f, x, z))
             for f in fills)
print(os.path.normpath(out), 'steps', len(steps), 'npcs', len(npcs), 'models', len(models), 'props', len(props), 'fills', len(fills),
      'fill blocks', blocks, 'door', len(DOOR_CELLS))
