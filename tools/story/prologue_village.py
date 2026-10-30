"""프롤로그 마을(수변02 를 옮겨 심은 원본 prologue) — 별지기 박사의 집 꾸미기(10-30).

박사의 집 = 마을 동쪽 섬의 도서관(독서대 둘 · 책장 벽, 벽 x -451 · -445, z -967..-953, 바닥 y 63, 지붕 마루 x -448 y 71).
- 지도 탁자: 동쪽 책장 사이 빈칸 — "지도를 과학자의 탁자 위에 펼치기" 조사 자리
- 양조기 · 창고 항아리(깨면 등불 기름 — 장 파일 breaks) · 동쪽 물가 모닥불(켈프 말리기, 바로 옆 물에 켈프)
- 지붕 망원경: 마루 위 울타리 기둥 + 기울인 구리 통(block_display)

    python tools/story/prologue_village.py > build/prologue_village.txt
    bash tools/story/console.sh build/prologue_village.txt
"""

DIM = 'log_servermod:prologue'

MAP_TABLE = (-446, 64, -960)
BREWING = (-450, 64, -966)
POTS = [(-450, 64, -954), (-449, 64, -954), (-448, 64, -954), (-450, 64, -955)]
CAMPFIRE = (-443, 63, -962)
TELESCOPE = (-448, 72, -956)  # 마루(y 71) 위 기둥


def run(cmd):
    print(f'execute in {DIM} run {cmd}')


def setblock(p, block):
    run(f'setblock {p[0]} {p[1]} {p[2]} {block}')


print('원정 땅 prologue')
print(f'execute in {DIM} run forceload add -470 -980 -430 -940')
print('#sleep 12')

setblock(MAP_TABLE, 'minecraft:cartography_table')
setblock(BREWING, 'minecraft:brewing_stand')
for pot in POTS:
    setblock(pot, 'minecraft:decorated_pot[facing=north]')
setblock(CAMPFIRE, 'minecraft:campfire[lit=true,facing=west]')

# 망원경 — 통은 북쪽 하늘로 40도(x 축으로 -140도). 블록은 모서리(0,0,0)에서 늘어나서, 돌린 뒤 통 가운데가 기둥 위에 오게 옮긴다 · 렌즈 테는 통 끝에
setblock(TELESCOPE, 'minecraft:spruce_fence')
x, y, z = TELESCOPE
run(f'summon minecraft:block_display {x + 0.5} {y + 1} {z + 0.5} '
    '{block_state:{Name:"minecraft:waxed_copper_block"},'
    'transformation:{left_rotation:[-0.9397f,0f,0f,0.3420f],right_rotation:[0f,0f,0f,1f],'
    'translation:[-0.2f,-0.04f,0.895f],scale:[0.4f,0.4f,2.0f]}}')
run(f'summon minecraft:block_display {x + 0.5} {y + 1} {z + 0.5} '
    '{block_state:{Name:"minecraft:dark_oak_planks"},'
    'transformation:{left_rotation:[-0.9397f,0f,0f,0.3420f],right_rotation:[0f,0f,0f,1f],'
    'translation:[-0.25f,1.236f,-0.548f],scale:[0.5f,0.5f,0.15f]}}')

print(f'execute in {DIM} run forceload remove all')
print('#sleep 3')
print('원정 땅닫기 prologue')
