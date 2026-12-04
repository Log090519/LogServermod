# -*- coding: utf-8 -*-
"""5장 「북극성호」 장 파일을 만든다(12-04). 프롤로그 땅(story0 — 바닷가 마을 · 얼음 바다 · 난파선)을 다시 쓴다.

  python tools/story/ch5_build.py     # → src/main/resources/log_servermod/story/chapter_05.json
  python tools/story/dialog_doc.py 5  # → docs/story/5장_전체대사.md

자리는 모두 프롤로그 장 파일(chapter_00.json)과 tools/story/prologue_*.py 에서 확인된 것을 따른다.
  마을: 썰매가 닿는 자리(-482.5, 63, -935.5) · 박사의 집(도서관, 벽 x -451 · -445, z -967..-953, 바닥 y 63) · 지도 탁자(-446, 64, -960)
  얼음: 캠프(-61.5, 63, -85.5) · 썰매꾼(-63.5, 63, -88.5) · 얼음 구멍(x -42..-40, z -90..-88) · 난파선 모서리 SHIP(-48, 46, -100)
새 무대는 선장실(구조물 안 x 2..6 · z 20..24, 바닥 y 49) 바닥 밑에 판다(채우기):
  선장실 문(-44, 50 · 51, -81) → 물(겨울에 떨어져 나감) · 바닥 뚜껑(-44, 49, -78) → 좁은 구멍(y 48 · 47) → 숨은 방
  숨은 방: 껍데기 x -48..-40 · y 41..47 · z -81..-75, 안 x -47..-41 · y 42..46 · z -80..-76(물)
  북쪽 벽(z -81, y 43)에 별돌 일곱(서쪽부터 Ⅰ..Ⅶ, 조각된 석재 벽돌 → 누르면 바다 랜턴) · 남쪽 벽(-44, 43, -75)에 금고(쇠판 → 열리면 상자)
"""
import json
import os

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', '..')
STORY = os.path.join(ROOT, 'src', 'main', 'resources', 'log_servermod', 'story')

W = 'expedition'
DANBI = '단비'
DANBI_SKIN = 'log_servermod:entity/story/danbi'
DOC = '별지기 박사'
SLED = '썰매꾼'
CROW = '까마귀단'
ME = '나'

VILLAGE_BORDER = [-467, -960, 80]
ICE_BORDER = [-44, -85, 54]


def line(who, text):
    return [who, text]


def spot(pos, yaw):
    return {'world': W, 'pos': pos, 'yaw': yaw}


# ================================================================ 자리
CAMP_V = [-482.5, 63, -935.5]          # 프롤로그 8단계 — 얼음 바다에서 썰매로 닿는 자리
DOCTOR = [-446.5, 64.0, -960.5]        # 프롤로그 박사 자리
TABLE = [-446, 64, -960]               # 지도 탁자(prologue_village.py MAP_TABLE)
DANBI_HOUSE = [-448.5, 64, -958.5]     # 박사의 집 안 가운데(PC 확인)
SLED_V = [-480.5, 63, -935.5]          # 마을 썰매꾼(닿는 자리 뒤 두 칸 — PC 확인)
ICE_CAMP = [-61.5, 63, -85.5]          # 프롤로그 2단계 얼음 캠프
SLED_ICE = [-63.5, 63, -88.5]          # 프롤로그 얼음 썰매꾼
DANBI_ICE = [-60.5, 63, -88.5]

# ================================================================ 숨은 방(채우기)
fills = []


def fill(a, b, block):
    fills.append({'world': W, 'from': list(a), 'to': list(b), 'block': block})


DOOR = [(-44, 50, -81), (-44, 51, -81)]   # 선장실 철문(prologue_ship.py CABIN_DOOR) — 겨울에 떨어져 나갔다
HATCH = (-44, 49, -78)                    # 선장실 바닥(구조물 안 4, 3, 22), 탁자 바로 앞
SHAFT = [(-44, 48, -78), (-44, 47, -78)]  # 선체(4, 2, 22) · 숨은 방 천장
STONE_Y, STONE_Z = 43, -81
STONES = [(x, STONE_Y, STONE_Z) for x in range(-47, -40)]   # 서쪽(왼쪽)부터 Ⅰ..Ⅶ
ORDER = [2, 6, 0]                                            # Ⅲ · Ⅶ · Ⅰ
STONE_BASE = 'chiseled_stone_bricks'   # 칸마다 테두리가 보이는 돌(12-04 미리보기 — 석영은 일곱이 한 띠로 붙어 보였다)
STONE_LIT = 'sea_lantern'
SAFE = (-44, 43, -75)
SAFE_OPEN = 'chest[facing=north,waterlogged=true]'

