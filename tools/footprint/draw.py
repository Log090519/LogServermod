"""
시즌패스 발도장 그림 — 바닥에 납작하게 붙는 발자국 파티클(16x16, 앞이 위, 오른발 기준).

10-11 사용자: "시즌패스 발자국이 돈 주고 쓰기 너무하다 싶을 정도로 퀄리티가 개판" — 먼지 알갱이 6~8개로 모양을
흉내 내던 것을 진짜 발자국 그림으로 바꿨다. 왼발은 게임에서 좌우를 뒤집어 그린다(client/FootprintParticle).

    python tools/footprint/draw.py          → textures/particle/footprint_<id>.png + 같은 그림의 GUI 칸 + 미리보기
"""
import math
import pathlib

from PIL import Image

ROOT = pathlib.Path(__file__).resolve().parents[2]
PARTICLE = ROOT / 'src/main/resources/assets/log_servermod/textures/particle'
SPRITE = ROOT / 'src/main/resources/assets/log_servermod/textures/gui/sprites/footprint'
HERE = pathlib.Path(__file__).resolve().parent
N = 16


def rgba(hex_color, alpha=255):
    h = hex_color.lstrip('#')
    return int(h[0:2], 16), int(h[2:4], 16), int(h[4:6], 16), alpha


def ellipse(cx, cy, rx, ry, angle=0.0):
    """칸 가운데가 (회전한) 타원 안에 드는 칸들."""
    c, s = math.cos(math.radians(angle)), math.sin(math.radians(angle))
    cells = set()
    for y in range(N):
        for x in range(N):
            dx, dy = x + 0.5 - cx, y + 0.5 - cy
            u, v = dx * c + dy * s, -dx * s + dy * c
            if (u / rx) ** 2 + (v / ry) ** 2 <= 1.0:
                cells.add((x, y))
    return cells


def rect(x0, y0, x1, y1):
    return {(x, y) for x in range(x0, x1 + 1) for y in range(y0, y1 + 1)}


def edge(cells):
    """모양 가장자리(상하좌우로 바깥과 닿는 칸)."""
    return {(x, y) for (x, y) in cells
            if any((x + dx, y + dy) not in cells for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)))}


class Canvas:

    def __init__(self):
        self.px = {}

    def put(self, cells, color):
        for cell in cells:
            if 0 <= cell[0] < N and 0 <= cell[1] < N:
                self.px[cell] = color

    def shape(self, cells, outline, fill, light=None, light_cells=None):
        """테두리 · 속 · (왼쪽 위로 빛 받는) 밝은 칸."""
        self.put(cells, fill)
        if light is not None:
            inner = cells - edge(cells)
            lit = light_cells if light_cells is not None else {
                (x, y) for (x, y) in inner if (x - 1, y) not in inner or (x, y - 1) not in inner}
            self.put(lit & inner, light)
        self.put(edge(cells), outline)

    def image(self):
        img = Image.new('RGBA', (N, N), (0, 0, 0, 0))
        for (x, y), color in self.px.items():
            img.putpixel((x, y), color)
        return img


# =========================
# 눈 장화 자국 — 두툼한 겨울 장화 밑창: 둥근 앞코 · 잘록한 허리 · 따로 찍힌 굽. 밑창 돌기는 앞을 향한 갈매기 무늬
# =========================

BOOT = [
    "................",
    "......oooo......",
    ".....offffo.....",
    "....offllffo....",
    "....oflfflfo....",
    "....olfffflo....",
    "....offllffo....",
    "....oflfflfo....",
    ".....olfflo.....",
    "......oooo......",
    "................",
    ".....oooooo.....",
    ".....ofllfo.....",
    ".....olfflo.....",
    "......oooo......",
    "................",
]


def grid(rows, palette):
    c = Canvas()
    for y, row in enumerate(rows):
        assert len(row) == N, (y, row)
        for x, ch in enumerate(row):
            if ch != '.':
                c.put({(x, y)}, palette[ch])
    return c.image()


def snow_boot():
    return grid(BOOT, {'o': rgba('#6F8CA8'), 'f': rgba('#BBD3E6'), 'l': rgba('#F4FAFF')})


# =========================
# 북극여우 발바닥 — 분홍 젤리: 아래가 오목한 큰 발바닥 + 발가락 넷(가운데 둘이 앞), 발가락마다 작은 발톱
# =========================

