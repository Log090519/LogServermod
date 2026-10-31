"""
끝 화면 로고 자리의 잔디 블록 — 게임 안 잔디 블록 그림(26.2 클라이언트의 grass_block_top · side · side_overlay)을
인벤토리에 보이는 모습(위에서 30도, 45도 돌림)으로 조립한다. 공식 로고 · 아이콘 대신(11-01 사용자). 뒤는 투명.
결과: assets/grass_block.png
게임 그림은 git 에 안 올린다 — 먼저 꺼내기:
  unzip -o -j ~/.gradle/caches/fabric-loom/26.2/minecraft-client.jar "assets/minecraft/textures/block/grass_block_*.png" -d build/tex
"""

import math
import pathlib

from PIL import Image

HERE = pathlib.Path(__file__).resolve().parent
TEX = HERE / "tex"
OUT = HERE.parent / "assets" / "grass_block.png"

GRASS = (0x91, 0xBD, 0x59)  # 기본 풀색(평원) — 게임의 인벤토리 잔디 블록 색
W = 600                     # 그림 너비(픽셀)
UP = 32                     # 16칸 그림을 이만큼 키워서 붙인다(이웃 칸 그대로 — 픽셀이 또렷하게)


def tint(im, color):
    px = im.load()
    out = Image.new("RGBA", im.size)
    q = out.load()
    for y in range(im.size[1]):
        for x in range(im.size[0]):
            r, g, b, a = px[x, y]
            q[x, y] = (r * color[0] // 255, g * color[1] // 255, b * color[2] // 255, a)
    return out


def shade(im, k):
    px = im.load()
    out = im.copy()
    q = out.load()
    for y in range(im.size[1]):
        for x in range(im.size[0]):
            r, g, b, a = px[x, y]
            q[x, y] = (int(r * k), int(g * k), int(b * k), a)
    return out


def face(tex, origin, u, v, size):
    """tex(정사각형)를 origin + s*u + t*v 평행사변형에 붙인다."""
    t = tex.resize((16 * UP, 16 * UP), Image.NEAREST)
    n = t.size[0]
    # 출력 (X, Y) → (s, t) 역행렬
    det = u[0] * v[1] - u[1] * v[0]
    ia, ib = v[1] / det, -v[0] / det
    ic, id_ = -u[1] / det, u[0] / det
    ox, oy = origin
    coeffs = (n * ia, n * ib, -n * (ia * ox + ib * oy),
              n * ic, n * id_, -n * (ic * ox + id_ * oy))
    layer = t.transform(size, Image.AFFINE, coeffs, resample=Image.NEAREST, fillcolor=(0, 0, 0, 0))
    # 평행사변형 밖은 지운다
    mask = Image.new("L", size, 0)
    from PIL import ImageDraw
    p = [origin, (ox + u[0], oy + u[1]), (ox + u[0] + v[0], oy + u[1] + v[1]), (ox + v[0], oy + v[1])]
    ImageDraw.Draw(mask).polygon(p, fill=255)
    layer.putalpha(Image.composite(layer.getchannel("A"), Image.new("L", size, 0), mask))
    return layer


def main():
    top = tint(Image.open(TEX / "grass_block_top.png").convert("RGBA"), GRASS)
    side = Image.open(TEX / "grass_block_side.png").convert("RGBA")
    overlay = tint(Image.open(TEX / "grass_block_side_overlay.png").convert("RGBA"), GRASS)
    side = Image.alpha_composite(side, overlay)

    h = W / 2                      # 윗면 마름모 높이
    vlen = W * math.cos(math.radians(30)) / math.sqrt(2)  # 세로 모서리
    size = (W, int(math.ceil(h + vlen)) + 2)
    left = (0.0, h / 2)
    front = (W / 2, h)

    img = Image.new("RGBA", size, (0, 0, 0, 0))
    img = Image.alpha_composite(img, face(shade(side, 0.82), left, (W / 2, h / 2), (0, vlen), size))
    img = Image.alpha_composite(img, face(shade(side, 0.62), front, (W / 2, -h / 2), (0, vlen), size))
    img = Image.alpha_composite(img, face(top, left, (W / 2, -h / 2), (W / 2, h / 2), size))
    img = img.crop(img.getbbox())
    OUT.parent.mkdir(parents=True, exist_ok=True)
    img.save(OUT)
    print("grass_block.png", img.size)


if __name__ == "__main__":
    main()