for cell in DOOR:
    fill(cell, cell, 'water')
fill((-48, 41, -81), (-40, 47, -75), 'dark_oak_planks')     # 껍데기(배 밑 바닥 · 물과 상관없이 닫힌 방)
fill((-47, 42, -80), (-41, 46, -76), 'water')               # 안 — 배 안처럼 물이 차 있다
for cell in STONES:
    fill(cell, cell, STONE_BASE)
fill(SAFE, SAFE, 'iron_block')                              # 금고 문(쇠판)
fill((-47, 41, -76), (-47, 41, -76), 'soul_sand')           # 구석 공기 방울(구멍 바로 밑에 두면 내려오지 못한다)
fill((-41, 41, -76), (-41, 41, -76), 'soul_sand')
# 빛 — 바다 피클(4개 = 15) 셋 · 천장 네 귀퉁이 바다 랜턴(12-04 미리보기 — 피클 셋만으로는 물속 안개에 묻혔다)
for cell in [(-47, 42, -80), (-41, 42, -80), (-44, 42, -76)]:
    fill(cell, cell, 'sea_pickle[pickles=4,waterlogged=true]')
for x in (-47, -41):
    for z in (-80, -76):
        fill((x, 47, z), (x, 47, z), 'sea_lantern')
fill(HATCH, HATCH, 'spruce_trapdoor[facing=north,half=top,waterlogged=true]')   # 아래 두 칸(선체 · 숨은 방 천장)과 같이 물이 된다

places = [
    {'id': 'ch5_wreck', 'name': '얼음 밑 난파선', 'world': W, 'pos': [-44, 52, -88], 'radius': 7},
    {'id': 'ch5_chamber', 'name': '선장실 밑 숨은 방', 'world': W, 'pos': [-44.0, 43.5, -78.0], 'radius': 3},
    {'id': 'ch5_ice_camp', 'name': '얼음 위 썰매', 'world': W, 'pos': [-61.5, 63, -86.5], 'radius': 5},
]

npcs = [
    # 마을
    {'id': 'doctor', 'name': DOC, 'profession': 'librarian', 'look_at_player': True, 'world': W, 'pos': DOCTOR, 'yaw': -44.5},
    {'id': 'sled_village', 'name': SLED, 'profession': 'leatherworker', 'world': W, 'pos': SLED_V, 'yaw': 90, 'role': 'exit'},
    {'id': 'danbi_house', 'name': DANBI, 'skin': DANBI_SKIN, 'look_at_player': True, 'profession': 'cleric', 'world': W,
     'pos': DANBI_HOUSE, 'yaw': 135, 'to_step': 2},
    # 얼음 바다
    {'id': 'sled_ice', 'name': SLED, 'profession': 'leatherworker', 'world': W, 'pos': SLED_ICE, 'yaw': -90, 'role': 'exit',
     'from_step': 3, 'to_step': 9},
    {'id': 'danbi_ice', 'name': DANBI, 'skin': DANBI_SKIN, 'look_at_player': True, 'profession': 'cleric', 'world': W,
     'pos': DANBI_ICE, 'yaw': -90, 'from_step': 3, 'to_step': 11},
    {'id': 'sled_back', 'name': SLED, 'profession': 'leatherworker', 'look_at_player': True, 'world': W, 'pos': SLED_ICE, 'yaw': -90,
     'role': 'exit', 'from_step': 11},
    # 다시 마을
    {'id': 'danbi_end', 'name': DANBI, 'skin': DANBI_SKIN, 'look_at_player': True, 'profession': 'cleric', 'world': W,
     'pos': DANBI_HOUSE, 'yaw': 135, 'from_step': 12},
]

