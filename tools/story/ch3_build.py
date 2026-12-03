# -*- coding: utf-8 -*-
"""3장 「그믐」 장 파일을 만든다(12-03). 길 · 꾸미기는 1장 · 2장 장 파일의 확인된 자리를 그대로 가져온다.

  python tools/story/ch3_build.py     # → src/main/resources/log_servermod/story/chapter_03.json
  python tools/story/dialog_doc.py 3  # → docs/story/3장_전체대사.md
"""
import json
import math
import os

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', '..')
STORY = os.path.join(ROOT, 'src/main/resources/log_servermod/story')
c1 = json.load(open(os.path.join(STORY, 'chapter_01.json'), encoding='utf-8'))
c2 = json.load(open(os.path.join(STORY, 'chapter_02.json'), encoding='utf-8'))
npc2 = {n['id']: n for n in c2['npcs']}

W = 'expedition'
HW = '원정대장 한겨울'
HW_SKIN = 'log_servermod:entity/story/han_gyeoul'
DANBI = '단비'
DANBI_SKIN = 'log_servermod:entity/story/danbi'
DOC = '별지기 박사'
SLED = '썰매꾼'
ME = '나'


def near(p, c, r):
    return math.dist((p[0], p[2]), (c[0], c[2])) <= r


# ---------------------------------------------------------------- 자리
CAMP3 = [-1714.5, 183, 1701.5]          # 3번 캠프 — 2장 끝 자리 옆
RIDGE = [-1675.5, 164, 1687.5]          # 능선 중턱(2장 몰래 지나간 능선)
CAVE = [-1642.5, 159, 1744.5]           # 까마귀 굴 앞(2장 동굴 입구)
SLOPE = [-1635, 164, 1764]              # 서쪽 비탈 — 척후가 길목을 막음
TENT = [-1621.5, 162, 1874.5]           # 산 중턱 텐트(2장 시작 자리)
BASE = [-1690.5, 93, 1978.5]            # 산 밑 썰매 캠프(1장 시작 자리)

BEACON = [-1719, 186, 1703]             # 망루 봉화 — 2장 말뚝 위
CANDLE = [-1715, 184, 1702]             # 단비의 초 — 통 위
OLD_FIRE = [-1716, 183, 1699]           # 2장부터 꺼져 있던 모닥불
PACK = [-1717, 183, 1699]               # 텐트 앞 짐 상자

# ---------------------------------------------------------------- 길(2장 길을 거꾸로)
up = npc2['hw_camp3']['walk']['path']   # 굴 → 3번 캠프(29점)
i_ridge = up.index([-1675.5, 164, 1687.5])
i_mouth = up.index([-1639.5, 157, 1744.5])
camp_to_ridge = list(reversed(up[i_ridge:]))           # 3번 캠프 → 능선 중턱
ridge_to_mouth = list(reversed(up[i_mouth:i_ridge + 1]))  # 능선 중턱 → 굴 앞
front = npc2['hw_front']['walk']['path']   # 비탈 → 굴 앞
trail = npc2['hw_trail']['walk']['path']   # 깃발 → 비탈
last2 = npc2['hw_last2']['walk']['path']   # 텐트 → 깃발
mouth_to_tent = list(reversed(front)) + list(reversed(trail))[1:] + list(reversed(last2))[1:]

DANBI_TENT = [-1716.5, 183, 1700.5]
HW_C3 = [-1713.5, 183, 1702.5]
DANBI_RIDGE = RIDGE
HW_RIDGE = [-1682.5, 169, 1686.5]
DANBI_MOUTH = [-1640.5, 158, 1747.5]
HW_MOUTH = [-1637.5, 159, 1750.5]
DANBI_TENT2 = [-1624.5, 163, 1873.5]
HW_TENT2 = [-1625.5, 163, 1871.5]


def walk(start, path, speed, wait, behind=False, end=None):
    pts = [start] + [p for p in path if p != start]
    if end is not None and pts[-1] != end:
        pts.append(end)  # 걸음은 서 있을 자리에서 끝난다
    w = {'path': pts, 'speed': speed, 'wait': wait}
    if behind:
        w['behind'] = True
    return w


def upto(path, end):
    """path 를 end 점까지 자른다(end 가 길 위의 점)."""
    return path[:path.index(end) + 1]


