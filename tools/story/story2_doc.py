# -*- coding: utf-8 -*-
"""2장 장 파일에서 사용자가 읽을 이야기 문서(docs/story/2장_스토리.md)를 만든다. 대사는 장 파일 그대로.

    python tools/story/story2_doc.py      # 대사를 고친 뒤 다시 뽑는다(dialog_doc.py 2 와 같이)
"""
import io
import json
import os
import sys

ROOT = sys.argv[1] if len(sys.argv) > 1 else os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..")
d = json.load(io.open(os.path.join(ROOT, "src/main/resources/log_servermod/story/chapter_02.json"), encoding="utf-8"))
steps = d["steps"]


def lines(ls):
    out = []
    for line in ls or []:
        who, text = (line[0], line[1]) if isinstance(line, list) else (line.get("speaker", ""), line.get("text", ""))
        if who == "나":
            out.append("> 💭 *%s*  " % text)  # 혼잣말(11-27)
        else:
            out.append("**%s**: %s  " % (who, text) if who else "*%s*  " % text)
    return out


def goal(i):
    text = steps[i]["objective"].get("text")
    return ["", "> **할 일**: %s" % text] if text else []


SCENES = [
    ("장면 1 · 산 중턱 텐트", [0, 1, 2]),
    ("장면 2 · 깃발 캠프에서 서쪽 비탈로", [3, 4]),
    ("장면 3 · 동굴", [5, 6, 7, 8, 9]),
    ("장면 4 · 갈림길", [10]),
    ("길 A 「계속 간다」 · 능선을 넘어 3번 캠프로", [11, 12]),
    ("길 B 「돌아간다」 · 하산길", [13, 14, 15]),
]

total = sum(len(s.get("dialog") or []) for s in steps) + len(d.get("end_dialog") or [])
total += sum(len((s["objective"].get("ask") or {}).get("dialog") or []) for s in steps)
total += sum(len(sp.get("dialog") or []) for s in steps for sp in (s["objective"].get("spots") or []))

out = []
out.append("# 2장 「%s」 이야기" % d["title"])
out.append("")
out.append("읽기 편하게 장면별로 묶은 2장 전체 이야기입니다. 대사는 게임에 들어간 그대로입니다(%d줄)." % total)
out.append("고칠 곳은 이 파일에 바로 고쳐 두시거나 말씀해 주시면 게임에 옮기겠습니다.")
out.append("")
out.append("## 한눈에 보기")
out.append("")
out.append("- **열리는 날**: %s · 밤 · 1장을 끝낸 분이 어부에게서 떠납니다." % d["opens"])
out.append("- **끝 보상**: 잎 %s · 칭호 [그림자 걸음]" % format(d["end_reward"]["leaves"], ","))
out.append("- **아직 임시인 것**: 장 제목 「3번 캠프」 · 칭호 이름 [그림자 걸음] · 검은 두건 무리 표식(낯선 지도 · 검은 천 그림)")
out.append("")
out.append("### 줄거리")
out.append("")
out.append("1. 1장에서 내려올 때 쳐 둔 산 중턱 텐트에서 한겨울을 다시 만나, 맡겨 둔 지도와 일기장을 돌려받습니다.")
out.append("2. 가장 위험한 3번 캠프로 가기로 합니다. 그 둘레는 어둡고 사나운 것이 많아 싸우지 않고 피해서 갑니다.")
out.append("3. 깃발 캠프 위에서 말뚝이 끊기고, 서쪽 비탈로 길을 내다 눈보라를 만나 동굴로 피합니다.")
out.append("4. 동굴 앞에는 들어간 발자국만 있습니다. 안에서 꺼진 모닥불 · 검은 천 · 얼음 속의 눈을 보고, 상자에서 3번 캠프를 치려고 그린 지도를 찾습니다.")
out.append("5. **갈림길**에서 고릅니다.")
out.append("   - **계속 간다**: 등불을 끄고 웅크린 채 잠든 몬스터 곁을 지나 능선을 넘습니다. 3번 캠프 텐트 안에서 「거기 누구 없어요..?」 하는 목소리가 들리며 2장이 끝납니다.")
out.append("   - **돌아간다**: 하산길에서 뒤통수를 맞고 쓰러집니다. 깨어나 보니 용암 위에 묶여 있고, 검은 두건이 밧줄을 끊습니다. 장면이 끝나면 갈림길로 되돌아갑니다. 보상은 없습니다.")
out.append("")
out.append("### 3장으로 넘기는 것")
out.append("")
out.append("- 3번 캠프 텐트 안의 목소리. 다른 원정대원이며 3장에서 밝힙니다.")
out.append("- 검은 두건 무리와 그 표식")
out.append("- 내려가는 쪽에도 찍혀 있던 발자국")
out.append("")
out.append("---")

for title, idx in SCENES:
    out.append("")
    out.append("## %s" % title)
    for i in idx:
        step = steps[i]
        out.append("")
        out += lines(step.get("dialog"))
        obj = step["objective"]
        for n, spot in enumerate(obj.get("spots") or []):
            out.append("")
            out.append("*(살펴볼 곳 %d · 순서는 상관없습니다)*" % (n + 1))
            out.append("")
            out += lines(spot.get("dialog"))
        out += goal(i)
        ask = obj.get("ask")
        if ask:
            out.append("")
            out.append("*(한겨울에게 말을 걸면)*")
            out.append("")
            out += lines(ask.get("dialog"))
            out.append("")
            out.append("> **고르기**: [%s] → 길 A · [%s] → 길 B" % (ask.get("yes"), ask.get("no")))
        if step.get("finish"):
            out.append("")
            out.append("*(텐트를 들여다보면)*")
            out.append("")
            out += lines(d.get("end_dialog"))
            out.append("")
            out.append("> **2장 끝** · 잎 %s · 칭호 [그림자 걸음]" % format(d["end_reward"]["leaves"], ","))
        if step.get("back_to") is not None:
            out.append("")
            out.append("> **END** · 보상 없이 장면 4 갈림길로 되돌아갑니다. 동굴 안 한겨울 곁에서 다시 고를 수 있습니다.")

target = os.path.join(ROOT, "docs", "story", "2장_스토리.md")
io.open(target, "w", encoding="utf-8", newline="\n").write("\n".join(out) + "\n")
print("ok", total)
