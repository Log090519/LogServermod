"""튜토리얼 HTML → 디스코드에 그대로 붙여 넣는 글(디스코드 마크다운), 메시지마다 2,000자 안으로 나눠서.

    python tutorial_discord.py <튜토리얼.html> <출력.txt>

디스코드는 HTML 파일을 미리 보지 못하고(받기만 된다) 표도 못 그린다(10-21). 그래서 표는 줄 목록으로, 팁 · 주의 상자는
인용(>)으로, 작은 글씨는 "-#" 로 바꾼다. 장(section)마다 새 메시지에서 시작하고, 길면 문단 경계에서 나눈다.
출력 파일에는 메시지 사이에 "===== 메시지 n / N =====" 줄이 있다 — 그 줄은 빼고 붙여 넣을 것.
"""

import html
import re
import sys
from html.parser import HTMLParser

LIMIT = 1900          # 디스코드 메시지 한도 2,000자 — 여유를 둔다
VOID = {'meta', 'br', 'img', 'hr', 'link', 'input'}


class Node:
    def __init__(self, tag, attrs, parent):
        self.tag, self.attrs, self.parent, self.kids = tag, dict(attrs), parent, []

    def cls(self):
        return self.attrs.get('class', '').split()


class Tree(HTMLParser):
    def __init__(self):
        super().__init__(convert_charrefs=True)
        self.root = Node('root', [], None)
        self.cur = self.root

    def handle_starttag(self, tag, attrs):
        node = Node(tag, attrs, self.cur)
        self.cur.kids.append(node)
        if tag not in VOID:
            self.cur = node

    def handle_endtag(self, tag):
        n = self.cur
        while n is not None and n.tag != tag:
            n = n.parent
        if n is not None and n.parent is not None:
            self.cur = n.parent

    def handle_data(self, data):
        self.cur.kids.append(data)


def inline(node):
    """글자 · 굵게 · 링크만 — 줄바꿈 없는 한 줄."""
    out = []
    for k in node.kids:
        if isinstance(k, str):
            out.append(re.sub(r'\s+', ' ', k))   # 앞뒤 빈칸은 살린다(굵은 글씨 옆 띄어쓰기)
        elif k.tag in ('b', 'strong'):
            t = inline(k).strip()
            out.append('**' + t + '**' if t else '')
        elif k.tag == 'a':
            t = inline(k).strip()
            href = k.attrs.get('href', '')
            out.append(t + ' <' + href + '>' if href.startswith('http') and href not in t else t)
        elif k.tag == 'span' and 'num' in k.cls():
            out.append(inline(k).strip() + '. ')
        elif k.tag == 'span' and 'badge' in k.cls():
            out.append('`' + inline(k).strip() + '` ')
        elif k.tag == 'br':
            out.append('\n')
        else:
            out.append(inline(k))
    text = ''.join(out)
    text = '\n'.join(re.sub(r' +', ' ', line).strip() for line in text.split('\n'))
    # 굵은 글씨 안쪽 끝의 빈칸은 디스코드가 굵게로 안 읽는다 — 밖으로
    return re.sub(r'\*\*\s*(.*?)\s*\*\*', r'**\1**', text).strip()


def table(node):
    rows = [r for r in walk(node) if not isinstance(r, str) and r.tag == 'tr']
    head = [inline(c) for c in rows[0].kids if not isinstance(c, str) and c.tag in ('th', 'td')]
    lines = []
    for r in rows[1:]:
        cells = [inline(c) for c in r.kids if not isinstance(c, str) and c.tag in ('th', 'td')]
        if len(cells) == 2:
            lines.append('- **' + cells[0] + '** — ' + cells[1])
        else:
            rest = ' / '.join((head[i] + ': ' if i < len(head) and head[i] else '') + cells[i]
                              for i in range(1, len(cells)))
            lines.append('- **' + cells[0] + '** — ' + rest)
    return lines


def walk(node):
    for k in node.kids:
        yield k
        if not isinstance(k, str):
            yield from walk(k)


def blocks(node):
    """문단 단위 덩어리 목록(각각 여러 줄일 수 있음)."""
    out = []
    for k in node.kids:
        if isinstance(k, str):
            if k.strip():
                out.append(' '.join(k.split()))
            continue
        tag, cls = k.tag, k.cls()
        if tag in ('style', 'script', 'title', 'nav'):
            continue
        if tag == 'h1':
            out.append('# ' + inline(k))
        elif tag == 'h2':
            out.append('## ' + inline(k))
        elif tag == 'h3':
            out.append('### ' + inline(k))
        elif tag == 'p':
            t = inline(k)
            if t:
                out.append(('-# ' + t.replace('\n', '\n-# ')) if 'sub' in cls else t)
        elif tag in ('ul', 'ol'):
            items = [li for li in k.kids if not isinstance(li, str) and li.tag == 'li']
            lines = [(str(i + 1) + '. ' if tag == 'ol' else '- ') + inline(li).replace('\n', ' ')
                     for i, li in enumerate(items)]
            out.append('\n'.join(lines))
        elif tag == 'table':
            out.append('\n'.join(table(k)))
        elif tag == 'div' and ({'tip', 'warn', 'info'} & set(cls)):
            out.append('> ' + inline(k).replace('\n', '\n> '))
        elif tag == 'div' and 'grid' in cls:
            # 칸 맨 앞 굵은 제목은 화면에선 따로 한 줄 — 글에선 " — " 로 잇는다
            out.append('\n'.join('- ' + re.sub(r'^(\*\*.*?\*\*)\s*', r'\1 — ', inline(d).replace('\n', ' '))
                                 for d in k.kids if not isinstance(d, str)))
        elif tag == 'footer':
            out.append('-# ' + inline(k))
        else:
            out.extend(blocks(k))
    return out


def main():
    tree = Tree()
    tree.feed(open(sys.argv[1], encoding='utf-8').read())
    body = next(n for n in walk(tree.root) if not isinstance(n, str) and n.tag == 'body')

    # 장마다 따로 모은다: 머리(h1 · 소개) / 각 section / 꼬리
    chapters = []
    for k in walk(body):
        if isinstance(k, str):
            continue
        if k.tag == 'header' or k.tag == 'section' or k.tag == 'footer':
            chapters.append(blocks(k) if k.tag != 'footer' else ['-# ' + inline(k)])

    messages = []
    for chapter in chapters:
        cur = ''
        for block in chapter:
            piece = block if not cur else '\n' + block
            if len(cur) + len(piece) > LIMIT and cur:
                messages.append(cur)
                cur = block
            else:
                cur += piece
        if cur:
            messages.append(cur)

    # 꼬리(한 줄)는 앞 메시지에 붙인다
    if len(messages) > 1 and messages[-1].startswith('-#') and len(messages[-2]) + len(messages[-1]) + 1 <= LIMIT:
        messages[-2] += '\n' + messages.pop()

    with open(sys.argv[2], 'w', encoding='utf-8') as f:
        f.write('디스코드에 붙여 넣는 튜토리얼 — "===== 메시지 =====" 줄 사이를 한 번에 하나씩 복사해 보내세요.\n\n')
        for i, m in enumerate(messages, 1):
            f.write('===== 메시지 %d / %d (%d자) =====\n%s\n\n' % (i, len(messages), len(m), html.unescape(m)))
    print(len(messages), 'messages, longest', max(len(m) for m in messages))


if __name__ == '__main__':
    main()
