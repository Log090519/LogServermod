# -*- coding: utf-8 -*-
"""이야기 구조물 3D 모델(11-11 사용자 "구조물을 직접 3D 로") — 블록 대신 아이템 표시 엔티티로 세우는 모델을 만든다.

  python tools/story/models.py

그림은 바닐라 블록 그림을 그대로 쓴다(새 그림 없음). 모델 좌표는 픽셀(16 = 한 칸), 바닥 y = 0, 가운데 x = z = 8.
한 요소는 -16 ~ 32 안에 있어야 한다. 서버는 kr.servermod.story.StoryManager 가 장 파일 "models" 대로 세운다.
"""
import json
import os

ROOT = os.path.join(os.path.dirname(__file__), "..", "..", "src", "main", "resources", "assets", "log_servermod")

TEX = {
    "plank": "minecraft:block/spruce_planks",
    "dark": "minecraft:block/dark_oak_planks",
    "log": "minecraft:block/stripped_spruce_log",
    "cobble": "minecraft:block/cobblestone",
    "mossy": "minecraft:block/mossy_cobblestone",
    "stone": "minecraft:block/stone",
    "andesite": "minecraft:block/andesite",
    "white": "minecraft:block/white_wool",
    "gray": "minecraft:block/light_gray_wool",
    "red": "minecraft:block/red_wool",
    "iron": "minecraft:block/iron_block",
    "rope": "minecraft:block/brown_wool",
    "snow": "minecraft:block/snow",
    "canvas": "minecraft:block/white_terracotta",
    "canvas2": "minecraft:block/light_gray_terracotta",
    "print": "minecraft:block/light_gray_concrete_powder",
    "tarp": "minecraft:block/brown_terracotta",
    "black": "minecraft:block/black_wool",
    "coal": "minecraft:block/coal_block",
    "bone": "minecraft:block/bone_block_side",
    "brown": "minecraft:block/brown_wool",
    "cloth": "minecraft:block/light_gray_wool",
}


def box(x0, y0, z0, x1, y1, z1, tex, rot=None):
    """rot = (축, 각도, (ox, oy, oz))."""
    w, h, d = x1 - x0, y1 - y0, z1 - z0

    def uv(a, b):
        return [0, 0, round(min(16, max(0.5, a)), 2), round(min(16, max(0.5, b)), 2)]

    faces = {
        "north": {"uv": uv(w, h), "texture": "#" + tex},
        "south": {"uv": uv(w, h), "texture": "#" + tex},
        "east": {"uv": uv(d, h), "texture": "#" + tex},
        "west": {"uv": uv(d, h), "texture": "#" + tex},
        "up": {"uv": uv(w, d), "texture": "#" + tex},
        "down": {"uv": uv(w, d), "texture": "#" + tex},
    }
    e = {"from": [x0, y0, z0], "to": [x1, y1, z1], "faces": faces}
    if rot:
        e["rotation"] = {"origin": list(rot[2]), "axis": rot[0], "angle": rot[1]}
    return e


def save(name, elements):
    used = sorted({f["texture"][1:] for e in elements for f in e["faces"].values()})
    for e in elements:
        for v in e["from"] + e["to"]:
            assert -16 <= v <= 32, (name, e["from"], e["to"])
    model = {"textures": {k: TEX[k] for k in used}, "elements": elements}
    model["textures"]["particle"] = TEX[used[0]]
    with open(os.path.join(ROOT, "models", "item", name + ".json"), "w", encoding="utf-8", newline="\n") as f:
        json.dump(model, f, indent=1)
    with open(os.path.join(ROOT, "items", name + ".json"), "w", encoding="utf-8", newline="\n") as f:
        json.dump({"model": {"type": "minecraft:model", "model": "log_servermod:item/" + name}}, f, indent=2)
        f.write("\n")
    print(name, len(elements))