npcs = [
    {'id': 'sled_exit', 'name': SLED, 'profession': 'leatherworker', 'world': W, 'pos': [-1630.5, 160, 1874.5], 'yaw': -90,
     'role': 'exit', 'to_step': 7},
    # 0단계엔 아직 이름을 모른다 — 이름표도 「???」
    {'id': 'danbi_hidden', 'name': '???', 'skin': DANBI_SKIN, 'look_at_player': True, 'profession': 'cleric', 'world': W,
     'pos': DANBI_TENT, 'yaw': -90, 'to_step': 0},
    {'id': 'danbi_tent', 'name': DANBI, 'skin': DANBI_SKIN, 'look_at_player': True, 'profession': 'cleric', 'world': W,
     'pos': DANBI_TENT, 'yaw': -90, 'from_step': 1, 'to_step': 3},
    {'id': 'hw_c3', 'name': HW, 'skin': HW_SKIN, 'look_at_player': True, 'profession': 'cartographer', 'world': W,
     'pos': HW_C3, 'yaw': 100, 'to_step': 3},
    {'id': 'danbi_ridge', 'name': DANBI, 'skin': DANBI_SKIN, 'look_at_player': True, 'profession': 'cleric', 'world': W,
     'pos': DANBI_RIDGE, 'yaw': 150, 'from_step': 4, 'to_step': 4,
     'walk': walk(DANBI_TENT, camp_to_ridge, 0.09, 7)},
    {'id': 'hw_ridge3', 'name': HW, 'skin': HW_SKIN, 'look_at_player': True, 'profession': 'cartographer', 'world': W,
     'pos': HW_RIDGE, 'yaw': -60, 'from_step': 4, 'to_step': 4,
     'walk': walk(HW_C3, upto(camp_to_ridge, HW_RIDGE), 0.14, 5, behind=True)},
    {'id': 'danbi_mouth', 'name': DANBI, 'skin': DANBI_SKIN, 'look_at_player': True, 'profession': 'cleric', 'world': W,
     'pos': DANBI_MOUTH, 'yaw': 0, 'from_step': 5, 'to_step': 6,
     'walk': walk(DANBI_RIDGE, ridge_to_mouth, 0.09, 7, end=DANBI_MOUTH)},
    {'id': 'hw_mouth', 'name': HW, 'skin': HW_SKIN, 'look_at_player': True, 'profession': 'cartographer', 'world': W,
     'pos': HW_MOUTH, 'yaw': 20, 'from_step': 5, 'to_step': 6,
     'walk': walk(HW_RIDGE, ridge_to_mouth, 0.14, 5, behind=True, end=HW_MOUTH)},
    {'id': 'danbi_tent2', 'name': DANBI, 'skin': DANBI_SKIN, 'look_at_player': True, 'profession': 'cleric', 'world': W,
     'pos': DANBI_TENT2, 'yaw': -90, 'from_step': 7, 'to_step': 8,
     'walk': walk(DANBI_MOUTH, mouth_to_tent, 0.11, 7)},
    {'id': 'hw_tent3', 'name': HW, 'skin': HW_SKIN, 'look_at_player': True, 'profession': 'cartographer', 'world': W,
     'pos': HW_TENT2, 'yaw': -60, 'from_step': 7, 'to_step': 8,
     'walk': walk(HW_MOUTH, upto(mouth_to_tent, HW_TENT2), 0.15, 5, behind=True)},
    {'id': 'sled_ride', 'name': SLED, 'profession': 'leatherworker', 'look_at_player': True, 'world': W,
     'pos': [-1630.5, 160, 1874.5], 'yaw': -90, 'from_step': 8, 'to_step': 8},
    {'id': 'doctor', 'name': DOC, 'profession': 'librarian', 'look_at_player': True, 'world': W,
     'pos': [-1686.5, 94, 1975.5], 'yaw': 53, 'from_step': 9},
    {'id': 'danbi_base', 'name': DANBI, 'skin': DANBI_SKIN, 'look_at_player': True, 'profession': 'cleric', 'world': W,
     'pos': [-1687.5, 94, 1976.5], 'yaw': 70, 'from_step': 9},
    {'id': 'hw_base', 'name': HW, 'skin': HW_SKIN, 'look_at_player': True, 'profession': 'cartographer', 'world': W,
     'pos': [-1688.5, 94, 1977.5], 'yaw': 90, 'from_step': 9},
    {'id': 'sled_exit2', 'name': SLED, 'profession': 'leatherworker', 'world': W, 'pos': [-1692.5, 92, 1979.5], 'yaw': -90,
     'role': 'exit', 'from_step': 9},
]

