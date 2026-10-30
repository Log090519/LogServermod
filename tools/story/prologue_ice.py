"""프롤로그 얼음 바다(10-30, 후보 04 · 시드 -5060964718283592921) — 난파선 놓기 · 배 둘레를 들쭉날쭉하게 얼리기 · 얼음 구멍.

콘솔 명령 목록을 만든다(tools/story/console.sh 로 개발 서버에 넣는다). 네모로 얼리면 하늘에서 곧은 선이 보여서(10-30),
배 가운데에서 반지름이 각도마다 출렁이는 덩어리 안의 물(y 62)만 얼린다 — 줄마다 fill 하나.

    python tools/story/prologue_ice.py > build/prologue_ice.txt
"""
import math
import random

DIM = 'log_servermod:prologue'
SHIP = (-48, 46, -100)            # shipwreck/with_mast 모서리(9 × 21 × 28)
MAST = (SHIP[0] + 4, SHIP[2] + 11)  # 큰 돛대 (-44, -89), 끝 y 66
CENTER = (-44, -86)
HOLE = (-42, -90, -40, -88)        # 큰 돛대 동쪽 3×3

random.seed(30)
p1, p2, p3 = (random.uniform(0, 6.28) for _ in range(3))


def radius(theta):
    return 46 + 11 * math.sin(3 * theta + p1) + 7 * math.sin(5 * theta + p2) + 4 * math.sin(9 * theta + p3)


def run(cmd):
    print(f'execute in {DIM} run {cmd}')


print('원정 땅 prologue')
print(f'execute in {DIM} run forceload add {CENTER[0] - 80} {CENTER[1] - 80} {CENTER[0] + 79} {CENTER[1] + 79}')
print('#sleep 15')
run(f'place template minecraft:shipwreck/with_mast {SHIP[0]} {SHIP[1]} {SHIP[2]}')
run(f'fill {SHIP[0]} {SHIP[1]} {SHIP[2]} {SHIP[0] + 8} {SHIP[1] + 20} {SHIP[2] + 27} minecraft:water replace minecraft:structure_block')
for z in range(CENTER[1] - 75, CENTER[1] + 76):
    xs = [x for x in range(CENTER[0] - 75, CENTER[0] + 76)
          if math.hypot(x - CENTER[0], z - CENTER[1]) <= radius(math.atan2(z - CENTER[1], x - CENTER[0]))]
    if xs:
        run(f'fill {min(xs)} 62 {z} {max(xs)} 62 {z} minecraft:ice replace minecraft:water')
run(f'fill {HOLE[0]} 62 {HOLE[1]} {HOLE[2]} 62 {HOLE[3]} minecraft:water replace minecraft:ice')
print(f'execute in {DIM} run forceload remove all')
print('#sleep 3')
print('원정 땅닫기 prologue')
