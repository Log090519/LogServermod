"""블록 면 창 — GUI 크기별 게임 화면 검사(11-17).

    python tools/wintergui/blockface_check.py <한글 글꼴.ttf>

run/scr_s1 ~ scr_s4 (GUI 크기 1~4, 1920x1080 창 미리보기 스크린샷)이 있어야 한다 — blockface_scales.sh 가 만든다.
- 제목 글자(0x404040)가 이름판 안쪽에 있는지, 왼 · 위 · 오 · 아래 여백(GUI 픽셀)
- 보관함 글자가 턱 그늘(70~72줄) 아래에서 시작하는지
- 크기마다 창 9개 모아 보기 → tools/wintergui/blockface/게임화면_D2_GUI<크기>.png
"""
import pathlib
import sys

from PIL import Image, ImageDraw, ImageFont

HERE = pathlib.Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
import blockface  # noqa: E402

ROOT = HERE.parents[1]
RUN = ROOT / 'run'
OUT = HERE / 'blockface'
FILES = [('crafting_table', 'gui_crafting', '제작대'), ('furnace', 'gui_furnace', '화로'),
         ('blast_furnace', 'gui_blast_furnace', '용광로'), ('smoker', 'gui_smoker', '훈연기'),
         ('enchanting_table', 'gui_enchanting', '마법 부여대'), ('anvil', 'gui_anvil', '모루'),
         ('grindstone', 'gui_grindstone', '숫돌'), ('smithing', 'gui_smithing', '대장장이 작업대'),
         ('brewing_stand', 'gui_brewing', '양조기')]
W, H = 1920, 1080
TEXT = (64, 64, 64)


def main():
    font = ImageFont.truetype(sys.argv[1], 16)
    report = []
    for s in (1, 2, 3, 4):
        # 게임의 창 왼쪽 위 = ((화면 / 크기 올림 - 창) / 2) * 크기
        gw, gh = -(-W // s), -(-H // s)
        ox, oy = (gw - 176) // 2 * s, (gh - 166) // 2 * s
        shots = []
        for key, f, name in FILES:
            im = Image.open(RUN / ('scr_s%d' % s) / (f + '.png')).convert('RGB')
            px = im.load()

            def bbox(gx0, gy0, gx1, gy1):
                xs, ys = [], []
                for y in range(oy + gy0 * s, oy + gy1 * s):
                    for x in range(ox + gx0 * s, ox + gx1 * s):
                        if px[x, y] == TEXT:
                            xs.append(x)
                            ys.append(y)
                if not xs:
                    return None
                return ((min(xs) - ox) / s, (min(ys) - oy) / s, (max(xs) + 1 - ox) / s, (max(ys) + 1 - oy) / s)

            x0, y0, x1, y1 = blockface.plaque_box(blockface.TITLE_BOX[key])
            # 이름판 둘레 3픽셀까지 넓혀 찾는다(밖으로 튀어나온 글자도 잡히게)
            t = bbox(max(3, x0 - 3), max(3, y0 - 3), min(173, x1 + 3), y1 + 3)
            inner = (x0 + 1, y0 + 1, x1 - 1, y1 - 1)   # 바깥 선 안쪽
            gaps = (t[0] - inner[0], t[1] - inner[1], inner[2] - t[2], inner[3] - t[3]) if t else None
            ok = bool(gaps) and all(g >= 0.3 for g in gaps)
            lab = bbox(4, 66, 60, 84)
            lab_ok = lab is not None and lab[1] >= 73
            report.append((s, name, ok, gaps, lab_ok, lab))
            shots.append((name, im.crop((ox - 4 * s, oy - 4 * s, ox + 180 * s, oy + 170 * s))))
        up = 2 if s == 1 else 1   # 크기 1 은 너무 작아 2배로 키워 보여 준다
        cw, ch = shots[0][1].width * up, shots[0][1].height * up
        pad, head = 12, 24
        sheet = Image.new('RGB', (3 * (cw + pad) + pad, 3 * (ch + head + pad) + pad + 30), (32, 34, 38))
        d = ImageDraw.Draw(sheet)
        d.text((pad, 8), 'GUI 크기 %d · 1920x1080 · 게임 화면%s' % (s, ' (2배로 키움)' if up > 1 else ''), font=font, fill=(255, 255, 255))
        for i, (name, im) in enumerate(shots):
            x = pad + (i % 3) * (cw + pad)
            y = 30 + pad + (i // 3) * (ch + head + pad)
            d.text((x, y), name, font=font, fill=(235, 235, 235))
            sheet.paste(im.resize((cw, ch), Image.NEAREST), (x, y + head))
        sheet.save(OUT / ('게임화면_D2_GUI%d.png' % s))

    bad = 0
    for s, name, ok, gaps, lab_ok, lab in report:
        g = ' '.join('%.2f' % v for v in gaps) if gaps else '-'
        flag = '' if ok and lab_ok else '  <-- 문제'
        bad += 0 if ok and lab_ok else 1
        print('GUI%d %-10s 제목 여백(왼 위 오 아래) %-22s 보관함 시작 y %s%s' % (s, name, g, lab and '%.2f' % lab[1], flag))
    print('문제', bad, '건')


if __name__ == '__main__':
    main()
