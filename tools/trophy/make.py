"""대결장 트로피 모델(금 · 은 · 동) — 바닐라 블록 그림(금 · 철 · 구리 블록, 받침은 윤나는 흑암)을 입힌 입체 모델.
모양은 셋 다 같고 금속만 다르다(10-24 사용자 "금 · 은 · 동 값만 다르게").
블록(TrophyBlock — 놓는 사람을 보고 선다)이라 블록 모델 · 방향별 블록 상태 · 아이템 정의 · 부수면 그대로 나오는 전리품 표까지.
python tools/trophy/make.py  →  assets/log_servermod/{models/block,blockstates,items}/trophy_*.json · data/.../loot_table/blocks/"""
import json, os

RES = os.path.join(os.path.dirname(__file__), '..', '..', 'src', 'main', 'resources')
ROOT = os.path.join(RES, 'assets', 'log_servermod')
DATA = os.path.join(RES, 'data', 'log_servermod')
METALS = {'gold': 'minecraft:block/gold_block', 'silver': 'minecraft:block/iron_block', 'bronze': 'minecraft:block/copper_block'}
BASE = 'minecraft:block/polished_blackstone'

# (from, to, 그림) — 0~16 이 블록 한 칸
PARTS = [
    ([3, 0, 3], [13, 3, 13], 'base'),          # 받침
    ([4, 3, 4], [12, 3.5, 12], 'metal'),       # 받침 위 금속 판
    ([7, 3.5, 7], [9, 7, 9], 'metal'),         # 기둥
    ([6.5, 5, 6.5], [9.5, 6, 9.5], 'metal'),   # 기둥 마디
    ([6, 7, 6], [10, 8, 10], 'metal'),         # 잔 받침
    ([5, 8, 5], [11, 13, 6], 'metal'),         # 잔 벽 — 북
    ([5, 8, 10], [11, 13, 11], 'metal'),       # 남
    ([5, 8, 6], [6, 13, 10], 'metal'),         # 서
    ([10, 8, 6], [11, 13, 10], 'metal'),       # 동
    ([6, 8, 6], [10, 9, 10], 'metal'),         # 잔 바닥
    ([3, 11.5, 7.5], [5, 12.5, 8.5], 'metal'), # 서쪽 손잡이 — 위
    ([3, 9, 7.5], [4, 11.5, 8.5], 'metal'),    #   세로
    ([4, 9, 7.5], [5, 10, 8.5], 'metal'),      #   아래
    ([11, 11.5, 7.5], [13, 12.5, 8.5], 'metal'),  # 동쪽 손잡이
    ([12, 9, 7.5], [13, 11.5, 8.5], 'metal'),
    ([11, 9, 7.5], [12, 10, 8.5], 'metal'),
]
FACES = ['north', 'south', 'east', 'west', 'up', 'down']


def uv(face, a, b):
    x0, y0, z0 = a
    x1, y1, z1 = b
    if face in ('north', 'south'):
        return [x0, 16 - y1, x1, 16 - y0]
    if face in ('east', 'west'):
        return [z0, 16 - y1, z1, 16 - y0]
    return [x0, z0, x1, z1]


def model(metal):
    elements = []
    for a, b, tex in PARTS:
        elements.append({'from': a, 'to': b,
                         'faces': {f: {'uv': uv(f, a, b), 'texture': '#' + tex} for f in FACES}})
    return {
        'parent': 'minecraft:block/block',
        'textures': {'metal': METALS[metal], 'base': BASE, 'particle': METALS[metal]},
        'elements': elements,
    }


def write(path, data):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, 'w', encoding='utf-8', newline='\n') as f:
        json.dump(data, f, indent=2)
        f.write('\n')


if __name__ == '__main__':
    for metal in METALS:
        name = 'trophy_' + metal
        model_id = 'log_servermod:block/' + name
        write(os.path.join(ROOT, 'models', 'block', name + '.json'), model(metal))
        # 모델은 북쪽을 보고 서 있다(손잡이가 동서) — 놓는 사람 쪽(FACING)으로 돌린다
        write(os.path.join(ROOT, 'blockstates', name + '.json'), {'variants': {
            f'facing={face}': ({'model': model_id, 'y': y} if y else {'model': model_id})
            for face, y in (('north', 0), ('east', 90), ('south', 180), ('west', 270))}})
        write(os.path.join(ROOT, 'items', name + '.json'), {'model': {'type': 'minecraft:model', 'model': model_id}})
        write(os.path.join(DATA, 'loot_table', 'blocks', name + '.json'), {
            'type': 'minecraft:block',
            'pools': [{'rolls': 1, 'entries': [{'type': 'minecraft:item', 'name': 'log_servermod:' + name}],
                       'conditions': [{'condition': 'minecraft:survives_explosion'}]}]})
        old = os.path.join(ROOT, 'models', 'item', name + '.json')
        if os.path.exists(old):
            os.remove(old)
    print('ok')
