# -*- coding: utf-8 -*-
"""장 파일의 채우기(fills)를 칸 지도로 쌓아 보고, 땅속 무대가 맞는지 본다(12-03, 클라우드엔 설산 땅이 없어서).

  python tools/story/fills_check.py 4

- 채우기가 닿지 않은 칸은 「모름」(원래 땅) — 발밑이면 괜찮다고 보고, 몸이 들어갈 칸이면 틀림으로 본다(땅속 무대 안에서만).
- 걷는 사람의 길은 0.25칸마다: 그 높이 둘레에 설 바닥이 있고 머리 위 두 칸이 비었나(StoryWalk.groundY 와 같은 규칙).
- 서는 자리(주민 · 장소 · 단계 자리 · 옮기기) · 소품 · 눈 · 문 · 무너지는 상자도 본다.
땅 위(2장 길 · 캠프)는 PC 땅에서만 볼 수 있어 건너뛴다 — y 가 땅속 무대 높이(UNDER_Y 아래)인 것만 본다.
"""
import json
import math
import os
import sys

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', '..')
NUM = int(sys.argv[1]) if len(sys.argv) > 1 else 4
d = json.load(open(os.path.join(ROOT, 'src', 'main', 'resources', 'log_servermod', 'story', 'chapter_%02d.json' % NUM), encoding='utf-8'))

world = {}
for f in d['fills']:
    a, b = f['from'], f['to']
    block = f['block'].split('[')[0]
    for x in range(min(a[0], b[0]), max(a[0], b[0]) + 1):
        for y in range(min(a[1], b[1]), max(a[1], b[1]) + 1):
            for z in range(min(a[2], b[2]), max(a[2], b[2]) + 1):
                world[(x, y, z)] = block

# 살펴보면 바뀌는 칸(becomes) — 걷는 길은 바뀐 뒤(열린 문)로 본다
for s in d['steps']:
    for spot in s['objective'].get('spots') or []:
        if spot.get('becomes'):
            for c in [spot['pos']] + spot.get('also', []):
                world[tuple(c)] = spot['becomes'].split('[')[0]

PASSABLE = {'air', 'light', 'snow', 'lantern', 'iron_chain'}
props = {tuple(p['pos']): p['block'].split('[')[0] for p in d.get('props', [])}


def block(x, y, z):
    if (x, y, z) in props:
        return props[(x, y, z)]
    return world.get((x, y, z), '?')


def solid(x, y, z):
    b = block(x, y, z)
    return b not in PASSABLE and b != 'air'


def body_clear(x, y, z):
    return all(block(x, y + h, z) in PASSABLE for h in (0, 1))


UNDER_Y = 158  # 땅속 무대만(동굴 방 바닥 159 위는 2장에서 확인한 자리)
errors = []


def standable(p, what):
    x, y, z = math.floor(p[0]), math.floor(p[1]), math.floor(p[2])
    if not body_clear(x, y, z):
        errors.append('%s 몸 칸이 막힘 %s (%s, %s)' % (what, p, block(x, y, z), block(x, y + 1, z)))
    elif not solid(x, y - 1, z) and block(x, y - 1, z) != '?':
        errors.append('%s 발밑이 빔 %s (%s)' % (what, p, block(x, y - 1, z)))


def ground(x, z, ref):
    """StoryWalk.groundY — ref 둘레(위 2 ~ 아래 4)의 설 수 있는 가장 높은 바닥 위."""
    bx, bz, base = math.floor(x), math.floor(z), math.floor(ref)
    for y in range(base + 2, base - 5, -1):
        if solid(bx, y, bz) or (block(bx, y, bz) == '?' and y < base - 1):
            if body_clear(bx, y + 1, bz):
                return y + 1
    return None


def under(p):
    return p[1] < UNDER_Y or (p[0] <= -1664 and p[1] < 165)


for n in d['npcs']:
    if under(n['pos']):
        standable(n['pos'], '주민 ' + n['id'])
    w = n.get('walk')
    if not w:
        continue
    pts = w['path']
    for a, b in zip(pts, pts[1:]):
        if not (under(a) or under(b)):
            continue
        dist = math.dist((a[0], a[2]), (b[0], b[2]))
        steps = max(1, int(dist / 0.25))
        for i in range(steps + 1):
            t = i / steps
            x = a[0] + (b[0] - a[0]) * t
            y = a[1] + (b[1] - a[1]) * t
            z = a[2] + (b[2] - a[2]) * t
            g = ground(x, z, y)
            if g is None or abs(g - y) > 1.5:
                errors.append('길 %s: (%.1f, %.1f, %.1f) 바닥 %s' % (n['id'], x, y, z, g))
                break
areas = {s['eye']['area'] for s in d['steps'] if s.get('eye')}
for p in d['places']:
    if under(p['pos']) and p['id'] not in areas:
        standable(p['pos'], '장소 ' + p['id'])
for i, s in enumerate(d['steps']):
    for key in ('spot', 'warp'):
        if s.get(key) and under(s[key]['pos']):
            standable(s[key]['pos'], '%d단계 %s' % (i, key))
    eye = s.get('eye')
    if eye:
        standable(eye['reset']['pos'], '%d단계 눈 되돌림' % i)
        for c in eye['closed']:
            x, y, z = c['pos']
            if world.get((x, y, z)) != c['block']:
                errors.append('눈 감긴 칸이 채우기와 다름 %s' % c['pos'])
            if block(x, y, z + 1) != 'air':
                errors.append('눈 칸 앞(남쪽)이 굴이 아님 %s' % c['pos'])
    col = s.get('collapse')
    if col:
        standable(col['safe']['pos'], '%d단계 무너짐 피할 자리' % i)
    sp = s.get('spawn')
    if sp and sp.get('cave'):
        standable(sp['pos'], '%d단계 싸움 자리' % i)
    goal = s['objective']
    for spot in goal.get('spots') or []:
        for c in [spot['pos']] + spot.get('also', []):
            if spot.get('becomes'):
                continue
            if world.get(tuple(c)) is None and tuple(c) not in props:
                errors.append('%d단계 살펴볼 칸이 비어 있음 %s' % (i, c))
    if goal.get('pos') and under(goal['pos']) and block(*goal['pos']) in ('air', '?'):
        errors.append('%d단계 살펴볼 칸이 빔 %s' % (i, goal['pos']))
for p in d['props']:
    x, y, z = p['pos']
    if not under(p['pos']):
        continue
    base = world.get((x, y, z), '?')
    kind = p['block'].split('[')[0]
    if kind in ('chiseled_stone_bricks',):
        continue  # 벽에 박는 것
    if base not in ('air',):
        errors.append('소품이 빈칸이 아닌 데 %s %s (%s)' % (p['pos'], p['block'], base))

print('칸 %d · 틀림 %d' % (len(world), len(errors)))
for e in errors[:60]:
    print(' -', e)
sys.exit(1 if errors else 0)