steps = [
    # 0 · 바닷가 마을 — 산에서 내려온 지 이틀
    {'scenes': [{'at': 0, 'bars': False, 'shots': [{'ms': 4200, 'fade_in': 1500, 'text': '5장', 'title': '북극성호'}]}],
     'dialog': [
         line('', '산에서 내려온 지 이틀. 썰매가 바닷가 마을에 닿았다.'),
         line('', '단비는 썰매에서 내리자마자 박사의 집으로 달려갔다.'),
         line(ME, '한겨울이 없는 썰매는 너무 넓었다.'),
     ],
     'objective': {'type': 'talk', 'npc': 'doctor', 'text': '별지기 박사의 집으로 가기'}},

    # 1 · 까마귀의 쪽지
    {'dialog': [
        line(DOC, '왔군. 단비에게 다 들었네.'),
        line(DOC, '오늘 아침 문에 이게 꽂혀 있었네.'),
        line('', '박사가 쪽지 한 장을 내민다. 검은 깃털이 꽂혀 있다.'),
        line('', '「지도를 가지고 그믐에 꼭대기로. 대장과 바꿔 주지.」'),
        line(DANBI, '대장님을 놓고 흥정을 하겠다는 거예요.'),
        line(DOC, '흥정에 응할 생각은 없네. 하지만 셋째 고리 없이는 꼭대기에 가도 소용이 없지.'),
        line(DOC, '셋째 고리는 선장이 가졌었네. 그 고리가 어디로 갔는지, 배에 실마리가 남아 있을 게야.'),
        line(DOC, '지도를 다시 탁자에 펼쳐 보게.'),
    ],
     'objective': {'type': 'inspect', 'world': W, 'pos': TABLE, 'text': '박사의 탁자에 지도 펼치기'}},

    # 2 · Ⅲ · Ⅶ · Ⅰ
    {'dialog': [
        line(DOC, '여기, 지도 귀퉁이의 숫자를 보게. Ⅲ · Ⅶ · Ⅰ.'),
        line(DOC, '선장의 버릇일세. 무엇이든 잠가 두고, 여는 차례를 지도에 적어 두었지.'),
        line(ME, '선장실은 이미 뒤져 봤다. 상자 하나에 지도 한 장, 일기장 한 권뿐이었다.'),
        line(DOC, '그럼 바닥 밑일세. 선장은 바닥 밑에 숨기기를 좋아했네.'),
        line(DANBI, '저도 갈래요. 물속엔 못 들어가도, 얼음 위에서 망은 볼 수 있어요.'),
    ],
     'objective': {'type': 'talk', 'npc': 'danbi_house', 'text': '단비에게 말 걸기'}},

    # 3 · 얼음 바다 — 배가 더 기울었다
    {'warp': {'world': W, 'pos': ICE_CAMP, 'yaw': -90, 'border': ICE_BORDER, 'first': True, 'fade': 700},
     'scenes': [{'at': 0, 'bars': False, 'shots': [{'ms': 1500, 'fade_in': 1500}]}],
     'dialog': [
         line('', '얼음 바다는 지난번보다 더 하얗다. 겨울이 깊어졌다.'),
         line('', '얼음 밑의 배도 더 기울었다. 돛대 끝이 얼음 위로 비스듬히 솟아 있다.'),
         line(SLED, '지난번 그 구멍은 아직 안 얼었어. 얼기 전에 다녀와.'),
         line(DANBI, '조심하세요. 숨이 차면 바로 올라오고요.'),
     ],
     'objective': {'type': 'go', 'place': 'ch5_wreck', 'text': '얼음 구멍으로 난파선까지 내려가기'}},

    # 4 · 선장실 바닥
    {'dialog': [
        line('', '배가 기울면서 선장실 문이 경첩째 떨어져 나갔다.'),
        line(ME, '선장은 바닥 밑에 숨기기를 좋아했다고 했다.'),
    ],
     'objective': {'type': 'inspect_all', 'world': W, 'text': '선장실 바닥의 뚜껑 열기', 'spots': [
         {'pos': list(HATCH), 'also': [list(c) for c in SHAFT], 'becomes': 'water', 'dialog': [
             line('', '탁자 앞 바닥에 작은 뚜껑이 있다. 들자마자 썩은 판자가 부서져 내린다.'),
             line('', '아래로 좁은 구멍이 이어진다.'),
         ]},
     ]}},

    # 5 · 구멍 아래로
    {'objective': {'type': 'go', 'place': 'ch5_chamber', 'text': '구멍을 따라 숨은 방으로 내려가기'}},

    # 6 · 별돌 일곱 — 단서 6
    {'clue': 6,
     'dialog': [
         line('', '배 밑에 숨은 방이다. 벽에 돌 일곱 개가 한 줄로 박혀 있다.'),
         line('', '돌마다 별 무늬가 새겨져 있다. 왼쪽 끝 돌에 Ⅰ, 오른쪽 끝 돌에 Ⅶ.'),
         line(ME, 'Ⅲ · Ⅶ · Ⅰ. 지도 귀퉁이의 숫자가 이 돌들이다.'),
         line('', '구석에서 공기 방울이 올라온다. 숨이 차면 저기서 쉬면 된다.'),
     ],
     'objective': {'type': 'inspect_order', 'world': W, 'text': '별돌을 Ⅲ · Ⅶ · Ⅰ 차례로 누르기', 'pos': list(STONES[3]),
                   'order': ORDER,
                   'spots': [{'pos': list(c), 'base': STONE_BASE, 'becomes': STONE_LIT} for c in STONES],
                   'wrong': [
                       line('', '돌이 덜컥 가라앉더니, 빛나던 돌이 모두 꺼진다.'),
                       line(ME, '처음부터 다시. 왼쪽 끝이 Ⅰ이다.'),
                   ]}},

    # 7 · 금고가 열린다
    {'set': [{'pos': list(SAFE), 'block': SAFE_OPEN}],
     'dialog': [
         line('', '세 번째 돌이 빛나는 순간, 등 뒤에서 쇠가 밀리는 소리가 난다.'),
         line('', '맞은편 벽의 쇠판이 열리고, 그 안에 작은 상자가 있다.'),
     ],
     'objective': {'type': 'inspect', 'world': W, 'pos': list(SAFE), 'text': '금고 안 살펴보기'}},

    # 8 · 일기장의 마지막 장 — 단서 11
    {'clue': 11,
     'dialog': [
         line('', '상자 안에 기름 먹인 천에 싼 종이 한 장. 물이 스미지 않았다.'),
         line('', '일기장의 찢긴 아래쪽이다. 찢긴 자리가 꼭 맞는다.'),
         line(ME, '「…별우물의 불이 꺼진다. 그러면 얼음 밑에서 잠든 것이 깬다고, 별지기가 말했다.」'),
         line(ME, '「오늘 밤 선장이 혼자 떠났다. 셋째 고리를 품에 넣고, 지도는 두고 갔다.」'),
         line('', '종이를 일기장에 끼우자 번져 있던 글자들이 비로소 읽힌다.'),
     ],
     'objective': {'type': 'read', 'item': 'log_servermod:story_diary', 'text': '일기장 펼쳐 보기(우클릭)'}},

    # 9 · 일기를 쓴 사람
    {'dialog': [
        line(ME, '이 일기를 쓴 사람은 배에 남았다. 선창의 얼어붙은 선원이다.'),
        line(ME, '그 사람은 끝까지 지도를 지켰다. 까마귀에게 넘기지 않으려고.'),
        line(ME, '그리고 선장은 고리를 품고 혼자 꼭대기로 갔다.'),
        line('', '머리 위 얼음 너머에서 둔한 발소리가 울린다. 여럿이다.'),
    ],
     'objective': {'type': 'go', 'place': 'ch5_ice_camp', 'text': '얼음 위로 올라가 썰매로 돌아가기'}},

    # 10 · 끊긴 썰매 — 얼음 위 싸움
    {'spot': spot([-61.5, 63, -86.5], -90),
     'dialog': [
         line('', '썰매 끈이 칼로 끊겨 있다. 썰매꾼은 보이지 않는다.'),
         line(DANBI, '조심해요! 저 사람들, 우리가 내려가는 걸 지켜보고 있었어요!'),
         line('', '검은 두건들이 도끼를 들고 얼음 위로 다가온다.'),
         line(CROW, '지도를 내놔라. 그믐까지 기다릴 것 없잖아.'),
     ],
     'spawn': {'entity': 'vindicator', 'pos': [-55, 63, -86], 'radius': 4, 'outfit': 'crow'},
     'objective': {'type': 'kill', 'entity': 'vindicator', 'count': 4, 'text': '얼음 위의 까마귀단 쓰러뜨리기'}},

    # 11 · 다른 썰매
    {'spot': spot([-61.5, 63, -86.5], -90),
     'dialog': [
         line('', '마지막 두건이 얼음 위에 쓰러진다. 멀리서 개 짖는 소리가 들린다.'),
         line(SLED, '다들 무사해?'),
         line(SLED, '두건 놈들이 썰매 끈을 끊기에 마을로 달려가 다른 썰매를 끌고 왔지.'),
         line(DANBI, '살았다…'),
     ],
     'objective': {'type': 'talk', 'npc': 'sled_back', 'text': '썰매꾼에게 말 걸기'}},

    # 12 · 다시 마을 — 장 끝
    {'warp': {'world': W, 'pos': CAMP_V, 'yaw': 90, 'border': VILLAGE_BORDER, 'first': True, 'fade': 700},
     'scenes': [{'at': 0, 'bars': False, 'shots': [{'ms': 1500, 'fade_in': 1500}]}],
     'finish': True,
     'dialog': [
         line('', '마을에 닿으니 해가 저물고 있다. 박사의 집 창에 불이 켜져 있다.'),
     ],
     'objective': {'type': 'talk', 'npc': 'doctor', 'text': '박사에게 일기장 마지막 장 보여 주기'}},
]

