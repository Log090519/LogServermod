"""일기장 그림(사용자 수정본, 10-29)에서 바깥 어두운 바탕을 지우고 종이만 잘라 낸다.

바깥 테두리에서부터 바탕색과 비슷한 픽셀만 따라가며 지운다(flood fill) — 종이 안의 짙은 얼룩 · 글자는 건드리지 않는다.
    python tools/story/diary_texture.py 입력.png 출력.png
"""
import sys
from collections import deque

from PIL import Image

TOLERANCE = 40


def main(src, dst):
    image = Image.open(src).convert("RGBA")
    w, h = image.size
    px = image.load()
    bg = px[2, 2][:3]

    def near(c):
        return sum(abs(c[i] - bg[i]) for i in range(3)) <= TOLERANCE

    seen = bytearray(w * h)
    queue = deque()
    for x in range(w):
        queue.append((x, 0))
        queue.append((x, h - 1))
    for y in range(h):
        queue.append((0, y))
        queue.append((w - 1, y))

    while queue:
        x, y = queue.popleft()
        i = y * w + x
        if seen[i]:
            continue
        seen[i] = 1
        if not near(px[x, y][:3]):
            continue
        px[x, y] = (0, 0, 0, 0)
        if x > 0:
            queue.append((x - 1, y))
        if x < w - 1:
            queue.append((x + 1, y))
        if y > 0:
            queue.append((x, y - 1))
        if y < h - 1:
            queue.append((x, y + 1))

    box = image.getbbox()
    image.crop(box).save(dst)
    print("일기장", image.size, "→", box)


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2])
