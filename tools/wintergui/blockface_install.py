"""작업대 창 9개(블록 면 D2)를 「Log Server 창 꾸미기」 팩에 넣는다 — PC 에서 인자 없이.

    python tools/wintergui/blockface_install.py

blockface.py --install D2 와 같은 그림을 만든다. 다른 점만:
- 바닐라 그림을 jar 를 풀어 둔 폴더 대신 Loom 캐시의 클라이언트 jar(draw.JAR)에서 바로 꺼낸다(임시 폴더).
- 글꼴(Galmuri7) · ko_kr.json 이 필요 없다 — 팩에 넣을 땐(mock=False) 글자를 안 그리고, 이름판 자리는
  게임에서 잰 TITLE_BOX 를 쓴다. 아홉 창이 다 TITLE_BOX 에 있어 글자 폭을 잴 일이 없다(없으면 멈춘다).
draw.py 를 통째로 돌리면 이 창들이 잎색으로 돌아가니 그 뒤에 이걸 다시 돌릴 것.
"""
import pathlib
import sys
import tempfile
import zipfile

from PIL import Image

HERE = pathlib.Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
import blockface  # noqa: E402
import draw  # noqa: E402


class NoFont:
    """render() 는 글자 폭을 늘 재지만, TITLE_BOX 에 있는 창이면 그 값을 안 쓴다(이름판 · 피할 자리 모두 TITLE_BOX).
    main() 이 아홉 창이 다 TITLE_BOX 에 있는지 먼저 확인하므로 0 을 돌려줘도 그림은 같다."""

    def getlength(self, text):
        return 0


def main():
    missing = [key for key in blockface.BLOCKS if key not in blockface.TITLE_BOX]
    if missing:
        raise SystemExit('TITLE_BOX 에 없는 창: %s' % missing)
    jar = zipfile.ZipFile(draw.JAR)
    with tempfile.TemporaryDirectory() as root:
        prefix = 'assets/minecraft/textures/'
        for name in jar.namelist():
            if name.startswith(prefix) and name.endswith('.png'):
                jar.extract(name, root)
        blockface.install(blockface.Tex(root), NoFont(), {}, 'D2')
        lit_flames(blockface.Tex(root))


def lit_flames(tex):
    """화로 셋의 타는 불꽃(lit_progress) — 바닐라 그림은 14x14 가 통째로 회색 바탕(198 · 139 · 255)이라
    잎 팩이 그 바탕을 초록으로 칠해 D2 아궁이를 덮었다(11-17 사용자 "뒤에 초록색 배경이 나옴").
    바탕(198)과 그 그늘(139)만 비우고 불꽃만 남긴다. 흰색(255)은 불꽃 속심이라 남긴다 — 같이 비웠더니
    "불 텍스처가 깨져 보임"(11-17 사용자)."""
    target = draw.PACK / 'assets' / 'minecraft' / 'textures' / 'gui' / 'sprites' / 'container'
    for name in ('furnace', 'blast_furnace', 'smoker'):
        im = Image.open(tex.root / 'gui' / 'sprites' / 'container' / name / 'lit_progress.png').convert('RGBA')
        px = im.load()
        for y in range(im.height):
            for x in range(im.width):
                if draw.neutral(px[x, y]) and px[x, y][0] in (198, 139):
                    px[x, y] = draw.CLEAR
        # 1픽셀 오른쪽으로 — 게임이 칸 가운데보다 1픽셀 왼쪽에 그린다(맨 오른쪽 줄은 그늘뿐이라 비어 있다).
        # 아궁이(blockface.firebox)가 이 자리에 맞춰 양옆 여백 2 · 2
        assert all(px[im.width - 1, y][3] == 0 for y in range(im.height))
        moved = Image.new('RGBA', im.size, draw.CLEAR)
        moved.alpha_composite(im.crop((0, 0, im.width - 1, im.height)), (1, 0))
        moved.save(target / name / 'lit_progress.png')
    print('팩에 넣음: 화로 셋 타는 불꽃(바탕 비움)')


if __name__ == '__main__':
    main()