def sled(broken):
    e = []
    # 날 둘 + 앞에서 말려 올라간 끝
    for z in (2.5, 11.5):
        if broken and z > 8:
            # 한쪽 날이 가운데서 부러져 꺾였다
            e.append(box(-12, 0, z, 6, 2, z + 2, "dark"))
            e.append(box(6, 0, z, 22, 2, z + 2, "dark", ("z", 14, (6, 1, z + 1))))
        else:
            e.append(box(-12, 0, z, 24, 2, z + 2, "dark"))
            e.append(box(24, 0, z, 30, 2, z + 2, "dark", ("z", 38, (24, 1, z + 1))))
        for x in (-8, 16):
            e.append(box(x, 2, z, x + 2, 6, z + 2, "log"))
    # 깔판
    slats = [-11, -4, 3, 10, 17]
    for i, x in enumerate(slats):
        if broken and i == 2:
            continue  # 한 장이 빠졌다
        tilt = ("x", 9, (x + 3, 6, 2.5)) if broken and i >= 3 else None
        e.append(box(x, 6, 2, x + 6, 7.5, 14, "plank", tilt))
    if broken:
        # 빠진 깔판 한 장은 옆 눈밭에, 등받이는 쓰러져 있다
        e.append(box(-2, 0, 16, 10, 1.5, 22, "plank", ("y", 28, (4, 0, 19))))
        e.append(box(-16, 0, 3, -12, 1.5, 13, "dark", ("y", -12, (-14, 0, 8))))
        # 반쯤 덮은 눈
        e.append(box(12, 0, -1, 26, 3, 9, "snow"))
        e.append(box(15, 3, 1, 23, 4.5, 7, "snow"))
    else:
        for z in (2, 13):
            e.append(box(-11, 7.5, z, 23, 8.5, z + 1, "dark"))
        e.append(box(-12, 6, 2, -11, 15, 14, "dark"))
        e.append(box(-12, 15, 2, -10, 16, 14, "log"))
        # 끄는 밧줄 · 짐(천으로 덮은 꾸러미)
        e.append(box(24, 5, 7.5, 32, 6, 8.5, "rope", ("z", -24, (24, 5.5, 8))))
        e.append(box(-9, 7.5, 4, 2, 12, 12, "gray"))
        e.append(box(-8, 12, 5, 1, 13, 11, "white"))
        e.append(box(-10, 9, 7.5, 3, 10, 8.5, "rope"))
    return e


def cairn():
    return [
        box(1, 0, 2, 15, 5, 14, "cobble", ("y", 10, (8, 0, 8))),
        box(2.5, 5, 3, 13.5, 9, 13, "mossy", ("y", -16, (8, 0, 8))),
        box(4, 9, 4, 12, 13, 12, "stone", ("y", 22, (8, 0, 8))),
        box(5, 13, 5.5, 11, 16, 10.5, "cobble", ("y", -10, (8, 0, 8))),
        box(6, 16, 6, 10, 19, 10, "andesite", ("y", 31, (8, 0, 8))),
        box(6.5, 19, 6.5, 9.5, 21, 9.5, "stone", ("y", -20, (8, 0, 8))),
        # 굴러 떨어진 돌 · 눈
        box(-4, 0, 9, 1, 3, 13, "cobble", ("y", 35, (-1.5, 0, 11))),
        box(14, 0, 1, 18, 2.5, 5, "andesite", ("y", -25, (16, 0, 3))),
        box(-1, 0, -1, 6, 1.5, 4, "snow"),
        box(10, 0, 11, 17, 2, 17, "snow"),
    ]


def stake():
    return [
        box(7, 0, 7, 9, 15, 9, "iron", ("z", -7, (8, 0, 8))),
        box(6, 13, 6, 10, 14, 10, "iron", ("z", -7, (8, 0, 8))),
        # 감긴 밧줄 · 비탈 아래로 늘어졌다 끊긴 밧줄
        box(6.2, 7, 6.2, 9.8, 10.5, 9.8, "rope", ("z", -7, (8, 0, 8))),
        box(-9, 7, 7.4, 6.5, 8.2, 8.6, "rope", ("z", 22, (6.5, 7.6, 8))),
        box(-15, 0.2, 7.2, -8, 1.4, 8.8, "rope", ("y", 18, (-8, 0.8, 8))),
        # 발치의 눈
        box(4, 0, 4, 12, 1.5, 12, "snow"),
    ]


