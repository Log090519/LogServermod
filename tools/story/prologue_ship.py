"""프롤로그 난파선 안 꾸미기(10-30) — 이름판 · 얼어붙은 선원 · 선장실 철문 · 화물칸 레버 문 · 덤 상자 · 공기 방울 · 빛.

prologue_ice.py 로 놓은 shipwreck/with_mast(모서리 SHIP, 9 × 21 × 28, 뱃머리가 z 작은 쪽) 위에 덧댄다.
좌표는 구조물 안 좌표(x 0..8 · y 0..20 · z 0..27)로 적고 월드 좌표로 바꿔 콘솔 명령을 만든다.

- 레버는 진짜 레버 블록이 아니다 — 물에 쓸려 나가서(판자로 막아 둬도 손보다 터지면 끝) 레버 모양 블록 표시 + 그 칸을 덮는
  상호작용 상자로 둔다. 당기면 StoryManager 가 표시를 젖힌다. 화물칸 문 앞뒤에 압력판을 두면 혼자서도 열리니 두지 말 것
- 선장실 · 화물칸은 문 말고 다른 구멍이 없게 막는다(선체 구멍 · 창) — 칸 채우기로 확인함
- 장 파일에 쓸 좌표는 맨 아래 주석으로 찍는다

    python tools/story/prologue_ship.py > build/prologue_ship.txt
    bash tools/story/console.sh build/prologue_ship.txt
"""

DIM = 'log_servermod:prologue'
SHIP = (-48, 46, -100)


def w(x, y, z):
    return SHIP[0] + x, SHIP[1] + y, SHIP[2] + z


def run(cmd):
    print(f'execute in {DIM} run {cmd}')


def setblock(local, block):
    x, y, z = w(*local)
    run(f'setblock {x} {y} {z} {block}')


# 장 파일에 쓸 자리(구조물 안 좌표)
NAMEPLATE = (4, 5, 2)
SAILOR = (5, 2, 13)
CABIN_DOOR = (4, 4, 19)
CABIN_CHEST = (6, 4, 24)
LEVER_A = (3, 3, 15)
LEVER_B = (5, 3, 9)
CARGO_DOOR = (3, 2, 16)
CARGO_CHEST = (5, 2, 18)

print('원정 땅 prologue')
lo, hi = w(-10, 0, -10), w(18, 0, 37)
print(f'execute in {DIM} run forceload add {lo[0]} {lo[2]} {hi[0]} {hi[2]}')
print('#sleep 12')

# ---- 선장실: 철문 · 막기
setblock((4, 3, 19), 'minecraft:spruce_planks')  # 문 밑(원래 계단)
setblock(CABIN_DOOR, 'minecraft:iron_door[facing=south,half=lower,hinge=left]')
setblock((4, 5, 19), 'minecraft:iron_door[facing=south,half=upper,hinge=left]')
setblock((1, 6, 22), 'minecraft:dark_oak_fence[north=true,south=true,waterlogged=true]')
setblock((7, 6, 22), 'minecraft:dark_oak_fence[north=true,south=true,waterlogged=true]')
setblock((4, 6, 26), 'minecraft:dark_oak_fence[east=true,west=true,waterlogged=true]')

# ---- 화물칸: 철문(레버 두 개) · 선체 구멍 막기. 원래 나무문은 위 · 아래를 먼저 지운다 — 남은 반쪽이 새 문을 나무문으로 되돌린다(10-30)
setblock((3, 3, 16), 'minecraft:water')
setblock(CARGO_DOOR, 'minecraft:water')
setblock(CARGO_DOOR, 'minecraft:iron_door[facing=south,half=lower,hinge=right]')
setblock((3, 3, 16), 'minecraft:iron_door[facing=south,half=upper,hinge=right]')
setblock((2, 3, 18), 'minecraft:dark_oak_planks')
setblock((6, 3, 18), 'minecraft:dark_oak_planks')

