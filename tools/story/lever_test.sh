#!/usr/bin/env bash
# 레버 작동 시험(10-31) — 개발 서버를 띄우고 개발 게임이 거기에 접속하면, 서버가 그 사람을 가짜 동료와 프롤로그 두 사람 판에 넣는다
# (selftest levertrial → kr.servermod.dev.LeverTrial). 혼자 하는 월드에서는 스토리 판 기능이 꺼져 있어서 서버가 필요하다.
# CMD 를 주면 그 명령으로(prologue_test.bat = selftest prologuetrial). 사람이 게임 창을 닫으면 서버도 끈다. 바탕화면 「레버 작동 시험」 → lever_test.bat → 이 파일.
# 서버는 잠깐 오프라인 접속을 받게 바꾼다(개발 게임은 정품 로그인이 없다) — 서버가 켜지자마자 파일은 되돌린다(켜진 서버는 이미 읽었다).
S=/c/Users/PC/IdeaProjects/ServerMod/run/testlogs
mkdir -p "$S"
cd /c/Users/PC/IdeaProjects/ServerMod || exit 1
. tools/test/gradle_daemons.sh
daemons_mark

restore() {
  sed -i 's/^online-mode=false$/online-mode=true/; s/^enforce-secure-profile=false$/enforce-secure-profile=true/' run/server.properties
}
trap 'restore; daemons_stop_new' EXIT

echo "레버 작동 시험 — 개발 서버를 켜는 중(1~2분). 이 창은 닫지 마세요. 게임 창을 닫으면 저절로 끝납니다."
sed -i 's/^online-mode=true$/online-mode=false/; s/^enforce-secure-profile=true$/enforce-secure-profile=false/' run/server.properties

: > cmds.txt
(tail -f --pid=$$ cmds.txt | ./gradlew runServer > run.log 2>&1 &)
for i in $(seq 1 100); do grep -q "Done (" run.log && break; grep -q "BUILD FAILED" run.log && break; sleep 3; done
restore
if ! grep -q "Done (" run.log; then
  echo "서버가 안 켜졌습니다 — Claude 에게 알려 주세요."
  cp run.log "$S/levertest_server.log"
  ps aux | grep "tail -f cmds.txt" | grep -v grep | awk '{print $1}' | xargs -r kill 2>/dev/null
  # Git Bash 의 ps 는 tail 의 인자를 안 보여 줘서 위 줄이 못 찾는다(10-31 남음) — live.sh 처럼 tail 을 다 끈다
  ps aux | grep tail | grep -v grep | awk '{print $1}' | xargs -r kill 2>/dev/null
  rm -f cmds.txt run.log
  sleep 10
  exit 1
fi
echo "서버 켜짐 — 게임을 켜는 중"

(./gradlew runClient --args="--quickPlayMultiplayer localhost:25565" > "$S/levertest.log" 2>&1 &)
for i in $(seq 1 120); do grep -q "joined the game" run.log && break; sleep 2; done
sleep 4
echo "${CMD:-selftest levertrial}" >> cmds.txt
echo "시험 판에 들어감 — 다 보셨으면 게임 창을 닫으세요"

# 게임 창을 닫을 때까지(최대 2시간)
for i in $(seq 1 3600); do
  grep -q "BUILD SUCCESSFUL\|BUILD FAILED" "$S/levertest.log" && break
  sleep 2
done
echo stop >> cmds.txt
for i in $(seq 1 40); do grep -q "BUILD SUCCESSFUL\|BUILD FAILED" run.log && break; sleep 2; done
cp run.log "$S/levertest_server.log"
ps aux | grep "tail -f cmds.txt" | grep -v grep | awk '{print $1}' | xargs -r kill 2>/dev/null
# Git Bash 의 ps 는 tail 의 인자를 안 보여 줘서 위 줄이 못 찾는다(10-31 남음) — live.sh 처럼 tail 을 다 끈다
ps aux | grep tail | grep -v grep | awk '{print $1}' | xargs -r kill 2>/dev/null
rm -f cmds.txt run.log