def tent():
    """무너진 텐트 — 절반 크기로 만들어 두 배로 키워 세운다(가로 5칸 x 세로 3칸)."""
    return [
        # 양쪽에서 기운 천 — 흰 눈밭에서도 보이게 낡은 천막 빛깔
        box(-12, 0, -4, 28, 1, 10, "canvas", ("x", -30, (8, 0, -4))),
        box(-12, 0, 6, 28, 1, 20, "canvas2", ("x", 30, (8, 0, 20))),
        # 한쪽 끝은 완전히 주저앉았다
        box(20, 0.5, -3, 30, 1.5, 19, "canvas", ("z", 8, (20, 1, 8))),
        box(-15, 0, -2, -9, 1, 18, "canvas2", ("z", -14, (-9, 0.5, 8))),
        # 천 위에 쌓인 눈 · 삐져나온 가로대
        box(-4, 3.6, 3, 8, 5.2, 8, "snow", ("x", -30, (8, 0, -4))),
        box(10, 2.6, 13, 20, 4.2, 17, "snow", ("x", 30, (8, 0, 20))),
        box(-15, 6.6, 7.4, 30, 7.8, 8.6, "log", ("z", -3, (8, 7, 8))),
        # 천을 붙든 줄
        box(-14, 0, -8, -13, 1, 0, "rope", ("y", 20, (-13.5, 0, -4))),
        box(29, 0, 16, 30, 1, 24, "rope", ("y", 20, (29.5, 0, 20))),
    ]


def flag_pole():
    """깃대 — 세로로 1.6 배 늘려 세운다(32px -> 3.2칸)."""
    return [
        box(7, 0, 7, 9, 31, 9, "log"),
        box(6.8, 31, 6.8, 9.2, 32, 9.2, "dark"),
        box(6.6, 0, 6.6, 9.4, 1.2, 9.4, "cobble"),
    ]


def flag_cloth(kind):
    """깃발 천 한 조각(너비 3px) — 왼쪽 끝(x = 8)이 이음매. 서버가 조각마다 따로 돌려 펄럭이게 한다."""
    if kind == "tip":
        # 해진 끝 — 길이가 제각각
        return [
            box(8, 3, 7.7, 9, 14, 8.3, "red"),
            box(9, 6, 7.7, 10, 14, 8.3, "red"),
            box(10, 1, 7.7, 11, 12, 8.3, "red"),
        ]
    e = [box(8, 0, 7.7, 11, 14, 8.3, "red")]
    if kind == "star":
        # 별 하나(북극성호 선발대)
        e.append(box(9, 8, 7.6, 10, 9, 8.4, "white"))
        e.append(box(8.5, 7.5, 7.62, 10.5, 9.5, 8.38, "white", ("z", 45, (9.5, 8.5, 8))))
    return e


def tent_up():
    """쳐 둔 텐트(2장 — 산 중턱 · 3번 캠프) — 절반 크기로 만들어 두 배로 키워 세운다. 앞(-z)이 트여 있고 안은 어둡다."""
    e = []
    # 바닥 천
    e.append(box(-2, 0, -4, 18, 0.3, 20, "tarp"))
    # 양쪽 지붕 — 용마루(8, 13)에서 갈라져 내려온다
    e.append(box(7.6, 0, -4, 8.4, 15, 20, "canvas", ("z", 34, (8, 13, 8))))
    e.append(box(7.6, 0, -4, 8.4, 15, 20, "canvas", ("z", -34, (8, 13, 8))))
    # 안쪽 그늘(앞에서 보이는 어둠) · 뒷벽
    e.append(box(3, 0.3, -2, 13, 8, 19, "black"))
    e.append(box(1, 0, 19.6, 15, 9, 20, "canvas2"))
    # 기둥 · 용마루
    e.append(box(7.5, 0, -4.6, 8.5, 14, -3.6, "log"))
    e.append(box(7.5, 0, 20, 8.5, 14, 21, "log"))
    e.append(box(7.6, 13, -4.6, 8.4, 13.8, 21, "log"))
    # 줄 · 말뚝
    for x in (-6, 22):
        e.append(box(x, 0, -6, x + 1, 2, -5, "log"))
        e.append(box(x, 0, 21, x + 1, 2, 22, "log"))
    return e