places = [
    {'id': 'ch3_ridge', 'name': '능선 중턱', 'world': W, 'pos': RIDGE, 'radius': 4.5},
    {'id': 'ch3_cave_front', 'name': '까마귀 굴 앞', 'world': W, 'pos': CAVE, 'radius': 4},
    {'id': 'ch3_tent', 'name': '산 중턱 텐트', 'world': W, 'pos': TENT, 'radius': 5},
]

# ---------------------------------------------------------------- 꾸미기 — 3번 캠프 · 산 중턱 텐트는 2장, 산 밑 캠프는 1장 것을 그대로
models = []
props = []
for m in c2['models']:
    if (near(m['pos'], CAMP3, 14) or near(m['pos'], TENT, 14)) and m['model'] != 'footprint':
        models.append(m)
for p in c2['props']:
    if near(p['pos'], CAMP3, 14) or near(p['pos'], TENT, 14):
        if p['pos'] == [-1719, 186, 1703]:
            continue  # 2장 쇠사슬 자리 → 봉화
        props.append(p)
for m in c1['models']:
    if near(m['pos'], BASE, 14):
        models.append(m)
for p in c1['props']:
    if near(p['pos'], BASE, 14):
        props.append(p)
props += [
    {'world': W, 'pos': BEACON, 'block': 'campfire[lit=true]'},
    {'world': W, 'pos': CANDLE, 'block': 'candle[candles=3,lit=true]'},
    {'world': W, 'pos': PACK, 'block': 'chest[facing=east]'},
]
# 2장 동굴(파낸 굴) — 까마귀 굴 앞을 지나간다(용암 무대는 뺌)
fills = [f for f in c2['fills'] if f['from'][1] >= 159]

# ---------------------------------------------------------------- 단계
def line(who, text):
    return [who, text]


def spot(pos, yaw):
    return {'world': W, 'pos': pos, 'yaw': yaw}


