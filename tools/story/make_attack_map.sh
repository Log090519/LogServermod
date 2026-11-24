#!/usr/bin/env bash
# 2장 「3번 캠프 지도」 창 그림(11-24) — attack_map.html 을 Edge 헤드리스로 2배로 찍는다.
#   bash tools/story/make_attack_map.sh
set -e
ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
EDGE="/c/Program Files (x86)/Microsoft/Edge/Application/msedge.exe"
OUT="$ROOT/src/main/resources/assets/log_servermod/textures/gui/story"
WIN_ROOT="$(cygpath -w "$ROOT")"
URL="file:///$(echo "$WIN_ROOT" | sed 's#\\#/#g')/tools/story/attack_map.html"
"$EDGE" --headless=new --disable-gpu --hide-scrollbars --default-background-color=00000000 \
  --force-device-scale-factor=2 --window-size=680,420 --virtual-time-budget=4000 \
  --screenshot="$(cygpath -w "$OUT/attack_map.png")" "$URL" > /dev/null 2>&1
cp "$OUT/diary.png.mcmeta" "$OUT/attack_map.png.mcmeta"
ls -la "$OUT/attack_map.png"