def footprints():
    """눈밭의 발자국 한 줄(2장 동굴 앞) — 왼발 오른발이 엇갈려 +x 쪽으로. 여러 줄을 돌려 세워 여럿이 지나간 것처럼."""
    e = []
    for i in range(7):
        x = -12 + i * 6
        z = 5 if i % 2 == 0 else 10
        e.append(box(x, 0, z, x + 3.5, 0.2, z + 1.8, "print"))
        e.append(box(x + 0.5, 0, z + 0.3, x + 3, 0.25, z + 1.5, "print"))
    return e


def footprint():
    """발자국 하나 — 땅에 납작 붙게 하나씩 세운다(11-27 사용자 "발자국이 위에 떠있는 현상" — 한 줄짜리 모델은 비탈 턱에서 떴다).
    가운데(8, 8)가 엔티티 자리, 발끝이 +x."""
    return [
        box(6.25, 0, 7.1, 9.75, 0.2, 8.9, "print"),
        box(6.75, 0, 7.4, 9.25, 0.25, 8.6, "print"),
    ]


def banner_black():
    """검은 천(2장 동굴 벽) — 막대에 걸린 검은 천 한 장, 아래가 찢겼다."""
    return [
        box(1, 30, 7.5, 15, 31, 8.5, "log"),
        box(2, 6, 7.8, 14, 30, 8.2, "black"),
        box(2, 2, 7.8, 6, 6, 8.2, "black"),
        box(9, 0, 7.8, 13, 6, 8.2, "black"),
    ]


# ---------------- 11-26 사용자 "전처럼 부서진 썰매 등을 표현 … 너무 아무것도 없어 볼 게 없는 느낌" — 2장 길가 · 캠프 소품

def crate(ajar=False):
    """보급 상자 — 가문비 널판에 짙은 테두리, 위에 묶은 밧줄. ajar = 뚜껑이 비스듬히 열렸다."""
    e = [box(1, 0, 1, 15, 11, 15, "plank")]
    for x, z in ((0.6, 0.6), (13.4, 0.6), (0.6, 13.4), (13.4, 13.4)):
        e.append(box(x, 0, z, x + 2, 11.2, z + 2, "dark"))
    e.append(box(0.8, 5, 0.8, 15.2, 6.2, 15.2, "dark"))
    if ajar:
        e.append(box(0.5, 11, 0.5, 15.5, 12.4, 15.5, "plank", ("x", -24, (8, 11, 15.5))))
    else:
        e.append(box(0.5, 11, 0.5, 15.5, 12.4, 15.5, "dark"))
        e.append(box(7.3, 12.4, 0.2, 8.7, 13, 15.8, "rope"))
    return e


def crates():
    """상자 더미 — 큰 상자 둘 위에 작은 상자 하나가 기울게."""
    e = []
    for dx, dz, turn in ((-8, 0, 0), (9, 2, 12)):
        for b in crate():
            b = dict(b)
            b["from"] = [b["from"][0] * 0.9 + dx, b["from"][1] * 0.9, b["from"][2] * 0.9 + dz]
            b["to"] = [b["to"][0] * 0.9 + dx, b["to"][1] * 0.9, b["to"][2] * 0.9 + dz]
            b.pop("rotation", None)
            if turn:
                b["rotation"] = {"origin": [dx + 7, 0, dz + 7], "axis": "y", "angle": turn}
            e.append(b)
    e.append(box(-2, 10, 2, 8, 17, 11, "plank", ("z", 9, (3, 10, 6))))
    e.append(box(-2.4, 16.6, 1.6, 8.4, 17.6, 11.4, "dark", ("z", 9, (3, 10, 6))))
    return e


