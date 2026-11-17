#!/bin/bash
# 블록 면 창 — GUI 크기 1~4 로 창 미리보기를 차례로 찍는다(1920x1080 · 한국어). 결과 run/scr_s1 ~ scr_s4.
# 리눅스(클라우드)용: JDK 25 를 JAVA_HOME 에, 화면은 xvfb-run(소프트웨어 OpenGL). run/saves/wingtest 월드가 있어야 한다.
# run/options.txt 에 lang:ko_kr · guiScale:3 줄이 있어야 한다(guiScale 줄을 바꿔 가며 찍는다).
# 그다음 python tools/wintergui/blockface_check.py <한글 글꼴.ttf> 로 검사 · 모아 보기.
cd "$(dirname "$0")/../.." || exit 1
export PATH=$JAVA_HOME/bin:$PATH
export LIBGL_ALWAYS_SOFTWARE=1
export JAVA_TOOL_OPTIONS="$JAVA_TOOL_OPTIONS -Dservermod.preview=gui"
for n in 1 2 3 4; do
  sed -i "s/^guiScale:.*/guiScale:$n/" run/options.txt
  rm -rf run/screenshots
  timeout 900 xvfb-run -a -s "-screen 0 1920x1080x24" bash ./gradlew --no-daemon -q -Porg.gradle.java.installations.paths=$JAVA_HOME \
    runClient --args="--quickPlaySingleplayer wingtest --width 1920 --height 1080" > run/scale$n.log 2>&1
  echo "GUI 크기 $n: 종료 $? · 스크린샷 $(ls run/screenshots 2>/dev/null | wc -l)장"
  rm -rf run/scr_s$n && mv run/screenshots run/scr_s$n
done