chapter = {
    '_설명': '5장 「북극성호」 — 12-04 원정 이야기를 Claude 가 맡음(docs/story/3-6장_설계.md). 프롤로그 땅(story0)의 바닷가 마을과 '
           '얼음 바다를 다시 쓴다. 선장실 바닥 밑 숨은 방은 판을 열 때 판다(tools/story/ch5_build.py). 얼음 위 싸움이 있어서 '
           '몬스터는 이야기 싸움 것만 둔다("monsters": "story").',
    'chapter': 5,
    'title': '북극성호',
    'summary': '한겨울이 까마귀단에 붙잡혔다. 그믐까지 남은 날은 열나흘.\n\n'
               '박사는 북극성호에 아직 무언가 남아 있다고 한다. 얼음 밑, 선장실 바닥 아래에.',
    'opens': '2027-01-16',
    'start_npc': 'captain',
    'land': {'template': 'story0', 'border': VILLAGE_BORDER, 'biome': 'frozen_ocean', 'monsters': 'story'},
    'camp': {'world': W, 'pos': CAMP_V, 'yaw': 90},
    'npcs': npcs,
    'places': places,
    'fills': fills,
    'steps': steps,
    'end_dialog': [
        line(DOC, '선장의 마지막 장이로군… 고생했네.'),
        line(DOC, '선장은 고리를 품고 꼭대기로 갔고, 까마귀가 그 길을 쫓았지.'),
        line(DOC, '그렇다면 셋째 고리는 지금 까마귀 손에 있을 게야. 대장과 함께.'),
        line(DANBI, '그럼 다 꼭대기에 있는 거네요. 고리도, 대장님도.'),
        line(DOC, '그믐까지 열나흘. 준비하게.'),
        line(DANBI, '대장님을 데려와요. 같이요.'),
        line('', '창밖으로 검은 깃털 하나가 바람에 날려 간다.'),
    ],
    'end_scenes': [{'at': 'end', 'bars': False, 'hold': True,
                    'shots': [{'ms': 1800, 'fade_out': 1800}, {'ms': 4500, 'solid': True, 'title': 'END'}]}],
    'end_reward': {'leaves': 5500, 'title': 'polaris_mate'},
}

# 주민 id 는 모든 장이 한 목록을 쓴다(같은 id 면 뒤 장이 덮어씀 — 12-04) — 5장 것은 c5_ 로
for n in npcs:
    n['id'] = 'c5_' + n['id']
for st in steps:
    if st['objective'].get('npc'):
        st['objective']['npc'] = 'c5_' + st['objective']['npc']

out = os.path.join(STORY, 'chapter_05.json')
with open(out, 'w', encoding='utf-8') as f:
    json.dump(chapter, f, ensure_ascii=False, indent=2)
    f.write('\n')
print(os.path.normpath(out), 'steps', len(steps), 'npcs', len(npcs), 'fills', len(fills),
      'fill blocks', sum((abs(f['to'][0] - f['from'][0]) + 1) * (abs(f['to'][1] - f['from'][1]) + 1) * (abs(f['to'][2] - f['from'][2]) + 1)
                         for f in fills))
