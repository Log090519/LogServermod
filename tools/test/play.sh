#!/usr/bin/env bash
# 사람이 직접 만져 보는 접속(11-17) — 개발 서버 + 보통 개발 클라이언트(자동 조작 없음).
# 접속하면 관리자로 올리고(로비 보호가 우클릭을 막지 않게) SETUP 서버 명령을 보낸다. 게임 창을 끄면 서버도 끈다.
#   bash tools/test/play.sh                                   # 마법부여대 · 모루 옆 탭 둘러보기
#   SETUP="selftest tabstage" NAME=Tester bash tools/test/play.sh
# 서버는 잠깐 오프라인 접속을 받게 바꾸고(개발 클라이언트는 정품 로그인이 없다), 끝나면 반드시 되돌린다.
SETUP=${SETUP:-selftest tabstage}; NAME=${NAME:-Tester}
S=${S:-/c/Users/PC/IdeaProjects/ServerMod/run/testlogs}
mkdir -p "$S"
cd /c/Users/PC/IdeaProjects/ServerMod || exit 1
. tools/test/gradle_daemons.sh
daemons_mark

restore() {
  sed -i 's/^online-mode=false$/online-mode=true/; s/^enforce-secure-profile=false$/enforce-secure-profile=true/' run/server.properties
}
trap 'restore; daemons_stop_new' EXIT

sed -i 's/^online-mode=true$/online-mode=false/; s/^enforce-secure-profile=true$/enforce-secure-profile=false/' run/server.properties

: > cmds.txt
(tail -f --pid=$$ cmds.txt | ./gradlew runServer > run.log 2>&1 &)
for i in $(seq 1 100); do grep -q "Done (" run.log && break; grep -q "BUILD FAILED" run.log && break; sleep 3; done
if ! grep -q "Done (" run.log; then
  echo "SERVER FAILED"
  sed 's/\[[0-9;]*m//g' run.log | grep "Caused by\|Exception\|	at kr.servermod" | head -20
  ps aux | grep tail | grep -v grep | awk '{print $1}' | xargs -r kill 2>/dev/null
  rm -f cmds.txt run.log
  exit 1
fi
echo "server up"

# 자동 조작 없는 보통 클라이언트 — 끝날 때까지 기다린다(사용자가 게임 창을 끈다)
./gradlew runClient --args="--quickPlayMultiplayer localhost:25565 --username $NAME" > $S/client_play.log 2>&1 &
CLIENT=$!

for i in $(seq 1 90); do grep -q "$NAME joined the game" run.log && break; sleep 2; done
sleep 4
echo "op $NAME" >> cmds.txt
sleep 1
echo "${SETUP}" >> cmds.txt
echo "set up for $NAME"

wait $CLIENT
echo stop >> cmds.txt
for i in $(seq 1 40); do grep -q "BUILD SUCCESSFUL\|BUILD FAILED" run.log && break; sleep 2; done

echo "---- server"
sed 's/\[[0-9;]*m//g' run.log | grep "selftest\]\|Exception\|ERROR\|Caused by\|	at kr.servermod" | sed 's/^\[[0-9:]*\] //' | head -40
cp run.log $S/play_server.log
ps aux | grep "tail -f cmds.txt" | grep -v grep | awk '{print $1}' | xargs -r kill 2>/dev/null
ps aux | grep tail | grep -v grep | awk '{print $1}' | xargs -r kill 2>/dev/null
rm -f cmds.txt run.log
grep -E "^(online-mode|enforce-secure-profile)=" run/server.properties