def crate_broken():
    """부서진 상자(비탈의 사고 자리) — 한쪽 벽이 빠지고 널판이 흩어졌다, 쏟아진 짐 꾸러미."""
    return [
        box(1, 0, 1, 15, 1.2, 15, "plank"),
        box(1, 0, 1, 2.2, 9, 15, "plank"),
        box(13.8, 0, 1, 15, 6, 15, "plank", ("z", -10, (15, 0, 8))),
        box(1, 0, 13.8, 15, 9, 15, "plank"),
        box(0.6, 0, 0.6, 2.6, 9.2, 2.6, "dark"),
        box(0.6, 0, 13.4, 2.6, 9.2, 15.4, "dark"),
        # 흩어진 널판 · 쏟아진 꾸러미 · 눈
        box(-14, 0, 2, -2, 1, 5, "plank", ("y", 25, (-8, 0, 3.5))),
        box(18, 0, 6, 30, 1, 9, "plank", ("y", -35, (24, 0, 7.5))),
        box(-6, 0, 12, 2, 5, 19, "gray"),
        box(4, 2, 4, 12, 6, 11, "tarp"),
        box(-3, 0, -4, 9, 2, 1, "snow"),
    ]


def bedroll():
    """말아 둔 담요 — 붉은 담요를 둘둘 말아 끈으로 묶었다."""
    return [
        box(1, 0, 5, 15, 4.5, 10, "red"),
        box(0.6, 0.4, 5.4, 1, 4.1, 9.6, "brown"),
        box(15, 0.4, 5.4, 15.4, 4.1, 9.6, "brown"),
        box(4, -0.1, 4.8, 5, 4.7, 10.2, "rope"),
        box(11, -0.1, 4.8, 12, 4.7, 10.2, "rope"),
    ]


def bedroll_open():
    """깔아 둔 잠자리 — 회색 깔개 위에 붉은 담요를 반쯤 젖혔고, 머리맡에 말아 둔 옷."""
    return [
        box(2, 0, -6, 14, 0.6, 22, "cloth"),
        box(2.3, 0.6, 2, 13.7, 1.6, 21.6, "red"),
        box(2.3, 1.6, 2, 13.7, 2.4, 6, "red", ("x", -20, (8, 1.6, 6))),
        box(3.5, 0.6, -5, 12.5, 3.4, -1, "brown"),
    ]


def backpack():
    """두고 간 짐 꾸러미 — 갈색 천 가방 위에 담요를 얹어 묶었다. 조금 기울었다."""
    tilt = ("z", -10, (8, 0, 8))
    return [
        box(4, 0, 5, 12, 11, 11, "tarp", tilt),
        box(3.6, 7, 4.6, 12.4, 11.6, 11.4, "rope", tilt),
        box(4.5, 2, 4.2, 11.5, 6, 5, "tarp", tilt),
        box(2, 11, 5.5, 14, 14.5, 10.5, "red", tilt),
        box(5, 0, 11, 6, 9, 11.8, "rope", tilt),
        box(10, 0, 11, 11, 9, 11.8, "rope", tilt),
    ]


def torch_down():
    """거꾸로 꽂은 횃불(단서 5 — 불을 끄고 지나간 자리) — 그을린 머리를 눈에 박고 손잡이가 위로."""
    tilt = ("x", 12, (8, 0, 8))
    return [
        box(6.6, 0, 6.6, 9.4, 4.5, 9.4, "coal", tilt),
        box(7.1, 4.5, 7.1, 8.9, 20, 8.9, "log", tilt),
        box(6.9, 18.5, 6.9, 9.1, 20.2, 9.1, "dark", tilt),
        box(4, 0, 4, 12, 1.6, 12, "snow"),
    ]


