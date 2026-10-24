"""낚싯대를 던졌을 때 찌가 떨어지는 칸(바닐라 FishingHook 생성자 · tick 흉내, 무작위 ±0.01 은 무시) → openwater.py 결과로 판정."""
import sys, math, pickle, collections
sys.path.insert(0, sys.argv[2])
import world3d
res, surface = pickle.load(open(sys.argv[3], 'rb'))
B = world3d.load(sys.argv[1], -250, -180, 58, 80, 180, 232)
def solid(x, y, z):
    n, pr = B.get((math.floor(x), math.floor(y), math.floor(z)), ('air', {}))
    if n in ('air', 'cave_air', 'water', 'seagrass', 'tall_seagrass', 'kelp', 'kelp_plant', 'short_grass', 'tall_grass', 'lily_pad'):
        return False
    return True
def water(x, y, z):
    n, pr = B.get((math.floor(x), math.floor(y), math.floor(z)), ('air', {}))
    return n in ('water', 'seagrass', 'tall_seagrass', 'kelp', 'kelp_plant') or pr.get('waterlogged') == 'true'
def cast(px, feet, pz, yaw, pitch):
    sy = math.sin(-yaw * math.pi / 180 - math.pi); cy = math.cos(-yaw * math.pi / 180 - math.pi)
    cx = -math.cos(-pitch * math.pi / 180); sx = math.sin(-pitch * math.pi / 180)
    x, y, z = px - sy * 0.3, feet + 1.62, pz - cy * 0.3
    mv = (-sy, max(-5, min(5, -(sx / cx))), -cy)
    m = 0.6 / math.sqrt(sum(c * c for c in mv)) + 0.5
    vx, vy, vz = mv[0] * m, mv[1] * m, mv[2] * m
    for _ in range(300):
        if water(x, y, z):
            vx, vy, vz = vx * 0.3, vy * 0.2, vz * 0.3
            for _ in range(60):
                vx *= 0.9; vz *= 0.9
                nx, nz = x + vx, z + vz
                if solid(nx, y, nz):
                    break
                x, z = nx, nz
                vx *= 0.92; vz *= 0.92
            cell = (math.floor(x), math.floor(z))
            if cell not in res:
                return 'edge', cell
            return ('open' if res[cell][0] else 'no'), cell
        vy -= 0.03
        nx, ny, nz = x + vx, y + vy, z + vz
        if solid(nx, ny, nz) or solid(nx, ny - 0.5, nz) and B.get((math.floor(nx), math.floor(ny - 0.5), math.floor(nz)), ('', {}))[0].endswith('fence'):
            return 'block', (math.floor(nx), math.floor(nz))
        x, y, z = nx, ny, nz
        vx *= 0.92; vy *= 0.92; vz *= 0.92
        if y < 0:
            break
    return 'block', None

spots = {
    '발판(북쪽으로)': ([(-213.5, 204.4), (-212.5, 204.4), (-211.5, 204.4), (-212.5, 205.5)], 66, range(140, 225, 5)),
    '다리 가운데(북쪽으로)': ([(-214.5, 207.5), (-209.5, 207.5)], 66, range(140, 225, 5)),
    '다리 가운데(남쪽으로)': ([(-214.5, 210.5), (-212.5, 210.5), (-209.5, 210.5)], 66, list(range(-40, 45, 5))),
    '다리 끝 쪽(남쪽으로)': ([(-220.5, 210.5), (-203.5, 210.5)], 64, list(range(-40, 45, 5))),
}
pitches = list(range(-50, 45, 5))
dots = []
for name, (pos, feet, yaws) in spots.items():
    print('==', name)
    tot = collections.Counter()
    for pitch in pitches:
        c = collections.Counter()
        for (px, pz) in pos:
            for yaw in yaws:
                r, cell = cast(px, feet, pz, yaw, pitch)
                c[r] += 1; tot[r] += 1
                if name.startswith('발판') and -30 <= pitch <= 20 and r in ('open', 'no'):
                    dots.append((cell, r))
        n = sum(c.values())
        print('  고개 %+3d도: 트인 물 %3d%%  아님 %3d%%  물가 %3d%%  블록에 걸림 %3d%%' % (pitch, 100*c['open']//n, 100*c['no']//n, 100*c['edge']//n, 100*c['block']//n))
    n = sum(tot.values())
    print('  전체: 트인 물 %d%% 아님 %d%% 물가 %d%% 걸림 %d%%' % (100*tot['open']//n, 100*tot['no']//n, 100*tot['edge']//n, 100*tot['block']//n))
pickle.dump(dots, open(sys.argv[3] + '.dots', 'wb'))
