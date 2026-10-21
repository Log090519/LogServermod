"""튜토리얼 슬라이드 HTML → PPTX (10-21 사용자 "pptx 같은 거로, 디자인 최대한 유지한 채").

    py -3.13 tutorial_pptx.py <튜토리얼_슬라이드.html> <출력.pptx> [그림 폴더]

슬라이드 HTML 의 <section class="slide"> 하나가 한 장(1280×720). 크롬 헤드리스로 1.5배(1920×1080) 찍어 한 장 가득 그림으로
넣는다 — 이 PC 엔 PowerPoint · LibreOffice 가 없어 PowerPoint 도형으로 다시 그리면 모양을 확인할 수 없어서다.
대신 장마다 글을 발표자 노트에 넣는다(검색 · 복사용). 장 밖으로 넘친 것이 있으면 이름을 대고 멈춘다.
python-pptx 가 필요하다(py -3.13 -m pip install python-pptx).
"""
import html
import pathlib
import re
import subprocess
import sys
import tempfile

from pptx import Presentation
from pptx.util import Emu

CHROME = r"C:\Program Files\Google\Chrome\Application\chrome.exe"
W, H, SCALE = 1280, 720, 1.5

src = pathlib.Path(sys.argv[1])
out = pathlib.Path(sys.argv[2])
shots = (pathlib.Path(sys.argv[3]) if len(sys.argv) > 3 else out.with_suffix('')).resolve()   # 크롬은 절대 경로라야 찍은 그림을 그 자리에 둔다
shots.mkdir(parents=True, exist_ok=True)

page = src.read_text(encoding='utf-8')
style = re.search(r'<style>.*?</style>', page, re.S).group(0)
slides = re.findall(r'(<section class="slide[^"]*">.*?</section>)', page, re.S)

measure = """<script>
window.addEventListener('load', () => {
  const s = document.querySelector('.slide');
  const box = s.getBoundingClientRect();
  const bad = [];
  s.querySelectorAll('*').forEach(e => {
    const r = e.getBoundingClientRect();
    if (!r.width) return;
    // 장 밖으로 넘침, 또는 아래 꼬리말 자리(30px)를 침범 — 표지처럼 위에서 아래까지 꽉 찬 판은 빼고
    const full = r.top <= box.top + 1 && r.bottom >= box.bottom - 1;
    const intoFoot = !full && !e.closest('.foot') && r.bottom > box.bottom - 30;
    if (r.bottom > box.bottom + 1 || r.right > box.right + 1 || intoFoot) bad.push((e.className || e.tagName) + ' ' + Math.round(r.bottom));
  });
  const t = document.createElement('textarea'); t.id = 'bad'; t.textContent = bad.slice(0, 5).join(' | '); document.body.appendChild(t);
  const x = document.createElement('textarea'); x.id = 'text'; x.textContent = s.innerText; document.body.appendChild(x);
});
</script>"""

tmp = pathlib.Path(tempfile.mkdtemp())


def chrome(*args):
    return subprocess.run([CHROME, '--headless=new', '--disable-gpu', '--hide-scrollbars',
                           '--force-device-scale-factor=%s' % SCALE, '--window-size=%d,%d' % (W, H), *args],
                          capture_output=True, text=True, encoding='utf-8', errors='replace', timeout=90)


texts, images, problems = [], [], []
for i, section in enumerate(slides):
    one = tmp / ('slide%02d.html' % i)
    one.write_text('<!doctype html><html lang="ko"><head><meta charset="utf-8">%s'
                   '<style>body{margin:0;background:#f6f8f3} .slide{margin:0}</style>%s</head><body>%s</body></html>'
                   % (style, measure, section), encoding='utf-8')
    dom = chrome('--virtual-time-budget=2000', '--dump-dom', one.as_uri()).stdout
    bad = html.unescape(re.search(r'<textarea id="bad">(.*?)</textarea>', dom, re.S).group(1)).strip()
    text = html.unescape(re.search(r'<textarea id="text">(.*?)</textarea>', dom, re.S).group(1)).strip()
    if bad:
        problems.append('%d장: %s' % (i + 1, bad))
    png = shots / ('%02d.png' % (i + 1))
    one_shot = tmp / ('shot%02d.html' % i)
    one_shot.write_text(one.read_text(encoding='utf-8').replace(measure, ''), encoding='utf-8')
    chrome('--virtual-time-budget=2000', '--screenshot=%s' % png, one_shot.as_uri())
    texts.append(text)
    images.append(png)
    print(png.name, 'ok' if not bad else 'OVERFLOW ' + bad)

if problems:
    sys.exit('넘침:\n' + '\n'.join(problems))

pres = Presentation()
pres.slide_width = Emu(12192000)    # 13.333 in — 16:9
pres.slide_height = Emu(6858000)    # 7.5 in
blank = pres.slide_layouts[6]
for png, text in zip(images, texts):
    slide = pres.slides.add_slide(blank)
    slide.shapes.add_picture(str(png), 0, 0, width=pres.slide_width, height=pres.slide_height)
    slide.notes_slide.notes_text_frame.text = text
pres.core_properties.title = 'Log Server 튜토리얼'
pres.core_properties.author = 'Log Server'
pres.save(out)
print('saved', out, len(images), 'slides')