def stake_broken():
    """부러진 말뚝 — 아래는 박힌 채 꺾였고, 윗부분과 등불 고리는 옆 눈밭에. 「말뚝은 여기서 끊긴다」."""
    return [
        box(7, 0, 7, 9, 8, 9, "iron", ("z", -12, (8, 0, 8))),
        box(7.4, 8, 7.2, 8.8, 9.4, 8.6, "iron", ("z", -40, (8, 8, 8))),
        box(-10, 0.2, 9, 4, 2.2, 11, "iron", ("y", 18, (-3, 0, 10))),
        box(-12, 0, 8.5, -9, 3, 11.5, "dark"),
        box(9, 1, 6.5, 13, 2, 9.5, "rope", ("z", 30, (9, 1.5, 8))),
        box(4, 0, 4, 12, 1.5, 12, "snow"),
    ]


def firewood():
    """장작더미 — 껍질 벗긴 가문비 통나무를 쌓았다, 위에 눈."""
    e = []
    for i, (x, y) in enumerate(((0, 0), (4, 0), (8, 0), (12, 0), (2, 4), (6, 4), (10, 4), (4, 8), (8, 8))):
        e.append(box(x, y, 0, x + 4, y + 4, 16, "log", ("x", (i % 3 - 1) * 4, (x + 2, y + 2, 8))))
    e.append(box(3, 12, 3, 13, 13.2, 13, "snow"))
    return e


def rope_coil():
    """감아 둔 밧줄 — 네모 고리 셋을 돌려 쌓았다."""
    e = []
    for k, (y, turn) in enumerate(((0, 0), (1.2, 22), (2.4, 45))):
        o = ("y", turn, (8, 0, 8)) if turn else None
        e.append(box(3, y, 3, 13, y + 1.2, 4.4, "rope", o))
        e.append(box(3, y, 11.6, 13, y + 1.2, 13, "rope", o))
        e.append(box(3, y, 4.4, 4.4, y + 1.2, 11.6, "rope", o))
        e.append(box(11.6, y, 4.4, 13, y + 1.2, 11.6, "rope", o))
    e.append(box(13, 0, 7.4, 24, 1, 8.6, "rope", ("y", -20, (13, 0, 8))))
    return e


def bones():
    """흩어진 뼈(동굴 모닥불 곁 · 용암 무대 바위턱)."""
    return [
        box(1, 0, 6, 13, 1.6, 7.6, "bone", ("y", 20, (7, 0, 7))),
        box(0.4, 0, 5.4, 2.4, 2.2, 8.2, "bone", ("y", 20, (7, 0, 7))),
        box(11.6, 0, 5.4, 13.6, 2.2, 8.2, "bone", ("y", 20, (7, 0, 7))),
        box(6, 0, 10, 14, 1.4, 11.4, "bone", ("y", -35, (10, 0, 10.7))),
        box(3, 0, 1, 9, 1.2, 2.2, "bone", ("y", 60, (6, 0, 1.6))),
        box(9, 0, 1, 13, 3, 4, "bone"),
    ]


if __name__ == "__main__":
    save("story_tent_up", tent_up())
    save("story_footprints", footprints())
    save("story_footprint", footprint())
    save("story_banner_black", banner_black())
    save("story_sled", sled(False))
    save("story_sled_broken", sled(True))
    save("story_cairn", cairn())
    save("story_stake", stake())
    save("story_tent", tent())
    save("story_flag_pole", flag_pole())
    save("story_flag_cloth", flag_cloth("plain"))
    save("story_flag_cloth_star", flag_cloth("star"))
    save("story_flag_cloth_tip", flag_cloth("tip"))
    save("story_crate", crate())
    save("story_crate_ajar", crate(True))
    save("story_crates", crates())
    save("story_crate_broken", crate_broken())
    save("story_bedroll", bedroll())
    save("story_bedroll_open", bedroll_open())
    save("story_backpack", backpack())
    save("story_torch_down", torch_down())
    save("story_stake_broken", stake_broken())
    save("story_firewood", firewood())
    save("story_rope_coil", rope_coil())
    save("story_bones", bones())
