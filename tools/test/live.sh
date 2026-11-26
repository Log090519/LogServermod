#!/usr/bin/env bash
MODE=${MODE:-shoplive}; OPEN=${OPEN:-selftest shopopen}; TAG=${TAG:-shoplive}
# NAME=이름 이면 그 이름으로 접속(같은 사람으로 두 번 — 원정 재시작 시험). 없으면 개발 클라이언트가 PlayerNNN 을 아무거나 준다
# 개발 서버 + 개발 클라이언트를 같이 띄워 전용 판매 창을 진짜로 눌러 본다(10-09).
# 서버는 잠깐 오프라인 접속을 받게 바꾸고(개발 클라이언트는 정품 로그인이 없다), 끝나면 반드시 되돌린다.
S=${S:-/c/Users/PC/IdeaProjects/ServerMod/run/testlogs}   # 로그 · 결과 파일(run/ 은 git 밖)
mkdir -p "$S"
cd /c/Users/PC/IdeaProjects/ServerMod || exit 1

restore() {
  sed -i 's/^online-mode=false$/online-mode=true/; s/^enforce-secure-profile=false$/enforce-secure-profile=true/' run/server.properties
}
trap restore EXIT

sed -i 's/^online-mode=true$/online-mode=false/; s/^enforce-secure-profile=true$/enforce-secure-profile=false/' run/server.properties

: > cmds.txt
(tail -f --pid=$$ cmds.txt | ./gradlew runServer > run.log 2>&1 &)
for i in $(seq 1 100); do grep -q "Done (" run.log && break; grep -q "BUILD FAILED" run.log && break; sleep 3; done
# 서버가 안 켜졌으면 게임 창을 띄우지 않는다(10-09: 서버가 터졌는데 창만 떠서 "연결 거부"로 멈춰 있었다)
if ! grep -q "Done (" run.log; then
  echo "SERVER FAILED"
  sed 's/\[[0-9;]*m//g' run.log | grep "Caused by\|Exception\|	at kr.servermod" | head -20
  ps aux | grep tail | grep -v grep | awk '{print $1}' | xargs -r kill 2>/dev/null
  rm -f cmds.txt run.log
  exit 1
fi
echo "server up"

(JAVA_TOOL_OPTIONS=-Dservermod.preview=${MODE} ./gradlew runClient --args="--quickPlayMultiplayer localhost:25565${NAME:+ --username $NAME}" > $S/client_live.log 2>&1 &)

for i in $(seq 1 90); do grep -q "joined the game" run.log && break; sleep 2; done
grep -o "[A-Za-z0-9_]* joined the game" run.log | tail -1
sleep 6
echo "${OPEN}" >> cmds.txt

for i in $(seq 1 150); do
  grep -q "\[${TAG}\] 끝\|BUILD SUCCESSFUL\|BUILD FAILED" $S/client_live.log && break
  sleep 2
done
sleep 5
echo stop >> cmds.txt
for i in $(seq 1 40); do grep -q "BUILD SUCCESSFUL\|BUILD FAILED" run.log && break; sleep 2; done

echo "---- server"
sed 's/\[[0-9;]*m//g' run.log | grep "selftest\]\|\[sound\]\|Exception\|ERROR\|Caused by\|	at kr.servermod" | sed 's/^\[[0-9:]*\] //' | head -40
echo "---- client"
sed 's/\[[0-9;]*m//g' $S/client_live.log | grep "${TAG}]\|Exception in\|Caused by\|	at kr.servermod\|Disconnect\|disconnect" | sed 's/^\[[0-9:]*\] //' | head -40
cp run.log $S/live_server.log
ps aux | grep "tail -f cmds.txt" | grep -v grep | awk '{print $1}' | xargs -r kill 2>/dev/null
ps aux | grep tail | grep -v grep | awk '{print $1}' | xargs -r kill 2>/dev/null
rm -f cmds.txt run.log
grep -E "^(online-mode|enforce-secure-profile)=" run/server.properties