steps = [
    # 0 · 3번 캠프 텐트 — 2장 끝 「거기 누구 없어요..?」에서 이어진다
    {'scenes': [{'at': 0, 'bars': False, 'shots': [{'ms': 4200, 'fade_in': 1500, 'text': '3장', 'title': '그믐'}]}],
     'spot': spot(CAMP3, 90),
     'dialog': [
         line('', '텐트 자락을 들추자, 어둠 속에서 칼끝이 먼저 튀어나왔다.'),
         line('???', '다가오지 마요! …까마귀예요?'),
         line(HW, '아니다. 칼 내려라. 사람이다.'),
         line('', '한겨울이 등불을 조금 밝힌다. 앳된 얼굴이 드러난다. 남색 망토에 은빛 별이 수놓여 있다.'),
         line('', '한쪽 발목은 천으로 칭칭 감겨 있다. 칼을 쥔 손이 떨린다.'),
         line(ME, '아이다. 이런 데서 혼자 버티고 있었다니.'),
     ],
     'objective': {'type': 'talk', 'npc': 'danbi_hidden', 'text': '텐트 앞의 아이에게 말 걸기'}},

    # 1 · 단비
    {'dialog': [
        line(DANBI, '…진짜 사람이네요. 꿈인 줄 알았어요.'),
        line(DANBI, '저는 단비예요. 별지기 단비.'),
        line(HW, '별지기?'),
        line(DANBI, '이 캠프는 별지기의 망루예요. 산 위의 불을 지키는 사람들이 쉬어 가는 곳이요.'),
        line(DANBI, '사흘 전에 까마귀들이 왔어요. 다들 흩어졌고, 저는 바위에서 미끄러져서 발을 다쳤어요.'),
        line(ME, '까마귀. 굴 벽의 검은 천, 박사 집 창밖의 검은 두건, 꺼진 모닥불 옆의 검은 깃털.'),
        line(HW, '검은 두건을 쓴 놈들 말이냐.'),
        line(DANBI, '네. 까마귀단이요. 지나간 자리마다 깃털을 남겨요. 자기들이 다녀갔다는 표시래요.'),
        line(HW, '발부터 보자. …부러지진 않았다. 묶으면 걷는다.'),
        line(HW, '텐트 앞 상자에 짐이 있다. 곧은 막대하고 천 좀 찾아 와라.'),
    ],
     'spot': spot(CAMP3, 90),
     'objective': {'type': 'inspect', 'world': W, 'pos': PACK, 'text': '텐트 앞 상자에서 막대와 천 찾기'}},

    # 2 · 발목을 묶고, 낯선 지도를 읽음
    {'dialog': [
        line('', '상자에서 곧은 막대 두 개와 긴 천을 꺼낸다.'),
        line('', '한겨울이 막대를 발목에 대고 천을 단단히 감는다. 단비가 이를 악문다.'),
        line(DANBI, '…고마워요.'),
        line(ME, '단비라면 그 지도를 읽을 수 있을지도 모른다.'),
        line('', '굴에서 찾은 낯선 지도를 펼쳐 보인다. 단비의 얼굴이 하얗게 질린다.'),
        line(DANBI, '까마귀들 글씨예요. 「달 없는 밤」, 「불부터 끈다」…'),
        line(DANBI, '오늘이 그믐이에요. 오늘 밤에 여길 친다는 거예요.'),
        line(HW, '하늘을 봐라.'),
    ],
     'spot': spot(CAMP3, 90),
     'objective': {'type': 'look_up', 'world': W, 'text': '하늘 올려다보기'}},

    # 3 · 달이 없다 · 첫째 고리 · 불 끄기
    {'clue': 9,
     'dialog': [
         line('', '구름 한 점 없는데 달이 없다. 별만 차갑게 박혀 있다.'),
         line(ME, '달 없는 밤. 정말 오늘이다.'),
         line(DANBI, '놈들은 불빛을 보고 와요. 그래서 불부터 꺼요. 불이 꺼지면 아무도 못 내려가니까요.'),
         line(DANBI, '그리고… 이거요. 이것만은 놈들 손에 넘기면 안 돼요.'),
         line('', '단비가 목에 건 끈을 당겨 작은 쇠고리를 꺼낸다. 고리 안쪽에 별 하나가 새겨져 있다. 북극성호의 그 별이다.'),
         line(DANBI, '별우물 문을 여는 고리예요. 세 개 중 하나. 까마귀들이 찾는 게 이거예요.'),
         line(HW, '별우물?'),
         line(DANBI, '산꼭대기요. 별이 떨어진 자리. 별지기는 거기 불을 지켜요. 자세한 건 박사님이 아세요.'),
         line(ME, '박사님. 별지기 박사. 그 이름이 그냥 붙은 게 아니었다.'),
         line(HW, '이야기는 내려가서 한다. 불부터 끈다. 놈들보다 먼저.'),
         line(DANBI, '망루 봉화도요. …박사님이 보시면 걱정하시겠지만.'),
     ],
     'spot': spot(CAMP3, 90),
     'objective': {'type': 'inspect_all', 'world': W, 'text': '캠프의 불 모두 끄기', 'spots': [
         {'pos': BEACON, 'becomes': 'campfire[lit=false]', 'dialog': [
             line('', '말뚝 꼭대기 봉화에 눈을 한 움큼 덮는다. 치익 소리와 함께 마지막 불빛이 꺼진다.'),
             line(ME, '산 밑에서도 보이던 불이겠지. 누군가는 이 불이 꺼지는 걸 보고 있을 거다.'),
         ]},
         {'pos': CANDLE, 'becomes': 'candle[candles=3,lit=false]', 'dialog': [
             line('', '통 위에서 타던 초 세 자루를 손끝으로 눌러 끈다.'),
             line('', '이제 3번 캠프는 산의 어둠과 하나다.'),
         ]},
     ]}},

    # 4 · 능선으로 — 단비가 앞장, 한겨울은 맨 뒤
    {'dialog': [
        line('', '3번 캠프가 어둠에 잠긴다. 눈 밟는 소리마저 크게 들린다.'),
        line(DANBI, '올라오신 능선으로 내려가요. 바위 그늘에 붙어 가면 큰길에서는 안 보여요.'),
        line(HW, '네가 앞장서라. 걸을 수 있겠나.'),
        line(DANBI, '…천천히면요.'),
        line(HW, '나는 맨 뒤에 선다. 너는 단비 옆에 붙어라. 넘어지면 잡아 주고.'),
        line(ME, '단비 걸음에 맞추자. 서두르면 둘 다 넘어진다.'),
    ],
     'spot': spot(CAMP3, 100),
     'objective': {'type': 'go', 'place': 'ch3_ridge', 'text': '단비를 따라 능선으로 내려가기'}},

    # 5 · 불화살 — 막 떠난 3번 캠프에
    {'volley': {'world': W, 'target': [-1717.5, 183, 1701.5], 'count': 16, 'ticks': 50, 'burn': 25,
                'ignite': [BEACON, OLD_FIRE]},
     'dialog': [
         line('', '등 뒤에서 휘익, 하는 소리가 연달아 울린다.'),
         line('', '돌아보니 3번 캠프 쪽으로 불화살이 줄지어 떨어진다. 꺼 두었던 봉화가 다시 활활 타오른다.'),
         line(DANBI, '…조금만 늦었으면.'),
         line(ME, '우리가 방금까지 앉아 있던 자리다.'),
         line(HW, '돌아보지 마라. 걸어.'),
         line(ME, '지난번에도 한겨울은 이 말을 했다. 이번엔 무슨 뜻인지 안다.'),
     ],
     'spot': spot(RIDGE, 160),
     'objective': {'type': 'go', 'place': 'ch3_cave_front', 'text': '단비를 따라 굴 앞까지 내려가기'}},

    # 6 · 굴 앞 — 비탈 길목을 막은 척후
    {'dialog': [
        line(HW, '멈춰. 앞에 누가 있다.'),
        line('', '굴 앞을 지나 비탈로 오르는 길목에 검은 두건 몇이 서성인다. 길을 막고 있다.'),
        line(DANBI, '척후예요. 위에서 놓친 사람이 없나 지키는 거예요.'),
        line(HW, '몇 안 된다. 뚫는다. 단비는 바위 뒤에 있어라.'),
        line(ME, '싸우지 않으려고 여기까지 왔는데. 이번엔 피할 길이 없다.'),
    ],
     'spot': spot(CAVE, 180),
     'spawn': {'entity': 'pillager', 'pos': SLOPE, 'radius': 4, 'outfit': 'crow'},
     'objective': {'type': 'kill', 'entity': 'pillager', 'count': 4, 'text': '길목의 까마귀단 쓰러뜨리기'}},

    # 7 · 산 중턱 텐트로
    {'dialog': [
        line('', '마지막 두건이 쓰러지자 검은 깃털 한 줌이 눈 위로 흩어진다.'),
        line(HW, '…다친 데 없나.'),
        line(DANBI, '저는 괜찮아요. 이 비탈을 넘으면 깃발 캠프고, 그 아래가 산 중턱 텐트예요.'),
        line(ME, '우리 텐트다. 썰매꾼이 지키고 있던 그 불.'),
    ],
     'spot': spot(CAVE, 180),
     'objective': {'type': 'go', 'place': 'ch3_tent', 'text': '단비를 따라 산 중턱 텐트까지 내려가기'}},

    # 8 · 썰매꾼
    {'dialog': [
        line(SLED, '왔구나! 위에서 불길이 오르는 걸 보고 얼마나 놀랐는지.'),
        line(SLED, '어, 이 꼬마는 누구야?'),
        line(DANBI, '단비예요. 꼬마 아니에요.'),
        line(SLED, '하하, 미안. 다들 타. 산 밑에서 누가 기다리고 있어. 할아버지 한 분이 너희를 찾던걸.'),
        line(ME, '할아버지라면 짐작 가는 사람이 하나 있다.'),
    ],
     'spot': spot(TENT, 0),
     'objective': {'type': 'talk', 'npc': 'sled_ride', 'text': '썰매꾼에게 말 걸기(산 밑으로)'}},

    # 9 · 산 밑 캠프 — 박사
    {'warp': {'world': W, 'pos': BASE, 'yaw': -90, 'first': True, 'fade': 700},
     'scenes': [{'at': 0, 'bars': False, 'shots': [{'ms': 1500, 'fade_in': 1500}]}],
     'dialog': [
         line('', '썰매가 어둠 속을 미끄러져 산 밑 캠프에 닿는다. 모닥불 곁에 낯익은 사람이 서 있다.'),
         line(DOC, '단비야!'),
         line(DANBI, '박사님…!'),
         line(DOC, '망루 봉화가 꺼지는 걸 봤네. 그 불은 꺼지면 안 되는 불이야. 그래서 한달음에 왔지.'),
     ],
     'objective': {'type': 'talk', 'npc': 'doctor', 'text': '별지기 박사에게 말 걸기'}},

    # 10 · 박사는 별지기
    {'dialog': [
        line(DOC, '자네 덕에 이 아이가 살았군. 고맙네. 정말 고맙네.'),
        line(DOC, '…이제 숨길 수 없겠지. 나도 별지기일세. 이 아이의 스승이고.'),
        line(ME, '「불 꺼뜨리지 말게」, 「아무한테나 보여 주지 말게」. 처음부터 다 알고 한 말이었다.'),
        line(HW, '왜 처음부터 말하지 않았나.'),
        line(DOC, '까마귀가 어디서 듣고 있을지 모르니까. 창밖에 누가 서 있었던 것, 자네도 봤잖나.'),
        line(DOC, '일기장을 좀 보여 주겠나. 번진 데를 읽어 주지.'),
    ],
     'spot': spot(BASE, -90),
     'objective': {'type': 'read', 'item': 'log_servermod:story_diary', 'text': '일기장 펼쳐 보기(우클릭)'}},

    # 11 · 일기장 · 세 고리 · 다리 — 장 끝
    {'dialog': [
        line(DOC, '흥미롭군… 아니, 슬프군. 「대장은 이번에 반드시 별우물에 닿을 거라 했다.」'),
        line(DOC, '「선장이 중얼거렸다. 별지기의 경고를 들었어야 했어.」 번진 데가 이렇게 읽히네.'),
        line(DOC, '북극성호 선장은 별우물로 가려 했네. 우리 별지기가 말렸지. 뒤를 밟는 무리가 있다고.'),
        line(DOC, '선장은 듣지 않았고, 배는 얼음에 갇혔지.'),
        line(DOC, '문을 여는 고리는 셋일세. 첫째는 우리 별지기가, 둘째는 선발대가, 셋째는 선장이 나눠 가졌네.'),
        line(DOC, '선발대는 다리 건너로 갔다고 들었네. 다리가 아직 남아 있다면 말이지.'),
        line(DANBI, '저도 갈 거예요. 발 나으면요.'),
    ],
     'spot': spot(BASE, -90),
     'finish': True,
     'objective': {'type': 'talk', 'npc': 'hw_base', 'text': '원정대장 한겨울에게 말 걸기'}},
]

