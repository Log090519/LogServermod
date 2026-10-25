#!/usr/bin/env bash
# 전체 시험 한 번에: 창 없는 자체 시험 전부 → 진짜 접속 시험 13(게임 창이 뜬다!) → 두 명 동시 접속. 약 40분.
# 사용자가 PC 로 딴 일을 하는 중이면 돌리지 말 것(메모 feedback_no_game_windows_while_user_works).
# 멈출 땐 이 스크립트(bash)부터 끈다 — 바깥만 끄면 for 가 다음 시험을 띄운다.
S=${S:-/c/Users/PC/IdeaProjects/ServerMod/run/testlogs}   # 로그 · 결과 파일(run/ 은 git 밖)
mkdir -p "$S"
rm -f $S/strict_*.txt
WAIT=20 TAIL=30 FULL=1 bash /c/Users/PC/IdeaProjects/ServerMod/tools/test/selftest.sh "selftest mixins" "selftest sounds" "selftest tutorial" "selftest enchantodds" "selftest config" "selftest quest" "selftest pass" "selftest board" "selftest event" "selftest tree" "selftest shop" "selftest shopwindow" "selftest questwindow" "selftest reinforcewindow" "selftest plotwindow" "selftest enchantwindow" "selftest auctionwindow" "selftest footstepwindow" "selftest pvp" "selftest plotworldwindow" "selftest smallwindows" "selftest passwindow" "selftest enchant" "selftest name" "selftest mainplot" "selftest ranking" "selftest misc" "selftest cosmetic" "selftest auctiondiscord" "selftest voyage" "selftest lobby" "selftest plot" "selftest plot cleanup" > $S/strict_selftest.txt 2>&1
cp $S/last_run.log $S/strict_selftest_server.log 2>/dev/null
for t in shop quest reinforce plot footstep auction footprint pvp plotworld small pass enchant; do
  MODE=${t}live OPEN="selftest ${t}open" TAG=${t}live bash /c/Users/PC/IdeaProjects/ServerMod/tools/test/live.sh > $S/strict_live_$t.txt 2>&1
done
# 처음 들어오면 뜨는 튜토리얼 — 개발 클라이언트 이름이 매번 달라 늘 "처음 온 사람"이다(OPEN 은 아무 일 없는 명령)
MODE=tutoriallive OPEN="list" TAG=tutoriallive bash /c/Users/PC/IdeaProjects/ServerMod/tools/test/live.sh > $S/strict_live_tutorial.txt 2>&1
MODEA=duoA MODEB=duoB OPEN="selftest pvpduo" bash /c/Users/PC/IdeaProjects/ServerMod/tools/test/live2.sh > $S/strict_live2.txt 2>&1
# 장식품 칸 — A 가 머리 장식을 넣고 눈 단추를 누르면 B 화면에서도 바뀌는지
MODEA=cosmeticA MODEB=cosmeticB OPEN="selftest cosmeticduo" bash /c/Users/PC/IdeaProjects/ServerMod/tools/test/live2.sh > $S/strict_live2_cosmetic.txt 2>&1
echo 끝 > $S/strict_done.txt