FOX = [
    "................",
    ".....c....c.....",
    "....oo....oo....",
    "...olfo..oflo...",
    "...offo..offo...",
    "...offo..offo...",
    ".c..oo....oo..c.",
    ".oo..........oo.",
    "olfo........oflo",
    "offo........offo",
    "offo..oooo..offo",
    ".oo..offffo..oo.",
    "....ollffffo....",
    "....offffffo....",
    "....offooffo....",
    ".....oo..oo.....",
]


def fox_paw():
    return grid(FOX, {'o': rgba('#B9506F'), 'f': rgba('#F59BB5'), 'l': rgba('#FFD6E3'), 'c': rgba('#7E6A74')})


# =========================
# 펭귄 발 — 주황 물갈퀴: 발가락 셋이 앞으로 벌어지고 그 사이에 얇은 막, 끝에 검은 발톱
# =========================

def penguin():
    c = Canvas()
    outline, fill, web, claw = rgba('#B0531A'), rgba('#F28C28'), rgba('#F8B866'), rgba('#3E302A')

    heel = ellipse(8.0, 12.6, 2.6, 2.4)
    mid = ellipse(8.0, 6.6, 1.6, 5.4)
    left = ellipse(4.9, 7.6, 1.5, 4.9, -27)
    right = ellipse(11.1, 7.6, 1.5, 4.9, 27)
    # 막 — 발가락 사이를 앞이 오목하게 잇는다
    webbing = set()
    for (x, y) in rect(3, 5, 12, 12):
        dx = x + 0.5 - 8.0
        front = 6.2 + abs(dx) * 0.28 + (0.9 if abs(dx) < 2.5 else 0)
        if y + 0.5 >= front and abs(dx) <= 2.4 + (12.5 - (y + 0.5)) * 0.42:
            webbing.add((x, y))
    foot = heel | mid | left | right | webbing
    c.put(foot, web)
    for toe in (heel, mid, left, right):
        inner = toe - edge(toe)
        c.put(inner, fill)
    c.put(edge(foot), outline)
    c.put({(8, 1), (3, 3), (12, 3)}, claw)
    return c.image()


# =========================
# 순록 발굽 — 둘로 갈라진 굽(안쪽이 곧고 바깥이 둥근 반달 둘, 앞이 뾰족하게 모임) + 뒤쪽 작은 며느리발톱 둘.
# 왼쪽 반을 그리고 오른쪽은 거울로
# =========================

REINDEER = [
    "................",
    "......o..o......",
    ".....oo..oo.....",
    "....ofo..ofo....",
    "...olfo..oflo...",
    "..olffo..offlo..",
    "..olffo..offlo..",
    ".olfffo..offflo.",
    ".offffo..offffo.",
    ".offffo..offffo.",
    ".offffo..offffo.",
    "..offfo..offfo..",
    "...ooo....ooo...",
    "................",
    "..dd........dd..",
    "..dd........dd..",
]


def reindeer():
    return grid(REINDEER, {'o': rgba('#4A2A14'), 'f': rgba('#8C5A30'), 'l': rgba('#C08A58'), 'd': rgba('#6E4628')})


PRINTS = {
    'snow_boot': snow_boot,
    'fox_paw': fox_paw,
    'penguin': penguin,
    'reindeer': reindeer,
}


def preview(images):
    """바닥 넷(잔디 · 돌 · 눈 · 모래) 위에 16배로 — 눈으로 확인용."""
    grounds = [rgba('#5E9D34'), rgba('#7D7D7D'), rgba('#F2F7F9'), rgba('#DBCB8F')]
    scale = 12
    sheet = Image.new('RGBA', (len(images) * (N * scale + 8) + 8, len(grounds) * (N * scale + 8) + 8), rgba('#202020'))
    for gi, ground in enumerate(grounds):
        for pi, img in enumerate(images):
            tile = Image.new('RGBA', (N, N), ground)
            tile.alpha_composite(img)
            sheet.paste(tile.resize((N * scale, N * scale), Image.NEAREST),
                        (8 + pi * (N * scale + 8), 8 + gi * (N * scale + 8)))
    return sheet


def main():
    PARTICLE.mkdir(parents=True, exist_ok=True)
    SPRITE.mkdir(parents=True, exist_ok=True)
    images = []
    for name, draw in PRINTS.items():
        img = draw()
        img.save(PARTICLE / f'footprint_{name}.png')
        img.save(SPRITE / f'{name}.png')
        images.append(img)
    preview(images).save(HERE / 'preview.png')
    print('ok', [p.name for p in sorted(PARTICLE.glob('footprint_*.png'))])


if __name__ == '__main__':
    main()
