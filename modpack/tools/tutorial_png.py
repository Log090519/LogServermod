"""튜토리얼 HTML 을 장(section)마다 PNG 로 — 크롬 헤드리스로 높이를 재고 그 높이로 찍는다.

    python tutorial_png.py <튜토리얼.html> <출력 폴더> [폭(css px, 기본 900)]

디스코드용은 폭 600(10-21) — 미리보기가 좁아서 900 이면 글자가 작게 보인다.
"""
import pathlib
import re
import subprocess
import sys
import tempfile

CHROME = r"C:\Program Files\Google\Chrome\Application\chrome.exe"
WIDTH = int(sys.argv[3]) if len(sys.argv) > 3 else 900
SCALE = 2

src = pathlib.Path(sys.argv[1])
# 절대 경로로 — 상대 경로를 주면 크롬이 제 작업 폴더 기준으로 써서 그림이 안 바뀌었다(11-03)
out = pathlib.Path(sys.argv[2]).resolve()
out.mkdir(parents=True, exist_ok=True)
html = src.read_text(encoding="utf-8")

style = re.search(r"<style>.*?</style>", html, re.S).group(0)
header = re.search(r'<header class="top">.*?</header>', html, re.S).group(0)
toc = re.search(r'<nav class="toc">.*?</nav>', html, re.S).group(0)
sections = re.findall(r'<section id="([a-z]+)">(.*?)</section>', html, re.S)

extra = """<style>
  body { background: var(--bg); }
  .wrap { max-width: none; width: %dpx; padding: 24px 24px 24px; }
  section { margin-top: 0; }
  .foot { margin-top: 12px; text-align: right; color: var(--sub); font-size: 13px; }
  nav.toc { margin-bottom: 0; }
</style>""" % WIDTH

measure = """<script>
window.addEventListener('load', () => {
  const m = document.createElement('meta'); m.id = 'h';
  m.content = Math.ceil(document.querySelector('.wrap').getBoundingClientRect().height);
  document.head.appendChild(m);
});
</script>"""

pages = [("00_표지", header + toc)]
for i, (sid, body) in enumerate(sections, 1):
    title = re.sub(r"<[^>]+>", "", re.search(r"<h2>(.*?)</h2>", body, re.S).group(1))
    title = re.sub(r"^\d+", "", title).strip()
    name = "%02d_%s" % (i, re.sub(r"[^\w가-힣]+", "_", title).strip("_"))
    foot = '<div class="foot">Log Server 튜토리얼 · %d / %d</div>' % (i, len(sections))
    pages.append((name, '<section id="%s">%s</section>%s' % (sid, body, foot)))

tmp = pathlib.Path(tempfile.mkdtemp())


def chrome(*args):
    return subprocess.run([CHROME, "--headless=new", "--disable-gpu", "--hide-scrollbars",
                           "--force-device-scale-factor=%d" % SCALE, *args],
                          capture_output=True, text=True, encoding="utf-8", errors="replace", timeout=60)


for name, body in pages:
    page = tmp / (name + ".html")
    page.write_text('<!doctype html><html lang="ko" data-theme="light"><head><meta charset="utf-8">%s%s%s</head>'
                    '<body><div class="wrap">%s</div></body></html>' % (style, extra, measure, body), encoding="utf-8")
    dom = chrome("--window-size=%d,2000" % WIDTH, "--virtual-time-budget=2000", "--dump-dom", page.as_uri()).stdout
    h = int(re.search(r'id="h" content="(\d+)"', dom).group(1))
    png = out / (name + ".png")
    chrome("--window-size=%d,%d" % (WIDTH, h), "--virtual-time-budget=2000", "--screenshot=%s" % png, page.as_uri())
    print(png.name, WIDTH * SCALE, "x", h * SCALE, png.stat().st_size)
