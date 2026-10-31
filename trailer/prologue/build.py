"""
서버 기능 소개 영상(11-01 사용자 — 토스 광고처럼 검정 · 흰색, 빠른 템포, 45초) — index.html 을 만든다.
문구 · 순서 · 시간은 아래 표만 고치고 `python build.py` 를 다시 돌리면 된다.

기능 장면(사용자 그림): 위에 제목 ────▶, 왼쪽 설명 칸, 오른쪽 영상 칸.
영상 칸의 그림은 지금은 시험용 스크린샷 — 사용자가 영상으로 바꾼다. 바꾸는 법: FEATURES 의 media 에
"assets/clips/xxx.mp4" 처럼 .mp4 를 적으면 <video> 로 들어간다(소리 없이).
"""

import html
import json
import pathlib

HERE = pathlib.Path(__file__).resolve().parent

# 시작 — 한 컷에 한 마디
# 시간은 모두 박자(120 BPM = 한 박 0.5초)에 맞춘다 — beat.py 가 컷마다 킥을 친다(11-01 사용자 "박자 맞춰서")
INTRO = [
    ("농사짓고,", "dark", 1.0, ""),
    ("요리하고,", "light", 1.0, ""),
    ("모험하는", "dark", 1.0, ""),
    ("Log Server.", "light", 1.0, "big"),  # 11-01 사용자 — 앞의 세 자막처럼 1초(쿵 네 번)
    ("뭐가 있냐면,", "dark", 1.0, ""),  # 북을 멈추고 차오르다 첫 기능에서 터진다(beat.py — 빌드업 · 드롭)
]

# 기능 장면 — 제목, 설명 세 줄, 영상 칸
PANEL = 2.0  # 11-01 사용자 "박자 3번 반복 → 2번으로" — 쿵짝 두 번
FEATURES = [
    ("잎 상점", ["농작물 · 물고기 · 광물 · 요리를 팔아 잎으로", "많이 팔수록 값이 내려가요", "골고루 팔면 더 벌어요"],
     "assets/shots/shop_sell.png"),
    ("하루 퀘스트", ["매일 쉬움 · 보통 · 어려움", "모아서 납품하면 끝", "30일 다 깨면 [삼시세퀘]"],
     "assets/shots/live_quest_open.png"),
    ("특별 마법 부여", ["이 서버만의 힘", "체인소맨 모드 · 연결 채굴 · 농사기계", "강화석 + 경험치 10레벨"],
     "assets/shots/live_enchant_result.png"),
    ("추가 강화", ["원래 최대 레벨을 넘어서", "날카로움 VII · 힘 VIII", "강화 망치 들고 모루 우클릭"],
     "assets/shots/live_reinforce_done.png"),
    ("시즌패스", ["출석 · 퀘스트 · 플레이 시간으로 점수", "30단계 보상", "겨울 꾸미기 — 날개 · 오라 · 발도장"],
     "assets/shots/live_pass_open.png"),
    ("꾸미기 · 칭호", ["이름 색 16가지 · 무지개", "[농부] [부자] [산타] 칭호", "바람개비 · 머리띠 · 왕관"],
     "assets/shots/shop_names_colors.png"),
    ("대결장", ["난투장 · 1대1 결투", "져도 아무것도 안 잃어요", "PVP 코인으로 무기 겉모습 · 트로피"],
     "assets/shots/pvp_ffa.png"),
    ("바다 낚시", ["밤마다 두 번 선장이 와요", "요트에서는 낚시가 2배 빠르게", "물고기는 낚시꾼에게"],
     "assets/shots/fishing_sell.png"),
    ("이벤트 · 순위판", ["떠돌이 상인의 오늘의 부탁", "다 같이 꾸미는 크리스마스 트리", "잎 · 퀘스트 · 발전 과제 순위"],
     "assets/shots/live_tree.png"),
    ("설산 원정", ["매주 한 장씩 열리는 이야기", "혼자 또는 2~4명이 함께", "11월 1일 프롤로그"],
     "assets/shots/05_wreck_under_ice.jpg"),
]

