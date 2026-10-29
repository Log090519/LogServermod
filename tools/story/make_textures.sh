#!/usr/bin/env bash
# 원정 지도 창 그림을 다시 만든다(10-29). Edge 헤드리스로 textures.html 을 찍고, 일기장은 사용자 수정본에서 바탕을 지운다.
#   bash tools/story/make_textures.sh
set -e
ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
EDGE="/c/Program Files (x86)/Microsoft/Edge/Application/msedge.exe"
OUT="$ROOT/src/main/resources/assets/log_servermod/textures/gui/story"
mkdir -p "$OUT"
WIN_ROOT="$(cygpath -w "$ROOT")"
URL="file:///$(echo "$WIN_ROOT" | sed 's#\\#/#g')/tools/story/textures.html"

shot() { # 이름 해시 가로 세로 배율
  "$EDGE" --headless=new --disable-gpu --hide-scrollbars --default-background-color=00000000 \
    --force-device-scale-factor="$5" --window-size="$3,$4" --virtual-time-budget=4000 \
    --screenshot="$(cygpath -w "$OUT/$1")" "$URL#$2" > /dev/null 2>&1
}

shot map.png map 680 420 2
# 창이 너무 납작하면 Edge 가 멈춘다 — 넉넉히 찍고 잘라 낸다
shot symbols.png symbols 700 200 4
python -c "from PIL import Image; import sys; p=sys.argv[1]; Image.open(p).crop((0,0,2688,192)).save(p)" "$OUT/symbols.png"
python "$ROOT/tools/story/diary_texture.py" "$ROOT/docs/story/일기장_시안_사용자수정.png" "$OUT/diary.png"
ls -la "$OUT"
