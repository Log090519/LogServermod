# -*- coding: utf-8 -*-
"""장 파일에서 전체 대사 문서를 뽑는다(사용자가 읽고 고칠 줄을 짚는 용도, 문서는 git 밖 docs/story/).

  python tools/story/dialog_doc.py 1     # → docs/story/1장_전체대사.md
  python tools/story/dialog_doc.py 0     # → docs/story/프롤로그_전체대사.md
"""
import io
import json
import os
import sys

ROOT = os.path.join(os.path.dirname(__file__), "..", "..")


def lines(ls):
    out = []
    for line in ls or []:
        who, text = (line[0], line[1]) if isinstance(line, list) else (line.get("speaker", ""), line.get("text", ""))
        out.append("- **%s**: %s" % (who, text) if who else "- *%s*" % text)
    return out


def main(number):
    path = os.path.join(ROOT, "src", "main", "resources", "log_servermod", "story", "chapter_%02d.json" % number)
    d = json.load(io.open(path, encoding="utf-8"))
    label = "프롤로그" if number == 0 else "%d장" % number
    out = ["# %s 「%s」 전체 대사\n" % (label, d["title"]), "대사는 그 단계에 들어설 때 나오고, 다 읽으면 아래 목표가 뜹니다.\n"]
    count = 0
    for i, step in enumerate(d["steps"]):
        goal = step["objective"]
        out.append("\n## %d단계 — 목표: %s\n" % (i, goal.get("text") or "없음, 장면만"))
        out += lines(step.get("dialog"))
        count += len(step.get("dialog") or [])
        ask = goal.get("ask")
        if ask:
            out.append("\n(말을 걸면)")
            out += lines(ask.get("dialog"))
            count += len(ask.get("dialog") or [])
            out.append("\n고르기: [%s] / [%s]" % (ask.get("yes"), ask.get("no")))
            if ask.get("no_goto") is not None:
                out.append("\n([%s]를 고르면 %d단계로 · [%s]는 다음 단계로)" % (ask.get("no"), ask["no_goto"], ask.get("yes")))
            if ask.get("refuse"):
                out.append("\n(거절하면)")
                out += lines(ask["refuse"])
        if goal.get("type") == "inspect_order":
            out.append("\n(%d곳 가운데 정해진 차례로 누름 — 차례: %s. 틀리면 처음부터)"
                       % (len(goal.get("spots") or []), " → ".join("%d번째" % (k + 1) for k in goal.get("order") or [])))
            if goal.get("wrong"):
                out.append("\n(틀리면)")
                out += lines(goal["wrong"])
                count += len(goal["wrong"])
        for n, spot in enumerate(goal.get("spots") or []):
            if goal.get("type") == "inspect_order" and not spot.get("dialog"):
                continue
            out.append("\n(살펴볼 곳 %d — 순서 상관없음)" % (n + 1))
            out += lines(spot.get("dialog"))
            count += len(spot.get("dialog") or [])
        if step.get("finish"):
            out.append("\n(이 단계를 마치면 장 끝 — 뒤 단계는 건너뛰고 아래 끝 대사로)")
        if step.get("back_to") is not None:
            out.append("\n(대사 · 장면이 끝나면 %d단계로 되돌아감 · 보상 없음)" % step["back_to"])
    out.append("\n## 끝 대사\n")
    out += lines(d.get("end_dialog"))
    count += len(d.get("end_dialog") or [])
    target = os.path.join(ROOT, "docs", "story", "%s_전체대사.md" % label)
    io.open(target, "w", encoding="utf-8").write("\n".join(out) + "\n")
    print(len(d["steps"]), count)


if __name__ == "__main__":
    main(int(sys.argv[1]) if len(sys.argv) > 1 else 1)