OUTRO = [
    ("이 모든 게", "light", 1.0, ""),
    ("한 서버에.", "dark", 1.0, "big"),
]
END = 5.5  # 끝 화면(로고 + 문구) 길이


def esc(text):
    return html.escape(text, quote=True)


def main():
    t = 0.0
    z = 1
    cuts = []      # 컷 HTML
    tweens = []    # 타임라인 줄

    def say(i, text, tone, dur, extra):
        nonlocal t, z
        cid = f"say-{i}"
        cuts.append(f'      <div id="{cid}" class="clip beat {tone}" data-start="{t:.2f}" data-duration="{dur:.2f}" '
                    f'data-track-index="1" style="z-index: {z}">\n'
                    f'        <p id="{cid}-t" class="line {extra}">{esc(text)}</p>\n      </div>')
        kind = "slam" if extra == "big" else "line"
        if t == 0:
            # 첫 화면(썸네일)부터 글자가 보이게 — 0초엔 이미 거의 다 올라와 있다
            tweens.append(f'      tl.fromTo("#{cid}-t", {{ y: 14, opacity: 1 }}, {{ y: 0, opacity: 1, duration: 0.3, ease: "power3.out" }}, 0);')
        else:
            tweens.append(f'      {kind}("#{cid}-t", {t + 0.03:.2f});')
        t += dur
        z += 1

    n = 0
    for text, tone, dur, extra in INTRO:
        say(n, text, tone, dur, extra)
        n += 1
    # 빌드업 자막은 박수가 차오르는 동안 점점 커진다 — 드롭(첫 기능)에서 끊긴다
    tweens.append(f'      tl.fromTo("#say-{n - 1}-t", {{ scale: 1 }}, {{ scale: 1.16, duration: {INTRO[-1][2] - 0.05:.2f}, ease: "power2.in" }}, {t - INTRO[-1][2] + 0.03:.2f});')

    for i, (title, lines, media) in enumerate(FEATURES):
        tone = "light" if i % 2 == 0 else "dark"
        fid = f"feat-{i + 1:02d}"
        body = "\n".join(f'            <p id="{fid}-l{k + 1}" class="desc-line">{esc(line)}</p>' for k, line in enumerate(lines))
        cuts.append(
            f'      <!-- 기능 {i + 1}: {esc(title)} -->\n'
            f'      <div id="{fid}" class="clip beat panel {tone}" data-start="{t:.2f}" data-duration="{PANEL:.2f}" '
            f'data-track-index="1" style="z-index: {z}">\n'
            f'        <div id="{fid}-head" class="panel-head">\n'
            f'          <span id="{fid}-num" class="panel-num">{i + 1:02d}</span>\n'
            f'          <h2 id="{fid}-title" class="panel-title">{esc(title)}</h2>\n'
            f'          <span id="{fid}-rule" class="panel-rule"></span>\n'
            f'          <span id="{fid}-arrow" class="panel-arrow"></span>\n'
            f'        </div>\n'
            f'        <div id="{fid}-box" class="panel-box">\n{body}\n        </div>\n'
            f'        <div id="{fid}-slot" class="panel-slot"></div>\n'
            f'      </div>')
        z += 1
        # 영상 칸 — 루트에 따로 둔 클립(사용자가 영상으로 바꾸기 쉽게)
        mid = f"{fid}-media"
        if media.endswith(".mp4") or media.endswith(".webm") or media.endswith(".mov"):
            tag = f'<video id="{mid}" class="clip slot-media" src="{media}" muted playsinline'
            close = '></video>'
        else:
            tag = f'<img id="{mid}" class="clip slot-media" src="{media}" alt="{esc(title)} 화면"'
            close = ' />'
        cuts.append(f'      {tag} data-start="{t + 0.12:.2f}" data-duration="{PANEL - 0.12:.2f}" '
                    f'data-track-index="2" style="z-index: {z}"{close}')
        z += 1
        s = t
        tweens.append(f'      panel("#{fid}", {s:.2f});')
        tweens.append(f'      tl.fromTo("#{mid}", {{ opacity: 0 }}, {{ opacity: 1, duration: 0.22, ease: "power2.out" }}, {s + 0.12:.2f});')
        t += PANEL

    for text, tone, dur, extra in OUTRO:
        say(n, text, tone, dur, extra)
        n += 1

    end_start = t
    cuts.append(
        f'      <div id="endcard" class="clip beat dark" data-start="{t:.2f}" data-duration="{END:.2f}" data-track-index="1" style="z-index: {z}">\n'
        f'        <!-- 끝 화면(11-01 사용자 그림): 게임 안 잔디 블록(공식 로고 대신) ∨ Minecraft 서버, V 위에 빨간 손글씨 "록으의" -->\n'
        f'        <div id="end-row">\n'
        f'          <img id="end-block" src="assets/grass_block.png" alt="잔디 블록" />\n'
        f'          <div id="end-text-wrap">\n'
        f'            <svg id="end-caret" viewBox="0 0 215 80"><path id="end-caret-path" pathLength="100" d="M3 9 Q 40 44 78 76 Q 140 38 212 4" /></svg>\n'
        f'            <div id="end-hand-tilt"><span id="end-hand" data-var-text="endHand">록으의</span></div>\n'
        f'            <p id="end-text" data-var-text="endText">Minecraft 서버</p>\n'
        f'          </div>\n'
        f'        </div>\n'
        f'        <p id="end-addr" data-var-text="endAddr">logleaf.m-c.kr</p>\n'
        f'        <p id="end-note" data-var-text="endNote">해당 서버는 Minecraft 공식 서버가 아니며, Mojang · Microsoft와는 일절 관계가 없음을 알립니다.</p>\n'
        f'      </div>')
    e = end_start
    tweens.append(f'      tl.fromTo("#end-block", {{ scale: 0.6, opacity: 0 }}, {{ scale: 1, opacity: 1, duration: 0.42, ease: "back.out(1.8)" }}, {e:.2f});')
    tweens.append(f'      tl.fromTo("#end-text", {{ x: 40, opacity: 0 }}, {{ x: 0, opacity: 1, duration: 0.35, ease: "power3.out" }}, {e + 0.2:.2f});')
    tweens.append(f'      tl.fromTo("#end-caret-path", {{ strokeDashoffset: 100 }}, {{ strokeDashoffset: 0, duration: 0.26, ease: "power2.out" }}, {e + 0.75:.2f});')
    tweens.append(f'      tl.fromTo("#end-hand", {{ clipPath: "inset(-20% 100% -20% 0%)" }}, {{ clipPath: "inset(-20% 0% -20% 0%)", duration: 0.55, ease: "power1.inOut" }}, {e + 0.95:.2f});')
    tweens.append(f'      tl.fromTo("#end-addr", {{ y: 24, opacity: 0 }}, {{ y: 0, opacity: 1, duration: 0.4, ease: "power3.out" }}, {e + 1.15:.2f});')
    tweens.append(f'      tl.fromTo("#end-note", {{ opacity: 0 }}, {{ opacity: 1, duration: 0.4, ease: "power2.out" }}, {e + 1.3:.2f});')
    total = round(t + END, 2)
    # 박자 — 소리는 이것 하나(beat.py 가 만든다)
    cuts.append(f'      <audio id="beat" src="assets/audio/beat.wav" data-start="0" data-duration="{total:g}" '
                f'data-track-index="3" data-volume="1"></audio>')

    template = (HERE / "build" / "template.html").read_text(encoding="utf-8")
    out = (template.replace("%%TOTAL%%", f"{total:g}")
           .replace("%%CUTS%%", "\n".join(cuts))
           .replace("%%TWEENS%%", "\n".join(tweens)))
    (HERE / "index.html").write_text(out, encoding="utf-8", newline="\n")
    print(f"index.html — {total:g}초, 컷 {len(cuts)}개")


if __name__ == "__main__":
    main()