chapter = {
    '_설명': '3장 「그믐」 — 12-03 사용자가 원정 이야기 결정을 Claude 에게 맡김(docs/story/3-6장_설계.md). 1 · 2장과 같은 설산 땅(story1). '
           '길은 2장 길을 거꾸로(3번 캠프 → 능선 → 까마귀 굴 앞 → 비탈 → 깃발 캠프 → 산 중턱 텐트), 산 밑 캠프는 1장 썰매 캠프. '
           '그믐(달 없음) 자정 114000 에 시계를 멈춘다.',
    'chapter': 3,
    'title': '그믐',
    'night': 114000,
    'summary': '3번 캠프의 텐트 안에는 발을 다친 어린 별지기가 숨어 있었다.\n\n'
               '오늘은 달 없는 밤. 까마귀단이 캠프를 치러 오는 밤이다. 불을 끄고, 아이를 데리고, 산을 내려가야 한다.',
    'opens': '2026-12-19',
    'start_npc': 'captain',
    'camp': {'world': W, 'pos': CAMP3, 'yaw': 90},
    'npcs': npcs,
    'places': places,
    'models': models,
    'props': props,
    'fills': fills,
    'steps': steps,
    'end_dialog': [
        line(HW, '다음엔 다리다. 끊겼으면 돌아서라도 간다.'),
        line('', '그때, 모닥불 위로 검은 깃털 하나가 천천히 내려앉는다.'),
        line('', '아무도 그 깃털이 어디서 날아왔는지 보지 못했다.'),
        line(ME, '까마귀는 아직 우리를 보고 있다.'),
    ],
    'end_scenes': [{'at': 'end', 'bars': False, 'hold': True,
                    'shots': [{'ms': 1800, 'fade_out': 1800}, {'ms': 4500, 'solid': True, 'title': 'END'}]}],
    'end_reward': {'leaves': 4500, 'title': 'new_moon'},
}

out = os.path.join(STORY, 'chapter_03.json')
with open(out, 'w', encoding='utf-8') as f:
    json.dump(chapter, f, ensure_ascii=False, indent=2)
    f.write('\n')
print(out, 'steps', len(steps), 'npcs', len(npcs), 'models', len(models), 'props', len(props), 'fills', len(fills))
print('mouth_to_tent', len(mouth_to_tent), 'camp_to_ridge', len(camp_to_ridge), 'ridge_to_mouth', len(ridge_to_mouth))