# ---- 물속 레버 둘(앞 선창 양 끝 천장) — 레버 모양 표시 + 누르는 상자(10-30)
def water_lever(local, facing):
    x, y, z = w(*local)
    # 정수 좌표는 summon 이 x · z 를 칸 가운데(+0.5)로 옮긴다 — 표시는 칸 모서리에 서야 칸에 딱 맞으니 소수로 적는다
    run(f'summon minecraft:block_display {x:.1f} {y} {z:.1f} '
        f'{{block_state:{{Name:"minecraft:lever",Properties:{{face:"ceiling",facing:"{facing}",powered:"false"}}}},'
        'Tags:["log_servermod_prop"]}')
    run(f'summon minecraft:interaction {x + 0.5} {y} {z + 0.5} {{width:1.0f,height:1.0f,response:1b,Tags:["log_servermod_prop"]}}')


water_lever(LEVER_A, 'north')
water_lever(LEVER_B, 'south')

# ---- 공기 방울(영혼 모래 → 위로 방울 기둥, 안에 있으면 숨이 안 준다)
setblock((4, 1, 14), 'minecraft:soul_sand')   # 앞 선창 → 갑판 구멍으로 얼음 밑까지
setblock((4, 1, 17), 'minecraft:soul_sand')   # 화물칸
setblock((3, 3, 22), 'minecraft:soul_sand')   # 선장실
setblock((8, 5, 12), 'minecraft:soul_sand')   # 얼음 구멍 모서리 — 타고 올라가면 수면

# ---- 빛(바다 피클 — 물속에서만 빛남)
for cell in [(5, 4, 21), (3, 2, 10), (4, 2, 18), (3, 2, 14)]:
    setblock(cell, 'minecraft:sea_pickle[pickles=3,waterlogged=true]')

# ---- 이름판 · 날짜 센 흔적. 뱃머리 앞 바닥이 이름판 한 칸 앞까지 솟아 있어서(10-30 사진) 앞을 조금 파낸다
lo, hi = w(2, 3, -5), w(6, 7, 1)
for ground in ('andesite', 'gravel', 'stone'):
    run(f'fill {lo[0]} {lo[1]} {lo[2]} {hi[0]} {hi[1]} {hi[2]} minecraft:water replace minecraft:{ground}')
setblock(NAMEPLATE, 'minecraft:dark_oak_wall_sign[facing=north,waterlogged=true]'
         '{is_waxed:1b,front_text:{has_glowing_text:1b,color:"light_gray",messages:["","북 · · · · 호","",""]}}')
setblock((3, 3, 18), 'minecraft:dark_oak_wall_sign[facing=east,waterlogged=true]'
         '{is_waxed:1b,front_text:{messages:["||||| |||||","||||| |||||","||||| ||",""]}}')

# ---- 얼어붙은 선원(갑옷 거치대) — 서리 낀 가죽옷 · 해골
x, y, z = w(*SAILOR)
frost = 'components:{"minecraft:dyed_color":11063758}'
run(f'summon minecraft:armor_stand {x + 0.5} {y} {z + 0.5} '
    '{Rotation:[90f,0f],NoGravity:1b,Invulnerable:1b,ShowArms:1b,NoBasePlate:1b,DisabledSlots:4144959,'
    'Tags:["log_servermod_prop"],'
    'Pose:{Head:[28f,0f,0f],Body:[6f,0f,0f],RightArm:[-12f,0f,8f],LeftArm:[-30f,0f,-10f],RightLeg:[0f,0f,2f],LeftLeg:[0f,0f,-2f]},'
    'equipment:{head:{id:"minecraft:skeleton_skull"},'
    f'chest:{{id:"minecraft:leather_chestplate",{frost}}},'
    f'legs:{{id:"minecraft:leather_leggings",{frost}}},'
    f'feet:{{id:"minecraft:leather_boots",{frost}}}}}}}')

print(f'execute in {DIM} run forceload remove all')
print('#sleep 3')
print('원정 땅닫기 prologue')

for name, cell in [('NAMEPLATE', NAMEPLATE), ('SAILOR', SAILOR), ('CABIN_DOOR', CABIN_DOOR), ('CABIN_CHEST', CABIN_CHEST),
                   ('LEVER_A', LEVER_A), ('LEVER_B', LEVER_B), ('CARGO_DOOR', CARGO_DOOR), ('CARGO_CHEST', CARGO_CHEST)]:
    print(f'# {name} {list(w(*cell))}')
